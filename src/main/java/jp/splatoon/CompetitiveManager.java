package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Splatoon 3 Competitive Modes:
 * <ul>
 *   <li><b>Anarchy Battle (Series / チャレンジ)</b>: 5-win / 3-loss series with entry fee,
 *       progressive win payout, and award bonuses paid into Udemae points.</li>
 *   <li><b>X Battle (Xマッチ)</b>: S+0+ per-rule X Power across Zones / Tower / Rainmaker / Clam Blitz,
 *       5-match placement calibration, 3-win / 3-loss rating updates, and seasonal leaderboards.</li>
 * </ul>
 * Persisted in {@code competitive.yml}.
 */
public final class CompetitiveManager {

    private static final int[] CHALLENGE_WIN_PAYOUT = {0, 50, 120, 220, 340, 500};
    private static final RuleType[] ANARCHY_RULES = {
            RuleType.SPLAT_ZONES, RuleType.TOWER_CONTROL, RuleType.RAINMAKER, RuleType.CLAM_BLITZ
    };

    public static final class XRuleRating {
        public double power = 0.0;        // 0.0 = uncalibrated
        public double bestPower = 0.0;
        public int placementPlayed = 0;   // 0..5
        public int placementWins = 0;
        public int seriesWins = 0;        // 0..3
        public int seriesLosses = 0;      // 0..3

        public boolean calibrated() {
            return power > 0.0;
        }
    }

    public static final class PlayerComp {
        public final UUID uuid;
        public String lastName;

        // Anarchy Series (チャレンジ)
        public boolean inChallenge = false;
        public int challengeWins = 0;
        public int challengeLosses = 0;
        public int challengeKills = 0;
        public int challengeEntryFee = 0;

        // X Battle (Xマッチ)
        public boolean xModeEnabled = false;
        public final EnumMap<RuleType, XRuleRating> xRatings = new EnumMap<>(RuleType.class);

        PlayerComp(UUID uuid, String lastName) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
            for (RuleType r : ANARCHY_RULES) {
                xRatings.put(r, new XRuleRating());
            }
        }

        public XRuleRating xRating(RuleType rule) {
            return xRatings.computeIfAbsent(rule, k -> new XRuleRating());
        }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, PlayerComp> records = new HashMap<>();

