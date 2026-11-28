package jp.splatoon;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Renders the match actionbar HUD and rank badges using Bitmap Font sprites
 * ({@code splatoon:hud}) for Java players, while falling back cleanly to
 * Unicode/colored text for Bedrock (Geyser) players so PUA glyphs never render as boxes.
 */
public final class CustomHud {

    public static final Key HUD_FONT = Key.key("splatoon", "hud");

    private CustomHud() {
    }

    public static Component logo(boolean useCustomFont) {
        if (useCustomFont) {
            return Component.text("\uE050", NamedTextColor.WHITE).font(HUD_FONT);
        }
        return Component.text("●", NamedTextColor.AQUA);
    }

    public static Component coinIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return Component.text("\uE070", NamedTextColor.WHITE).font(HUD_FONT);
        }
        return Component.text("●", NamedTextColor.GOLD, TextDecoration.BOLD);
    }

    public static Component ticketIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return Component.text("\uE071", NamedTextColor.WHITE).font(HUD_FONT);
        }
        return Component.text("■", NamedTextColor.AQUA, TextDecoration.BOLD);
    }

    public static Component questionSlotIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return Component.text("\uE072", NamedTextColor.WHITE).font(HUD_FONT);
        }
        return Component.text("[?]", NamedTextColor.YELLOW, TextDecoration.BOLD);
    }

    public static Component starIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return Component.text("\uE073", NamedTextColor.WHITE).font(HUD_FONT);
        }
        return Component.text("★", NamedTextColor.GOLD, TextDecoration.BOLD);
    }

    /** Persistent Hub/Plaza Wallet HUD showing Coins, Weapon Tickets, Rank, and Udemae. */
    public static Component hubWalletBar(EconomyManager.Wallet wallet, RankManager.Record rec, boolean useCustomFont) {
        String coinsFmt = String.format(java.util.Locale.ROOT, "%07d", Math.min(9_999_999L, Math.max(0L, wallet.coins)));
        String ticketsFmt = String.format(java.util.Locale.ROOT, "%03d", Math.min(999, Math.max(0, wallet.weaponTickets)));
        Component bar = coinIcon(useCustomFont)
                .append(Component.text(" " + coinsFmt + "G  ", NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(ticketIcon(useCustomFont))
                .append(Component.text(" " + ticketsFmt + "枚", NamedTextColor.AQUA, TextDecoration.BOLD));
        if (rec != null) {
            bar = bar.append(Component.text("  |  ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(rec.rankLabel() + " ", NamedTextColor.GREEN))
                    .append(rec.udemae.badge());
        }
        return bar;
    }

    public static Component udemaeIcon(Udemae udemae, boolean useCustomFont) {
        if (!useCustomFont || udemae == null) {
            return Component.empty();
        }
        char ch = switch (udemae.tier()) {
            case C_MINUS, C, C_PLUS -> '\uE040';
            case B_MINUS, B, B_PLUS -> '\uE041';
            case A_MINUS, A, A_PLUS -> '\uE042';
            case S -> '\uE043';
            case S_PLUS -> '\uE044';
        };
        return Component.text(String.valueOf(ch), NamedTextColor.WHITE).font(HUD_FONT)
                .append(Component.text(" "));
    }

    public static Component actionBar(PlayerSession session, Settings settings, boolean useCustomFont) {
        double inkRatio = Math.max(0.0, Math.min(1.0, session.ink / settings.inkMax));
        int inkPercent = (int) Math.round(inkRatio * 100.0);
        int spPercent = (int) Math.round(Math.max(0.0, Math.min(1.0, session.special / 100.0)) * 100.0);
        long bombLeft = Combat.subCooldownMs(settings, session.weapon)
                - (System.currentTimeMillis() - session.lastBombAt);

        Component bar;
        Component sp;
        Component sub;

        if (useCustomFont) {
            int inkStep = Math.max(0, Math.min(10, (int) Math.round(inkRatio * 10.0)));
            // Tintable white ink tank sprite (U+E060..U+E06A) automatically takes any of the 12 Splatoon ink RGB colors.
            char inkChar = (char) (0xE060 + inkStep);
            bar = Component.text(String.valueOf(inkChar), session.team.rgbTextColor()).font(HUD_FONT)
                    .append(Component.text(" " + inkPercent + "%", NamedTextColor.WHITE));

            int spStep = session.specialFull() ? 5 : Math.max(0, Math.min(4, (int) Math.floor(spPercent / 20.0)));
            char spChar = (char) (0xE020 + spStep);
            sp = Component.text("  ")
                    .append(Component.text(String.valueOf(spChar), NamedTextColor.WHITE).font(HUD_FONT));
            if (session.specialFull()) {
                sp = sp.append(Component.text(" MAX!", NamedTextColor.GOLD, TextDecoration.BOLD));
            } else {
                sp = sp.append(Component.text(" " + spPercent + "%", NamedTextColor.LIGHT_PURPLE));
            }

            char subChar = bombLeft <= 0 ? '\uE030' : '\uE031';
            sub = Component.text("  ")
                    .append(Component.text(String.valueOf(subChar), NamedTextColor.WHITE).font(HUD_FONT))
                    .append(bombLeft <= 0
                            ? Component.text(" OK", NamedTextColor.GREEN)
                            : Component.text(" " + Math.max(1, bombLeft / 1000 + 1) + "s", NamedTextColor.DARK_GRAY));
        } else {
            int bars = 10;
            int filled = (int) Math.round(inkRatio * bars);
            bar = Component.text("インク ", NamedTextColor.GRAY)
                    .append(Component.text("█".repeat(filled), session.team.rgbTextColor()))
                    .append(Component.text("░".repeat(bars - filled), NamedTextColor.DARK_GRAY))
                    .append(Component.text(" " + inkPercent + "%", NamedTextColor.WHITE));

            int spBars = 5;
            int spFilled = (int) Math.round(Math.max(0.0, Math.min(1.0, session.special / 100.0)) * spBars);
            sp = Component.text("  SP ", NamedTextColor.GRAY)
                    .append(Component.text("█".repeat(spFilled), NamedTextColor.LIGHT_PURPLE))
                    .append(Component.text("░".repeat(spBars - spFilled), NamedTextColor.DARK_GRAY));
            if (session.specialFull()) {
                sp = sp.append(Component.text("!", NamedTextColor.GOLD, TextDecoration.BOLD));
            }

            sub = bombLeft <= 0
                    ? Component.text("  サブ✓", NamedTextColor.GREEN)
                    : Component.text("  サブ" + Math.max(1, bombLeft / 1000 + 1) + "s", NamedTextColor.DARK_GRAY);
        }

        Component stats = Component.text("  K" + session.kills + " D" + session.deaths, NamedTextColor.GRAY);
        Component state;
        if (session.superJumping) {
            state = Component.text("  スーパージャンプ中！", NamedTextColor.AQUA, TextDecoration.BOLD);
        } else if (session.superJumpCharging) {
            state = Component.text("  ジャンプ準備中...", NamedTextColor.YELLOW, TextDecoration.BOLD);
        } else if (session.charging) {
            long chargeMs = session.weapon.chargeMs();
            long elapsed = System.currentTimeMillis() - session.chargeStartedAt;
            int percent = chargeMs <= 0 ? 100
                    : (int) Math.min(100, Math.max(0, elapsed * 100 / chargeMs));
            state = Component.text("  チャージ " + percent + "%", NamedTextColor.YELLOW);
        } else if (session.burstShotsLeft > 0) {
            state = Component.text("  連射中", NamedTextColor.YELLOW);
        } else {
            state = Component.empty();
        }
        return bar.append(sp).append(sub).append(stats).append(state);
    }
}
