package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Splatoon 3 style Rank (Level + EXP + Prestige ★) and Udemae (C-..S+50, Udemae Points,
 * Promotion Battles, Gold/Silver Match Awards, and Leaderboards), persisted in ranks.yml.
 */
public final class RankManager {

    public static final int MAX_LEVEL = 99;
    public static final int PROMOTION_WINS_NEEDED = 3;
    public static final int PROMOTION_LOSSES_LIMIT = 3;

    public enum MatchOutcome {
        WIN, LOSS, DRAW
    }

    public enum LeaderboardKind {
        UDEMAE("ウデマエ"),
        RANK("ランク"),
        WINS("勝利数"),
        PAINT("総塗り数");

        private final String displayName;

        LeaderboardKind(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public static LeaderboardKind parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return UDEMAE;
            }
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "rank", "level", "lv", "ランク" -> RANK;
                case "wins", "win", "勝利", "勝利数" -> WINS;
                case "paint", "turf", "塗り", "塗り数" -> PAINT;
                default -> UDEMAE;
            };
        }
    }

    public record Award(String title, boolean gold) {
        public String formatted() {
            return (gold ? "★[金] " : "☆[銀] ") + title;
        }
    }

    public static final class Record {
        public final UUID uuid;
        public String lastName;
        public int level = 1;
        public int prestige = 0;
        public int exp = 0;

        public Udemae udemae = Udemae.INITIAL;
        public int udemaePoints = 0;
        public boolean inPromotion = false;
        public int promoWins = 0;
        public int promoLosses = 0;

        public int wins = 0;
        public int losses = 0;
        public int draws = 0;
        public int winStreak = 0;
        public int bestWinStreak = 0;
        public int totalKills = 0;
        public int totalDeaths = 0;
        public long totalPainted = 0L;
        public int goldMedals = 0;
        public int silverMedals = 0;

        private Record(UUID uuid, String lastName) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
        }

        public String rankLabel() {
            return prestige > 0 ? "★" + prestige + " Lv." + level : "Lv." + level;
        }

        /** Cumulative rank (Lv.1..99, ★1 Lv.1 = 100...) so prestige never re-locks weapons. */
        public int effectiveRank() {
            return prestige * MAX_LEVEL + level;
        }

        public int totalMatches() {
            return wins + losses + draws;
        }

        public double winRate() {
            int decided = wins + losses;
            return decided <= 0 ? 0.0 : wins * 100.0 / decided;
        }

        public double kdRatio() {
            return totalDeaths <= 0 ? totalKills : (double) totalKills / totalDeaths;
        }

        public int expNeededForNextLevel() {
            return RankManager.expForNextLevel(level);
        }

        /** Composite rating used for team balancing and leaderboards. */
        public long ratingScore() {
            return udemae.order() * 100_000L + (inPromotion ? 50_000L : 0L) + udemaePoints;
        }

        public long rankSortScore() {
            return prestige * 100_000_000L + level * 1_000_000L + exp;
        }
    }

    private final SplatoonPlugin plugin;
    private Settings settings;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, Record> records = new HashMap<>();

    public RankManager(SplatoonPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.file = new File(plugin.getDataFolder(), "ranks.yml");
        load();
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
    }

    public void load() {
        records.clear();
        if (!file.exists()) {
            return;
        }
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("ranks.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) {
            return;
        }
        for (String key : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection sec = players.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            Record rec = new Record(uuid, sec.getString("name", key.substring(0, 8)));
            rec.level = Math.max(1, Math.min(MAX_LEVEL, sec.getInt("level", 1)));
            rec.prestige = Math.max(0, sec.getInt("prestige", 0));
            rec.exp = Math.max(0, sec.getInt("exp", 0));
            Udemae parsed = Udemae.parse(sec.getString("udemae", "C-"));
            rec.udemae = parsed == null ? Udemae.INITIAL : parsed;
            rec.udemaePoints = sec.getInt("udemae-points", 0);
            rec.inPromotion = sec.getBoolean("in-promotion", false);
            rec.promoWins = Math.max(0, sec.getInt("promo-wins", 0));
            rec.promoLosses = Math.max(0, sec.getInt("promo-losses", 0));
            rec.wins = Math.max(0, sec.getInt("wins", 0));
            rec.losses = Math.max(0, sec.getInt("losses", 0));
            rec.draws = Math.max(0, sec.getInt("draws", 0));
            rec.winStreak = Math.max(0, sec.getInt("win-streak", 0));
            rec.bestWinStreak = Math.max(0, sec.getInt("best-win-streak", 0));
            rec.totalKills = Math.max(0, sec.getInt("kills", 0));
            rec.totalDeaths = Math.max(0, sec.getInt("deaths", 0));
            rec.totalPainted = Math.max(0L, sec.getLong("painted", 0L));
            rec.goldMedals = Math.max(0, sec.getInt("gold-medals", 0));
            rec.silverMedals = Math.max(0, sec.getInt("silver-medals", 0));
            records.put(uuid, rec);
        }
    }

    public void save() {
        for (Record rec : records.values()) {
            writeRecord(rec);
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("ranks.yml を保存できませんでした: " + ex.getMessage());
        }
    }

    private void writeRecord(Record rec) {
        String base = "players." + rec.uuid + ".";
        data.set(base + "name", rec.lastName);
        data.set(base + "level", rec.level);
        data.set(base + "prestige", rec.prestige);
        data.set(base + "exp", rec.exp);
        data.set(base + "udemae", rec.udemae.displayName());
        data.set(base + "udemae-points", rec.udemaePoints);
        data.set(base + "in-promotion", rec.inPromotion);
        data.set(base + "promo-wins", rec.promoWins);
        data.set(base + "promo-losses", rec.promoLosses);
        data.set(base + "wins", rec.wins);
        data.set(base + "losses", rec.losses);
        data.set(base + "draws", rec.draws);
        data.set(base + "win-streak", rec.winStreak);
        data.set(base + "best-win-streak", rec.bestWinStreak);
        data.set(base + "kills", rec.totalKills);
        data.set(base + "deaths", rec.totalDeaths);
        data.set(base + "painted", rec.totalPainted);
        data.set(base + "gold-medals", rec.goldMedals);
        data.set(base + "silver-medals", rec.silverMedals);
    }

    public Record record(Player player) {
        Record rec = records.computeIfAbsent(player.getUniqueId(),
                id -> new Record(id, plugin.bedrock().displayName(player)));
        rec.lastName = plugin.bedrock().displayName(player);
        return rec;
    }

    public Record record(UUID uuid) {
        return records.get(uuid);
    }

    /**
     * Read-only view of already loaded records. This method never creates player data.
     * Callers must copy required fields on the server thread before exposing them elsewhere.
     */
    public Map<UUID, Record> records() {
        return Collections.unmodifiableMap(records);
    }

    public Record findByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return record(online);
        }
        for (Record rec : records.values()) {
            if (rec.lastName.equalsIgnoreCase(name)) {
                return rec;
            }
        }
        return null;
    }

    public int effectiveRank(Player player) {
        if (player == null) {
            return 1;
        }
        return record(player).effectiveRank();
    }

    /** True when rank-based weapon lock is actively enforced for {@code player}. */
    public boolean isWeaponLockActive(Player player) {
        if (!settings.rankEnabled || !settings.rankWeaponLock) {
            return false;
        }
        return player == null || !player.hasPermission("splatoon.unlockall");
    }

    /** Returns true if {@code player} meets the required rank (or lock is disabled / bypassed). */
    public boolean canUseWeapon(Player player, WeaponType weapon) {
        if (weapon == null) {
            return false;
        }
        if (!isWeaponLockActive(player)) {
            return true;
        }
        return effectiveRank(player) >= weapon.requiredRank();
    }

    /** Counts how many weapons in {@code category} (or all 181 if null) are unlocked for {@code player}. */
    public int unlockedWeaponCount(Player player, WeaponCategory category) {
        List<WeaponType> list = WeaponType.inCategory(category);
        if (!isWeaponLockActive(player)) {
            return list.size();
        }
        int rank = effectiveRank(player);
        int count = 0;
        for (WeaponType w : list) {
            if (rank >= w.requiredRank()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Official Splatoon 3 Rank EXP table (Lv.1->2 = 2,000, Lv.2->3 = 3,000 ... Lv.50+ = 100,000).
     */
    private static final int[] EARLY_LEVEL_EXP = {
            2000,  // Lv.1 -> 2
            3000,  // Lv.2 -> 3
            4000,  // Lv.3 -> 4
            5000,  // Lv.4 -> 5
            6000,  // Lv.5 -> 6
            7000,  // Lv.6 -> 7
            8500,  // Lv.7 -> 8
            10000, // Lv.8 -> 9
            12000  // Lv.9 -> 10
    };

    public static int expForNextLevel(int level) {
        if (level < 1) {
            return EARLY_LEVEL_EXP[0];
        }
        if (level <= EARLY_LEVEL_EXP.length) {
            return EARLY_LEVEL_EXP[level - 1];
        }
        if (level < 20) {
            return 15000 + (level - 10) * 1500; // 15,000 .. 28,500
        }
        if (level < 30) {
            return 30000 + (level - 20) * 2500; // 30,000 .. 52,500
        }
        if (level < 50) {
            return 55000 + (level - 30) * 2250; // 55,000 .. 97,750
        }
        return 100000; // Official Splatoon 3 cap (Lv.50+)
    }

    // ------------------------------------------------------------------
    // Match completion processing (EXP, Udemae Points, Awards, Promotion)
    // ------------------------------------------------------------------

    public void processMatch(Match match, double orangePercent, double bluePercent) {
        if (!settings.rankEnabled || match == null || match.sessions().isEmpty()) {
            return;
        }
        int orangeCount = 0;
        int blueCount = 0;
        for (PlayerSession s : match.sessions().values()) {
            if (s.team == GameTeam.ORANGE) orangeCount++;
            else blueCount++;
        }
        boolean soloMatch = (orangeCount == 0 || blueCount == 0);
        if (soloMatch && !settings.rankAllowSoloProgress) {
            for (PlayerSession s : match.sessions().values()) {
                if (s.player.isOnline()) {
                    s.player.sendMessage(Text.info("相手チームが不在のため、ランク・ウデマエは変動しませんでした。"));
                }
            }
            return;
        }

        boolean draw = Math.abs(orangePercent - bluePercent) < 0.05;
        GameTeam winner = draw ? null : (orangePercent > bluePercent ? GameTeam.ORANGE : GameTeam.BLUE);

        Map<UUID, List<Award>> awardsByPlayer = computeAwards(match.sessions());

        boolean applyUdemae = match.matchMode() == PrivateMatchManager.MatchMode.ANARCHY
                || (match.matchMode() == PrivateMatchManager.MatchMode.REGULAR && settings.rankUdemaeInTurfWar);
        for (PlayerSession session : match.sessions().values()) {
            MatchOutcome outcome;
            if (draw) {
                outcome = MatchOutcome.DRAW;
            } else if (session.team == winner) {
                outcome = MatchOutcome.WIN;
            } else {
                outcome = MatchOutcome.LOSS;
            }
            List<Award> awards = awardsByPlayer.getOrDefault(session.uuid, List.of());
            applyMatchResult(session, outcome, awards, applyUdemae);
        }
        save();
    }

    /** Computes up to 3 Splatoon-3 style Gold/Silver match awards per player. */
    private Map<UUID, List<Award>> computeAwards(Map<UUID, PlayerSession> sessions) {
        Map<UUID, List<Award>> result = new HashMap<>();
        int maxPaint = 0;
        int maxKills = 0;
        int maxSpecials = 0;
        int minDeaths = Integer.MAX_VALUE;
        for (PlayerSession s : sessions.values()) {
            if (s.paintedBlocks > maxPaint) maxPaint = s.paintedBlocks;
            if (s.kills > maxKills) maxKills = s.kills;
            if (s.specialUses > maxSpecials) maxSpecials = s.specialUses;
            if (s.deaths < minDeaths) minDeaths = s.deaths;
        }
        for (PlayerSession s : sessions.values()) {
            List<Award> list = new ArrayList<>();
            // 1. Paint Award
            if (s.paintedBlocks > 0 && s.paintedBlocks == maxPaint) {
                list.add(new Award("塗りポイント No.1", true));
            } else if (s.paintedBlocks >= 40) {
                list.add(new Award("塗り貢献", false));
            }
            // 2. Battle (Kills) Award
            if (s.kills > 0 && s.kills == maxKills) {
                list.add(new Award("バトル No.1", true));
            } else if (s.kills >= 2) {
                list.add(new Award("とどめアシスト", false));
            }
            // 3. Survival / Special Awards (cap at 3 medals like Splatoon 3)
            if (list.size() < 3 && s.deaths == minDeaths && (s.paintedBlocks > 0 || s.kills > 0)) {
                list.add(new Award("生存力 No.1", s.deaths == 0));
            }
            if (list.size() < 3 && s.specialUses > 0 && s.specialUses == maxSpecials) {
                list.add(new Award("スペシャル発動 No.1", true));
            }
            if (list.size() > 3) {
                list = list.subList(0, 3);
            }
            result.put(s.uuid, list);
        }
        return result;
    }

    private void applyMatchResult(PlayerSession session, MatchOutcome outcome,
                                  List<Award> awards, boolean applyUdemae) {
        Record rec = record(session.player);
        rec.totalKills += session.kills;
        rec.totalDeaths += session.deaths;
        rec.totalPainted += session.paintedBlocks;

        int gold = 0;
        int silver = 0;
        for (Award a : awards) {
            if (a.gold()) gold++;
            else silver++;
        }
        rec.goldMedals += gold;
        rec.silverMedals += silver;

        switch (outcome) {
            case WIN -> {
                rec.wins++;
                rec.winStreak++;
                if (rec.winStreak > rec.bestWinStreak) {
                    rec.bestWinStreak = rec.winStreak;
                }
            }
            case LOSS -> {
                rec.losses++;
                rec.winStreak = 0;
            }
            case DRAW -> rec.draws++;
        }

        // 1. EXP & Player Rank (Official Splatoon 3 Turf War pacing: ~800 base + up to 500 turf + 600 win bonus)
        int baseExp = switch (outcome) {
            case WIN -> settings.rankWinExp;
            case LOSS -> settings.rankLoseExp;
            case DRAW -> (settings.rankWinExp + settings.rankLoseExp) / 2;
        };
        int paintExp = Math.min(500, session.paintedBlocks * 2);
        int killExp = Math.min(120, session.kills * 20);
        int medalExp = gold * 60 + silver * 20;
        int gainedExp = baseExp + paintExp + killExp + medalExp;
        int oldEffectiveRank = rec.effectiveRank();
        int levelUps = addExpInternal(rec, gainedExp);
        int newEffectiveRank = rec.effectiveRank();

        // 2. Udemae Points & Promotion Battle (Gachi Match only; unchanged in Turf War unless configured)
        int medalPts = gold * settings.rankGoldMedalPoints + silver * settings.rankSilverMedalPoints;
        String udemaeSummary = null;
        Udemae promotedTo = null;
        boolean promoFailed = false;
        boolean enteredPromo = false;

        if (applyUdemae) {
            if (rec.inPromotion) {
                if (outcome == MatchOutcome.WIN) {
                    rec.promoWins++;
                    if (rec.promoWins >= PROMOTION_WINS_NEEDED) {
                        Udemae before = rec.udemae;
                        rec.udemae = rec.udemae.next();
                        rec.udemaePoints = 0;
                        rec.inPromotion = false;
                        rec.promoWins = 0;
                        rec.promoLosses = 0;
                        promotedTo = rec.udemae;
                        udemaeSummary = "昇格戦クリア！ " + before.displayName() + " → " + rec.udemae.displayName();
                    } else {
                        udemaeSummary = "昇格戦 勝利！ (" + rec.promoWins + "勝 " + rec.promoLosses + "敗 / 3勝で昇格)";
                    }
                } else if (outcome == MatchOutcome.LOSS) {
                    rec.promoLosses++;
                    if (rec.promoLosses >= PROMOTION_LOSSES_LIMIT) {
                        rec.inPromotion = false;
                        rec.promoWins = 0;
                        rec.promoLosses = 0;
                        // Return to 70% of the threshold so the player can quickly retry.
                        rec.udemaePoints = (int) Math.round(rec.udemae.pointsToNext() * 0.70);
                        promoFailed = true;
                        udemaeSummary = "昇格戦失敗... (" + rec.udemae.displayName() + " " + rec.udemaePoints + "p に戻りました)";
                    } else {
                        udemaeSummary = "昇格戦 敗北 (" + rec.promoWins + "勝 " + rec.promoLosses + "敗 / 3敗で終了)";
                    }
                } else {
                    udemaeSummary = "昇格戦 引き分け (" + rec.promoWins + "勝 " + rec.promoLosses + "敗)";
                }
            } else {
                int delta;
                if (outcome == MatchOutcome.WIN) {
                    delta = settings.rankWinPoints + medalPts;
                } else if (outcome == MatchOutcome.DRAW) {
                    delta = settings.rankDrawPoints + medalPts;
                } else {
                    delta = -rec.udemae.lossPenalty() + medalPts;
                }
                rec.udemaePoints += delta;
                if (!settings.rankAllowNegativePoints && rec.udemaePoints < 0) {
                    rec.udemaePoints = 0;
                }

                String sign = delta >= 0 ? "+" + delta : String.valueOf(delta);
                int needed = rec.udemae.pointsToNext();

                if (!rec.udemae.isMax() && rec.udemaePoints >= needed) {
                    if (settings.rankPromotionSeriesEnabled && rec.udemae.requiresPromotion()) {
                        rec.udemaePoints = needed;
                        rec.inPromotion = true;
                        rec.promoWins = 0;
                        rec.promoLosses = 0;
                        enteredPromo = true;
                        udemaeSummary = rec.udemae.displayName() + " " + rec.udemaePoints + "/" + needed + "p (" + sign
                                + "p) → 【昇格戦に突入！】";
                    } else {
                        Udemae before = rec.udemae;
                        while (!rec.udemae.isMax() && rec.udemaePoints >= rec.udemae.pointsToNext()) {
                            if (settings.rankPromotionSeriesEnabled && rec.udemae.requiresPromotion()) {
                                rec.udemaePoints = rec.udemae.pointsToNext();
                                rec.inPromotion = true;
                                rec.promoWins = 0;
                                rec.promoLosses = 0;
                                enteredPromo = true;
                                break;
                            }
                            rec.udemaePoints -= rec.udemae.pointsToNext();
                            rec.udemae = rec.udemae.next();
                            promotedTo = rec.udemae;
                        }
                        udemaeSummary = before.displayName() + " → " + rec.udemae.displayName()
                                + " (" + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p, " + sign + "p)";
                    }
                } else {
                    udemaeSummary = rec.udemae.displayName() + " " + rec.udemaePoints + "/" + needed + "p (" + sign + "p)";
                }
            }
        }

        // 3. Player notifications
        Player player = session.player;
        if (!player.isOnline()) {
            return;
        }
        if (!awards.isEmpty()) {
            StringBuilder sb = new StringBuilder("表彰: ");
            for (int i = 0; i < awards.size(); i++) {
                if (i > 0) sb.append(" / ");
                sb.append(awards.get(i).formatted());
            }
            player.sendMessage(Component.text("[スプラ] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .append(Component.text(sb.toString(), NamedTextColor.GOLD)));
        }
        player.sendMessage(Text.info("ランク " + rec.rankLabel() + " (+" + gainedExp + " EXP / "
                + rec.exp + "/" + rec.expNeededForNextLevel() + ")"));
        if (udemaeSummary != null) {
            player.sendMessage(Text.info("ガチウデマエ: " + udemaeSummary));
        }
        if (plugin.economy() != null) {
            plugin.economy().awardMatchResults(session, outcome, gold, silver, levelUps);
        }

        if (levelUps > 0) {
            player.sendMessage(Text.success("ランクアップ！ " + rec.rankLabel() + " になりました！"));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
            if (settings.rankWeaponLock) {
                List<WeaponType> unlocked = WeaponType.newlyUnlocked(oldEffectiveRank, newEffectiveRank);
                if (!unlocked.isEmpty()) {
                    String preview = unlocked.stream()
                            .limit(5)
                            .map(WeaponType::displayName)
                            .collect(java.util.stream.Collectors.joining(" / "));
                    String extra = unlocked.size() > 5 ? " ほか" + (unlocked.size() - 5) + "種" : "";
                    player.sendMessage(Component.text("[スプラ] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                            .append(Component.text("新ブキ解放 (" + unlocked.size() + "種): ", NamedTextColor.GREEN, TextDecoration.BOLD))
                            .append(Component.text(preview + extra, NamedTextColor.YELLOW)));
                }
            }
        }
        if (promotedTo != null) {
            player.showTitle(Title.title(
                    Component.text("ウデマエアップ！", NamedTextColor.GOLD, TextDecoration.BOLD),
                    Component.text(promotedTo.displayName() + " に昇格！", promotedTo.color(), TextDecoration.BOLD),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(500))));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            Bukkit.broadcast(Text.success(rec.lastName + " がウデマエ " + promotedTo.displayName() + " に昇格しました！"));
        } else if (enteredPromo) {
            player.sendMessage(Text.success("昇格戦に突入しました！ 3敗する前に3勝すると "
                    + rec.udemae.next().displayName() + " に昇格します！"));
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.4f);
        } else if (promoFailed) {
            player.sendMessage(Text.error("昇格戦に失敗しました。ポイントを貯めて再挑戦しましょう！"));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
        }
    }

    private int addExpInternal(Record rec, int amount) {
        if (amount <= 0) {
            return 0;
        }
        int ups = 0;
        rec.exp += amount;
        while (rec.exp >= rec.expNeededForNextLevel()) {
            rec.exp -= rec.expNeededForNextLevel();
            if (rec.level >= MAX_LEVEL) {
                rec.level = 1;
                rec.prestige++;
            } else {
                rec.level++;
            }
            ups++;
        }
        return ups;
    }

    // ------------------------------------------------------------------
    // Admin helpers & Leaderboards
    // ------------------------------------------------------------------

    public void setUdemae(Record rec, Udemae udemae) {
        rec.udemae = udemae;
        rec.udemaePoints = 0;
        rec.inPromotion = false;
        rec.promoWins = 0;
        rec.promoLosses = 0;
        save();
    }

    public void addPoints(Record rec, int delta) {
        rec.udemaePoints += delta;
        if (!settings.rankAllowNegativePoints && rec.udemaePoints < 0) {
            rec.udemaePoints = 0;
        }
        while (!rec.udemae.isMax() && rec.udemaePoints >= rec.udemae.pointsToNext()) {
            if (settings.rankPromotionSeriesEnabled && rec.udemae.requiresPromotion()) {
                rec.udemaePoints = rec.udemae.pointsToNext();
                rec.inPromotion = true;
                break;
            }
            rec.udemaePoints -= rec.udemae.pointsToNext();
            rec.udemae = rec.udemae.next();
        }
        save();
    }

    public int addExp(Record rec, int amount) {
        int ups = addExpInternal(rec, amount);
        save();
        return ups;
    }

    public void setLevel(Record rec, int level, int prestige) {
        rec.level = Math.max(1, Math.min(MAX_LEVEL, level));
        rec.prestige = Math.max(0, prestige);
        rec.exp = 0;
        save();
    }

    public void resetRecord(Record rec) {
        rec.level = 1;
        rec.prestige = 0;
        rec.exp = 0;
        rec.udemae = Udemae.INITIAL;
        rec.udemaePoints = 0;
        rec.inPromotion = false;
        rec.promoWins = 0;
        rec.promoLosses = 0;
        rec.wins = 0;
        rec.losses = 0;
        rec.draws = 0;
        rec.winStreak = 0;
        rec.bestWinStreak = 0;
        rec.totalKills = 0;
        rec.totalDeaths = 0;
        rec.totalPainted = 0L;
        rec.goldMedals = 0;
        rec.silverMedals = 0;
        save();
    }

    public List<Record> leaderboard(LeaderboardKind kind, int limit) {
        List<Record> all = new ArrayList<>(records.values());
        Comparator<Record> cmp = switch (kind) {
            case UDEMAE -> Comparator.comparingLong(Record::ratingScore).reversed()
                    .thenComparingInt(r -> -r.wins);
            case RANK -> Comparator.comparingLong(Record::rankSortScore).reversed();
            case WINS -> Comparator.comparingInt((Record r) -> r.wins).reversed()
                    .thenComparingLong(r -> -r.ratingScore());
            case PAINT -> Comparator.comparingLong((Record r) -> r.totalPainted).reversed();
        };
        all.sort(cmp);
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    public long ratingForTeamBalance(UUID uuid) {
        Record rec = records.get(uuid);
        if (rec == null) {
            return 0L;
        }
        return settings.rankUdemaeInTurfWar ? rec.ratingScore() : rec.rankSortScore();
    }

    public static String progressBar(int current, int max, int width) {
        if (max <= 0) return "█".repeat(width);
        double ratio = Math.max(0.0, Math.min(1.0, (double) current / max));
        int filled = (int) Math.round(ratio * width);
        return "█".repeat(filled) + "░".repeat(width - filled);
    }
}
