package jp.splatoon;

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
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Admin Death Zone Wand for defining multiple instant-kill hazard cuboids per stage,
 * with per-player toggleable particle wireframe visualization (via command or Admin Panel).
 *
 * <ul>
 *   <li>Right-click block: set Pos1</li>
 *   <li>Left-click block: set Pos2</li>
 *   <li>Sneak + Right-click: confirm &amp; register Pos1..Pos2 as a death zone</li>
 *   <li>Sneak + Left-click block: remove an existing death zone containing that block</li>
 *   <li>Sneak + Left-click air: clear uncommitted Pos1/Pos2 selection</li>
 * </ul>
 */
public final class DeathZoneManager {

    private static final class PlayerState {
        boolean wandEnabled;
        boolean showParticles;
        String selectionWorld;
        Stage.BlockPos pos1;
        Stage.BlockPos pos2;
    }

    private static final Particle.DustOptions DUST_ZONE =
            new Particle.DustOptions(Color.fromRGB(238, 34, 48), 1.35f);
    private static final Particle.DustOptions DUST_SELECTION =
            new Particle.DustOptions(Color.fromRGB(255, 214, 42), 1.3f);
    private static final Particle.DustOptions DUST_POS1 =
            new Particle.DustOptions(Color.fromRGB(255, 136, 20), 1.5f);
    private static final Particle.DustOptions DUST_POS2 =
            new Particle.DustOptions(Color.fromRGB(56, 216, 255), 1.5f);
    private static final double MAX_VIEW_DISTANCE_SQ = 72.0 * 72.0;

    private final SplatoonPlugin plugin;
    private final Map<UUID, PlayerState> states = new HashMap<>();

