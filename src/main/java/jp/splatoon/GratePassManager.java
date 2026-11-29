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
    private static final long PHASE_COOLDOWN_MS = 180L;

    private final SplatoonPlugin plugin;
    private final File file;
    private final Map<String, Set<WorldPos>> noPhaseByWorld = new LinkedHashMap<>();
    private final Map<UUID, WandState> wandStates = new HashMap<>();
    private final Map<UUID, Long> lastPhaseAt = new HashMap<>();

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

    /**
     * Called every tick to handle vertical drop through floor grates/fences.
     * Never sends client-side AIR block changes, so grates/fences never flicker or vanish.
     */
    public void tickPhasing() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isSquidPhasingEligible(player)) {
                continue;
            }
            tryVerticalDrop(player);
        }
    }

    /**
     * Horizontal pass-through for iron bars, fences, fence gates, and grates — including
     * when placed on top of half-slabs or stairs. Keeps blocks 100% visible (no AIR ghosting)
     * and preserves yaw, pitch, and momentum on both Java & Bedrock.
     */
    public void onMove(Player player, Location from, Location to) {
        if (to == null || !isSquidPhasingEligible(player)) {
            return;
        }
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 0.00002) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastPhaseAt.get(player.getUniqueId());
        if (last != null && now - last < PHASE_COOLDOWN_MS) {
            return;
        }

        Vector horiz = new Vector(dx, 0, dz).normalize();
        World world = to.getWorld();
        if (world == null) {
            return;
        }

        // Probe slightly ahead along movement direction at both foot level and upper-body level
        // so iron bars / fences sitting on top of half-slabs (y + 0.5) are detected reliably.
        Location probeBase = to.clone().add(horiz.clone().multiply(0.48));
        Block grateBlock = findPassableAhead(probeBase, to.getY());
        if (grateBlock == null) {
            return;
        }

        // Scan past the grate/fence (1 to 2 blocks thick) to find the clean exit landing spot
        Location exit = findHorizontalExit(world, to, horiz, grateBlock);
        if (exit == null || !isDestinationAllowed(player, exit)) {
            return;
        }

        lastPhaseAt.put(player.getUniqueId(), now);
        exit.setYaw(to.getYaw());
        exit.setPitch(to.getPitch());
        Vector keepVel = horiz.clone().multiply(Math.max(0.24, Math.hypot(dx, dz) * 1.15));
        keepVel.setY(Math.max(0.0, player.getVelocity().getY()));
        player.teleport(exit);
        player.setVelocity(keepVel);
        player.setFallDistance(0);
        playPhaseEffect(exit);
    }

    /**
     * Finds a passable grate/fence blocking the player at {@code probeBase}, accounting for
     * bottom slabs / stairs under the grate (step-up height <= 0.6).
     */
    private Block findPassableAhead(Location probeBase, double playerY) {
        World world = probeBase.getWorld();
        if (world == null) {
            return null;
        }
        int bx = probeBase.getBlockX();
        int bz = probeBase.getBlockZ();
        int baseY = (int) Math.floor(playerY);

        Block low = world.getBlockAt(bx, baseY, bz);
        Block mid = world.getBlockAt(bx, baseY + 1, bz);
        Block high = world.getBlockAt(bx, baseY + 2, bz);

        // Case 1: Grate/fence directly at foot level (or floor-level bar)
        if (canPhaseThrough(low)) {
            if (isSpaceClearOrPassable(mid)) {
                return low;
            }
            return null;
        }

        // Case 2: Standing on a half-slab (playerY ~ baseY + 0.5) or stepping onto a bottom slab/stair
        // that has an iron bar / fence sitting right on top of it at (baseY + 1)!
        double lowTop = surfaceTopY(low);
        if (lowTop - playerY <= 0.62 && canPhaseThrough(mid)) {
            // Ensure there isn't a solid ceiling blocking headroom above the slab
            if (lowTop <= baseY + 0.55 || isSpaceClearOrPassable(high)) {
                return mid;
            }
        }
        return null;
    }

    /** Scans along {@code horiz} past the grate/fence to find a safe standing location on the other side. */
    private Location findHorizontalExit(World world, Location from, Vector horiz, Block firstGrate) {
        int gx = firstGrate.getX();
        int gz = firstGrate.getZ();
        double playerY = from.getY();

        // Advance along movement vector in small steps until we exit all contiguous passable grates
        for (double dist = 0.85; dist <= 2.35; dist += 0.25) {
            double tx = from.getX() + horiz.getX() * dist;
            double tz = from.getZ() + horiz.getZ() * dist;
            int bx = (int) Math.floor(tx);
            int bz = (int) Math.floor(tz);

            // Skip while still inside the grate block itself
            if (bx == gx && bz == gz) {
                continue;
            }
            int baseY = (int) Math.floor(playerY);
            Block low = world.getBlockAt(bx, baseY, bz);
            Block mid = world.getBlockAt(bx, baseY + 1, bz);

            // If there's a second adjacent grate, keep scanning past it
            if (canPhaseThrough(low) || (surfaceTopY(low) - playerY <= 0.62 && canPhaseThrough(mid))) {
                continue;
            }

            // Compute exact landing Y on this exit column (supports full block, half-slab, or drop-off)
            double exitY = resolveLandingY(world, bx, baseY, bz, playerY);
            if (Double.isNaN(exitY)) {
                return null;
            }
            return new Location(world, tx, exitY, tz);
        }
        return null;
    }

    /**
     * Resolves a valid standing Y at column (bx, bz) near {@code refY}, supporting flat ground,
     * half-slabs (0.5), stairs, and gentle step-downs. Returns NaN if blocked by a solid wall.
     */
    private double resolveLandingY(World world, int bx, int baseY, int bz, double refY) {
        Block bLow = world.getBlockAt(bx, baseY, bz);
        Block bMid = world.getBlockAt(bx, baseY + 1, bz);
        Block bHigh = world.getBlockAt(bx, baseY + 2, bz);

        double lowTop = surfaceTopY(bLow);
        if (lowTop > baseY) {
            // Solid or slab at baseY: check if we can step onto it (top <= refY + 0.62) and have headroom
            if (lowTop - refY <= 0.62 && isOpenForSquid(bMid)) {
                if (lowTop <= baseY + 0.55 || isOpenForSquid(bHigh)) {
                    return lowTop + 0.02;
                }
            }
            return Double.NaN;
        }
        // baseY is open air: ensure headroom at mid (or just low if squid fits)
        if (!isOpenForSquid(bMid)) {
            return Double.NaN;
        }
        // Check floor directly below baseY (e.g. stepping off a slab onto a normal floor or another slab)
        Block bUnder = world.getBlockAt(bx, baseY - 1, bz);
        double underTop = surfaceTopY(bUnder);
        if (underTop > baseY - 1) {
            return Math.max(underTop + 0.02, Math.min(refY, underTop + 0.02));
        }
        return refY;
    }

    /** Returns the highest collision Y of {@code block} in world coordinates, or {@code block.getY()} if non-solid. */
    private double surfaceTopY(Block block) {
        if (block == null || block.isPassable()) {
            return block == null ? 0.0 : block.getY();
        }
        double maxRel = 0.0;
        for (org.bukkit.util.BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            if (box.getMaxY() > maxRel) {
                maxRel = box.getMaxY();
            }
        }
        return block.getY() + maxRel;
    }

    private boolean isOpenForSquid(Block block) {
        return block == null || block.isPassable() || block.getCollisionShape().getBoundingBoxes().isEmpty();
    }

    private boolean isSpaceClearOrPassable(Block block) {
        return isOpenForSquid(block) || canPhaseThrough(block);
    }

    /** Drops the squid cleanly through floor grates/iron bars/fences without making blocks vanish. */
    private void tryVerticalDrop(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastPhaseAt.get(player.getUniqueId());
        if (last != null && now - last < PHASE_COOLDOWN_MS) {
            return;
        }
        Location loc = player.getLocation();
        Block below = loc.clone().subtract(0, 0.15, 0).getBlock();
        if (!canPhaseThrough(below)) {
            Block lower = loc.clone().subtract(0, 0.55, 0).getBlock();
            if (canPhaseThrough(lower)) {
                below = lower;
            } else {
                return;
            }
        }
        Block under = below.getRelative(0, -1, 0);
        if (!isSpaceClearOrPassable(under)) {
            // Allow dropping onto a bottom slab directly under the grate if there's space
            double underTop = surfaceTopY(under);
            if (underTop > under.getY() + 0.55) {
                return;
            }
        }
        Location dest = new Location(loc.getWorld(), loc.getX(), below.getY() - 0.15, loc.getZ(),
                loc.getYaw(), loc.getPitch());
        if (!isDestinationAllowed(player, dest)) {
            return;
        }
        lastPhaseAt.put(player.getUniqueId(), now);
        player.teleport(dest);
        player.setVelocity(new Vector(player.getVelocity().getX(), -0.28, player.getVelocity().getZ()));
        player.setFallDistance(0);
        playPhaseEffect(dest);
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

    /** Kept as no-op for caller compatibility (client-side AIR ghosting is no longer used). */
    public void restoreGhosted(Player player) {
        // No-op: grates/fences are never visually hidden on the client.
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
        wandStates.remove(player.getUniqueId());
        lastPhaseAt.remove(player.getUniqueId());
    }

    public void shutdown() {
        wandStates.clear();
        lastPhaseAt.clear();
    }
}
