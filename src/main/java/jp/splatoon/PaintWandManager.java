package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Admin Paint Wand for marking individual stage blocks as paintable (🟢) or non-paintable (🔴),
 * with command-controlled ON/OFF toggle and real-time per-player particle visualization.
 *
 * <ul>
 *   <li>Right-click block: select (register) block under the active wand mode</li>
 *   <li>Left-click block: deselect (clear) block</li>
 *   <li>Sneak + Right-click: switch between Paintable (🟢) and Non-Paintable (🔴) mode</li>
 *   <li>Sneak + Left-click (air): toggle particle visualization ON/OFF</li>
 * </ul>
 */
public final class PaintWandManager {

    public enum WandMode {
        PAINTABLE("塗れる指定", "🟢", NamedTextColor.GREEN),
        UNPAINTABLE("塗れない指定", "🔴", NamedTextColor.RED);

        private final String label;
        private final String badge;
        private final NamedTextColor color;

        WandMode(String label, String badge, NamedTextColor color) {
            this.label = label;
            this.badge = badge;
            this.color = color;
        }

        public String label() { return label; }
        public String badge() { return badge; }
        public NamedTextColor color() { return color; }
        public WandMode opposite() { return this == PAINTABLE ? UNPAINTABLE : PAINTABLE; }
    }

    public enum SelectShape {
        SINGLE("単体"),
        AREA("範囲");

        private final String label;
        SelectShape(String label) { this.label = label; }
        public String label() { return label; }
        public SelectShape opposite() { return this == SINGLE ? AREA : SINGLE; }
    }

    private static final class PlayerWandState {
        boolean enabled;
        boolean preview;
        WandMode mode = WandMode.UNPAINTABLE;
        SelectShape shape = SelectShape.SINGLE;
        Stage.BlockPos pos1;
        Stage.BlockPos pos2;
        long lastFeedbackAt;
    }

    private static final Particle.DustOptions DUST_PAINTABLE =
            new Particle.DustOptions(Color.fromRGB(52, 235, 96), 1.25f);
    private static final Particle.DustOptions DUST_UNPAINTABLE =
            new Particle.DustOptions(Color.fromRGB(240, 48, 56), 1.25f);
    private static final Particle.DustOptions DUST_POS1 =
            new Particle.DustOptions(Color.fromRGB(40, 210, 250), 1.45f);
    private static final double PREVIEW_RADIUS_SQ = 48.0 * 48.0;
    private static final int MAX_PREVIEW_BLOCKS_PER_TICK = 400;
    private static final int MAX_AREA_BLOCKS = 50_000;

    private final SplatoonPlugin plugin;
    private final Map<UUID, PlayerWandState> states = new HashMap<>();

