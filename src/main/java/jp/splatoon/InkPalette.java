package jp.splatoon;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * All official Splatoon 3 Regular / Anarchy Battle ink color pairings
 * (plus classic and Splatfest special pairings).
 */
public enum InkPalette {

    YELLOW_BLUE("yellow_blue", "イエロー × ブルー", InkColor.YELLOW, InkColor.BLUE),
    ORANGE_BLUE("orange_blue", "オレンジ × ブルー", InkColor.ORANGE, InkColor.BLUE),
    ORANGE_SKY("orange_sky", "オレンジ × ライトブルー", InkColor.ORANGE, InkColor.SKY_BLUE),
    ORANGE_LIME("orange_lime", "オレンジ × ライムグリーン", InkColor.ORANGE, InkColor.LIME),
    PINK_GREEN("pink_green", "ピンク × グリーン", InkColor.PINK, InkColor.GREEN),
    PINK_LIME("pink_lime", "ピンク × ライムグリーン", InkColor.PINK, InkColor.LIME),
    PINK_TURQUOISE("pink_turquoise", "ピンク × ターコイズ", InkColor.PINK, InkColor.TURQUOISE),
    PINK_SKY("pink_sky", "ピンク × ライトブルー", InkColor.PINK, InkColor.SKY_BLUE),
    PURPLE_LIME("purple_lime", "パープル × ライムグリーン", InkColor.PURPLE, InkColor.LIME),
    PURPLE_YELLOW("purple_yellow", "パープル × イエロー", InkColor.PURPLE, InkColor.YELLOW),
    TURQUOISE_ORANGE("turquoise_orange", "ターコイズ × オレンジ", InkColor.TURQUOISE, InkColor.ORANGE),
    MAGENTA_TURQUOISE("magenta_turquoise", "マゼンタ × ターコイズ", InkColor.MAGENTA, InkColor.TURQUOISE),
    GREEN_BLUE("green_blue", "グリーン × ブルー", InkColor.GREEN, InkColor.BLUE),
    RED_SKY("red_sky", "レッド × ライトブルー", InkColor.RED, InkColor.SKY_BLUE),
    WHITE_PURPLE("white_purple", "ホワイト × パープル", InkColor.WHITE, InkColor.PURPLE);

    public static final InkPalette DEFAULT = YELLOW_BLUE;

    private final String id;
    private final String displayName;
    private final InkColor alpha;
    private final InkColor bravo;

    InkPalette(String id, String displayName, InkColor alpha, InkColor bravo) {
        this.id = id;
        this.displayName = displayName;
        this.alpha = alpha;
        this.bravo = bravo;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public InkColor alpha() { return alpha; }
    public InkColor bravo() { return bravo; }

    public static InkPalette random() {
        InkPalette[] all = values();
        return all[ThreadLocalRandom.current().nextInt(all.length)];
    }

    public static InkPalette byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (InkPalette p : values()) {
            if (p.id.equalsIgnoreCase(norm) || p.name().equalsIgnoreCase(norm)) {
                return p;
            }
        }
        return null;
    }
}
