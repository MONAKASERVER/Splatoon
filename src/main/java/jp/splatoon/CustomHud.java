package jp.splatoon;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Renders the match actionbar HUD and rank badges using Bitmap Font sprites
 * ({@code splatoon:hud}) for Java players, while falling back cleanly to
 * Unicode/colored text for Bedrock (Geyser) players so PUA glyphs never render as boxes.
 *
 * <p>Every bitmap glyph is isolated inside a leaf node under a {@link #DEFAULT_FONT} container
 * so appended Japanese/ASCII text NEVER inherits {@link #HUD_FONT} (which would render as tofu boxes).</p>
 */
public final class CustomHud {

    public static final Key HUD_FONT = Key.key("splatoon", "hud");
    public static final Key DEFAULT_FONT = Key.key("minecraft", "default");

    private CustomHud() {
    }

    private static Component glyph(String ch, TextColor color) {
        return Component.text(ch, color).font(HUD_FONT);
    }

    private static Component isolatedGlyph(String ch, TextColor color) {
        return Component.empty().font(DEFAULT_FONT).append(glyph(ch, color));
    }

    public static Component logo(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE050", NamedTextColor.WHITE);
        }
        return Component.text("[SP]", NamedTextColor.AQUA, TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    public static Component coinIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE070", NamedTextColor.WHITE);
        }
        return Component.text("コイン", NamedTextColor.GOLD, TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    public static Component ticketIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE071", NamedTextColor.WHITE);
        }
        return Component.text("チケット", NamedTextColor.AQUA, TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    public static Component questionSlotIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE072", NamedTextColor.WHITE);
        }
        return Component.text("[?]", NamedTextColor.YELLOW, TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    public static Component starIcon(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE073", NamedTextColor.WHITE);
        }
        return Component.text("★", NamedTextColor.GOLD, TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    /** 32x32 pixel-art Gear Ability sprite (U+E080..U+E099) isolated safely under DEFAULT_FONT. */
    public static Component abilityIcon(GearAbility ability, boolean useCustomFont) {
        if (ability == null) {
            return Component.empty().font(DEFAULT_FONT);
        }
        if (useCustomFont) {
            char ch = (char) (0xE080 + ability.ordinal());
            return isolatedGlyph(String.valueOf(ch), NamedTextColor.WHITE);
        }
        return Component.text("*", ability.color(), TextDecoration.BOLD).font(DEFAULT_FONT);
    }

    /** 32x32 pixel-art Gear Ability icon followed by its colored name (for item lore & cards). */
    public static Component abilityBadge(GearAbility ability, boolean useCustomFont) {
        if (ability == null) {
            return Component.empty().font(DEFAULT_FONT);
        }
        return Component.empty().font(DEFAULT_FONT)
                .append(abilityIcon(ability, useCustomFont))
                .append(Component.text(" " + ability.displayName(), ability.color()).font(DEFAULT_FONT));
    }

    /** Persistent Splatoon 3 Top-Right Style Hub/Lobby HUD: Coins / Tickets | Rank / Udemae / Catalog Lv. */
    public static Component hubWalletBar(EconomyManager.Wallet wallet, RankManager.Record rec, boolean useCustomFont) {
        String coinsFmt = String.format(java.util.Locale.ROOT, "%07d", Math.min(9_999_999L, Math.max(0L, wallet.coins)));
        String ticketsFmt = String.format(java.util.Locale.ROOT, "%03d", Math.min(999, Math.max(0, wallet.weaponTickets)));
        Component bar = Component.empty().font(DEFAULT_FONT)
                .append(coinIcon(useCustomFont))
                .append(Component.text(" " + coinsFmt + "G  ", NamedTextColor.GOLD, TextDecoration.BOLD).font(DEFAULT_FONT))
                .append(ticketIcon(useCustomFont))
                .append(Component.text(" " + ticketsFmt + " ", NamedTextColor.AQUA, TextDecoration.BOLD).font(DEFAULT_FONT));
        if (rec != null) {
            bar = bar.append(Component.text(" | ", NamedTextColor.DARK_GRAY).font(DEFAULT_FONT))
                    .append(Component.text("ランク " + rec.rankLabel() + " ", NamedTextColor.GREEN, TextDecoration.BOLD).font(DEFAULT_FONT))
                    .append(udemaeIcon(rec.udemae, useCustomFont))
                    .append(Component.text(rec.udemae.displayName(), rec.udemae.color(), TextDecoration.BOLD).font(DEFAULT_FONT));
        }
        bar = bar.append(Component.text(" | ", NamedTextColor.DARK_GRAY).font(DEFAULT_FONT))
                .append(Component.text("カタログ Lv." + wallet.catalogLevel, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).font(DEFAULT_FONT));
        return bar;
    }

    public static Component udemaeIcon(Udemae udemae, boolean useCustomFont) {
        if (!useCustomFont || udemae == null) {
            return Component.empty().font(DEFAULT_FONT);
        }
        char ch = switch (udemae.tier()) {
            case C_MINUS, C, C_PLUS -> '\uE040';
            case B_MINUS, B, B_PLUS -> '\uE041';
            case A_MINUS, A, A_PLUS -> '\uE042';
            case S -> '\uE043';
            case S_PLUS -> '\uE044';
        };
        return Component.empty().font(DEFAULT_FONT)
                .append(glyph(String.valueOf(ch), NamedTextColor.WHITE))
                .append(Component.text(" ").font(DEFAULT_FONT));
    }

    /**
     * Splatoon 3 Top-Center Match Roster Badge for a single player:
     * <ul>
     *   <li>Java: Squid (\uE0A0) or Octo (\uE0A1) silhouette dynamically tinted in the stage's active team ink color
     *       (or gray when dead), overlaid with Rainbow SP-MAX Halo (\uE0A2), centered Weapon-Class icon (\uE0B0..\uE0BB),
     *       and Dead X (\uE0A3) via negative-advance space (\uE0F0).</li>
     *   <li>Bedrock: Team-ink-colored Squid/Octo + Weapon label, gray strikethrough when dead, gold ★ when SP MAX.</li>
     * </ul>
     */
    /** Empty roster slot (gray Squid silhouette on Java, muted gray label on Bedrock). */
    public static Component rosterEmptySlot(boolean useCustomFont) {
        if (useCustomFont) {
            return isolatedGlyph("\uE0A0", NamedTextColor.DARK_GRAY);
        }
        return Component.text("イカ", NamedTextColor.DARK_GRAY).font(DEFAULT_FONT);
    }

    public static Component rosterPlayerBadge(PlayerSession s, boolean useCustomFont) {
        PlayerSpecies sp = s.species == null ? PlayerSpecies.SQUID : s.species;
        WeaponType wep = s.weapon == null ? WeaponType.SPLATTERSHOT : s.weapon;
        char wepItemGlyph = (char) (0xE100 + wep.ordinal());
        if (useCustomFont) {
            char baseGlyph = sp == PlayerSpecies.OCTO ? '\uE0A1' : '\uE0A0';
            char rainbowGlyph = sp == PlayerSpecies.OCTO ? '\uE0A4' : '\uE0A2';
            TextColor baseColor = s.alive ? s.team.rgbTextColor() : NamedTextColor.DARK_GRAY;
            Component badge = Component.empty().font(DEFAULT_FONT)
                    .append(glyph(String.valueOf(baseGlyph), baseColor));
            if (s.alive && s.specialFull()) {
                badge = badge.append(glyph("\uE0F0", NamedTextColor.WHITE))
                        .append(glyph(String.valueOf(rainbowGlyph), NamedTextColor.WHITE));
            }
            badge = badge.append(glyph("\uE0F6", NamedTextColor.WHITE))
                    .append(glyph(String.valueOf(wepItemGlyph), s.alive ? NamedTextColor.WHITE : NamedTextColor.GRAY))
                    .append(glyph("\uE0F7", NamedTextColor.WHITE));
            if (!s.alive) {
                badge = badge.append(glyph("\uE0F0", NamedTextColor.WHITE))
                        .append(glyph("\uE0A3", NamedTextColor.WHITE));
            }
            return badge;
        }
        // Bedrock Edition: renders the exact 181-weapon hotbar icon via font/glyph_E1.png (\uE100..\uE1B4)
        String spLabel = sp.displayName();
        String iconStr = String.valueOf(wepItemGlyph);
        if (!s.alive) {
            return Component.empty().font(DEFAULT_FONT)
                    .append(Component.text("×" + spLabel, NamedTextColor.DARK_GRAY)
                            .font(DEFAULT_FONT).decorate(TextDecoration.STRIKETHROUGH))
                    .append(Component.text(iconStr, NamedTextColor.GRAY).font(DEFAULT_FONT));
        }
        if (s.specialFull()) {
            return rainbowText(spLabel)
                    .append(Component.text(iconStr, NamedTextColor.WHITE).font(DEFAULT_FONT))
                    .append(Component.text("★", NamedTextColor.YELLOW, TextDecoration.BOLD).font(DEFAULT_FONT));
        }
        return Component.empty().font(DEFAULT_FONT)
                .append(Component.text(spLabel, s.team.rgbTextColor()).font(DEFAULT_FONT))
                .append(Component.text(iconStr, NamedTextColor.WHITE).font(DEFAULT_FONT));
    }

    private static Component rainbowText(String text) {
        NamedTextColor[] palette = {
                NamedTextColor.RED, NamedTextColor.GOLD, NamedTextColor.YELLOW,
                NamedTextColor.GREEN, NamedTextColor.AQUA, NamedTextColor.LIGHT_PURPLE
        };
        Component out = Component.empty().font(DEFAULT_FONT);
        for (int i = 0; i < text.length(); i++) {
            out = out.append(Component.text(String.valueOf(text.charAt(i)),
                    palette[i % palette.length], TextDecoration.BOLD).font(DEFAULT_FONT));
        }
        return out;
    }

    public static String shortWeaponLabel(WeaponCategory cat) {
        if (cat == null) return "ブキ";
        return switch (cat) {
            case SHOOTER -> "シューター";
            case ROLLER -> "ローラー";
            case CHARGER -> "チャージャー";
            case SLOSHER -> "スロッシャー";
            case SPLATLING -> "スピナー";
            case DUALIES -> "マニューバー";
            case BRELLA -> "シェルター";
            case BLASTER -> "ブラスター";
            case BRUSH -> "フデ";
            case STRINGER -> "弓";
            case SPLATANA -> "ワイパー";
            case GRIZZCO -> "クマサン";
        };
    }

    /**
     * Renders the match remaining time ("2:57") using our custom Splatoon 3 chunky Splatfont
     * numerals (\uE0C0..\uE0CA) overlaid onto the jagged black Splatoon 3 timer box (\uE0CB) on Java Edition.
     */
    public static Component splatTimer(int remainingSeconds, boolean useCustomFont) {
        String formatted = Text.time(Math.max(0, remainingSeconds));
        NamedTextColor numColor = remainingSeconds <= 10
                ? NamedTextColor.RED
                : (remainingSeconds <= 30 ? NamedTextColor.YELLOW : NamedTextColor.WHITE);
        if (!useCustomFont) {
            return Component.text("  残り " + formatted + "  ", numColor, TextDecoration.BOLD).font(DEFAULT_FONT);
        }
        StringBuilder glyphs = new StringBuilder();
        for (int i = 0; i < formatted.length(); i++) {
            char ch = formatted.charAt(i);
            if (ch >= '0' && ch <= '9') {
                glyphs.append((char) (0xE0C0 + (ch - '0')));
            } else if (ch == ':') {
                glyphs.append('\uE0CA');
            }
        }
        return Component.empty().font(DEFAULT_FONT)
                .append(Component.text(" ").font(DEFAULT_FONT))
                .append(glyph("\uE0CB", NamedTextColor.WHITE))
                .append(glyph("\uE0F1", NamedTextColor.WHITE))
                .append(glyph(glyphs.toString(), numColor))
                .append(glyph("\uE0F2", NamedTextColor.WHITE))
                .append(Component.text(" ").font(DEFAULT_FONT));
    }

    /**
     * Invisible left-side balance spacer so the center [Alpha][Timer][Bravo] roster stays
     * dead-center while the top-right paint score + circular Special Gauge sits cleanly on the right.
     */
    public static Component topRightBalanceSpacer(boolean useCustomFont) {
        if (!useCustomFont) {
            return Component.empty().font(DEFAULT_FONT);
        }
        return isolatedGlyph("\uE0F5", NamedTextColor.WHITE);
    }

    /**
     * Splatoon 3 Top-Right Battle HUD for Java Edition:
     * Paint points ("0024p") in custom Splatfont digits + 6-stage circular Special Gauge (\uE0D0..\uE0D5)
     * with a translucent rainbow halo overlay (\uE0D6) when Special is 100% MAX.
     */
    public static Component topRightSpecialGauge(PlayerSession viewer, boolean useCustomFont) {
        if (!useCustomFont || viewer == null) {
            return Component.empty().font(DEFAULT_FONT);
        }
        int pts = Math.max(0, Math.min(9999, viewer.paintedBlocks));
        String ptsStr = String.format(java.util.Locale.ROOT, "%04d", pts);
        StringBuilder digitGlyphs = new StringBuilder();
        for (int i = 0; i < ptsStr.length(); i++) {
            char ch = ptsStr.charAt(i);
            if (ch >= '0' && ch <= '9') {
                digitGlyphs.append((char) (0xE0C0 + (ch - '0')));
            }
        }
        int spStep = viewer.specialFull()
                ? 5
                : Math.max(0, Math.min(4, (int) Math.floor(Math.max(0.0, viewer.special) / 20.0)));
        char circleChar = (char) (0xE0D0 + spStep);

        Component out = Component.empty().font(DEFAULT_FONT)
                .append(glyph("\uE0F4", NamedTextColor.WHITE))
                .append(glyph(digitGlyphs.toString(), NamedTextColor.WHITE))
                .append(Component.text("p ", NamedTextColor.WHITE, TextDecoration.BOLD).font(DEFAULT_FONT))
                .append(glyph(String.valueOf(circleChar), NamedTextColor.WHITE));
        if (viewer.specialFull()) {
            out = out.append(glyph("\uE0F3", NamedTextColor.WHITE))
                    .append(glyph("\uE0D6", NamedTextColor.WHITE));
        }
        return out;
    }

    public static Component actionBar(PlayerSession session, Settings settings, boolean useCustomFont) {
        double inkRatio = Math.max(0.0, Math.min(1.0, session.ink / settings.inkMax));
        int inkPercent = (int) Math.round(inkRatio * 100.0);
        int spPercent = (int) Math.round(Math.max(0.0, Math.min(1.0, session.special / 100.0)) * 100.0);
        long bombLeft = Combat.subCooldownMs(settings, session.weapon)
                - (System.currentTimeMillis() - session.lastBombAt);

        Component root = Component.empty().font(DEFAULT_FONT);

        if (useCustomFont) {
            int inkStep = Math.max(0, Math.min(10, (int) Math.round(inkRatio * 10.0)));
            // Tintable white ink tank sprite (U+E060..U+E06A) automatically takes any of the 12 Splatoon ink RGB colors.
            char inkChar = (char) (0xE060 + inkStep);
            root = root.append(glyph(String.valueOf(inkChar), session.team.rgbTextColor()))
                    .append(Component.text(" " + inkPercent + "%", NamedTextColor.WHITE).font(DEFAULT_FONT));

            int spStep = session.specialFull() ? 5 : Math.max(0, Math.min(4, (int) Math.floor(spPercent / 20.0)));
            char spChar = (char) (0xE020 + spStep);
            root = root.append(Component.text("  ").font(DEFAULT_FONT))
                    .append(glyph(String.valueOf(spChar), NamedTextColor.WHITE));
            if (session.specialFull()) {
                root = root.append(Component.text(" MAX! [F/3番]", NamedTextColor.GOLD, TextDecoration.BOLD).font(DEFAULT_FONT));
            } else {
                root = root.append(Component.text(" " + spPercent + "%", NamedTextColor.LIGHT_PURPLE).font(DEFAULT_FONT));
            }

            char subChar = bombLeft <= 0 ? '\uE030' : '\uE031';
            root = root.append(Component.text("  ").font(DEFAULT_FONT))
                    .append(glyph(String.valueOf(subChar), NamedTextColor.WHITE))
                    .append(bombLeft <= 0
                            ? Component.text(" OK", NamedTextColor.GREEN).font(DEFAULT_FONT)
                            : Component.text(" " + Math.max(1, bombLeft / 1000 + 1) + "s", NamedTextColor.DARK_GRAY).font(DEFAULT_FONT));
        } else {
            int bars = 10;
            int filled = (int) Math.round(inkRatio * bars);
            root = root.append(Component.text("インク ", NamedTextColor.GRAY).font(DEFAULT_FONT))
                    .append(Component.text("|".repeat(filled), session.team.rgbTextColor(), TextDecoration.BOLD).font(DEFAULT_FONT))
                    .append(Component.text(".".repeat(bars - filled), NamedTextColor.DARK_GRAY).font(DEFAULT_FONT))
                    .append(Component.text(" " + inkPercent + "%", NamedTextColor.WHITE).font(DEFAULT_FONT));

            int spBars = 5;
            int spFilled = (int) Math.round(Math.max(0.0, Math.min(1.0, session.special / 100.0)) * spBars);
            root = root.append(Component.text("  SP ", NamedTextColor.GRAY).font(DEFAULT_FONT))
                    .append(Component.text("|".repeat(spFilled), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).font(DEFAULT_FONT))
                    .append(Component.text(".".repeat(spBars - spFilled), NamedTextColor.DARK_GRAY).font(DEFAULT_FONT));
            if (session.specialFull()) {
                root = root.append(Component.text(" MAX![F/3番]", NamedTextColor.GOLD, TextDecoration.BOLD).font(DEFAULT_FONT));
            }

            root = root.append(bombLeft <= 0
                    ? Component.text("  サブOK", NamedTextColor.GREEN).font(DEFAULT_FONT)
                    : Component.text("  サブ" + Math.max(1, bombLeft / 1000 + 1) + "s", NamedTextColor.DARK_GRAY).font(DEFAULT_FONT));
        }

        Component stats = Component.text("  K" + session.kills + " D" + session.deaths, NamedTextColor.GRAY).font(DEFAULT_FONT);
        Component state;
        if (session.superJumping) {
            state = Component.text("  スーパージャンプ中！", NamedTextColor.AQUA, TextDecoration.BOLD).font(DEFAULT_FONT);
        } else if (session.superJumpCharging) {
            state = Component.text("  ジャンプ準備中...", NamedTextColor.YELLOW, TextDecoration.BOLD).font(DEFAULT_FONT);
        } else if (session.squidForm) {
            PlayerSpecies sp = session.species == null ? PlayerSpecies.SQUID : session.species;
            String spPrefix = useCustomFont ? ("  " + sp.emoji() + " ") : ("  [" + sp.displayName() + "] ");
            String squidTxt = session.climbingWall
                    ? spPrefix + "壁上り中！"
                    : (session.submergedInInk
                    ? spPrefix + "潜伏中 (敵から不可視)"
                    : spPrefix + sp.displayName() + "状態");
            state = Component.text(squidTxt, session.team.rgbTextColor(), TextDecoration.BOLD).font(DEFAULT_FONT);
        } else if (session.charging) {
            long chargeMs = session.weapon.chargeMs();
            long elapsed = System.currentTimeMillis() - session.chargeStartedAt;
            int percent = chargeMs <= 0 ? 100
                    : (int) Math.min(100, Math.max(0, elapsed * 100 / chargeMs));
            state = Component.text("  チャージ " + percent + "%", NamedTextColor.YELLOW).font(DEFAULT_FONT);
        } else if (session.burstShotsLeft > 0) {
            state = Component.text("  連射中", NamedTextColor.YELLOW).font(DEFAULT_FONT);
        } else {
            state = Component.empty();
        }
        return root.append(stats).append(state);
    }
}
