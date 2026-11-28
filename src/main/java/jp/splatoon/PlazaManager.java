package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Squid;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Allows players inside a configured Plaza (広場) WorldGuard region to transform
 * into a Squid while sneaking (Java Shift hold / Bedrock crouch toggle), with
 * a synced visual Squid entity, fast squid swimming, squid jump, and ink splashes.
 */
public final class PlazaManager {

    private static final class SquidState {
        final Squid squid;
        final double savedScale;
        final Color inkColor;
        double lastX;
        double lastZ;

        SquidState(Squid squid, double savedScale, Color inkColor, Location loc) {
            this.squid = squid;
            this.savedScale = savedScale;
            this.inkColor = inkColor;
            this.lastX = loc.getX();
            this.lastZ = loc.getZ();
        }
    }

    private final SplatoonPlugin plugin;
    private Settings settings;
    private final Map<UUID, SquidState> squids = new HashMap<>();
    private int tickCounter;

    public PlazaManager(SplatoonPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
        if (!isConfigured()) {
            exitAll();
        }
    }

    public boolean isConfigured() {
        return settings.plazaEnabled
                && !settings.plazaWorld.isEmpty()
                && !settings.plazaRegion.isEmpty();
    }

    public String worldName() {
        return settings.plazaWorld;
    }

    public String regionId() {
        return settings.plazaRegion;
    }

    public int activeSquidCount() {
        return squids.size();
    }

    public boolean isSquid(Player player) {
        return player != null && squids.containsKey(player.getUniqueId());
    }

    public boolean isPlazaSquidEntity(Entity entity) {
        return entity != null && entity.getPersistentDataContainer()
                .has(plugin.plazaSquidKey(), PersistentDataType.BYTE);
    }