    public DeathZoneManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    private PlayerState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), k -> new PlayerState());
    }

    public boolean isWandEnabled(Player player) {
        PlayerState st = states.get(player.getUniqueId());
        return st != null && st.wandEnabled;
    }

    public boolean isParticleVisible(Player player) {
        PlayerState st = states.get(player.getUniqueId());
        return st != null && st.showParticles;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.deathZoneWandKey(), PersistentDataType.BYTE);
    }

    public ItemStack createWand() {
        ItemStack wand = new ItemStack(Material.GOLDEN_AXE);
        ItemMeta meta = wand.getItemMeta();
        meta.displayName(Component.text("即死エリア設定ワンド", NamedTextColor.RED, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("右クリック: Pos1 を選択", NamedTextColor.GOLD)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("左クリック: Pos2 を選択", NamedTextColor.AQUA)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("スニーク+右クリック: 選択範囲を即死エリアに決定", NamedTextColor.GREEN)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("スニーク+左クリック: エリア解除 (空中で選択キャンセル)", NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("コマンド: /splatoon deathzone particle [on|off]", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(plugin.deathZoneWandKey(), PersistentDataType.BYTE, (byte) 1);
        wand.setItemMeta(meta);
        return wand;
    }

    public void setWandEnabled(Player player, boolean enable) {
        if (enable && plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中は即死エリア設定ワンドを使えません。"));
            return;
        }
        PlayerState st = state(player);
        st.wandEnabled = enable;
        if (enable) {
            st.showParticles = true;
            giveOrRefreshWand(player);
            Stage stage = plugin.stages().selected();
            player.sendMessage(Text.success("即死エリア設定ワンドを ON にしました（パーティクル表示 ON）。"));
            player.sendMessage(Text.info("右クリック=Pos1 / 左クリック=Pos2 / スニーク+右クリック=決定 / スニーク+左クリック=解除"));
            if (stage == null) {
                player.sendMessage(Text.info("※ まず /splatoon stage select <ステージ名> で対象ステージを選択してください。"));
            } else {
                player.sendMessage(Text.info("対象ステージ: " + stage.name()
                        + " (登録済み即死エリア: " + stage.deathZoneCount() + " 件)"));
            }
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
        } else {
            removeWandFromInventory(player);
            st.pos1 = null;
            st.pos2 = null;
            player.sendMessage(Text.info("即死エリア設定ワンドを OFF にしました（パーティクル切替は /splatoon deathzone particle）。"));
            player.playSound(player.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.6f, 0.8f);
        }
    }

    public void toggleWand(Player player) {
        setWandEnabled(player, !isWandEnabled(player));
    }

    public void setParticles(Player player, boolean visible) {
        PlayerState st = state(player);
        st.showParticles = visible;
        player.sendMessage(Text.info("即死エリアのパーティクル表示を " + (visible ? "ON" : "OFF") + " にしました。"));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, visible ? 1.4f : 0.8f);
    }

    public void toggleParticles(Player player) {
        setParticles(player, !isParticleVisible(player));
    }

    public void clearSelection(Player player) {
        PlayerState st = state(player);
        st.pos1 = null;
        st.pos2 = null;
        st.selectionWorld = null;
        player.sendMessage(Text.info("Pos1 / Pos2 の選択をクリアしました。"));
    }

    private void giveOrRefreshWand(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isWand(inv.getItem(i))) {
                inv.setItem(i, createWand());
                return;
            }
        }
        ItemStack wand = createWand();
        int held = inv.getHeldItemSlot();
        if (inv.getItem(held) == null || inv.getItem(held).getType() == Material.AIR) {
            inv.setItem(held, wand);
        } else {
            Map<Integer, ItemStack> overflow = inv.addItem(wand);
            if (!overflow.isEmpty()) {
                player.getWorld().dropItemNaturally(player.getLocation(), wand);
            }
        }
    }

    private void removeWandFromInventory(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isWand(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
        if (isWand(inv.getItemInOffHand())) {
            inv.setItemInOffHand(null);
        }
    }

    // ------------------------------------------------------------------
    // Click handlers (Right = Pos1, Left = Pos2, Sneak+Right = Confirm, Sneak+Left = Remove)
    // ------------------------------------------------------------------

    public void handleBlockClick(Player player, Block block, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("権限 splatoon.admin が必要です。"));
            return;
        }
        if (plugin.games().active() != null) {
            player.sendMessage(Text.error("試合中は即死エリアを編集できません。先に /splatoon stop してください。"));
            return;
        }
        Stage stage = plugin.stages().selected();
        if (stage == null) {
            player.sendMessage(Text.error("先に /splatoon stage select <ステージ名> で対象ステージを選択してください。"));
            return;
        }
        if (!block.getWorld().getName().equals(stage.worldName())) {
            player.sendMessage(Text.error("ステージ '" + stage.name() + "' のワールド ("
                    + stage.worldName() + ") で選択してください。"));
            return;
        }

        PlayerState st = state(player);
        st.wandEnabled = true;
        st.showParticles = true;

        if (player.isSneaking()) {
            if (rightClick) {
                confirmSelection(player, null);
            } else {
                Stage.DeathZone removed = stage.removeDeathZoneAt(block.getX(), block.getY(), block.getZ());
                if (removed != null) {
                    plugin.stages().save();
                    player.sendMessage(Text.success("即死エリア「" + removed.describe() + "」を解除しました (残り "
                            + stage.deathZoneCount() + " 件)。"));
                    player.playSound(block.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.5f);
                } else {
                    player.sendMessage(Text.info("その座標に即死エリアはありません。"));
                    player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.7f);
                }
            }
            return;
        }

        Stage.BlockPos pos = new Stage.BlockPos(block.getX(), block.getY(), block.getZ());
        if (st.selectionWorld != null && !st.selectionWorld.equals(block.getWorld().getName())) {
            st.pos1 = null;
            st.pos2 = null;
        }
        st.selectionWorld = block.getWorld().getName();
        if (rightClick) {
            st.pos1 = pos;
            player.sendMessage(Text.info("Pos1 を設定しました: " + pos.x() + ", " + pos.y() + ", " + pos.z()
                    + (st.pos2 != null ? "（スニーク+右クリック または /splatoon deathzone confirm で決定）" : "")));
            player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.2f);
        } else {
            st.pos2 = pos;
            player.sendMessage(Text.info("Pos2 を設定しました: " + pos.x() + ", " + pos.y() + ", " + pos.z()
                    + (st.pos1 != null ? "（スニーク+右クリック または /splatoon deathzone confirm で決定）" : "")));
            player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.6f);
        }
    }

    public void handleAirClick(Player player, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            return;
        }
        if (player.isSneaking()) {
            if (rightClick) {
                confirmSelection(player, null);
            } else {
                clearSelection(player);
            }
            return;
        }
        Block target = player.getTargetBlockExact(64);
        if (target != null && !target.getType().isAir()) {
            handleBlockClick(player, target, rightClick);
        } else {
            player.sendMessage(Text.info("ブロックを狙って右クリック=Pos1 / 左クリック=Pos2、スニーク+右クリックで決定してください。"));
        }
    }

    public boolean confirmSelection(Player player, String requestedName) {
        if (plugin.games().active() != null) {
            player.sendMessage(Text.error("試合中は即死エリアを登録できません。"));
            return false;
        }
        Stage stage = plugin.stages().selected();
        if (stage == null) {
            player.sendMessage(Text.error("先に /splatoon stage select <ステージ名> で対象ステージを選択してください。"));
            return false;
        }
        PlayerState st = state(player);
        if (st.pos1 == null || st.pos2 == null) {
            player.sendMessage(Text.error("Pos1（右クリック）と Pos2（左クリック）の両方を選択してから決定してください。"));
            return false;
        }
        if (st.selectionWorld != null && !st.selectionWorld.equals(stage.worldName())) {
            player.sendMessage(Text.error("選択座標のワールドがステージ '" + stage.name() + "' と一致しません。"));
            return false;
        }
        Stage.DeathZone added = stage.addDeathZone(requestedName,
                st.pos1.x(), st.pos1.y(), st.pos1.z(),
                st.pos2.x(), st.pos2.y(), st.pos2.z());
        st.pos1 = null;
        st.pos2 = null;
        plugin.stages().save();
        player.sendMessage(Text.success("ステージ '" + stage.name() + "' に即死エリアを登録しました: "
                + added.describe() + "（体積 " + added.volume() + " / 計 " + stage.deathZoneCount() + " 件）"));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
        return true;
    }

    public void sendList(CommandSender sender, Stage stage) {
        if (stage == null) {
            sender.sendMessage(Text.error("ステージが選択されていません。/splatoon stage select <名前> で選択してください。"));
            return;
        }
        List<Stage.DeathZone> zones = stage.deathZones();
        sender.sendMessage(Component.text("===== 即死エリア一覧: " + stage.name()
                + " (" + zones.size() + " 件) =====", NamedTextColor.RED));
        if (zones.isEmpty()) {
            sender.sendMessage(Text.info("登録されていません。/splatoon deathzone wand で範囲を選択して登録できます。"));
            return;
        }
        for (int i = 0; i < zones.size(); i++) {
            Stage.DeathZone z = zones.get(i);
            sender.sendMessage(Text.info("  #" + (i + 1) + " " + z.describe()
                    + " (" + z.volume() + " ブロック)"));
        }
    }

    // ------------------------------------------------------------------
    // Particle wireframe renderer (every 8 ticks)
    // ------------------------------------------------------------------

    public void tickParticles() {
        if (states.isEmpty()) {
            return;
        }
        Stage stage = plugin.stages().selected();
        for (Map.Entry<UUID, PlayerState> entry : states.entrySet()) {
            PlayerState st = entry.getValue();
            if (!st.showParticles) {
                continue;
            }
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                continue;
            }
            World world = player.getWorld();
            Location eye = player.getLocation();

            // Render uncommitted Pos1 / Pos2 selection
            if (st.selectionWorld != null && st.selectionWorld.equals(world.getName())) {
                if (st.pos1 != null) {
                    drawPointBox(player, world, st.pos1, DUST_POS1);
                }
                if (st.pos2 != null) {
                    drawPointBox(player, world, st.pos2, DUST_POS2);
                }
                if (st.pos1 != null && st.pos2 != null) {
                    Stage.DeathZone preview = new Stage.DeathZone("preview",
                            st.pos1.x(), st.pos1.y(), st.pos1.z(),
                            st.pos2.x(), st.pos2.y(), st.pos2.z());
                    drawWireframe(player, world, eye, preview, DUST_SELECTION);
                }
            }

            // Render all registered death zones on the selected stage
            if (stage != null && stage.worldName().equals(world.getName())) {
                for (Stage.DeathZone zone : stage.deathZones()) {
                    drawWireframe(player, world, eye, zone, DUST_ZONE);
                }
            }
        }
    }

    private void drawPointBox(Player player, World world, Stage.BlockPos pos, Particle.DustOptions dust) {
        Location center = new Location(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
        if (center.distanceSquared(player.getLocation()) > MAX_VIEW_DISTANCE_SQ) {
            return;
        }
        player.spawnParticle(Particle.DUST, center, 4, 0.35, 0.35, 0.35, 0, dust);
    }

    private void drawWireframe(Player player, World world, Location viewerLoc,
                               Stage.DeathZone zone, Particle.DustOptions dust) {
        double minX = zone.minX();
        double minY = zone.minY();
        double minZ = zone.minZ();
        double maxX = zone.maxX() + 1.0;
        double maxY = zone.maxY() + 1.0;
        double maxZ = zone.maxZ() + 1.0;

        double cx = Math.max(minX, Math.min(maxX, viewerLoc.getX()));
        double cy = Math.max(minY, Math.min(maxY, viewerLoc.getY()));
        double cz = Math.max(minZ, Math.min(maxZ, viewerLoc.getZ()));
        double dx = cx - viewerLoc.getX();
        double dy = cy - viewerLoc.getY();
        double dz = cz - viewerLoc.getZ();
        if (dx * dx + dy * dy + dz * dz > MAX_VIEW_DISTANCE_SQ) {
            return;
        }

        double maxSpan = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        double step = Math.max(0.75, maxSpan / 28.0);

        // 4 edges along X
        drawEdge(player, world, minX, minY, minZ, maxX, minY, minZ, step, dust);
        drawEdge(player, world, minX, maxY, minZ, maxX, maxY, minZ, step, dust);
        drawEdge(player, world, minX, minY, maxZ, maxX, minY, maxZ, step, dust);
        drawEdge(player, world, minX, maxY, maxZ, maxX, maxY, maxZ, step, dust);
        // 4 edges along Y
        drawEdge(player, world, minX, minY, minZ, minX, maxY, minZ, step, dust);
        drawEdge(player, world, maxX, minY, minZ, maxX, maxY, minZ, step, dust);
        drawEdge(player, world, minX, minY, maxZ, minX, maxY, maxZ, step, dust);
        drawEdge(player, world, maxX, minY, maxZ, maxX, maxY, maxZ, step, dust);
        // 4 edges along Z
        drawEdge(player, world, minX, minY, minZ, minX, minY, maxZ, step, dust);
        drawEdge(player, world, maxX, minY, minZ, maxX, minY, maxZ, step, dust);
        drawEdge(player, world, minX, maxY, minZ, minX, maxY, maxZ, step, dust);
        drawEdge(player, world, maxX, maxY, minZ, maxX, maxY, maxZ, step, dust);
    }

    private void drawEdge(Player player, World world,
                          double x1, double y1, double z1,
                          double x2, double y2, double z2,
                          double step, Particle.DustOptions dust) {
        double dist = Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
        int count = Math.max(1, Math.min(32, (int) Math.ceil(dist / step)));
        for (int i = 0; i <= count; i++) {
            double t = (double) i / count;
            double x = x1 + (x2 - x1) * t;
            double y = y1 + (y2 - y1) * t;
            double z = z1 + (z2 - z1) * t;
            player.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, dust);
        }
    }

    public void handleQuit(Player player) {
        states.remove(player.getUniqueId());
    }
}
