package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Squid;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.EulerAngle;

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
        final ArmorStand modelStand;
        final double savedScale;
        final InkColor inkDef;
        final Color inkColor;
        double lastX;
        double lastY;
        double lastZ;

        SquidState(ArmorStand modelStand, double savedScale, InkColor inkDef, Location loc) {
            this.modelStand = modelStand;
            this.savedScale = savedScale;
            this.inkDef = inkDef;
            this.inkColor = inkDef.bukkitColor();
            this.lastX = loc.getX();
            this.lastY = loc.getY();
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
        boolean plazaOk = settings.plazaEnabled
                && !settings.plazaWorld.isEmpty()
                && !settings.plazaRegion.isEmpty();
        boolean lobbyOk = plugin.lobby() != null && plugin.lobby().isConfigured();
        return plazaOk || lobbyOk;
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

    /** Returns true if {@code loc} lies inside the configured Plaza OR Lobby WorldGuard region. */
    public boolean isInPlaza(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return false;
        }
        if (plugin.lobby() != null && plugin.lobby().isInLobby(loc)) {
            return true;
        }
        if (!settings.plazaEnabled || settings.plazaWorld.isEmpty() || settings.plazaRegion.isEmpty()) {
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

    /** Returns true if the player is eligible for Plaza squid form (blocked in Creative/Spectator or flying). */
    private boolean canTransform(Player player) {
        if (player == null || !player.isOnline() || player.isDead()) {
            return false;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR || player.isFlying()) {
            return false;
        }
        return !plugin.games().isPlaying(player) && isInPlaza(player.getLocation());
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

        // 1. Update active squids (position, splash particles, exit if creative/spectator/left plaza/stood up)
        for (UUID uuid : new ArrayList<>(squids.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isSneaking() || !canTransform(player)) {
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
                if (player.isSneaking() && canTransform(player)) {
                    enterSquid(player);
                }
            }
        }
    }

    public void onToggleSneak(Player player, boolean sneaking) {
        if (!isConfigured() || player == null || !player.isOnline()) {
            return;
        }
        if (!canTransform(player)) {
            if (isSquid(player)) {
                exitSquid(player);
            }
            return;
        }
        if (sneaking) {
            if (!isSquid(player)) {
                enterSquid(player);
            }
        } else if (isSquid(player)) {
            exitSquid(player);
        }
    }

    public void enterSquid(Player player) {
        if (!canTransform(player) || squids.containsKey(player.getUniqueId())) {
            return;
        }
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }

        // Keep hitbox at 1.0 by default to prevent crouch-spam wall clipping; only shrink if explicitly opted in.
        double savedScale = 1.0;
        AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
        if (scaleAttr != null) {
            savedScale = scaleAttr.getBaseValue();
            if (settings.plazaShrinkHitbox && settings.plazaSquidScale < 0.99) {
                scaleAttr.setBaseValue(settings.plazaSquidScale);
            }
        }

        // Pick a vivid Splatoon 3 ink color from all 12 official colors per player
        InkColor[] palette = InkColor.values();
        InkColor inkDef = palette[Math.floorMod(player.getUniqueId().hashCode(), palette.length)];
        Color inkColor = inkDef.bukkitColor();

        // Spawn custom 3D Splatoon Squid or Octoling model on an invisible marker ArmorStand (Java & Bedrock compatible)
        PlayerSpecies species = plugin.economy() != null ? plugin.economy().species(player) : PlayerSpecies.SQUID;
        ArmorStand stand = spawnSquidModelStand(plugin, loc, inkDef, species);

        applySquidEffects(player);
        hideHeldAndArmorEquipment(player, Bukkit.getOnlinePlayers());
        squids.put(player.getUniqueId(), new SquidState(stand, savedScale, inkDef, loc));

        world.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.55f);
        world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.35, 0), 16,
                0.35, 0.2, 0.35, 0, new Particle.DustOptions(inkColor, 1.3f));
        String prefix = plugin.bedrock().isBedrock(player)
                ? ("[" + species.displayName() + "] ")
                : (species.emoji() + " ");
        player.sendActionBar(Component.text(prefix + species.displayName() + "状態（スニーク解除でヒトに戻る）",
                inkDef.rgbTextColor(), TextDecoration.BOLD));
    }

    /** Shared helper: spawns an invisible marker ArmorStand wearing our custom 3D Splatoon Squid model. */
    public static ArmorStand spawnSquidModelStand(SplatoonPlugin plugin, Location playerLoc, InkColor inkDef) {
        return spawnSquidModelStand(plugin, playerLoc, inkDef, PlayerSpecies.SQUID);
    }

    /** Shared helper: spawns an invisible marker ArmorStand wearing our custom 3D Squid or Octoling swim model. */
    public static ArmorStand spawnSquidModelStand(SplatoonPlugin plugin, Location playerLoc,
                                                  InkColor inkDef, PlayerSpecies species) {
        Location anchor = squidAnchor(playerLoc);
        ArmorStand stand = (ArmorStand) playerLoc.getWorld().spawnEntity(anchor, EntityType.ARMOR_STAND);
        stand.setPersistent(false);
        stand.setVisible(false);
        stand.setMarker(true);
        stand.setGravity(false);
        stand.setInvulnerable(true);
        stand.setSilent(true);
        stand.setBasePlate(false);
        stand.setArms(false);
        stand.setCanPickupItems(false);
        stand.setRemoveWhenFarAway(false);
        stand.getEquipment().setHelmet(plugin.weapons().createSwimModel(inkDef, species));
        stand.getPersistentDataContainer().set(plugin.plazaSquidKey(), PersistentDataType.BYTE, (byte) 1);
        return stand;
    }

    /** Shared helper: smoothly updates 3D Splatoon Squid position, yaw, jump pitch, and swimming wiggle. */
    public static void animateSquidStand(ArmorStand stand, Location playerLoc,
                                         double dx, double dy, double dz, int tickCounter) {
        animateSquidStand(stand, playerLoc, dx, dy, dz, tickCounter, false, false);
    }

    /** Overload supporting true Splatoon ink submerge (sunk into floor) and vertical wall climbing tilt. */
    public static void animateSquidStand(ArmorStand stand, Location playerLoc,
                                         double dx, double dy, double dz, int tickCounter,
                                         boolean submerged, boolean climbingWall) {
        Location anchor = playerLoc.clone().add(0, submerged ? -1.48 : -1.12, 0);
        anchor.setPitch(0f);
        stand.teleport(anchor);
        boolean moving = (dx * dx + dz * dz) > 0.0025 || (climbingWall && Math.abs(dy) > 0.02);
        double pitchRad = climbingWall
                ? -1.25
                : Math.max(-0.55, Math.min(0.55, -dy * 1.15));
        double rollRad = moving
                ? Math.sin(tickCounter * 0.55) * 0.16
                : Math.sin(tickCounter * 0.14) * 0.035;
        stand.setHeadPose(new EulerAngle(pitchRad, 0.0, rollRad));
    }

    private static final Map<org.bukkit.inventory.EquipmentSlot, org.bukkit.inventory.ItemStack> EMPTY_EQUIPMENT =
            createEmptyEquipment();

    private static Map<org.bukkit.inventory.EquipmentSlot, org.bukkit.inventory.ItemStack> createEmptyEquipment() {
        Map<org.bukkit.inventory.EquipmentSlot, org.bukkit.inventory.ItemStack> map =
                new java.util.EnumMap<>(org.bukkit.inventory.EquipmentSlot.class);
        org.bukkit.inventory.ItemStack air = new org.bukkit.inventory.ItemStack(org.bukkit.Material.AIR);
        map.put(org.bukkit.inventory.EquipmentSlot.HAND, air);
        map.put(org.bukkit.inventory.EquipmentSlot.OFF_HAND, air);
        map.put(org.bukkit.inventory.EquipmentSlot.HEAD, air);
        map.put(org.bukkit.inventory.EquipmentSlot.CHEST, air);
        map.put(org.bukkit.inventory.EquipmentSlot.LEGS, air);
        map.put(org.bukkit.inventory.EquipmentSlot.FEET, air);
        return java.util.Collections.unmodifiableMap(map);
    }

    /** Hides held item, offhand, and armor from all other players while in Squid form (no floating weapon!). */
    public static void hideHeldAndArmorEquipment(Player target, java.util.Collection<? extends Player> viewers) {
        if (target == null || !target.isOnline() || viewers == null) return;
        for (Player viewer : viewers) {
            if (viewer != null && viewer.isOnline() && !viewer.getUniqueId().equals(target.getUniqueId())) {
                viewer.sendEquipmentChange(target, EMPTY_EQUIPMENT);
            }
        }
    }

    /** Restores real held item, offhand, and armor to all other players when exiting Squid form. */
    public static void restoreHeldAndArmorEquipment(Player target, java.util.Collection<? extends Player> viewers) {
        if (target == null || !target.isOnline() || viewers == null) return;
        org.bukkit.inventory.PlayerInventory inv = target.getInventory();
        Map<org.bukkit.inventory.EquipmentSlot, org.bukkit.inventory.ItemStack> real =
                new java.util.EnumMap<>(org.bukkit.inventory.EquipmentSlot.class);
        org.bukkit.inventory.ItemStack air = new org.bukkit.inventory.ItemStack(org.bukkit.Material.AIR);
        real.put(org.bukkit.inventory.EquipmentSlot.HAND,
                inv.getItemInMainHand() == null ? air : inv.getItemInMainHand());
        real.put(org.bukkit.inventory.EquipmentSlot.OFF_HAND,
                inv.getItemInOffHand() == null ? air : inv.getItemInOffHand());
        real.put(org.bukkit.inventory.EquipmentSlot.HEAD,
                inv.getHelmet() == null ? air : inv.getHelmet());
        real.put(org.bukkit.inventory.EquipmentSlot.CHEST,
                inv.getChestplate() == null ? air : inv.getChestplate());
        real.put(org.bukkit.inventory.EquipmentSlot.LEGS,
                inv.getLeggings() == null ? air : inv.getLeggings());
        real.put(org.bukkit.inventory.EquipmentSlot.FEET,
                inv.getBoots() == null ? air : inv.getBoots());
        for (Player viewer : viewers) {
            if (viewer != null && viewer.isOnline() && !viewer.getUniqueId().equals(target.getUniqueId())) {
                viewer.sendEquipmentChange(target, real);
            }
        }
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
        if (st.modelStand != null && !st.modelStand.isDead()) {
            st.modelStand.remove();
        }
        if (player != null && player.isOnline()) {
            AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
            if (scaleAttr != null && Math.abs(scaleAttr.getBaseValue() - st.savedScale) > 0.001) {
                pushOutOfSolidWalls(player);
                scaleAttr.setBaseValue(st.savedScale);
            }
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
            player.removePotionEffect(PotionEffectType.SPEED);
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
            restoreHeldAndArmorEquipment(player, Bukkit.getOnlinePlayers());
            Location loc = player.getLocation();
            loc.getWorld().playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.45f, 1.85f);
            loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.4, 0), 12,
                    0.3, 0.2, 0.3, 0, new Particle.DustOptions(st.inkColor, 1.1f));
        }
    }

    private void updateSquidEntity(Player player, SquidState st) {
        Location loc = player.getLocation();
        if (st.modelStand == null || st.modelStand.isDead() || !st.modelStand.getWorld().equals(loc.getWorld())) {
            exitSquid(player.getUniqueId(), player);
            return;
        }
        double dx = loc.getX() - st.lastX;
        double dy = loc.getY() - st.lastY;
        double dz = loc.getZ() - st.lastZ;
        st.lastX = loc.getX();
        st.lastY = loc.getY();
        st.lastZ = loc.getZ();

        animateSquidStand(st.modelStand, loc, dx, dy, dz, tickCounter);

        if (tickCounter % 15 == 0) {
            applySquidEffects(player);
        }
        if (tickCounter % 5 == 0) {
            hideHeldAndArmorEquipment(player, Bukkit.getOnlinePlayers());
        }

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
        // Normal ArmorStand head sits ~1.44 blocks above its feet; offset Y by -1.12 so the 3D squid glides right on the ground.
        Location anchor = playerLoc.clone().add(0, -1.12, 0);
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

    /** Removes any leftover squid entities (both 3D ArmorStand models and legacy Squids) across all loaded worlds. */
    public void purgeOrphanSquids() {
        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (isPlazaSquidEntity(stand)) {
                    stand.remove();
                }
            }
            for (Squid squid : world.getEntitiesByClass(Squid.class)) {
                if (isPlazaSquidEntity(squid)) {
                    squid.remove();
                }
            }
        }
    }

    /** Ensures a joining player isn't stuck at a non-1.0 scale after an abrupt crash or update. */
    public void normalizeOnJoin(Player player) {
        if (player == null || isSquid(player)) {
            return;
        }
        AttributeInstance scaleAttr = player.getAttribute(Attribute.SCALE);
        if (scaleAttr != null && scaleAttr.getBaseValue() < 0.99) {
            scaleAttr.setBaseValue(1.0);
        }
    }

    /** Nudges player center away from adjacent solid block faces before expanding hitbox back to 1.0. */
    public static void pushOutOfSolidWalls(Player player) {
        Location loc = player.getLocation();
        World w = loc.getWorld();
        if (w == null) {
            return;
        }
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        double fx = loc.getX() - bx;
        double fz = loc.getZ() - bz;
        double margin = 0.32;
        boolean moved = false;

        if (fx < margin && isWallSolid(w, bx - 1, by, bz)) {
            fx = margin;
            moved = true;
        } else if (fx > 1.0 - margin && isWallSolid(w, bx + 1, by, bz)) {
            fx = 1.0 - margin;
            moved = true;
        }
        if (fz < margin && isWallSolid(w, bx, by, bz - 1)) {
            fz = margin;
            moved = true;
        } else if (fz > 1.0 - margin && isWallSolid(w, bx, by, bz + 1)) {
            fz = 1.0 - margin;
            moved = true;
        }
        if (moved) {
            Location safe = loc.clone();
            safe.setX(bx + fx);
            safe.setZ(bz + fz);
            player.teleport(safe);
        }
    }

    private static boolean isWallSolid(World w, int x, int y, int z) {
        return w.getBlockAt(x, y, z).getType().isSolid()
                || w.getBlockAt(x, y + 1, z).getType().isSolid();
    }
}
