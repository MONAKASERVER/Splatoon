package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.Locale;

/**
 * Splatoon 3 style Udemae (Rank Tier): C-, C, C+, B-, B, B+, A-, A, A+, S, and S+0..S+50.
 *
 * <p>C+, B+, A+, and S require winning a Promotion Battle (3 wins before 3 losses) once the
 * point threshold is reached, matching Splatoon 3's Anarchy Battle progression.</p>
 */
public final class Udemae implements Comparable<Udemae> {

    public enum BaseTier {
        C_MINUS("C-", 200, 15, false, NamedTextColor.GRAY),
        C("C", 300, 15, false, NamedTextColor.GRAY),
        C_PLUS("C+", 400, 20, true, NamedTextColor.WHITE),
        B_MINUS("B-", 500, 25, false, NamedTextColor.GREEN),
        B("B", 600, 30, false, NamedTextColor.GREEN),
        B_PLUS("B+", 700, 35, true, NamedTextColor.DARK_GREEN),
        A_MINUS("A-", 800, 40, false, NamedTextColor.AQUA),
        A("A", 900, 45, false, NamedTextColor.AQUA),
        A_PLUS("A+", 1000, 50, true, NamedTextColor.BLUE),
        S("S", 1000, 55, true, NamedTextColor.GOLD),
        S_PLUS("S+", 1000, 65, false, NamedTextColor.LIGHT_PURPLE);

        private final String label;
        private final int pointsToNext;
        private final int lossPenalty;
        private final boolean requiresPromotion;
        private final NamedTextColor color;

        BaseTier(String label, int pointsToNext, int lossPenalty, boolean requiresPromotion, NamedTextColor color) {
            this.label = label;
            this.pointsToNext = pointsToNext;
            this.lossPenalty = lossPenalty;
            this.requiresPromotion = requiresPromotion;
            this.color = color;
        }

        public String label() { return label; }
        public int pointsToNext() { return pointsToNext; }
        public int lossPenalty() { return lossPenalty; }
        public boolean requiresPromotion() { return requiresPromotion; }
        public NamedTextColor color() { return color; }
    }

    public static final int MAX_S_PLUS = 50;
    public static final Udemae INITIAL = new Udemae(BaseTier.C_MINUS, 0);

    private final BaseTier tier;
    private final int sPlusLevel;

    private Udemae(BaseTier tier, int sPlusLevel) {
        this.tier = tier;
        this.sPlusLevel = tier == BaseTier.S_PLUS ? Math.max(0, Math.min(MAX_S_PLUS, sPlusLevel)) : 0;
    }

    public static Udemae of(BaseTier tier) {
        return new Udemae(tier, 0);
    }

    public static Udemae sPlus(int level) {
        return new Udemae(BaseTier.S_PLUS, level);
    }

    public BaseTier tier() {
        return tier;
    }

    public int sPlusLevel() {
        return sPlusLevel;
    }

    public String displayName() {
        return tier == BaseTier.S_PLUS ? "S+" + sPlusLevel : tier.label();
    }

    public NamedTextColor color() {
        if (tier == BaseTier.S_PLUS && sPlusLevel >= 10) {
            return NamedTextColor.RED;
        }
        return tier.color();
    }

    public Component badge() {
        return Component.text("[" + displayName() + "]", color(), TextDecoration.BOLD);
    }

    public int pointsToNext() {
        return tier.pointsToNext();
    }

    public int lossPenalty() {
        return tier.lossPenalty();
    }

    public boolean requiresPromotion() {
        return tier.requiresPromotion();
    }

    public boolean isMax() {
        return tier == BaseTier.S_PLUS && sPlusLevel >= MAX_S_PLUS;
    }

    public Udemae next() {
        if (tier == BaseTier.S_PLUS) {
            return sPlusLevel < MAX_S_PLUS ? sPlus(sPlusLevel + 1) : this;
        }
        BaseTier[] all = BaseTier.values();
        int idx = tier.ordinal();
        if (idx + 1 < all.length) {
            return of(all[idx + 1]);
        }
        return this;
    }

    /** Numeric ordering index: C-=0 .. S=9, S+0=10 .. S+50=60. */
    public int order() {
        return tier == BaseTier.S_PLUS ? BaseTier.S_PLUS.ordinal() + sPlusLevel : tier.ordinal();
    }

    /** Parses strings like "C-", "B+", "S", "S+0", "S+12", "s+50". */
    public static Udemae parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("S+")) {
            String rest = norm.substring(2);
            if (rest.isEmpty()) {
                return sPlus(0);
            }
            try {
                int lv = Integer.parseInt(rest);
                if (lv < 0 || lv > MAX_S_PLUS) {
                    return null;
                }
                return sPlus(lv);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        for (BaseTier bt : BaseTier.values()) {
            if (bt != BaseTier.S_PLUS && bt.label().equals(norm)) {
                return of(bt);
            }
        }
        return null;
    }

    @Override
    public int compareTo(Udemae other) {
        return Integer.compare(this.order(), other.order());
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Udemae other && this.tier == other.tier && this.sPlusLevel == other.sPlusLevel;
    }

    @Override
    public int hashCode() {
        return order();
    }

    @Override
    public String toString() {
        return displayName();
    }
}
