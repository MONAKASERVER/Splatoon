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
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Allows squid-form players (both in-match sneaking and Plaza squid form) to phase
 * through iron bars, fences, fence gates, and grates horizontally and vertically,
 * while letting admins mark specific blocks as "no-phase" using a dedicated wand
 * with toggleable particle visualization.
 */
public final class GratePassManager {

    public record WorldPos(String world, int x, int y, int z) {
        public String encode() {
            return x + "," + y + "," + z;
        }

        public static WorldPos decode(String world, String raw) {
            if (world == null || world.isBlank() || raw == null || raw.isBlank()) {
                return null;
            }
            String[] p = raw.split(",");
            if (p.length < 3) {
                return null;
            }
            try {
                return new WorldPos(world,
                        Integer.parseInt(p[0].trim()),
                        Integer.parseInt(p[1].trim()),
                        Integer.parseInt(p[2].trim()));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    private static final class WandState {
        boolean enabled;
        boolean particles;
        long lastFeedbackAt;
    }

    private static final Particle.DustOptions DUST_NO_PHASE =
            new Particle.DustOptions(Color.fromRGB(245, 72, 224), 1.3f);
    private static final double PREVIEW_RADIUS_SQ = 48.0 * 48.0;
    private static final int MAX_PREVIEW_PER_TICK = 400;
    private static final long PHASE_COOLDOWN_MS = 220L;

    private final SplatoonPlugin plugin;
    private final File file;
    private final Map<String, Set<WorldPos>> noPhaseByWorld = new LinkedHashMap<>();
    private final Map<UUID, WandState> wandStates = new HashMap<>();
    private final Map<UUID, Long> lastPhaseAt = new HashMap<>();
    private final Map<UUID, Set<WorldPos>> ghostedBlocks = new HashMap<>();
    /** Tracks players whose hitbox (Attribute.SCALE) is temporarily shrunk while gliding through a grate/fence. */
    private final Set<UUID> phasingHitboxOff = new HashSet<>();

    public GratePassManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "no_phase_blocks.yml");
        load();
    }

    // ------------------------------------------------------------------
    // Material classification & No-Phase persistence
    // ------------------------------------------------------------------

    /** True for iron bars, all fences, all fence gates, and copper grates. */
    public static boolean isPassableMaterial(Material material) {
        if (material == null) {
            return false;
        }
        if (material == Material.IRON_BARS) {
            return true;
        }
        String name = material.name();
        return name.endsWith("_FENCE")
                || name.endsWith("_FENCE_GATE")
                || name.endsWith("_GRATE");
    }

