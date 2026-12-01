package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Authentic Splatoon 3 combat engine for all 181 main weapons (across all 12 classes with
 * hold-to-charge/release, Roller flick/roll, Brush run, Brella canopy shield & launch,
 * Dualies dodge-roll, Blaster mid-air detonation, Slosher gravity arcs, Stringer exploding arrows,
 * Splatana horizontal/charged vertical slashes) and all 14 distinct sub weapons.
 */
public final class Combat {

    private final SplatoonPlugin plugin;
    /** Tracks active Ink Mines per player (max 2, oldest auto-detonates). */
    private final Map<UUID, List<Location>> activeMines = new HashMap<>();
    /** Tracks active Sprinkler (task + visual stand) per player (max 1). */
    private final Map<UUID, ActiveSprinkler> activeSprinklers = new HashMap<>();
    /** Tracks active Torpedo per player (max 1 in flight at a time, authentic Splatoon 3 rule). */
    private final Map<UUID, Boolean> activeTorpedoes = new HashMap<>();
    /** Stores Fizzy Bomb charge stage (0/1/2) per thrown projectile UUID. */
    private final Map<UUID, Integer> fizzyStages = new HashMap<>();

    private record ActiveSprinkler(int taskId, ArmorStand visual) {
        void cancel() {
            Bukkit.getScheduler().cancelTask(taskId);
            if (visual != null && !visual.isDead()) {
                visual.remove();
            }
        }
    }

