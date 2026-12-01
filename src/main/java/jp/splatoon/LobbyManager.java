package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * WorldGuard-backed Splatoon 3 Test-Range Lobby (ロビー):
 * <ul>
 *   <li>Defines the Lobby as a WorldGuard region ({@code /splatoon lobby set [リージョン名]})</li>
 *   <li>Dedicated Lobby Paint Wand ({@code /splatoon lobby wand}) to mark paintable (🟢) and
 *       non-paintable (🔴) blocks inside the Lobby, with green/red particle visualization</li>
 *   <li>Allows live weapon practice painting inside the Lobby (respecting 🟢/🔴/only-selected rules
 *       and never painting BARRIER/LIGHT/STRUCTURE_VOID/BEDROCK), with clean instant & shutdown restore</li>
 * </ul>
 */
public final class LobbyManager {

    private static final class PlayerWandState {
        boolean enabled;
        boolean preview;
        PaintWandManager.WandMode mode = PaintWandManager.WandMode.UNPAINTABLE;
    }

    private static final Particle.DustOptions DUST_PAINTABLE =
            new Particle.DustOptions(Color.fromRGB(52, 235, 96), 1.25f);
    private static final Particle.DustOptions DUST_UNPAINTABLE =
            new Particle.DustOptions(Color.fromRGB(240, 48, 56), 1.25f);
    private static final double PREVIEW_RADIUS_SQ = 48.0 * 48.0;
    private static final int MAX_PREVIEW_BLOCKS = 400;

    private final SplatoonPlugin plugin;
    private Settings settings;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Set<UUID> boostedPracticeWalk = new java.util.HashSet<>();

    private boolean onlySelectedPaintable;
    private final Set<Stage.BlockPos> paintableBlocks = new LinkedHashSet<>();
    private final Set<Stage.BlockPos> unpaintableBlocks = new LinkedHashSet<>();

    private final Map<UUID, PlayerWandState> wandStates = new HashMap<>();
    private final Map<Stage.BlockPos, BlockData> paintedOriginals = new LinkedHashMap<>();
    private final Map<UUID, Long> lastPracticeShotAt = new HashMap<>();
    private final Map<UUID, WeaponType> trialWeapons = new HashMap<>();
    private final Map<UUID, DamageCombo> damageCombos = new HashMap<>();
    private final List<RangeTarget> targets = new ArrayList<>();

    private static final class DamageCombo {
        double total;
        long lastHitAt;
    }

    private static final class RangeTarget {
        final String worldName;
        final double originX;
        final double originY;
        final double originZ;
        final boolean moving;
        final double axisX;
        final double axisZ;
        final double moveRadius;
        double phase;
        double hp = 100.0;
        long lastHitAt;
        long respawnAt;
        org.bukkit.entity.ArmorStand stand;

        RangeTarget(String worldName, double x, double y, double z, boolean moving,
                    double axisX, double axisZ, double moveRadius) {
            this.worldName = worldName;
            this.originX = x;
            this.originY = y;
            this.originZ = z;
            this.moving = moving;
            this.axisX = axisX;
            this.axisZ = axisZ;
            this.moveRadius = moveRadius;
        }

        Location currentLocation(World world) {
            double off = moving ? Math.sin(phase) * moveRadius : 0.0;
            return new Location(world, originX + axisX * off, originY, originZ + axisZ * off);
        }
    }

    public LobbyManager(SplatoonPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.file = new File(plugin.getDataFolder(), "lobby.yml");
        load();
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
        if (!isConfigured()) {
            restorePaintedBlocks();
        }
    }

    public boolean isConfigured() {
        return settings.lobbyEnabled
                && !settings.lobbyWorld.isEmpty()
                && !settings.lobbyRegion.isEmpty();
    }

    public String worldName() {
        return settings.lobbyWorld;
    }

    public String regionId() {
        return settings.lobbyRegion;
    }

    public boolean onlySelectedPaintable() {
        return onlySelectedPaintable;
    }

    public void setOnlySelectedPaintable(boolean value) {
        this.onlySelectedPaintable = value;
        save();
    }

    public Set<Stage.BlockPos> paintableBlocks() {
        return Collections.unmodifiableSet(paintableBlocks);
    }

    public Set<Stage.BlockPos> unpaintableBlocks() {
        return Collections.unmodifiableSet(unpaintableBlocks);
    }

    public int paintedBlockCount() {
        return paintedOriginals.size();
    }