    public boolean isNoPhase(Block block) {
        if (block == null || block.getWorld() == null) {
            return false;
        }
        return isNoPhase(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public boolean isNoPhase(String worldName, int x, int y, int z) {
        Set<WorldPos> set = noPhaseByWorld.get(worldName);
        return set != null && set.contains(new WorldPos(worldName, x, y, z));
    }

    public boolean canPhaseThrough(Block block) {
        return block != null && isPassableMaterial(block.getType()) && !isNoPhase(block);
    }

    public boolean markNoPhase(String worldName, int x, int y, int z) {
        Set<WorldPos> set = noPhaseByWorld.computeIfAbsent(worldName, k -> new LinkedHashSet<>());
        boolean added = set.add(new WorldPos(worldName, x, y, z));
        if (added) {
            save();
        }
        return added;
    }

    public boolean unmarkNoPhase(String worldName, int x, int y, int z) {
        Set<WorldPos> set = noPhaseByWorld.get(worldName);
        if (set == null) {
            return false;
        }
        boolean removed = set.remove(new WorldPos(worldName, x, y, z));
        if (removed) {
            if (set.isEmpty()) {
                noPhaseByWorld.remove(worldName);
            }
            save();
        }
        return removed;
    }

    public int clearWorld(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            int total = totalNoPhaseCount();
            noPhaseByWorld.clear();
            save();
            return total;
        }
        Set<WorldPos> removed = noPhaseByWorld.remove(worldName);
        int count = removed == null ? 0 : removed.size();
        if (count > 0) {
            save();
        }
        return count;
    }

    public int totalNoPhaseCount() {
        int sum = 0;
        for (Set<WorldPos> set : noPhaseByWorld.values()) {
            sum += set.size();
        }
        return sum;
    }

    public Set<WorldPos> noPhaseBlocks(String worldName) {
        Set<WorldPos> set = noPhaseByWorld.get(worldName);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    public void load() {
        noPhaseByWorld.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        var root = cfg.getConfigurationSection("worlds");
        if (root == null) {
            return;
        }
        for (String worldName : root.getKeys(false)) {
            Set<WorldPos> set = new LinkedHashSet<>();
            for (String raw : root.getStringList(worldName)) {
                WorldPos wp = WorldPos.decode(worldName, raw);
                if (wp != null) {
                    set.add(wp);
                }
            }
            if (!set.isEmpty()) {
                noPhaseByWorld.put(worldName, set);
            }
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<String, Set<WorldPos>> entry : noPhaseByWorld.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            List<String> encoded = new ArrayList<>(entry.getValue().size());
            for (WorldPos wp : entry.getValue()) {
                encoded.add(wp.encode());
            }
            cfg.set("worlds." + entry.getKey(), encoded);
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("no_phase_blocks.yml の保存に失敗しました: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Squid Grate / Fence Phase-Through Physics (Java & Bedrock)
    // ------------------------------------------------------------------

    /** True when {@code player} is currently in a squid state eligible to phase through grates/fences. */
    public boolean isSquidPhasingEligible(Player player) {
        if (player == null || !player.isOnline() || player.isDead() || !player.isSneaking()) {
            return false;
        }
        Match match = plugin.games().active();
        if (match != null) {
            PlayerSession session = match.session(player);
            if (session != null) {
                return match.state() == Match.State.PLAYING
                        && session.alive
                        && !session.superJumping
                        && !session.superJumpCharging;
            }
        }
        return plugin.plaza() != null && plugin.plaza().isSquid(player);
    }

    /** Called every tick to ghost nearby passable grates & remove hitbox ONLY while passing through (no TP!). */
    public void tickPhasing() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isSquidPhasingEligible(player)) {
                restoreGhosted(player);
                restorePhaseHitbox(player);
                continue;
            }
            updateGhostedAround(player);
            boolean touchingGrate = isTouchingPassableGrate(player);
            if (touchingGrate) {
                enablePhaseHitbox(player);
                trySmoothVerticalDrop(player);
            } else {
                restorePhaseHitbox(player);
            }
        }
    }

    /** Smooth horizontal pass-through: NO teleport()! Uses hitbox shrink + client-side AIR + gentle velocity. */
    public void onMove(Player player, Location from, Location to) {
        if (to == null || !isSquidPhasingEligible(player)) {
            return;
        }
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 0.0004) {
            return;
        }
        Vector horiz = new Vector(dx, 0, dz).normalize();
        Location probeFoot = to.clone().add(horiz.clone().multiply(0.55));
        Block footBlock = probeFoot.getBlock();
        Block headBlock = footBlock.getRelative(0, 1, 0);
        if (!canPhaseThrough(footBlock) && !canPhaseThrough(headBlock)) {
            return;
        }
        if ((!canPhaseThrough(footBlock) && footBlock.getType().isSolid())
                || (!canPhaseThrough(headBlock) && headBlock.getType().isSolid())) {
            return;
        }
        if (!isDestinationAllowed(player, probeFoot)) {
            return;
        }
        // Temporarily shrink hitbox so player glides smoothly through the bar/fence without any TP snap!
        enablePhaseHitbox(player);
        long now = System.currentTimeMillis();
        Long last = lastPhaseAt.get(player.getUniqueId());
        if (last == null || now - last >= 350L) {
            lastPhaseAt.put(player.getUniqueId(), now);
            playPhaseEffect(to);
        }
    }

    private boolean isTouchingPassableGrate(Player player) {
        Location loc = player.getLocation();
        double[] dys = {-0.25, -0.65, 0.15, 0.90};
        double[] dxs = {0.0, 0.52, -0.52};
        double[] dzs = {0.0, 0.52, -0.52};
        for (double dy : dys) {
            for (double dx : dxs) {
                for (double dz : dzs) {
                    if (dx != 0.0 && dz != 0.0) continue;
                    Block b = loc.clone().add(dx, dy, dz).getBlock();
                    if (canPhaseThrough(b)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void enablePhaseHitbox(Player player) {
        if (phasingHitboxOff.add(player.getUniqueId())) {
            org.bukkit.attribute.AttributeInstance attr = player.getAttribute(org.bukkit.attribute.Attribute.SCALE);
            if (attr != null) {
                attr.setBaseValue(0.0625);
            }
        }
    }

    private void restorePhaseHitbox(Player player) {
        if (player == null || !phasingHitboxOff.remove(player.getUniqueId())) {
            return;
        }
        if (player.isOnline()) {
            PlazaManager.pushOutOfSolidWalls(player);
            org.bukkit.attribute.AttributeInstance attr = player.getAttribute(org.bukkit.attribute.Attribute.SCALE);
            if (attr != null) {
                attr.setBaseValue(1.0);
            }
        }
    }

    /** Smoothly drops the squid through floor grates via velocity (NO teleport!). */
    private void trySmoothVerticalDrop(Player player) {
        Location loc = player.getLocation();
        Block below = loc.clone().subtract(0, 0.22, 0).getBlock();
        if (!canPhaseThrough(below)) {
            Block lower = loc.clone().subtract(0, 0.65, 0).getBlock();
            if (canPhaseThrough(lower)) {
                below = lower;
            } else {
                return;
            }
        }
        Block under = below.getRelative(0, -1, 0);
        if (under.getType().isSolid() && !canPhaseThrough(under)) {
            return;
        }
        if (!isDestinationAllowed(player, below.getLocation())) {
            return;
        }
        Vector vel = player.getVelocity();
        if (vel.getY() > -0.24) {
            player.setVelocity(new Vector(vel.getX(), -0.26, vel.getZ()));
            player.setFallDistance(0);
        }
        long now = System.currentTimeMillis();
        Long last = lastPhaseAt.get(player.getUniqueId());
        if (last == null || now - last >= 400L) {
            lastPhaseAt.put(player.getUniqueId(), now);
            playPhaseEffect(loc);
        }
    }

    private boolean isDestinationAllowed(Player player, Location dest) {
        Match match = plugin.games().active();
        if (match != null && match.contains(player.getUniqueId())) {
            return plugin.arena().contains(dest);
        }
        return true;
    }

    private void playPhaseEffect(Location loc) {
        World w = loc.getWorld();
        if (w == null) return;
        w.playSound(loc, Sound.BLOCK_CHAIN_STEP, 0.6f, 1.5f);
        w.playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.35f, 1.8f);
        w.spawnParticle(Particle.SPLASH, loc.clone().add(0, 0.4, 0), 8, 0.25, 0.2, 0.25, 0.04);
    }

    /** Sends client-side AIR for nearby passable grates so the client doesn't block movement before phasing. */
    private void updateGhostedAround(Player player) {
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) return;
        String wName = world.getName();
        int px = loc.getBlockX();
        int py = loc.getBlockY();
        int pz = loc.getBlockZ();

        Set<WorldPos> current = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = world.getBlockAt(px + dx, py + dy, pz + dz);
                    if (canPhaseThrough(b)) {
                        WorldPos wp = new WorldPos(wName, b.getX(), b.getY(), b.getZ());
                        current.add(wp);
                    }
                }
            }
        }

        Set<WorldPos> prev = ghostedBlocks.getOrDefault(player.getUniqueId(), Set.of());
        // Restore blocks that are no longer adjacent
        for (WorldPos old : prev) {
            if (!current.contains(old)) {
                World ow = Bukkit.getWorld(old.world());
                if (ow != null && ow.equals(world)) {
                    Block ob = ow.getBlockAt(old.x(), old.y(), old.z());
                    player.sendBlockChange(ob.getLocation(), ob.getBlockData());
                }
            }
        }
        // Ghost newly adjacent passable blocks
        for (WorldPos wp : current) {
            if (!prev.contains(wp)) {
                player.sendBlockChange(new Location(world, wp.x(), wp.y(), wp.z()),
                        Material.AIR.createBlockData());
            }
        }
        if (current.isEmpty()) {
            ghostedBlocks.remove(player.getUniqueId());
        } else {
            ghostedBlocks.put(player.getUniqueId(), current);
        }
    }

    public void restoreGhosted(Player player) {
        if (player == null) return;
        Set<WorldPos> prev = ghostedBlocks.remove(player.getUniqueId());
        if (prev == null || prev.isEmpty() || !player.isOnline()) {
            return;
        }
        World pw = player.getWorld();
        for (WorldPos wp : prev) {
            if (pw.getName().equals(wp.world())) {
                Block b = pw.getBlockAt(wp.x(), wp.y(), wp.z());
                player.sendBlockChange(b.getLocation(), b.getBlockData());
            }
        }
    }

    // ------------------------------------------------------------------
    // Dedicated No-Phase Wand & Particle Visualizer
    // ------------------------------------------------------------------

    private WandState wandState(Player player) {
        return wandStates.computeIfAbsent(player.getUniqueId(), k -> new WandState());
    }

    public boolean isWandEnabled(Player player) {
        WandState st = wandStates.get(player.getUniqueId());
        return st != null && st.enabled;
    }

    public boolean isParticlesVisible(Player player) {
        WandState st = wandStates.get(player.getUniqueId());
        return st != null && st.particles;
    }

    public ItemStack createNoPhaseWand() {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("すり抜け禁止ワンド ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .append(Component.text("[🚫 鉄格子・柵]", NamedTextColor.RED, TextDecoration.BOLD))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("右クリック: すり抜け禁止を適用", NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("左クリック: すり抜け禁止を解除", NamedTextColor.GREEN)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("スニーク + 左クリック(空中): パーティクル表示 ON/OFF", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("/splatoon grate wand off で終了", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(plugin.noPhaseWandKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isNoPhaseWand(ItemStack item) {
        if (item == null || item.getType() != Material.STICK || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.noPhaseWandKey(), PersistentDataType.BYTE);
    }

    public void setWandEnabled(Player player, boolean enabled) {
        WandState st = wandState(player);
        st.enabled = enabled;
        st.particles = enabled;
        if (enabled) {
            giveWand(player);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.4f);
            player.sendMessage(Text.success("すり抜け禁止ワンドを ON にしました（パーティクル表示 ON）。"));
            player.sendMessage(Text.info("鉄格子・柵を右クリック: すり抜け禁止を適用 / 左クリック: 解除"));
        } else {
            removeWand(player);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.1f);
            player.sendMessage(Text.info("すり抜け禁止ワンドを OFF にしました（パーティクル表示 OFF）。"));
        }
    }

