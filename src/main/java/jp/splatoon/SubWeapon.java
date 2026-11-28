package jp.splatoon;

import org.bukkit.Material;

/**
 * All 14 Splatoon 3 sub weapons, each mapped 1:1 to its 3D model (sub_*).
 */
public enum SubWeapon {

    SPLAT_BOMB("splat_bomb", "sub_splat_bomb", "スプラッシュボム",
            "扱いやすい標準ボム。バランスの良い爆発。",
            Behavior.BOMB, 1.00, 1.00, 1.00, 1.00, 1.00, 1.25, 0.10),

    SUCTION_BOMB("suction_bomb", "sub_suction_bomb", "キューバンボム",
            "張り付いて大爆発する重量級ボム。",
            Behavior.BOMB, 1.15, 1.15, 1.25, 1.20, 1.20, 0.98, 0.04),

    BURST_BOMB("burst_bomb", "sub_burst_bomb", "クイックボム",
            "着弾と同時に爆発する軽くて連投しやすいボム。",
            Behavior.BOMB, 0.55, 0.45, 0.55, 0.65, 0.65, 1.50, 0.02),

    CURLING_BOMB("curling_bomb", "sub_curling_bomb", "カーリングボム",
            "床を塗りながら滑り進んで爆発するボム。",
            Behavior.ROLL, 1.05, 1.00, 0.90, 1.20, 0.95, 1.05, 0.00),

    AUTOBOMB("autobomb", "sub_autobomb", "ロボットボム",
            "近くの敵を自動で追尾して爆発するボム。",
            Behavior.SEEK, 1.00, 1.05, 1.00, 1.05, 1.00, 1.15, 0.16),

    INK_MINE("ink_mine", "sub_ink_mine", "トラップ",
            "足元に設置し、敵が近づくと起爆してマーキングする。",
            Behavior.MINE, 0.75, 0.75, 0.70, 0.95, 1.10, 0.0, 0.0),

    SPRINKLER("sprinkler", "sub_sprinkler", "スプリンクラー",
            "着弾地点から一定時間周囲にインクを撒き続ける。",
            Behavior.SPRINKLER, 0.90, 0.95, 0.35, 1.10, 0.85, 1.10, 0.12),

    SPLASH_WALL("splash_wall", "sub_splash_wall", "スプラッシュシールド",
            "前方にインクの壁を展開し、敵の攻撃を軽減する。",
            Behavior.WALL, 1.00, 1.10, 0.40, 0.80, 0.90, 0.85, 0.05),

    POINT_SENSOR("point_sensor", "sub_point_sensor", "ポイントセンサー",
            "着弾周囲の敵を発光させて位置を共有する。",
            Behavior.SENSOR, 0.65, 0.65, 0.15, 0.55, 1.45, 1.55, 0.06),

    TOXIC_MIST("toxic_mist", "sub_toxic_mist", "ポイズンミスト",
            "霧エリアを発生させ、範囲内の敵を減速・インク減少させる。",
            Behavior.MIST, 0.80, 0.85, 0.25, 0.65, 1.30, 1.35, 0.08),

    SQUID_BEAKON("squid_beakon", "sub_squid_beakon", "ジャンプビーコン",
            "設置すると戦況マップから味方がスーパージャンプ可能（周囲回復付き）。",
            Behavior.BEAKON, 0.95, 1.20, 0.00, 0.85, 1.00, 0.0, 0.0),

    FIZZY_BOMB("fizzy_bomb", "sub_fizzy_bomb", "タンサンボム",
            "飛び跳ねながら3連続で爆発して道を切り開くボム。",
            Behavior.FIZZY, 0.95, 0.95, 0.65, 0.95, 0.95, 1.35, 0.08),

    TORPEDO("torpedo", "sub_torpedo", "トーピード",
            "敵を追尾して炸裂し、周囲にインク飛沫を撒くボム。",
            Behavior.TORPEDO, 1.00, 1.00, 0.85, 1.15, 1.10, 1.20, 0.14),

    ANGLE_SHOOTER("angle_shooter", "sub_angle_shooter", "ラインマーカー",
            "超高速の直線弾で遠距離の敵にダメージとマーキングを与える。",
            Behavior.ANGLE, 0.55, 0.40, 0.65, 0.55, 0.65, 0.0, 0.0);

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