    public PaintWandManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    private PlayerWandState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), k -> new PlayerWandState());
    }

    public boolean isEnabled(Player player) {
        PlayerWandState st = states.get(player.getUniqueId());
        return st != null && st.enabled;
    }

    public boolean isPreviewVisible(Player player) {
        PlayerWandState st = states.get(player.getUniqueId());
        return st != null && st.preview;
    }

    public WandMode mode(Player player) {
        PlayerWandState st = states.get(player.getUniqueId());
        return st == null ? WandMode.UNPAINTABLE : st.mode;
    }

    public SelectShape shape(Player player) {
        PlayerWandState st = states.get(player.getUniqueId());
        return st == null ? SelectShape.SINGLE : st.shape;
    }

    public void setShape(Player player, SelectShape shape) {
        PlayerWandState st = state(player);
        st.shape = shape;
        st.pos1 = null;
        st.pos2 = null;
        st.lastFeedbackAt = System.currentTimeMillis();
        if (st.enabled) {
            giveOrUpdateWand(player, st.mode, st.shape);
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, shape == SelectShape.AREA ? 1.6f : 1.1f);
        player.sendActionBar(Component.text(
                "ワンド範囲モード → [" + shape.label() + "選択] "
                        + (shape == SelectShape.AREA ? "(左:始点Pos1 / 右:終点Pos2で一括適用 / スニーク+左:一括解除)" : "(右:選択 / 左:解除)"),
                NamedTextColor.AQUA, TextDecoration.BOLD));
        player.sendMessage(Text.info("ワンドを「" + shape.label() + "選択モード」に切り替えました。"
                + (shape == SelectShape.AREA ? " 左クリックで始点(Pos1)、右クリックで終点(Pos2)を一括設定します！" : "")));
    }

    public void handleQuit(Player player) {
        states.remove(player.getUniqueId());
    }

    // ------------------------------------------------------------------
    // Wand Item creation & detection
    // ------------------------------------------------------------------

    public ItemStack createWandItem(WandMode mode) {
        return createWandItem(mode, SelectShape.SINGLE);
    }

    public ItemStack createWandItem(WandMode mode, SelectShape shape) {
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("塗り設定ワンド ", NamedTextColor.AQUA, TextDecoration.BOLD)
                .append(Component.text("[" + mode.badge() + " " + mode.label() + " / " + shape.label() + "]",
                        mode.color(), TextDecoration.BOLD))
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = shape == SelectShape.AREA
                ? List.of(
                        Component.text("[範囲選択モード] 左クリック: 始点(Pos1)を指定", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                        Component.text("[範囲選択モード] 右クリック: 終点(Pos2)を指定し一括" + mode.label(), mode.color()).decoration(TextDecoration.ITALIC, false),
                        Component.text("スニーク + 左クリック(ブロック): 範囲内を一括解除", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                        Component.text("スニーク + 右クリック: 塗れる ⇔ 塗れない 切替", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                        Component.text("スニーク + 左クリック(空中): 単体 ⇔ 範囲 切替", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false))
                : List.of(
                        Component.text("右クリック: ブロックを選択（" + mode.label() + "）", mode.color()).decoration(TextDecoration.ITALIC, false),
                        Component.text("左クリック: ブロックの選択を解除", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                        Component.text("スニーク + 右クリック: 塗れる ⇔ 塗れない 切替", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                        Component.text("スニーク + 左クリック(空中): 単体 ⇔ 範囲選択 切替", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                        Component.text("/splatoon wand off でワンドモード終了", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(plugin.paintWandKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.paintWandKey(), PersistentDataType.BYTE);
    }

    private void giveOrUpdateWand(Player player, WandMode mode) {
        giveOrUpdateWand(player, mode, shape(player));
    }

    private void giveOrUpdateWand(Player player, WandMode mode, SelectShape shape) {
        PlayerInventory inv = player.getInventory();
        ItemStack fresh = createWandItem(mode, shape);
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

    // ------------------------------------------------------------------
    // Command controls (ON/OFF, Mode, Preview, List, Clear)
    // ------------------------------------------------------------------

    public void setEnabled(Player player, boolean enabled) {
        PlayerWandState st = state(player);
        st.enabled = enabled;
        st.preview = enabled;
        if (enabled) {
            giveOrUpdateWand(player, st.mode);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.5f);
            Stage stage = resolveTargetStage(player, null);
            String stageInfo = stage == null
                    ? "（ステージ未選択: /splatoon stage select <名前> で選択してください）"
                    : "対象ステージ: " + stage.name()
                            + " (塗れる: " + stage.paintableBlocks().size()
                            + " / 塗れない: " + stage.unpaintableBlocks().size() + ")";
            player.sendMessage(Text.success("塗り設定ワンドを ON にしました [" + st.mode.badge() + " " + st.mode.label() + "]。"));
            player.sendMessage(Text.info(stageInfo));
            player.sendMessage(Text.info("右クリック: 選択 / 左クリック: 解除 / スニーク+右クリック: 塗れる⇔塗れない切替"));
        } else {
            removeWand(player);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.2f);
            player.sendMessage(Text.info("塗り設定ワンドを OFF にしました（選択表示も終了）。"));
        }
    }

    public void toggle(Player player) {
        setEnabled(player, !isEnabled(player));
    }

    public void setMode(Player player, WandMode mode) {
        PlayerWandState st = state(player);
        st.mode = mode;
        st.lastFeedbackAt = System.currentTimeMillis();
        if (st.enabled) {
            giveOrUpdateWand(player, mode);
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, mode == WandMode.PAINTABLE ? 1.5f : 0.9f);
        player.sendActionBar(Component.text(
                "ワンドモード切替 → " + mode.badge() + " " + mode.label() + " (右:選択 / 左:解除)",
                mode.color(), TextDecoration.BOLD));
        player.sendMessage(Text.info("ワンドモードを " + mode.badge() + " " + mode.label() + " に切り替えました。"));
    }

    public void setPreview(Player player, boolean visible) {
        PlayerWandState st = state(player);
        st.preview = visible;
        st.lastFeedbackAt = System.currentTimeMillis();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, visible ? 1.4f : 0.8f);
        player.sendMessage(Text.info("選択中ブロックの可視化表示を " + (visible ? "ON（緑=塗れる / 赤=塗れない）" : "OFF") + " にしました。"));
    }

    public Stage resolveTargetStage(Player player, Location loc) {
        Stage selected = plugin.stages().selected();
        if (selected != null) {
            if (loc == null || selected.worldName().equals(loc.getWorld().getName())) {
                return selected;
            }
        }
        Location check = loc != null ? loc : (player != null ? player.getLocation() : null);
        if (check != null && check.getWorld() != null) {
            for (Stage s : plugin.stages().stages().values()) {
                if (!s.worldName().equals(check.getWorld().getName())) continue;
                ProtectedRegion rg = plugin.stages().region(s);
                if (rg != null && rg.contains(check.getBlockX(), check.getBlockY(), check.getBlockZ())) {
                    return s;
                }
            }
        }
        return selected;
    }

    public void sendList(CommandSender sender, Stage stage) {
        if (stage == null) {
            sender.sendMessage(Text.error("ステージが選択されていません。/splatoon stage select <名前> を実行してください。"));
            return;
        }
        Set<Stage.BlockPos> paintable = stage.paintableBlocks();
        Set<Stage.BlockPos> unpaintable = stage.unpaintableBlocks();
        sender.sendMessage(Component.text("===== 塗りブロック設定: " + stage.name() + " =====",
                NamedTextColor.AQUA, TextDecoration.BOLD));
        sender.sendMessage(Text.info("モード: " + (stage.onlySelectedPaintable()
                ? "指定ブロックのみ塗れる（ホワイトリスト）"
                : "通常走査＋塗れる強制追加／塗れない除外")));
        sender.sendMessage(Component.text("  🟢 塗れる指定: " + paintable.size() + " ブロック", NamedTextColor.GREEN));
        printCoords(sender, paintable, NamedTextColor.GREEN);
        sender.sendMessage(Component.text("  🔴 塗れない指定: " + unpaintable.size() + " ブロック", NamedTextColor.RED));
        printCoords(sender, unpaintable, NamedTextColor.RED);
        if (sender instanceof Player p) {
            sender.sendMessage(Text.info("ワンド: " + (isEnabled(p) ? "ON" : "OFF")
                    + " / 表示: " + (isPreviewVisible(p) ? "ON" : "OFF")
                    + " / 現在モード: " + mode(p).badge() + " " + mode(p).label()));
        }
    }

    private static void printCoords(CommandSender sender, Set<Stage.BlockPos> set, NamedTextColor color) {
        if (set.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder("    ");
        int shown = 0;
        for (Stage.BlockPos bp : set) {
            if (shown >= 12) {
                sb.append(" ...ほか ").append(set.size() - shown).append(" 件");
                break;
            }
            if (shown > 0) sb.append(", ");
            sb.append("(").append(bp.x()).append(",").append(bp.y()).append(",").append(bp.z()).append(")");
            shown++;
        }
        sender.sendMessage(Component.text(sb.toString(), color));
    }

    // ------------------------------------------------------------------
    // Wand click handling (Right = Select, Left = Deselect)
    // ------------------------------------------------------------------

    public void handleAirClick(Player player, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("ワンドの使用には splatoon.admin 権限が必要です。"));
            return;
        }
        if (player.isSneaking()) {
            if (rightClick) {
                setMode(player, mode(player).opposite());
            } else {
                setShape(player, shape(player).opposite());
            }
        }
    }

    public void handleBlockClick(Player player, Block block, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("ワンドの使用には splatoon.admin 権限が必要です。"));
            return;
        }
        if (plugin.games().active() != null) {
            player.sendMessage(Text.error("試合中は塗りブロック設定を変更できません。"));
            return;
        }
        if (player.isSneaking() && rightClick) {
            setMode(player, mode(player).opposite());
            return;
        }
        PlayerWandState st = state(player);
        if (!st.enabled) {
            player.sendMessage(Text.error("ワンドモードが OFF です。/splatoon wand on で有効化してください。"));
            return;
        }
        Stage stage = resolveTargetStage(player, block.getLocation());
        if (stage == null) {
            player.sendMessage(Text.error("対象ステージがありません。先に /splatoon stage select <名前> でステージを選択してください。"));
            return;
        }
        if (!stage.worldName().equals(block.getWorld().getName())) {
            player.sendMessage(Text.error("ステージ '" + stage.name() + "' は別ワールド (" + stage.worldName() + ") にあります。"));
            return;
        }
        ProtectedRegion rg = plugin.stages().region(stage);
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        if (rg == null || !rg.contains(x, y, z)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(Component.text(
                    "ステージ '" + stage.name() + "' のリージョン外です！", NamedTextColor.RED));
            return;
        }

        st.lastFeedbackAt = System.currentTimeMillis();

        // Area (Cuboid) Selection Mode (範囲選択モード)
        if (st.shape == SelectShape.AREA) {
            handleAreaClick(player, st, stage, rg, block, rightClick);
            return;
        }

        if (rightClick) {
            // Right-click: Select block under active mode (allows iron bars, opaque, solid, non-air blocks!)
            if (st.mode == WandMode.PAINTABLE) {
                if (!Arena.isWandSelectable(block.getType()) || Arena.isNeverPaintable(block.getType())) {
                    player.sendActionBar(Component.text(
                            Arena.isNeverPaintable(block.getType())
                                    ? "バリア・岩盤・ライト等は塗れる指定にできません。"
                                    : "空気・液体は指定できません。",
                            NamedTextColor.RED));
                    return;
                }
                stage.markPaintable(x, y, z);
                plugin.stages().save();
                plugin.arena().syncWandBlock(stage, x, y, z);
                spawnHighlight(player, block.getWorld(), x, y, z, DUST_PAINTABLE);
                player.playSound(block.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.7f);
                player.sendActionBar(Component.text(
                        "🟢 塗れるブロックに選択 (" + x + "," + y + "," + z + ") ["
                                + stage.paintableBlocks().size() + " / 塗れない:"
                                + stage.unpaintableBlocks().size() + "]",
                        NamedTextColor.GREEN, TextDecoration.BOLD));
            } else {
                if (!Arena.isWandSelectable(block.getType())) {
                    player.sendActionBar(Component.text("空気・液体は指定できません。", NamedTextColor.RED));
                    return;
                }
                stage.markUnpaintable(x, y, z);
                plugin.stages().save();
                plugin.arena().syncWandBlock(stage, x, y, z);
                spawnHighlight(player, block.getWorld(), x, y, z, DUST_UNPAINTABLE);
                player.playSound(block.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 0.9f);
                player.sendActionBar(Component.text(
                        "🔴 塗れないブロックに選択 (" + x + "," + y + "," + z + ") [塗れる:"
                                + stage.paintableBlocks().size() + " / "
                                + stage.unpaintableBlocks().size() + "]",
                        NamedTextColor.RED, TextDecoration.BOLD));
            }
        } else {
            // Left-click: Deselect block
            String removed = stage.clearBlockMark(x, y, z);
            if (removed != null) {
                plugin.stages().save();
                plugin.arena().syncWandBlock(stage, x, y, z);
                player.spawnParticle(Particle.CLOUD, x + 0.5, y + 1.15, z + 0.5, 6, 0.25, 0.05, 0.25, 0.01);
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.1f);
                player.sendActionBar(Component.text(
                        "✖ 選択を解除しました (" + removed + " / " + x + "," + y + "," + z + ")",
                        NamedTextColor.YELLOW, TextDecoration.BOLD));
            } else {
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.8f);
                player.sendActionBar(Component.text(
                        "このブロックは選択されていません (" + x + "," + y + "," + z + ")",
                        NamedTextColor.GRAY));
            }
        }
    }

    private void handleAreaClick(Player player, PlayerWandState st, Stage stage,
                                 ProtectedRegion rg, Block block, boolean rightClick) {
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        if (!rightClick && !player.isSneaking()) {
            // Left-click: Set Pos1
            st.pos1 = new Stage.BlockPos(x, y, z);
            spawnHighlight(player, block.getWorld(), x, y, z, DUST_POS1);
            player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.5f);
            player.sendActionBar(Component.text(
                    "範囲始点 Pos1 を設定 (" + x + "," + y + "," + z + ") → 右クリックで終点 Pos2 を指定！",
                    NamedTextColor.AQUA, TextDecoration.BOLD));
            return;
        }
        // Right-click (apply mode) OR Sneak+Left-click (clear range)
        boolean clearMode = !rightClick && player.isSneaking();
        if (st.pos1 == null) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(Component.text("先に左クリックで始点(Pos1)を指定してください！", NamedTextColor.RED));
            return;
        }
        st.pos2 = new Stage.BlockPos(x, y, z);
        int minX = Math.min(st.pos1.x(), st.pos2.x());
        int maxX = Math.max(st.pos1.x(), st.pos2.x());
        int minY = Math.min(st.pos1.y(), st.pos2.y());
        int maxY = Math.max(st.pos1.y(), st.pos2.y());
        int minZ = Math.min(st.pos1.z(), st.pos2.z());
        int maxZ = Math.max(st.pos1.z(), st.pos2.z());
        long vol = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (vol > MAX_AREA_BLOCKS) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendMessage(Text.error("範囲が大きすぎます (" + vol + " ブロック / 上限 " + MAX_AREA_BLOCKS + ")。範囲を狭めてください。"));
            return;
        }

        World w = block.getWorld();
        int changed = 0;
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    if (!rg.contains(bx, by, bz)) continue;
                    Material mat = w.getBlockAt(bx, by, bz).getType();
                    if (!Arena.isWandSelectable(mat)) continue;
                    if (clearMode) {
                        if (stage.clearBlockMark(bx, by, bz) != null) {
                            plugin.arena().syncWandBlock(stage, bx, by, bz);
                            changed++;
                        }
                    } else if (st.mode == WandMode.PAINTABLE) {
                        if (Arena.isNeverPaintable(mat)) continue;
                        stage.markPaintable(bx, by, bz);
                        plugin.arena().syncWandBlock(stage, bx, by, bz);
                        changed++;
                    } else {
                        stage.markUnpaintable(bx, by, bz);
                        plugin.arena().syncWandBlock(stage, bx, by, bz);
                        changed++;
                    }
                }
            }
        }
        plugin.stages().save();
        player.playSound(block.getLocation(),
                clearMode ? Sound.BLOCK_NOTE_BLOCK_HAT : Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        String msg = clearMode
                ? "範囲選択の指定を " + changed + " ブロック一括解除しました！"
                : "範囲内 " + changed + " ブロックを「" + st.mode.label() + "」に一括登録しました！";
        player.sendMessage(Text.success(msg + " (" + minX + "," + minY + "," + minZ + " 〜 " + maxX + "," + maxY + "," + maxZ + ")"));
        player.sendActionBar(Component.text(msg, clearMode ? NamedTextColor.YELLOW : st.mode.color(), TextDecoration.BOLD));
    }

    // ------------------------------------------------------------------
    // Real-time particle visualizer (called every 8 ticks)
    // ------------------------------------------------------------------

    public void tickPreview() {
        if (states.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, PlayerWandState> entry : states.entrySet()) {
            PlayerWandState st = entry.getValue();
            if (!st.preview && !st.enabled) {
                continue;
            }
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || plugin.games().isPlaying(player)) {
                continue;
            }
            Stage stage = resolveTargetStage(player, null);
            if (stage == null) {
                continue;
            }
            if (st.preview) {
                World world = Bukkit.getWorld(stage.worldName());
                if (world != null && world.equals(player.getWorld())) {
                    Location pLoc = player.getLocation();
                    int drawn = 0;
                    for (Stage.BlockPos bp : stage.paintableBlocks()) {
                        if (drawn >= MAX_PREVIEW_BLOCKS_PER_TICK) break;
                        if (distSq(pLoc, bp) <= PREVIEW_RADIUS_SQ) {
                            spawnHighlight(player, world, bp.x(), bp.y(), bp.z(), DUST_PAINTABLE);
                            drawn++;
                        }
                    }
                    for (Stage.BlockPos bp : stage.unpaintableBlocks()) {
                        if (drawn >= MAX_PREVIEW_BLOCKS_PER_TICK) break;
                        if (distSq(pLoc, bp) <= PREVIEW_RADIUS_SQ) {
                            spawnHighlight(player, world, bp.x(), bp.y(), bp.z(), DUST_UNPAINTABLE);
                            drawn++;
                        }
                    }
                    if (st.shape == SelectShape.AREA && st.pos1 != null && distSq(pLoc, st.pos1) <= PREVIEW_RADIUS_SQ) {
                        spawnHighlight(player, world, st.pos1.x(), st.pos1.y(), st.pos1.z(), DUST_POS1);
                    }
                }
            }
            if (st.enabled && isWand(player.getInventory().getItemInMainHand())
                    && now - st.lastFeedbackAt >= 1500L) {
                String hint = st.shape == SelectShape.AREA
                        ? "左:Pos1 / 右:Pos2一括適用 / スニーク+左:範囲解除"
                        : "右:選択 左:解除";
                player.sendActionBar(Component.text("ワンド[" + st.shape.label() + "] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                        .append(Component.text(st.mode.badge() + st.mode.label(), st.mode.color(), TextDecoration.BOLD))
                        .append(Component.text(" | " + stage.name()
                                + " (緑:" + stage.paintableBlocks().size()
                                + " 赤:" + stage.unpaintableBlocks().size() + ") " + hint,
                                NamedTextColor.GRAY)));
            }
        }
    }

    private static double distSq(Location loc, Stage.BlockPos bp) {
        double dx = (bp.x() + 0.5) - loc.getX();
        double dy = (bp.y() + 0.5) - loc.getY();
        double dz = (bp.z() + 0.5) - loc.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private static void spawnHighlight(Player player, World world, int x, int y, int z, Particle.DustOptions dust) {
        double topY = y + 1.07;
        player.spawnParticle(Particle.DUST, x + 0.5, topY, z + 0.5, 1, 0, 0, 0, 0, dust);
        player.spawnParticle(Particle.DUST, x + 0.15, topY, z + 0.15, 1, 0, 0, 0, 0, dust);
        player.spawnParticle(Particle.DUST, x + 0.85, topY, z + 0.15, 1, 0, 0, 0, 0, dust);
        player.spawnParticle(Particle.DUST, x + 0.15, topY, z + 0.85, 1, 0, 0, 0, 0, dust);
        player.spawnParticle(Particle.DUST, x + 0.85, topY, z + 0.85, 1, 0, 0, 0, 0, dust);
    }
}
