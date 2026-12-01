package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The turf-war arena.
 *
 * <p>Two modes are supported:</p>
 * <ul>
 *   <li><b>Stage mode</b> (recommended): the playable area is a WorldGuard
 *       region. The floor is scanned once when the stage is loaded and the
 *       region is never modified except for ink.</li>
 *   <li><b>Built-in mode</b>: the original programmatic arena, kept as a
 *       zero-setup fallback when no stage is selected.</li>
 * </ul>
 */
public final class Arena {

    private record Pos(int x, int y, int z) {
    }

    private final SplatoonPlugin plugin;
    private final StageManager stages;
    private Settings settings;

    private World world;
    private Stage stage;
    private ProtectedRegion region;

    private int centerX;
    private int centerZ;
    private int floorY;
    private int radius;
    private int minX;
    private int maxX;
    private int minZ;
    private int maxZ;
    private int minY;
    private int maxY;

    private final Map<Pos, BlockData> original = new HashMap<>();
    /** Subset of {@code original} that are horizontal floor surfaces (used for Turf War %; vertical walls don't inflate %). */
    private final Set<Pos> floorPositions = new java.util.HashSet<>();
    private final Map<Long, Pos> topSurface = new HashMap<>();
    private final Map<Pos, GameTeam> ink = new HashMap<>();
    private final EnumMap<GameTeam, Integer> counts = new EnumMap<>(GameTeam.class);

    private Location[] orangeSpawns = new Location[0];
    private Location[] blueSpawns = new Location[0];
    private Location[] greenSpawns = new Location[0];
    private boolean built;

    public Arena(SplatoonPlugin plugin, Settings settings, StageManager stages) {
        this.plugin = plugin;
        this.settings = settings;
        this.stages = stages;
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
        counts.put(GameTeam.GREEN, 0);
    }

    public void updateSettings(Settings settings) {
        Stage selected = stages.selected();
        String currentStage = stage == null ? null : stage.name();
        String selectedStage = selected == null ? null : selected.name();
        boolean geometryChanged = this.settings == null
                || !this.settings.arenaWorld.equals(settings.arenaWorld)
                || this.settings.centerX != settings.centerX
                || this.settings.centerZ != settings.centerZ
                || this.settings.floorY != settings.floorY
                || this.settings.radius != settings.radius
                || this.settings.clearHeight != settings.clearHeight
                || this.settings.configureWorld != settings.configureWorld
                || this.settings.teamSize != settings.teamSize
                || this.settings.stageMaxScanBlocks != settings.stageMaxScanBlocks
                || !this.settings.stagePaintableMaterials.equals(settings.stagePaintableMaterials)
                || !Objects.equals(currentStage, selectedStage);
        this.settings = settings;
        if (geometryChanged) {
            built = false;
        }
    }

    public boolean isBuilt() {
        return built && world != null;
    }

    public boolean isStageMode() {
        return stage != null;
    }

    public Stage stage() {
        return stage;
    }

    public World world() {
        return world;
    }

    public int floorY() {
        return floorY;
    }

    public int radius() {
        return radius;
    }

    /** Safe playable center location of the active stage/arena. */
    public Location centerLocation() {
        if (world == null) return null;
        return safeLandingLocation(new Location(world, centerX + 0.5, floorY + 1.0, centerZ + 0.5));
    }

    public int totalPaintable() {
        return original.size();
    }

    /** First spawn point of the team, used by admin commands. */
    public Location spawn(GameTeam team) {
        return spawn(team, 0);
    }

    /** Spawn point for a team slot (0..team-size-1). */
    public Location spawn(GameTeam team, int slot) {
        Location[] spawns = switch (team) {
            case ORANGE -> orangeSpawns;
            case BLUE -> blueSpawns;
            case GREEN -> (greenSpawns.length > 0 ? greenSpawns : computeTricolorSpawn());
        };
        if (spawns.length == 0) {
            return null;
        }
        return spawns[Math.floorMod(slot, spawns.length)].clone();
    }

    /** Auto-computes a perpendicular flank spawn for Tricolor Attack Team B (GREEN), or uses custom tricolor_spawn. */
    private Location[] computeTricolorSpawn() {
        if (stage != null) {
            Location custom = stage.rulePoint("tricolor_spawn");
            if (custom != null) {
                greenSpawns = new Location[]{custom};
                return greenSpawns;
            }
        }
        if (world == null || orangeSpawns.length == 0 || blueSpawns.length == 0) {
            return orangeSpawns;
        }
        Location o = orangeSpawns[0];
        Location b = blueSpawns[0];
        double mx = (o.getX() + b.getX()) * 0.5;
        double mz = (o.getZ() + b.getZ()) * 0.5;
        double dx = b.getX() - o.getX();
        double dz = b.getZ() - o.getZ();
        double len = Math.max(1.0, Math.hypot(dx, dz));
        double px = -dz / len;
        double pz = dx / len;
        double offset = Math.min(radius * 0.65, len * 0.42);
        Location flank = safeLandingLocation(new Location(world, mx + px * offset, floorY + 1, mz + pz * offset));
        greenSpawns = new Location[]{flank};
        return greenSpawns;
    }

    /** Builds or loads the arena if it has not been prepared yet. Returns true on success. */
    public boolean ensureBuilt() {
        if (isBuilt()) {
            return true;
        }
        return rebuild();
    }