    /** Returns true if {@code loc} lies inside the configured Plaza WorldGuard region. */
    public boolean isInPlaza(Location loc) {
        if (!isConfigured() || loc == null || loc.getWorld() == null) {
            return false;
        }
        if (!loc.getWorld().getName().equals(settings.plazaWorld)) {
            return false;
        }
        ProtectedRegion region = plugin.stages().region(loc.getWorld(), settings.plazaRegion);
        if (region == null) {
            return false;
        }
        return region.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    /** Called every server tick to sync squid entities, effects, and boundary exits. */
    public void tick() {
        tickCounter++;
        if (!isConfigured()) {
            if (!squids.isEmpty()) {
                exitAll();
            }
            return;
        }

        // 1. Update active squids (position, air supply, splash particles, exit if left plaza / stood up)
        for (UUID uuid : new ArrayList<>(squids.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline() || player.isDead()
                    || plugin.games().isPlaying(player)
                    || !player.isSneaking()
                    || !isInPlaza(player.getLocation())) {
                exitSquid(uuid, player);
                continue;
            }
            SquidState st = squids.get(uuid);
            if (st == null) continue;
            updateSquidEntity(player, st);
        }

        // 2. Check online players inside plaza who started sneaking (covers join/teleport while sneaking)
        if (tickCounter % 2 == 0) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (squids.containsKey(player.getUniqueId())) {
                    continue;
                }
                if (player.isSneaking() && !player.isDead()
                        && !plugin.games().isPlaying(player)
                        && isInPlaza(player.getLocation())) {
                    enterSquid(player);
                }
            }
        }
    }

    public void onToggleSneak(Player player, boolean sneaking) {
        if (!isConfigured() || player == null || !player.isOnline()) {
            return;
        }
        if (plugin.games().isPlaying(player)) {
            if (isSquid(player)) {
                exitSquid(player);
            }
            return;
        }
        if (sneaking) {
            if (isInPlaza(player.getLocation()) && !isSquid(player)) {
                enterSquid(player);
            }
        } else if (isSquid(player)) {
            exitSquid(player);
        }
    }

    public void enterSquid(Player player) {
        if (player == null || !player.isOnline() || squids.containsKey(player.getUniqueId())) {
            return;
        }
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }

        // Save scale attribute and compact the player slightly for squid feel
        double savedScale = 1.0;
        AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
        if (scaleAttr != null) {
            savedScale = scaleAttr.getBaseValue();
            scaleAttr.setBaseValue(settings.plazaSquidScale);
        }

        // Spawn visual non-persistent Squid entity
        Location squidLoc = squidAnchor(loc);
        Squid squid = (Squid) world.spawnEntity(squidLoc, EntityType.GLOW_SQUID);
        squid.setPersistent(false);
        squid.setInvulnerable(true);
        squid.setAI(false);
        squid.setGravity(false);
        squid.setCollidable(false);
        squid.setSilent(true);
        squid.setRemoveWhenFarAway(false);
        squid.setRemainingAir(squid.getMaximumAir());
        squid.getPersistentDataContainer().set(plugin.plazaSquidKey(), PersistentDataType.BYTE, (byte) 1);

        // Pick a vivid Splatoon 3 ink color from all 12 official colors per player
        InkColor[] palette = InkColor.values();
        Color inkColor = palette[Math.floorMod(player.getUniqueId().hashCode(), palette.length)].bukkitColor();

        applySquidEffects(player);
        squids.put(player.getUniqueId(), new SquidState(squid, savedScale, inkColor, loc));

        world.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.55f);
        world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.35, 0), 16,
                0.35, 0.2, 0.35, 0, new Particle.DustOptions(inkColor, 1.3f));
        player.sendActionBar(Component.text("🦑 イカ状態（スニーク解除でヒトに戻る）",
                NamedTextColor.AQUA, TextDecoration.BOLD));
    }

    public void exitSquid(Player player) {
        if (player == null) {
            return;
        }
        exitSquid(player.getUniqueId(), player);
    }

    private void exitSquid(UUID uuid, Player player) {
        SquidState st = squids.remove(uuid);
        if (st == null) {
            return;
        }
        if (st.squid != null && !st.squid.isDead()) {
            st.squid.remove();
        }
        if (player != null && player.isOnline()) {
            AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
            if (scaleAttr != null) {
                scaleAttr.setBaseValue(st.savedScale);
            }
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
            player.removePotionEffect(PotionEffectType.SPEED);
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
            Location loc = player.getLocation();
            loc.getWorld().playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.45f, 1.85f);
            loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.4, 0), 12,
                    0.3, 0.2, 0.3, 0, new Particle.DustOptions(st.inkColor, 1.1f));
        }
    }

    private void updateSquidEntity(Player player, SquidState st) {
        Location loc = player.getLocation();
        if (st.squid == null || st.squid.isDead() || !st.squid.getWorld().equals(loc.getWorld())) {
            exitSquid(player.getUniqueId(), player);
            return;
        }
        st.squid.setRemainingAir(st.squid.getMaximumAir());
        st.squid.teleport(squidAnchor(loc));

        if (tickCounter % 15 == 0) {
            applySquidEffects(player);
        }

        double dx = loc.getX() - st.lastX;
        double dz = loc.getZ() - st.lastZ;
        st.lastX = loc.getX();
        st.lastZ = loc.getZ();
        if (dx * dx + dz * dz > 0.004 && tickCounter % 2 == 0) {
            loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.18, 0), 4,
                    0.22, 0.08, 0.22, 0, new Particle.DustOptions(st.inkColor, 1.15f));
            loc.getWorld().spawnParticle(Particle.SPLASH, loc.clone().add(0, 0.15, 0), 2,
                    0.18, 0.05, 0.18, 0.02);
        }
    }

    private void applySquidEffects(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 45, 0, true, false, false), true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45,
                settings.plazaSwimSpeedAmplifier, true, false, false), true);
        if (settings.plazaJumpBoostAmplifier >= 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 45,
                    settings.plazaJumpBoostAmplifier, true, false, false), true);
        }
    }

    private static Location squidAnchor(Location playerLoc) {
        // Slightly behind & low so first-person view stays clear while third-person / others see the squid cleanly.
        double rad = Math.toRadians(playerLoc.getYaw());
        double backX = Math.sin(rad) * 0.28;
        double backZ = -Math.cos(rad) * 0.28;
        Location anchor = playerLoc.clone().add(backX, 0.05, backZ);
        anchor.setPitch(0f);
        return anchor;
    }

    /** Cleans up all active squids and restores every player (called on disable/reload). */
    public void exitAll() {
        for (UUID uuid : new ArrayList<>(squids.keySet())) {
            exitSquid(uuid, Bukkit.getPlayer(uuid));
        }
        squids.clear();
        purgeOrphanSquids();
    }

    /** Removes any leftover plaza squid entities across all loaded worlds. */
    public void purgeOrphanSquids() {
        for (World world : Bukkit.getWorlds()) {
            for (Squid squid : world.getEntitiesByClass(Squid.class)) {
                if (isPlazaSquidEntity(squid)) {
                    squid.remove();
                }
            }
        }
    }

    /** Ensures a joining player isn't stuck at a non-1.0 scale after an abrupt crash. */
    public void normalizeOnJoin(Player player) {
        if (player == null || isSquid(player)) {
            return;
        }
        AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
        if (scaleAttr != null && Math.abs(scaleAttr.getBaseValue() - settings.plazaSquidScale) < 0.01) {
            scaleAttr.setBaseValue(1.0);
        }
    }
}
