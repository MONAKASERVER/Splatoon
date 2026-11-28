package jp.splatoon;

import org.bukkit.Material;

/**
 * All 14 Splatoon 3 sub weapons, each mapped 1:1 to its 3D model (sub_*).
 */
public enum SubWeapon {

    SPLAT_BOMB("splat_bomb", "sub_splat_bomb", "スプラッシュボム",
            "転がって1秒後に爆発する標準ボム。(塗り: 22pt級)",
            Behavior.BOMB, 1.00, 1.00, 1.00, 1.00, 1.00, 1.25, 0.10),

    SUCTION_BOMB("suction_bomb", "sub_suction_bomb", "キューバンボム",
            "壁や床に張り付き2秒後に大爆発するボム。(塗り: 30pt級)",
            Behavior.BOMB, 1.15, 1.15, 1.25, 1.25, 1.20, 0.98, 0.04),

    BURST_BOMB("burst_bomb", "sub_burst_bomb", "クイックボム",
            "着弾と同時に爆発する軽量連投ボム。(塗り: 15pt級)",
            Behavior.BOMB, 0.55, 0.45, 0.55, 0.72, 0.68, 1.50, 0.02),

    CURLING_BOMB("curling_bomb", "sub_curling_bomb", "カーリングボム",
            "右長押しでため可能！ため無し=長距離小爆風 / ため=短距離大爆風。(塗り: 約27pt級)",
            Behavior.ROLL, 1.05, 1.00, 0.90, 1.10, 0.95, 1.05, 0.00),

    AUTOBOMB("autobomb", "sub_autobomb", "ロボットボム",
            "着弾後に近くの敵を追尾歩行して爆発するボム。(塗り: 15pt級)",
            Behavior.SEEK, 1.00, 1.05, 1.00, 0.72, 0.95, 1.15, 0.16),

    INK_MINE("ink_mine", "sub_ink_mine", "トラップ",
            "足元に最大2個設置。敵接近で起爆＆マーキング。(設置0.5pt / 起爆18pt級)",
            Behavior.MINE, 0.75, 0.75, 0.70, 0.88, 1.05, 0.0, 0.0),

    SPRINKLER("sprinkler", "sub_sprinkler", "スプリンクラー",
            "勢い強→中→弱の3段階で周囲へインク散布し続ける。(設置4pt / 最大約47pt級)",
            Behavior.SPRINKLER, 0.90, 0.95, 0.35, 1.25, 0.85, 1.10, 0.12),

    SPLASH_WALL("splash_wall", "sub_splash_wall", "スプラッシュシールド",
            "前方に縦のインクカーテンを展開し敵の攻撃を遮断。(床直線1pt級)",
            Behavior.WALL, 1.00, 1.10, 0.40, 0.25, 0.90, 0.85, 0.05),

    POINT_SENSOR("point_sensor", "sub_point_sensor", "ポイントセンサー",
            "着弾周囲の敵を発光マーキングして位置共有。(塗り: 0pt)",
            Behavior.SENSOR, 0.65, 0.65, 0.00, 0.00, 1.45, 1.55, 0.06),

    TOXIC_MIST("toxic_mist", "sub_toxic_mist", "ポイズンミスト",
            "霧エリアを発生させ敵の移動減速＆インク減少。(塗り: 0pt)",
            Behavior.MIST, 0.80, 0.85, 0.00, 0.00, 1.30, 1.35, 0.08),

    SQUID_BEAKON("squid_beakon", "sub_squid_beakon", "ジャンプビーコン",
            "最大3個設置。戦況マップから味方がスーパージャンプ可能。(3個で1pt級)",
            Behavior.BEAKON, 0.95, 1.20, 0.00, 0.15, 1.00, 0.0, 0.0),

    FIZZY_BOMB("fizzy_bomb", "sub_fizzy_bomb", "タンサンボム",
            "右長押し＆移動シェイクで0/1/2段ため！1〜3連爆発。(15pt / 25pt / 約36pt級)",
            Behavior.FIZZY, 0.95, 0.95, 0.65, 0.95, 0.95, 1.35, 0.08),

    TORPEDO("torpedo", "sub_torpedo", "トーピード",
            "未変形=即爆発15pt / 空中ロックオン変形=急降下＋8飛沫で約38pt級！",
            Behavior.TORPEDO, 1.00, 1.00, 0.85, 1.15, 1.10, 1.20, 0.14),

    ANGLE_SHOOTER("angle_shooter", "sub_angle_shooter", "ラインマーカー",
            "超高速レーザーが壁反射し着弾点小塗り＆マーキングライン残存。(塗り: 5pt級)",
            Behavior.ANGLE, 0.55, 0.40, 0.65, 0.45, 0.65, 0.0, 0.0);

    public enum Behavior {
        BOMB, ROLL, SEEK, MINE, SPRINKLER, WALL, SENSOR, MIST, BEAKON, FIZZY, TORPEDO, ANGLE
    }

    private final String id;
    private final String modelId;
    private final String displayName;
    private final String description;
    private final Behavior behavior;
    private final double inkCostMultiplier;
    private final double cooldownMultiplier;
    private final double damageMultiplier;
    private final double paintMultiplier;
    private final double radiusMultiplier;
    private final double velocity;
    private final double arc;

    SubWeapon(String id, String modelId, String displayName, String description, Behavior behavior,
              double inkCostMultiplier, double cooldownMultiplier, double damageMultiplier,
              double paintMultiplier, double radiusMultiplier, double velocity, double arc) {
        this.id = id;
        this.modelId = modelId;
        this.displayName = displayName;
        this.description = description;
        this.behavior = behavior;
        this.inkCostMultiplier = inkCostMultiplier;
        this.cooldownMultiplier = cooldownMultiplier;
        this.damageMultiplier = damageMultiplier;
        this.paintMultiplier = paintMultiplier;
        this.radiusMultiplier = radiusMultiplier;
        this.velocity = velocity;
        this.arc = arc;
    }

    public String id() { return id; }
    public String modelId() { return modelId; }
    public String displayName() { return displayName; }
    public String description() { return description; }
    public Material icon() { return Material.BRUSH; }
    public Behavior behavior() { return behavior; }
    public double inkCostMultiplier() { return inkCostMultiplier; }
    public double cooldownMultiplier() { return cooldownMultiplier; }
    public double damageMultiplier() { return damageMultiplier; }
    public double paintMultiplier() { return paintMultiplier; }
    public double radiusMultiplier() { return radiusMultiplier; }
    public double velocity() { return velocity; }
    public double arc() { return arc; }
    public boolean seek() { return behavior == Behavior.SEEK || behavior == Behavior.TORPEDO; }
    public boolean roll() { return behavior == Behavior.ROLL; }

    public static SubWeapon byId(String id) {
        if (id == null) {
            return null;
        }
        for (SubWeapon sub : values()) {
            if (sub.id.equalsIgnoreCase(id) || sub.modelId.equalsIgnoreCase(id)) {
                return sub;
            }
        }
        return null;
    }
}
