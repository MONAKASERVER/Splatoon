package jp.splatoon;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.util.concurrent.ThreadLocalRandom;

/**
 * All 12 Splatoon 3 ink colors used across Regular Battle, Anarchy Battle,
 * Color Lock, and Splatfest palettes. Each color has dedicated full-block,
 * carpet, and Java/Bedrock resource-pack textured slab & stairs mappings.
 */
public enum InkColor {

    YELLOW("yellow", "イエロー", 0xF3D818, NamedTextColor.YELLOW, BossBar.Color.YELLOW, DyeColor.YELLOW,
            Material.YELLOW_CONCRETE, Material.YELLOW_TERRACOTTA,
            Material.SMOOTH_SANDSTONE_SLAB, Material.SMOOTH_SANDSTONE_STAIRS, Material.YELLOW_CARPET),

    BLUE("blue", "ブルー", 0x2648F0, NamedTextColor.BLUE, BossBar.Color.BLUE, DyeColor.BLUE,
            Material.BLUE_CONCRETE, Material.BLUE_TERRACOTTA,
            Material.WAXED_CUT_COPPER_SLAB, Material.WAXED_CUT_COPPER_STAIRS, Material.BLUE_CARPET),

    ORANGE("orange", "オレンジ", 0xF47818, NamedTextColor.GOLD, BossBar.Color.YELLOW, DyeColor.ORANGE,
            Material.ORANGE_CONCRETE, Material.ORANGE_TERRACOTTA,
            Material.SMOOTH_RED_SANDSTONE_SLAB, Material.SMOOTH_RED_SANDSTONE_STAIRS, Material.ORANGE_CARPET),

    SKY_BLUE("sky_blue", "ライトブルー", 0x2AA8F4, NamedTextColor.AQUA, BossBar.Color.BLUE, DyeColor.LIGHT_BLUE,
            Material.LIGHT_BLUE_CONCRETE, Material.LIGHT_BLUE_TERRACOTTA,
            Material.WAXED_WEATHERED_CUT_COPPER_SLAB, Material.WAXED_WEATHERED_CUT_COPPER_STAIRS, Material.LIGHT_BLUE_CARPET),

    PINK("pink", "ピンク", 0xF64282, NamedTextColor.LIGHT_PURPLE, BossBar.Color.PINK, DyeColor.PINK,
            Material.PINK_CONCRETE, Material.PINK_TERRACOTTA,
            Material.PURPUR_SLAB, Material.PURPUR_STAIRS, Material.PINK_CARPET),

    MAGENTA("magenta", "マゼンタ", 0xD822A8, NamedTextColor.DARK_PURPLE, BossBar.Color.PINK, DyeColor.MAGENTA,
            Material.MAGENTA_CONCRETE, Material.MAGENTA_TERRACOTTA,
            Material.END_STONE_BRICK_SLAB, Material.END_STONE_BRICK_STAIRS, Material.MAGENTA_CARPET),

    PURPLE("purple", "パープル", 0x8E20EA, NamedTextColor.DARK_PURPLE, BossBar.Color.PURPLE, DyeColor.PURPLE,
            Material.PURPLE_CONCRETE, Material.PURPLE_TERRACOTTA,
            Material.RED_NETHER_BRICK_SLAB, Material.RED_NETHER_BRICK_STAIRS, Material.PURPLE_CARPET),

    LIME("lime", "ライムグリーン", 0x9CE81A, NamedTextColor.GREEN, BossBar.Color.GREEN, DyeColor.LIME,
            Material.LIME_CONCRETE, Material.LIME_TERRACOTTA,
            Material.WAXED_EXPOSED_CUT_COPPER_SLAB, Material.WAXED_EXPOSED_CUT_COPPER_STAIRS, Material.LIME_CARPET),

    GREEN("green", "グリーン", 0x24C244, NamedTextColor.DARK_GREEN, BossBar.Color.GREEN, DyeColor.GREEN,
            Material.GREEN_CONCRETE, Material.GREEN_TERRACOTTA,
            Material.MOSSY_STONE_BRICK_SLAB, Material.MOSSY_STONE_BRICK_STAIRS, Material.GREEN_CARPET),

    TURQUOISE("turquoise", "ターコイズ", 0x12C6C6, NamedTextColor.DARK_AQUA, BossBar.Color.BLUE, DyeColor.CYAN,
            Material.CYAN_CONCRETE, Material.CYAN_TERRACOTTA,
            Material.WAXED_OXIDIZED_CUT_COPPER_SLAB, Material.WAXED_OXIDIZED_CUT_COPPER_STAIRS, Material.CYAN_CARPET),

