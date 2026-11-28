package jp.splatoon;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persists registered stages in {@code stages.yml} and resolves their
 * WorldGuard regions.
 */
public final class StageManager {

    public static final String GLOBAL_REGION = ProtectedRegion.GLOBAL_REGION;

    private final SplatoonPlugin plugin;
    private final File file;
    private final Map<String, Stage> stages = new LinkedHashMap<>();
    private String selectedName;

    public StageManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stages.yml");
        load();
    }

    public void load() {
        stages.clear();
        selectedName = null;
        if (!file.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        selectedName = config.getString("selected", null);
        ConfigurationSection root = config.getConfigurationSection("stages");
        if (root != null) {
            for (String name : root.getKeys(false)) {
                ConfigurationSection section = root.getConfigurationSection(name);
                if (section == null) {
                    continue;
                }
                Stage stage = Stage.load(name, section);
                if (stage.worldName().isBlank() || stage.regionId().isBlank()) {
                    plugin.getLogger().warning("ステージ '" + name + "' の設定が不完全なため読み飛ばしました。");
                    continue;
                }
                stages.put(name, stage);
            }
        }
        if (selectedName != null && !stages.containsKey(selectedName)) {
            selectedName = null;
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("selected", selectedName);
        for (Stage stage : stages.values()) {
            stage.save(config.createSection("stages." + stage.name()));
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                plugin.getLogger().warning("プラグインフォルダを作成できませんでした: " + parent);
            }
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("stages.yml の保存に失敗しました: " + ex.getMessage());
        }
    }

    public Map<String, Stage> stages() {
        return Collections.unmodifiableMap(stages);
    }

    public Stage selected() {
        return selectedName == null ? null : stages.get(selectedName);
    }

    public String selectedName() {
        return selectedName;
    }

    public boolean has(String name) {
        return name != null && stages.containsKey(name);
    }

    public Stage get(String name) {
        return name == null ? null : stages.get(name);
    }

    public void add(Stage stage) {
        stages.put(stage.name(), stage);
        save();
    }

    public boolean remove(String name) {
        Stage removed = stages.remove(name);
        if (removed == null) {
            return false;
        }
        if (name.equalsIgnoreCase(selectedName)) {
            selectedName = null;
        }
        deleteSnapshot(removed);
        save();
        return true;
    }

    public void select(String name) {
        selectedName = name;
        save();
    }

    // ------------------------------------------------------------------
    // Snapshots (stage save / reset)
    // ------------------------------------------------------------------

    public File snapshotFile(Stage stage) {
        return new File(new File(plugin.getDataFolder(), "snapshots"), stage.name() + ".snap.gz");
    }

    public boolean hasSnapshot(Stage stage) {
        return stage != null && snapshotFile(stage).isFile();
    }

    /** Human-readable snapshot state for commands and the admin GUI. */
    public String snapshotInfo(Stage stage) {
        if (stage == null) {
            return "なし";
        }
        File file = snapshotFile(stage);
        if (!file.isFile()) {
            return "なし";
        }
        String time = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(file.lastModified()));
        return "あり (" + time + ")";
    }

    public StageSnapshot.Result saveSnapshot(Stage stage) {
        if (stage == null) {
            return new StageSnapshot.Result(false, 0, "ステージが選択されていません。");
        }
        World world = Bukkit.getWorld(stage.worldName());
        ProtectedRegion region = region(stage);
        if (world == null || region == null) {
            return new StageSnapshot.Result(false, 0,
                    "ステージのワールドまたは WorldGuard リージョンが見つかりません。");
        }
        StageSnapshot.Result result = StageSnapshot.save(world, region,
                snapshotFile(stage), plugin.settings().stageSnapshotMaxBlocks);
        if (result.ok()) {
            plugin.getLogger().info("ステージ '" + stage.name() + "' のスナップショットを保存しました ("
                    + result.blocks() + " ブロック)。");
        }
        return result;
    }

    public StageSnapshot.Result restoreSnapshot(Stage stage) {
        if (stage == null) {
            return new StageSnapshot.Result(false, 0, "ステージが選択されていません。");
        }
        World world = Bukkit.getWorld(stage.worldName());
        ProtectedRegion region = region(stage);
        if (world == null || region == null) {
            return new StageSnapshot.Result(false, 0,
                    "ステージのワールドまたは WorldGuard リージョンが見つかりません。");
        }
        StageSnapshot.Result result = StageSnapshot.restore(world, region, snapshotFile(stage));
        if (result.ok()) {
            plugin.getLogger().info("ステージ '" + stage.name() + "' をスナップショットから復元しました ("
                    + result.blocks() + " ブロック)。");
        }
        return result;
    }

    private void deleteSnapshot(Stage stage) {
        File file = snapshotFile(stage);
        if (file.isFile() && !file.delete()) {
            plugin.getLogger().warning("ステージ '" + stage.name() + "' のスナップショットを削除できませんでした: "
                    + file);
        }
    }

    // ------------------------------------------------------------------
    // Rotation
    // ------------------------------------------------------------------

    public List<Stage> ordered() {
        return new ArrayList<>(stages.values());
    }

    /** The stage after the selected one, wrapping around. Null when none are registered. */
    public Stage nextStage() {
        List<Stage> list = ordered();
        if (list.isEmpty()) {
            return null;
        }
        int index = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name().equals(selectedName)) {
                index = i;
                break;
            }
        }
        if (selectedName == null) {
            return list.getFirst();
        }
        return list.get((index + 1) % list.size());
    }

    /** Selects and persists the next stage. Returns null when there is nothing to rotate to. */
    public Stage rotateToNext() {
        if (stages.size() <= 1) {
            return null;
        }
        Stage next = nextStage();
        if (next != null) {
            select(next.name());
        }
        return next;
    }

    public static boolean isValidName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,32}");
    }

    public RegionManager regionManager(World world) {
        if (world == null) {
            return null;
        }
        try {
            return WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .get(BukkitAdapter.adapt(world));
        } catch (Throwable ex) {
            plugin.getLogger().warning("WorldGuard のリージョン情報を取得できませんでした: " + ex.getMessage());
            return null;
        }
    }

    public ProtectedRegion region(World world, String regionId) {
        if (regionId == null || regionId.isBlank() || GLOBAL_REGION.equals(regionId)) {
            return null;
        }
        RegionManager manager = regionManager(world);
        return manager == null ? null : manager.getRegion(regionId);
    }

    public ProtectedRegion region(Stage stage) {
        if (stage == null) {
            return null;
        }
        World world = Bukkit.getWorld(stage.worldName());
        return region(world, stage.regionId());
    }

    /** Human-readable bounds for /splatoon stage info. */
    public static String describeBounds(ProtectedRegion region) {
        if (region == null) {
            return "不明";
        }
        return String.format(Locale.ROOT, "x %d..%d / y %d..%d / z %d..%d",
                region.getMinimumPoint().x(), region.getMaximumPoint().x(),
                region.getMinimumPoint().y(), region.getMaximumPoint().y(),
                region.getMinimumPoint().z(), region.getMaximumPoint().z());
    }
}
