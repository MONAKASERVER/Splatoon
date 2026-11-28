package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/** All 181 main weapons and all 14 Splatoon 3 sub weapons combat logic. */
public final class Combat {

    private final SplatoonPlugin plugin;

    public Combat(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    public void useWeapon(Player player, PlayerSession session) {
        Match match = plugin.games().active();
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        Settings settings = plugin.settings();
        WeaponType weapon = session.weapon;
        long now = System.currentTimeMillis();

        if (session.charging || session.burstShotsLeft > 0) {
            return;
        }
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

        if (weapon.isCharged()) {
            session.charging = true;
            session.chargeStartedAt = now;
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.8f);
            player.sendActionBar(Component.text("チャージ中...", weapon.color()));
            return;
        }
        if (weapon.isBurst()) {
            session.burstShotsLeft = weapon.burstShots();
            session.nextBurstAt = now;
            return;
        }
        if (weapon.isProjectile()) {
            launchProjectile(player, session, weapon);
            return;
        }
        if (weapon.isLine()) {
            lineStrike(player, session, weapon);
            return;
        }
        firePellets(player, session, weapon);
        if (weapon.isBrella()) {
            session.shieldUntil = now + 900L;
        }
    }

    /** Called every match tick for charging, burst fire, hold-to-fire, shield visuals and timeouts. */
    public void tickWeapon(PlayerSession session) {
        Match match = plugin.games().active();
        if (match == null || !session.alive || !session.player.isOnline()) {
            session.resetWeaponState();
            return;
        }
        if (session.spawnLandingChoosing) {
            return;
        }
        long now = System.currentTimeMillis();
        Player player = session.player;

        // Holding right-click on BRUSH activates the 3D using_item firing animation and auto-fires.
        if (player.isHandRaised() && !player.isSneaking()
                && plugin.weapons().of(player.getInventory().getItemInMainHand()) != null) {
            useWeapon(player, session);
        }

        if (session.charging && now - session.chargeStartedAt >= session.weapon.chargeMs()) {
            session.charging = false;
            session.chargeStartedAt = 0L;
            firePellets(player, session, session.weapon);
            session.lastShotAt = now;
            player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, 0.9f, 1.2f);
        }

        if (session.burstShotsLeft > 0 && now >= session.nextBurstAt) {
            firePellets(player, session, session.weapon);
            session.burstShotsLeft--;
            session.nextBurstAt = now + session.weapon.burstIntervalMs();
            if (session.burstShotsLeft <= 0) {
                session.lastShotAt = now;
            }
        }

