package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

/**
 * All 19 Splatoon 3 special weapons, each mapped 1:1 to its 3D model (sp_*).
 */
public enum SpecialType {

    TRIZOOKA("trizooka", "sp_trizooka", "ウルトラショット",
            "高威力の巨大なインク弾を3発連続で発射する。",
            NamedTextColor.RED),

    BIG_BUBBLER("big_bubbler", "sp_big_bubbler", "グレートバリア",
            "大型ドームバリアを展開し、範囲内の味方を守る。",
            NamedTextColor.AQUA),

    ZIPCASTER("zipcaster", "sp_zipcaster", "ショクワンダー",
            "視線先へ高速ワイヤー移動し、着地点を大きく塗る。",
            NamedTextColor.LIGHT_PURPLE),

    TENTA_MISSILES("tenta_missiles", "sp_tenta_missiles", "マルチミサイル",
            "敵全員をロックオンして追尾ミサイルを降らせる。",
            NamedTextColor.RED),

    INK_STORM("ink_storm", "sp_ink_storm", "アメフラシ",
            "進行する雨雲を発生させ、広範囲にインクの雨を降らせる。",
            NamedTextColor.BLUE),

    BOOYAH_BOMB("booyah_bomb", "sp_booyah_bomb", "ナイスダマ",
            "上空へ浮上して巨大なエネルギー弾を投下し大爆発させる。",
            NamedTextColor.GOLD),

    WAVE_BREAKER("wave_breaker", "sp_wave_breaker", "ホップソナー",
            "3回の衝撃波リングを放ち、敵にダメージとマーキングを与える。",
            NamedTextColor.YELLOW),

    INK_VAC("ink_vac", "sp_ink_vac", "キューインキ",
            "周囲を塗り替えつつ巨大な収束インク弾を前方へ放つ。",
            NamedTextColor.DARK_AQUA),

    KILLER_WAIL_51("killer_wail_51", "sp_killer_wail_51", "メガホンレーザー5.1ch",
            "敵を狙い撃つ6本の高出力レーザービームを放つ。",
            NamedTextColor.LIGHT_PURPLE),

    INKJET("inkjet", "sp_inkjet", "ジェットパック",
            "空中に浮上しながら高威力ランチャー弾を連射する。",
            NamedTextColor.GOLD),

    ULTRA_STAMP("ultra_stamp", "sp_ultra_stamp", "ウルトラハンコ",
            "巨大なハンコで前方を連続なぎ払いし、敵を吹き飛ばす。",
            NamedTextColor.GOLD),

    CRAB_TANK("crab_tank", "sp_crab_tank", "カニタンク",
            "重装甲になり連射弾とカノン砲で前方を制圧する。",
            NamedTextColor.RED),

    REEFSLIDER("reefslider", "sp_reefslider", "サメライド",
            "前方へ高速突進して道筋を塗り、終点で大爆発する。",
            NamedTextColor.AQUA),

    TRIPLE_INKSTRIKE("triple_inkstrike", "sp_triple_inkstrike", "トリプルトルネード",
            "3連続の巨大な竜巻インク柱を発生させる。",
            NamedTextColor.BLUE),

    TACTICOOLER("tacticooler", "sp_tacticooler", "エナジースタンド",
            "味方全員の移動速度・インク回復・防御力を強化する。",
            NamedTextColor.GREEN),

    SUPER_CHUMP("super_chump", "sp_super_chump", "デコイチラシ",
            "周囲に多数のデコイを散布し、時間差で一斉爆発させる。",
            NamedTextColor.YELLOW),

    SPLATTERCOLOR_SCREEN("splattercolor_screen", "sp_splattercolor_screen", "スミナガシート",
            "前進する巨大なインク幕を展開し、敵の視界を奪いつつ塗る。",
            NamedTextColor.DARK_PURPLE),

    TRIPLE_SPLASHDOWN("triple_splashdown", "sp_triple_splashdown", "ウルトラチャクチ",
            "跳躍して3連の超広範囲インク着地爆発を起こす。",
            NamedTextColor.GREEN),

    KRAKEN_ROYALE("kraken_royale", "sp_kraken_royale", "テイオウイカ",
            "一時的に無敵化して高速突進し、敵を蹴散らしながら塗る。",
            NamedTextColor.DARK_RED);

    private final String id;
    private final String modelId;
    private final String displayName;
    private final String description;
    private final NamedTextColor color;

    SpecialType(String id, String modelId, String displayName, String description, NamedTextColor color) {
        this.id = id;
        this.modelId = modelId;
        this.displayName = displayName;
        this.description = description;
        this.color = color;
    }

    public String id() { return id; }
    public String modelId() { return modelId; }
    public String displayName() { return displayName; }
    public String description() { return description; }
    public Material icon() { return Material.STICK; }
    public NamedTextColor color() { return color; }

    public static SpecialType byId(String id) {
        if (id == null) {
            return null;
        }
        for (SpecialType sp : values()) {
            if (sp.id.equalsIgnoreCase(id) || sp.modelId.equalsIgnoreCase(id)) {
                return sp;
            }
        }
        return null;
    }
}
