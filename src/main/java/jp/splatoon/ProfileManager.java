package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages Weapon Freshness (★1-★5 with Weapon Ticket & reward milestones),
 * Achievements & Badges (up to 3 equipped), and Splashtag Nameplates
 * (prefix/suffix titles + plate style + badges), persisted in {@code profiles.yml}.
 */
public final class ProfileManager {

    public static final int[] FRESHNESS_THRESHOLDS = {1000, 3500, 9000, 20000, 45000};

    public enum Achievement {
        FIRST_WIN("first_win", "はじめての勝利", "★", NamedTextColor.YELLOW, "試合で初勝利する"),
        WINS_10("wins_10", "ルーキーウィナー", "☆", NamedTextColor.GREEN, "累計10勝を達成する"),
        WINS_50("wins_50", "歴戦のイカ", "✦", NamedTextColor.AQUA, "累計50勝を達成する"),
        WINS_100("wins_100", "ナワバリの覇者", "👑", NamedTextColor.GOLD, "累計100勝を達成する"),
        PAINT_10K("paint_10k", "塗り見習い", "■", NamedTextColor.GREEN, "累計10,000pt塗装する"),
        PAINT_100K("paint_100k", "インク職人", "◆", NamedTextColor.AQUA, "累計100,000pt塗装する"),
        PAINT_1M("paint_1m", "伝説のペインター", "❖", NamedTextColor.GOLD, "累計1,000,000pt塗装する"),
        KILLS_50("kills_50", "バトルファイター", "⚔", NamedTextColor.RED, "累計50キルを達成する"),
        KILLS_300("kills_300", "バトルマスター", "☠", NamedTextColor.DARK_RED, "累計300キルを達成する"),
        STREAK_4("streak_4", "一網打尽", "⚡", NamedTextColor.GOLD, "1試合で4連続撃破を達成する"),
        SPECIAL_50("special_50", "SPマスター", "✴", NamedTextColor.LIGHT_PURPLE, "スペシャルを累計50回発動する"),
        TURF_25("turf_25", "ナワバリ熟練", "▓", NamedTextColor.YELLOW, "ナワバリバトルで25勝する"),
        ZONES_25("zones_25", "エリアの支配者", "▣", NamedTextColor.AQUA, "ガチエリアで25勝する"),
        TOWER_25("tower_25", "ヤグラの守護神", "▲", NamedTextColor.GOLD, "ガチヤグラで25勝する"),
        RAINMAKER_25("rainmaker_25", "ホコの運び手", "♦", NamedTextColor.RED, "ガチホコで25勝する"),
        CLAM_25("clam_25", "アサリ王", "●", NamedTextColor.LIGHT_PURPLE, "ガチアサリで25勝する");

        private final String id;
        private final String displayName;
        private final String icon;
        private final NamedTextColor color;
        private final String requirement;

        Achievement(String id, String displayName, String icon, NamedTextColor color, String requirement) {
            this.id = id;
            this.displayName = displayName;
            this.icon = icon;
            this.color = color;
            this.requirement = requirement;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }
        public String icon() { return icon; }
        public NamedTextColor color() { return color; }
        public String requirement() { return requirement; }

        public static Achievement byId(String id) {
            if (id == null) return null;
            for (Achievement a : values()) {
                if (a.id.equalsIgnoreCase(id)) return a;
            }
            return null;
        }
    }

    public enum PlateStyle {
        DEFAULT("default", "スタンダード", NamedTextColor.WHITE),
        GOLD("gold", "ゴールド", NamedTextColor.GOLD),
        NEON("neon", "ネオンシアン", NamedTextColor.AQUA),
        MAGENTA("magenta", "マゼンタ", NamedTextColor.LIGHT_PURPLE),
        EMERALD("emerald", "エメラルド", NamedTextColor.GREEN),
        CRIMSON("crimson", "クリムゾン", NamedTextColor.RED);

        private final String id;
        private final String displayName;
        private final NamedTextColor color;

        PlateStyle(String id, String displayName, NamedTextColor color) {
            this.id = id;
            this.displayName = displayName;
            this.color = color;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }
        public NamedTextColor color() { return color; }

