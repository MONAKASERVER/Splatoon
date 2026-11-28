package jp.splatoon;

import java.util.Locale;

/** What happens when a player right-clicks a hub NPC. */
public enum NpcAction {

    JOIN("参加", "&aターフウォー"),
    LOADOUT("装備", "&dそうび"),
    LEAVE("退出", "&7たいきゃく");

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
            default -> null;
        };
    }
}