    public Combat(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // Main Weapon Entry & Per-Tick State Machine (synced to 3D using_item)
    // ------------------------------------------------------------------

    /** Called on right-click (holdable 3D animation) or left-click (tap/Bedrock fallback). */
    public void onMainWeaponPress(Player player, PlayerSession session, boolean leftClick) {
        Match match = plugin.games().matchOf(player);
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        WeaponType weapon = session.weapon;
        WeaponCategory cat = weapon.weaponCategory();

        // Charge-and-release classes (Charger, Splatling, Stringer, Splatana)
        if (isHoldChargeClass(weapon)) {
            if (leftClick) {
                // Tap / Bedrock left-click: quick uncharged/light attack
                fireHoldChargeWeapon(player, session, weapon, 0.20);
                return;
            }
            // Snipewriter 5-shot loaded magazine: clicking shoots next sniper bullet immediately
            if (session.snipewriterShotsLeft > 0) {
                long now = System.currentTimeMillis();
                if (now - session.lastShotAt >= 180L) {
                    fireChargerBeam(player, session, weapon, 0.85, false);
                    session.snipewriterShotsLeft--;
                    session.lastShotAt = now;
                }
                return;
            }
            // Start charging right away (tickWeapon tracks player.isHandRaised() and fires on release)
            if (!session.charging) {
                startCharge(player, session, weapon);
            }
            return;
        }

        // Roller & Brush: initial click performs flick (airborne Roller = Vertical Flick!), holding rolls/runs
        if (cat == WeaponCategory.ROLLER || cat == WeaponCategory.BRUSH
                || weapon == WeaponType.GRIZZCO_ROLLER) {
            fireRollerOrBrushFlick(player, session, weapon);
            return;
        }

        // Brella: fires shotgun pellets immediately; holding right-click opens/launches canopy in tickWeapon
        if (cat == WeaponCategory.BRELLA || weapon == WeaponType.GRIZZCO_BRELLA) {
            fireImmediateWeapon(player, session, weapon);
            return;
        }

        // Shooter, Dualies, Blaster, Slosher, and remaining Grizzco weapons
        fireImmediateWeapon(player, session, weapon);
    }

    /** Legacy alias kept for compatibility. */
    public void useWeapon(Player player, PlayerSession session) {
        onMainWeaponPress(player, session, false);
    }

    /** Dualies Dodge Roll (スライド) with crisp ink burst and 1.5s pinpoint turret accuracy. */
    public void performDualieRoll(Player player, PlayerSession session) {
        Match match = plugin.games().matchOf(player);
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        long now = System.currentTimeMillis();
        int maxRolls = session.weapon.id().contains("tetra_dualies") ? 4 : 2;
        if (now > session.dualieRollResetAt) {
            session.dualieRollsLeft = maxRolls;
        }
        if (session.dualieRollsLeft <= 0) {
            return;
        }
        double cost = 7.0 * session.mainInkCostMultiplier();
        if (session.ink < cost) {
            notEnoughInk(player);
            return;
        }
        session.ink = Math.max(0, session.ink - cost);
        session.dualieRollsLeft--;
        session.dualieRollResetAt = now + 1500L;
        session.dualieTurretUntil = now + 1400L;

        Vector dash = horizontalDirection(player).multiply(1.05);
        dash.setY(0.16);
        player.setVelocity(dash);

        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world != null) {
            world.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.8f);
            world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.4, 0), 20,
                    0.4, 0.2, 0.4, 0, new Particle.DustOptions(session.team.inkColor(), 1.3f));
        }
        paintAt(loc.getBlock().getRelative(0, -1, 0), session, 1.25);
        player.sendActionBar(Component.text("スライド！ (残" + session.dualieRollsLeft + "回 / 集中射撃)",
                session.team.rgbTextColor(), TextDecoration.BOLD));
    }

    /** Called every match tick (50ms) to sync hold-to-fire, charge/release, rolling, brush run, and canopy shield. */
    public void tickWeapon(PlayerSession session) {
        Match match = plugin.games().matchOf(session.player);
        if (match == null || !session.alive || !session.player.isOnline()) {
            session.resetWeaponState();
            return;
        }
        if (session.spawnLandingChoosing || session.superJumping) {
            session.wasHandRaised = false;
            session.brellaShieldOpen = false;
            session.rollingActive = false;
            return;
        }

        long now = System.currentTimeMillis();
        Player player = session.player;
        WeaponType weapon = session.weapon;
        WeaponCategory cat = weapon.weaponCategory();
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        boolean holdingMain = plugin.weapons().of(mainHand) != null;
        boolean holdingSub = plugin.weapons().subOf(mainHand) != null;
        boolean handRaised = holdingMain && player.isHandRaised() && !player.isSneaking();
        boolean subHandRaised = holdingSub && player.isHandRaised() && !player.isSneaking();

        // 0. Hold-to-charge Sub Weapons (Curling Bomb & Fizzy Bomb 0/1/2 stages!)
        tickSubCharge(player, session, subHandRaised, now);

        if (handRaised && !session.wasHandRaised) {
            session.handRaisedSince = now;
        }
        long heldMs = handRaised ? Math.max(0L, now - session.handRaisedSince) : 0L;

        // 1. Charge-and-Release Weapons (Charger, Splatling, Stringer, Splatana)
        if (isHoldChargeClass(weapon)) {
            if (handRaised) {
                if (!session.charging && session.snipewriterShotsLeft <= 0 && session.burstShotsLeft <= 0) {
                    startCharge(player, session, weapon);
                }
                if (session.charging) {
                    long reqMs = effectiveChargeMs(weapon);
                    double ratio = reqMs <= 0 ? 1.0 : Math.min(1.0, (double) (now - session.chargeStartedAt) / reqMs);
                    if (ratio >= 1.0 && !session.chargeFullNotified) {
                        session.chargeFullNotified = true;
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.9f);
                    }
                    // Charger laser sightline while charging
                    if ((cat == WeaponCategory.CHARGER || weapon == WeaponType.GRIZZCO_CHARGER)
                            && player.getTicksLived() % 2 == 0) {
                        drawChargerSightline(player, session, effectiveRange(plugin.settings(), weapon) * (0.45 + 0.55 * ratio), ratio >= 1.0);
                    }
                }
            } else if (session.charging) {
                // Released right-click -> FIRE based on achieved charge ratio!
                long reqMs = effectiveChargeMs(weapon);
                double ratio = reqMs <= 0 ? 1.0 : Math.min(1.0, (double) (now - session.chargeStartedAt) / reqMs);
                session.charging = false;
                session.chargeStartedAt = 0L;
                session.chargeFullNotified = false;
                fireHoldChargeWeapon(player, session, weapon, ratio);
            }
        }
        // 2. Roller & Brush: Hold Right-Click past flick frames -> Continuous Rolling / Brush Running!
        else if (cat == WeaponCategory.ROLLER || cat == WeaponCategory.BRUSH
                || weapon == WeaponType.GRIZZCO_ROLLER) {
            long rollDelay = (cat == WeaponCategory.BRUSH) ? 320L : 430L;
            if (handRaised && heldMs >= rollDelay) {
                session.rollingActive = true;
                tickRollerOrBrushRoll(player, session, weapon, now, match);
            } else {
                session.rollingActive = false;
            }
        }
        // 3. Brella: Hold Right-Click -> Open Canopy Shield & Launch Canopy (except Undercover/Grizzco)
        else if (cat == WeaponCategory.BRELLA || weapon == WeaponType.GRIZZCO_BRELLA) {
            boolean canOpenShield = weapon != WeaponType.GRIZZCO_BRELLA && now >= session.brellaCanopyCooldownUntil;
            if (handRaised && heldMs >= 220L && canOpenShield) {
                session.brellaShieldOpen = true;
                renderBrellaCanopy(player, session);
                boolean launchable = !weapon.id().contains("undercover");
                long launchThreshold = weapon.id().contains("tenta_brella") ? 1450L : 1150L;
                if (launchable && heldMs >= launchThreshold) {
                    session.brellaShieldOpen = false;
                    session.brellaCanopyCooldownUntil = now + 4500L;
                    launchBrellaCanopy(player, session, weapon, match);
                }
            } else {
                session.brellaShieldOpen = false;
            }
            // Undercover & Grizzco Brella auto-fire while holding right-click
            if (handRaised && (weapon.id().contains("undercover") || weapon == WeaponType.GRIZZCO_BRELLA)) {
                fireImmediateWeapon(player, session, weapon);
            }
        }
        // 4. Shooters, Dualies, Blasters, Sloshers: Smooth hold-to-fire synced to 3D use_cycle animation
        else if (handRaised) {
            fireImmediateWeapon(player, session, weapon);
        }

        // Active burst queue (L-3/H-3 Nozzlenose, Bloblobber, Splatling unleashed barrage)
        if (session.burstShotsLeft > 0 && now >= session.nextBurstAt) {
            if (weapon.id().contains("bloblobber")) {
                launchBouncingBubble(player, session, weapon, match);
            } else {
                firePellets(player, session, weapon, 1.0);
            }
            session.burstShotsLeft--;
            session.nextBurstAt = now + Math.max(45L, weapon.burstIntervalMs());
            if (session.burstShotsLeft <= 0) {
                session.lastShotAt = now;
            }
        }

        // Brief shield effect visual (Splash Wall / Brella buff)
        if (session.shieldUntil > 0 && now > session.shieldUntil) {
            session.shieldUntil = 0L;
        }
        if (session.shieldUntil > now && player.getTicksLived() % 4 == 0) {
            Location center = player.getLocation().add(0, 1.0, 0);
            player.getWorld().spawnParticle(Particle.END_ROD, center, 3, 0.5, 0.4, 0.5, 0.01);
        }

        session.wasHandRaised = handRaised;
    }

    private boolean isHoldChargeClass(WeaponType weapon) {
        WeaponCategory cat = weapon.weaponCategory();
        return cat == WeaponCategory.CHARGER
                || cat == WeaponCategory.SPLATLING
                || cat == WeaponCategory.STRINGER
                || cat == WeaponCategory.SPLATANA
                || weapon == WeaponType.GRIZZCO_CHARGER
                || weapon == WeaponType.GRIZZCO_STRINGER
                || weapon == WeaponType.GRIZZCO_SPLATANA;
    }

    private long effectiveChargeMs(WeaponType weapon) {
        if (weapon.chargeMs() > 0) {
            return weapon.chargeMs();
        }
        return switch (weapon.weaponCategory()) {
            case SPLATLING -> Math.max(550L, Math.min(1300L, weapon.cooldownMs() * 2L / 3L));
            case SPLATANA -> 620L;
            case CHARGER -> 850L;
            case STRINGER -> 750L;
            default -> 650L;
        };
    }

    private void startCharge(Player player, PlayerSession session, WeaponType weapon) {
        long now = System.currentTimeMillis();
        if (now - session.lastShotAt < 180L) {
            return;
        }
        session.charging = true;
        session.chargeStartedAt = now;
        session.chargeFullNotified = false;
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.35f, 1.85f);
    }

    // ------------------------------------------------------------------
    // Immediate-Fire Weapons (Shooters, Dualies, Blasters, Sloshers, Brellas)
    // ------------------------------------------------------------------

    private void fireImmediateWeapon(Player player, PlayerSession session, WeaponType weapon) {
        Settings settings = plugin.settings();
        long now = System.currentTimeMillis();
        if (session.burstShotsLeft > 0 || now - session.lastShotAt < baseCooldown(settings, weapon)) {
            return;
        }
        double inkCost = baseInk(settings, weapon) * session.mainInkCostMultiplier();
        if (session.ink < inkCost) {
            notEnoughInk(player);
            return;
        }
        session.ink = Math.max(0, session.ink - inkCost);
        session.lastShotAt = now;

        if (weapon.isBurst()) {
            session.burstShotsLeft = weapon.burstShots();
            session.nextBurstAt = now;
            return;
        }
        if (weapon.projectile() == WeaponType.WeaponProjectile.BLASTER) {
            launchBlasterOrb(player, session, weapon);
            return;
        }
        if (weapon.projectile() == WeaponType.WeaponProjectile.SLOSHER) {
            launchSlosherWave(player, session, weapon);
            return;
        }
        firePellets(player, session, weapon, 1.0);
        if (weapon.isBrella()) {
            session.shieldUntil = now + 500L;
        }
    }

    // ------------------------------------------------------------------
    // Charge-and-Release Weapons (Charger, Splatling, Stringer, Splatana)
    // ------------------------------------------------------------------

    private void fireHoldChargeWeapon(Player player, PlayerSession session, WeaponType weapon, double chargeRatio) {
        Settings settings = plugin.settings();
        long now = System.currentTimeMillis();
        double clamped = Math.max(0.15, Math.min(1.0, chargeRatio));
        double inkCost = baseInk(settings, weapon) * (0.45 + 0.55 * clamped) * session.mainInkCostMultiplier();
        if (session.ink < inkCost) {
            notEnoughInk(player);
            return;
        }
        session.ink = Math.max(0, session.ink - inkCost);
        session.lastShotAt = now;

        WeaponCategory cat = weapon.weaponCategory();
        if (cat == WeaponCategory.CHARGER || weapon == WeaponType.GRIZZCO_CHARGER) {
            if (weapon.id().contains("snipewriter") && clamped >= 0.85) {
                session.snipewriterShotsLeft = 4; // 1 now + 4 queued shots
            }
            fireChargerBeam(player, session, weapon, clamped, clamped >= 0.90);
        } else if (cat == WeaponCategory.SPLATLING) {
            int maxShots = Math.max(4, weapon.burstShots());
            int shots = Math.max(2, (int) Math.round(maxShots * clamped));
            session.burstShotsLeft = shots;
            session.nextBurstAt = now;
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_SNARE, 0.6f, 1.5f);
        } else if (cat == WeaponCategory.STRINGER || weapon == WeaponType.GRIZZCO_STRINGER) {
            fireStringerVolley(player, session, weapon, clamped);
        } else {
            // Splatana: tap = Horizontal Slash, >= 60% charge = Charged Vertical Slash + step lunge
            boolean chargedSlash = clamped >= 0.60;
            fireSplatanaSlash(player, session, weapon, chargedSlash);
        }
    }

    private void drawChargerSightline(Player player, PlayerSession session, double range, boolean full) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        World world = eye.getWorld();
        if (world == null) {
            return;
        }
        Particle.DustOptions dust = new Particle.DustOptions(
                full ? org.bukkit.Color.WHITE : session.team.inkColor(), full ? 0.95f : 0.65f);
        for (double d = 1.6; d <= range; d += 1.6) {
            Location pt = eye.clone().add(dir.clone().multiply(d));
            if (pt.getBlock().getType().isSolid()) {
                break;
            }
            world.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, dust);
        }
    }

    /** Charger beam: paints a continuous straight ink line underneath and pierces enemies at full charge. */
    private void fireChargerBeam(Player player, PlayerSession session, WeaponType weapon,
                                 double chargeRatio, boolean piercing) {
        Settings settings = plugin.settings();
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        double fullRange = effectiveRange(settings, weapon);
        double range = fullRange * (0.38 + 0.62 * chargeRatio);
        double damage = baseDamage(settings, weapon) * (0.28 + 0.72 * chargeRatio);

        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        World world = eye.getWorld();

        RayTraceResult blockHit = world.rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        double maxDist = blockHit != null && blockHit.getHitPosition() != null
                ? eye.toVector().distance(blockHit.getHitPosition())
                : range;
        Vector end = eye.toVector().add(dir.clone().multiply(maxDist));

        drawTrail(world, eye, end, session.team, piercing);
        world.playSound(eye, Sound.ITEM_TRIDENT_RIPTIDE_3, piercing ? 0.9f : 0.55f, piercing ? 1.35f : 1.05f);

        // Paint a crisp straight ink line along the beam path (classic Charger line paint!)
        double paintStep = piercing ? 1.25 : 1.8;
        double lineRad = piercing ? 1.05 : 0.85;
        for (double d = 1.5; d <= maxDist; d += paintStep) {
            Location pt = eye.clone().add(dir.clone().multiply(d));
            paintAt(pt.getBlock(), session, lineRad);
        }
        if (blockHit != null && blockHit.getHitBlock() != null) {
            paintAt(blockHit.getHitBlock(), session, piercing ? 1.25 : 0.95);
        }

        // Hit enemies along beam (piercing hits all enemies in line; uncharged stops at first)
        List<PlayerSession> hits = new ArrayList<>();
        for (PlayerSession target : match.sessions().values()) {
            if (target.team == session.team || !target.alive || !target.player.isOnline()) {
                continue;
            }
            Vector toTarget = target.player.getEyeLocation().toVector().subtract(eye.toVector());
            double along = toTarget.dot(dir);
            if (along < 0.3 || along > maxDist + 0.6) {
                continue;
            }
            double perp = toTarget.clone().subtract(dir.clone().multiply(along)).length();
            if (perp <= 0.85) {
                hits.add(target);
            }
        }
        hits.sort((a, b) -> Double.compare(
                a.player.getLocation().distanceSquared(eye),
                b.player.getLocation().distanceSquared(eye)));
        for (PlayerSession target : hits) {
            match.damage(target, damage, player);
            Location impact = target.player.getLocation().add(0, 1.0, 0);
            world.spawnParticle(Particle.BLOCK, impact, 14, 0.4, 0.5, 0.4, 0, session.team.inkBlock());
            world.playSound(impact, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.6f);
            paintAt(target.player.getLocation().subtract(0, 1, 0).getBlock(), session, 1.15);
            if (!piercing) {
                break;
            }
        }
    }

    /** Stringer: grounded = horizontal fan, jumping = vertical spread; charged shots stick & pop 0.6s later! */
    private void fireStringerVolley(Player player, PlayerSession session, WeaponType weapon, double chargeRatio) {
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        int arrows = Math.max(3, weapon.pellets());
        boolean vertical = !player.isOnGround();
        boolean explosive = chargeRatio >= 0.55;
        double range = effectiveRange(plugin.settings(), weapon) * (0.55 + 0.45 * chargeRatio);
        double dmg = baseDamage(plugin.settings(), weapon) * (0.40 + 0.60 * chargeRatio);

        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().clone().normalize();
        Vector right = forward.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 0.001) {
            right = new Vector(1, 0, 0);
        } else {
            right.normalize();
        }
        Vector up = right.clone().crossProduct(forward).normalize();
        World world = eye.getWorld();
        world.playSound(eye, Sound.ENTITY_ARROW_SHOOT, 0.8f, explosive ? 1.35f : 1.05f);

        double fanStep = explosive ? 0.055 : 0.105;
        double half = (arrows - 1) / 2.0;
        for (int i = 0; i < arrows; i++) {
            double offset = (i - half) * fanStep;
            Vector dir = forward.clone().add((vertical ? up : right).clone().multiply(offset)).normalize();
            RayTraceResult bHit = world.rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
            RayTraceResult eHit = world.rayTraceEntities(eye, dir, range, 0.55,
                    e -> e instanceof Player t && t != player
                            && targetSession(session, t) != null
                            && targetSession(session, t).team != session.team);
            Vector bPt = bHit != null && bHit.getHitPosition() != null
                    ? bHit.getHitPosition() : eye.toVector().add(dir.clone().multiply(range));
            Vector ePt = eHit != null ? eHit.getHitPosition() : null;
            boolean hitEnt = ePt != null && ePt.distanceSquared(eye.toVector()) < bPt.distanceSquared(eye.toVector());
            Vector end = hitEnt ? ePt : bPt;
            drawTrail(world, eye, end, session.team, explosive);

            if (hitEnt && eHit.getHitEntity() instanceof Player target) {
                PlayerSession ts = targetSession(session, target);
                if (ts != null) {
                    match.damage(ts, dmg, player);
                    paintAt(target.getLocation().subtract(0, 1, 0).getBlock(), session, 0.95);
                }
            } else {
                Location stickLoc = end.toLocation(world);
                paintAt(stickLoc.getBlock(), session, 0.85);
                if (explosive) {
                    // Charged Stringer bolts stick & detonate after 0.6s (12 ticks)
                    world.spawnParticle(Particle.END_ROD, stickLoc, 3, 0.1, 0.1, 0.1, 0.01);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING) {
                            return;
                        }
                        paintAt(stickLoc.getBlock(), session, 1.35);
                        world.spawnParticle(Particle.DUST, stickLoc, 14, 0.45, 0.35, 0.45, 0,
                                new Particle.DustOptions(session.team.inkColor(), 1.2f));
                        world.playSound(stickLoc, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.5f, 1.6f);
                        for (PlayerSession enemy : match.sessions().values()) {
                            if (enemy.team != session.team && enemy.alive && enemy.player.isOnline()
                                    && enemy.player.getLocation().distanceSquared(stickLoc) <= 4.0) {
                                match.damage(enemy, dmg * 0.45, player);
                            }
                        }
                    }, 12L);
                }
            }
        }
    }

    /** Splatana: Tap = fast Horizontal Slash; Hold >= 60% = long Charged Vertical Slash + forward lunge! */
    private void fireSplatanaSlash(Player player, PlayerSession session, WeaponType weapon, boolean chargedVertical) {
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        Location base = player.getLocation();
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        World world = player.getWorld();

        if (chargedVertical) {
            // Forward step lunge on charged slash (classic Splatana Tame-giri!)
            Vector lunge = dir.clone().multiply(0.55);
            lunge.setY(0.12);
            player.setVelocity(player.getVelocity().add(lunge));
        }

        double length = chargedVertical
                ? Math.max(6.8, Math.min(10.0, weapon.lineLength() * 0.88))
                : Math.max(4.2, Math.min(6.2, weapon.lineLength() * 0.56));
        double halfWidth = chargedVertical ? 0.65 : Math.max(0.95, Math.min(1.5, weapon.lineWidth() * 0.52));
        double dmg = baseDamage(plugin.settings(), weapon) * (chargedVertical ? 1.55 : 0.90);

        for (double f = 0.8; f <= length; f += 0.95) {
            for (double lat = -halfWidth; lat <= halfWidth + 0.01; lat += 0.85) {
                Location pt = base.clone().add(dir.clone().multiply(f)).add(perp.clone().multiply(lat));
                paintAt(pt.getBlock(), session, chargedVertical ? 0.95 : 0.85);
                if (ThreadLocalRandom.current().nextInt(3) == 0) {
                    world.spawnParticle(Particle.DUST, pt.clone().add(0, 0.8, 0), 2,
                            0.15, chargedVertical ? 0.55 : 0.15, 0.15, 0,
                            new Particle.DustOptions(session.team.inkColor(), chargedVertical ? 1.35f : 1.0f));
                }
            }
        }
        Location fx = base.clone().add(dir.clone().multiply(Math.min(length, 3.0))).add(0, 0.9, 0);
        world.spawnParticle(Particle.SWEEP_ATTACK, fx, chargedVertical ? 4 : 2, halfWidth, 0.3, halfWidth, 0);
        world.playSound(base, Sound.ITEM_TRIDENT_RETURN, chargedVertical ? 0.95f : 0.65f, chargedVertical ? 0.85f : 1.35f);

        hitLineTargets(match, player, session, base, dir, perp, length, halfWidth + 0.65, dmg);
    }

    // ------------------------------------------------------------------
    // Roller & Brush: Horizontal Flick / Vertical Jump-Flick / Continuous Roll & Run
    // ------------------------------------------------------------------

    private void fireRollerOrBrushFlick(Player player, PlayerSession session, WeaponType weapon) {
        Settings settings = plugin.settings();
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - session.lastShotAt < baseCooldown(settings, weapon)) {
            return;
        }
        double inkCost = baseInk(settings, weapon) * session.mainInkCostMultiplier();
        if (session.ink < inkCost) {
            notEnoughInk(player);
            return;
        }
        session.ink = Math.max(0, session.ink - inkCost);
        session.lastShotAt = now;

        Location base = player.getLocation();
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        World world = player.getWorld();

        boolean isBrush = weapon.weaponCategory() == WeaponCategory.BRUSH;
        boolean verticalFlick = !isBrush && (!player.isOnGround()
                || player.getVelocity().getY() > 0.04
                || player.getFallDistance() > 0.05
                || base.clone().subtract(0, 0.22, 0).getBlock().isPassable());

        if (!isBrush) {
            Weapons.setRollerVerticalFlag(player.getInventory().getItemInMainHand(), verticalFlick);
        }

        double length;
        double halfWidth;
        if (verticalFlick) {
            // Roller Vertical Flick (タテ振り): long-range narrow vertical column of ink!
            length = Math.max(7.5, Math.min(13.0, weapon.lineLength() * 1.12));
            halfWidth = 0.55;
        } else if (isBrush) {
            // Brush rapid flick
            length = Math.max(3.2, Math.min(5.2, weapon.lineLength() * 0.64));
            halfWidth = Math.max(0.85, Math.min(1.45, weapon.lineWidth() * 0.50));
        } else {
            // Roller Horizontal Flick (ヨコ振り): wide fan, shorter reach!
            length = Math.max(3.8, Math.min(6.2, weapon.lineLength() * 0.56));
            halfWidth = Math.max(1.0, Math.min(1.75, weapon.lineWidth() * 0.52));
        }
        double cellRadius = verticalFlick ? 0.88 : 0.95;

        Particle.DustOptions inkDust = new Particle.DustOptions(session.team.inkColor(), verticalFlick ? 1.35f : 1.15f);
        for (double f = 0.8; f <= length; f += 0.85) {
            for (double lat = -halfWidth; lat <= halfWidth + 0.01; lat += 0.85) {
                Location pt = base.clone().add(dir.clone().multiply(f)).add(perp.clone().multiply(lat));
                paintAt(pt.getBlock(), session, cellRadius);
                if (verticalFlick) {
                    // Visible vertical ink arc flying straight forward in a narrow vertical column!
                    double t = f / length;
                    double arcY = 0.35 + Math.sin(t * Math.PI) * 1.85;
                    world.spawnParticle(Particle.DUST, pt.clone().add(0, arcY, 0), 2,
                            0.08, 0.22, 0.08, 0, inkDust);
                } else if (ThreadLocalRandom.current().nextInt(3) == 0) {
                    world.spawnParticle(Particle.DUST, pt.clone().add(0, 0.2, 0), 2,
                            0.18, 0.1, 0.18, 0, inkDust);
                }
            }
        }
        Location sweep = base.clone().add(dir.clone().multiply(Math.min(length, 3.0)))
                .add(0, verticalFlick ? 1.15 : 0.5, 0);
        world.spawnParticle(Particle.SWEEP_ATTACK, sweep, verticalFlick ? 3 : 3,
                verticalFlick ? 0.15 : halfWidth, verticalFlick ? 0.65 : 0.25, verticalFlick ? 0.15 : halfWidth, 0);
        world.playSound(base, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.85f, verticalFlick ? 0.72f : 1.15f);
        if (verticalFlick) {
            world.playSound(base, Sound.ENTITY_PLAYER_SPLASH, 0.75f, 0.82f);
        }

        double dmg = baseDamage(settings, weapon) * (verticalFlick ? 1.15 : 1.0);
        hitLineTargets(match, player, session, base, dir, perp, length, halfWidth + 0.6, dmg);
    }

    /** Continuous Roller Rolling (コロコロ) or Brush Running (フデ移動) while holding Right-Click! */
    private void tickRollerOrBrushRoll(Player player, PlayerSession session, WeaponType weapon,
                                       long now, Match match) {
        if (now - session.lastRollTickAt < 110L) {
            return;
        }
        session.lastRollTickAt = now;
        boolean isBrush = weapon.weaponCategory() == WeaponCategory.BRUSH;
        double inkCost = (isBrush ? 1.1 : 1.6) * session.mainInkCostMultiplier();
        if (session.ink < inkCost) {
            session.rollingActive = false;
            return;
        }
        session.ink = Math.max(0, session.ink - inkCost);

        // Brush Run grants quick sprint speed while painting a narrow trail!
        if (isBrush) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 15, 2, true, false, false), true);
        }

        Location base = player.getLocation();
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        double halfWidth = isBrush ? 0.55 : Math.max(0.85, Math.min(1.5, weapon.lineWidth() * 0.42));
        Location front = base.clone().add(dir.clone().multiply(1.15));

        for (double lat = -halfWidth; lat <= halfWidth + 0.01; lat += 0.8) {
            Location pt = front.clone().add(perp.clone().multiply(lat));
            paintAt(pt.getBlock().getRelative(0, -1, 0), session, 0.85);
        }
        World world = player.getWorld();
        if (world != null) {
            world.spawnParticle(Particle.DUST, front.clone().add(0, 0.25, 0), 5,
                    halfWidth * 0.7, 0.1, halfWidth * 0.7, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
        }

        // Contact crush damage against enemies right in front of the roller/brush!
        double crushDmg = isBrush ? 3.2 : Math.max(6.5, weapon.damage() * 0.85);
        for (PlayerSession target : match.sessions().values()) {
            if (target.team == session.team || !target.alive || !target.player.isOnline()) {
                continue;
            }
            if (target.player.getLocation().distanceSquared(front) <= (halfWidth + 0.9) * (halfWidth + 0.9)) {
                match.damage(target, crushDmg, player);
                Vector kb = dir.clone().multiply(0.35).setY(0.18);
                target.player.setVelocity(target.player.getVelocity().add(kb));
                world.playSound(front, Sound.ENTITY_SLIME_SQUISH, 0.8f, 0.9f);
            }
        }
    }

    private void hitLineTargets(Match match, Player player, PlayerSession session, Location base,
                                Vector dir, Vector perp, double length, double maxLateral, double damage) {
        for (PlayerSession target : match.sessions().values()) {
            if (target.team == session.team || !target.alive || !target.player.isOnline()) {
                continue;
            }
            Vector delta = target.player.getLocation().toVector().subtract(base.toVector());
            double forward = delta.dot(dir);
            double lateral = Math.abs(delta.dot(perp));
            if (forward >= -0.4 && forward <= length + 0.6
                    && lateral <= maxLateral && Math.abs(delta.getY()) <= 2.1) {
                match.damage(target, damage, player);
                Vector knockback = dir.clone().multiply(0.24);
                knockback.setY(0.14);
                target.player.setVelocity(target.player.getVelocity().add(knockback));
            }
        }
    }

    // ------------------------------------------------------------------
    // Brella Canopy Shield & Forward Launch
    // ------------------------------------------------------------------

    private void renderBrellaCanopy(Player player, PlayerSession session) {
        if (player.getTicksLived() % 2 != 0) {
            return;
        }
        Location eye = player.getEyeLocation();
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        Location shieldCenter = player.getLocation().add(0, 1.05, 0).add(dir.clone().multiply(1.15));
        Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 1.1f);
        for (double lat = -0.9; lat <= 0.91; lat += 0.45) {
            for (double y = -0.45; y <= 0.55; y += 0.5) {
                Location pt = shieldCenter.clone().add(perp.clone().multiply(lat)).add(0, y, 0);
                eye.getWorld().spawnParticle(Particle.DUST, pt, 1, 0.04, 0.04, 0.04, 0, dust);
            }
        }
    }

    private void launchBrellaCanopy(Player player, PlayerSession session, WeaponType weapon, Match match) {
        Location start = player.getLocation().clone().add(0, 0.9, 0);
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        World world = player.getWorld();
        double halfWidth = weapon.id().contains("tenta_brella") ? 1.5 : 1.0;
        world.playSound(start, Sound.ENTITY_PHANTOM_FLAP, 0.9f, 1.2f);
        player.sendActionBar(Component.text("パージ！ シェルター射出！", session.team.rgbTextColor(), TextDecoration.BOLD));

        int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++step[0] > 32) {
                task.cancel();
                return;
            }
            Location pos = start.clone().add(dir.clone().multiply(step[0] * 0.42));
            if (pos.getBlock().getType().isSolid()) {
                task.cancel();
                return;
            }
            paintAt(pos.getBlock().getRelative(0, -1, 0), session, halfWidth);
            Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 1.3f);
            for (double lat = -halfWidth; lat <= halfWidth + 0.01; lat += 0.65) {
                world.spawnParticle(Particle.DUST, pos.clone().add(perp.clone().multiply(lat)), 2, 0.1, 0.4, 0.1, 0, dust);
            }
            for (PlayerSession ps : match.sessions().values()) {
                if (!ps.alive || !ps.player.isOnline()) continue;
                if (ps.team == session.team && ps.player.getLocation().distanceSquared(pos) <= 4.5) {
                    ps.shieldUntil = Math.max(ps.shieldUntil, System.currentTimeMillis() + 300L);
                } else if (ps.team != session.team && ps.player.getLocation().distanceSquared(pos) <= 3.2) {
                    match.damage(ps, 3.0, player);
                    ps.player.setVelocity(dir.clone().multiply(0.35).setY(0.15));
                }
            }
        }, 1L, 2L);
    }

    // ------------------------------------------------------------------
    // Ray / Pellet Weapons (Shooters, Dualies, Splatlings, Brella shotgun)
    // ------------------------------------------------------------------

    private void firePellets(Player player, PlayerSession session, WeaponType weapon, double scale) {
        Settings settings = plugin.settings();
        int pellets = weapon.pellets();
        double spread = weapon.spread();
        if (System.currentTimeMillis() < session.dualieTurretUntil) {
            spread *= 0.25; // Post-dodge-roll Dualies turret pinpoint accuracy!
        }
        double range = effectiveRange(settings, weapon) * scale;
        double damage = baseDamage(settings, weapon) * scale;
        double paintRadius = effectiveRayPaint(settings, weapon, pellets);
        double accuracy = session.spreadMultiplier();
        for (int i = 0; i < pellets; i++) {
            fireRay(player, session, range, damage, paintRadius, spread * accuracy, i == 0, weapon);
        }
    }

    private void fireRay(Player player, PlayerSession session, double range, double damage,
                         double paintRadius, double spread, boolean primary, WeaponType weapon) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().clone();
        if (spread > 0) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            double jitter = spread * 0.012;
            direction.add(new Vector(
                    (random.nextDouble() - 0.5) * jitter,
                    (random.nextDouble() - 0.5) * jitter,
                    (random.nextDouble() - 0.5) * jitter)).normalize();
        }

        World world = eye.getWorld();
        RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, range,
                FluidCollisionMode.NEVER, true);
        RayTraceResult entityHit = world.rayTraceEntities(eye, direction, range, 0.55,
                entity -> entity instanceof Player target
                        && target != player
                        && targetSession(session, target) != null
                        && targetSession(session, target).team != session.team);

        Vector blockPoint = blockHit != null && blockHit.getHitBlock() != null
                ? blockHit.getHitPosition()
                : eye.toVector().add(direction.clone().multiply(range));
        Vector entityPoint = entityHit != null ? entityHit.getHitPosition() : null;
        boolean hitEntity = entityPoint != null
                && entityPoint.distanceSquared(eye.toVector()) < blockPoint.distanceSquared(eye.toVector());
        Vector end = hitEntity ? entityPoint : blockPoint;

        drawTrail(world, eye, end, session.team, false);
        if (primary) {
            world.playSound(eye, shotSound(weapon), 0.35f, 1.5f);
        }

        // Authentic Splatoon mid-air ink droplets falling along the shot path
        if (primary) {
            double travel = eye.toVector().distance(end);
            if (travel >= 3.5) {
                Location midDrop = eye.clone().add(direction.clone().multiply(travel * 0.55));
                paintAt(midDrop.getBlock(), session, Math.max(0.7, paintRadius * 0.65));
            }
        }

        if (hitEntity && entityHit.getHitEntity() instanceof Player target) {
            PlayerSession targetSession = targetSession(session, target);
            if (targetSession != null && targetSession.team != session.team) {
                Location impact = target.getLocation().add(0, 1.0, 0);
                world.spawnParticle(Particle.BLOCK, impact, 10, 0.35, 0.45, 0.35, 0, session.team.inkBlock());
                world.playSound(impact, Sound.ENTITY_SLIME_SQUISH, 0.65f, 1.4f);
                Match dmgMatch = plugin.games().matchOf(player); if (dmgMatch != null) dmgMatch.damage(targetSession, damage, player);
                Vector knockback = direction.clone().multiply(0.15);
                knockback.setY(Math.max(knockback.getY(), 0.08));
                target.setVelocity(target.getVelocity().add(knockback));
                paintAt(target.getLocation().subtract(0, 1, 0).getBlock(), session, paintRadius * 0.75);
            }
            return;
        }

        if (blockHit != null && blockHit.getHitBlock() != null) {
            Block hitBlock = blockHit.getHitBlock();
            Location impact = blockHit.getHitPosition().toLocation(world);
            int painted = paintAt(hitBlock, session, paintRadius);
            world.spawnParticle(Particle.BLOCK, impact, painted > 0 ? 10 : 3, 0.45, 0.25, 0.45, 0,
                    painted > 0 ? session.team.inkBlock() : hitBlock.getBlockData());
            if (primary) {
                world.playSound(impact, Sound.BLOCK_SLIME_BLOCK_PLACE, 0.4f, 1.6f);
            }
        } else {
            // Shot reached max range in air -> falls down and paints floor underneath!
            Location dropPt = end.toLocation(world);
            paintAt(dropPt.getBlock(), session, paintRadius * 0.85);
        }
    }

    // ------------------------------------------------------------------
    // Blasters (Mid-Air Airburst at Exact Range!) & Sloshers (Gravity Arc Waves!)
    // ------------------------------------------------------------------

    /** Blaster: straight glowing orb that detonates IN MID-AIR at its exact range, or deals direct-hit bonus! */
    private void launchBlasterOrb(Player player, PlayerSession session, WeaponType weapon) {
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        World world = eye.getWorld();
        double maxRange = Math.max(7.5, Math.min(15.5, weapon.range() * 0.62));
        double stepPerTick = 1.65;
        int maxTicks = Math.max(4, (int) Math.ceil(maxRange / stepPerTick));
        double paintRadius = effectiveProjectilePaint(weapon);
        double directDmg = weapon.damage();
        double splashDmg = weapon.damage() * 0.58;
        double splashRadius = Math.min(2.4, paintRadius + 0.45);

        world.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 0.85f);
        Location cur = eye.clone().add(dir.clone().multiply(0.9));
        int[] tick = {0};

        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING) {
                task.cancel();
                return;
            }
            tick[0]++;
            Vector step = dir.clone().multiply(stepPerTick);
            RayTraceResult bHit = world.rayTraceBlocks(cur, dir, stepPerTick, FluidCollisionMode.NEVER, true);
            RayTraceResult eHit = world.rayTraceEntities(cur, dir, stepPerTick, 0.55,
                    e -> e instanceof Player t && t != player
                            && targetSession(session, t) != null
                            && targetSession(session, t).team != session.team);

            if (eHit != null && eHit.getHitEntity() instanceof Player directTarget) {
                task.cancel();
                Location hitLoc = eHit.getHitPosition().toLocation(world);
                PlayerSession ts = targetSession(session, directTarget);
                if (ts != null) {
                    match.damage(ts, directDmg, player);
                    world.playSound(hitLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.5f);
                }
                detonateBlasterPop(match, hitLoc, session, paintRadius * 0.9, splashRadius * 0.8, splashDmg * 0.5, directTarget.getUniqueId());
                return;
            }
            if (bHit != null && bHit.getHitPosition() != null) {
                task.cancel();
                Location hitLoc = bHit.getHitPosition().toLocation(world);
                detonateBlasterPop(match, hitLoc, session, paintRadius * 0.85, splashRadius * 0.85, splashDmg, null);
                return;
            }

            cur.add(step);
            world.spawnParticle(Particle.DUST, cur, 5, 0.14, 0.14, 0.14, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.45f));

            if (tick[0] >= maxTicks) {
                task.cancel();
                // Authentic Blaster mid-air pop at exact range!
                detonateBlasterPop(match, cur.clone(), session, paintRadius, splashRadius, splashDmg, null);
            }
        }, 1L, 1L);
    }

    private void detonateBlasterPop(Match match, Location center, PlayerSession shooter,
                                    double paintRadius, double splashRadius, double splashDmg, UUID skipDirect) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        paintAt(center.getBlock(), shooter, paintRadius);
        world.spawnParticle(Particle.DUST, center, 42, splashRadius * 0.45, splashRadius * 0.45, splashRadius * 0.45, 0,
                new Particle.DustOptions(shooter.team.inkColor(), 1.5f));
        world.spawnParticle(Particle.EXPLOSION, center, 1);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
        for (PlayerSession target : match.sessions().values()) {
            if (target.team == shooter.team || !target.alive || !target.player.isOnline()) continue;
            if (skipDirect != null && skipDirect.equals(target.uuid)) continue;
            double dist = target.player.getLocation().add(0, 1, 0).distance(center);
            if (dist <= splashRadius + 0.6) {
                double factor = Math.max(0.45, 1.0 - dist / (splashRadius + 0.9));
                match.damage(target, splashDmg * factor, shooter.player);
            }
        }
    }

    /** Slosher: gravity-arcing ink wave over cover (Tri-Slosher 3-way fan, Dread Wringer double slosh). */
    private void launchSlosherWave(Player player, PlayerSession session, WeaponType weapon) {
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        boolean tri = weapon.id().contains("tri_slosher");
        boolean dread = weapon.id().contains("dread_wringer");
        double[] angles = tri ? new double[]{-0.22, 0.0, 0.22} : new double[]{0.0};
        int waves = dread ? 2 : 1;

        for (int w = 0; w < waves; w++) {
            long delay = w * 4L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!plugin.games().isActiveMatch(match) || !session.alive || !player.isOnline()) return;
                Location eye = player.getEyeLocation();
                Vector baseDir = eye.getDirection().clone().normalize();
                World world = eye.getWorld();
                world.playSound(eye, Sound.ENTITY_PLAYER_SPLASH, 0.7f, 1.35f);
                for (double ang : angles) {
                    Vector dir = rotateY(baseDir, ang);
                    runGravityInkArc(match, player, session, eye.clone(), dir.multiply(0.95).add(new Vector(0, 0.34, 0)),
                            weapon.damage() * (tri ? 0.85 : (dread ? 0.62 : 1.0)),
                            effectiveProjectilePaint(weapon) * (tri ? 0.80 : 0.90), 18);
                }
            }, delay);
        }
    }

    /** Bloblobber bouncing bubble! */
    private void launchBouncingBubble(Player player, PlayerSession session, WeaponType weapon, Match match) {
        Location eye = player.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(0.82).add(new Vector(0, 0.18, 0));
        World world = eye.getWorld();
        world.playSound(eye, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.7f, 1.4f);
        Location pos = eye.clone();
        int[] bounces = {0};
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 28) {
                task.cancel();
                return;
            }
            vel.setY(vel.getY() - 0.065);
            Location next = pos.clone().add(vel);
            if (next.getBlock().getType().isSolid()) {
                paintAt(next.getBlock(), session, 1.0);
                if (bounces[0] < 3) {
                    bounces[0]++;
                    vel.setY(Math.abs(vel.getY()) * 0.75 + 0.16);
                    world.playSound(pos, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.5f, 1.5f);
                } else {
                    task.cancel();
                    return;
                }
            } else {
                pos.add(vel);
            }
            world.spawnParticle(Particle.DUST, pos, 4, 0.12, 0.12, 0.12, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.25f));
            for (PlayerSession target : match.sessions().values()) {
                if (target.team != session.team && target.alive && target.player.isOnline()
                        && target.player.getLocation().add(0, 1, 0).distanceSquared(pos) <= 1.2) {
                    match.damage(target, weapon.damage(), player);
                    task.cancel();
                    return;
                }
            }
        }, 1L, 1L);
    }

    private void runGravityInkArc(Match match, Player player, PlayerSession session, Location start,
                                  Vector velocity, double damage, double paintRadius, int maxTicks) {
        World world = start.getWorld();
        Location pos = start.clone();
        Vector vel = velocity.clone();
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > maxTicks) {
                task.cancel();
                return;
            }
            vel.setY(vel.getY() - 0.085);
            Location next = pos.clone().add(vel);
            if (ticks[0] % 2 == 0) {
                paintAt(pos.getBlock(), session, Math.max(0.8, paintRadius * 0.62));
            }
            world.spawnParticle(Particle.DUST, pos, 7, 0.2, 0.18, 0.2, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.35f));

            for (PlayerSession target : match.sessions().values()) {
                if (target.team != session.team && target.alive && target.player.isOnline()
                        && target.player.getLocation().add(0, 1, 0).distanceSquared(next) <= 2.2) {
                    match.damage(target, damage, player);
                    paintAt(target.player.getLocation().subtract(0, 1, 0).getBlock(), session, paintRadius);
                    world.playSound(next, Sound.ENTITY_SLIME_SQUISH, 0.7f, 1.3f);
                    task.cancel();
                    return;
                }
            }
            if (next.getBlock().getType().isSolid()) {
                paintAt(next.getBlock(), session, paintRadius);
                world.spawnParticle(Particle.SPLASH, next, 18, 0.6, 0.3, 0.6, 0.05);
                world.playSound(next, Sound.ENTITY_SPLASH_POTION_BREAK, 0.6f, 1.4f);
                task.cancel();
                return;
            }
            pos.add(vel);
        }, 1L, 1L);
    }

    // ------------------------------------------------------------------
    // All 14 Distinct Splatoon 3 Sub Weapons (Video-Matched Paint & Mechanics!)
    // ------------------------------------------------------------------

    /** Called on Right-Click when holding a chargeable Sub Weapon (Curling Bomb / Fizzy Bomb). */
    public void onSubWeaponPress(Player player, PlayerSession session, boolean leftClick) {
        Match match = plugin.games().matchOf(player);
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        SubWeapon sub = session.weapon.subWeapon();
        if (leftClick || (sub != SubWeapon.CURLING_BOMB && sub != SubWeapon.FIZZY_BOMB)) {
            throwBomb(player, session);
            return;
        }
        Settings settings = plugin.settings();
        long now = System.currentTimeMillis();
        long cooldown = subCooldownMs(settings, session.weapon);
        long left = cooldown - (now - session.lastBombAt);
        if (left > 0) {
            player.sendActionBar(Component.text(sub.displayName() + " はあと "
                    + (left / 1000 + 1) + " 秒", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.7f);
            return;
        }
        double cost = subInkCost(settings, session);
        if (session.ink < cost) {
            player.sendActionBar(Component.text("インクが足りない！", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.6f);
            return;
        }
        if (!session.subCharging) {
            session.subCharging = true;
            session.subChargeStartedAt = now;
            session.subChargePoints = 0.0;
            session.subChargeStage = 0;
            session.subShakeLastLoc = player.getLocation().clone();
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.2f);
        }
    }

    /** Per-tick charge progression for Fizzy Bomb (0→1→2 stages, movement/jump shakes faster!) & Curling Bomb. */
    private void tickSubCharge(Player player, PlayerSession session, boolean subHandRaised, long now) {
        SubWeapon sub = session.weapon.subWeapon();
        if (sub != SubWeapon.CURLING_BOMB && sub != SubWeapon.FIZZY_BOMB) {
            session.subCharging = false;
            return;
        }
        if (subHandRaised) {
            if (!session.subCharging) {
                onSubWeaponPress(player, session, false);
                if (!session.subCharging) return;
            }
            if (sub == SubWeapon.FIZZY_BOMB) {
                // Base passive charge + movement/jump/camera shake bonus (just like real Splatoon 3 Fizzy Bomb!)
                double gain = 2.6; // ~1.9s passive to stage 2; ~0.85s when shaking/moving/jumping!
                Location cur = player.getLocation();
                if (session.subShakeLastLoc != null && session.subShakeLastLoc.getWorld() == cur.getWorld()) {
                    double move = cur.distance(session.subShakeLastLoc);
                    double yawDelta = Math.abs(cur.getYaw() - session.subShakeLastLoc.getYaw());
                    if (yawDelta > 180.0) yawDelta = 360.0 - yawDelta;
                    if (move > 0.08) gain += Math.min(4.5, move * 14.0);
                    if (yawDelta > 8.0) gain += Math.min(3.5, yawDelta * 0.14);
                    if (!player.isOnGround()) gain += 2.2;
                }
                session.subShakeLastLoc = cur.clone();
                session.subChargePoints = Math.min(100.0, session.subChargePoints + gain);
                int nextStage = session.subChargePoints >= 100.0 ? 2 : (session.subChargePoints >= 50.0 ? 1 : 0);
                if (nextStage > session.subChargeStage) {
                    session.subChargeStage = nextStage;
                    player.playSound(cur, Sound.BLOCK_NOTE_BLOCK_PLING, 0.85f, nextStage == 2 ? 2.0f : 1.55f);
                    player.getWorld().spawnParticle(Particle.DUST, cur.clone().add(0, 1.2, 0), 10,
                            0.3, 0.25, 0.3, 0, new Particle.DustOptions(session.team.inkColor(), 1.25f));
                }
                if (player.getTicksLived() % 3 == 0) {
                    String label = switch (session.subChargeStage) {
                        case 2 -> "★ タンサンボム 2段ため MAX! (3連発 / 約36pt)";
                        case 1 -> "タンサンボム 1段ため (2連発 / 約25pt) — 移動で加速!";
                        default -> "タンサンボム ため中 (0段: 1発 / 15pt) — 移動・ジャンプで加速!";
                    };
                    player.sendActionBar(Component.text(label,
                            session.subChargeStage == 2 ? NamedTextColor.GOLD : session.team.rgbTextColor(),
                            TextDecoration.BOLD));
                }
            } else {
                // Curling Bomb hold-to-charge: longer hold = shorter slide distance + BIGGER explosion (~27pt total!)
                long held = Math.max(0L, now - session.subChargeStartedAt);
                double ratio = Math.min(1.0, held / 1600.0);
                session.subChargePoints = ratio * 100.0;
                if (player.getTicksLived() % 3 == 0) {
                    int bars = (int) Math.round(ratio * 5);
                    player.sendActionBar(Component.text("カーリングボム ため: ["
                                    + "■".repeat(bars) + "□".repeat(5 - bars) + "] "
                                    + (ratio >= 0.85 ? "短距離・大爆発!" : "離して発射"),
                            session.team.rgbTextColor(), TextDecoration.BOLD));
                    player.getWorld().spawnParticle(Particle.DUST, player.getLocation().add(0, 0.9, 0), 4,
                            0.25, 0.15, 0.25, 0, new Particle.DustOptions(session.team.inkColor(), 1.15f));
                }
                // Auto-release after 2.4s max hold so fuse never explodes in hand unexpectedly
                if (held >= 2400L) {
                    session.subCharging = false;
                    throwBombCharged(player, session, 1.0, 2);
                }
            }
        } else if (session.subCharging) {
            double ratio = Math.max(0.0, Math.min(1.0, session.subChargePoints / 100.0));
            int stage = session.subChargeStage;
            session.subCharging = false;
            session.subChargeStartedAt = 0L;
            session.subChargePoints = 0.0;
            session.subChargeStage = 0;
            session.subShakeLastLoc = null;
            throwBombCharged(player, session, ratio, stage);
        }
    }

    public void throwBomb(Player player, PlayerSession session) {
        throwBombCharged(player, session, 0.0, 0);
    }

    private void throwBombCharged(Player player, PlayerSession session, double curlingRatio, int fizzyStage) {
        Match match = plugin.games().matchOf(player);
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        Settings settings = plugin.settings();
        SubWeapon sub = session.weapon.subWeapon();
        if (sub == SubWeapon.TORPEDO && Boolean.TRUE.equals(activeTorpedoes.get(session.uuid))) {
            player.sendActionBar(Component.text("トーピードは同時に1個まで！", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.7f);
            return;
        }
        long now = System.currentTimeMillis();
        long cooldown = subCooldownMs(settings, session.weapon);
        long left = cooldown - (now - session.lastBombAt);
        if (left > 0) {
            player.sendActionBar(Component.text(sub.displayName() + " はあと "
                    + (left / 1000 + 1) + " 秒", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.7f);
            return;
        }
        double cost = subInkCost(settings, session);
        if (session.ink < cost) {
            player.sendActionBar(Component.text("インクが足りない！", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.6f);
            return;
        }
        session.lastBombAt = now;
        session.ink = Math.max(0, session.ink - cost);
        session.charging = false;
        session.chargeStartedAt = 0L;

        String label = sub == SubWeapon.FIZZY_BOMB
                ? sub.displayName() + " (" + (fizzyStage == 0 ? "ためなし" : fizzyStage + "段ため") + ")！"
                : sub == SubWeapon.CURLING_BOMB && curlingRatio >= 0.35
                ? sub.displayName() + " (ため発射)！"
                : sub.displayName() + "！";
        player.sendActionBar(Component.text(label, session.team.rgbTextColor(), TextDecoration.BOLD));

        switch (sub) {
            case INK_MINE -> placeInkMine(player, session, sub);
            case SQUID_BEAKON -> placeSquidBeakon(player, session, sub);
            case ANGLE_SHOOTER -> fireAngleShooter(player, session, sub);
            case CURLING_BOMB -> launchCurlingBomb(player, session, sub, curlingRatio);
            case TORPEDO -> launchTorpedo(player, session, sub);
            case FIZZY_BOMB -> launchFizzyProjectile(player, session, sub, fizzyStage);
            default -> launchSubProjectile(player, session, sub);
        }
    }

    private void launchFizzyProjectile(Player player, PlayerSession session, SubWeapon sub, int stage) {
        Snowball sb = spawnSubProjectileEntity(player, session, sub);
        fizzyStages.put(sb.getUniqueId(), Math.max(0, Math.min(2, stage)));
    }

    private void launchSubProjectile(Player player, PlayerSession session, SubWeapon sub) {
        spawnSubProjectileEntity(player, session, sub);
    }

    private Snowball spawnSubProjectileEntity(Player player, PlayerSession session, SubWeapon sub) {
        Location eye = player.getEyeLocation();
        Snowball snowball = player.getWorld().spawn(eye, Snowball.class);
        snowball.setShooter(player);
        snowball.setItem(plugin.weapons().createSubItem(sub, session.team));
        Vector velocity = eye.getDirection().clone().normalize().multiply(sub.velocity()).add(new Vector(0, sub.arc(), 0));
        snowball.setVelocity(velocity);
        snowball.getPersistentDataContainer().set(plugin.bombKey(), PersistentDataType.STRING, session.team.name());
        snowball.getPersistentDataContainer().set(plugin.subKey(), PersistentDataType.STRING, sub.id());
        player.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.8f, 1.0f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            fizzyStages.remove(snowball.getUniqueId());
            if (!snowball.isDead()) snowball.remove();
        }, 100L);
        return snowball;
    }

    public void handleProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        String raw = projectile.getPersistentDataContainer().get(plugin.bombKey(), PersistentDataType.STRING);
        if (raw == null) {
            return;
        }
        event.setCancelled(true);
        GameTeam team;
        try {
            team = GameTeam.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            projectile.remove();
            return;
        }
        SubWeapon sub = SubWeapon.byId(projectile.getPersistentDataContainer()
                .get(plugin.subKey(), PersistentDataType.STRING));
        if (sub == null) {
            sub = SubWeapon.SPLAT_BOMB;
        }
        Integer fStage = fizzyStages.remove(projectile.getUniqueId());
        Location center = impactCenter(event, projectile);
        Vector vel = projectile.getVelocity().clone();
        Player shooter = projectile.getShooter() instanceof Player player ? player : null;
        Match match = shooter != null ? plugin.games().matchOf(shooter) : plugin.games().matchAt(center);
        projectile.remove();

        if (match == null || match.state() != Match.State.PLAYING) {
            return;
        }
        PlayerSession shooterSession = shooter != null ? match.session(shooter) : null;

        switch (sub) {
            case SPLAT_BOMB -> runTimedBomb(match, center, vel, team, shooterSession, sub, 20, 2.35);   // 22pt, brief roll + 1.0s fuse!
            case SUCTION_BOMB -> runTimedBomb(match, center, vel, team, shooterSession, sub, 40, 2.78); // 30pt, sticky 2.0s fuse!
            case BURST_BOMB -> explodeSubRadius(match, center, team, shooterSession, sub, 1.80, 1.0);   // 15pt, instant impact pop!
            case AUTOBOMB -> runAutobombWalker(match, center, team, shooterSession, sub);               // 15pt, walks & chases enemy!
            case SPRINKLER -> runSprinkler(match, center, team, shooterSession);                        // 4pt plant -> ~47pt 3-phase decay!
            case SPLASH_WALL -> runSplashWall(match, center, vel, team, shooterSession);                // 1pt narrow strip + blocking curtain!
            case POINT_SENSOR -> runPointSensor(match, center, team, shooterSession, sub);              // 0pt sonar dome!
            case TOXIC_MIST -> runToxicMist(match, center, team, shooterSession, sub);                  // 0pt lingering mist!
            case FIZZY_BOMB -> runFizzyBomb(match, center, vel, team, shooterSession, sub, fStage == null ? 0 : fStage); // 15/25/36pt!
            default -> explodeSubRadius(match, center, team, shooterSession, sub, 2.2, 1.0);
        }
    }

    /**
     * 6th: Splat Bomb (22pt — brief floor roll + 1.0s fuse) &
     * 4th: Suction Bomb (30pt — sticks to any surface + 2.0s fuse).
     */
    private void runTimedBomb(Match match, Location impact, Vector vel, GameTeam team, PlayerSession shooter,
                              SubWeapon sub, int fuseTicks, double paintRadius) {
        World world = impact.getWorld();
        if (world == null) return;
        boolean suction = (sub == SubWeapon.SUCTION_BOMB);
        world.playSound(impact, suction ? Sound.ENTITY_SLIME_SQUISH : Sound.BLOCK_STONE_HIT, 0.8f, suction ? 0.9f : 1.3f);

        Location anchor = impact.clone();
        Vector rollVel = suction ? new Vector(0, 0, 0) : vel.clone().setY(0).multiply(0.32);
        ArmorStand visual = spawnSubVisualStand(anchor, sub, team);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING) {
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            ticks[0] += 2;
            // Splat Bomb gently rolls along floor for first 8 ticks before stopping!
            if (!suction && ticks[0] <= 8 && rollVel.lengthSquared() > 0.004) {
                Location next = anchor.clone().add(rollVel);
                if (!next.clone().add(0, 0.2, 0).getBlock().getType().isSolid()) {
                    anchor.add(rollVel);
                    if (!anchor.clone().add(0, -0.35, 0).getBlock().getType().isSolid()
                            && anchor.getY() > match.arena().floorY()) {
                        anchor.add(0, -0.35, 0);
                    }
                    if (visual != null && !visual.isDead()) {
                        visual.teleport(anchor.clone().add(0, -1.2, 0));
                    }
                }
                rollVel.multiply(0.55);
            }
            double progress = (double) ticks[0] / fuseTicks;
            double ringRad = 0.65 + progress * (paintRadius * 0.68);
            Particle.DustOptions dust = new Particle.DustOptions(
                    progress > 0.7 ? org.bukkit.Color.WHITE : team.inkColor(), 1.15f);
            for (int i = 0; i < 8; i++) {
                double a = i * (Math.PI * 2.0 / 8.0) + ticks[0] * 0.25;
                world.spawnParticle(Particle.DUST, anchor.clone().add(Math.cos(a) * ringRad, 0.15, Math.sin(a) * ringRad),
                        1, 0, 0, 0, 0, dust);
            }
            if (ticks[0] % 8 == 0 || progress > 0.75) {
                world.playSound(anchor, Sound.BLOCK_NOTE_BLOCK_HAT, 0.55f, (float) (1.1 + progress * 0.9));
            }
            if (ticks[0] >= fuseTicks) {
                task.cancel();
                if (visual != null && !visual.isDead()) visual.remove();
                explodeSubRadius(match, anchor, team, shooter, sub, paintRadius, 1.0);
            }
        }, 2L, 2L);
    }

    /**
     * 5th: Curling Bomb (~27pt whether uncharged OR charged!).
     * Uncharged (ratio=0): slides FAR (~18m) with narrow trail + smaller end blast (r=1.75).
     * Charged (ratio=1): slides SHORT (~7m) with HUGE end blast (r=2.95) & higher damage!
     */
    private void launchCurlingBomb(Player player, PlayerSession session, SubWeapon sub, double chargeRatio) {
        Match match = plugin.games().matchOf(player);
        if (match == null) return;
        double ratio = Math.max(0.0, Math.min(1.0, chargeRatio));
        int slideTicks = (int) Math.round(34 - ratio * 21); // 34 ticks (~18m) uncharged -> 13 ticks (~7m) charged
        int fuseAfterStop = Math.max(5, (int) Math.round(12 - ratio * 6));
        double finalPaintRadius = 1.75 + ratio * 1.20;      // 1.75 uncharged -> 2.95 charged (total stays ~27pt!)
        double dmgMult = 1.0 + ratio * 0.30;

        Location pos = player.getLocation().clone().add(0, 0.15, 0);
        Vector dir = horizontalDirection(player).multiply(0.56);
        World world = pos.getWorld();
        ArmorStand visual = spawnSubVisualStand(pos, sub, session.team);
        world.playSound(pos, Sound.BLOCK_GLASS_PLACE, 0.8f, (float) (1.35 - ratio * 0.35));

        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING) {
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            ticks[0]++;
            if (ticks[0] <= slideTicks) {
                Location nextX = pos.clone().add(dir.getX(), 0.25, 0);
                if (nextX.getBlock().getType().isSolid()) {
                    dir.setX(-dir.getX());
                    world.playSound(pos, Sound.BLOCK_SLIME_BLOCK_HIT, 0.7f, 1.5f);
                }
                Location nextZ = pos.clone().add(0, 0.25, dir.getZ());
                if (nextZ.getBlock().getType().isSolid()) {
                    dir.setZ(-dir.getZ());
                    world.playSound(pos, Sound.BLOCK_SLIME_BLOCK_HIT, 0.7f, 1.5f);
                }
                pos.add(dir);
                if (!pos.clone().add(0, -0.35, 0).getBlock().getType().isSolid() && pos.getY() > match.arena().floorY()) {
                    pos.add(0, -0.35, 0);
                }
                if (visual != null && !visual.isDead()) {
                    visual.teleport(pos.clone().add(0, -1.2, 0));
                }
                if (ticks[0] % 2 == 0) {
                    paintAt(pos.getBlock().getRelative(0, -1, 0), session, 0.95);
                    world.spawnParticle(Particle.DUST, pos.clone().add(0, 0.2, 0), 5,
                            0.25, 0.08, 0.25, 0, new Particle.DustOptions(session.team.inkColor(), 1.15f));
                }
            } else {
                if (ticks[0] % 3 == 0) {
                    world.playSound(pos, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.7f);
                    world.spawnParticle(Particle.DUST, pos.clone().add(0, 0.3, 0), 10,
                            0.6, 0.2, 0.6, 0, new Particle.DustOptions(org.bukkit.Color.WHITE, 1.2f));
                }
            }
            if (ticks[0] >= slideTicks + fuseAfterStop) {
                task.cancel();
                if (visual != null && !visual.isDead()) visual.remove();
                explodeSubRadius(match, pos, session.team, session, sub, finalPaintRadius, dmgMult);
            }
        }, 1L, 1L);
    }

    /** 9th: Autobomb (15pt — walks toward nearest enemy WITHOUT painting a trail, then explodes r=1.80!). */
    private void runAutobombWalker(Match match, Location start, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        World world = start.getWorld();
        if (world == null) return;
        Location pos = start.clone();
        ArmorStand visual = spawnSubVisualStand(pos, sub, team);
        world.playSound(pos, Sound.BLOCK_NOTE_BLOCK_BIT, 0.8f, 1.6f);

        int[] ticks = {0};
        int[] armCountdown = {-1};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING) {
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            ticks[0]++;
            if (armCountdown[0] > 0) {
                armCountdown[0]--;
                if (armCountdown[0] % 3 == 0) {
                    world.playSound(pos, Sound.BLOCK_NOTE_BLOCK_BELL, 0.65f, 1.8f);
                    world.spawnParticle(Particle.DUST, pos.clone().add(0, 0.3, 0), 10,
                            0.55, 0.2, 0.55, 0, new Particle.DustOptions(org.bukkit.Color.WHITE, 1.25f));
                }
                if (armCountdown[0] <= 0) {
                    task.cancel();
                    if (visual != null && !visual.isDead()) visual.remove();
                    explodeSubRadius(match, pos, team, shooter, sub, 1.80, 1.0);
                }
                return;
            }

            Player target = nearestEnemyFrom(pos, team, 14.0);
            if (target != null) {
                Vector toEnemy = target.getLocation().toVector().subtract(pos.toVector()).setY(0);
                double dist = toEnemy.length();
                if (dist <= 2.1) {
                    armCountdown[0] = 12;
                    return;
                }
                Vector step = toEnemy.normalize().multiply(0.32);
                Location next = pos.clone().add(step);
                if (!next.clone().add(0, 0.3, 0).getBlock().getType().isSolid()) {
                    pos.add(step);
                } else if (!next.clone().add(0, 1.2, 0).getBlock().getType().isSolid()) {
                    pos.add(step).add(0, 1.0, 0);
                }
                if (!pos.clone().add(0, -0.35, 0).getBlock().getType().isSolid() && pos.getY() > match.arena().floorY()) {
                    pos.add(0, -0.4, 0);
                }
                if (visual != null && !visual.isDead()) {
                    Location vLoc = pos.clone().add(0, -1.2, 0);
                    vLoc.setDirection(step);
                    visual.teleport(vLoc);
                }
                if (ticks[0] % 4 == 0) {
                    world.playSound(pos, Sound.ENTITY_CHICKEN_STEP, 0.5f, 1.6f);
                    world.spawnParticle(Particle.DUST, pos.clone().add(0, 0.2, 0), 4,
                            0.2, 0.1, 0.2, 0, new Particle.DustOptions(team.inkColor(), 1.0f));
                }
            }
            if (ticks[0] >= 55) {
                armCountdown[0] = 10;
            }
        }, 2L, 2L);
    }

    /**
     * 7th: Ink Mine (planting = tiny 1-block center dot [2 mines ≈ 1pt] + circular detection ring;
     * detonation = 18pt blast [r=2.05] + 8s enemy marking; max 2 active).
     */
    private void placeInkMine(Player player, PlayerSession session, SubWeapon sub) {
        Location anchor = player.getLocation().clone();
        World world = anchor.getWorld();
        // Tiny 1-block center dot only (2 planted mines ≈ 1pt, matching the video!)
        paintAt(anchor.getBlock().getRelative(0, -1, 0), session, 0.45);
        world.playSound(anchor, Sound.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON, 0.8f, 1.2f);

        List<Location> mines = activeMines.computeIfAbsent(session.uuid, k -> new ArrayList<>());
        if (mines.size() >= 2) {
            Location oldest = mines.removeFirst();
            Match m = plugin.games().matchOf(player);
            if (m != null) explodeSubRadius(m, oldest, session.team, session, sub, 2.05, 1.0);
        }
        mines.add(anchor);

        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Match match = plugin.games().matchOf(player);
            if (match == null || match.state() != Match.State.PLAYING || !mines.contains(anchor) || ++ticks[0] > 200) {
                mines.remove(anchor);
                task.cancel();
                return;
            }
            // Team-only circular detection ring preview (just like Splatoon 3 dotted circle!)
            if (ticks[0] % 5 == 0) {
                Particle.DustOptions ringDust = new Particle.DustOptions(session.team.inkColor(), 0.75f);
                for (PlayerSession ally : match.sessions().values()) {
                    if (ally.team == session.team && ally.player.isOnline()) {
                        for (int i = 0; i < 8; i++) {
                            double a = i * (Math.PI / 4.0) + ticks[0] * 0.12;
                            ally.player.spawnParticle(Particle.DUST,
                                    anchor.clone().add(Math.cos(a) * 2.2, 0.10, Math.sin(a) * 2.2),
                                    1, 0, 0, 0, 0, ringDust);
                        }
                    }
                }
            }
            for (PlayerSession enemy : match.sessions().values()) {
                if (enemy.team == session.team || !enemy.alive || !enemy.player.isOnline()) continue;
                if (enemy.player.getLocation().distanceSquared(anchor) <= 7.8) {
                    mines.remove(anchor);
                    task.cancel();
                    world.playSound(anchor, Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.9f);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (plugin.games().isActiveMatch(match) && match.state() == Match.State.PLAYING) {
                            explodeSubRadius(match, anchor, session.team, session, sub, 2.05, 1.0);
                            match.glow(enemy, 160);
                        }
                    }, 8L);
                    return;
                }
            }
        }, 4L, 4L);
    }

    /**
     * 1st: Sprinkler (plant = 4pt [r=1.05]; full 3-phase High → Medium → Low spray ≈ 47pt — #1 in Splatoon 3!).
     * Max 1 per player; replacing cleanly cancels task AND removes old visual stand.
     */
    private void runSprinkler(Match match, Location center, GameTeam team, PlayerSession shooter) {
        World world = center.getWorld();
        if (world == null) return;
        if (shooter != null) {
            ActiveSprinkler prev = activeSprinklers.remove(shooter.uuid);
            if (prev != null) prev.cancel();
        }
        // Landing splash = ~4pt
        paintAtOrTeam(center.getBlock(), shooter, team, 1.05);
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 0.8f, 1.5f);
        ArmorStand visual = spawnSubVisualStand(center, SubWeapon.SPRINKLER, team);

        int[] ticks = {0}; // runs every 5 ticks (0.25s): High 0..5s (1..20), Medium 5..20s (21..80), Low 20..35s (81..140)
        Bukkit.getScheduler().runTaskTimer(plugin, t -> {
            if (ticks[0] == 0 && shooter != null) {
                activeSprinklers.put(shooter.uuid, new ActiveSprinkler(t.getTaskId(), visual));
            }
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 140) {
                if (visual != null && !visual.isDead()) visual.remove();
                t.cancel();
                return;
            }
            // Phase decay: High (every 0.25s, r up to 3.4m), Medium (every 0.5s, r up to 2.5m), Low (every 1.25s, r up to 1.4m)
            double minDist, maxDist, dropPaint;
            int droplets;
            if (ticks[0] <= 20) {
                // Phase 1: High intensity (first 5s)
                minDist = 0.9; maxDist = 3.4; dropPaint = 1.15; droplets = 2;
            } else if (ticks[0] <= 80) {
                // Phase 2: Medium intensity (5s..20s)
                if (ticks[0] % 2 != 0) return;
                minDist = 0.7; maxDist = 2.5; dropPaint = 1.05; droplets = 2;
            } else {
                // Phase 3: Weakest drip (20s..35s)
                if (ticks[0] % 5 != 0) return;
                minDist = 0.5; maxDist = 1.45; dropPaint = 0.85; droplets = 1;
            }
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (int d = 0; d < droplets; d++) {
                double angle = ticks[0] * 0.85 + d * Math.PI + rnd.nextDouble() * 0.45;
                double dist = minDist + rnd.nextDouble() * (maxDist - minDist);
                Location drop = center.clone().add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
                paintAtOrTeam(drop.getBlock(), shooter, team, dropPaint);
                world.spawnParticle(Particle.DUST, drop.clone().add(0, 0.25, 0), 4, 0.18, 0.12, 0.18, 0,
                        new Particle.DustOptions(team.inkColor(), 1.05f));
            }
            world.spawnParticle(Particle.SPLASH, center.clone().add(0, 0.5, 0), 6, 0.45, 0.25, 0.45, 0.04);
        }, 5L, 5L);
    }

    /**
     * 11th: Splash Wall (1pt — paints ONLY a thin straight strip directly under the falling ink curtain!).
     */
    private void runSplashWall(Match match, Location center, Vector throwVel, GameTeam team, PlayerSession shooter) {
        World world = center.getWorld();
        if (world == null) return;
        Vector forward = throwVel.clone().setY(0);
        if (forward.lengthSquared() < 0.001) forward = new Vector(0, 0, 1);
        final Vector wallForward = forward.normalize();
        final Vector wallAxis = new Vector(-wallForward.getZ(), 0, wallForward.getX());

        // Authentic 1pt thin straight strip directly underneath the Splash Wall bar!
        for (double lat = -1.4; lat <= 1.41; lat += 0.95) {
            Location strip = center.clone().add(wallAxis.clone().multiply(lat));
            paintAtOrTeam(strip.getBlock(), shooter, team, 0.45);
        }
        world.playSound(center, Sound.BLOCK_GLASS_PLACE, 0.9f, 1.2f);
        ArmorStand visual = spawnSubVisualStand(center, SubWeapon.SPLASH_WALL, team);

        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 32) {
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), 1.35f);
            for (double lat = -1.75; lat <= 1.76; lat += 0.55) {
                for (double y = 0.2; y <= 2.1; y += 0.50) {
                    Location pt = center.clone().add(wallAxis.clone().multiply(lat)).add(0, y, 0);
                    world.spawnParticle(Particle.DUST, pt, 1, 0.04, 0.06, 0.04, 0, dust);
                }
            }
            long now = System.currentTimeMillis();
            for (PlayerSession ps : match.sessions().values()) {
                if (!ps.alive || !ps.player.isOnline()) continue;
                Vector rel = ps.player.getLocation().toVector().subtract(center.toVector());
                double alongWall = Math.abs(rel.dot(wallAxis));
                double perpWall = Math.abs(rel.dot(wallForward));
                if (ps.team == team && alongWall <= 2.4 && perpWall <= 2.4) {
                    ps.shieldUntil = Math.max(ps.shieldUntil, now + 500L);
                } else if (ps.team != team && alongWall <= 2.0 && perpWall <= 1.2 && Math.abs(rel.getY()) <= 2.2) {
                    match.damage(ps, 2.5, shooter == null ? null : shooter.player, true);
                    Vector push = wallForward.clone().multiply(rel.dot(wallForward) >= 0 ? 0.45 : -0.45).setY(0.15);
                    ps.player.setVelocity(push);
                }
            }
        }, 2L, 4L);
    }

    /** 14th: Point Sensor (0pt paint — expanding sonar dome marking all enemies inside for 8s). */
    private void runPointSensor(Match match, Location center, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        World world = center.getWorld();
        if (world == null) return;
        double maxRadius = plugin.settings().bombRadius * sub.radiusMultiplier();
        world.playSound(center, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.75f);
        int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || ++step[0] > 8) {
                task.cancel();
                return;
            }
            double r = maxRadius * (step[0] / 8.0);
            Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), 1.2f);
            for (int i = 0; i < 18; i++) {
                double a = i * (Math.PI * 2.0 / 18.0);
                world.spawnParticle(Particle.DUST, center.clone().add(Math.cos(a) * r, 0.5, Math.sin(a) * r), 1, 0, 0, 0, 0, dust);
            }
            for (PlayerSession target : match.sessions().values()) {
                if (target.team == team || !target.alive || !target.player.isOnline()) continue;
                if (target.player.getLocation().distance(center) <= r + 0.8) {
                    match.glow(target, 160);
                    target.player.sendActionBar(Component.text("ポイントセンサーにマーキングされた！", NamedTextColor.YELLOW));
                }
            }
        }, 1L, 2L);
    }

    /** 14th: Toxic Mist (0pt paint — lingering swirling mist dome slowing enemies & draining ink). */
    private void runToxicMist(Match match, Location center, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        World world = center.getWorld();
        if (world == null) return;
        double radius = plugin.settings().bombRadius * sub.radiusMultiplier();
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 0.65f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 25) {
                task.cancel();
                return;
            }
            world.spawnParticle(Particle.WITCH, center.clone().add(0, 0.9, 0), 22,
                    radius * 0.45, 0.65, radius * 0.45, 0.01);
            for (PlayerSession target : match.sessions().values()) {
                if (target.team == team || !target.alive || !target.player.isOnline()) continue;
                if (target.player.getLocation().distance(center) <= radius) {
                    target.ink = Math.max(0, target.ink - 5.5);
                    target.player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 25, 1, true, false, false), true);
                }
            }
        }, 1L, 4L);
    }

    /** 14th: Squid Beakon (0pt / 3 Beakons ≈ 1pt — tiny single center dot, max 3, jumpable from Tactical Map). */
    private void placeSquidBeakon(Player player, PlayerSession session, SubWeapon sub) {
        Match activeMatch = plugin.games().matchOf(player);
        if (activeMatch == null) return;
        Location anchor = player.getLocation().clone();
        World world = anchor.getWorld();
        // Tiny center dot only (3 Beakons ≈ 1pt, matching the video!)
        paintAt(anchor.getBlock().getRelative(0, -1, 0), session, 0.40);
        world.playSound(anchor, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.5f);
        Match.Beakon beakon = activeMatch.registerBeakon(session, anchor);
        ArmorStand visual = spawnSubVisualStand(anchor, sub, session.team);
        player.sendActionBar(Component.text("ジャンプビーコンを設置！ 戦況マップから飛べます", NamedTextColor.YELLOW));

        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Match match = activeMatch;
            if (!plugin.games().isActiveMatch(activeMatch) || match.state() != Match.State.PLAYING
                    || !match.hasBeakon(beakon.id()) || ++ticks[0] > 90) {
                if (plugin.games().isActiveMatch(activeMatch)) activeMatch.removeBeakon(beakon.id());
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            world.spawnParticle(Particle.END_ROD, anchor.clone().add(0, 0.9, 0), 4, 0.25, 0.4, 0.25, 0.02);
            world.spawnParticle(Particle.DUST, anchor.clone().add(0, 0.2, 0), 6,
                    0.5, 0.1, 0.5, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
            for (PlayerSession enemy : match.sessions().values()) {
                if (enemy.team != session.team && enemy.alive && enemy.player.isOnline()
                        && enemy.player.getLocation().distanceSquared(anchor) <= 2.2) {
                    match.removeBeakon(beakon.id());
                    if (visual != null && !visual.isDead()) visual.remove();
                    world.playSound(anchor, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.2f);
                    enemy.player.sendActionBar(Component.text("敵のジャンプビーコンを破壊した！", NamedTextColor.GREEN));
                    task.cancel();
                    return;
                }
            }
        }, 10L, 10L);
    }

    /**
     * 3rd: Fizzy Bomb (Video exact scaling: Stage 0 = 1 hop [15pt], Stage 1 = 2 hops [25pt], Stage 2 = 3 hops [~36pt]!).
     */
    private void runFizzyBomb(Match match, Location center, Vector velocity, GameTeam team,
                              PlayerSession shooter, SubWeapon sub, int stage) {
        int hops = Math.max(1, Math.min(3, stage + 1)); // 0->1, 1->2, 2->3
        Vector horiz = velocity.clone().setY(0);
        if (horiz.lengthSquared() < 0.01) horiz = new Vector(0, 0, 1);
        horiz.normalize();
        double[] hopRadii = {1.80, 1.65, 1.85};
        for (int i = 0; i < hops; i++) {
            int hopIdx = i;
            Location hop = center.clone().add(horiz.clone().multiply(i * 2.15));
            long delay = i * 8L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.games().isActiveMatch(match) && match.state() == Match.State.PLAYING) {
                    explodeSubRadius(match, hop, team, shooter, sub, hopRadii[hopIdx], hopIdx == 0 ? 1.0 : 0.85);
                }
            }, delay);
        }
    }

    /**
     * 2nd: Torpedo (Untransformed floor/wall impact = 15pt single pop;
     * Mid-air enemy lock-on -> transforms, hovers, dives & bursts + 8 scattering droplets = ~38pt!).
     */
    private void launchTorpedo(Player player, PlayerSession session, SubWeapon sub) {
        Match match = plugin.games().matchOf(player);
        if (match == null) return;
        activeTorpedoes.put(session.uuid, Boolean.TRUE);
        Location pos = player.getEyeLocation().clone();
        Vector vel = pos.getDirection().clone().normalize().multiply(0.85).add(new Vector(0, 0.14, 0));
        World world = pos.getWorld();
        ArmorStand visual = spawnSubVisualStand(pos, sub, session.team);
        world.playSound(pos, Sound.ENTITY_SNOWBALL_THROW, 0.8f, 1.2f);

        int[] ticks = {0};
        Player[] locked = {null};
        int[] lockHoverTicks = {0};

        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 65) {
                activeTorpedoes.remove(session.uuid);
                if (visual != null && !visual.isDead()) visual.remove();
                task.cancel();
                return;
            }
            if (locked[0] == null) {
                vel.setY(vel.getY() - 0.028);
                pos.add(vel);
                Player found = nearestEnemyFrom(pos, session.team, 9.0);
                if (found != null && ticks[0] >= 4) {
                    locked[0] = found;
                    lockHoverTicks[0] = 9; // Mid-air transform & lock-on hover!
                    world.playSound(pos, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.8f);
                    found.sendActionBar(Component.text("⚠ トーピードが変形ロックオン！", NamedTextColor.RED, TextDecoration.BOLD));
                }
            } else if (lockHoverTicks[0] > 0) {
                lockHoverTicks[0]--;
                world.spawnParticle(Particle.END_ROD, pos, 6, 0.35, 0.35, 0.35, 0.02);
            } else {
                if (!locked[0].isOnline() || locked[0].isDead()) {
                    locked[0] = null;
                } else {
                    Vector dive = locked[0].getLocation().add(0, 0.8, 0).toVector().subtract(pos.toVector());
                    if (dive.lengthSquared() <= 2.2) {
                        task.cancel();
                        activeTorpedoes.remove(session.uuid);
                        if (visual != null && !visual.isDead()) visual.remove();
                        detonateTorpedo(match, pos, session.team, session, sub, true);
                        return;
                    }
                    pos.add(dive.normalize().multiply(0.95));
                }
            }

            if (visual != null && !visual.isDead()) {
                visual.teleport(pos.clone().add(0, -1.2, 0));
            }
            world.spawnParticle(Particle.DUST, pos, 4, 0.15, 0.15, 0.15, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.2f));
            if (pos.getBlock().getType().isSolid()) {
                task.cancel();
                activeTorpedoes.remove(session.uuid);
                if (visual != null && !visual.isDead()) visual.remove();
                // Untransformed impact -> 15pt single pop; Transformed dive impact -> ~38pt with 8 droplets!
                detonateTorpedo(match, pos, session.team, session, sub, locked[0] != null);
            }
        }, 1L, 1L);
    }

    private void detonateTorpedo(Match match, Location center, GameTeam team,
                                 PlayerSession shooter, SubWeapon sub, boolean transformed) {
        if (!transformed) {
            // Untransformed (変形前): 15pt single pop, NO scatter droplets!
            explodeSubRadius(match, center, team, shooter, sub, 1.80, 0.85);
            return;
        }
        // Transformed (変形後): main blast + 8 scattering ink droplets (~38pt total spread!)
        explodeSubRadius(match, center, team, shooter, sub, 2.05, 1.0);
        for (int i = 0; i < 8; i++) {
            double angle = i * (Math.PI / 4.0) + 0.2;
            double dist = (i % 2 == 0) ? 2.4 : 3.4;
            Location splash = center.clone().add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
            long delay = (i % 2 == 0) ? 5L : 8L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.games().isActiveMatch(match) && match.state() == Match.State.PLAYING) {
                    paintAtOrTeam(splash.getBlock(), shooter, team, 1.15);
                    splash.getWorld().spawnParticle(Particle.DUST, splash.clone().add(0, 0.3, 0),
                            8, 0.3, 0.18, 0.3, 0, new Particle.DustOptions(team.inkColor(), 1.05f));
                }
            }, delay);
        }
    }

    /** 10th: Angle Shooter (5pt — tight r=1.10 splash at hit/bounce points + wall ricochets + 4.5s marking tripwire). */
    private void fireAngleShooter(Player player, PlayerSession session, SubWeapon sub) {
        Match match = plugin.games().matchOf(player);
        if (match == null) return;
        Location origin = player.getEyeLocation().clone();
        Vector dir = origin.getDirection().clone().normalize();
        World world = origin.getWorld();
        world.playSound(origin, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.85f);

        List<Location[]> segments = new ArrayList<>();
        double remaining = 26.0;
        Location cur = origin.clone();

        for (int bounce = 0; bounce < 3 && remaining > 1.0; bounce++) {
            RayTraceResult bHit = world.rayTraceBlocks(cur, dir, remaining, FluidCollisionMode.NEVER, true);
            double segLen = (bHit != null && bHit.getHitPosition() != null)
                    ? cur.toVector().distance(bHit.getHitPosition()) : remaining;
            Location segEnd = cur.clone().add(dir.clone().multiply(segLen));
            segments.add(new Location[]{cur.clone(), segEnd.clone()});
            drawTrail(world, cur, segEnd.toVector(), session.team, true);
            if (bHit == null || bHit.getHitBlock() == null || bHit.getHitBlockFace() == null) {
                break;
            }
            // Authentic 5pt small round impact splash
            paintAt(bHit.getHitBlock(), session, 1.10);
            BlockFace face = bHit.getHitBlockFace();
            Vector normal = new Vector(face.getModX(), face.getModY(), face.getModZ());
            dir = dir.clone().subtract(normal.multiply(2.0 * dir.dot(normal))).normalize();
            cur = segEnd.clone().add(dir.clone().multiply(0.15));
            remaining -= segLen;
            world.playSound(segEnd, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.6f);
        }

        double dmg = plugin.settings().bombDamage * sub.damageMultiplier() * session.bombPowerMultiplier();
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!plugin.games().isActiveMatch(match) || match.state() != Match.State.PLAYING || ++ticks[0] > 22) {
                task.cancel();
                return;
            }
            Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 0.9f);
            for (Location[] seg : segments) {
                Vector delta = seg[1].toVector().subtract(seg[0].toVector());
                double len = delta.length();
                if (len < 0.2) continue;
                Vector u = delta.clone().normalize();
                for (double d = 0.5; d < len; d += 1.4) {
                    world.spawnParticle(Particle.DUST, seg[0].clone().add(u.clone().multiply(d)), 1, 0, 0, 0, 0, dust);
                }
                for (PlayerSession target : match.sessions().values()) {
                    if (target.team == session.team || !target.alive || !target.player.isOnline()) continue;
                    Vector toP = target.player.getLocation().add(0, 0.9, 0).toVector().subtract(seg[0].toVector());
                    double along = toP.dot(u);
                    if (along >= 0 && along <= len) {
                        double perp = toP.clone().subtract(u.clone().multiply(along)).length();
                        if (perp <= 0.95) {
                            match.glow(target, 160);
                            if (ticks[0] <= 2) {
                                match.damage(target, dmg, player, true);
                                world.playSound(target.player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.7f);
                            }
                        }
                    }
                }
            }
        }, 1L, 4L);
    }

    private void explodeSubRadius(Match match, Location center, GameTeam team,
                                  PlayerSession shooterSession, SubWeapon sub,
                                  double exactPaintRadius, double damageScale) {
        Settings settings = plugin.settings();
        World world = center.getWorld();
        if (world == null) return;
        Player shooter = shooterSession == null ? null : shooterSession.player;
        double power = shooterSession == null ? 1.0 : shooterSession.bombPowerMultiplier();
        double blastRadius = Math.min(4.2, settings.bombRadius * sub.radiusMultiplier() * power);
        double paintRadius = Math.min(3.3, exactPaintRadius * Math.min(1.20, power));

        int painted = paintAtOrTeam(center.getBlock(), shooterSession, team, paintRadius);
        if (painted == 0) {
            paintAtOrTeam(center.getBlock().getRelative(0, -1, 0), shooterSession, team, paintRadius);
        }
        for (PlayerSession session : match.sessions().values()) {
            if (session.team == team || !session.player.isOnline() || !session.alive) continue;
            double distance = session.player.getLocation().distance(center);
            if (distance > blastRadius + 0.8) continue;
            double factor = Math.max(0.35, 1.0 - distance / (blastRadius + 0.9));
            match.damage(session, settings.bombDamage * sub.damageMultiplier() * damageScale * factor * power, shooter, true);
            session.player.playSound(session.player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.7f, 1.0f);
        }

        Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), 1.35f);
        world.spawnParticle(Particle.EXPLOSION, center, 1);
        world.spawnParticle(Particle.DUST, center, 48, blastRadius * 0.45,
                blastRadius * 0.35, blastRadius * 0.45, 0, dust);
        world.spawnParticle(Particle.BLOCK, center, 20, 1.0, 0.5, 1.0, 0, team.inkBlock());
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, 1.15f);
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 0.9f, 1.4f);
    }

    private ArmorStand spawnSubVisualStand(Location loc, SubWeapon sub, GameTeam team) {
        World world = loc.getWorld();
        if (world == null) return null;
        ArmorStand stand = (ArmorStand) world.spawnEntity(loc.clone().add(0, -1.2, 0), EntityType.ARMOR_STAND);
        stand.setPersistent(false);
        stand.setVisible(false);
        stand.setMarker(true);
        stand.setGravity(false);
        stand.setInvulnerable(true);
        stand.setSilent(true);
        stand.setBasePlate(false);
        stand.setCanPickupItems(false);
        stand.getEquipment().setHelmet(plugin.weapons().createSubItem(sub, team));
        stand.getPersistentDataContainer().set(plugin.plazaSquidKey(), PersistentDataType.BYTE, (byte) 1);
        return stand;
    }

    // ------------------------------------------------------------------
    // Helpers & Balanced Stat Scaling
    // ------------------------------------------------------------------

    public static long subCooldownMs(Settings settings, WeaponType weapon) {
        SubWeapon sub = weapon == null ? SubWeapon.SPLAT_BOMB : weapon.subWeapon();
        return Math.max(400L, Math.round(settings.bombCooldownMs * sub.cooldownMultiplier()));
    }

    public static double subInkCost(Settings settings, PlayerSession session) {
        if (session == null) return settings.bombCost;
        return settings.bombCost * session.weapon.subWeapon().inkCostMultiplier()
                * session.bombInkCostMultiplier();
    }

    private PlayerSession targetSession(PlayerSession source, Player target) {
        Match match = plugin.games().matchOf(source.uuid);
        if (match == null || !match.contains(target.getUniqueId())) return null;
        return match.session(target);
    }

    private Player nearestEnemyFrom(Location origin, GameTeam ownTeam, double range) {
        Match match = plugin.games().matchAt(origin);
        if (match == null) return null;
        Player best = null;
        double bestDistSq = range * range;
        for (PlayerSession other : match.sessions().values()) {
            if (other.team == ownTeam || !other.alive || !other.player.isOnline()) continue;
            double d2 = other.player.getLocation().distanceSquared(origin);
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                best = other.player;
            }
        }
        return best;
    }

    private static Location impactCenter(ProjectileHitEvent event, Projectile projectile) {
        Block hitBlock = event.getHitBlock();
        Entity hitEntity = event.getHitEntity();
        if (hitBlock != null) {
            BlockFace face = event.getHitBlockFace();
            Location loc = hitBlock.getLocation().add(0.5, 0.5, 0.5);
            if (face != null) {
                loc.add(face.getModX() * 0.55, face.getModY() * 0.55, face.getModZ() * 0.55);
            }
            return loc;
        }
        if (hitEntity != null) return hitEntity.getLocation().add(0, 0.8, 0);
        return projectile.getLocation();
    }

    private static Vector horizontalDirection(Player player) {
        Vector dir = player.getEyeLocation().getDirection().clone().setY(0);
        if (dir.lengthSquared() < 0.0001) {
            double yaw = Math.toRadians(player.getLocation().getYaw());
            dir = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        return dir.normalize();
    }

    private static Vector rotateY(Vector v, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Vector(v.getX() * cos - v.getZ() * sin, v.getY(), v.getX() * sin + v.getZ() * cos).normalize();
    }

    private int paintAtOrTeam(Block block, PlayerSession session, GameTeam team, double radius) {
        return session != null ? paintAt(block, session, radius) : paintAt(block, team, radius);
    }

    private int paintAt(Block block, PlayerSession session, double radius) {
        if (block == null || session == null) return 0;
        Match pm = plugin.games().matchOf(session.uuid);
        int changed = (pm != null ? pm.arena() : plugin.arena()).paintAtOrBelow(block, session.team, radius);
        if (changed > 0) {
            session.paintedBlocks += changed;
            session.addSpecial(changed * 0.55);
        }
        return changed;
    }

    private int paintAt(Block block, GameTeam team, double radius) {
        if (block == null) return 0;
        return plugin.games().arenaAt(block.getLocation()).paintAtOrBelow(block, team, radius);
    }

    private void drawTrail(World world, Location from, Vector to, GameTeam team, boolean thick) {
        Vector direction = to.clone().subtract(from.toVector());
        double length = direction.length();
        if (length <= 0.001) return;
        direction.normalize();
        Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), thick ? 1.15f : 0.85f);
        double step = thick ? 0.5 : 0.75;
        for (double distance = 0.5; distance < length; distance += step) {
            world.spawnParticle(Particle.DUST, from.clone().add(direction.clone().multiply(distance)),
                    1, 0.02, 0.02, 0.02, 0, dust);
        }
    }

    private static Sound shotSound(WeaponType weapon) {
        return switch (weapon.weaponCategory()) {
            case CHARGER, STRINGER -> Sound.ITEM_TRIDENT_RIPTIDE_2;
            case SPLATLING -> Sound.BLOCK_NOTE_BLOCK_SNARE;
            case BRELLA -> Sound.ITEM_ARMOR_EQUIP_LEATHER;
            default -> Sound.ITEM_TRIDENT_THROW;
        };
    }

    private static void notEnoughInk(Player player) {
        player.sendActionBar(Component.text("インク切れ！", NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.6f);
    }

    private static double baseDamage(Settings settings, WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? settings.shotDamage : weapon.damage();
    }

    private static double baseRange(Settings settings, WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? settings.shotRange : weapon.range();
    }

    /** Realistic Splatoon 3 Minecraft-scaled ranges (7.5m short shooters -> 12m Splattershot -> 25m 4K Scope). */
    private static double effectiveRange(Settings settings, WeaponType weapon) {
        double raw = baseRange(settings, weapon);
        if (weapon == WeaponType.SPLATTERSHOT) {
            return Math.max(8.0, Math.min(18.0, raw * 0.75));
        }
        return Math.max(7.5, Math.min(25.0, raw * 0.54));
    }

    private static double effectiveRayPaint(Settings settings, WeaponType weapon, int pellets) {
        double raw = basePaint(settings, weapon);
        double scaled = weapon == WeaponType.SPLATTERSHOT ? raw * 0.90 : raw * 0.60;
        if (pellets > 1) {
            scaled /= Math.sqrt(pellets);
        }
        return Math.max(0.72, Math.min(1.45, scaled));
    }

    private static double effectiveProjectilePaint(WeaponType weapon) {
        return Math.max(1.15, Math.min(1.95, weapon.paintRadius() * 0.54));
    }

    private static double basePaint(Settings settings, WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? settings.shotPaintRadius : weapon.paintRadius();
    }

    private static double baseInk(Settings settings, WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? settings.shotCost : weapon.inkCost();
    }

    private static long baseCooldown(Settings settings, WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? settings.shotCooldownMs : weapon.cooldownMs();
    }
}
