package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Authentic Splatoon 3 special weapon engine (all 15 base video specials + 4 update specials).
 * Designed for 100% Java Edition & Bedrock Edition (GeyserMC) parity:
 * - Auto-equips the 3D sp_* special item in slot 2 so both JE & BE render the 3D weapon in hand.
 * - Accepts both Right-Click and Left-Click for primary actions (touch/controller/PC friendly).
 * - Uses Sneak+Click or Offhand Swap (F) for secondary actions (Crab Cannon, Stamp Throw, Booyah).
 * - Uses ArmorStands wearing sp_* custom models + team-colored Dust particles so every deployed
 *   device, dome, megaphone, shark, fridge, and orb renders reliably on both JE & BE.
 * - Uses only Bedrock-safe Japanese/ASCII HUD text (no missing-glyph Unicode blocks).
 */
public final class SpecialManager {

    private final SplatoonPlugin plugin;
    private final Match match;
    private final Arena arena;
    private final Settings settings;

    private final Map<UUID, ActiveSpecial> activePlayers = new LinkedHashMap<>();
    private final List<BigBubblerObj> bubblers = new ArrayList<>();
    private final List<WaveBreakerObj> waveBreakers = new ArrayList<>();
    private final List<TacticoolerObj> tacticoolers = new ArrayList<>();
    private final List<InkStormObj> inkStorms = new ArrayList<>();
    private final List<TornadoStrikeObj> tornadoes = new ArrayList<>();
    private final List<KillerWailObj> killerWails = new ArrayList<>();
    private final List<HomingMissileObj> missiles = new ArrayList<>();
    private final List<SpecialProjectileObj> projectiles = new ArrayList<>();
    private final List<BooyahExplosionObj> booyahDomes = new ArrayList<>();
    private final Map<UUID, Long> tacticoolerBuffUntil = new LinkedHashMap<>();

    public SpecialManager(SplatoonPlugin plugin, Match match, Arena arena, Settings settings) {
        this.plugin = plugin;
        this.match = match;
        this.arena = arena;
        this.settings = settings;
    }

    // ------------------------------------------------------------------
    // Public API (called by Match & GameListener)
    // ------------------------------------------------------------------

    public boolean hasActiveSpecial(UUID playerUuid) {
        return activePlayers.containsKey(playerUuid);
    }

    public boolean hasTacticoolerBuff(UUID playerUuid) {
        Long until = tacticoolerBuffUntil.get(playerUuid);
        return until != null && System.currentTimeMillis() < until;
    }

    /** Returns true if the active special suppresses normal Squid/Octo submerging. */
    public boolean blocksSquidForm(UUID playerUuid) {
        ActiveSpecial sp = activePlayers.get(playerUuid);
        if (sp == null) return false;
        return switch (sp.type) {
            case INK_VAC, CRAB_TANK, REEFSLIDER, INKJET, BOOYAH_BOMB, ULTRA_STAMP, KRAKEN_ROYALE -> true;
            default -> false;
        };
    }

    /** Returns true if the active special replaces the player's normal ActionBar. */
    public Component actionBarOverride(PlayerSession session) {
        ActiveSpecial sp = activePlayers.get(session.uuid);
        if (sp == null) return null;
        return buildActionBar(sp);
    }

