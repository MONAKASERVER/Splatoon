package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;

/** Weapon categories matching Splatoon 3 plus Grizzco special weapons. */
public enum WeaponCategory {

    SHOOTER("シューター", NamedTextColor.AQUA, "splattershot"),
    ROLLER("ローラー", NamedTextColor.RED, "splat_roller"),
    CHARGER("チャージャー", NamedTextColor.GREEN, "splat_charger"),
    SLOSHER("スロッシャー", NamedTextColor.BLUE, "slosher"),
    SPLATLING("スピナー", NamedTextColor.YELLOW, "heavy_splatling"),
    DUALIES("マニューバー", NamedTextColor.GOLD, "splat_dualies"),
    BRELLA("シェルター", NamedTextColor.DARK_GREEN, "splat_brella"),
    BLASTER("ブラスター", NamedTextColor.DARK_RED, "blaster"),
    BRUSH("フデ", NamedTextColor.LIGHT_PURPLE, "inkbrush"),
    STRINGER("ストリンガー", NamedTextColor.WHITE, "tri_stringer"),
    SPLATANA("ワイパー", NamedTextColor.DARK_AQUA, "splatana_wiper"),
    GRIZZCO("クマサン印", NamedTextColor.DARK_PURPLE, "grizzco_blaster");

    private final String displayName;
    private final NamedTextColor color;
    private final String iconModelId;

    WeaponCategory(String displayName, NamedTextColor color, String iconModelId) {
        this.displayName = displayName;
        this.color = color;
        this.iconModelId = iconModelId;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor color() {
        return color;
    }

    public String iconModelId() {
        return iconModelId;
    }
}
