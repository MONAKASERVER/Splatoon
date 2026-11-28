package jp.splatoon;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.Locale;

/**
 * Playable Splatoon species: Inkling (イカ) or Octoling (タコ).
 * Controls the player's 3D swim form model (squid_<color> vs octo_<color>)
 * and HUD/profile labels.
 */
public enum PlayerSpecies {

    SQUID("squid", "イカ", "インクリング", "🦑", "squid_", "species_squid", NamedTextColor.GOLD),
    OCTO("octo", "タコ", "オクタリング", "🐙", "octo_", "species_octo", NamedTextColor.LIGHT_PURPLE);

    private final String id;
    private final String displayName;
    private final String fullName;
    private final String emoji;
    private final String modelPrefix;
    private final String menuIconId;
    private final NamedTextColor color;

    PlayerSpecies(String id, String displayName, String fullName, String emoji,
                  String modelPrefix, String menuIconId, NamedTextColor color) {
        this.id = id;
        this.displayName = displayName;
        this.fullName = fullName;
        this.emoji = emoji;
        this.modelPrefix = modelPrefix;
        this.menuIconId = menuIconId;
        this.color = color;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String fullName() { return fullName; }
    public String emoji() { return emoji; }
    public String modelPrefix() { return modelPrefix; }
    public String menuIconId() { return menuIconId; }
    public NamedTextColor color() { return color; }

    public PlayerSpecies other() {
        return this == SQUID ? OCTO : SQUID;
    }

    public static PlayerSpecies byId(String raw) {
        if (raw == null) return SQUID;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        if ("octo".equals(norm) || "octoling".equals(norm) || "タコ".equals(norm)) {
            return OCTO;
        }
        return SQUID;
    }
}