    public CompetitiveManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "competitive.yml");
        load();
    }

    public static String currentSeasonName() {
        LocalDate now = LocalDate.now();
        int m = now.getMonthValue();
        int y = now.getYear();
        if (m >= 3 && m <= 5) return y + " Fresh Season (春)";
        if (m >= 6 && m <= 8) return y + " Sizzle Season (夏)";
        if (m >= 9 && m <= 11) return y + " Drizzle Season (秋)";
        return y + " Chill Season (冬)";
    }

    public PlayerComp comp(Player player) {
        PlayerComp c = records.computeIfAbsent(player.getUniqueId(),
                id -> new PlayerComp(id, player.getName()));
        c.lastName = player.getName();
        return c;
    }

    // ------------------------------------------------------------------
    // Anarchy Challenge (バンカラマッチ：チャレンジ 5勝 / 3敗)
    // ------------------------------------------------------------------

    public int entryFeeFor(Udemae udemae) {
        return switch (udemae.tier()) {
            case C_MINUS, C, C_PLUS -> 30;
            case B_MINUS, B, B_PLUS -> 60;
            case A_MINUS, A, A_PLUS -> 90;
            case S -> 120;
            case S_PLUS -> 160;
        };
    }

    public boolean startChallenge(Player player) {
        PlayerComp c = comp(player);
        if (c.inChallenge) {
            player.sendMessage(Text.error("すでにバンカラチャレンジに挑戦中です（現在 "
                    + c.challengeWins + "勝 " + c.challengeLosses + "敗）。"));
            return false;
        }
        RankManager.Record rec = plugin.ranks() != null ? plugin.ranks().record(player) : null;
        int fee = rec != null ? entryFeeFor(rec.udemae) : 30;
        if (rec != null) {
            rec.udemaePoints = Math.max(0, rec.udemaePoints - fee);
            plugin.ranks().save();
        }
        c.inChallenge = true;
        c.challengeWins = 0;
        c.challengeLosses = 0;
        c.challengeKills = 0;
        c.challengeEntryFee = fee;
        c.xModeEnabled = false;
        save();

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.35f);
        player.sendMessage(Text.success("バンカラマッチ（チャレンジ）を開始しました！（参加費 -" + fee + "p）"));
        player.sendMessage(Text.info("ガチルール（エリア・ヤグラ・ホコ・アサリ）で 5勝 または 3敗 するまで連戦し、一括精算されます！"));
        return true;
    }

    public boolean abortChallenge(Player player) {
        PlayerComp c = comp(player);
        if (!c.inChallenge) {
            player.sendMessage(Text.info("現在はバンカラチャレンジに挑戦していません。"));
            return false;
        }
        c.inChallenge = false;
        c.challengeWins = 0;
        c.challengeLosses = 0;
        c.challengeKills = 0;
        save();
        player.sendMessage(Text.info("バンカラチャレンジを中断しました。"));
        return true;
    }

    public void sendChallengeStatus(Player player) {
        PlayerComp c = comp(player);
        player.sendMessage(Component.text("━━━━ バンカラマッチ（チャレンジ） ━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (!c.inChallenge) {
            RankManager.Record rec = plugin.ranks() != null ? plugin.ranks().record(player) : null;
            int fee = rec != null ? entryFeeFor(rec.udemae) : 30;
            player.sendMessage(Text.info("現在未挑戦です。/spl challenge start で開始できます（参加費 " + fee + "p）。"));
        } else {
            player.sendMessage(Component.text(" 進行状況: ", NamedTextColor.GRAY)
                    .append(Component.text(c.challengeWins + "勝", NamedTextColor.GREEN, TextDecoration.BOLD))
                    .append(Component.text(" / ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(c.challengeLosses + "敗", NamedTextColor.RED, TextDecoration.BOLD))
                    .append(Component.text("  (あと " + (5 - c.challengeWins) + "勝 または " + (3 - c.challengeLosses) + "敗で精算)",
                            NamedTextColor.GRAY)));
        }
    }

    // ------------------------------------------------------------------
    // X Battle (Xマッチ: S+0以上、ルール別Xパワー・計測戦・ランキング)
    // ------------------------------------------------------------------

    public boolean toggleXMode(Player player) {
        RankManager.Record rec = plugin.ranks() != null ? plugin.ranks().record(player) : null;
        if (rec != null && rec.udemae.tier() != Udemae.BaseTier.S_PLUS
                && !player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("Xマッチはウデマエ S+0 以上から参加できます（現在: " + rec.udemae.displayName() + "）。"));
            return false;
        }
        PlayerComp c = comp(player);
        c.xModeEnabled = !c.xModeEnabled;
        if (c.xModeEnabled && c.inChallenge) {
            c.inChallenge = false;
        }
        save();
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, c.xModeEnabled ? 1.6f : 0.8f);
        player.sendMessage(c.xModeEnabled
                ? Text.success("Xマッチモードを ON にしました！ ガチルールの試合が Xパワー に反映されます。")
                : Text.info("Xマッチモードを OFF にしました。"));
        return c.xModeEnabled;
    }

    public void sendXStatus(Player player) {
        PlayerComp c = comp(player);
        player.sendMessage(Component.text("━━━━ Xマッチ [" + currentSeasonName() + "] ━━━━",
                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        player.sendMessage(Text.info("Xマッチ計測モード: " + (c.xModeEnabled ? "ON" : "OFF")
                + "（切替: /spl xmatch enter）"));
        for (RuleType r : ANARCHY_RULES) {
            XRuleRating xr = c.xRating(r);
            String status = xr.calibrated()
                    ? String.format(Locale.ROOT, "Xパワー %.1f (最高 %.1f) [%d勝-%d敗]",
                    xr.power, xr.bestPower, xr.seriesWins, xr.seriesLosses)
                    : "計測中 (" + xr.placementPlayed + "/5試合, " + xr.placementWins + "勝)";
            player.sendMessage(Component.text(" • " + r.displayName() + ": ", r.color(), TextDecoration.BOLD)
                    .append(Component.text(status, NamedTextColor.WHITE)));
        }
        player.sendMessage(Component.text(" ランキング: /spl xmatch top <zones|tower|rainmaker|clam>", NamedTextColor.GRAY));
    }

    public void sendXLeaderboard(CommandSender sender, RuleType rule) {
        RuleType target = (rule != null && rule.isAnarchyObjective()) ? rule : RuleType.SPLAT_ZONES;
        List<PlayerComp> ranked = new ArrayList<>();
        for (PlayerComp c : records.values()) {
            if (c.xRating(target).calibrated()) {
                ranked.add(c);
            }
        }
        ranked.sort(Comparator.comparingDouble((PlayerComp c) -> c.xRating(target).power).reversed());
        sender.sendMessage(Component.text("━━━ Xパワーランキング [" + target.displayName() + " / " + currentSeasonName() + "] ━━━",
                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        if (ranked.isEmpty()) {
            sender.sendMessage(Component.text(" まだ計測完了したプレイヤーがいません。", NamedTextColor.GRAY));
            return;
        }
        for (int i = 0; i < Math.min(10, ranked.size()); i++) {
            PlayerComp c = ranked.get(i);
            XRuleRating xr = c.xRating(target);
            sender.sendMessage(Component.text(" #" + (i + 1) + " ", i < 3 ? NamedTextColor.GOLD : NamedTextColor.GRAY, TextDecoration.BOLD)
                    .append(Component.text(c.lastName, NamedTextColor.WHITE))
                    .append(Component.text(String.format(Locale.ROOT, "  XP %.1f (最高 %.1f)", xr.power, xr.bestPower),
                            NamedTextColor.AQUA)));
        }
    }

    // ------------------------------------------------------------------
    // Match Hook (called from Match.finish() on Anarchy objective rules)
    // ------------------------------------------------------------------

    public void recordAnarchyMatch(PlayerSession session, RuleType rule, boolean won, boolean draw) {
        if (session == null || session.player == null || rule == null || !rule.isAnarchyObjective() || draw) {
            return;
        }
        Player player = session.player;
        PlayerComp c = comp(player);

        // 1. Anarchy Challenge (5W / 3L)
        if (c.inChallenge) {
            if (won) c.challengeWins++;
            else c.challengeLosses++;
            c.challengeKills += session.kills;

            if (c.challengeWins >= 5 || c.challengeLosses >= 3) {
                int payout = CHALLENGE_WIN_PAYOUT[Math.min(5, c.challengeWins)]
                        + Math.min(90, c.challengeKills * 5);
                boolean sweep = c.challengeWins >= 5;
                if (plugin.ranks() != null) {
                    RankManager.Record rec = plugin.ranks().record(player);
                    rec.udemaePoints += payout;
                    plugin.ranks().save();
                }
                if (sweep && plugin.economy() != null) {
                    plugin.economy().addCoins(plugin.economy().wallet(player), 2500L);
                }
                if (player.isOnline()) {
                    player.playSound(player.getLocation(),
                            sweep ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                            0.9f, sweep ? 1.3f : 1.0f);
                    player.sendMessage(Component.text("★ バンカラチャレンジ精算！ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(c.challengeWins + "勝 " + c.challengeLosses + "敗", NamedTextColor.AQUA, TextDecoration.BOLD))
                            .append(Component.text(" → ウデマエポイント +" + payout + "p"
                                    + (sweep ? " & 5勝完走ボーナス +2,500ゲソ！" : ""), NamedTextColor.GREEN)));
                }
                c.inChallenge = false;
                c.challengeWins = 0;
                c.challengeLosses = 0;
                c.challengeKills = 0;
            } else if (player.isOnline()) {
                player.sendMessage(Text.info("バンカラチャレンジ進行中: " + c.challengeWins + "勝 " + c.challengeLosses + "敗"));
            }
        }

        // 2. X Battle (per-rule X Power)
        if (c.xModeEnabled) {
            XRuleRating xr = c.xRating(rule);
            if (!xr.calibrated()) {
                xr.placementPlayed++;
                if (won) xr.placementWins++;
                if (xr.placementPlayed >= 5) {
                    double initialXp = 1550.0 + xr.placementWins * 135.0
                            + Math.min(80.0, session.kills * 6.0 + session.paintedBlocks * 0.08);
                    xr.power = Math.round(initialXp * 10.0) / 10.0;
                    xr.bestPower = Math.max(xr.bestPower, xr.power);
                    if (player.isOnline()) {
                        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.4f);
                        player.sendMessage(Component.text("★ Xマッチ計測完了！ [" + rule.displayName() + "] ",
                                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                                .append(Component.text(String.format(Locale.ROOT, "初期 Xパワー %.1f", xr.power),
                                        NamedTextColor.GOLD, TextDecoration.BOLD)));
                    }
                } else if (player.isOnline()) {
                    player.sendMessage(Text.info("Xマッチ計測戦 [" + rule.displayName() + "]: "
                            + xr.placementPlayed + "/5試合完了（" + xr.placementWins + "勝）"));
                }
            } else {
                if (won) xr.seriesWins++;
                else xr.seriesLosses++;
                if (xr.seriesWins >= 3 || xr.seriesLosses >= 3) {
                    double delta = (xr.seriesWins - xr.seriesLosses) * 32.5
                            + (xr.seriesWins >= 3 ? 20.0 : -15.0);
                    double oldXp = xr.power;
                    xr.power = Math.max(1000.0, Math.round((xr.power + delta) * 10.0) / 10.0);
                    xr.bestPower = Math.max(xr.bestPower, xr.power);
                    if (player.isOnline()) {
                        player.playSound(player.getLocation(),
                                delta >= 0 ? Sound.ENTITY_PLAYER_LEVELUP : Sound.BLOCK_NOTE_BLOCK_BASS,
                                0.85f, delta >= 0 ? 1.45f : 0.75f);
                        player.sendMessage(Component.text("★ Xマッチ精算 [" + rule.displayName() + "] ",
                                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                                .append(Component.text(xr.seriesWins + "勝-" + xr.seriesLosses + "敗 → ", NamedTextColor.WHITE))
                                .append(Component.text(String.format(Locale.ROOT, "XP %.1f → %.1f (%+.1f)",
                                        oldXp, xr.power, xr.power - oldXp),
                                        delta >= 0 ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD)));
                    }
                    xr.seriesWins = 0;
                    xr.seriesLosses = 0;
                } else if (player.isOnline()) {
                    player.sendMessage(Text.info("Xマッチ進行 [" + rule.displayName() + "]: "
                            + xr.seriesWins + "勝-" + xr.seriesLosses + "敗 (XP "
                            + String.format(Locale.ROOT, "%.1f", xr.power) + ")"));
                }
            }
        }
        save();
    }

    // ------------------------------------------------------------------
    // Persistence (competitive.yml)
    // ------------------------------------------------------------------

    public void load() {
        records.clear();
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("competitive.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection sec = data.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection ps = sec.getConfigurationSection(key);
            if (ps == null) continue;
            PlayerComp c = new PlayerComp(uuid, ps.getString("name", null));
            c.inChallenge = ps.getBoolean("in-challenge", false);
            c.challengeWins = ps.getInt("challenge-wins", 0);
            c.challengeLosses = ps.getInt("challenge-losses", 0);
            c.challengeKills = ps.getInt("challenge-kills", 0);
            c.challengeEntryFee = ps.getInt("challenge-fee", 0);
            c.xModeEnabled = ps.getBoolean("x-mode", false);
            for (RuleType r : ANARCHY_RULES) {
                ConfigurationSection xs = ps.getConfigurationSection("x." + r.name());
                if (xs != null) {
                    XRuleRating xr = c.xRating(r);
                    xr.power = xs.getDouble("power", 0.0);
                    xr.bestPower = xs.getDouble("best-power", 0.0);
                    xr.placementPlayed = xs.getInt("placement-played", 0);
                    xr.placementWins = xs.getInt("placement-wins", 0);
                    xr.seriesWins = xs.getInt("series-wins", 0);
                    xr.seriesLosses = xs.getInt("series-losses", 0);
                }
            }
            records.put(uuid, c);
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (PlayerComp c : records.values()) {
            String base = "players." + c.uuid + ".";
            out.set(base + "name", c.lastName);
            out.set(base + "in-challenge", c.inChallenge);
            out.set(base + "challenge-wins", c.challengeWins);
            out.set(base + "challenge-losses", c.challengeLosses);
            out.set(base + "challenge-kills", c.challengeKills);
            out.set(base + "challenge-fee", c.challengeEntryFee);
            out.set(base + "x-mode", c.xModeEnabled);
            for (RuleType r : ANARCHY_RULES) {
                XRuleRating xr = c.xRating(r);
                String xb = base + "x." + r.name() + ".";
                out.set(xb + "power", xr.power);
                out.set(xb + "best-power", xr.bestPower);
                out.set(xb + "placement-played", xr.placementPlayed);
                out.set(xb + "placement-wins", xr.placementWins);
                out.set(xb + "series-wins", xr.seriesWins);
                out.set(xb + "series-losses", xr.seriesLosses);
            }
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("competitive.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