    /** Recreates the arena from scratch (also used by /splatoon arena rebuild). */
    public boolean rebuild() {
        Stage selected = stages.selected();
        if (selected != null) {
            return loadStage(selected);
        }
        return buildBuiltin();
    }

    /** Loads a specific registered stage into this Arena instance (used for concurrent multi-match). */
    public boolean loadSpecificStage(Stage target) {
        if (target == null) {
            return buildBuiltin();
        }
        return loadStage(target);
    }

    /** Restores only this Arena's stage without changing the global selected stage or disturbing other matches. */
    public void finishMatchOnThisArena() {
        if (stage == null) {
            restorePaintedBlocks();
            return;
        }
        restoreCurrentStageOnly();
    }

    // ------------------------------------------------------------------
    // WorldGuard stage mode
    // ------------------------------------------------------------------

    private boolean loadStage(Stage target) {
        World arenaWorld = Bukkit.getWorld(target.worldName());
        if (arenaWorld == null) {
            plugin.getLogger().severe("ステージ '" + target.name() + "' のワールド '"
                    + target.worldName() + "' が見つかりません。");
            return false;
        }
        ProtectedRegion targetRegion = stages.region(target);
        if (targetRegion == null) {
            plugin.getLogger().severe("ステージ '" + target.name() + "' の WorldGuard リージョン '"
                    + target.regionId() + "' が見つかりません。先に /rg define で作成してください。");
            return false;
        }
        if (!targetRegion.isPhysicalArea()) {
            plugin.getLogger().severe("ステージ '" + target.name() + "' のリージョンは 3D の範囲を持っていません。");
            return false;
        }

        restorePaintedBlocks();
        original.clear();
        floorPositions.clear();
        topSurface.clear();
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
        orangeSpawns = new Location[0];
        blueSpawns = new Location[0];

        stage = target;
        region = targetRegion;
        world = arenaWorld;

        minX = targetRegion.getMinimumPoint().x();
        maxX = targetRegion.getMaximumPoint().x();
        minZ = targetRegion.getMinimumPoint().z();
        maxZ = targetRegion.getMaximumPoint().z();
        minY = Math.max(arenaWorld.getMinHeight(), targetRegion.getMinimumPoint().y());
        maxY = Math.min(arenaWorld.getMaxHeight() - 1, targetRegion.getMaximumPoint().y());
        centerX = (minX + maxX) / 2;
        centerZ = (minZ + maxZ) / 2;
        radius = Math.max((maxX - minX) / 2, (maxZ - minZ) / 2);
        floorY = target.floorY() != null ? target.floorY() : minY;

        if (maxY < minY) {
            plugin.getLogger().severe("ステージ '" + target.name() + "' のリージョンの高さが不正です。");
            built = false;
            return false;
        }

        long volume = (long) (maxX - minX + 1) * (maxZ - minZ + 1) * (maxY - minY + 1);
        if (volume > settings.stageMaxScanBlocks) {
            plugin.getLogger().severe("ステージ '" + target.name() + "' のリージョンが大きすぎます ("
                    + volume + " ブロック)。範囲を狭くするか stages.max-scan-blocks を増やしてください。");
            built = false;
            return false;
        }

        // Load every chunk that the scan will touch.
        for (int x = minX; x <= maxX; x += 16) {
            for (int z = minZ; z <= maxZ; z += 16) {
                arenaWorld.getChunkAt(x, z);
            }
        }

        int detectedFloor = scanPaintableSurface(target);
        if (original.isEmpty()) {
            plugin.getLogger().severe("ステージ '" + target.name()
                    + "' に塗装可能な床が見つかりませんでした。リージョンの範囲とブロックを確認してください。");
            built = false;
            return false;
        }
        if (target.floorY() == null && detectedFloor != Integer.MIN_VALUE) {
            floorY = detectedFloor;
        }

        createStageSpawnPoints(target);
        if (orangeSpawns.length == 0 || blueSpawns.length == 0) {
            plugin.getLogger().severe("ステージ '" + target.name()
                    + "' のスポーン地点を決定できませんでした。"
                    + "/splatoon stage spawn " + target.name() + " orange で設定してください。");
            built = false;
            return false;
        }

        // Stage worlds already exist and usually host a hub, so their game
        // rules are left untouched. Only the built-in arena world is
        // configured (see buildBuiltin).

        // Keep a pristine baseline so the stage can be reset after every match.
        if (settings.stageSnapshotOnLoad && !stages.hasSnapshot(target)) {
            StageSnapshot.Result snapshot = stages.saveSnapshot(target);
            if (!snapshot.ok()) {
                plugin.getLogger().warning("ステージ '" + target.name()
                        + "' の自動スナップショットを作成できませんでした: " + snapshot.message());
            }
        }

        built = true;
        plugin.getLogger().info("ステージ '" + target.name() + "' を読み込みました: "
                + world.getName() + " / リージョン " + target.regionId()
                + " / " + original.size() + " ブロックが塗装可能");
        return true;
    }

