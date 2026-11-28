package jp.splatoon;

import java.util.Locale;

/** What happens when a player right-clicks a hub NPC. */
public enum NpcAction {

    JOIN("参加", "&aターフウォー"),
    LOADOUT("装備", "&dそうび"),
    LEAVE("退出", "&7たいきゃく"),
    WEAPON_SHOP("ブキ屋", "&eカンブリアームズ &7[ブキ屋]"),
    HEAD_SHOP("アタマ屋", "&dオカシラ堂 &7[アタマ屋]"),
    CLOTHING_SHOP("フク屋", "&bワンス・ア・ポン &7[フク屋]"),
    SHOES_SHOP("クツ屋", "&aエビスシューズ &7[クツ屋]");

    private final String description;
    private final String defaultName;

    NpcAction(String description, String defaultName) {
        this.description = description;
        this.defaultName = defaultName;
    }

    public String description() {
        return description;
    }

    public String defaultName() {
        return defaultName;
    }

    public static NpcAction byName(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "join", "participate", "参加" -> JOIN;
            case "loadout", "gear", "menu", "装備" -> LOADOUT;
            case "leave", "quit", "退出" -> LEAVE;
            case "weapon_shop", "weapon", "buki", "ブキ屋", "武器屋" -> WEAPON_SHOP;
            case "head_shop", "head", "atama", "アタマ屋", "頭屋" -> HEAD_SHOP;
            case "clothing_shop", "clothing", "fuku", "フク屋", "服屋" -> CLOTHING_SHOP;
            case "shoes_shop", "shoes", "kutsu", "クツ屋", "靴屋" -> SHOES_SHOP;
            default -> null;
        };
    }
}
