package jp.splatoon;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.block.data.BlockData;

/**
 * The two turf-war team slots (Alpha = ORANGE, Bravo = BLUE).
 *
 * <p>Actual ink color, display name, blocks, armor dye, map color, and HUD tint
 * follow the active Splatoon 3 {@link InkPalette} chosen for the current match.</p>
 */
public enum GameTeam {

    ORANGE,
    BLUE,
    GREEN;

    private static volatile InkPalette activePalette = InkPalette.DEFAULT;
    private static volatile InkColor activeAlpha = InkPalette.DEFAULT.alpha();
    private static volatile InkColor activeBravo = InkPalette.DEFAULT.bravo();
    private static volatile InkColor activeCharlie = pickThirdColor(activeAlpha, activeBravo);

    private static InkColor pickThirdColor(InkColor a, InkColor b) {
        InkColor[] preferred = {
                InkColor.LIME, InkColor.PINK, InkColor.TURQUOISE, InkColor.YELLOW,
                InkColor.PURPLE, InkColor.MAGENTA, InkColor.RED
        };
        for (InkColor c : preferred) {
            if (c != a && c != b) return c;
        }
        for (InkColor c : InkColor.values()) {
            if (c != a && c != b) return c;
        }
        return InkColor.LIME;
    }

    public static InkPalette activePalette() {
        return activePalette;
    }

    public static void setActivePalette(InkPalette palette) {
        InkPalette p = palette == null ? InkPalette.DEFAULT : palette;
        activePalette = p;
        activeAlpha = p.alpha();
        activeBravo = p.bravo();
        activeCharlie = pickThirdColor(activeAlpha, activeBravo);
    }

    public static void setActiveColors(InkColor alpha, InkColor bravo) {
        InkColor a = alpha == null ? InkPalette.DEFAULT.alpha() : alpha;
        InkColor b = bravo == null ? InkPalette.DEFAULT.bravo() : bravo;
        activeAlpha = a;
        activeBravo = b;
        activeCharlie = pickThirdColor(a, b);
        InkPalette matched = null;
        for (InkPalette p : InkPalette.values()) {
            if (p.alpha() == a && p.bravo() == b) {
                matched = p;
                break;
            }
        }
        activePalette = matched;
    }

    public static InkColor activeAlpha() {
        return activeAlpha;
    }

    public static InkColor activeBravo() {
        return activeBravo;
    }

    public static InkColor activeCharlie() {
        return activeCharlie;
    }

    public static String activeColorLabel() {
        return activeAlpha.displayName() + " × " + activeBravo.displayName();
    }

    public static String activeColorId() {
        InkPalette p = activePalette;
        return p != null ? p.id() : (activeAlpha.id() + ":" + activeBravo.id());
    }

    public InkColor colorDef() {
        return switch (this) {
            case ORANGE -> activeAlpha;
            case BLUE -> activeBravo;
            case GREEN -> activeCharlie;
        };
    }

    public String displayName() {
        return colorDef().displayName();
    }

    public NamedTextColor textColor() {
        return colorDef().namedTextColor();
    }

    public TextColor rgbTextColor() {
        return colorDef().rgbTextColor();
    }

    public BossBar.Color bossBarColor() {
        return colorDef().bossBarColor();
    }

    public Color inkColor() {
        return colorDef().bukkitColor();
    }

    public java.awt.Color mapColor() {
        return colorDef().awtColor();
    }

    public DyeColor dyeColor() {
        return colorDef().dyeColor();
    }

    public Component colored(String text) {
        return Component.text(text, rgbTextColor());
    }

    public Component display() {
        return Component.text(displayName(), rgbTextColor());
    }

    public GameTeam opposite() {
        return this == ORANGE ? BLUE : ORANGE;
    }

    /** Slightly varied full-block ink for the active team color. */
    public BlockData inkBlock() {
        return colorDef().inkBlock();
    }

    /** Preserves Slab / Stairs / Carpet geometry while painting with the active team color. */
    public BlockData inkBlockFor(BlockData original) {
        return colorDef().inkBlockFor(original);
    }
}