    /** Returns true if {@code loc} lies inside the configured Lobby WorldGuard region. */
    public boolean isInLobby(Location loc) {
        if (!isConfigured() || loc == null || loc.getWorld() == null) {
            return false;
        }
        if (!loc.getWorld().getName().equals(settings.lobbyWorld)) {
            return false;
        }
        ProtectedRegion region = plugin.stages().region(loc.getWorld(), settings.lobbyRegion);
        return region != null && region.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public boolean isInLobby(Block block) {
        return block != null && isInLobby(block.getLocation());
    }

    /** Checks whether a block inside the Lobby is currently paintable under Lobby Wand rules. */
    public boolean isLobbyBlockPaintable(Block block) {
        if (block == null || !isInLobby(block)) {
            return false;
        }
        Material type = block.getType();
        if (!type.isSolid() || Arena.isNeverPaintable(type)) {
            return false;
        }
        Stage.BlockPos bp = new Stage.BlockPos(block.getX(), block.getY(), block.getZ());
        if (unpaintableBlocks.contains(bp)) {
            return false;
        }
        if (onlySelectedPaintable) {
            return paintableBlocks.contains(bp);
        }
        if (paintableBlocks.contains(bp)) {
            return true;
        }
        return !block.getRelative(0, 1, 0).getType().isSolid();
    }

    // ------------------------------------------------------------------
    // Lobby Practice Weapon & Live Painting
    // ------------------------------------------------------------------

    public boolean isLobbyWeapon(ItemStack item) {
        if (item == null || item.getItemMeta() == null) {
            return false;
        }
        Byte tag = item.getItemMeta().getPersistentDataContainer()
                .get(plugin.lobbyWeaponKey(), PersistentDataType.BYTE);
        return tag != null && tag == (byte) 1;
    }

    /** Gives or removes a Lobby Test-Range weapon matching the player's currently equipped weapon. */
    public boolean togglePracticeWeapon(Player player) {
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はロビー試し打ち武器を切り替えできません。"));
            return false;
        }
        if (!isConfigured()) {
            player.sendMessage(Text.error("ロビーの WorldGuard リージョンが未設定です。/splatoon lobby set [リージョン名] で設定してください。"));
            return false;
        }
        PlayerInventory inv = player.getInventory();
        boolean removed = removePracticeWeapon(player);
        if (removed) {
            player.sendMessage(Text.info("ロビー試し打ち武器をしまいました。"));
            return false;
        }
        if (!isInLobby(player.getLocation())) {
            player.sendMessage(Text.error("ロビーリージョン（" + settings.lobbyRegion + "）の中に入ってから実行してください。"));
            return false;
        }
        WeaponType weapon = plugin.loadouts().loadout(player).weapon();
        return equipPracticeWeapon(player, weapon, false);
    }

