package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Saves and restores every block inside a stage region.
 *
 * <p>The snapshot is a gzip-compressed binary palette: each block position is
 * one integer index into a palette of {@link BlockData} strings. Positions
 * outside a non-cuboid region use {@code -1} and are left untouched when the
 * snapshot is restored. Tile-entity contents (chest inventories, sign text)
 * are not part of a snapshot; stage floors normally do not need them.</p>
 */
public final class StageSnapshot {

    private static final int MAGIC = 0x53504C54; // "SPLT"
    private static final int VERSION = 1;
    private static final String AIR = "minecraft:air";

    private StageSnapshot() {
    }

    public record Result(boolean ok, int blocks, String message) {
    }

    /** Captures the current blocks of {@code region} into {@code file}. */
    public static Result save(World world, ProtectedRegion region, File file, int maxBlocks) {
        if (world == null || region == null) {
            return new Result(false, 0, "ステージのワールドまたはリージョンが見つかりません。");
        }
        if (!region.isPhysicalArea()) {
            return new Result(false, 0, "リージョンが 3D の範囲を持っていません。");
        }
        int minX = region.getMinimumPoint().x();
        int minY = region.getMinimumPoint().y();
        int minZ = region.getMinimumPoint().z();
        int sizeX = region.getMaximumPoint().x() - minX + 1;
        int sizeY = region.getMaximumPoint().y() - minY + 1;
        int sizeZ = region.getMaximumPoint().z() - minZ + 1;
        long volume = (long) sizeX * sizeY * sizeZ;
        if (volume <= 0) {
            return new Result(false, 0, "リージョンの範囲が不正です。");
        }
        if (volume > maxBlocks) {
            return new Result(false, 0, "リージョンが大きすぎて保存できません ("
                    + volume + " ブロック / 上限 " + maxBlocks
                    + ")。stages.snapshot-max-blocks を増やすか範囲を狭くしてください。");
        }

        // Load chunks before touching blocks so the scan is not split by sync loads.
        for (int x = minX; x < minX + sizeX; x += 16) {
            for (int z = minZ; z < minZ + sizeZ; z += 16) {
                world.getChunkAt(x, z);
            }
        }

        Map<String, Integer> paletteIndex = new LinkedHashMap<>();
        List<String> palette = new ArrayList<>();
        paletteIndex.put(AIR, 0);
        palette.add(AIR);
        int[] blocks = new int[(int) volume];
        int count = 0;
        int index = 0;
        int worldMin = world.getMinHeight();
        int worldMax = world.getMaxHeight() - 1;

        for (int y = minY; y < minY + sizeY; y++) {
            for (int z = minZ; z < minZ + sizeZ; z++) {
                for (int x = minX; x < minX + sizeX; x++) {
                    int paletteSlot = -1;
                    if (y >= worldMin && y <= worldMax && region.contains(x, y, z)) {
                        Block block = world.getBlockAt(x, y, z);
                        String data = block.getBlockData().getAsString();
                        Integer existing = paletteIndex.get(data);
                        if (existing == null) {
                            existing = palette.size();
                            paletteIndex.put(data, existing);
                            palette.add(data);
                        }
                        paletteSlot = existing;
                        count++;
                    }
                    blocks[index++] = paletteSlot;
                }
            }
        }

        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return new Result(false, 0, "スナップショットフォルダを作成できませんでした: " + parent);
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(new FileOutputStream(file))))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(minX);
            out.writeInt(minY);
            out.writeInt(minZ);
            out.writeInt(sizeX);
            out.writeInt(sizeY);
            out.writeInt(sizeZ);
            out.writeInt(palette.size());
            for (String data : palette) {
                out.writeUTF(data);
            }
            for (int value : blocks) {
                out.writeInt(value);
            }
        } catch (IOException ex) {
            if (file.exists() && !file.delete()) {
                file.deleteOnExit();
            }
            return new Result(false, 0, "スナップショットの保存に失敗しました: " + ex.getMessage());
        }
        return new Result(true, count, "スナップショットを保存しました (" + count + " ブロック)");
    }

    /** Restores the snapshot into the world, replacing every block inside the region. */
    public static Result restore(World world, ProtectedRegion region, File file) {
        if (world == null) {
            return new Result(false, 0, "ステージのワールドが見つかりません。");
        }
        if (file == null || !file.isFile()) {
            return new Result(false, 0, "スナップショットがありません。先に /splatoon stage save で保存してください。");
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new FileInputStream(file))))) {
            int magic = in.readInt();
            int version = in.readInt();
            if (magic != MAGIC || version != VERSION) {
                return new Result(false, 0, "スナップショットの形式が不正です。");
            }
            int minX = in.readInt();
            int minY = in.readInt();
            int minZ = in.readInt();
            int sizeX = in.readInt();
            int sizeY = in.readInt();
            int sizeZ = in.readInt();

            if (region != null) {
                if (region.getMinimumPoint().x() != minX || region.getMinimumPoint().y() != minY
                        || region.getMinimumPoint().z() != minZ
                        || region.getMaximumPoint().x() != minX + sizeX - 1
                        || region.getMaximumPoint().y() != minY + sizeY - 1
                        || region.getMaximumPoint().z() != minZ + sizeZ - 1) {
                    return new Result(false, 0,
                            "リージョンの範囲が保存時と変わっています。新しい範囲で保存し直してください。");
                }
            }
            if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
                return new Result(false, 0, "スナップショットの範囲が不正です。");
            }

            int paletteSize = in.readInt();
            if (paletteSize <= 0 || paletteSize > 1_000_000) {
                return new Result(false, 0, "スナップショットのパレットが不正です。");
            }
            BlockData[] palette = new BlockData[paletteSize];
            for (int i = 0; i < paletteSize; i++) {
                String raw = in.readUTF();
                try {
                    palette[i] = Bukkit.createBlockData(raw);
                } catch (IllegalArgumentException ex) {
                    return new Result(false, 0, "ブロックデータを復元できません: " + raw);
                }
            }

            for (int x = minX; x < minX + sizeX; x += 16) {
                for (int z = minZ; z < minZ + sizeZ; z += 16) {
                    world.getChunkAt(x, z);
                }
            }

            int worldMin = world.getMinHeight();
            int worldMax = world.getMaxHeight() - 1;
            int count = 0;
            for (int y = minY; y < minY + sizeY; y++) {
                for (int z = minZ; z < minZ + sizeZ; z++) {
                    for (int x = minX; x < minX + sizeX; x++) {
                        int paletteSlot = in.readInt();
                        if (paletteSlot < 0 || paletteSlot >= palette.length) {
                            continue;
                        }
                        if (y < worldMin || y > worldMax) {
                            continue;
                        }
                        if (region != null && !region.contains(x, y, z)) {
                            continue;
                        }
                        world.getBlockAt(x, y, z).setBlockData(palette[paletteSlot], false);
                        count++;
                    }
                }
            }
            return new Result(true, count, "スナップショットを復元しました (" + count + " ブロック)");
        } catch (IOException ex) {
            return new Result(false, 0, "スナップショットの読み込みに失敗しました: " + ex.getMessage());
        }
    }
}
