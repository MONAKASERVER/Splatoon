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
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.lobbyWeaponKey(), PersistentDataType.BYTE);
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
        ItemStack item = plugin.weapons().create(weapon, GameTeam.ORANGE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("[ロビー試し打ち] " + weapon.displayName(),
                        NamedTextColor.AQUA, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(plugin.lobbyWeaponKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        if (inv.getItemInMainHand().getType() == Material.AIR) {
            inv.setItemInMainHand(item);
        } else {
            inv.addItem(item);
        }
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.7f, 1.4f);
        player.sendMessage(Text.success("ロビー試し打ち武器「" + weapon.displayName()
                + "」を装備しました！ ロビー内の塗れるブロックを自由に試し撃ちできます。"));
        return true;
    }

    public boolean removePracticeWeapon(Player player) {
        if (player == null) return false;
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
        WeaponType weapon = plugin.loadouts().loadout(player).weapon();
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

    public void handleQuit(Player player) {
        wandStates.remove(player.getUniqueId());
        lastPracticeShotAt.remove(player.getUniqueId());
        if (boostedPracticeWalk.remove(player.getUniqueId())) {
            player.setWalkSpeed(0.2f);
        }
        removePracticeWeapon(player);
    }

    public void shutdown() {
        restorePaintedBlocks();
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
        data.set("paintable", pList);
        data.set("unpaintable", uList);
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("lobby.yml を保存できませんでした: " + ex.getMessage());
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