    public void toggleWand(Player player) {
        setWandEnabled(player, !isWandEnabled(player));
    }

    public void setParticlesVisible(Player player, boolean visible) {
        WandState st = wandState(player);
        st.particles = visible;
        st.lastFeedbackAt = System.currentTimeMillis();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, visible ? 1.5f : 0.8f);
        player.sendMessage(Text.info("すり抜け禁止ブロックのパーティクル表示を "
                + (visible ? "ON（紫ピンク枠）" : "OFF") + " にしました。"));
    }

    private void giveWand(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack fresh = createNoPhaseWand();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isNoPhaseWand(inv.getItem(i))) {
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
            if (isNoPhaseWand(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
    }

    public void handleWandAirClick(Player player, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("ワンドの使用には splatoon.admin 権限が必要です。"));
            return;
        }
        if (player.isSneaking() && !rightClick) {
            setParticlesVisible(player, !isParticlesVisible(player));
        }
    }

    public void handleWandBlockClick(Player player, Block block, boolean rightClick) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("ワンドの使用には splatoon.admin 権限が必要です。"));
            return;
        }
        WandState st = wandState(player);
        if (!st.enabled) {
            player.sendMessage(Text.error("すり抜け禁止ワンドが OFF です。/splatoon grate wand on で有効化してください。"));
            return;
        }
        String wName = block.getWorld().getName();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        st.lastFeedbackAt = System.currentTimeMillis();

        if (rightClick) {
            if (!isPassableMaterial(block.getType())) {
                player.playSound(block.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                player.sendActionBar(Component.text(
                        "鉄格子・柵・格子ブロックをクリックしてください (" + block.getType().name() + ")",
                        NamedTextColor.RED));
                return;
            }
            boolean added = markNoPhase(wName, x, y, z);
            spawnBlockParticles(player, x, y, z);
            player.playSound(block.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, added ? 1.2f : 0.9f);
            player.sendActionBar(Component.text(
                    (added ? "🚫 すり抜け禁止を適用" : "🚫 すり抜け禁止（登録済み）")
                            + " (" + x + "," + y + "," + z + ") [計:" + noPhaseBlocks(wName).size() + "]",
                    NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        } else {
            boolean removed = unmarkNoPhase(wName, x, y, z);
            if (removed) {
                player.spawnParticle(Particle.CLOUD, x + 0.5, y + 0.6, z + 0.5, 6, 0.25, 0.2, 0.25, 0.01);
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.3f);
                player.sendActionBar(Component.text(
                        "✔ すり抜け禁止を解除しました (" + x + "," + y + "," + z + ") [計:"
                                + noPhaseBlocks(wName).size() + "]",
                        NamedTextColor.GREEN, TextDecoration.BOLD));
            } else {
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.8f);
                player.sendActionBar(Component.text(
                        "このブロックはすり抜け禁止に設定されていません (" + x + "," + y + "," + z + ")",
                        NamedTextColor.GRAY));
            }
        }
    }

    public void sendList(CommandSender sender, String worldFilter) {
        sender.sendMessage(Component.text("===== すり抜け禁止ブロック一覧 =====",
                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        if (worldFilter != null && !worldFilter.isBlank()) {
            Set<WorldPos> set = noPhaseBlocks(worldFilter);
            sender.sendMessage(Text.info("ワールド " + worldFilter + ": " + set.size() + " ブロック"));
            printCoords(sender, set);
        } else if (noPhaseByWorld.isEmpty()) {
            sender.sendMessage(Text.info("登録されているすり抜け禁止ブロックはありません（すべての鉄格子・柵がすり抜け可能）。"));
        } else {
            for (Map.Entry<String, Set<WorldPos>> entry : noPhaseByWorld.entrySet()) {
                sender.sendMessage(Text.info("ワールド " + entry.getKey() + ": " + entry.getValue().size() + " ブロック"));
                printCoords(sender, entry.getValue());
            }
        }
        if (sender instanceof Player p) {
            sender.sendMessage(Text.info("ワンド: " + (isWandEnabled(p) ? "ON" : "OFF")
                    + " / パーティクル表示: " + (isParticlesVisible(p) ? "ON" : "OFF")));
        }
    }

    private static void printCoords(CommandSender sender, Set<WorldPos> set) {
        if (set.isEmpty()) return;
        StringBuilder sb = new StringBuilder("  ");
        int shown = 0;
        for (WorldPos wp : set) {
            if (shown >= 12) {
                sb.append(" ...ほか ").append(set.size() - shown).append(" 件");
                break;
            }
            if (shown > 0) sb.append(", ");
            sb.append("(").append(wp.x()).append(",").append(wp.y()).append(",").append(wp.z()).append(")");
            shown++;
        }
        sender.sendMessage(Component.text(sb.toString(), NamedTextColor.LIGHT_PURPLE));
    }

    /** Called every 8 ticks to render purple/pink barrier particles on no-phase grates/fences. */
    public void tickParticles() {
        if (wandStates.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, WandState> entry : wandStates.entrySet()) {
            WandState st = entry.getValue();
            if (!st.particles && !st.enabled) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || plugin.games().isPlaying(player)) continue;
            String wName = player.getWorld().getName();
            Set<WorldPos> set = noPhaseByWorld.get(wName);
            if (st.particles && set != null && !set.isEmpty()) {
                Location pLoc = player.getLocation();
                int drawn = 0;
                for (WorldPos wp : set) {
                    if (drawn >= MAX_PREVIEW_PER_TICK) break;
                    double dx = (wp.x() + 0.5) - pLoc.getX();
                    double dy = (wp.y() + 0.5) - pLoc.getY();
                    double dz = (wp.z() + 0.5) - pLoc.getZ();
                    if (dx * dx + dy * dy + dz * dz <= PREVIEW_RADIUS_SQ) {
                        spawnBlockParticles(player, wp.x(), wp.y(), wp.z());
                        drawn++;
                    }
                }
            }
            if (st.enabled && isNoPhaseWand(player.getInventory().getItemInMainHand())
                    && now - st.lastFeedbackAt >= 1500L) {
                int count = set == null ? 0 : set.size();
                player.sendActionBar(Component.text("すり抜け禁止ワンド[ON] ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                        .append(Component.text("登録:" + count + "件 | パーティクル:"
                                + (st.particles ? "ON" : "OFF") + " | 右:適用 左:解除", NamedTextColor.GRAY)));
            }
        }
    }

    private static void spawnBlockParticles(Player player, int x, int y, int z) {
        player.spawnParticle(Particle.DUST, x + 0.5, y + 0.5, z + 0.5, 1, 0, 0, 0, 0, DUST_NO_PHASE);
        player.spawnParticle(Particle.DUST, x + 0.15, y + 1.05, z + 0.15, 1, 0, 0, 0, 0, DUST_NO_PHASE);
        player.spawnParticle(Particle.DUST, x + 0.85, y + 1.05, z + 0.85, 1, 0, 0, 0, 0, DUST_NO_PHASE);
        player.spawnParticle(Particle.DUST, x + 0.15, y + 1.05, z + 0.85, 1, 0, 0, 0, 0, DUST_NO_PHASE);
        player.spawnParticle(Particle.DUST, x + 0.85, y + 1.05, z + 0.15, 1, 0, 0, 0, 0, DUST_NO_PHASE);
    }

    public void handleQuit(Player player) {
        restoreGhosted(player);
        restorePhaseHitbox(player);
        wandStates.remove(player.getUniqueId());
        lastPhaseAt.remove(player.getUniqueId());
    }

    public void shutdown() {
        for (UUID uuid : new ArrayList<>(ghostedBlocks.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restoreGhosted(p);
            }
        }
        for (UUID uuid : new ArrayList<>(phasingHitboxOff)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restorePhaseHitbox(p);
            }
        }
        ghostedBlocks.clear();
        phasingHitboxOff.clear();
        wandStates.clear();
        lastPhaseAt.clear();
    }
}