    RED("red", "レッド", 0xE82838, NamedTextColor.RED, BossBar.Color.RED, DyeColor.RED,
            Material.RED_CONCRETE, Material.RED_TERRACOTTA,
            Material.POLISHED_GRANITE_SLAB, Material.POLISHED_GRANITE_STAIRS, Material.RED_CARPET),

    WHITE("white", "ホワイト", 0xF4F6FA, NamedTextColor.WHITE, BossBar.Color.WHITE, DyeColor.WHITE,
            Material.WHITE_CONCRETE, Material.SNOW_BLOCK,
            Material.POLISHED_DIORITE_SLAB, Material.POLISHED_DIORITE_STAIRS, Material.WHITE_CARPET);

    private final String id;
    private final String displayName;
    private final int rgb;
    private final NamedTextColor namedTextColor;
    private final TextColor rgbTextColor;
    private final BossBar.Color bossBarColor;
    private final Color bukkitColor;
    private final java.awt.Color awtColor;
    private final DyeColor dyeColor;
    private final Material primaryMaterial;
    private final Material secondaryMaterial;
    private final Material inkSlab;
    private final Material inkStairs;
    private final Material inkCarpet;

    InkColor(String id, String displayName, int rgb, NamedTextColor namedTextColor,
             BossBar.Color bossBarColor, DyeColor dyeColor,
             Material primary, Material secondary,
             Material inkSlab, Material inkStairs, Material inkCarpet) {
        this.id = id;
        this.displayName = displayName;
        this.rgb = rgb;
        this.namedTextColor = namedTextColor;
        this.rgbTextColor = TextColor.color(rgb);
        this.bossBarColor = bossBarColor;
        this.bukkitColor = Color.fromRGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
        this.awtColor = new java.awt.Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
        this.dyeColor = dyeColor;
        this.primaryMaterial = primary;
        this.secondaryMaterial = secondary;
        this.inkSlab = inkSlab;
        this.inkStairs = inkStairs;
        this.inkCarpet = inkCarpet;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int rgb() { return rgb; }
    public NamedTextColor namedTextColor() { return namedTextColor; }
    public TextColor rgbTextColor() { return rgbTextColor; }
    public BossBar.Color bossBarColor() { return bossBarColor; }
    public Color bukkitColor() { return bukkitColor; }
    public java.awt.Color awtColor() { return awtColor; }
    public DyeColor dyeColor() { return dyeColor; }
    public Material inkSlab() { return inkSlab; }
    public Material inkStairs() { return inkStairs; }
    public Material inkCarpet() { return inkCarpet; }

    public Component colored(String text) {
        return Component.text(text, rgbTextColor);
    }

    public static InkColor byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(java.util.Locale.ROOT);
        for (InkColor c : values()) {
            if (c.id.equalsIgnoreCase(norm)
                    || c.name().equalsIgnoreCase(norm)
                    || c.displayName.equalsIgnoreCase(norm)) {
                return c;
            }
        }
        return switch (norm) {
            case "sky", "lightblue", "light_blue", "aqua", "水色" -> SKY_BLUE;
            case "limegreen", "lime_green", "ライム", "黄緑" -> LIME;
            case "cyan", "シアン" -> TURQUOISE;
            case "紫" -> PURPLE;
            case "黄", "黄色" -> YELLOW;
            case "青" -> BLUE;
            case "赤" -> RED;
            case "白" -> WHITE;
            case "緑" -> GREEN;
            default -> null;
        };
    }

    public BlockData inkBlock() {
        return (ThreadLocalRandom.current().nextInt(100) < 84 ? primaryMaterial : secondaryMaterial).createBlockData();
    }

    public BlockData inkBlockFor(BlockData original) {
        if (original instanceof org.bukkit.block.data.type.Slab origSlab) {
            org.bukkit.block.data.type.Slab painted =
                    (org.bukkit.block.data.type.Slab) inkSlab.createBlockData();
            painted.setType(origSlab.getType());
            painted.setWaterlogged(origSlab.isWaterlogged());
            return painted;
        }
        if (original instanceof org.bukkit.block.data.type.Stairs origStairs) {
            org.bukkit.block.data.type.Stairs painted =
                    (org.bukkit.block.data.type.Stairs) inkStairs.createBlockData();
            painted.setFacing(origStairs.getFacing());
            painted.setHalf(origStairs.getHalf());
            painted.setShape(origStairs.getShape());
            painted.setWaterlogged(origStairs.isWaterlogged());
            return painted;
        }
        if (original != null && original.getMaterial().name().endsWith("_CARPET")) {
            return inkCarpet.createBlockData();
        }
        return inkBlock();
    }
}