        public static PlateStyle byId(String id) {
            if (id == null) return DEFAULT;
            for (PlateStyle p : values()) {
                if (p.id.equalsIgnoreCase(id)) return p;
            }
            return DEFAULT;
        }
    }

    private static final List<String> STARTER_PREFIXES = List.of(
            "かけだしの", "バンカラな", "インクまみれの", "もなか鯖の", "クールな", "ねっ血の"
    );
    private static final List<String> STARTER_SUFFIXES = List.of(
            "ルーキー", "イカタコ", "チャレンジャー", "ペインター", "スプラプレイヤー", "戦士"
    );

    public static final class PlayerProfile {
        public final UUID uuid;
        public String lastName;
        public int totalMatches;
        public int totalWins;
        public long totalPaint;
        public int totalKills;
        public int totalAssists;
        public int totalSpecials;
        public int bestKillStreak;
        public final Map<RuleType, Integer> ruleWins = new java.util.EnumMap<>(RuleType.class);
        public final Map<String, Integer> weaponExp = new LinkedHashMap<>();
        public final Map<String, Integer> weaponWins = new LinkedHashMap<>();
        public final Set<String> unlockedBadges = new LinkedHashSet<>();
        public final Set<String> unlockedPrefixes = new LinkedHashSet<>();
        public final Set<String> unlockedSuffixes = new LinkedHashSet<>();
        public final String[] equippedBadges = new String[3];
        public String titlePrefix = "かけだしの";
        public String titleSuffix = "ルーキー";
        public PlateStyle plateStyle = PlateStyle.DEFAULT;

        PlayerProfile(UUID uuid, String lastName) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
            ensureDefaults();
        }

        public void ensureDefaults() {
            unlockedPrefixes.addAll(STARTER_PREFIXES);
            unlockedSuffixes.addAll(STARTER_SUFFIXES);
            if (titlePrefix == null || titlePrefix.isBlank()) titlePrefix = "かけだしの";
            if (titleSuffix == null || titleSuffix.isBlank()) titleSuffix = "ルーキー";
            if (plateStyle == null) plateStyle = PlateStyle.DEFAULT;
        }

        public int weaponFreshnessStars(String weaponId) {
            int exp = weaponExp.getOrDefault(weaponId, 0);
            int stars = 0;
            for (int th : FRESHNESS_THRESHOLDS) {
                if (exp >= th) stars++;
            }
            return stars;
        }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, PlayerProfile> profiles = new HashMap<>();