        if (session.shieldUntil > 0 && now > session.shieldUntil) {
            session.shieldUntil = 0L;
        }
        if (session.shieldUntil > now && player.getTicksLived() % 3 == 0) {
            Location center = player.getLocation().add(0, 1.0, 0);
            player.getWorld().spawnParticle(Particle.END_ROD, center, 4, 0.6, 0.5, 0.6, 0.01);
        }
    }

    // ------------------------------------------------------------------
    // Ray / pellet weapons
    // ------------------------------------------------------------------

    private void firePellets(Player player, PlayerSession session, WeaponType weapon) {
        Settings settings = plugin.settings();
        int pellets = weapon.pellets();
        double spread = weapon.spread();
        double range = effectiveRange(settings, weapon);
        double damage = baseDamage(settings, weapon);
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
            double jitter = spread * 0.01;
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

        drawTrail(world, eye, end, session.team, weapon.isCharged());
        if (primary) {
            world.playSound(eye, shotSound(weapon), 0.35f, 1.5f);
        }

        if (hitEntity && entityHit.getHitEntity() instanceof Player target) {
            PlayerSession targetSession = targetSession(session, target);
            if (targetSession != null && targetSession.team != session.team) {
                Location impact = target.getLocation().add(0, 1.0, 0);
                world.spawnParticle(Particle.BLOCK, impact, 12, 0.4, 0.5, 0.4, 0, session.team.inkBlock());
                world.spawnParticle(Particle.SQUID_INK, impact, 6, 0.3, 0.4, 0.3, 0);
                world.playSound(impact, Sound.ENTITY_SLIME_SQUISH, 0.7f, 1.4f);
                plugin.games().active().damage(targetSession, damage, player);
                Vector knockback = direction.clone().multiply(0.18);
                knockback.setY(Math.max(knockback.getY(), 0.1));
                target.setVelocity(target.getVelocity().add(knockback));
                paintAt(target.getLocation().subtract(0, 1, 0).getBlock(), session,
                        paintRadius * 0.7);
            }
            return;
        }

        if (blockHit != null && blockHit.getHitBlock() != null) {
            Block hitBlock = blockHit.getHitBlock();
            Location impact = blockHit.getHitPosition().toLocation(world);
            int painted = paintAt(hitBlock, session, paintRadius);
            world.spawnParticle(Particle.BLOCK, impact, painted > 0 ? 14 : 4, 0.55, 0.3, 0.55, 0,
                    painted > 0 ? session.team.inkBlock() : hitBlock.getBlockData());
            world.playSound(impact, Sound.BLOCK_SLIME_BLOCK_PLACE, 0.5f, 1.6f);
        }
    }

    private PlayerSession targetSession(PlayerSession source, Player target) {
        Match match = plugin.games().active();
        if (match == null || !match.contains(target.getUniqueId())) {
            return null;
        }
        return match.session(target);
    }

    // ------------------------------------------------------------------
    // Melee line weapons (roller / brush / splatana)
    // ------------------------------------------------------------------

    private void lineStrike(Player player, PlayerSession session, WeaponType weapon) {
        Settings settings = plugin.settings();
        Match match = plugin.games().active();
        if (match == null) {
            return;
        }
        Location base = player.getLocation();
        Vector direction = player.getEyeLocation().getDirection().clone();
        direction.setY(0);
        if (direction.lengthSquared() < 0.0001) {
            double yaw = Math.toRadians(player.getLocation().getYaw());
            direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        direction.normalize();
        Vector perpendicular = new Vector(-direction.getZ(), 0, direction.getX());

        double length = Math.max(3.2, Math.min(7.8, weapon.lineLength() * 0.68));
        double halfWidth = Math.max(0.6, Math.min(1.5, (weapon.lineWidth() * 0.78) / 2.0));
        // Tight brush radius per grid sample so the painted strip matches length x width without ballooning!
        double cellPaintRadius = Math.max(0.75, Math.min(1.15, basePaint(settings, weapon) * 0.38));
        World world = player.getWorld();

        for (double forward = 0.8; forward <= length; forward += 0.9) {
            for (double lateral = -halfWidth; lateral <= halfWidth + 0.01; lateral += 0.9) {
                Location point = base.clone()
                        .add(direction.clone().multiply(forward))
                        .add(perpendicular.clone().multiply(lateral));
                paintAt(point.getBlock(), session, cellPaintRadius);
                if (ThreadLocalRandom.current().nextInt(4) == 0) {
                    world.spawnParticle(Particle.DUST, point.clone().add(0, 0.1, 0), 1,
                            0.2, 0.05, 0.2, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
                }
            }
        }

        Vector forwardLine = direction.clone().multiply(length);
        Location sweep = base.clone().add(forwardLine).add(0, 0.4, 0);
        world.spawnParticle(Particle.SWEEP_ATTACK, sweep, 3, halfWidth, 0.3, halfWidth, 0);
        world.playSound(base, lineSound(weapon), 0.8f, 1.0f);

        for (PlayerSession target : match.sessions().values()) {
            if (target.team == session.team || !target.alive || !target.player.isOnline()) {
                continue;
            }
            Vector delta = target.player.getLocation().toVector().subtract(base.toVector());
            double forward = delta.dot(direction);
            double lateral = Math.abs(delta.dot(perpendicular));
            if (forward >= -0.5 && forward <= length + 0.8
                    && lateral <= halfWidth + 0.9
                    && Math.abs(delta.getY()) <= 2.2) {
                match.damage(target, baseDamage(settings, weapon), player);
                Vector knockback = direction.clone().multiply(0.25);
                knockback.setY(0.15);
                target.player.setVelocity(target.player.getVelocity().add(knockback));
            }
        }
    }

    // ------------------------------------------------------------------
    // Projectiles (blaster / slosher)
    // ------------------------------------------------------------------

    private void launchProjectile(Player player, PlayerSession session, WeaponType weapon) {
        Location eye = player.getEyeLocation();
        Snowball snowball = player.getWorld().spawn(eye, Snowball.class);
        snowball.setShooter(player);
        snowball.setItem(plugin.weapons().create(weapon, session.team));
        Vector velocity = eye.getDirection().clone();
        if (weapon.projectile() == WeaponType.WeaponProjectile.BLASTER) {
            velocity.multiply(1.8);
        } else {
            velocity.multiply(1.05).add(new Vector(0, 0.38, 0));
        }
        snowball.setVelocity(velocity);
        snowball.getPersistentDataContainer().set(plugin.bombKey(), PersistentDataType.STRING,
                session.team.name());
        snowball.getPersistentDataContainer().set(plugin.weapons().key(),
                PersistentDataType.STRING, weapon.id());
        player.getWorld().playSound(eye,
                weapon.projectile() == WeaponType.WeaponProjectile.BLASTER
                        ? Sound.ENTITY_GENERIC_EXPLODE
                        : Sound.ENTITY_SNOWBALL_THROW,
                0.55f, 1.3f);
        Bukkit.getScheduler().runTaskLater(plugin, snowball::remove, 100L);
    }

    public void handleProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        String weaponId = projectile.getPersistentDataContainer()
                .get(plugin.weapons().key(), PersistentDataType.STRING);
        if (weaponId != null) {
            WeaponType weapon = WeaponType.byId(weaponId);
            if (weapon != null && weapon.isProjectile()) {
                handleWeaponProjectile(event, weapon);
                return;
            }
        }
        handleBombHit(event);
    }

    private void handleWeaponProjectile(ProjectileHitEvent event, WeaponType weapon) {
        event.setCancelled(true);
        Projectile projectile = event.getEntity();
        String teamRaw = projectile.getPersistentDataContainer()
                .get(plugin.bombKey(), PersistentDataType.STRING);
        GameTeam team;
        try {
            team = GameTeam.valueOf(teamRaw == null ? "" : teamRaw);
        } catch (IllegalArgumentException ex) {
            projectile.remove();
            return;
        }

        Match match = plugin.games().active();
        World world = projectile.getWorld();
        Location center = impactCenter(event, projectile);
        Player shooter = projectile.getShooter() instanceof Player player ? player : null;
        PlayerSession shooterSession = match != null && shooter != null ? match.session(shooter) : null;
        projectile.remove();

        if (match == null) {
            return;
        }
        double paintRadius = effectiveProjectilePaint(weapon);
        int painted = shooterSession != null
                ? paintAt(center.getBlock(), shooterSession, paintRadius)
                : paintAt(center.getBlock(), team, paintRadius);
        if (painted == 0) {
            Block below = center.getBlock().getRelative(0, -1, 0);
            if (shooterSession != null) {
                paintAt(below, shooterSession, paintRadius);
            } else {
                paintAt(below, team, paintRadius);
            }
        }

        boolean blaster = weapon.projectile() == WeaponType.WeaponProjectile.BLASTER;
        double damageRadius = blaster ? Math.min(2.6, paintRadius + 0.55) : Math.min(2.2, paintRadius + 0.35);
        for (PlayerSession session : match.sessions().values()) {
            if (session.team == team || !session.player.isOnline() || !session.alive) {
                continue;
            }
            double distance = session.player.getLocation().distance(center);
            if (distance > damageRadius + 1.0) {
                continue;
            }
            double factor = Math.max(blaster ? 0.35 : 0.45,
                    1.0 - distance / (damageRadius + 1.0));
            match.damage(session, weapon.damage() * factor, shooter);
            session.player.playSound(session.player.getLocation(), Sound.ENTITY_PLAYER_HURT,
                    0.7f, 1.0f);
        }

        Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), 1.3f);
        if (blaster) {
            world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
            world.spawnParticle(Particle.DUST, center, 50, 1.2, 0.8, 1.2, 0, dust);
            world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.1f);
        } else {
            world.spawnParticle(Particle.SPLASH, center, 40, 1.4, 0.5, 1.4, 0.05);
            world.spawnParticle(Particle.DUST, center, 35, 1.2, 0.6, 1.2, 0, dust);
            world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 0.9f, 1.4f);
        }
        world.spawnParticle(Particle.BLOCK, center, 25, 1.1, 0.5, 1.1, 0, team.inkBlock());
    }

    private static Location impactCenter(ProjectileHitEvent event, Projectile projectile) {
        Block hitBlock = event.getHitBlock();
        Entity hitEntity = event.getHitEntity();
        if (hitBlock != null) {
            return hitBlock.getLocation().add(0.5, 0.5, 0.5);
        }
        if (hitEntity != null) {
            return hitEntity.getLocation().add(0, 1.0, 0);
        }
        return projectile.getLocation();
    }

    // ------------------------------------------------------------------
    // All 14 Sub Weapons
    // ------------------------------------------------------------------

    public void throwBomb(Player player, PlayerSession session) {
        Match match = plugin.games().active();
        if (match == null || match.state() != Match.State.PLAYING || session == null
                || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        Settings settings = plugin.settings();
        SubWeapon sub = session.weapon.subWeapon();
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

        player.sendActionBar(Component.text(sub.displayName() + "！", session.team.textColor()));

        switch (sub.behavior()) {
            case MINE -> placeInkMine(player, session, sub);
            case BEAKON -> placeSquidBeakon(player, session, sub);
            case ANGLE -> fireAngleShooter(player, session, sub);
            default -> launchSubProjectile(player, session, sub);
        }
    }

    private void launchSubProjectile(Player player, PlayerSession session, SubWeapon sub) {
        Location eye = player.getEyeLocation();
        Snowball snowball = player.getWorld().spawn(eye, Snowball.class);
        snowball.setShooter(player);
        snowball.setItem(plugin.weapons().createSubItem(sub, session.team));
        Vector velocity = eye.getDirection().clone();
        if (sub.seek()) {
            Player target = nearestEnemy(player, session, 20.0);
            if (target != null) {
                Vector toTarget = target.getEyeLocation().toVector()
                        .subtract(eye.toVector()).normalize();
                velocity = velocity.clone().multiply(0.35).add(toTarget.multiply(0.65)).normalize();
            }
        }
        velocity.multiply(sub.velocity()).add(new Vector(0, sub.arc(), 0));
        snowball.setVelocity(velocity);
        snowball.getPersistentDataContainer().set(plugin.bombKey(), PersistentDataType.STRING,
                session.team.name());
        snowball.getPersistentDataContainer().set(plugin.subKey(), PersistentDataType.STRING,
                sub.id());
        if (sub.roll()) {
            startRollingTrail(snowball, session);
        }
        player.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.8f, 0.9f);
        Bukkit.getScheduler().runTaskLater(plugin, snowball::remove, 100L);
    }

    /** Ink Mine: planted at feet; triggers when an enemy walks near, painting & glowing them. */
    private void placeInkMine(Player player, PlayerSession session, SubWeapon sub) {
        Location anchor = player.getLocation().clone();
        World world = anchor.getWorld();
        paintAt(anchor.getBlock().getRelative(0, -1, 0), session, 1.5);
        world.playSound(anchor, Sound.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON, 0.8f, 1.2f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Match match = plugin.games().active();
            if (match == null || match.state() != Match.State.PLAYING || ++ticks[0] > 80) {
                task.cancel();
                return;
            }
            if (ticks[0] % 4 == 0) {
                world.spawnParticle(Particle.DUST, anchor.clone().add(0, 0.15, 0), 3,
                        0.25, 0.05, 0.25, 0, new Particle.DustOptions(session.team.inkColor(), 0.9f));
            }
            for (PlayerSession enemy : match.sessions().values()) {
                if (enemy.team == session.team || !enemy.alive || !enemy.player.isOnline()) {
                    continue;
                }
                if (enemy.player.getLocation().distanceSquared(anchor) <= 9.0) {
                    task.cancel();
                    explodeSub(match, anchor, session.team, session, sub);
                    match.glow(enemy, 140);
                    return;
                }
            }
        }, 5L, 5L);
    }

    /** Squid Beakon: placed at feet; teammates can Super Jump to it from the tactical map and it buffs nearby allies. */
    private void placeSquidBeakon(Player player, PlayerSession session, SubWeapon sub) {
        Match activeMatch = plugin.games().active();
        if (activeMatch == null) {
            return;
        }
        Location anchor = player.getLocation().clone();
        World world = anchor.getWorld();
        paintAt(anchor.getBlock().getRelative(0, -1, 0), session, 2.0);
        world.playSound(anchor, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.5f);
        Match.Beakon beakon = activeMatch.registerBeakon(session, anchor);
        player.sendActionBar(Component.text("ジャンプビーコンを設置！ 戦況マップから飛べます", NamedTextColor.YELLOW));
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Match match = plugin.games().active();
            if (match != activeMatch || match.state() != Match.State.PLAYING
                    || !match.hasBeakon(beakon.id()) || ++ticks[0] > 90) {
                if (match == activeMatch) {
                    match.removeBeakon(beakon.id());
                }
                task.cancel();
                return;
            }
            world.spawnParticle(Particle.END_ROD, anchor.clone().add(0, 0.8, 0), 6, 0.3, 0.5, 0.3, 0.02);
            world.spawnParticle(Particle.DUST, anchor.clone().add(0, 0.2, 0), 6,
                    0.5, 0.1, 0.5, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
            for (PlayerSession ally : match.sessions().values()) {
                if (ally.team != session.team || !ally.alive || !ally.player.isOnline()) {
                    continue;
                }
                if (ally.player.getLocation().distanceSquared(anchor) <= 20.25) {
                    ally.ink = Math.min(plugin.settings().inkMax, ally.ink + 10.0);
                    double maxHp = ally.player.getMaxHealth();
                    ally.player.setHealth(Math.min(maxHp, ally.player.getHealth() + 1.5));
                    ally.player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 35, 0,
                            true, false, false), true);
                }
            }
        }, 10L, 10L);
    }

    /** Angle Shooter: instant long-range laser that damages, paints, and marks enemies. */
    private void fireAngleShooter(Player player, PlayerSession session, SubWeapon sub) {
        Match match = plugin.games().active();
        if (match == null) {
            return;
        }
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().clone().normalize();
        World world = eye.getWorld();
        double range = 34.0;
        RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, range, FluidCollisionMode.NEVER, true);
        RayTraceResult entityHit = world.rayTraceEntities(eye, direction, range, 0.75,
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

        drawTrail(world, eye, end, session.team, true);
        world.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.8f);

        if (hitEntity && entityHit.getHitEntity() instanceof Player target) {
            PlayerSession targetSession = targetSession(session, target);
            if (targetSession != null && targetSession.team != session.team) {
                double dmg = plugin.settings().bombDamage * sub.damageMultiplier() * session.bombPowerMultiplier();
                match.damage(targetSession, dmg, player, true);
                match.glow(targetSession, 160);
                paintAt(target.getLocation().subtract(0, 1, 0).getBlock(), session, 2.0);
                world.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.8f);
            }
        } else if (blockHit != null && blockHit.getHitBlock() != null) {
            Location impact = blockHit.getHitPosition().toLocation(world);
            paintAt(blockHit.getHitBlock(), session, 2.2);
            world.spawnParticle(Particle.DUST, impact, 25, 0.5, 0.5, 0.5, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.3f));
        }
    }

    /** The Curling Bomb paints the floor while it travels. */
    private void startRollingTrail(Snowball snowball, PlayerSession session) {
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Match match = plugin.games().active();
            if (!snowball.isValid() || match == null || !match.contains(session.uuid)
                    || !session.alive || ++ticks[0] > 60) {
                task.cancel();
                return;
            }
            plugin.arena().paintAtOrBelow(snowball.getLocation().getBlock(),
                    session.team, 1.2);
        }, 1L, 2L);
    }

    private Player nearestEnemy(Player player, PlayerSession session, double range) {
        Match match = plugin.games().active();
        if (match == null) {
            return null;
        }
        Player best = null;
        double bestDistance = range * range;
        for (PlayerSession other : match.sessions().values()) {
            if (other.team == session.team || !other.alive || !other.player.isOnline()) {
                continue;
            }
            double distance = other.player.getLocation().distanceSquared(player.getLocation());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = other.player;
            }
        }
        return best;
    }

    public static long subCooldownMs(Settings settings, WeaponType weapon) {
        SubWeapon sub = weapon == null ? SubWeapon.SPLAT_BOMB : weapon.subWeapon();
        return Math.max(400L, Math.round(settings.bombCooldownMs * sub.cooldownMultiplier()));
    }

    public static double subInkCost(Settings settings, PlayerSession session) {
        if (session == null) {
            return settings.bombCost;
        }
        return settings.bombCost * session.weapon.subWeapon().inkCostMultiplier()
                * session.bombInkCostMultiplier();
    }

    private void handleBombHit(ProjectileHitEvent event) {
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
        Match match = plugin.games().active();
        Location center = impactCenter(event, projectile);
        Vector vel = projectile.getVelocity().clone();
        Player shooter = projectile.getShooter() instanceof Player player ? player : null;
        projectile.remove();

        if (match == null) {
            return;
        }
        PlayerSession shooterSession = shooter != null ? match.session(shooter) : null;

        switch (sub.behavior()) {
            case SPRINKLER -> runSprinkler(match, center, team, shooterSession);
            case WALL -> runSplashWall(match, center, team, shooterSession);
            case SENSOR -> runPointSensor(match, center, team, shooterSession, sub);
            case MIST -> runToxicMist(match, center, team, shooterSession, sub);
            case FIZZY -> runFizzyBomb(match, center, vel, team, shooterSession, sub);
            case TORPEDO -> runTorpedo(match, center, team, shooterSession, sub);
            default -> explodeSub(match, center, team, shooterSession, sub);
        }
    }

    private void runSprinkler(Match match, Location center, GameTeam team, PlayerSession shooter) {
        World world = center.getWorld();
        paintAtOrTeam(center.getBlock(), shooter, team, 2.2);
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 0.8f, 1.5f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (plugin.games().active() != match || match.state() != Match.State.PLAYING || ++ticks[0] > 12) {
                task.cancel();
                return;
            }
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            double angle = rnd.nextDouble() * Math.PI * 2;
            double dist = 0.8 + rnd.nextDouble() * 2.8;
            Location drop = center.clone().add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
            paintAtOrTeam(drop.getBlock(), shooter, team, 1.6);
            world.spawnParticle(Particle.SPLASH, center.clone().add(0, 0.6, 0), 12, 0.8, 0.4, 0.8, 0.05);
            world.spawnParticle(Particle.DUST, drop.clone().add(0, 0.3, 0), 10, 0.4, 0.2, 0.4, 0,
                    new Particle.DustOptions(team.inkColor(), 1.1f));
        }, 10L, 10L);
    }

    private void runSplashWall(Match match, Location center, GameTeam team, PlayerSession shooter) {
        World world = center.getWorld();
        paintAtOrTeam(center.getBlock(), shooter, team, 2.4);
        world.playSound(center, Sound.BLOCK_GLASS_PLACE, 0.9f, 1.2f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (plugin.games().active() != match || match.state() != Match.State.PLAYING || ++ticks[0] > 20) {
                task.cancel();
                return;
            }
            world.spawnParticle(Particle.DUST, center.clone().add(0, 1.0, 0), 22, 1.4, 0.9, 1.4, 0,
                    new Particle.DustOptions(team.inkColor(), 1.4f));
            long now = System.currentTimeMillis();
            for (PlayerSession ps : match.sessions().values()) {
                if (!ps.alive || !ps.player.isOnline()) continue;
                double d2 = ps.player.getLocation().distanceSquared(center);
                if (ps.team == team && d2 <= 9.0) {
                    ps.shieldUntil = Math.max(ps.shieldUntil, now + 600L);
                } else if (ps.team != team && d2 <= 4.0) {
                    match.damage(ps, 2.0, shooter == null ? null : shooter.player, true);
                }
            }
        }, 1L, 5L);
    }

    private void runPointSensor(Match match, Location center, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        World world = center.getWorld();
        double radius = plugin.settings().bombRadius * sub.radiusMultiplier();
        world.spawnParticle(Particle.END_ROD, center, 40, radius * 0.4, 0.8, radius * 0.4, 0.05);
        world.playSound(center, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.7f);
        paintAtOrTeam(center.getBlock(), shooter, team, 1.8);
        for (PlayerSession target : match.sessions().values()) {
            if (target.team == team || !target.alive || !target.player.isOnline()) continue;
            if (target.player.getLocation().distance(center) <= radius + 1.5) {
                match.glow(target, 160);
                target.player.sendActionBar(Component.text("マーキングされた！", NamedTextColor.YELLOW));
            }
        }
    }

    private void runToxicMist(Match match, Location center, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        World world = center.getWorld();
        double radius = plugin.settings().bombRadius * sub.radiusMultiplier();
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 0.7f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (plugin.games().active() != match || match.state() != Match.State.PLAYING || ++ticks[0] > 16) {
                task.cancel();
                return;
            }
            world.spawnParticle(Particle.WITCH, center.clone().add(0, 0.8, 0), 25,
                    radius * 0.45, 0.6, radius * 0.45, 0.01);
            for (PlayerSession target : match.sessions().values()) {
                if (target.team == team || !target.alive || !target.player.isOnline()) continue;
                if (target.player.getLocation().distance(center) <= radius) {
                    target.ink = Math.max(0, target.ink - 8.0);
                    target.player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1,
                            true, false, false), true);
                }
            }
        }, 1L, 5L);
    }

    private void runFizzyBomb(Match match, Location center, Vector velocity, GameTeam team,
                              PlayerSession shooter, SubWeapon sub) {
        Vector horiz = velocity.clone().setY(0);
        if (horiz.lengthSquared() < 0.01) {
            horiz = new Vector(0, 0, 1);
        }
        horiz.normalize();
        for (int i = 0; i < 3; i++) {
            Location hop = center.clone().add(horiz.clone().multiply(i * 2.4));
            long delay = i * 7L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.games().active() == match && match.state() == Match.State.PLAYING) {
                    explodeSub(match, hop, team, shooter, sub);
                }
            }, delay);
        }
    }

    private void runTorpedo(Match match, Location center, GameTeam team, PlayerSession shooter, SubWeapon sub) {
        explodeSub(match, center, team, shooter, sub);
        // Secondary splash droplets around impact
        for (int i = 0; i < 4; i++) {
            double angle = i * (Math.PI / 2.0) + 0.4;
            Location splash = center.clone().add(Math.cos(angle) * 2.5, 0, Math.sin(angle) * 2.5);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.games().active() == match && match.state() == Match.State.PLAYING) {
                    paintAtOrTeam(splash.getBlock(), shooter, team, 1.8);
                    splash.getWorld().spawnParticle(Particle.DUST, splash.clone().add(0, 0.4, 0),
                            14, 0.5, 0.3, 0.5, 0, new Particle.DustOptions(team.inkColor(), 1.1f));
                }
            }, 6L);
        }
    }

    private void explodeSub(Match match, Location center, GameTeam team,
                            PlayerSession shooterSession, SubWeapon sub) {
        Settings settings = plugin.settings();
        World world = center.getWorld();
        Player shooter = shooterSession == null ? null : shooterSession.player;
        double power = shooterSession == null ? 1.0 : shooterSession.bombPowerMultiplier();
        double blastRadius = settings.bombRadius * sub.radiusMultiplier() * power;
        double paintRadius = settings.bombPaintRadius * sub.paintMultiplier() * power;

        int painted = paintAtOrTeam(center.getBlock(), shooterSession, team, paintRadius);
        if (painted == 0) {
            paintAtOrTeam(center.getBlock().getRelative(0, -1, 0), shooterSession, team, paintRadius);
        }
        for (PlayerSession session : match.sessions().values()) {
            if (session.team == team || !session.player.isOnline() || !session.alive) {
                continue;
            }
            double distance = session.player.getLocation().distance(center);
            if (distance > blastRadius + 1.0) {
                continue;
            }
            double factor = Math.max(0.35, 1.0 - distance / (blastRadius + 1.0));
            match.damage(session, settings.bombDamage * sub.damageMultiplier() * factor * power, shooter, true);
            session.player.playSound(session.player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.7f, 1.0f);
        }

        Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), 1.3f);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
        world.spawnParticle(Particle.DUST, center, 55, blastRadius * 0.5,
                blastRadius * 0.35, blastRadius * 0.5, 0, dust);
        world.spawnParticle(Particle.BLOCK, center, 25, 1.2, 0.6, 1.2, 0, team.inkBlock());
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.1f);
        world.playSound(center, Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 1.4f);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private int paintAtOrTeam(Block block, PlayerSession session, GameTeam team, double radius) {
        return session != null ? paintAt(block, session, radius) : paintAt(block, team, radius);
    }

    private int paintAt(Block block, PlayerSession session, double radius) {
        if (block == null || session == null) {
            return 0;
        }
        int changed = plugin.arena().paintAtOrBelow(block, session.team, radius);
        if (changed > 0) {
            session.paintedBlocks += changed;
            session.addSpecial(changed * 0.5);
        }
        return changed;
    }

    private int paintAt(Block block, GameTeam team, double radius) {
        if (block == null) {
            return 0;
        }
        return plugin.arena().paintAtOrBelow(block, team, radius);
    }

    private void drawTrail(World world, Location from, Vector to, GameTeam team, boolean thick) {
        Vector direction = to.clone().subtract(from.toVector());
        double length = direction.length();
        if (length <= 0.001) {
            return;
        }
        direction.normalize();
        Particle.DustOptions dust = new Particle.DustOptions(team.inkColor(), thick ? 1.15f : 0.85f);
        double step = thick ? 0.45 : 0.7;
        for (double distance = 0.4; distance < length; distance += step) {
            Location point = from.clone().add(direction.clone().multiply(distance));
            world.spawnParticle(Particle.DUST, point, 1, 0.02, 0.02, 0.02, 0, dust);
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

    private static Sound lineSound(WeaponType weapon) {
        return switch (weapon.weaponCategory()) {
            case SPLATANA -> Sound.ITEM_TRIDENT_RETURN;
            default -> Sound.ENTITY_PLAYER_ATTACK_SWEEP;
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

    /** Balanced ray range for Minecraft stages (prevents extreme map-wide sniping while keeping class identity). */
    private static double effectiveRange(Settings settings, WeaponType weapon) {
        double raw = baseRange(settings, weapon);
        if (weapon == WeaponType.SPLATTERSHOT) {
            return Math.max(8.0, Math.min(26.0, raw));
        }
        return Math.max(8.5, Math.min(30.0, raw * 0.72));
    }

    /** Balanced per-pellet paint radius so high-ROF & multi-pellet weapons don't flood huge areas per click. */
    private static double effectiveRayPaint(Settings settings, WeaponType weapon, int pellets) {
        double raw = basePaint(settings, weapon);
        double scaled = weapon == WeaponType.SPLATTERSHOT ? raw : raw * 0.68;
        if (pellets > 1) {
            scaled /= Math.sqrt(pellets);
        }
        return Math.max(0.75, Math.min(1.65, scaled));
    }

    /** Balanced paint radius for Blasters & Sloshers (prevents 7-block-wide regular shots). */
    private static double effectiveProjectilePaint(WeaponType weapon) {
        return Math.max(1.2, Math.min(2.15, weapon.paintRadius() * 0.58));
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