    /** Equips any weapon (including unowned weapons) for free trial shooting inside the Lobby! */
    public boolean equipTrialWeapon(Player player, WeaponType weapon) {
        if (weapon == null) return false;
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中は試用ブキに切り替えできません。"));
            return false;
        }
        if (!isConfigured()) {
            player.sendMessage(Text.error("ロビーの WorldGuard リージョンが未設定です。"));
            return false;
        }
        if (!isInLobby(player.getLocation())) {
            player.sendMessage(Text.error("ロビーリージョン（" + settings.lobbyRegion + "）の中に入ってから実行してください。"));
            return false;
        }
        removePracticeWeapon(player);
        return equipPracticeWeapon(player, weapon, true);
    }

    private boolean equipPracticeWeapon(Player player, WeaponType weapon, boolean trial) {
        PlayerInventory inv = player.getInventory();
        ItemStack item = plugin.weapons().create(weapon, GameTeam.ORANGE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text((trial ? "[試用] " : "[ロビー試し打ち] ") + weapon.displayName(),
                        trial ? NamedTextColor.GOLD : NamedTextColor.AQUA, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(plugin.lobbyWeaponKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        if (trial) {
            trialWeapons.put(player.getUniqueId(), weapon);
        } else {
            trialWeapons.remove(player.getUniqueId());
        }
        if (inv.getItemInMainHand().getType() == Material.AIR) {
            inv.setItemInMainHand(item);
        } else {
            inv.addItem(item);
        }
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.7f, 1.4f);
        player.sendMessage(Text.success((trial ? "試用ブキ「" : "ロビー試し打ち武器「") + weapon.displayName()
                + "」を装備しました！ ターゲットや塗れるブロックで性能を試せます。"));
        return true;
    }

    public boolean removePracticeWeapon(Player player) {
        if (player == null) return false;
        trialWeapons.remove(player.getUniqueId());
        PlayerInventory inv = player.getInventory();
        boolean removed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            if (isLobbyWeapon(inv.getItem(i))) {
                inv.setItem(i, null);
                removed = true;
            }
        }
        return removed;
    }

    /** Fires a live practice ink shot inside the Lobby region (respecting 🟢/🔴 wand marks & BARRIER). */
    public void firePracticeShot(Player player) {
        if (!isConfigured() || plugin.games().isPlaying(player) || !isInLobby(player.getLocation())) {
            return;
        }
        GameMode gm = player.getGameMode();
        if (gm == GameMode.SPECTATOR) {
            return;
        }
        WeaponType weapon = trialWeapons.getOrDefault(player.getUniqueId(), plugin.loadouts().loadout(player).weapon());
        long now = System.currentTimeMillis();
        long cooldown = Math.max(110L, Math.min(450L, weapon.cooldownMs()));
        Long last = lastPracticeShotAt.get(player.getUniqueId());
        if (last != null && now - last < cooldown) {
            return;
        }
        lastPracticeShotAt.put(player.getUniqueId(), now);

        InkColor[] palette = InkColor.values();
        InkColor color = palette[Math.floorMod(player.getUniqueId().hashCode(), palette.length)];
        World world = player.getWorld();

        // Roller practice flick: Jump + Right-Click = Vertical Flick (タテ振り) with 3D vertical slam motion!
        if (weapon.weaponCategory() == WeaponCategory.ROLLER || weapon == WeaponType.GRIZZCO_ROLLER) {
            Location base = player.getLocation();
            boolean verticalFlick = !player.isOnGround()
                    || player.getVelocity().getY() > 0.04
                    || player.getFallDistance() > 0.05
                    || base.clone().subtract(0, 0.22, 0).getBlock().isPassable();
            Weapons.setRollerVerticalFlag(player.getInventory().getItemInMainHand(), verticalFlick);
            Vector hDir = base.getDirection().clone().setY(0);
            if (hDir.lengthSquared() < 0.0001) hDir = new Vector(0, 0, 1);
            hDir.normalize();
            Vector perp = new Vector(-hDir.getZ(), 0, hDir.getX());
            double length = verticalFlick
                    ? Math.max(7.5, Math.min(13.0, weapon.lineLength() * 1.12))
                    : Math.max(3.8, Math.min(6.2, weapon.lineLength() * 0.56));
            double halfWidth = verticalFlick ? 0.55 : Math.max(1.0, Math.min(1.75, weapon.lineWidth() * 0.52));
            Particle.DustOptions inkDust = new Particle.DustOptions(color.bukkitColor(), verticalFlick ? 1.35f : 1.15f);
            for (double f = 0.8; f <= length; f += 0.9) {
                for (double lat = -halfWidth; lat <= halfWidth + 0.01; lat += 0.9) {
                    Location pt = base.clone().add(hDir.clone().multiply(f)).add(perp.clone().multiply(lat));
                    Block tb = pt.getBlock();
                    if (paintLobbyArea(tb, color, 0.9) == 0) {
                        for (int dy = 1; dy <= 3; dy++) {
                            if (paintLobbyArea(tb.getRelative(0, -dy, 0), color, 0.9) > 0) break;
                        }
                    }
                    if (verticalFlick) {
                        double arcY = 0.35 + Math.sin((f / length) * Math.PI) * 1.85;
                        world.spawnParticle(Particle.DUST, pt.clone().add(0, arcY, 0), 2, 0.08, 0.22, 0.08, 0, inkDust);
                    }
                }
            }
            world.playSound(base, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.85f, verticalFlick ? 0.72f : 1.15f);
            if (verticalFlick) {
                world.playSound(base, Sound.ENTITY_PLAYER_SPLASH, 0.75f, 0.82f);
            }
            hitTestTargets(player, weapon, color, base.clone().add(0, 1.0, 0),
                    base.clone().add(0, 1.0, 0).add(hDir.clone().multiply(length)), halfWidth + 0.65);
            return;
        }

        double range = weapon.range() > 0
                ? Math.max(7.5, Math.min(22.0, weapon.range() * 0.55))
                : Math.max(4.0, Math.min(8.5, weapon.lineLength() * 0.65));
        double paintRadius = Math.max(0.85, Math.min(1.65, weapon.paintRadius() * 0.62));

        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        if (world == null) return;

        RayTraceResult hit = world.rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Vector end = (hit != null && hit.getHitPosition() != null)
                ? hit.getHitPosition()
                : eye.toVector().add(dir.clone().multiply(range));

        hitTestTargets(player, weapon, color, eye, end.toLocation(world), 0.75);

        Particle.DustOptions dust = new Particle.DustOptions(color.bukkitColor(), 0.95f);
        double len = eye.toVector().distance(end);
        for (double d = 0.6; d < len; d += 0.75) {
            world.spawnParticle(Particle.DUST, eye.clone().add(dir.clone().multiply(d)), 1, 0.02, 0.02, 0.02, 0, dust);
        }
        world.playSound(eye, Sound.ITEM_TRIDENT_THROW, 0.35f, 1.55f);

        Block targetBlock = (hit != null && hit.getHitBlock() != null)
                ? hit.getHitBlock()
                : end.toLocation(world).getBlock();
        int painted = paintLobbyArea(targetBlock, color, paintRadius);
        if (painted == 0) {
            for (int dy = 1; dy <= 3; dy++) {
                painted = paintLobbyArea(targetBlock.getRelative(0, -dy, 0), color, paintRadius);
                if (painted > 0) break;
            }
        }
        if (painted > 0) {
            Location impact = end.toLocation(world);
            world.spawnParticle(Particle.BLOCK, impact, 8, 0.4, 0.25, 0.4, 0, color.inkBlock());
            world.playSound(impact, Sound.BLOCK_SLIME_BLOCK_PLACE, 0.4f, 1.6f);
        }
    }

    private int paintLobbyArea(Block center, InkColor color, double radius) {
        if (center == null || center.getWorld() == null) return 0;
        World world = center.getWorld();
        int box = (int) Math.ceil(radius) + 1;
        double rSq = radius * radius;
        int bx = center.getX(), by = center.getY(), bz = center.getZ();
        int changed = 0;

        for (int x = bx - box; x <= bx + box; x++) {
            for (int y = by - box; y <= by + box; y++) {
                for (int z = bz - box; z <= bz + box; z++) {
                    double dx = x - bx, dy = y - by, dz = z - bz;
                    if (dx * dx + dy * dy + dz * dz > rSq) continue;
                    Block b = world.getBlockAt(x, y, z);
                    Stage.BlockPos bp = new Stage.BlockPos(x, y, z);
                    BlockData orig = paintedOriginals.get(bp);
                    if (orig == null) {
                        if (!isLobbyBlockPaintable(b)) continue;
                        orig = b.getBlockData();
                        paintedOriginals.put(bp, orig);
                    } else if (!isInLobby(b) || unpaintableBlocks.contains(bp)
                            || Arena.isNeverPaintable(orig.getMaterial())) {
                        continue;
                    }
                    b.setBlockData(color.inkBlockFor(orig), false);
                    changed++;
                }
            }
        }
        return changed;
    }

    /** Restores every painted block inside the Lobby back to its original block data. */
    public int restorePaintedBlocks() {
        if (paintedOriginals.isEmpty()) {
            return 0;
        }
        World world = settings.lobbyWorld.isEmpty() ? null : Bukkit.getWorld(settings.lobbyWorld);
        int count = paintedOriginals.size();
        if (world != null) {
            for (Map.Entry<Stage.BlockPos, BlockData> entry : paintedOriginals.entrySet()) {
                Stage.BlockPos bp = entry.getKey();
                world.getBlockAt(bp.x(), bp.y(), bp.z()).setBlockData(entry.getValue(), false);
            }
        }
        paintedOriginals.clear();
        return count;
    }

    /** Auto-fires held lobby practice weapons and cleans up practice weapons when leaving Lobby. */
    public void tickPractice() {
        tickTargets();
        if (!isConfigured()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) continue;
            if (plugin.games().isPlaying(player)) {
                boostedPracticeWalk.remove(player.getUniqueId());
                removePracticeWeapon(player);
                continue;
            }
            ItemStack main = player.getInventory().getItemInMainHand();
            boolean activePracticeMotion = false;
            if (isLobbyWeapon(main)) {
                if (!isInLobby(player.getLocation())) {
                    removePracticeWeapon(player);
                    player.sendActionBar(Component.text("ロビー外に出たため試し打ち武器をしまいました", NamedTextColor.GRAY));
                } else if (player.isHandRaised() && !player.isSneaking()) {
                    activePracticeMotion = true;
                    firePracticeShot(player);
                }
            }
            if (activePracticeMotion) {
                if (boostedPracticeWalk.add(player.getUniqueId()) || Math.abs(player.getWalkSpeed() - 1.0f) > 0.002f) {
                    player.setWalkSpeed(1.0f);
                }
            } else if (boostedPracticeWalk.remove(player.getUniqueId())) {
                player.setWalkSpeed(0.2f);
            }
        }
    }

    // ------------------------------------------------------------------
    // Lobby-Dedicated Paint Wand (Material.BREEZE_ROD)
    // ------------------------------------------------------------------

    private PlayerWandState wandState(Player player) {
        return wandStates.computeIfAbsent(player.getUniqueId(), k -> new PlayerWandState());
    }

    public boolean isWandEnabled(Player player) {
        PlayerWandState st = wandStates.get(player.getUniqueId());
        return st != null && st.enabled;
    }

    public boolean isPreviewVisible(Player player) {
        PlayerWandState st = wandStates.get(player.getUniqueId());
        return st != null && st.preview;
    }

    public ItemStack createWandItem(PaintWandManager.WandMode mode) {
        ItemStack item = new ItemStack(Material.BREEZE_ROD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("ロビー塗り設定ワンド ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("[" + mode.badge() + " " + mode.label() + "]",
                        mode.color(), TextDecoration.BOLD))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("対象: ロビー WorldGuard リージョン専用", NamedTextColor.AQUA)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("右クリック: ブロックを選択（" + mode.label() + "）", mode.color())
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("左クリック: ブロックの選択を解除", NamedTextColor.YELLOW)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("スニーク + 右クリック: 塗れる ⇔ 塗れない 切替", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("スニーク + 左クリック(空中): 選択表示 ON/OFF", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("/splatoon lobby wand off でワンド終了", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(plugin.lobbyWandKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType() != Material.BREEZE_ROD || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.lobbyWandKey(), PersistentDataType.BYTE);
    }

    public void setWandEnabled(Player player, boolean enabled) {
        PlayerWandState st = wandState(player);
        st.enabled = enabled;
        if (enabled) {
            st.preview = true;
            giveOrUpdateWand(player, st.mode);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
            player.sendMessage(Text.success("ロビー塗り設定ワンドを ON にしました（現在: "
                    + st.mode.badge() + " " + st.mode.label() + " / 可視化 ON）。"));
            player.sendMessage(Text.info("右=選択 / 左=解除 / スニーク+右=塗れる⇔塗れない切替 / スニーク+左=表示ON/OFF"));
            if (!isConfigured()) {
                player.sendMessage(Text.error("※ 先に /splatoon lobby set [リージョン名] でロビーを登録してください。"));
            }
        } else {
            st.preview = false;
            removeWand(player);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
            player.sendMessage(Text.info("ロビー塗り設定ワンドを OFF にしました。"));
        }
    }

    public void toggleWand(Player player) {
        setWandEnabled(player, !isWandEnabled(player));
    }

    public void setWandMode(Player player, PaintWandManager.WandMode mode) {
        PlayerWandState st = wandState(player);
        st.mode = mode;
        if (st.enabled) {
            giveOrUpdateWand(player, mode);
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f,
                mode == PaintWandManager.WandMode.PAINTABLE ? 1.5f : 0.85f);
        player.sendActionBar(Component.text("ロビーワンド: " + mode.badge() + " " + mode.label(),
                mode.color(), TextDecoration.BOLD));
    }

    public void setPreview(Player player, boolean visible) {
        PlayerWandState st = wandState(player);
        st.preview = visible;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, visible ? 1.4f : 0.8f);
        player.sendMessage(Text.info("ロビー塗り設定の可視化パーティクルを " + (visible ? "ON" : "OFF") + " にしました。"));
    }

    private void giveOrUpdateWand(Player player, PaintWandManager.WandMode mode) {
        PlayerInventory inv = player.getInventory();
        ItemStack fresh = createWandItem(mode);
        for (int i = 0; i < inv.getSize(); i++) {
            if (isWand(inv.getItem(i))) {
                inv.setItem(i, fresh);
                return;
            }
        }
        if (inv.getItemInMainHand().getType() == Material.AIR) {
            inv.setItemInMainHand(fresh);
        } else {
            inv.addItem(fresh);
        }
    }

    private void removeWand(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isWand(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
    }

    public void handleWandAirClick(Player player, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) return;
        PlayerWandState st = wandState(player);
        if (player.isSneaking()) {
            if (rightClick) {
                setWandMode(player, st.mode.opposite());
            } else {
                setPreview(player, !st.preview);
            }
        }
    }

    public void handleWandBlockClick(Player player, Block block, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("権限（splatoon.admin）が必要です。"));
            return;
        }
        PlayerWandState st = wandState(player);
        if (player.isSneaking() && rightClick) {
            setWandMode(player, st.mode.opposite());
            return;
        }
        if (!isConfigured()) {
            player.sendMessage(Text.error("先に /splatoon lobby set [リージョン名] でロビーの WorldGuard リージョンを設定してください。"));
            return;
        }
        if (!isInLobby(block)) {
            player.sendMessage(Text.error("そのブロックはロビーリージョン（" + settings.lobbyRegion + "）の外側です。"));
            return;
        }

        Stage.BlockPos bp = new Stage.BlockPos(block.getX(), block.getY(), block.getZ());
        if (rightClick) {
            if (st.mode == PaintWandManager.WandMode.PAINTABLE) {
                if (Arena.isNeverPaintable(block.getType())) {
                    player.sendMessage(Text.error(block.getType().name() + " は常に塗れないブロックのため塗れる指定できません。"));
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                    return;
                }
                unpaintableBlocks.remove(bp);
                paintableBlocks.add(bp);
                save();
                spawnMarkerBurst(player, block, DUST_PAINTABLE);
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.7f);
                player.sendActionBar(Component.text("🟢 ロビー塗れる指定: " + bp.x() + "," + bp.y() + "," + bp.z()
                        + " (塗れる:" + paintableBlocks.size() + " / 塗れない:" + unpaintableBlocks.size() + ")",
                        NamedTextColor.GREEN, TextDecoration.BOLD));
            } else {
                paintableBlocks.remove(bp);
                unpaintableBlocks.add(bp);
                // If that block was currently painted in Lobby, immediately restore it!
                BlockData orig = paintedOriginals.remove(bp);
                if (orig != null) {
                    block.setBlockData(orig, false);
                }
                save();
                spawnMarkerBurst(player, block, DUST_UNPAINTABLE);
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                player.sendActionBar(Component.text("🔴 ロビー塗れない指定: " + bp.x() + "," + bp.y() + "," + bp.z()
                        + " (塗れる:" + paintableBlocks.size() + " / 塗れない:" + unpaintableBlocks.size() + ")",
                        NamedTextColor.RED, TextDecoration.BOLD));
            }
        } else {
            boolean removed = paintableBlocks.remove(bp) | unpaintableBlocks.remove(bp);
            if (removed) {
                save();
                player.playSound(block.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                player.sendActionBar(Component.text("ロビー指定解除: " + bp.x() + "," + bp.y() + "," + bp.z()
                        + " (塗れる:" + paintableBlocks.size() + " / 塗れない:" + unpaintableBlocks.size() + ")",
                        NamedTextColor.YELLOW));
            } else {
                player.sendActionBar(Component.text("そのブロックは未指定です", NamedTextColor.GRAY));
            }
        }
    }

    private void spawnMarkerBurst(Player player, Block block, Particle.DustOptions dust) {
        Location top = block.getLocation().add(0.5, 1.08, 0.5);
        player.spawnParticle(Particle.DUST, top, 10, 0.28, 0.05, 0.28, 0, dust);
    }

    /** Periodically renders green/red particles above marked Lobby blocks for admins with preview ON. */
    public void tickPreview() {
        if (!isConfigured() || (paintableBlocks.isEmpty() && unpaintableBlocks.isEmpty())) {
            return;
        }
        World world = Bukkit.getWorld(settings.lobbyWorld);
        if (world == null) return;

        for (Map.Entry<UUID, PlayerWandState> entry : wandStates.entrySet()) {
            PlayerWandState st = entry.getValue();
            if (!st.preview) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || !player.getWorld().equals(world)) continue;

            Location pLoc = player.getLocation();
            int shown = 0;
            for (Stage.BlockPos bp : paintableBlocks) {
                if (shown >= MAX_PREVIEW_BLOCKS) break;
                if (distSq(pLoc, bp) <= PREVIEW_RADIUS_SQ) {
                    player.spawnParticle(Particle.DUST, bp.x() + 0.5, bp.y() + 1.08, bp.z() + 0.5,
                            2, 0.22, 0.03, 0.22, 0, DUST_PAINTABLE);
                    shown++;
                }
            }
            for (Stage.BlockPos bp : unpaintableBlocks) {
                if (shown >= MAX_PREVIEW_BLOCKS) break;
                if (distSq(pLoc, bp) <= PREVIEW_RADIUS_SQ) {
                    player.spawnParticle(Particle.DUST, bp.x() + 0.5, bp.y() + 1.08, bp.z() + 0.5,
                            2, 0.22, 0.03, 0.22, 0, DUST_UNPAINTABLE);
                    shown++;
                }
            }
        }
    }

    private static double distSq(Location loc, Stage.BlockPos bp) {
        double dx = loc.getX() - (bp.x() + 0.5);
        double dy = loc.getY() - (bp.y() + 0.5);
        double dz = loc.getZ() - (bp.z() + 0.5);
        return dx * dx + dy * dy + dz * dz;
    }

    public int clearMarks(String scope) {
        int removed = 0;
        switch (scope) {
            case "paintable", "green" -> {
                removed = paintableBlocks.size();
                paintableBlocks.clear();
            }
            case "unpaintable", "red" -> {
                removed = unpaintableBlocks.size();
                unpaintableBlocks.clear();
            }
            default -> {
                removed = paintableBlocks.size() + unpaintableBlocks.size();
                paintableBlocks.clear();
                unpaintableBlocks.clear();
            }
        }
        save();
        return removed;
    }

    public void sendInfo(CommandSender sender) {
        sender.sendMessage(Component.text("===== ロビー管理 (WorldGuard) =====", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (!isConfigured()) {
            sender.sendMessage(Text.info("ロビーリージョン: 未設定（有効フラグ: " + (settings.lobbyEnabled ? "ON" : "OFF") + "）"));
            sender.sendMessage(Text.info("/splatoon lobby set [リージョン名] で現在地の WorldGuard リージョンを登録できます。"));
            return;
        }
        sender.sendMessage(Text.info("状態: " + (settings.lobbyEnabled ? "有効" : "無効")
                + " / ワールド: " + settings.lobbyWorld + " / リージョン: " + settings.lobbyRegion));
        sender.sendMessage(Text.info("塗りモード: "
                + (onlySelectedPaintable ? "🟢指定ブロックのみ塗れる（ホワイトリスト）" : "デフォルト全露出ブロック塗れる（🔴除外対応）")));
        sender.sendMessage(Text.info("ワンド指定数: 🟢塗れる " + paintableBlocks.size()
                + " ブロック / 🔴塗れない " + unpaintableBlocks.size() + " ブロック"));
        sender.sendMessage(Text.info("現在の試し打ち塗装中ブロック数: " + paintedOriginals.size()));
    }

    // ------------------------------------------------------------------
    // Firing-Range Balloon Targets (固定 / 移動ターゲット・ダメージ＆距離表示)
    // ------------------------------------------------------------------

    public void addTarget(Player admin, boolean moving) {
        Location loc = admin.getLocation();
        Vector fwd = loc.getDirection().clone().setY(0);
        if (fwd.lengthSquared() < 0.0001) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        // Move perpendicular (left-right relative to admin facing)
        double axisX = -fwd.getZ();
        double axisZ = fwd.getX();
        RangeTarget t = new RangeTarget(loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(), moving, axisX, axisZ, 3.5);
        targets.add(t);
        spawnTargetStand(t);
        save();
        admin.playSound(loc, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        admin.sendMessage(Text.success((moving ? "移動" : "固定") + "ターゲットを設置しました！（計 " + targets.size() + "体）"));
    }

    /** Places 4 distance-graded targets (4m static, 8m moving, 12m moving, 16m static) ahead of the admin. */
    public void spawnPresetTargets(Player admin) {
        Location base = admin.getLocation();
        Vector fwd = base.getDirection().clone().setY(0);
        if (fwd.lengthSquared() < 0.0001) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        double axisX = -fwd.getZ();
        double axisZ = fwd.getX();
        double[] dists = {4.0, 8.0, 12.0, 16.0};
        boolean[] movs = {false, true, true, false};
        for (int i = 0; i < dists.length; i++) {
            Location pt = base.clone().add(fwd.clone().multiply(dists[i]));
            RangeTarget t = new RangeTarget(base.getWorld().getName(),
                    pt.getX(), pt.getY(), pt.getZ(), movs[i], axisX, axisZ, 3.2);
            targets.add(t);
            spawnTargetStand(t);
        }
        save();
        admin.playSound(base, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        admin.sendMessage(Text.success("距離別ターゲット4体（4m固定 / 8m移動 / 12m移動 / 16m固定）を一括設置しました！"));
    }

    public int clearTargets() {
        int count = targets.size();
        for (RangeTarget t : targets) {
            removeTargetStand(t);
        }
        targets.clear();
        save();
        return count;
    }

    public void listTargets(CommandSender sender) {
        if (targets.isEmpty()) {
            sender.sendMessage(Text.info("設置済みターゲットはありません。/splatoon lobby target preset で一括設置できます。"));
            return;
        }
        sender.sendMessage(Text.info("試し撃ちターゲット一覧 (" + targets.size() + "体):"));
        for (int i = 0; i < targets.size(); i++) {
            RangeTarget t = targets.get(i);
            sender.sendMessage(Component.text(" #" + (i + 1) + " [" + (t.moving ? "移動" : "固定") + "] "
                    + t.worldName + " (" + String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f", t.originX, t.originY, t.originZ) + ")",
                    NamedTextColor.AQUA));
        }
    }

    private void spawnTargetStand(RangeTarget t) {
        World world = Bukkit.getWorld(t.worldName);
        if (world == null) return;
        Location loc = t.currentLocation(world);
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return;
        }
        removeTargetStand(t);
        org.bukkit.entity.ArmorStand stand = world.spawn(loc, org.bukkit.entity.ArmorStand.class, s -> {
            s.setGravity(false);
            s.setSilent(true);
            s.setInvulnerable(true);
            s.setBasePlate(false);
            s.setArms(false);
            s.setCanPickupItems(false);
            s.setCustomNameVisible(true);
            s.setPersistent(false);
            s.getEquipment().setHelmet(new ItemStack(t.moving ? Material.LIGHT_BLUE_CONCRETE : Material.YELLOW_CONCRETE));
            s.getEquipment().setChestplate(new ItemStack(t.moving ? Material.DIAMOND_CHESTPLATE : Material.GOLDEN_CHESTPLATE));
        });
        t.stand = stand;
        updateTargetLabel(t);
    }

    private void removeTargetStand(RangeTarget t) {
        if (t.stand != null && !t.stand.isDead()) {
            t.stand.remove();
        }
        t.stand = null;
    }

    private void updateTargetLabel(RangeTarget t) {
        if (t.stand == null || t.stand.isDead()) return;
        if (t.respawnAt > 0L) {
            t.stand.customName(Component.text("💥 復活待ち...", NamedTextColor.GRAY));
            return;
        }
        int filled = (int) Math.ceil((t.hp / 100.0) * 5.0);
        StringBuilder bar = new StringBuilder("[");
        for (int i = 0; i < 5; i++) {
            bar.append(i < filled ? "■" : "□");
        }
        bar.append("] ").append(String.format(java.util.Locale.ROOT, "%.1f", t.hp));
        NamedTextColor col = t.hp > 60.0 ? NamedTextColor.GREEN : (t.hp > 30.0 ? NamedTextColor.YELLOW : NamedTextColor.RED);
        t.stand.customName(Component.text((t.moving ? "🎯移動 " : "🎯固定 ") + bar, col, TextDecoration.BOLD));
    }

    private void tickTargets() {
        if (targets.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (RangeTarget t : targets) {
            World world = Bukkit.getWorld(t.worldName);
            if (world == null) continue;
            if (t.respawnAt > 0L) {
                if (now >= t.respawnAt) {
                    t.respawnAt = 0L;
                    t.hp = 100.0;
                    spawnTargetStand(t);
                    Location loc = t.currentLocation(world);
                    world.playSound(loc, Sound.ENTITY_SLIME_SQUISH, 0.6f, 1.5f);
                    world.spawnParticle(Particle.CLOUD, loc.clone().add(0, 1.0, 0), 8, 0.25, 0.35, 0.25, 0.03);
                }
                continue;
            }
            if (t.stand == null || t.stand.isDead()) {
                spawnTargetStand(t);
                continue;
            }
            if (t.moving) {
                t.phase += 0.11;
                t.stand.teleport(t.currentLocation(world));
            }
            if (t.hp < 100.0 && now - t.lastHitAt >= 3500L) {
                t.hp = 100.0;
                updateTargetLabel(t);
            }
        }
    }

    private void hitTestTargets(Player player, WeaponType weapon, InkColor color,
                                Location from, Location to, double hitRadius) {
        if (targets.isEmpty() || from.getWorld() == null) return;
        World world = from.getWorld();
        Vector segStart = from.toVector();
        Vector segVec = to.toVector().subtract(segStart);
        double segLenSq = segVec.lengthSquared();
        if (segLenSq < 0.0001) return;

        double singleDmg = Math.max(10.0, Math.round(weapon.damage() * 50.0) / 10.0);
        long now = System.currentTimeMillis();

        for (RangeTarget t : targets) {
            if (t.respawnAt > 0L || t.stand == null || t.stand.isDead()) continue;
            if (!t.worldName.equals(world.getName())) continue;
            Location center = t.stand.getLocation().clone().add(0, 1.05, 0);
            Vector toTarget = center.toVector().subtract(segStart);
            double proj = Math.max(0.0, Math.min(1.0, toTarget.dot(segVec) / segLenSq));
            Vector closest = segStart.clone().add(segVec.clone().multiply(proj));
            if (closest.distanceSquared(center.toVector()) > hitRadius * hitRadius) {
                continue;
            }
            // Hit registered!
            double distMeters = from.distance(center);
            DamageCombo combo = damageCombos.computeIfAbsent(player.getUniqueId(), k -> new DamageCombo());
            if (now - combo.lastHitAt > 3000L) {
                combo.total = 0.0;
            }
            combo.total += singleDmg;
            combo.lastHitAt = now;

            t.lastHitAt = now;
            t.hp = Math.max(0.0, t.hp - singleDmg);
            world.spawnParticle(Particle.DUST, center, 10, 0.3, 0.35, 0.3, 0,
                    new Particle.DustOptions(color.bukkitColor(), 1.3f));

            if (t.hp <= 0.0) {
                t.respawnAt = now + 3000L;
                removeTargetStand(t);
                world.spawnParticle(Particle.EXPLOSION, center, 1, 0, 0, 0, 0);
                world.playSound(center, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.35f);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.7f);
                player.sendActionBar(Component.text("💥 バルーン破壊！ 距離 "
                        + String.format(java.util.Locale.ROOT, "%.1fm", distMeters)
                        + " | 合計 " + String.format(java.util.Locale.ROOT, "%.1f", combo.total) + " dmg",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
                combo.total = 0.0;
            } else {
                updateTargetLabel(t);
                player.playSound(player.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 0.7f, 1.45f);
                player.sendActionBar(Component.text("🎯 命中！ 距離 "
                        + String.format(java.util.Locale.ROOT, "%.1fm", distMeters)
                        + " | 単発 " + String.format(java.util.Locale.ROOT, "%.1f", singleDmg)
                        + " | 累積 " + String.format(java.util.Locale.ROOT, "%.1f", combo.total) + " / 100.0",
                        NamedTextColor.AQUA, TextDecoration.BOLD));
            }
            break;
        }
    }

    public void handleQuit(Player player) {
        wandStates.remove(player.getUniqueId());
        lastPracticeShotAt.remove(player.getUniqueId());
        trialWeapons.remove(player.getUniqueId());
        damageCombos.remove(player.getUniqueId());
        if (boostedPracticeWalk.remove(player.getUniqueId())) {
            player.setWalkSpeed(0.2f);
        }
        removePracticeWeapon(player);
    }

    public void shutdown() {
        restorePaintedBlocks();
        for (RangeTarget t : targets) {
            removeTargetStand(t);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (boostedPracticeWalk.remove(p.getUniqueId())) {
                p.setWalkSpeed(0.2f);
            }
            removePracticeWeapon(p);
        }
        save();
    }

    // ------------------------------------------------------------------
    // Persistence (lobby.yml)
    // ------------------------------------------------------------------

    public void load() {
        paintableBlocks.clear();
        unpaintableBlocks.clear();
        for (RangeTarget t : targets) {
            removeTargetStand(t);
        }
        targets.clear();
        onlySelectedPaintable = false;
        if (!file.exists()) {
            return;
        }
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("lobby.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        onlySelectedPaintable = data.getBoolean("only-selected", false);
        for (String raw : data.getStringList("paintable")) {
            Stage.BlockPos bp = parsePos(raw);
            if (bp != null) paintableBlocks.add(bp);
        }
        for (String raw : data.getStringList("unpaintable")) {
            Stage.BlockPos bp = parsePos(raw);
            if (bp != null) unpaintableBlocks.add(bp);
        }
        for (String raw : data.getStringList("targets")) {
            RangeTarget t = parseTarget(raw);
            if (t != null) targets.add(t);
        }
    }

    public void save() {
        data.set("only-selected", onlySelectedPaintable);
        List<String> pList = new ArrayList<>(paintableBlocks.size());
        for (Stage.BlockPos bp : paintableBlocks) {
            pList.add(bp.x() + "," + bp.y() + "," + bp.z());
        }
        List<String> uList = new ArrayList<>(unpaintableBlocks.size());
        for (Stage.BlockPos bp : unpaintableBlocks) {
            uList.add(bp.x() + "," + bp.y() + "," + bp.z());
        }
        List<String> tList = new ArrayList<>(targets.size());
        for (RangeTarget t : targets) {
            tList.add(t.worldName + "," + t.originX + "," + t.originY + "," + t.originZ
                    + "," + t.moving + "," + t.axisX + "," + t.axisZ + "," + t.moveRadius);
        }
        data.set("paintable", pList);
        data.set("unpaintable", uList);
        data.set("targets", tList);
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("lobby.yml を保存できませんでした: " + ex.getMessage());
        }
    }

    private static RangeTarget parseTarget(String raw) {
        if (raw == null) return null;
        String[] p = raw.split(",");
        if (p.length < 7) return null;
        try {
            double rad = p.length >= 8 ? Double.parseDouble(p[7].trim()) : 3.5;
            return new RangeTarget(p[0].trim(),
                    Double.parseDouble(p[1].trim()),
                    Double.parseDouble(p[2].trim()),
                    Double.parseDouble(p[3].trim()),
                    Boolean.parseBoolean(p[4].trim()),
                    Double.parseDouble(p[5].trim()),
                    Double.parseDouble(p[6].trim()),
                    rad);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Stage.BlockPos parsePos(String raw) {
        if (raw == null) return null;
        String[] parts = raw.split(",");
        if (parts.length != 3) return null;
        try {
            return new Stage.BlockPos(
                    Integer.parseInt(parts[0].trim()),
                    Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
