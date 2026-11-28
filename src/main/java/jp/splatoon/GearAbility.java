package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

/**
 * Gear abilities modelled on the full Splatoon ability list, adapted to this minigame.
 *
 * <p>Systems the minigame does not have (super jump, special weapons, objects) are mapped to
 * the closest equivalent and say so in their description.</p>
 */
public enum GearAbility {

    // --- Ink economy -------------------------------------------------------
    INK_SAVER_MAIN("インクセーブ（メイン）", "メイン武器のインク消費 -15%",
            Material.LAPIS_LAZULI, NamedTextColor.BLUE),
    INK_SAVER_SUB("インクセーブ（サブ）", "ボムのインク消費 -15%",
            Material.PRISMARINE_SHARD, NamedTextColor.DARK_AQUA),
    INK_RECOVERY("インク回復アップ", "インクの回復速度 +25%",
            Material.PRISMARINE_CRYSTALS, NamedTextColor.AQUA),

    // --- Movement ----------------------------------------------------------
    RUN_SPEED("ヒト移動速度アップ", "ヒト状態の移動速度 +8%",
            Material.FEATHER, NamedTextColor.WHITE),
    SWIM_SPEED("イカ速アップ", "スニーク中の移動速度アップ",
            Material.INK_SAC, NamedTextColor.DARK_AQUA),
    NINJA_SQUID("イカニンジャ", "スニーク中は敵インクの鈍足を受けない",
            Material.PHANTOM_MEMBRANE, NamedTextColor.DARK_PURPLE),
    INTENSIFY_ACTION("アクション強化", "射撃のブレ -30%",
            Material.RABBIT_FOOT, NamedTextColor.YELLOW),
    DROP_ROLLER("受け身術", "スーパージャンプ着地＆復活時に足元を塗り高速回避",
            Material.SLIME_BLOCK, NamedTextColor.GREEN),

    // --- Defense -----------------------------------------------------------
    SUB_RESIST("サブ抵抗アップ", "ボムのダメージ -30%",
            Material.SHIELD, NamedTextColor.GRAY),
    INK_RESIST("インク抵抗アップ", "敵インクの鈍足・ダメージ -50%",
            Material.SLIME_BALL, NamedTextColor.GREEN),
    QUICK_RESPAWN("復活時間短縮", "復活後の無敵時間 +30 ticks",
            Material.CLOCK, NamedTextColor.GOLD),
    QUICK_SUPER_JUMP("スーパージャンプ時間短縮", "スーパージャンプの溜め・飛行時間を短縮",
            Material.ELYTRA, NamedTextColor.LIGHT_PURPLE),
    STEALTH_JUMP("ステルスジャンプ", "遠距離の敵からスーパージャンプ着地マーカーを隠す",
            Material.LEATHER_BOOTS, NamedTextColor.DARK_GRAY),

    // --- Special -----------------------------------------------------------
    SPECIAL_CHARGE("スペシャル増加量アップ", "スペシャルゲージの溜まり +25%",
            Material.GLOWSTONE_DUST, NamedTextColor.YELLOW),
    SPECIAL_SAVER("スペシャル減少量ダウン", "やられた時にゲージを温存",
            Material.GLOWSTONE, NamedTextColor.GOLD),
    SPECIAL_POWER("スペシャル性能アップ", "スペシャルの塗り範囲・ダメージアップ",
            Material.BEACON, NamedTextColor.AQUA),
    RESPAWN_PUNISHER("復活ペナルティアップ", "倒した相手のスペシャルゲージを減らす",
            Material.WITHER_SKELETON_SKULL, NamedTextColor.DARK_RED),
    OBJECT_SHREDDER("オブジェクト破壊", "ボムがシールドを無視し威力 +15%",
            Material.IRON_AXE, NamedTextColor.DARK_GRAY),

    // --- Situational -------------------------------------------------------
    COMEBACK("カムバック", "復活後 20 秒間 インク・移動強化",
            Material.COMPASS, NamedTextColor.LIGHT_PURPLE),
    LAST_DITCH("ラストスパート", "残り30秒 or 劣勢時にインク強化",
            Material.BLAZE_POWDER, NamedTextColor.RED),
    TENACITY("テンション", "劣勢時にスペシャル・インク回復アップ",
            Material.AMETHYST_SHARD, NamedTextColor.LIGHT_PURPLE),
    OPENING_GAMBIT("スタートダッシュ", "開始30秒間 移動・インク・SP強化",
            Material.SUGAR, NamedTextColor.WHITE),
    HAUNT("ゴースト", "やられた相手を 8 秒間発光させる",
            Material.SOUL_LANTERN, NamedTextColor.DARK_AQUA),
    THERMAL_INK("サーマルインク", "ダメージを与えた相手を 5 秒間発光",
            Material.MAGMA_CREAM, NamedTextColor.GOLD),

    // --- Gear support ------------------------------------------------------
    SUB_POWER("サブ性能アップ", "ボムの威力・塗り +20%",
            Material.GUNPOWDER, NamedTextColor.RED),
    ABILITY_DOUBLER("ギアパワー2倍", "他のギア能力の効果を2倍",
            Material.DIAMOND, NamedTextColor.AQUA);

    private final String displayName;
    private final String description;
    private final Material icon;
    private final NamedTextColor color;

    GearAbility(String displayName, String description, Material icon, NamedTextColor color) {
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public Material icon() {
        return icon;
    }

    public NamedTextColor color() {
        return color;
    }

    /** Reads an ability name, translating the pre-26-ability save names. */
    public static GearAbility byName(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            // Fall through to the legacy names.
        }
        return switch (raw) {
            case "INK_SAVER" -> INK_SAVER_MAIN;
            case "SQUID_SPEED" -> SWIM_SPEED;
            case "DEFENSE" -> SUB_RESIST;
            case "BOMB_POWER" -> SUB_POWER;
            case "PAINT_UP" -> SUB_POWER;
            case "RANGE_UP" -> INTENSIFY_ACTION;
            default -> null;
        };
    }
}
