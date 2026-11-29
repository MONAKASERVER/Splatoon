package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;

/**
 * All 6 Splatoon 3 battle rules supported by the plugin:
 * Turf War + Splat Zones, Tower Control, Rainmaker, Clam Blitz, and Tricolor Turf War.
 */
public enum RuleType {

    TURF_WAR("turf_war", "ナワバリバトル", 180, false, false,
            NamedTextColor.GREEN, "3分間でステージをより多く塗ったチームが勝利！"),

    SPLAT_ZONES("splat_zones", "ガチエリア", 300, true, false,
            NamedTextColor.GOLD, "中央エリアを確保し続けてカウント0（ノックアウト）を目指す！"),

    TOWER_CONTROL("tower_control", "ガチヤグラ", 300, true, false,
            NamedTextColor.AQUA, "移動するヤグラに乗り、カンモンを突破して敵ゴールへ運ぶ！"),

    RAINMAKER("rainmaker", "ガチホコバトル", 300, true, false,
            NamedTextColor.YELLOW, "ガチホコバリアを割り、ホコを敵ゴール台まで運ぶ！"),

    CLAM_BLITZ("clam_blitz", "ガチアサリ", 300, true, false,
            NamedTextColor.LIGHT_PURPLE, "アサリを8個集めてガチアサリを作り、敵ゴールを破壊して得点！"),

    TRICOLOR("tricolor", "トリカラバトル", 180, false, true,
            NamedTextColor.RED, "攻撃A(2) vs 守備(4) vs 攻撃B(2)の3チーム戦＆スーパーシグナル！");

    private final String id;
    private final String displayName;
    private final int durationSeconds;
    private final boolean anarchyObjective;
    private final boolean tricolor;
    private final NamedTextColor color;
    private final String description;

    RuleType(String id, String displayName, int durationSeconds, boolean anarchyObjective,
             boolean tricolor, NamedTextColor color, String description) {
        this.id = id;
        this.displayName = displayName;
        this.durationSeconds = durationSeconds;
        this.anarchyObjective = anarchyObjective;
        this.tricolor = tricolor;
        this.color = color;
        this.description = description;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int durationSeconds() { return durationSeconds; }
    public boolean isAnarchyObjective() { return anarchyObjective; }
    public boolean isTricolor() { return tricolor; }
    public NamedTextColor color() { return color; }
    public String description() { return description; }

    public RuleType next() {
        RuleType[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static RuleType byName(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String k = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (k) {
            case "turf", "turf_war", "nawabari", "ナワバリ", "ナワバリバトル" -> TURF_WAR;
            case "zones", "zone", "splat_zones", "area", "エリア", "ガチエリア" -> SPLAT_ZONES;
            case "tower", "tower_control", "yagura", "ヤグラ", "ガチヤグラ" -> TOWER_CONTROL;
            case "rainmaker", "hoko", "ホコ", "ガチホコ", "ガチホコバトル" -> RAINMAKER;
            case "clam", "clams", "clam_blitz", "asari", "アサリ", "ガチアサリ" -> CLAM_BLITZ;
            case "tricolor", "tri", "トリカラ", "トリカラバトル" -> TRICOLOR;
            default -> {
                for (RuleType r : values()) {
                    if (r.id.equalsIgnoreCase(k) || r.name().equalsIgnoreCase(k)) {
                        yield r;
                    }
                }
                yield null;
            }
        };
    }
}