    /** Activates the weapon's fixed special for {@code session}. */
    public void activate(PlayerSession session, SpecialType type, int power) {
        endPlayerSpecial(session.uuid, false);
        match.exitMatchSquid(session);
        Player player = session.player;
        Location loc = player.getLocation().clone();
        World world = loc.getWorld();
        if (world != null) {
            world.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.45f);
            world.spawnParticle(Particle.DUST, loc.clone().add(0, 1.0, 0), 28, 0.6, 0.7, 0.6, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.6f));
        }
        // Ink tank refill on special activation (authentic Splatoon 3 mechanic!)
        session.ink = settings.inkMax;

        switch (type) {
            case TRIZOOKA -> startTrizooka(session, power);
            case INK_VAC -> startInkVac(session, power);
            case BIG_BUBBLER -> deployBigBubbler(session, power);
            case TRIPLE_INKSTRIKE -> startTripleInkstrike(session, power);
            case CRAB_TANK -> startCrabTank(session, power);
            case ZIPCASTER -> startZipcaster(session, power);
            case WAVE_BREAKER -> throwWaveBreaker(session, power);
            case KILLER_WAIL_51 -> deployKillerWail(session, power);
            case REEFSLIDER -> startReefslider(session, power);
            case ULTRA_STAMP -> startUltraStamp(session, power);
            case TACTICOOLER -> throwTacticooler(session, power);
            case INKJET -> startInkjet(session, power);
            case TENTA_MISSILES -> startTentaMissiles(session, power);
            case BOOYAH_BOMB -> startBooyahBomb(session, power);
            case INK_STORM -> throwInkStorm(session, power);
            case SUPER_CHUMP -> deploySuperChump(session, power);
            case SPLATTERCOLOR_SCREEN -> deploySplattercolorScreen(session, power);
            case TRIPLE_SPLASHDOWN -> startTripleSplashdown(session, power);
            case KRAKEN_ROYALE -> startKrakenRoyale(session, power);
        }
    }

    /**
     * Handles Right-Click or Left-Click while a player has an active special.
     * Returns true if the input was consumed by the active special.
     */
    public boolean handleClick(PlayerSession session, boolean leftClick, boolean sneaking) {
        ActiveSpecial sp = activePlayers.get(session.uuid);
        if (sp == null) return false;

        switch (sp.type) {
            case TRIZOOKA -> {
                fireTrizookaShot(sp);
                return true;
            }
            case INK_VAC -> {
                if (sp.phase == 1) {
                    fireInkVacBlast(sp);
                } else if (sneaking && sp.ticks >= 20) {
                    sp.phase = 1;
                    fireInkVacBlast(sp);
                }
                return true;
            }
            case TRIPLE_INKSTRIKE -> {
                throwInkstrikeBeacon(sp);
                return true;
            }
            case CRAB_TANK -> {
                if (sneaking) {
                    fireCrabCannon(sp);
                } else {
                    fireCrabGatling(sp);
                }
                return true;
            }
            case ZIPCASTER -> {
                fireZipcasterHook(sp);
                return true;
            }
            case REEFSLIDER -> {
                if (sp.phase == 1 && sp.ticks >= 10) {
                    detonateReefslider(sp);
                }
                return true;
            }
            case ULTRA_STAMP -> {
                if (sneaking) {
                    throwUltraStamp(sp);
                } else {
                    swingUltraStamp(sp);
                }
                return true;
            }
            case INKJET -> {
                fireInkjetRocket(sp);
                return true;
            }
            case TENTA_MISSILES -> {
                fireTentaMissiles(sp);
                return true;
            }
            case BOOYAH_BOMB -> {
                if (sp.phase == 0) {
                    boostBooyahCharge(sp);
                } else {
                    throwBooyahOrb(sp);
                }
                return true;
            }
            case KRAKEN_ROYALE -> {
                krakenSurge(sp);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Handles Offhand Swap (F key) while a special is active (secondary action shortcut). */
    public boolean handleSecondaryKey(PlayerSession session) {
        ActiveSpecial sp = activePlayers.get(session.uuid);
        if (sp == null) return false;
        switch (sp.type) {
            case CRAB_TANK -> {
                fireCrabCannon(sp);
                return true;
            }
            case ULTRA_STAMP -> {
                throwUltraStamp(sp);
                return true;
            }
            case BOOYAH_BOMB -> {
                if (sp.phase == 0) {
                    boostBooyahCharge(sp);
                } else {
                    throwBooyahOrb(sp);
                }
                return true;
            }
            case INK_VAC -> {
                if (sp.phase == 1) {
                    fireInkVacBlast(sp);
                } else if (sp.ticks >= 20) {
                    sp.phase = 1;
                    fireInkVacBlast(sp);
                }
                return true;
            }
            case REEFSLIDER -> {
                if (sp.phase == 1 && sp.ticks >= 10) {
                    detonateReefslider(sp);
                }
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    /** Handles Sneak toggle while a special is active (e.g. Booyah Bomb rapid charge). */
    public void handleSneakToggle(PlayerSession session, boolean sneaking) {
        ActiveSpecial sp = activePlayers.get(session.uuid);
        if (sp == null || !sneaking) return;
        if (sp.type == SpecialType.BOOYAH_BOMB && sp.phase == 0) {
            boostBooyahCharge(sp);
        }
    }

    /** Called when an ally sends "ナイス！" — boosts any teammate's charging Booyah Bomb! */
    public boolean cheerBooyahBomb(PlayerSession ally) {
        if (ally == null) return false;
        boolean boosted = false;
        for (ActiveSpecial sp : activePlayers.values()) {
            if (sp.type == SpecialType.BOOYAH_BOMB && sp.phase == 0
                    && sp.session.team == ally.team && !sp.session.uuid.equals(ally.uuid)) {
                boostBooyahCharge(sp);
                boosted = true;
            }
        }
        return boosted;
    }

    /**
     * Intercepts incoming damage for Big Bubbler domes, Ink Vac suction cones,
     * Crab Tank / Booyah Bomb / Ultra Stamp / Reefslider / Kraken armor.
     * Returns modified damage (0.0 if completely blocked/absorbed).
     */
    public double interceptDamage(PlayerSession victim, double amount, Player attacker, boolean sub) {
        if (victim == null || amount <= 0) return amount;
        PlayerSession attackerSession = attacker == null ? null : match.session(attacker);

        // 1. Big Bubbler dome blocks attacks originating from outside the dome!
        Location vLoc = victim.player.getLocation();
        for (BigBubblerObj b : bubblers) {
            if (b.team != victim.team || b.hp <= 0) continue;
            double rSq = b.radius * b.radius;
            if (vLoc.distanceSquared(b.center) <= rSq) {
                boolean attackerOutside = attacker == null
                        || attacker.getLocation().distanceSquared(b.center) > rSq;
                if (attackerOutside) {
                    double mult = (attackerSession != null && attackerSession.has(GearAbility.OBJECT_SHREDDER))
                            ? 1.5 : 1.0;
                    b.hp -= amount * mult;
                    b.hitFlashTicks = 4;
                    World w = b.center.getWorld();
                    if (w != null) {
                        w.playSound(vLoc, Sound.ITEM_SHIELD_BLOCK, 0.9f, 1.1f);
                        w.spawnParticle(Particle.END_ROD, vLoc.clone().add(0, 1.1, 0), 8, 0.4, 0.4, 0.4, 0.02);
                    }
                    return 0.0;
                }
            }
        }

        // 2. Ink Vac suction cone absorbs frontal enemy ink attacks & converts them to charge!
        for (ActiveSpecial sp : activePlayers.values()) {
            if (sp.type != SpecialType.INK_VAC || sp.phase != 0 || sp.session.team != victim.team) continue;
            if (attacker == null) continue;
            Player vacPlayer = sp.session.player;
            if (!vacPlayer.isOnline()) continue;
            Location vacEye = vacPlayer.getEyeLocation();
            Vector look = vacEye.getDirection().clone().normalize();
            Vector toVictim = vLoc.toVector().subtract(vacPlayer.getLocation().toVector());
            Vector toAttacker = attacker.getLocation().toVector().subtract(vacPlayer.getLocation().toVector());
            if (toVictim.lengthSquared() <= 16.0 && toAttacker.lengthSquared() > 0.01) {
                double dot = look.dot(toAttacker.normalize());
                if (dot > 0.35) {
                    sp.charge = Math.min(100.0, sp.charge + amount * 4.5);
                    vacPlayer.getWorld().playSound(vacEye, Sound.ENTITY_PHANTOM_FLAP, 0.9f, 1.6f);
                    vacPlayer.getWorld().spawnParticle(Particle.DUST,
                            vacEye.clone().add(look.clone().multiply(2.0)), 10, 0.4, 0.4, 0.4, 0,
                            new Particle.DustOptions(sp.session.team.inkColor(), 1.5f));
                    return 0.0;
                }
            }
        }

        // 3. Active special personal armor / invulnerability
        ActiveSpecial active = activePlayers.get(victim.uuid);
        if (active != null) {
            if (active.type == SpecialType.REEFSLIDER && active.phase == 1) {
                return 0.0; // Invulnerable during shark rush
            }
            if (active.type == SpecialType.KRAKEN_ROYALE) {
                return 0.0; // Invulnerable Kraken
            }
            if ((active.type == SpecialType.CRAB_TANK || active.type == SpecialType.BOOYAH_BOMB)
                    && active.armorHp > 0) {
                double absorbed = Math.min(active.armorHp, amount);
                active.armorHp -= absorbed;
                victim.player.getWorld().playSound(vLoc, Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.25f);
                victim.player.getWorld().spawnParticle(Particle.END_ROD, vLoc.clone().add(0, 1.0, 0),
                        6, 0.3, 0.3, 0.3, 0.02);
                double rem = amount - absorbed;
                if (active.armorHp <= 0 && active.type == SpecialType.CRAB_TANK) {
                    victim.player.sendActionBar(Component.text("カニタンク装甲破壊！", NamedTextColor.RED, TextDecoration.BOLD));
                    endPlayerSpecial(victim.uuid, false);
                }
                return rem;
            }
            if (active.type == SpecialType.ULTRA_STAMP && attacker != null) {
                Vector facing = victim.player.getLocation().getDirection().clone().setY(0);
                Vector toAtk = attacker.getLocation().toVector().subtract(vLoc.toVector()).setY(0);
                if (facing.lengthSquared() > 0.001 && toAtk.lengthSquared() > 0.001
                        && facing.normalize().dot(toAtk.normalize()) > 0.3) {
                    victim.player.getWorld().playSound(vLoc, Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.0f);
                    return amount * 0.25;
                }
            }
        }
        return amount;
    }

    /** Called every server tick (20 TPS) during Match.State.PLAYING. */
    public void tick() {
        tickActivePlayers();
        tickBigBubblers();
        tickWaveBreakers();
        tickTacticoolers();
        tickInkStorms();
        tickTornadoes();
        tickKillerWails();
        tickMissiles();
        tickProjectiles();
        tickBooyahDomes();
        tickTacticoolerBuffs();
    }

    public void onPlayerDeath(UUID uuid) {
        endPlayerSpecial(uuid, false);
        tacticoolerBuffUntil.remove(uuid);
    }

    public void onPlayerQuit(UUID uuid) {
        endPlayerSpecial(uuid, false);
        tacticoolerBuffUntil.remove(uuid);
    }

    public void cleanup() {
        for (UUID uuid : new ArrayList<>(activePlayers.keySet())) {
            endPlayerSpecial(uuid, false);
        }
        activePlayers.clear();
        for (BigBubblerObj b : bubblers) removeStand(b.stand);
        bubblers.clear();
        for (WaveBreakerObj w : waveBreakers) removeStand(w.stand);
        waveBreakers.clear();
        for (TacticoolerObj t : tacticoolers) removeStand(t.stand);
        tacticoolers.clear();
        for (InkStormObj s : inkStorms) removeStand(s.stand);
        inkStorms.clear();
        for (TornadoStrikeObj t : tornadoes) removeStand(t.stand);
        tornadoes.clear();
        for (KillerWailObj kw : killerWails) {
            for (ArmorStand st : kw.stands) removeStand(st);
        }
        killerWails.clear();
        missiles.clear();
        for (SpecialProjectileObj p : projectiles) removeStand(p.stand);
        projectiles.clear();
        booyahDomes.clear();
        tacticoolerBuffUntil.clear();
    }

    // ------------------------------------------------------------------
    // 1. ウルトラショット (Trizooka) — 3 spiral cannonballs
    // ------------------------------------------------------------------

    private void startTrizooka(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.TRIZOOKA, power, 130 + 20 * power);
        sp.shotsLeft = 3;
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 1.0f, 0.8f);
    }

    private void fireTrizookaShot(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (sp.shotsLeft <= 0 || now < sp.nextActionAt) return;
        sp.shotsLeft--;
        sp.nextActionAt = now + 750L;
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, 1.35f);
        p.getWorld().playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.7f);

        SpecialProjectileObj proj = new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.TRIZOOKA_SHOT,
                eye.clone().add(dir.clone().multiply(1.1)),
                dir.multiply(1.95),
                0.045, 36, 3.8 + 0.45 * sp.power, 20.0, 9.0 + 1.5 * sp.power, null);
        projectiles.add(proj);

        if (sp.shotsLeft <= 0) {
            endPlayerSpecial(sp.session.uuid, false);
        }
    }

    // ------------------------------------------------------------------
    // 2. キューインキ (Ink Vac) — Vacuum cone -> Huge explosive shot
    // ------------------------------------------------------------------

    private void startInkVac(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.INK_VAC, power, 160 + 20 * power);
        sp.phase = 0; // 0 = vacuuming, 1 = ready to fire blast
        sp.charge = 25.0; // Base charge so even empty vacuum fires a solid blast
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 1.0f, 1.6f);
    }

    private void tickInkVac(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        World w = eye.getWorld();
        Color inkCol = sp.session.team.inkColor();

        if (sp.phase == 0) {
            // Passive charge + vacuum vortex cone in front of player
            sp.charge = Math.min(100.0, sp.charge + 0.9);
            if (sp.ticks % 2 == 0) {
                Location ringCenter = eye.clone().add(dir.clone().multiply(3.2));
                Vector right = dir.clone().crossProduct(new Vector(0, 1, 0));
                if (right.lengthSquared() < 0.001) right = new Vector(1, 0, 0);
                right.normalize();
                Vector up = right.clone().crossProduct(dir).normalize();
                double ringR = 1.65;
                int segs = 14;
                for (int i = 0; i < segs; i++) {
                    double a = (i * Math.PI * 2.0 / segs) + sp.ticks * 0.25;
                    Location pt = ringCenter.clone()
                            .add(right.clone().multiply(Math.cos(a) * ringR))
                            .add(up.clone().multiply(Math.sin(a) * ringR));
                    w.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, new Particle.DustOptions(inkCol, 1.35f));
                }
                // Suck enemy ink on the floor in front
                Location floorPt = p.getLocation().clone().add(horizontalDir(p).multiply(2.8));
                Block b = floorPt.clone().subtract(0, 0.4, 0).getBlock();
                GameTeam bInk = arena.inkAt(b);
                if (bInk != null && bInk != sp.session.team) {
                    arena.paint(floorPt, sp.session.team, 1.6);
                    sp.charge = Math.min(100.0, sp.charge + 4.0);
                }
            }
            if (sp.ticks % 8 == 0) {
                w.playSound(eye, Sound.ENTITY_BREEZE_IDLE_AIR, 0.7f, 1.3f);
            }
            if (sp.ticks >= 80 || sp.charge >= 100.0) {
                sp.phase = 1;
                w.playSound(eye, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.8f);
                p.sendActionBar(Component.text("キューインキ満タン！ クリックでショットを撃て！",
                        NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
            }
        } else {
            // Glowing charged orb held in front waiting for shot
            if (sp.ticks % 2 == 0) {
                Location orb = eye.clone().add(dir.clone().multiply(1.4));
                w.spawnParticle(Particle.DUST, orb, 6, 0.25, 0.25, 0.25, 0,
                        new Particle.DustOptions(inkCol, 1.9f));
            }
            if (sp.ticks >= sp.maxTicks - 2) {
                fireInkVacBlast(sp);
            }
        }
    }

    private void fireInkVacBlast(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        double scale = 0.65 + 0.65 * (sp.charge / 100.0);
        double blastRadius = (4.6 + 0.5 * sp.power) * scale;
        double directDmg = (12.0 + 10.0 * (sp.charge / 100.0));
        p.getWorld().playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.75f);
        SpecialProjectileObj proj = new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.INK_VAC_BLAST,
                eye.clone().add(dir.clone().multiply(1.2)),
                dir.multiply(1.35),
                0.025, 45, blastRadius, directDmg, directDmg * 0.8, null);
        projectiles.add(proj);
        endPlayerSpecial(sp.session.uuid, false);
    }

    // ------------------------------------------------------------------
    // 3. グレートバリア (Big Bubbler) — Dome shield with top weak-point
    // ------------------------------------------------------------------

    private void deployBigBubbler(PlayerSession session, int power) {
        Location center = session.player.getLocation().clone();
        double radius = 4.6 + 0.4 * power;
        arena.paint(center, session.team, radius * 0.75);
        ArmorStand stand = spawnVisualStand(center.clone().add(0, radius * 0.75, 0),
                plugin.weapons().createSpecialItem(SpecialType.BIG_BUBBLER, session.team, true));
        bubblers.add(new BigBubblerObj(session, session.team, center, radius,
                220 + 30 * power, 48.0 + 10.0 * power, stand));
        center.getWorld().playSound(center, Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.0f);
    }

    private void tickBigBubblers() {
        Iterator<BigBubblerObj> it = bubblers.iterator();
        while (it.hasNext()) {
            BigBubblerObj b = it.next();
            b.ticks++;
            double ratio = Math.max(0.35, Math.min(1.0,
                    Math.min((double) (b.maxTicks - b.ticks) / b.maxTicks, b.hp / b.maxHp)));
            b.radius = b.baseRadius * (0.55 + 0.45 * ratio);

            if (b.ticks >= b.maxTicks || b.hp <= 0) {
                World w = b.center.getWorld();
                if (w != null) {
                    w.playSound(b.center, Sound.BLOCK_GLASS_BREAK, 1.0f, 0.85f);
                    w.spawnParticle(Particle.DUST, b.center.clone().add(0, 1.8, 0), 40,
                            b.radius * 0.5, 1.2, b.radius * 0.5, 0,
                            new Particle.DustOptions(b.team.inkColor(), 1.6f));
                }
                removeStand(b.stand);
                it.remove();
                continue;
            }
            if (b.hitFlashTicks > 0) b.hitFlashTicks--;

            // Render multi-ring dome + central vertical beam (matches video!)
            if (b.ticks % 3 == 0) {
                World w = b.center.getWorld();
                if (w != null) {
                    Color col = b.hitFlashTicks > 0 ? Color.WHITE : b.team.inkColor();
                    Particle.DustOptions dust = new Particle.DustOptions(col, 1.35f);
                    double[] heights = {0.35, b.radius * 0.35, b.radius * 0.65, b.radius * 0.88};
                    double[] radii = {b.radius, b.radius * 0.92, b.radius * 0.72, b.radius * 0.38};
                    for (int layer = 0; layer < heights.length; layer++) {
                        int pts = layer == 3 ? 8 : 16;
                        for (int i = 0; i < pts; i++) {
                            double ang = (i * Math.PI * 2.0 / pts) + b.ticks * 0.05;
                            w.spawnParticle(Particle.DUST,
                                    b.center.clone().add(Math.cos(ang) * radii[layer], heights[layer], Math.sin(ang) * radii[layer]),
                                    1, 0, 0, 0, 0, dust);
                        }
                    }
                    // Central vertical beam
                    for (double y = 0.3; y <= b.radius * 0.92; y += 0.6) {
                        w.spawnParticle(Particle.DUST, b.center.clone().add(0, y, 0),
                                1, 0.05, 0.05, 0.05, 0, new Particle.DustOptions(b.team.inkColor(), 1.4f));
                    }
                }
            }
            if (b.stand != null && !b.stand.isDead()) {
                b.stand.teleport(b.center.clone().add(0, b.radius * 0.85, 0));
            }
        }
    }

    // ------------------------------------------------------------------
    // 4. トリプルトルネード (Triple Inkstrike) — Throw 3 guide beacons -> 3 giant tornadoes
    // ------------------------------------------------------------------

    private void startTripleInkstrike(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.TRIPLE_INKSTRIKE, power, 145 + 20 * power);
        sp.shotsLeft = 3;
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
    }

    private void throwInkstrikeBeacon(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (sp.shotsLeft <= 0 || now < sp.nextActionAt) return;
        sp.shotsLeft--;
        sp.nextActionAt = now + 380L;
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(1.35).add(new Vector(0, 0.25, 0));
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 1.0f, 1.2f);
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.TRIPLE_INKSTRIKE, sp.session.team, true));
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.INKSTRIKE_BEACON,
                eye.clone().add(eye.getDirection().clone().multiply(0.8)),
                vel, 0.065, 50, 4.4 + 0.45 * sp.power, 0.0, 0.0, st));
        if (sp.shotsLeft <= 0) {
            endPlayerSpecial(sp.session.uuid, false);
        }
    }

    private void tickTornadoes() {
        Iterator<TornadoStrikeObj> it = tornadoes.iterator();
        while (it.hasNext()) {
            TornadoStrikeObj t = it.next();
            t.ticks++;
            World w = t.center.getWorld();
            if (w == null) {
                removeStand(t.stand);
                it.remove();
                continue;
            }
            if (t.ticks < 16) {
                // Lock-on laser pillar before eruption
                if (t.ticks % 2 == 0) {
                    for (double y = 0.2; y <= 14.0; y += 1.0) {
                        w.spawnParticle(Particle.DUST, t.center.clone().add(0, y, 0), 1,
                                0.08, 0.08, 0.08, 0, new Particle.DustOptions(t.owner.team.inkColor(), 1.4f));
                    }
                }
                if (t.ticks == 1) {
                    w.playSound(t.center, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.8f);
                }
                continue;
            }
            if (t.ticks == 16) {
                w.playSound(t.center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.7f);
                w.playSound(t.center, Sound.ITEM_TRIDENT_THUNDER, 0.9f, 1.1f);
            }
            int activeTick = t.ticks - 16;
            if (activeTick > 44) {
                removeStand(t.stand);
                it.remove();
                continue;
            }
            // Swirling vertical ink tornado from floor to sky!
            Particle.DustOptions dust = new Particle.DustOptions(t.owner.team.inkColor(), 1.9f);
            for (double y = 0.3; y <= 11.5; y += 0.9) {
                double r = 1.2 + (y / 11.5) * (t.radius * 0.75);
                for (int arm = 0; arm < 3; arm++) {
                    double ang = activeTick * 0.45 + y * 0.55 + arm * (Math.PI * 2.0 / 3.0);
                    w.spawnParticle(Particle.DUST,
                            t.center.clone().add(Math.cos(ang) * r, y, Math.sin(ang) * r),
                            2, 0.15, 0.15, 0.15, 0, dust);
                }
            }
            if (activeTick % 6 == 0) {
                double paintR = t.radius * Math.min(1.0, 0.45 + activeTick / 32.0);
                arena.paint(t.center, t.owner.team, paintR);
                damageAround(t.owner, t.center, t.radius + 0.6, 4.5 + 0.8 * t.power);
            }
        }
    }

    // ------------------------------------------------------------------
    // 5. カニタンク (Crab Tank) — Armored gatling + cannon + ball-roll
    // ------------------------------------------------------------------

    private void startCrabTank(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.CRAB_TANK, power, 180 + 25 * power);
        sp.armorHp = 32.0 + 6.0 * power;
        sp.fireRateLevel = 0;
        equipSpecialSlot(session);
        sp.visualStand = spawnVisualStand(session.player.getLocation(),
                plugin.weapons().createSpecialItem(SpecialType.CRAB_TANK, session.team, true));
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.9f, 1.2f);
    }

    private void tickCrabTank(ActiveSpecial sp) {
        Player p = sp.session.player;
        if (p.isSneaking()) {
            // Ball mode: fast roll + extra protection
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 10, 1, true, false, false), true);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            if (sp.ticks % 4 == 0) {
                arena.paint(p.getLocation(), sp.session.team, 1.4);
            }
        } else {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 1, true, false, false), true);
        }
        if (System.currentTimeMillis() - sp.lastShotAt > 500L) {
            sp.fireRateLevel = Math.max(0, sp.fireRateLevel - 1);
        }
        if (sp.visualStand != null && !sp.visualStand.isDead()) {
            Location loc = p.getLocation().clone();
            loc.setPitch(0);
            sp.visualStand.teleport(loc.subtract(0, 0.55, 0));
        }
    }

    private void fireCrabGatling(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        long interval = Math.max(95L, 260L - sp.fireRateLevel * 22L);
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + interval;
        sp.lastShotAt = now;
        sp.fireRateLevel = Math.min(8, sp.fireRateLevel + 1);

        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        dir.add(new Vector((rnd.nextDouble() - 0.5) * 0.04, (rnd.nextDouble() - 0.5) * 0.04, (rnd.nextDouble() - 0.5) * 0.04)).normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.3f + sp.fireRateLevel * 0.06f);
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.CRAB_GATLING,
                eye.clone().add(dir.clone().multiply(0.9)),
                dir.multiply(2.1), 0.02, 22, 1.6, 5.2, 2.5, null));
    }

    private void fireCrabCannon(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextSecondaryAt) return;
        sp.nextSecondaryAt = now + 700L;
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.75f, 1.45f);
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.CRAB_CANNON,
                eye.clone().add(dir.clone().multiply(1.0)),
                dir.multiply(1.65).add(new Vector(0, 0.14, 0)),
                0.055, 36, 3.3 + 0.35 * sp.power, 11.0, 6.5 + 1.0 * sp.power, null));
    }

    // ------------------------------------------------------------------
    // 6. ショクワンダー (Zipcaster) — Elastic tentacle grapple + recall Super Jump
    // ------------------------------------------------------------------

    private void startZipcaster(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.ZIPCASTER, power, 150 + 25 * power);
        sp.recallLoc = session.player.getLocation().clone();
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, sp.maxTicks, 0, true, false, false), true);
        session.player.playSound(session.player.getLocation(), Sound.ENTITY_SLIME_JUMP, 1.0f, 1.5f);
    }

    private void fireZipcasterHook(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + 450L;
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        double maxRange = 22.0 + 2.5 * sp.power;
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, maxRange, FluidCollisionMode.NEVER, true);
        Location dest;
        if (hit != null && hit.getHitPosition() != null) {
            dest = hit.getHitPosition().toLocation(p.getWorld()).subtract(dir.clone().multiply(0.75));
        } else {
            dest = eye.clone().add(dir.clone().multiply(12.0));
        }
        dest.setY(Math.max(arena.minY() + 0.5, dest.getY()));
        dest.setYaw(p.getLocation().getYaw());
        dest.setPitch(p.getLocation().getPitch());

        // Draw elastic ink tentacle line
        double dist = eye.distance(dest);
        Particle.DustOptions dust = new Particle.DustOptions(sp.session.team.inkColor(), 1.5f);
        for (double d = 0.5; d <= dist; d += 0.65) {
            p.getWorld().spawnParticle(Particle.DUST, eye.clone().add(dir.clone().multiply(d)), 2, 0.08, 0.08, 0.08, 0, dust);
        }
        sp.zipTarget = dest;
        sp.zipTicksLeft = Math.max(4, Math.min(12, (int) Math.ceil(dist / 2.2)));
        sp.ticks += 14; // Grappling consumes special gauge
        p.getWorld().playSound(eye, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1.0f, 1.4f);
    }

    private void tickZipcaster(ActiveSpecial sp) {
        Player p = sp.session.player;
        if (sp.recallLoc != null && sp.ticks % 4 == 0) {
            spawnRecallMarker(sp.recallLoc, sp.session.team.inkColor(), sp.ticks);
        }
        if (sp.zipTarget != null && sp.zipTicksLeft > 0) {
            Vector diff = sp.zipTarget.toVector().subtract(p.getLocation().toVector());
            double step = diff.length() / Math.max(1, sp.zipTicksLeft);
            if (diff.lengthSquared() > 0.04) {
                p.setVelocity(diff.normalize().multiply(Math.min(2.4, Math.max(0.8, step))));
            }
            p.setFallDistance(0);
            sp.zipTicksLeft--;
            if (sp.zipTicksLeft == 0 || p.getLocation().distanceSquared(sp.zipTarget) < 2.25) {
                sp.zipTarget = null;
                p.setVelocity(new Vector(0, 0.08, 0));
                Location impact = p.getLocation().clone();
                arena.paint(impact, sp.session.team, 3.2 + 0.3 * sp.power);
                damageAround(sp.session, impact, 3.6, 7.0 + sp.power);
                burst(impact, sp.session.team, 2.8, 1.4f);
                // Brief wall-cling grace
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 22, 0, true, false, false), true);
            }
        }
    }

    // ------------------------------------------------------------------
    // 7. ホップソナー (Wave Breaker) — 3 expanding jumpable ground rings + marking
    // ------------------------------------------------------------------

    private void throwWaveBreaker(PlayerSession session, int power) {
        Player p = session.player;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(1.05).add(new Vector(0, 0.25, 0));
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.WAVE_BREAKER, session.team, true));
        projectiles.add(new SpecialProjectileObj(
                session, SpecialProjectileKind.WAVE_BREAKER_DEVICE,
                eye.clone().add(eye.getDirection().clone().multiply(0.8)),
                vel, 0.065, 40, 8.5 + 0.9 * power, 0, 0, st));
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.9f, 1.1f);
    }

    private void tickWaveBreakers() {
        Iterator<WaveBreakerObj> it = waveBreakers.iterator();
        while (it.hasNext()) {
            WaveBreakerObj wb = it.next();
            wb.ticks++;
            World w = wb.center.getWorld();
            if (w == null) {
                removeStand(wb.stand);
                it.remove();
                continue;
            }
            // Emit 3 expanding waves at tick 10, 44, 78
            if (wb.ticks == 10 || wb.ticks == 44 || wb.ticks == 78) {
                wb.activeWaves.add(new WaveRing(0.5));
                w.playSound(wb.center, Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.35f);
                arena.paint(wb.center, wb.owner.team, 2.5);
            }

            Iterator<WaveRing> wit = wb.activeWaves.iterator();
            Particle.DustOptions dust = new Particle.DustOptions(wb.owner.team.inkColor(), 1.45f);
            while (wit.hasNext()) {
                WaveRing ring = wit.next();
                ring.radius += 0.42;
                if (ring.radius > wb.maxRadius) {
                    wit.remove();
                    continue;
                }
                // Render horizontal ground ring
                int pts = Math.max(16, (int) (ring.radius * 5));
                for (int i = 0; i < pts; i++) {
                    double a = i * Math.PI * 2.0 / pts;
                    w.spawnParticle(Particle.DUST,
                            wb.center.clone().add(Math.cos(a) * ring.radius, 0.35, Math.sin(a) * ring.radius),
                            1, 0, 0, 0, 0, dust);
                }
                // Hit enemies touching the ring UNLESS they jumped over it!
                for (PlayerSession target : match.allSessions()) {
                    if (target.team == wb.owner.team || !target.alive || !target.player.isOnline()) continue;
                    if (ring.hitPlayers.contains(target.uuid)) continue;
                    Location tLoc = target.player.getLocation();
                    double dy = tLoc.getY() - wb.center.getY();
                    // Jumpable! If player jumped > 0.72 blocks above the wave plane, they dodge it!
                    if (dy < -1.0 || dy > 0.72) continue;
                    double dx = tLoc.getX() - wb.center.getX();
                    double dz = tLoc.getZ() - wb.center.getZ();
                    double horizDist = Math.hypot(dx, dz);
                    if (Math.abs(horizDist - ring.radius) <= 0.75) {
                        ring.hitPlayers.add(target.uuid);
                        match.damage(target, 4.5 + 0.8 * wb.power, wb.owner.player, true);
                        match.glow(target, 140);
                        target.player.playSound(tLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 0.7f);
                    }
                }
            }

            if (wb.ticks >= 115 && wb.activeWaves.isEmpty()) {
                removeStand(wb.stand);
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------
    // 8. メガホンレーザー5.1ch (Killer Wail 5.1) — 6 floating megaphones -> 3 pairs tracking lasers
    // ------------------------------------------------------------------

    private void deployKillerWail(PlayerSession session, int power) {
        Location origin = session.player.getEyeLocation().clone();
        List<PlayerSession> enemies = new ArrayList<>();
        for (PlayerSession s : match.allSessions()) {
            if (s.team != session.team && s.alive && s.player.isOnline()) {
                enemies.add(s);
            }
        }
        enemies.sort((a, b) -> Double.compare(
                a.player.getLocation().distanceSquared(origin),
                b.player.getLocation().distanceSquared(origin)));

        Vector forward = origin.getDirection().clone().normalize();
        Vector right = forward.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vector(1, 0, 0);
        right.normalize();

        Location[] positions = new Location[6];
        ArmorStand[] stands = new ArmorStand[6];
        Vector[] dirs = new Vector[6];
        UUID[] targets = new UUID[6];
        ItemStack icon = plugin.weapons().createSpecialItem(SpecialType.KILLER_WAIL_51, session.team, true);
        for (int i = 0; i < 6; i++) {
            double ang = i * (Math.PI * 2.0 / 6.0);
            positions[i] = origin.clone()
                    .add(right.clone().multiply(Math.cos(ang) * 1.8))
                    .add(0, Math.sin(ang) * 0.9 + 0.6, 0);
            stands[i] = spawnVisualStand(positions[i], icon);
            if (!enemies.isEmpty()) {
                PlayerSession tgt = enemies.get((i / 2) % enemies.size());
                targets[i] = tgt.uuid;
                dirs[i] = tgt.player.getEyeLocation().toVector().subtract(positions[i].toVector()).normalize();
            } else {
                dirs[i] = forward.clone();
            }
        }
        killerWails.add(new KillerWailObj(session, power, positions, stands, dirs, targets));
        origin.getWorld().playSound(origin, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.6f);
    }

    private void tickKillerWails() {
        Iterator<KillerWailObj> it = killerWails.iterator();
        while (it.hasNext()) {
            KillerWailObj kw = it.next();
            kw.ticks++;
            if (kw.ticks > 78) {
                for (ArmorStand st : kw.stands) removeStand(st);
                it.remove();
                continue;
            }
            Particle.DustOptions beamDust = new Particle.DustOptions(kw.owner.team.inkColor(), 1.65f);
            for (int pair = 0; pair < 3; pair++) {
                int fireStart = 12 + pair * 10;
                int fireEnd = fireStart + 44;
                if (kw.ticks < fireStart || kw.ticks > fireEnd) continue;
                if (kw.ticks == fireStart) {
                    kw.positions[pair * 2].getWorld().playSound(kw.positions[pair * 2],
                            Sound.ITEM_TRIDENT_RIPTIDE_3, 0.9f, 1.3f);
                }
                for (int k = 0; k < 2; k++) {
                    int idx = pair * 2 + k;
                    Location pos = kw.positions[idx];
                    // Smoothly track target
                    if (kw.targets[idx] != null) {
                        PlayerSession ts = match.session(kw.targets[idx]);
                        if (ts != null && ts.alive && ts.player.isOnline()) {
                            Vector desired = ts.player.getEyeLocation().toVector().subtract(pos.toVector()).normalize();
                            kw.dirs[idx] = kw.dirs[idx].multiply(0.90).add(desired.multiply(0.10)).normalize();
                        }
                    }
                    Vector dir = kw.dirs[idx];
                    World w = pos.getWorld();
                    double len = 30.0;
                    if (kw.ticks % 2 == 0) {
                        for (double d = 1.0; d <= len; d += 1.4) {
                            Location pt = pos.clone().add(dir.clone().multiply(d));
                            w.spawnParticle(Particle.DUST, pt, 1, 0.12, 0.12, 0.12, 0, beamDust);
                            if (kw.ticks % 8 == 0 && Math.round(d) % 4 == 0) {
                                arena.paint(pt, kw.owner.team, 1.2);
                            }
                        }
                    }
                    if (kw.ticks % 5 == 0) {
                        for (PlayerSession target : match.allSessions()) {
                            if (target.team == kw.owner.team || !target.alive || !target.player.isOnline()) continue;
                            Vector delta = target.player.getEyeLocation().toVector().subtract(pos.toVector());
                            double along = delta.dot(dir);
                            if (along < 0 || along > len) continue;
                            double perp = delta.clone().subtract(dir.clone().multiply(along)).length();
                            if (perp <= 1.65) {
                                match.damage(target, 2.2 + 0.35 * kw.power, kw.owner.player, true);
                            }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 9. サメライド (Reefslider) — Glowing rail -> Invulnerable shark dash -> Massive explosion
    // ------------------------------------------------------------------

    private void startReefslider(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.REEFSLIDER, power, 50);
        sp.phase = 0; // 0 = rail windup (8 ticks), 1 = dashing (up to 16 ticks)
        sp.dashDir = horizontalDir(session.player);
        equipSpecialSlot(session);
        sp.visualStand = spawnVisualStand(session.player.getLocation(),
                plugin.weapons().createSpecialItem(SpecialType.REEFSLIDER, session.team, true));
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.ENTITY_DOLPHIN_SPLASH, 1.0f, 0.7f);
    }

    private void tickReefslider(ActiveSpecial sp) {
        Player p = sp.session.player;
        World w = p.getWorld();
        if (sp.phase == 0) {
            // Draw glowing forward rail preview
            Particle.DustOptions dust = new Particle.DustOptions(sp.session.team.inkColor(), 1.5f);
            Location base = p.getLocation();
            for (double d = 1.0; d <= 14.0; d += 0.9) {
                w.spawnParticle(Particle.DUST, base.clone().add(sp.dashDir.clone().multiply(d)).add(0, 0.25, 0),
                        1, 0.15, 0.05, 0.15, 0, dust);
            }
            if (sp.ticks >= 8) {
                sp.phase = 1;
                w.playSound(base, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.85f);
            }
        } else {
            // Fast shark rush!
            Location cur = p.getLocation();
            Location ahead = cur.clone().add(sp.dashDir.clone().multiply(1.2)).add(0, 0.5, 0);
            if (ahead.getBlock().getType().isSolid() || sp.ticks >= 24) {
                detonateReefslider(sp);
                return;
            }
            p.setVelocity(sp.dashDir.clone().multiply(1.35).setY(-0.08));
            p.setFallDistance(0);
            arena.paint(cur, sp.session.team, 2.3);
            damageAround(sp.session, cur, 2.4, 8.0);
            w.spawnParticle(Particle.DUST, cur.clone().add(0, 0.5, 0), 12, 0.6, 0.3, 0.6, 0,
                    new Particle.DustOptions(sp.session.team.inkColor(), 1.6f));
        }
        if (sp.visualStand != null && !sp.visualStand.isDead()) {
            sp.visualStand.teleport(p.getLocation().clone().subtract(0, 0.4, 0));
        }
    }

    private void detonateReefslider(ActiveSpecial sp) {
        Location loc = sp.session.player.getLocation().clone();
        double radius = 5.4 + 0.65 * sp.power;
        arena.paint(loc, sp.session.team, radius);
        damageAround(sp.session, loc, radius + 0.8, 16.0 + 2.0 * sp.power);
        burst(loc.add(0, 0.6, 0), sp.session.team, radius, 1.9f);
        endPlayerSpecial(sp.session.uuid, false);
    }

    // ------------------------------------------------------------------
    // 10. ウルトラハンコ (Ultra Stamp) — Rapid multi-slam rush + Throw finisher
    // ------------------------------------------------------------------

    private void startUltraStamp(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.ULTRA_STAMP, power, 145 + 20 * power);
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 0.9f, 1.1f);
    }

    private void swingUltraStamp(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + 220L;
        Player p = sp.session.player;
        Vector dir = horizontalDir(p);
        p.setVelocity(dir.clone().multiply(0.68).setY(Math.min(0.15, p.getVelocity().getY())));
        Location stampLoc = p.getLocation().clone().add(dir.clone().multiply(2.1));
        arena.paint(stampLoc, sp.session.team, 2.5 + 0.2 * sp.power);
        damageAround(sp.session, stampLoc, 2.9, 13.0 + 1.5 * sp.power);
        p.getWorld().spawnParticle(Particle.DUST, stampLoc.clone().add(0, 0.5, 0), 18, 0.9, 0.4, 0.9, 0,
                new Particle.DustOptions(sp.session.team.inkColor(), 1.7f));
        p.getWorld().playSound(stampLoc, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 0.8f, 1.25f);
    }

    private void throwUltraStamp(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_WITHER_SHOOT, 0.9f, 0.85f);
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.ULTRA_STAMP, sp.session.team, true));
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.STAMP_THROW,
                eye.clone().add(dir.clone().multiply(1.0)),
                dir.multiply(1.75).add(new Vector(0, 0.18, 0)),
                0.055, 36, 4.4 + 0.5 * sp.power, 20.0, 12.0 + 1.5 * sp.power, st));
        endPlayerSpecial(sp.session.uuid, false);
    }

    // ------------------------------------------------------------------
    // 11. エナジースタンド (Tacticooler) — Deployable 4-drink buff station
    // ------------------------------------------------------------------

    private void throwTacticooler(PlayerSession session, int power) {
        Player p = session.player;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(0.95).add(new Vector(0, 0.25, 0));
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.TACTICOOLER, session.team, true));
        projectiles.add(new SpecialProjectileObj(
                session, SpecialProjectileKind.TACTICOOLER_DEVICE,
                eye.clone().add(eye.getDirection().clone().multiply(0.8)),
                vel, 0.065, 36, 2.8, 0, 0, st));
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.9f, 1.2f);
    }

    private void tickTacticoolers() {
        Iterator<TacticoolerObj> it = tacticoolers.iterator();
        while (it.hasNext()) {
            TacticoolerObj tc = it.next();
            tc.ticks++;
            World w = tc.center.getWorld();
            if (w == null || tc.ticks > tc.maxTicks || tc.drinksLeft <= 0) {
                removeStand(tc.stand);
                it.remove();
                continue;
            }
            if (tc.ticks % 4 == 0) {
                Particle.DustOptions dust = new Particle.DustOptions(tc.team.inkColor(), 1.3f);
                for (int i = 0; i < tc.drinksLeft; i++) {
                    double ang = tc.ticks * 0.12 + i * (Math.PI * 2.0 / 4.0);
                    w.spawnParticle(Particle.DUST,
                            tc.center.clone().add(Math.cos(ang) * 1.15, 0.9, Math.sin(ang) * 1.15),
                            2, 0.06, 0.1, 0.06, 0, dust);
                }
            }
            // Allies who walk near automatically grab a drink!
            for (PlayerSession ally : match.allSessions()) {
                if (ally.team != tc.team || !ally.alive || !ally.player.isOnline()) continue;
                if (tc.claimed.contains(ally.uuid)) continue;
                if (ally.player.getLocation().distanceSquared(tc.center) <= 7.0) {
                    tc.claimed.add(ally.uuid);
                    tc.drinksLeft--;
                    int durTicks = 300 + 50 * tc.power;
                    tacticoolerBuffUntil.put(ally.uuid, System.currentTimeMillis() + durTicks * 50L);
                    ally.ink = settings.inkMax;
                    ally.player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, durTicks, 1, true, false, false), true);
                    ally.player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, durTicks, 0, true, false, false), true);
                    ally.player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, durTicks, 0, true, false, false), true);
                    ally.player.playSound(ally.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.55f);
                    ally.player.sendActionBar(Component.text("エナジードリンク取得！ スピード＆回復超UP！",
                            NamedTextColor.GREEN, TextDecoration.BOLD));
                    if (tc.drinksLeft <= 0) break;
                }
            }
        }
    }

    private void tickTacticoolerBuffs() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = tacticoolerBuffUntil.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            if (now >= e.getValue()) {
                it.remove();
                continue;
            }
            PlayerSession s = match.session(e.getKey());
            if (s == null || !s.alive || !s.player.isOnline()) continue;
            s.ink = Math.min(settings.inkMax, s.ink + 0.35);
            if (ThreadLocalRandom.current().nextInt(5) == 0) {
                s.player.getWorld().spawnParticle(Particle.DUST,
                        s.player.getLocation().add(0, 1.0, 0), 2, 0.3, 0.4, 0.3, 0,
                        new Particle.DustOptions(s.team.inkColor(), 1.0f));
            }
        }
    }

    // ------------------------------------------------------------------
    // 12. ジェットパック (Inkjet) — Hover + Ink Exhaust + Rockets + Recall Jump
    // ------------------------------------------------------------------

    private void startInkjet(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.INKJET, power, 150 + 25 * power);
        sp.recallLoc = session.player.getLocation().clone();
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.setVelocity(new Vector(0, 0.72, 0));
        session.player.playSound(session.player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.9f, 1.2f);
    }

    private void tickInkjet(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location loc = p.getLocation();
        World w = loc.getWorld();
        if (sp.recallLoc != null && sp.ticks % 4 == 0) {
            spawnRecallMarker(sp.recallLoc, sp.session.team.inkColor(), sp.ticks);
        }
        // Find ground below to maintain smooth hover at groundY + 3.4 (works identically on JE & BE!)
        double groundY = arena.floorY();
        for (int dy = 1; dy <= 8; dy++) {
            Block b = loc.clone().subtract(0, dy, 0).getBlock();
            if (b.getType().isSolid()) {
                groundY = b.getY() + 1.0;
                break;
            }
        }
        double targetY = groundY + (p.isSneaking() ? 2.2 : 3.5);
        double vy = (targetY - loc.getY()) * 0.22;
        vy = Math.max(-0.35, Math.min(0.45, vy));
        Vector vel = p.getVelocity();
        p.setVelocity(new Vector(vel.getX(), vy, vel.getZ()));
        p.setFallDistance(0);

        // Jet exhaust stream paints ground below
        if (sp.ticks % 3 == 0) {
            Particle.DustOptions dust = new Particle.DustOptions(sp.session.team.inkColor(), 1.35f);
            for (double y = 0.2; y <= 3.0; y += 0.7) {
                w.spawnParticle(Particle.DUST, loc.clone().subtract(0, y, 0), 2, 0.18, 0.1, 0.18, 0, dust);
            }
            arena.paint(new Location(w, loc.getX(), groundY, loc.getZ()), sp.session.team, 1.3);
        }
    }

    private void fireInkjetRocket(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + 700L;
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.9f, 0.95f);
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.INKJET_ROCKET,
                eye.clone().add(dir.clone().multiply(1.0)),
                dir.multiply(1.65), 0.035, 36, 3.3 + 0.4 * sp.power, 14.0, 6.5 + 1.2 * sp.power, null));
    }

    // ------------------------------------------------------------------
    // 13. マルチミサイル (Tenta Missiles) — Lock-on targeting -> Homing missile rain
    // ------------------------------------------------------------------

    private void startTentaMissiles(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.TENTA_MISSILES, power, 100);
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.playSound(session.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.5f);
    }

    private void tickTentaMissiles(ActiveSpecial sp) {
        sp.lockedTargets.clear();
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection().clone().normalize();
        for (PlayerSession target : match.allSessions()) {
            if (target.team == sp.session.team || !target.alive || !target.player.isOnline()) continue;
            Vector to = target.player.getEyeLocation().toVector().subtract(eye.toVector());
            if (to.lengthSquared() < 0.1) continue;
            if (look.dot(to.normalize()) >= 0.45) {
                sp.lockedTargets.add(target.uuid);
            }
        }
        if (sp.ticks >= sp.maxTicks - 2) {
            fireTentaMissiles(sp);
        }
    }

    private void fireTentaMissiles(ActiveSpecial sp) {
        Player p = sp.session.player;
        List<PlayerSession> targets = new ArrayList<>();
        for (UUID id : sp.lockedTargets) {
            PlayerSession ts = match.session(id);
            if (ts != null && ts.alive && ts.player.isOnline()) targets.add(ts);
        }
        if (targets.isEmpty()) {
            // Fallback: lock nearest enemy if player clicked without aiming directly
            for (PlayerSession ts : match.allSessions()) {
                if (ts.team != sp.session.team && ts.alive && ts.player.isOnline()) {
                    targets.add(ts);
                    break;
                }
            }
        }
        if (targets.isEmpty()) {
            // No enemies alive: rain missiles ahead
            Location ahead = p.getLocation().clone().add(horizontalDir(p).multiply(10.0));
            for (int i = 0; i < 4; i++) {
                double ang = i * (Math.PI / 2.0);
                missiles.add(new HomingMissileObj(sp.session, null,
                        ahead.clone().add(Math.cos(ang) * 2.5, 0, Math.sin(ang) * 2.5),
                        18 + i * 4, sp.power));
            }
        } else {
            int perTarget = targets.size() == 1 ? 6 : (targets.size() == 2 ? 5 : 4);
            int idx = 0;
            for (PlayerSession t : targets) {
                for (int m = 0; m < perTarget; m++) {
                    missiles.add(new HomingMissileObj(sp.session, t.uuid,
                            t.player.getLocation().clone(), 20 + idx * 3, sp.power));
                    idx++;
                }
                t.player.sendActionBar(Component.text("マルチミサイル ロックオン警告！",
                        NamedTextColor.RED, TextDecoration.BOLD));
                t.player.playSound(t.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 2.0f);
            }
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 1.3f);
        endPlayerSpecial(sp.session.uuid, false);
    }

    private void tickMissiles() {
        Iterator<HomingMissileObj> it = missiles.iterator();
        while (it.hasNext()) {
            HomingMissileObj m = it.next();
            m.ticks++;
            // Track target while descending until final 8 ticks (so target can dodge!)
            if (m.targetUuid != null && m.impactTick - m.ticks > 8) {
                PlayerSession ts = match.session(m.targetUuid);
                if (ts != null && ts.alive && ts.player.isOnline()) {
                    m.landing = ts.player.getLocation().clone();
                }
            }
            World w = m.landing.getWorld();
            if (w == null) {
                it.remove();
                continue;
            }
            // Draw warning ring + descending missile trail
            if (m.ticks % 2 == 0) {
                Particle.DustOptions dust = new Particle.DustOptions(m.owner.team.inkColor(), 1.3f);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI * 2.0 / 8.0;
                    w.spawnParticle(Particle.DUST, m.landing.clone().add(Math.cos(a) * 1.3, 0.15, Math.sin(a) * 1.3),
                            1, 0, 0, 0, 0, dust);
                }
                double frac = Math.max(0.0, (double) (m.impactTick - m.ticks) / Math.max(1, m.impactTick));
                Location skyPt = m.landing.clone().add(0, frac * 18.0, 0);
                w.spawnParticle(Particle.DUST, skyPt, 4, 0.12, 0.3, 0.12, 0, dust);
            }
            if (m.ticks >= m.impactTick) {
                double r = 2.6 + 0.3 * m.power;
                arena.paint(m.landing, m.owner.team, r);
                damageAround(m.owner, m.landing, r + 0.7, 7.0 + 1.0 * m.power);
                burst(m.landing.clone().add(0, 0.4, 0), m.owner.team, r, 1.3f);
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------
    // 14. ナイスダマ (Booyah Bomb) — Hover + Armor + Mash "ナイス!" -> Expanding mega dome
    // ------------------------------------------------------------------

    private void startBooyahBomb(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.BOOYAH_BOMB, power, 160);
        sp.phase = 0; // 0 = charging in mid-air, 1 = ready to throw
        sp.charge = 10.0;
        sp.armorHp = 38.0 + 6.0 * power;
        sp.hoverY = session.player.getLocation().getY() + 3.4;
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.setVelocity(new Vector(0, 0.85, 0));
        session.player.playSound(session.player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.3f);
    }

    private void boostBooyahCharge(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + 180L;
        sp.charge = Math.min(100.0, sp.charge + 18.0);
        Player p = sp.session.player;
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f + (float) (sp.charge / 200.0));
        if (sp.charge >= 100.0) {
            sp.phase = 1;
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        }
    }

    private void tickBooyahBomb(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location loc = p.getLocation();
        double vy = Math.max(-0.25, Math.min(0.42, (sp.hoverY - loc.getY()) * 0.25));
        p.setVelocity(new Vector(0, vy, 0));
        p.setFallDistance(0);

        if (sp.phase == 0) {
            sp.charge = Math.min(100.0, sp.charge + 1.5);
            if (sp.charge >= 100.0) {
                sp.phase = 1;
                p.getWorld().playSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
            }
        } else if (sp.ticks >= sp.maxTicks - 2) {
            throwBooyahOrb(sp);
            return;
        }
        // Overhead growing glowing ink spirit bomb!
        if (sp.ticks % 2 == 0) {
            double orbR = 0.45 + 0.95 * (sp.charge / 100.0);
            Location orbCenter = loc.clone().add(0, 2.6 + orbR * 0.5, 0);
            Particle.DustOptions dust = new Particle.DustOptions(sp.session.team.inkColor(), 1.8f);
            for (int i = 0; i < 12; i++) {
                double th = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
                double ph = ThreadLocalRandom.current().nextDouble() * Math.PI;
                p.getWorld().spawnParticle(Particle.DUST,
                        orbCenter.clone().add(Math.sin(ph) * Math.cos(th) * orbR, Math.cos(ph) * orbR, Math.sin(ph) * Math.sin(th) * orbR),
                        1, 0, 0, 0, 0, dust);
            }
        }
    }

    private void throwBooyahOrb(ActiveSpecial sp) {
        Player p = sp.session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_WITHER_SHOOT, 1.0f, 0.7f);
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.BOOYAH_BOMB, sp.session.team, true));
        projectiles.add(new SpecialProjectileObj(
                sp.session, SpecialProjectileKind.BOOYAH_ORB,
                eye.clone().add(dir.clone().multiply(1.1)),
                dir.multiply(1.55), 0.035, 50, 6.2 + 0.6 * sp.power, 0, 0, st));
        endPlayerSpecial(sp.session.uuid, false);
    }

    private void tickBooyahDomes() {
        Iterator<BooyahExplosionObj> it = booyahDomes.iterator();
        while (it.hasNext()) {
            BooyahExplosionObj bd = it.next();
            bd.ticks++;
            if (bd.ticks > 44) {
                it.remove();
                continue;
            }
            double progress = Math.min(1.0, bd.ticks / 22.0);
            double r = bd.maxRadius * (0.28 + 0.72 * progress);
            World w = bd.center.getWorld();
            if (w == null) {
                it.remove();
                continue;
            }
            if (bd.ticks % 2 == 0) {
                Particle.DustOptions dust = new Particle.DustOptions(bd.owner.team.inkColor(), 2.0f);
                for (int i = 0; i < 24; i++) {
                    double th = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
                    double ph = ThreadLocalRandom.current().nextDouble() * (Math.PI * 0.55);
                    w.spawnParticle(Particle.DUST,
                            bd.center.clone().add(Math.sin(ph) * Math.cos(th) * r, Math.cos(ph) * r * 0.75, Math.sin(ph) * Math.sin(th) * r),
                            1, 0, 0, 0, 0, dust);
                }
            }
            if (bd.ticks % 6 == 0) {
                arena.paint(bd.center, bd.owner.team, r);
                damageAround(bd.owner, bd.center, r + 0.6, 5.5 + 0.9 * bd.power);
                w.playSound(bd.center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 0.85f);
            }
        }
    }

    // ------------------------------------------------------------------
    // 15. アメフラシ (Ink Storm) — Throw device -> Moving ink rain cloud
    // ------------------------------------------------------------------

    private void throwInkStorm(PlayerSession session, int power) {
        Player p = session.player;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(1.15).add(new Vector(0, 0.25, 0));
        ArmorStand st = spawnVisualStand(eye, plugin.weapons().createSpecialItem(SpecialType.INK_STORM, session.team, true));
        projectiles.add(new SpecialProjectileObj(
                session, SpecialProjectileKind.INK_STORM_DEVICE,
                eye.clone().add(eye.getDirection().clone().multiply(0.8)),
                vel, 0.065, 42, 4.8 + 0.5 * power, 0, 0, st));
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.9f, 1.0f);
    }

    private void tickInkStorms() {
        Iterator<InkStormObj> it = inkStorms.iterator();
        while (it.hasNext()) {
            InkStormObj storm = it.next();
            storm.ticks++;
            World w = storm.center.getWorld();
            if (w == null || storm.ticks > storm.maxTicks) {
                removeStand(storm.stand);
                it.remove();
                continue;
            }
            // Slowly drift forward
            storm.center.add(storm.driftDir.clone().multiply(0.085));
            if (storm.stand != null && !storm.stand.isDead()) {
                storm.stand.teleport(storm.center.clone().add(0, 5.2, 0));
            }
            // Cloud + ink rain drops
            Particle.DustOptions cloudDust = new Particle.DustOptions(storm.owner.team.inkColor(), 1.8f);
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (int i = 0; i < 6; i++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                double d = rnd.nextDouble() * storm.radius;
                Location cPt = storm.center.clone().add(Math.cos(a) * d, 5.4 + rnd.nextDouble() * 0.6, Math.sin(a) * d);
                w.spawnParticle(Particle.DUST, cPt, 1, 0.3, 0.15, 0.3, 0, cloudDust);
                // Falling ink raindrop
                Location rPt = storm.center.clone().add(Math.cos(a) * d, 1.0 + rnd.nextDouble() * 4.2, Math.sin(a) * d);
                w.spawnParticle(Particle.DUST, rPt, 1, 0.05, 0.35, 0.05, 0, new Particle.DustOptions(storm.owner.team.inkColor(), 1.1f));
            }
            // Paint random spots under cloud + chip damage
            if (storm.ticks % 5 == 0) {
                double a = rnd.nextDouble() * Math.PI * 2;
                double d = rnd.nextDouble() * storm.radius;
                Location drop = storm.center.clone().add(Math.cos(a) * d, 0.5, Math.sin(a) * d);
                arena.paint(drop, storm.owner.team, 1.8 + 0.2 * storm.power);
            }
            if (storm.ticks % 8 == 0) {
                for (PlayerSession target : match.allSessions()) {
                    if (target.team == storm.owner.team || !target.alive || !target.player.isOnline()) continue;
                    Location tl = target.player.getLocation();
                    double hDist = Math.hypot(tl.getX() - storm.center.getX(), tl.getZ() - storm.center.getZ());
                    if (hDist <= storm.radius && tl.getY() <= storm.center.getY() + 6.0) {
                        match.damage(target, 1.4 + 0.25 * storm.power, storm.owner.player, true);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 16-19. Splatoon 3 Update Specials (Super Chump, Screen, Triple Splashdown, Kraken)
    // ------------------------------------------------------------------

    private void deploySuperChump(PlayerSession session, int power) {
        Location origin = session.player.getLocation().clone().add(horizontalDir(session.player).multiply(8.0));
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI * 2.0 / 8.0);
            Location drop = origin.clone().add(Math.cos(ang) * 4.5, 0, Math.sin(ang) * 4.5);
            missiles.add(new HomingMissileObj(session, null, drop, 24 + i * 3, power));
        }
    }

    private void deploySplattercolorScreen(PlayerSession session, int power) {
        Location start = session.player.getLocation().clone();
        Vector dir = horizontalDir(session.player);
        InkStormObj wall = new InkStormObj(session, start.add(dir.clone().multiply(3.0)), dir.multiply(1.4),
                3.8 + 0.3 * power, 100 + 20 * power, power, null);
        inkStorms.add(wall);
    }

    private void startTripleSplashdown(PlayerSession session, int power) {
        Player p = session.player;
        Vector dir = horizontalDir(p);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        p.setVelocity(new Vector(0, 0.75, 0));
        p.setNoDamageTicks(20);
        Location target = p.getLocation().clone().add(dir.multiply(4.0));
        target.setY(Math.max(arena.minY() + 0.5, target.getY()));
        Location[] centers = {
                target.clone(),
                target.clone().add(perp.clone().multiply(3.2)),
                target.clone().add(perp.clone().multiply(-3.2))
        };
        double r = 4.6 + 0.5 * power;
        for (Location c : centers) {
            booyahDomes.add(new BooyahExplosionObj(session, c, r, power));
        }
        p.getWorld().playSound(target, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.75f);
    }

    private void startKrakenRoyale(PlayerSession session, int power) {
        ActiveSpecial sp = new ActiveSpecial(session, SpecialType.KRAKEN_ROYALE, power, 140 + 20 * power);
        equipSpecialSlot(session);
        activePlayers.put(session.uuid, sp);
        session.player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, sp.maxTicks, 2, true, false, false), true);
        session.player.playSound(session.player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 1.3f);
    }

    private void krakenSurge(ActiveSpecial sp) {
        long now = System.currentTimeMillis();
        if (now < sp.nextActionAt) return;
        sp.nextActionAt = now + 700L;
        Player p = sp.session.player;
        p.setVelocity(horizontalDir(p).multiply(1.45).setY(0.2));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1.0f, 0.8f);
    }

    // ------------------------------------------------------------------
    // Core Per-Tick Loops & Projectile Physics
    // ------------------------------------------------------------------

    private void tickActivePlayers() {
        for (UUID uuid : new ArrayList<>(activePlayers.keySet())) {
            ActiveSpecial sp = activePlayers.get(uuid);
            if (sp == null) continue;
            if (!sp.session.alive || !sp.session.player.isOnline()) {
                endPlayerSpecial(uuid, false);
                continue;
            }
            sp.ticks++;
            if (sp.ticks >= sp.maxTicks) {
                boolean recall = (sp.type == SpecialType.ZIPCASTER || sp.type == SpecialType.INKJET)
                        && sp.recallLoc != null;
                endPlayerSpecial(uuid, recall);
                continue;
            }
            switch (sp.type) {
                case INK_VAC -> tickInkVac(sp);
                case CRAB_TANK -> tickCrabTank(sp);
                case ZIPCASTER -> tickZipcaster(sp);
                case REEFSLIDER -> tickReefslider(sp);
                case INKJET -> tickInkjet(sp);
                case TENTA_MISSILES -> tickTentaMissiles(sp);
                case BOOYAH_BOMB -> tickBooyahBomb(sp);
                case KRAKEN_ROYALE -> {
                    if (sp.ticks % 4 == 0) {
                        Location l = sp.session.player.getLocation();
                        arena.paint(l, sp.session.team, 2.8);
                        damageAround(sp.session, l, 3.0, 9.0 + sp.power);
                        l.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 0.9, 0), 16, 0.9, 0.7, 0.9, 0,
                                new Particle.DustOptions(sp.session.team.inkColor(), 1.8f));
                    }
                }
                default -> {
                }
            }
            if (sp.ticks % 3 == 0) {
                sp.session.player.sendActionBar(buildActionBar(sp));
            }
        }
    }

    private void tickProjectiles() {
        Iterator<SpecialProjectileObj> it = projectiles.iterator();
        while (it.hasNext()) {
            SpecialProjectileObj proj = it.next();
            proj.ticks++;
            World w = proj.loc.getWorld();
            if (w == null || proj.ticks > proj.maxTicks) {
                onProjectileImpact(proj, proj.loc, null);
                removeStand(proj.stand);
                it.remove();
                continue;
            }
            Vector step = proj.vel.clone();
            double stepLen = step.length();
            if (stepLen > 0.001) {
                Vector dir = step.clone().normalize();
                RayTraceResult bHit = w.rayTraceBlocks(proj.loc, dir, stepLen, FluidCollisionMode.NEVER, true);
                RayTraceResult eHit = (proj.directDamage > 0)
                        ? w.rayTraceEntities(proj.loc, dir, stepLen, 0.65, e -> {
                            if (!(e instanceof Player t) || t.equals(proj.owner.player)) return false;
                            PlayerSession ts = match.session(t);
                            return ts != null && ts.alive && ts.team != proj.owner.team;
                        })
                        : null;
                if (eHit != null && eHit.getHitEntity() instanceof Player hitPlayer) {
                    Location hitLoc = eHit.getHitPosition().toLocation(w);
                    onProjectileImpact(proj, hitLoc, match.session(hitPlayer));
                    removeStand(proj.stand);
                    it.remove();
                    continue;
                }
                if (bHit != null && bHit.getHitPosition() != null) {
                    Location hitLoc = bHit.getHitPosition().toLocation(w);
                    onProjectileImpact(proj, hitLoc, null);
                    removeStand(proj.stand);
                    it.remove();
                    continue;
                }
            }
            proj.loc.add(proj.vel);
            proj.vel.setY(proj.vel.getY() - proj.gravity);
            if (proj.stand != null && !proj.stand.isDead()) {
                proj.stand.teleport(proj.loc.clone().subtract(0, 0.7, 0));
            }
            // Trail visuals
            Particle.DustOptions dust = new Particle.DustOptions(proj.owner.team.inkColor(),
                    proj.kind == SpecialProjectileKind.BOOYAH_ORB ? 2.1f : 1.55f);
            w.spawnParticle(Particle.DUST, proj.loc, proj.kind == SpecialProjectileKind.CRAB_GATLING ? 2 : 5,
                    0.18, 0.18, 0.18, 0, dust);
            if (proj.kind == SpecialProjectileKind.INK_VAC_BLAST && proj.ticks % 2 == 0) {
                arena.paint(proj.loc, proj.owner.team, 1.8);
            }
        }
    }

    private void onProjectileImpact(SpecialProjectileObj proj, Location hit, PlayerSession directTarget) {
        World w = hit.getWorld();
        if (w == null) return;
        switch (proj.kind) {
            case TRIZOOKA_SHOT, INK_VAC_BLAST, CRAB_GATLING, CRAB_CANNON, STAMP_THROW, INKJET_ROCKET -> {
                if (directTarget != null) {
                    match.damage(directTarget, proj.directDamage, proj.owner.player, true);
                }
                arena.paint(hit, proj.owner.team, proj.radius);
                if (proj.splashDamage > 0) {
                    damageAround(proj.owner, hit, proj.radius + 0.7, proj.splashDamage);
                }
                if (proj.kind != SpecialProjectileKind.CRAB_GATLING) {
                    burst(hit, proj.owner.team, proj.radius, 1.55f);
                }
            }
            case INKSTRIKE_BEACON -> {
                ArmorStand st = spawnVisualStand(hit, plugin.weapons().createSpecialItem(
                        SpecialType.TRIPLE_INKSTRIKE, proj.owner.team, true));
                tornadoes.add(new TornadoStrikeObj(proj.owner, hit.clone(), proj.radius,
                        proj.owner.count(GearAbility.SPECIAL_POWER), st));
            }
            case WAVE_BREAKER_DEVICE -> {
                ArmorStand st = spawnVisualStand(hit, plugin.weapons().createSpecialItem(
                        SpecialType.WAVE_BREAKER, proj.owner.team, true));
                waveBreakers.add(new WaveBreakerObj(proj.owner, hit.clone(), proj.radius,
                        proj.owner.count(GearAbility.SPECIAL_POWER), st));
            }
            case TACTICOOLER_DEVICE -> {
                arena.paint(hit, proj.owner.team, 2.4);
                ArmorStand st = spawnVisualStand(hit, plugin.weapons().createSpecialItem(
                        SpecialType.TACTICOOLER, proj.owner.team, true));
                tacticoolers.add(new TacticoolerObj(proj.owner.team, hit.clone(),
                        280 + 40 * proj.owner.count(GearAbility.SPECIAL_POWER),
                        proj.owner.count(GearAbility.SPECIAL_POWER), st));
                w.playSound(hit, Sound.BLOCK_ANVIL_LAND, 0.8f, 1.5f);
            }
            case INK_STORM_DEVICE -> {
                Vector drift = horizontalDir(proj.owner.player);
                ArmorStand st = spawnVisualStand(hit.clone().add(0, 5.2, 0),
                        plugin.weapons().createSpecialItem(SpecialType.INK_STORM, proj.owner.team, true));
                inkStorms.add(new InkStormObj(proj.owner, hit.clone(), drift, proj.radius,
                        160 + 25 * proj.owner.count(GearAbility.SPECIAL_POWER),
                        proj.owner.count(GearAbility.SPECIAL_POWER), st));
                w.playSound(hit, Sound.WEATHER_RAIN_ABOVE, 1.0f, 0.9f);
            }
            case BOOYAH_ORB -> {
                booyahDomes.add(new BooyahExplosionObj(proj.owner, hit.clone(), proj.radius,
                        proj.owner.count(GearAbility.SPECIAL_POWER)));
                w.playSound(hit, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.65f);
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void endPlayerSpecial(UUID uuid, boolean recallJump) {
        ActiveSpecial sp = activePlayers.remove(uuid);
        if (sp == null) return;
        removeStand(sp.visualStand);
        Player p = sp.session.player;
        if (p.isOnline()) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            if (p.getInventory().getHeldItemSlot() == 2) {
                p.getInventory().setHeldItemSlot(0);
            }
            if (recallJump && sp.recallLoc != null && sp.session.alive) {
                match.startSpecialRecallJump(sp.session, sp.recallLoc, sp.type.displayName() + "帰還");
            }
        }
    }

    private void equipSpecialSlot(PlayerSession session) {
        session.player.getInventory().setHeldItemSlot(2);
    }

    private Component buildActionBar(ActiveSpecial sp) {
        int sec = Math.max(0, (sp.maxTicks - sp.ticks + 19) / 20);
        return switch (sp.type) {
            case TRIZOOKA -> Component.text("ウルトラショット | 残り " + sp.shotsLeft + "発 | クリックで発射 (" + sec + "s)",
                    NamedTextColor.RED, TextDecoration.BOLD);
            case INK_VAC -> sp.phase == 0
                    ? Component.text("キューインキ | 吸引中 " + (int) sp.charge + "% | 敵インクを吸い込め！",
                            NamedTextColor.AQUA, TextDecoration.BOLD)
                    : Component.text("キューインキ | クリックで特大ショット発射！ (" + sec + "s)",
                            NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD);
            case TRIPLE_INKSTRIKE -> Component.text("トリプルトルネード | 残り " + sp.shotsLeft + "個 | クリックで装置投擲 (" + sec + "s)",
                    NamedTextColor.BLUE, TextDecoration.BOLD);
            case CRAB_TANK -> Component.text("カニタンク | クリック:連射 / スニーク+クリック:カノン / 耐久:"
                    + (int) Math.ceil(sp.armorHp) + " (" + sec + "s)", NamedTextColor.RED, TextDecoration.BOLD);
            case ZIPCASTER -> Component.text("ショクワンダー | クリックでワイヤー移動 (" + sec + "s)",
                    NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD);
            case REEFSLIDER -> Component.text("サメライド | 突進中！ クリックで即時起爆",
                    NamedTextColor.AQUA, TextDecoration.BOLD);
            case ULTRA_STAMP -> Component.text("ウルトラハンコ | クリック連打:スタンプ / スニーク+クリック:ハンコ投げ (" + sec + "s)",
                    NamedTextColor.GOLD, TextDecoration.BOLD);
            case INKJET -> Component.text("ジェットパック | クリックでランチャー発射 (" + sec + "s)",
                    NamedTextColor.GOLD, TextDecoration.BOLD);
            case TENTA_MISSILES -> Component.text("マルチミサイル | ロックオン: " + sp.lockedTargets.size() + "人 | クリックで発射 (" + sec + "s)",
                    NamedTextColor.RED, TextDecoration.BOLD);
            case BOOYAH_BOMB -> sp.phase == 0
                    ? Component.text("ナイスダマ | クリック/スニーク連打でナイス! " + (int) sp.charge + "%",
                            NamedTextColor.GOLD, TextDecoration.BOLD)
                    : Component.text("ナイスダマ満タン！ クリックで投擲！ (" + sec + "s)",
                            NamedTextColor.YELLOW, TextDecoration.BOLD);
            case KRAKEN_ROYALE -> Component.text("テイオウイカ | 無敵突進！ クリックでチャージ突撃 (" + sec + "s)",
                    NamedTextColor.DARK_RED, TextDecoration.BOLD);
            default -> Component.text(sp.type.displayName() + " 発動中 (" + sec + "s)",
                    sp.type.color(), TextDecoration.BOLD);
        };
    }

    private void spawnRecallMarker(Location loc, Color color, int ticks) {
        World w = loc.getWorld();
        if (w == null) return;
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.3f);
        for (int i = 0; i < 6; i++) {
            double a = ticks * 0.25 + i * (Math.PI * 2.0 / 6.0);
            w.spawnParticle(Particle.DUST, loc.clone().add(Math.cos(a) * 0.85, 0.2, Math.sin(a) * 0.85),
                    1, 0, 0, 0, 0, dust);
        }
    }

    private ArmorStand spawnVisualStand(Location loc, ItemStack headItem) {
        World w = loc.getWorld();
        if (w == null) return null;
        return w.spawn(loc, ArmorStand.class, st -> {
            st.setVisible(false);
            st.setGravity(false);
            st.setMarker(true);
            st.setInvulnerable(true);
            st.setSilent(true);
            st.setPersistent(false);
            st.setItem(EquipmentSlot.HEAD, headItem);
        });
    }

    private void removeStand(ArmorStand stand) {
        if (stand != null && !stand.isDead()) {
            stand.remove();
        }
    }

    private Vector horizontalDir(Player player) {
        Vector d = player.getEyeLocation().getDirection().clone().setY(0);
        if (d.lengthSquared() < 0.0001) {
            double yaw = Math.toRadians(player.getLocation().getYaw());
            d = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        return d.normalize();
    }

    private void damageAround(PlayerSession source, Location center, double radius, double dmg) {
        double rSq = radius * radius;
        for (PlayerSession target : match.allSessions()) {
            if (target == source || target.team == source.team || !target.alive || !target.player.isOnline()) continue;
            if (target.player.getLocation().distanceSquared(center) <= rSq) {
                match.damage(target, dmg, source.player, true);
            }
        }
    }

    private void burst(Location center, GameTeam team, double radius, float dustSize) {
        World w = center.getWorld();
        if (w == null) return;
        w.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
        w.spawnParticle(Particle.DUST, center, 60, radius * 0.35, 0.65, radius * 0.35, 0,
                new Particle.DustOptions(team.inkColor(), dustSize));
        w.spawnParticle(Particle.BLOCK, center, 24, 1.2, 0.4, 1.2, 0, team.inkBlock());
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.95f);
    }

    // ------------------------------------------------------------------
    // Internal State Classes
    // ------------------------------------------------------------------

    private static final class ActiveSpecial {
        final PlayerSession session;
        final SpecialType type;
        final int power;
        final int maxTicks;
        int ticks;
        int phase;
        int shotsLeft;
        double charge;
        double armorHp;
        int fireRateLevel;
        long nextActionAt;
        long nextSecondaryAt;
        long lastShotAt;
        double hoverY;
        Location recallLoc;
        Location zipTarget;
        int zipTicksLeft;
        Vector dashDir;
        ArmorStand visualStand;
        final List<UUID> lockedTargets = new ArrayList<>();

        ActiveSpecial(PlayerSession session, SpecialType type, int power, int maxTicks) {
            this.session = session;
            this.type = type;
            this.power = power;
            this.maxTicks = maxTicks;
        }
    }

    private static final class BigBubblerObj {
        final PlayerSession owner;
        final GameTeam team;
        final Location center;
        final double baseRadius;
        double radius;
        final int maxTicks;
        int ticks;
        final double maxHp;
        double hp;
        int hitFlashTicks;
        final ArmorStand stand;

        BigBubblerObj(PlayerSession owner, GameTeam team, Location center, double radius,
                      int maxTicks, double hp, ArmorStand stand) {
            this.owner = owner;
            this.team = team;
            this.center = center;
            this.baseRadius = radius;
            this.radius = radius;
            this.maxTicks = maxTicks;
            this.maxHp = hp;
            this.hp = hp;
            this.stand = stand;
        }
    }

    private static final class WaveRing {
        double radius;
        final Set<UUID> hitPlayers = new HashSet<>();

        WaveRing(double radius) {
            this.radius = radius;
        }
    }

    private static final class WaveBreakerObj {
        final PlayerSession owner;
        final Location center;
        final double maxRadius;
        final int power;
        final ArmorStand stand;
        int ticks;
        final List<WaveRing> activeWaves = new ArrayList<>();

        WaveBreakerObj(PlayerSession owner, Location center, double maxRadius, int power, ArmorStand stand) {
            this.owner = owner;
            this.center = center;
            this.maxRadius = maxRadius;
            this.power = power;
            this.stand = stand;
        }
    }

    private static final class TacticoolerObj {
        final GameTeam team;
        final Location center;
        final int maxTicks;
        final int power;
        final ArmorStand stand;
        int ticks;
        int drinksLeft = 4;
        final Set<UUID> claimed = new HashSet<>();

        TacticoolerObj(GameTeam team, Location center, int maxTicks, int power, ArmorStand stand) {
            this.team = team;
            this.center = center;
            this.maxTicks = maxTicks;
            this.power = power;
            this.stand = stand;
        }
    }

    private static final class InkStormObj {
        final PlayerSession owner;
        final Location center;
        final Vector driftDir;
        final double radius;
        final int maxTicks;
        final int power;
        final ArmorStand stand;
        int ticks;

        InkStormObj(PlayerSession owner, Location center, Vector driftDir, double radius,
                    int maxTicks, int power, ArmorStand stand) {
            this.owner = owner;
            this.center = center;
            this.driftDir = driftDir;
            this.radius = radius;
            this.maxTicks = maxTicks;
            this.power = power;
            this.stand = stand;
        }
    }

    private static final class TornadoStrikeObj {
        final PlayerSession owner;
        final Location center;
        final double radius;
        final int power;
        final ArmorStand stand;
        int ticks;

        TornadoStrikeObj(PlayerSession owner, Location center, double radius, int power, ArmorStand stand) {
            this.owner = owner;
            this.center = center;
            this.radius = radius;
            this.power = power;
            this.stand = stand;
        }
    }

    private static final class KillerWailObj {
        final PlayerSession owner;
        final int power;
        final Location[] positions;
        final ArmorStand[] stands;
        final Vector[] dirs;
        final UUID[] targets;
        int ticks;

        KillerWailObj(PlayerSession owner, int power, Location[] positions, ArmorStand[] stands,
                      Vector[] dirs, UUID[] targets) {
            this.owner = owner;
            this.power = power;
            this.positions = positions;
            this.stands = stands;
            this.dirs = dirs;
            this.targets = targets;
        }
    }

    private static final class HomingMissileObj {
        final PlayerSession owner;
        final UUID targetUuid;
        Location landing;
        final int impactTick;
        final int power;
        int ticks;

        HomingMissileObj(PlayerSession owner, UUID targetUuid, Location landing, int impactTick, int power) {
            this.owner = owner;
            this.targetUuid = targetUuid;
            this.landing = landing;
            this.impactTick = impactTick;
            this.power = power;
        }
    }

    private enum SpecialProjectileKind {
        TRIZOOKA_SHOT,
        INK_VAC_BLAST,
        INKSTRIKE_BEACON,
        CRAB_GATLING,
        CRAB_CANNON,
        WAVE_BREAKER_DEVICE,
        STAMP_THROW,
        TACTICOOLER_DEVICE,
        INKJET_ROCKET,
        BOOYAH_ORB,
        INK_STORM_DEVICE
    }

    private static final class SpecialProjectileObj {
        final PlayerSession owner;
        final SpecialProjectileKind kind;
        final Location loc;
        final Vector vel;
        final double gravity;
        final int maxTicks;
        final double radius;
        final double directDamage;
        final double splashDamage;
        final ArmorStand stand;
        int ticks;

        SpecialProjectileObj(PlayerSession owner, SpecialProjectileKind kind, Location loc, Vector vel,
                             double gravity, int maxTicks, double radius, double directDamage,
                             double splashDamage, ArmorStand stand) {
            this.owner = owner;
            this.kind = kind;
            this.loc = loc;
            this.vel = vel;
            this.gravity = gravity;
            this.maxTicks = maxTicks;
            this.radius = radius;
            this.directDamage = directDamage;
            this.splashDamage = splashDamage;
            this.stand = stand;
        }
    }

    private static final class BooyahExplosionObj {
        final PlayerSession owner;
        final Location center;
        final double maxRadius;
        final int power;
        int ticks;

        BooyahExplosionObj(PlayerSession owner, Location center, double maxRadius, int power) {
            this.owner = owner;
            this.center = center;
            this.maxRadius = maxRadius;
            this.power = power;
        }
    }
}