    /**
     * Finds the exposed top surface of every column inside the region and marks
     * it as paintable, honouring per-stage Paint Wand overrides ({@code paintableBlocks},
     * {@code unpaintableBlocks}, and {@code onlySelectedPaintable}).
     * Returns the most common surface Y (the detected floor).
     */
    private int scanPaintableSurface(Stage target) {
        Set<Material> filter = settings.stagePaintableMaterials;
        Map<Integer, Integer> histogram = new HashMap<>();

        if (target.onlySelectedPaintable()) {
            for (Stage.BlockPos bp : target.paintableBlocks()) {
                if (target.isUnpaintableBlock(bp.x(), bp.y(), bp.z())) {
                    continue;
                }
                if (!region.contains(bp.x(), bp.y(), bp.z())) {
                    continue;
                }
                Block block = world.getBlockAt(bp.x(), bp.y(), bp.z());
                if (!isWandSelectable(block.getType()) || isNeverPaintable(block.getType())) {
                    continue;
                }
                Pos pos = new Pos(bp.x(), bp.y(), bp.z());
                original.put(pos, block.getBlockData());
                if (!block.getRelative(0, 1, 0).getType().isSolid()) {
                    floorPositions.add(pos);
                    Pos prev = topSurface.get(colKey(bp.x(), bp.z()));
                    if (prev == null || bp.y() >= prev.y()) {
                        topSurface.put(colKey(bp.x(), bp.z()), pos);
                    }
                    histogram.merge(bp.y(), 1, Integer::sum);
                }
            }
        } else {
            int midY = (minY + maxY) / 2;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    // Cheap reject for non-cuboid regions.
                    if (!region.contains(x, midY, z) && !region.contains(x, minY, z)
                            && !region.contains(x, maxY, z)) {
                        continue;
                    }
                    for (int y = maxY; y >= minY; y--) {
                        if (!region.contains(x, y, z)) {
                            continue;
                        }
                        Block block = world.getBlockAt(x, y, z);
                        Material type = block.getType();
                        if (!type.isSolid()) {
                            continue;
                        }
                        if (target.isUnpaintableBlock(x, y, z)) {
                            continue;
                        }
                        if (isNeverPaintable(type)) {
                            continue;
                        }
                        boolean topExposed = !block.getRelative(0, 1, 0).getType().isSolid();
                        boolean sideExposed = !topExposed && isSideExposed(block);
                        if (!topExposed && !sideExposed) {
                            continue;
                        }
                        boolean forced = target.isPaintableBlock(x, y, z);
                        if (!forced && !isPaintable(type, filter)) {
                            continue;
                        }
                        Pos pos = new Pos(x, y, z);
                        original.put(pos, block.getBlockData());
                        if (topExposed) {
                            floorPositions.add(pos);
                            Pos prev = topSurface.get(colKey(x, z));
                            if (prev == null || y >= prev.y()) {
                                topSurface.put(colKey(x, z), pos);
                            }
                            histogram.merge(y, 1, Integer::sum);
                        }
                    }
                }
            }
            // Add any explicitly marked paintable blocks (e.g. lower decks, overhangs, custom solids).
            for (Stage.BlockPos bp : target.paintableBlocks()) {
                if (target.isUnpaintableBlock(bp.x(), bp.y(), bp.z())) {
                    continue;
                }
                if (!region.contains(bp.x(), bp.y(), bp.z())) {
                    continue;
                }
                Block block = world.getBlockAt(bp.x(), bp.y(), bp.z());
                if (!isWandSelectable(block.getType()) || isNeverPaintable(block.getType())) {
                    continue;
                }
                Pos pos = new Pos(bp.x(), bp.y(), bp.z());
                if (!original.containsKey(pos)) {
                    original.put(pos, block.getBlockData());
                    if (!block.getRelative(0, 1, 0).getType().isSolid()) {
                        floorPositions.add(pos);
                        Pos prev = topSurface.get(colKey(bp.x(), bp.z()));
                        if (prev == null || bp.y() >= prev.y()) {
                            topSurface.put(colKey(bp.x(), bp.z()), pos);
                        }
                        histogram.merge(bp.y(), 1, Integer::sum);
                    }
                }
            }
        }

        int bestY = Integer.MIN_VALUE;
        int bestCount = -1;
        for (Map.Entry<Integer, Integer> entry : histogram.entrySet()) {
            if (entry.getValue() > bestCount) {
                bestCount = entry.getValue();
                bestY = entry.getKey();
            }
        }
        return bestY;
    }

    /** True if at least one horizontal face (N/S/E/W) is exposed to non-solid air/passable space (climbable vertical wall). */
    private static boolean isSideExposed(Block block) {
        return !block.getRelative(1, 0, 0).getType().isSolid()
                || !block.getRelative(-1, 0, 0).getType().isSolid()
                || !block.getRelative(0, 0, 1).getType().isSolid()
                || !block.getRelative(0, 0, -1).getType().isSolid();
    }

    /** Blocks that are never paintable by default (invisible boundaries, light blocks, bedrock). */
    public static boolean isNeverPaintable(Material type) {
        return type == null
                || type == Material.BARRIER
                || type == Material.LIGHT
                || type == Material.STRUCTURE_VOID
                || type == Material.BEDROCK;
    }

    /**
     * Creative-only / operator technical blocks that are non-paintable by default
     * (still selectable via the Paint Wand if an admin explicitly marks them).
     */
    public static boolean isCreativeDefaultUnpaintable(Material type) {
        if (isNeverPaintable(type)) {
            return true;
        }
        String name = type.name();
        return switch (type) {
            case COMMAND_BLOCK, CHAIN_COMMAND_BLOCK, REPEATING_COMMAND_BLOCK,
                 STRUCTURE_BLOCK, JIGSAW,
                 END_PORTAL_FRAME, END_PORTAL, NETHER_PORTAL, END_GATEWAY,
                 SPAWNER, REINFORCED_DEEPSLATE, PETRIFIED_OAK_SLAB -> true;
            default -> name.equals("TRIAL_SPAWNER") || name.equals("VAULT")
                    || name.equals("TEST_BLOCK") || name.equals("TEST_INSTANCE_BLOCK");
        };
    }

    /** Any non-air, non-liquid block (including iron bars, glass, grates, opaque & solid blocks) selectable by the Paint Wand. */
    public static boolean isWandSelectable(Material type) {
        if (type == null || type.isAir()) {
            return false;
        }
        return type != Material.WATER && type != Material.LAVA
                && type != Material.BUBBLE_COLUMN && type != Material.FIRE && type != Material.SOUL_FIRE;
    }

    private static boolean isPaintable(Material type, Set<Material> filter) {
        if (!type.isSolid() || isCreativeDefaultUnpaintable(type)) {
            return false;
        }
        return filter.isEmpty() || filter.contains(type);
    }

    private void createStageSpawnPoints(Stage target) {
        List<Location> orange = target.spawns(GameTeam.ORANGE);
        List<Location> blue = target.spawns(GameTeam.BLUE);
        if (orange.isEmpty() || blue.isEmpty()) {
            generateAutoSpawns();
            if (!orange.isEmpty()) {
                orangeSpawns = orange.toArray(new Location[0]);
            }
            if (!blue.isEmpty()) {
                blueSpawns = blue.toArray(new Location[0]);
            }
            return;
        }
        orangeSpawns = orange.toArray(new Location[0]);
        blueSpawns = blue.toArray(new Location[0]);
    }

    /** Generates sensible default spawns on opposite sides of the region. */
    private void generateAutoSpawns() {
        int spanX = maxX - minX;
        int spanZ = maxZ - minZ;
        boolean alongZ = spanZ >= spanX;
        int slots = Math.max(1, Math.min(4, settings.teamSize));
        List<Location> orange = new ArrayList<>();
        List<Location> blue = new ArrayList<>();

        for (int i = 0; i < slots; i++) {
            double spread = i - (slots - 1) / 2.0;
            int lateral = (int) Math.round(spread * 2);
            int orangeX = alongZ ? centerX + lateral : minX + Math.max(1, spanX / 4);
            int orangeZ = alongZ ? minZ + Math.max(1, spanZ / 4) : centerZ + lateral;
            int blueX = alongZ ? centerX + lateral : maxX - Math.max(1, spanX / 4);
            int blueZ = alongZ ? maxZ - Math.max(1, spanZ / 4) : centerZ + lateral;

            Location orangeSpawn = spawnAt(orangeX, orangeZ);
            Location blueSpawn = spawnAt(blueX, blueZ);
            if (orangeSpawn != null) {
                orange.add(orangeSpawn);
            }
            if (blueSpawn != null) {
                blue.add(blueSpawn);
            }
        }

        if (orange.isEmpty()) {
            Location fallback = spawnAt(centerX, centerZ);
            if (fallback != null) {
                orange.add(fallback);
            }
        }
        if (blue.isEmpty()) {
            Location fallback = spawnAt(centerX, centerZ);
            if (fallback != null) {
                blue.add(fallback);
            }
        }
        orangeSpawns = orange.toArray(new Location[0]);
        blueSpawns = blue.toArray(new Location[0]);
    }

    private Location spawnAt(int x, int z) {
        int surface = surfaceYAt(x, z);
        if (surface == Integer.MIN_VALUE) {
            return null;
        }
        if (world.getBlockAt(x, surface + 1, z).getType().isSolid()
                || world.getBlockAt(x, surface + 2, z).getType().isSolid()) {
            return null;
        }
        double dx = centerX + 0.5 - (x + 0.5);
        double dz = centerZ + 0.5 - (z + 0.5);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return new Location(world, x + 0.5, surface + 1.0, z + 0.5, yaw, 0f);
    }

    private int surfaceYAt(int x, int z) {
        for (int y = maxY; y >= minY; y--) {
            if (!region.contains(x, y, z)) {
                continue;
            }
            Block block = world.getBlockAt(x, y, z);
            if (block.getType().isSolid() && !block.getRelative(0, 1, 0).getType().isSolid()) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    // ------------------------------------------------------------------
    // Built-in programmatic arena
    // ------------------------------------------------------------------

    private boolean buildBuiltin() {
        stage = null;
        region = null;
        World arenaWorld = Bukkit.getWorld(settings.arenaWorld);
        if (arenaWorld == null) {
            try {
                WorldCreator creator = new WorldCreator(settings.arenaWorld);
                creator.environment(World.Environment.NORMAL);
                creator.type(WorldType.FLAT);
                // A void flat world: the arena itself is built at floor-y.
                creator.generatorSettings(
                        "{\"layers\":[{\"block\":\"minecraft:air\",\"height\":1}],"
                                + "\"biome\":\"minecraft:plains\"}");
                creator.generateStructures(false);
                creator.keepSpawnLoaded(net.kyori.adventure.util.TriState.FALSE);
                arenaWorld = creator.createWorld();
            } catch (Exception ex) {
                plugin.getLogger().severe("アリーナワールドの作成に失敗しました: " + ex.getMessage());
                return false;
            }
        }
        if (arenaWorld == null) {
            plugin.getLogger().severe("アリーナワールド '" + settings.arenaWorld + "' を作成できませんでした。");
            return false;
        }

        // Drop the old painted blocks before rebuilding.
        restorePaintedBlocks();

        world = arenaWorld;
        centerX = settings.centerX;
        centerZ = settings.centerZ;
        floorY = settings.floorY;
        radius = settings.radius;
        minX = centerX - radius;
        maxX = centerX + radius;
        minZ = centerZ - radius;
        maxZ = centerZ + radius;
        minY = floorY - 1;
        maxY = floorY + settings.clearHeight;

        original.clear();
        floorPositions.clear();
        topSurface.clear();
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];

        if (settings.configureWorld) {
            configureWorld();
        }

        // Make sure every chunk we touch is loaded.
        for (int x = minX - 1; x <= maxX + 1; x += 16) {
            for (int z = minZ - 1; z <= maxZ + 1; z += 16) {
                world.getChunkAt(x, z);
            }
        }

        // Clear the volume.
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int z = minZ - 1; z <= maxZ + 1; z++) {
                for (int y = floorY - 1; y <= floorY + settings.clearHeight; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
            }
        }

        buildFloor();
        buildWalls();
        buildSpawns();
        buildObstacles();
        createSpawnPoints();

        built = true;
        plugin.getLogger().info("アリーナを建築しました: " + world.getName()
                + " (" + original.size() + " ブロックが塗装可能)");
        return true;
    }

    private void configureWorld() {
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.NATURAL_REGENERATION, false);
        world.setGameRule(GameRule.FALL_DAMAGE, false);
        world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        world.setGameRule(GameRule.KEEP_INVENTORY, true);
        world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setTime(6000);
        world.setStorm(false);
        world.setThundering(false);
        world.setDifficulty(org.bukkit.Difficulty.PEACEFUL);
        world.setAutoSave(false);
        // Not the playable center: falling back here should not put players inside the platform.
        world.setSpawnLocation(centerX, floorY + 1, maxZ - 3);
    }

    private void buildFloor() {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // A subtle grid pattern makes the unpainted arena readable.
                Material material = (x % 5 == 0 || z % 5 == 0)
                        ? Material.LIGHT_GRAY_CONCRETE
                        : Material.WHITE_CONCRETE;
                put(x, floorY, z, material, true);
                put(x, floorY - 1, z, Material.WHITE_CONCRETE, false);
            }
        }
    }

    private void buildWalls() {
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int y = floorY + 1; y <= floorY + 4; y++) {
                put(x, y, minZ - 1, Material.WHITE_CONCRETE, false);
                put(x, y, maxZ + 1, Material.WHITE_CONCRETE, false);
            }
        }
        for (int z = minZ - 1; z <= maxZ + 1; z++) {
            for (int y = floorY + 1; y <= floorY + 4; y++) {
                put(minX - 1, y, z, Material.WHITE_CONCRETE, false);
                put(maxX + 1, y, z, Material.WHITE_CONCRETE, false);
            }
        }
    }

    private void buildSpawns() {
        int orangeZ = maxZ - 3;
        int blueZ = minZ + 3;

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                put(centerX + dx, floorY, orangeZ + dz, Material.ORANGE_CONCRETE, false);
                put(centerX + dx, floorY, blueZ + dz, Material.LIGHT_BLUE_CONCRETE, false);
            }
        }

        // Colored section on the back wall so the spawn side is obvious.
        for (int dx = -2; dx <= 2; dx++) {
            for (int y = floorY + 1; y <= floorY + 3; y++) {
                put(centerX + dx, y, maxZ + 1, Material.ORANGE_CONCRETE, false);
                put(centerX + dx, y, minZ - 1, Material.LIGHT_BLUE_CONCRETE, false);
            }
        }
    }

    /** Places up to four spawn points per team so a 4v4 does not stack players. */
    private void createSpawnPoints() {
        int[][] offsets = spawnOffsets(settings.teamSize);
        orangeSpawns = new Location[offsets.length];
        blueSpawns = new Location[offsets.length];
        int orangeBaseZ = maxZ - 3;
        int blueBaseZ = minZ + 3;
        for (int i = 0; i < offsets.length; i++) {
            int dx = offsets[i][0];
            int dz = offsets[i][1];
            orangeSpawns[i] = new Location(world,
                    centerX + dx + 0.5, floorY + 1.0, orangeBaseZ + dz + 0.5, 180f, 0f);
            blueSpawns[i] = new Location(world,
                    centerX + dx + 0.5, floorY + 1.0, blueBaseZ - dz + 0.5, 0f, 0f);
        }
    }

    private static int[][] spawnOffsets(int size) {
        return switch (Math.max(1, Math.min(4, size))) {
            case 1 -> new int[][]{{0, 0}};
            case 2 -> new int[][]{{-2, 0}, {2, 0}};
            case 3 -> new int[][]{{-2, -1}, {2, -1}, {0, 2}};
            default -> new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        };
    }

    private void buildObstacles() {
        // Central raised platform (1 block high, easy to jump onto).
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                put(x, floorY + 1, z, Material.WHITE_CONCRETE, true);
                markNonPaintable(x, floorY, z);
            }
        }

        // Side platforms.
        for (int side = -1; side <= 1; side += 2) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int x = centerX + side * 12 + dx;
                    int z = centerZ + dz;
                    put(x, floorY + 1, z, Material.WHITE_CONCRETE, true);
                    markNonPaintable(x, floorY, z);
                }
            }
        }

        // Low, jumpable cover near the middle.
        for (int dx = -2; dx <= 2; dx++) {
            put(centerX + dx, floorY + 1, centerZ + 8, Material.WHITE_CONCRETE, false);
            put(centerX + dx, floorY + 1, centerZ - 8, Material.WHITE_CONCRETE, false);
            markNonPaintable(centerX + dx, floorY, centerZ + 8);
            markNonPaintable(centerX + dx, floorY, centerZ - 8);
        }
        for (int dz = -2; dz <= 2; dz++) {
            put(centerX + 8, floorY + 1, centerZ + dz, Material.WHITE_CONCRETE, false);
            put(centerX - 8, floorY + 1, centerZ + dz, Material.WHITE_CONCRETE, false);
            markNonPaintable(centerX + 8, floorY, centerZ + dz);
            markNonPaintable(centerX - 8, floorY, centerZ + dz);
        }

        // Cover pillars (paintable vertical walls so players can ink & climb them!).
        for (int sx : new int[]{-6, 6, -14, 14}) {
            for (int sz : new int[]{-6, 6, -14, 14}) {
                int x = centerX + sx;
                int z = centerZ + sz;
                for (int y = floorY + 1; y <= floorY + 2; y++) {
                    putWall(x, y, z, Material.WHITE_CONCRETE);
                }
                markNonPaintable(x, floorY, z);
            }
        }
    }

    /** Places a vertical wall block that can be inked and climbed without inflating horizontal Turf War %. */
    private void putWall(int x, int y, int z, Material material) {
        Block block = world.getBlockAt(x, y, z);
        block.setType(material, false);
        Pos pos = new Pos(x, y, z);
        original.put(pos, block.getBlockData());
        floorPositions.remove(pos);
    }

    private void put(int x, int y, int z, Material material, boolean paintable) {
        Block block = world.getBlockAt(x, y, z);
        block.setType(material, false);
        Pos pos = new Pos(x, y, z);
        long ck = colKey(x, z);
        if (paintable) {
            original.put(pos, block.getBlockData());
            floorPositions.add(pos);
            Pos prev = topSurface.get(ck);
            if (prev == null || y >= prev.y()) {
                topSurface.put(ck, pos);
            }
        } else {
            original.remove(pos);
            floorPositions.remove(pos);
            if (pos.equals(topSurface.get(ck))) {
                topSurface.remove(ck);
            }
            GameTeam previous = ink.remove(pos);
            if (previous != null) {
                counts.merge(previous, -1, Integer::sum);
            }
        }
    }

    private void markNonPaintable(int x, int y, int z) {
        Pos pos = new Pos(x, y, z);
        original.remove(pos);
        floorPositions.remove(pos);
        long ck = colKey(x, z);
        if (pos.equals(topSurface.get(ck))) {
            topSurface.remove(ck);
        }
    }

    /** Paints all arena floor blocks within the radius. Returns how many blocks changed. */
    public int paint(Location center, GameTeam team, double paintRadius) {
        if (!isBuilt() || center == null) {
            return 0;
        }
        double radiusSquared = paintRadius * paintRadius;
        int box = (int) Math.ceil(paintRadius) + 1;
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();
        int changed = 0;

        for (int x = bx - box; x <= bx + box; x++) {
            for (int y = by - box; y <= by + box; y++) {
                for (int z = bz - box; z <= bz + box; z++) {
                    Pos pos = new Pos(x, y, z);
                    BlockData originalData = original.get(pos);
                    if (originalData == null || isNeverPaintable(originalData.getMaterial())) {
                        continue;
                    }
                    Block liveBlock = world.getBlockAt(x, y, z);
                    if (isNeverPaintable(liveBlock.getType())) {
                        continue;
                    }
                    double dx = x + 0.5 - center.getX();
                    double dy = y + 0.5 - center.getY();
                    double dz = z + 0.5 - center.getZ();
                    if (dx * dx + dy * dy + dz * dz > radiusSquared) {
                        continue;
                    }
                    GameTeam previous = ink.get(pos);
                    if (previous == team) {
                        continue;
                    }
                    if (floorPositions.contains(pos)) {
                        if (previous != null) {
                            counts.merge(previous, -1, Integer::sum);
                        }
                        counts.merge(team, 1, Integer::sum);
                    }
                    ink.put(pos, team);
                    liveBlock.setBlockData(team.inkBlockFor(originalData), false);
                    changed++;
                }
            }
        }

        // Organic-looking edge: a couple of tight stray drops around the splat.
        if (changed > 0 && paintRadius >= 1.4) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = 0; i < 2; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double dist = paintRadius + random.nextDouble() * 0.55;
                int x = bx + (int) Math.round(Math.cos(angle) * dist);
                int z = bz + (int) Math.round(Math.sin(angle) * dist);
                Pos pos = new Pos(x, by, z);
                BlockData strayOrig = original.get(pos);
                if (strayOrig != null && !isNeverPaintable(strayOrig.getMaterial())
                        && ink.get(pos) != team) {
                    Block strayBlock = world.getBlockAt(x, by, z);
                    if (isNeverPaintable(strayBlock.getType())) {
                        continue;
                    }
                    GameTeam previous = ink.put(pos, team);
                    if (floorPositions.contains(pos)) {
                        if (previous != null) {
                            counts.merge(previous, -1, Integer::sum);
                        }
                        counts.merge(team, 1, Integer::sum);
                    }
                    strayBlock.setBlockData(team.inkBlockFor(strayOrig), false);
                    changed++;
                }
            }
        }
        return changed;
    }

    /** Paints at the hit block, or directly below it when a wall/pillar was hit. */
    public int paintAtOrBelow(Block hit, GameTeam team, double paintRadius) {
        if (hit == null) {
            return 0;
        }
        int changed = paint(hit.getLocation().add(0.5, 0.5, 0.5), team, paintRadius);
        if (changed > 0) {
            return changed;
        }
        for (int i = 1; i <= 4; i++) {
            Block below = hit.getRelative(0, -i, 0);
            changed = paint(below.getLocation().add(0.5, 0.5, 0.5), team, paintRadius);
            if (changed > 0) {
                return changed;
            }
        }
        return 0;
    }

    public GameTeam inkAt(Block block) {
        if (block == null) {
            return null;
        }
        return ink.get(new Pos(block.getX(), block.getY(), block.getZ()));
    }

    public double percent(GameTeam team) {
        int denom = floorPositions.isEmpty() ? original.size() : floorPositions.size();
        if (denom <= 0) {
            return 0.0;
        }
        return counts.getOrDefault(team, 0) * 100.0 / denom;
    }

    public int paintedCount(GameTeam team) {
        return counts.getOrDefault(team, 0);
    }

    public void restorePaintedBlocks() {
        if (world == null) {
            return;
        }
        for (Map.Entry<Pos, GameTeam> entry : ink.entrySet()) {
            BlockData data = original.get(entry.getKey());
            if (data == null) {
                continue;
            }
            Pos pos = entry.getKey();
            world.getBlockAt(pos.x(), pos.y(), pos.z()).setBlockData(data, false);
        }
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
    }

    // ------------------------------------------------------------------
    // Stage reset / rotation
    // ------------------------------------------------------------------

    /**
     * Restores the selected stage from its saved snapshot and rescans the
     * paintable surface. Falls back to ink-only cleanup when no snapshot
     * exists (for example on a stage that has not been saved yet).
     */
    public StageSnapshot.Result resetStage() {
        if (stage == null) {
            restorePaintedBlocks();
            return new StageSnapshot.Result(true, 0,
                    "組み込みアリーナのインクを消去しました（スナップショットはありません）。");
        }
        if (!stages.hasSnapshot(stage)) {
            restorePaintedBlocks();
            return new StageSnapshot.Result(false, 0,
                    "ステージ '" + stage.name() + "' のスナップショットがありません。"
                            + "インクのみ消去しました。/splatoon stage save で保存できます。");
        }
        StageSnapshot.Result result = stages.restoreSnapshot(stage);
        if (!result.ok()) {
            restorePaintedBlocks();
            return result;
        }
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
        original.clear();
        floorPositions.clear();
        topSurface.clear();
        int detectedFloor = scanPaintableSurface(stage);
        if (stage.floorY() == null && detectedFloor != Integer.MIN_VALUE) {
            floorY = detectedFloor;
        }
        return result;
    }

    /**
     * Called by GameManager after every match. Resets the stage and, when
     * rotation is enabled, selects and loads the next registered stage so the
     * next queue starts on a different map.
     */
    public void onMatchFinished() {
        if (stage == null) {
            restorePaintedBlocks();
            return;
        }
        boolean rotate = settings.stageRotate && stages.stages().size() > 1;
        if (rotate) {
            restoreCurrentStageOnly();
            Stage next = stages.rotateToNext();
            if (next != null) {
                if (!rebuild()) {
                    plugin.getLogger().warning("次のステージ '" + next.name()
                            + "' の読み込みに失敗しました。現在のステージ設定を確認してください。");
                } else {
                    plugin.getLogger().info("ステージをローテーションしました: " + next.name());
                }
                return;
            }
        }
        StageSnapshot.Result result = resetStage();
        if (!result.ok()) {
            plugin.getLogger().warning(result.message());
        }
    }

    /** Restores the snapshot of the current stage without a second paint scan. */
    private void restoreCurrentStageOnly() {
        if (stage == null) {
            restorePaintedBlocks();
            return;
        }
        if (stages.hasSnapshot(stage)) {
            StageSnapshot.Result result = stages.restoreSnapshot(stage);
            if (!result.ok()) {
                restorePaintedBlocks();
            }
        } else {
            restorePaintedBlocks();
        }
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
    }

    public boolean contains(Location location) {
        if (!isBuilt() || location == null || location.getWorld() == null) {
            return false;
        }
        if (!location.getWorld().equals(world)) {
            return false;
        }
        if (stage != null && region != null) {
            return region.contains(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
        return location.getX() >= minX - 1 && location.getX() <= maxX + 2
                && location.getZ() >= minZ - 1 && location.getZ() <= maxZ + 2
                && location.getY() >= floorY - 1 && location.getY() <= floorY + settings.clearHeight;
    }

    public void clearInkMap() {
        ink.clear();
        counts.put(GameTeam.ORANGE, 0);
        counts.put(GameTeam.BLUE, 0);
        counts.put(GameTeam.GREEN, 0);
        greenSpawns = new Location[0];
    }

    public int minX() {
        return minX;
    }

    public int maxX() {
        return maxX;
    }

    public int minZ() {
        return minZ;
    }

    public int maxZ() {
        return maxZ;
    }

    public int minY() {
        return minY;
    }

    public int maxY() {
        return maxY;
    }

    private static long colKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Checks whether a specific block coordinate is currently registered as paintable in this arena. */
    public boolean isBlockPaintable(int x, int y, int z) {
        return original.containsKey(new Pos(x, y, z));
    }

    /** Re-evaluates a single block's paintability immediately after a Paint Wand click (no full rescan). */
    public void syncWandBlock(Stage editedStage, int x, int y, int z) {
        if (!isBuilt() || stage == null || editedStage == null
                || !stage.name().equals(editedStage.name()) || world == null || region == null) {
            return;
        }
        Pos pos = new Pos(x, y, z);
        long ck = colKey(x, z);
        boolean shouldPaint = false;
        if (region.contains(x, y, z)) {
            Block block = world.getBlockAt(x, y, z);
            Material type = block.getType();
            if (isWandSelectable(type) && !isNeverPaintable(type) && !editedStage.isUnpaintableBlock(x, y, z)) {
                if (editedStage.onlySelectedPaintable()) {
                    shouldPaint = editedStage.isPaintableBlock(x, y, z);
                } else if (editedStage.isPaintableBlock(x, y, z)) {
                    shouldPaint = true;
                } else if (!block.getRelative(0, 1, 0).getType().isSolid()
                        && isPaintable(type, settings.stagePaintableMaterials)) {
                    shouldPaint = true;
                }
            }
        }
        if (shouldPaint) {
            Block block = world.getBlockAt(x, y, z);
            original.putIfAbsent(pos, block.getBlockData());
            Pos prev = topSurface.get(ck);
            if (prev == null || y >= prev.y()) {
                topSurface.put(ck, pos);
            }
        } else {
            BlockData old = original.remove(pos);
            GameTeam prevInk = ink.remove(pos);
            if (prevInk != null) {
                counts.merge(prevInk, -1, Integer::sum);
                if (old != null) {
                    world.getBlockAt(x, y, z).setBlockData(old, false);
                }
            }
            if (pos.equals(topSurface.get(ck))) {
                topSurface.remove(ck);
            }
        }
    }

    /**
     * Fast O(1) column state for tactical map rendering:
     * 0 = wall/non-paintable, 1 = unpainted floor, 2 = ORANGE ink, 3 = BLUE ink.
     */
    public byte mapCell(int x, int z) {
        Pos pos = topSurface.get(colKey(x, z));
        if (pos == null) {
            return 0;
        }
        GameTeam team = ink.get(pos);
        if (team == GameTeam.ORANGE) {
            return 2;
        }
        if (team == GameTeam.BLUE) {
            return 3;
        }
        return 1;
    }

    /** Resolves a safe standing location inside the arena near {@code target} for Super Jump landing. */
    public Location safeLandingLocation(Location target) {
        if (!isBuilt() || target == null || world == null) {
            return target;
        }
        int cx = Math.max(minX, Math.min(maxX, target.getBlockX()));
        int cz = Math.max(minZ, Math.min(maxZ, target.getBlockZ()));
        int baseY = target.getBlockY();
        for (int dy = 0; dy <= 4; dy++) {
            int[] offsets = dy == 0 ? new int[]{0} : new int[]{dy, -dy};
            for (int off : offsets) {
                int y = baseY + off;
                if (y < minY || y > maxY + 2) {
                    continue;
                }
                if (world.getBlockAt(cx, y - 1, cz).getType().isSolid()
                        && !world.getBlockAt(cx, y, cz).getType().isSolid()
                        && !world.getBlockAt(cx, y + 1, cz).getType().isSolid()) {
                    return new Location(world, cx + 0.5, y, cz + 0.5, target.getYaw(), target.getPitch());
                }
            }
        }
        Pos surface = topSurface.get(colKey(cx, cz));
        int fallbackY = surface != null ? surface.y() + 1 : floorY + 1;
        return new Location(world, cx + 0.5, fallbackY, cz + 0.5, target.getYaw(), target.getPitch());
    }

    /** Maximum clear Y above a column so parabolic Super Jumps never clip into indoor ceilings. */
    public double clearCeilingY(int x, int z, double startY, double desiredTopY) {
        if (world == null) {
            return desiredTopY;
        }
        int yStart = Math.max(floorY + 2, (int) Math.floor(startY) + 2);
        int yEnd = Math.min(world.getMaxHeight() - 2, (int) Math.ceil(desiredTopY) + 2);
        for (int y = yStart; y <= yEnd; y++) {
            if (world.getBlockAt(x, y, z).getType().isSolid()) {
                return Math.max(startY + 1.0, y - 2.2);
            }
        }
        return desiredTopY;
    }
}