    public ProfileManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "profiles.yml");
        load();
    }

    public PlayerProfile profile(Player player) {
        PlayerProfile p = profiles.computeIfAbsent(player.getUniqueId(),
                id -> new PlayerProfile(id, player.getName()));
        p.lastName = player.getName();
        p.ensureDefaults();
        return p;
    }

    public PlayerProfile findByName(String name) {
        if (name == null || name.isBlank()) return null;
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return profile(online);
        for (PlayerProfile p : profiles.values()) {
            if (p.lastName != null && p.lastName.equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    /** Records match performance: updates cumulative stats, weapon freshness (★1-★5), and unlocks achievements. */
    public void recordMatchResult(PlayerSession session, RuleType rule, boolean won) {
        if (session == null || session.player == null) return;
        Player player = session.player;
        PlayerProfile p = profile(player);

        p.totalMatches++;
        if (won) {
            p.totalWins++;
            if (rule != null) {
                p.ruleWins.merge(rule, 1, Integer::sum);
            }
        }
        p.totalPaint += Math.max(0, session.paintedBlocks);
        p.totalKills += Math.max(0, session.kills);
        p.totalAssists += Math.max(0, session.assists);
        p.totalSpecials += Math.max(0, session.specialUses);
        if (session.maxKillStreak > p.bestKillStreak) {
            p.bestKillStreak = session.maxKillStreak;
        }

        // Weapon Freshness EXP
        String wid = session.weapon.id();
        int oldStars = p.weaponFreshnessStars(wid);
        int gained = (won ? 500 : 250) + (int) Math.round(session.paintedBlocks * (won ? 0.5 : 0.4))
                + session.kills * (won ? 35 : 20);
        p.weaponExp.merge(wid, gained, Integer::sum);
        if (won) {
            p.weaponWins.merge(wid, 1, Integer::sum);
        }
        int newStars = p.weaponFreshnessStars(wid);
        if (newStars > oldStars) {
            grantFreshnessRewards(player, p, session.weapon, oldStars, newStars);
        }

        // Check Achievements
        checkAchievements(player, p);
        save();
    }

    private void grantFreshnessRewards(Player player, PlayerProfile p, WeaponType weapon, int oldStars, int newStars) {
        EconomyManager eco = plugin.economy();
        EconomyManager.Wallet w = eco != null ? eco.wallet(player) : null;
        for (int star = oldStars + 1; star <= newStars; star++) {
            String rewardText;
            switch (star) {
                case 1 -> {
                    if (eco != null && w != null) eco.addTickets(w, 1);
                    rewardText = "ブキチケット +1";
                }
                case 2 -> {
                    if (eco != null && w != null) eco.addCoins(w, 1000);
                    p.unlockedBadges.add("weapon_" + weapon.id());
                    rewardText = "+1,000ゲソ & ブキバッジ解放";
                }
                case 3 -> {
                    if (eco != null && w != null) eco.addCoins(w, 2500);
                    p.unlockedPrefixes.add(weapon.displayName() + "愛用の");
                    rewardText = "+2,500ゲソ & 二つ名解放";
                }
                case 4 -> {
                    if (eco != null && w != null) eco.addCoins(w, 5000);
                    p.unlockedBadges.add("weapon_silver_" + weapon.id());
                    rewardText = "+5,000ゲソ & 銀ブキバッジ解放";
                }
                default -> {
                    if (eco != null && w != null) eco.addSeaSnails(w, 1);
                    p.unlockedBadges.add("weapon_gold_" + weapon.id());
                    p.unlockedSuffixes.add(weapon.displayName() + "マスター");
                    rewardText = "スーパーサザエ +1 & 金ブキマスターバッジ解放";
                }
            }
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.35f);
                player.sendMessage(Component.text("★ ブキ熟練度アップ！ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text(weapon.displayName() + " ★" + star, NamedTextColor.AQUA, TextDecoration.BOLD))
                        .append(Component.text("  報酬: " + rewardText, NamedTextColor.GREEN)));
            }
        }
    }

    private void checkAchievements(Player player, PlayerProfile p) {
        tryUnlock(player, p, Achievement.FIRST_WIN, p.totalWins >= 1, "勝利を知った", null);
        tryUnlock(player, p, Achievement.WINS_10, p.totalWins >= 10, null, "ルーキーウィナー");
        tryUnlock(player, p, Achievement.WINS_50, p.totalWins >= 50, "歴戦の", null);
        tryUnlock(player, p, Achievement.WINS_100, p.totalWins >= 100, "伝説の", "覇者");
        tryUnlock(player, p, Achievement.PAINT_10K, p.totalPaint >= 10_000L, "塗り好きな", null);
        tryUnlock(player, p, Achievement.PAINT_100K, p.totalPaint >= 100_000L, null, "インク職人");
        tryUnlock(player, p, Achievement.PAINT_1M, p.totalPaint >= 1_000_000L, "世界を塗る", "ペイントマスター");
        tryUnlock(player, p, Achievement.KILLS_50, p.totalKills >= 50, "好戦的な", null);
        tryUnlock(player, p, Achievement.KILLS_300, p.totalKills >= 300, null, "バトルマスター");
        tryUnlock(player, p, Achievement.STREAK_4, p.bestKillStreak >= 4, "一網打尽の", "アサシン");
        tryUnlock(player, p, Achievement.SPECIAL_50, p.totalSpecials >= 50, "切り札の", "SP使い");
        tryUnlock(player, p, Achievement.TURF_25, p.ruleWins.getOrDefault(RuleType.TURF_WAR, 0) >= 25, "ナワバリの", null);
        tryUnlock(player, p, Achievement.ZONES_25, p.ruleWins.getOrDefault(RuleType.SPLAT_ZONES, 0) >= 25, "エリアの", "支配者");
        tryUnlock(player, p, Achievement.TOWER_25, p.ruleWins.getOrDefault(RuleType.TOWER_CONTROL, 0) >= 25, "ヤグラの", "守護神");
        tryUnlock(player, p, Achievement.RAINMAKER_25, p.ruleWins.getOrDefault(RuleType.RAINMAKER, 0) >= 25, "ホコの", "運び手");
        tryUnlock(player, p, Achievement.CLAM_25, p.ruleWins.getOrDefault(RuleType.CLAM_BLITZ, 0) >= 25, "アサリの", "魔術師");
    }

    private void tryUnlock(Player player, PlayerProfile p, Achievement ach, boolean met,
                           String bonusPrefix, String bonusSuffix) {
        if (!met || p.unlockedBadges.contains(ach.id())) return;
        p.unlockedBadges.add(ach.id());
        if (bonusPrefix != null) p.unlockedPrefixes.add(bonusPrefix);
        if (bonusSuffix != null) p.unlockedSuffixes.add(bonusSuffix);
        if (plugin.economy() != null) {
            plugin.economy().addCoins(plugin.economy().wallet(player), 500L);
        }
        if (player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.5f);
            player.sendMessage(Component.text("🏆 実績解除！ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text(ach.icon() + " " + ach.displayName(), ach.color(), TextDecoration.BOLD))
                    .append(Component.text(" (+500ゲソ & バッジ獲得)", NamedTextColor.GREEN)));
        }
    }

    /** Formats a player's Splashtag Nameplate as a compact styled Component. */
    public Component formatSplashtag(PlayerProfile p) {
        Component line = Component.text("【", p.plateStyle.color())
                .append(Component.text(p.titlePrefix + p.titleSuffix, NamedTextColor.GRAY))
                .append(Component.text("】 ", p.plateStyle.color()))
                .append(Component.text(p.lastName, p.plateStyle.color(), TextDecoration.BOLD));
        StringBuilder badgeIcons = new StringBuilder();
        for (String bid : p.equippedBadges) {
            if (bid == null || bid.isBlank()) continue;
            Achievement a = Achievement.byId(bid);
            if (a != null) {
                badgeIcons.append(" ").append(a.icon());
            } else if (bid.startsWith("weapon_gold_")) {
                badgeIcons.append(" ★5");
            } else if (bid.startsWith("weapon_silver_")) {
                badgeIcons.append(" ★4");
            } else if (bid.startsWith("weapon_")) {
                badgeIcons.append(" ★2");
            }
        }
        if (!badgeIcons.isEmpty()) {
            line = line.append(Component.text(badgeIcons.toString(), NamedTextColor.GOLD, TextDecoration.BOLD));
        }
        return line;
    }

    public void sendProfileView(org.bukkit.command.CommandSender viewer, PlayerProfile p) {
        viewer.sendMessage(Component.text("━━━━━━ ネームプレート ━━━━━━", p.plateStyle.color(), TextDecoration.BOLD));
        viewer.sendMessage(formatSplashtag(p));
        viewer.sendMessage(Component.text(" 戦績: " + p.totalWins + "勝 / " + p.totalMatches + "試合"
                + " | 累計塗り " + p.totalPaint + "p | K" + p.totalKills + " A" + p.totalAssists
                + " | 最大連続撃破 " + p.bestKillStreak, NamedTextColor.WHITE));
        viewer.sendMessage(Component.text(" プレート: " + p.plateStyle.displayName()
                + " | 解放バッジ: " + p.unlockedBadges.size() + "個", NamedTextColor.GRAY));

        // Top 3 freshest weapons
        List<Map.Entry<String, Integer>> top = new ArrayList<>(p.weaponExp.entrySet());
        top.sort(Comparator.comparingInt((Map.Entry<String, Integer> e) -> e.getValue()).reversed());
        if (!top.isEmpty()) {
            StringBuilder wb = new StringBuilder(" 得意ブキ: ");
            for (int i = 0; i < Math.min(3, top.size()); i++) {
                WeaponType wt = WeaponType.byId(top.get(i).getKey());
                String wname = wt != null ? wt.displayName() : top.get(i).getKey();
                int stars = p.weaponFreshnessStars(top.get(i).getKey());
                if (i > 0) wb.append(" / ");
                wb.append(wname).append("(★").append(stars).append(")");
            }
            viewer.sendMessage(Component.text(wb.toString(), NamedTextColor.AQUA));
        }
        viewer.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━", p.plateStyle.color()));
    }

    // ------------------------------------------------------------------
    // Persistence (profiles.yml)
    // ------------------------------------------------------------------

    public void load() {
        profiles.clear();
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("profiles.yml を読み込めませんでした: " + ex.getMessage());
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
            PlayerProfile p = new PlayerProfile(uuid, ps.getString("name", null));
            p.totalMatches = ps.getInt("total-matches", 0);
            p.totalWins = ps.getInt("total-wins", 0);
            p.totalPaint = ps.getLong("total-paint", 0L);
            p.totalKills = ps.getInt("total-kills", 0);
            p.totalAssists = ps.getInt("total-assists", 0);
            p.totalSpecials = ps.getInt("total-specials", 0);
            p.bestKillStreak = ps.getInt("best-kill-streak", 0);
            p.titlePrefix = ps.getString("title-prefix", "かけだしの");
            p.titleSuffix = ps.getString("title-suffix", "ルーキー");
            p.plateStyle = PlateStyle.byId(ps.getString("plate-style", "default"));
            p.unlockedBadges.addAll(ps.getStringList("unlocked-badges"));
            p.unlockedPrefixes.addAll(ps.getStringList("unlocked-prefixes"));
            p.unlockedSuffixes.addAll(ps.getStringList("unlocked-suffixes"));
            List<String> eq = ps.getStringList("equipped-badges");
            for (int i = 0; i < Math.min(3, eq.size()); i++) {
                p.equippedBadges[i] = eq.get(i).isBlank() ? null : eq.get(i);
            }
            ConfigurationSection rw = ps.getConfigurationSection("rule-wins");
            if (rw != null) {
                for (String rk : rw.getKeys(false)) {
                    try {
                        p.ruleWins.put(RuleType.valueOf(rk), rw.getInt(rk, 0));
                    } catch (IllegalArgumentException ignored) {}
                }
            }
            ConfigurationSection we = ps.getConfigurationSection("weapon-exp");
            if (we != null) {
                for (String wk : we.getKeys(false)) {
                    p.weaponExp.put(wk, we.getInt(wk, 0));
                }
            }
            ConfigurationSection ww = ps.getConfigurationSection("weapon-wins");
            if (ww != null) {
                for (String wk : ww.getKeys(false)) {
                    p.weaponWins.put(wk, ww.getInt(wk, 0));
                }
            }
            p.ensureDefaults();
            profiles.put(uuid, p);
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (PlayerProfile p : profiles.values()) {
            String base = "players." + p.uuid + ".";
            out.set(base + "name", p.lastName);
            out.set(base + "total-matches", p.totalMatches);
            out.set(base + "total-wins", p.totalWins);
            out.set(base + "total-paint", p.totalPaint);
            out.set(base + "total-kills", p.totalKills);
            out.set(base + "total-assists", p.totalAssists);
            out.set(base + "total-specials", p.totalSpecials);
            out.set(base + "best-kill-streak", p.bestKillStreak);
            out.set(base + "title-prefix", p.titlePrefix);
            out.set(base + "title-suffix", p.titleSuffix);
            out.set(base + "plate-style", p.plateStyle.id());
            out.set(base + "unlocked-badges", new ArrayList<>(p.unlockedBadges));
            out.set(base + "unlocked-prefixes", new ArrayList<>(p.unlockedPrefixes));
            out.set(base + "unlocked-suffixes", new ArrayList<>(p.unlockedSuffixes));
            List<String> eq = new ArrayList<>(3);
            for (int i = 0; i < 3; i++) {
                eq.add(p.equippedBadges[i] == null ? "" : p.equippedBadges[i]);
            }
            out.set(base + "equipped-badges", eq);
            for (Map.Entry<RuleType, Integer> e : p.ruleWins.entrySet()) {
                out.set(base + "rule-wins." + e.getKey().name(), e.getValue());
            }
            for (Map.Entry<String, Integer> e : p.weaponExp.entrySet()) {
                out.set(base + "weapon-exp." + e.getKey(), e.getValue());
            }
            for (Map.Entry<String, Integer> e : p.weaponWins.entrySet()) {
                out.set(base + "weapon-wins." + e.getKey(), e.getValue());
            }
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("profiles.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
