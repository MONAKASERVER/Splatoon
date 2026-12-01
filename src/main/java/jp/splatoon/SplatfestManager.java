package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Splatoon 3 Splatfest System (フェス):
 * <ul>
 *   <li>3-faction theme & voting ({@code /spl fest vote <1|2|3>})</li>
 *   <li>Phases: SNEAK_PEEK (ヨビ祭) -> ACTIVE (本祭) -> HALFTIME (中間発表) -> Final Results</li>
 *   <li>Conch Shells (ホラガイ) & Splatfest Shell-Out Gacha ({@code /spl fest gacha})</li>
 *   <li>10x / 100x / 333x Multiplier Battles, Clout (こうけん度), Fest Ranks, and Super Sea Snail payouts</li>
 * </ul>
 * Persisted in {@code splatfest.yml}.
 */
public final class SplatfestManager {

    public enum Phase {
        INACTIVE("未開催", NamedTextColor.GRAY),
        SNEAK_PEEK("ヨビ祭", NamedTextColor.AQUA),
        ACTIVE("フェス本祭", NamedTextColor.GOLD),
        HALFTIME("中間発表後（トリカラ解禁）", NamedTextColor.LIGHT_PURPLE);

        private final String displayName;
        private final NamedTextColor color;

        Phase(String displayName, NamedTextColor color) {
            this.displayName = displayName;
            this.color = color;
        }

        public String displayName() { return displayName; }
        public NamedTextColor color() { return color; }
    }

    private static final NamedTextColor[] FACTION_COLORS = {
            NamedTextColor.AQUA, NamedTextColor.GOLD, NamedTextColor.LIGHT_PURPLE
    };

    private static final String[] FEST_RANKS = {
            "ふつう", "まこと", "スーパー", "カリスマ", "えいえん"
    };
    private static final int[] FEST_RANK_POINTS = {0, 100, 350, 850, 1850};

    public static final class Voter {
        public final UUID uuid;
        public String lastName;
        public int faction; // 0, 1, or 2
        public int festPoints;
        public long clout;
        public int conchShells;
        public int totalConchEarned;

        Voter(UUID uuid, String lastName, int faction) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
            this.faction = Math.max(0, Math.min(2, faction));
        }

        public int rankIndex() {
            int idx = 0;
            for (int i = 0; i < FEST_RANK_POINTS.length; i++) {
                if (festPoints >= FEST_RANK_POINTS[i]) idx = i;
            }
            return idx;
        }

        public String rankTitle(String factionName) {
            return FEST_RANKS[rankIndex()] + "の" + factionName + "派";
        }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();

    private Phase phase = Phase.INACTIVE;
    private String theme = "";
    private final String[] factions = {"勢力A", "勢力B", "勢力C"};
    private final Map<UUID, Voter> voters = new HashMap<>();
    private int currentMatchMultiplier = 1;

    public SplatfestManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "splatfest.yml");
        load();
    }

    public Phase phase() { return phase; }
    public boolean isRunning() { return phase != Phase.INACTIVE; }
    public int currentMatchMultiplier() { return currentMatchMultiplier; }

    public void startFest(String theme, String f1, String f2, String f3) {
        this.theme = theme;
        this.factions[0] = f1;
        this.factions[1] = f2;
        this.factions[2] = f3;
        this.phase = Phase.SNEAK_PEEK;
        this.voters.clear();
        this.currentMatchMultiplier = 1;
        save();

        Bukkit.broadcast(Component.text("━━━━━━━━ フェス開催決定（ヨビ祭） ━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        Bukkit.broadcast(Component.text(" お題: ", NamedTextColor.GRAY)
                .append(Component.text(theme, NamedTextColor.YELLOW, TextDecoration.BOLD)));
        Bukkit.broadcast(Component.text(" [1] " + f1, FACTION_COLORS[0], TextDecoration.BOLD)
                .append(Component.text("  vs  ", NamedTextColor.DARK_GRAY))
                .append(Component.text("[2] " + f2, FACTION_COLORS[1], TextDecoration.BOLD))
                .append(Component.text("  vs  ", NamedTextColor.DARK_GRAY))
                .append(Component.text("[3] " + f3, FACTION_COLORS[2], TextDecoration.BOLD)));
        Bukkit.broadcast(Text.info("/spl fest vote <1|2|3> で勢力に投票し、試合でホラガイを集めよう！"));
    }

    public void setPhase(Phase next) {
        if (phase == Phase.INACTIVE && next != Phase.INACTIVE) {
            return;
        }
        this.phase = next;
        save();
        if (next == Phase.ACTIVE) {
            Bukkit.broadcast(Component.text("★ フェス本祭スタート！ お題「" + theme + "」 — 10倍・100倍・333倍マッチ解禁！",
                    NamedTextColor.GOLD, TextDecoration.BOLD));
        } else if (next == Phase.HALFTIME) {
            int leader = leadingFactionByClout();
            Bukkit.broadcast(Component.text("★ フェス中間発表！ 暫定1位は ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                    .append(Component.text("「" + factions[leader] + "」", FACTION_COLORS[leader], TextDecoration.BOLD))
                    .append(Component.text("！ トリカラバトル解禁！", NamedTextColor.YELLOW, TextDecoration.BOLD)));
        }
    }

    public boolean vote(Player player, int factionIndex) {
        if (phase == Phase.INACTIVE) {
            player.sendMessage(Text.error("現在フェスは開催されていません。"));
            return false;
        }
        if (factionIndex < 0 || factionIndex > 2) {
            player.sendMessage(Text.error("勢力番号は 1 / 2 / 3 で指定してください。"));
            return false;
        }
        if (voters.containsKey(player.getUniqueId())) {
            Voter existing = voters.get(player.getUniqueId());
            player.sendMessage(Text.error("すでに「" + factions[existing.faction] + "」に投票済みです。"));
            return false;
        }
        Voter v = new Voter(player.getUniqueId(), player.getName(), factionIndex);
        voters.put(player.getUniqueId(), v);
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.45f);
        player.sendMessage(Text.success("「" + factions[factionIndex] + "」勢力に投票しました！ 称号: "
                + v.rankTitle(factions[factionIndex])));
        return true;
    }

    /** Shell-Out Gacha using 1 Conch Shell (ホラガイ). */
    public boolean rollGacha(Player player) {
        Voter v = voters.get(player.getUniqueId());
        if (v == null || v.conchShells < 1) {
            player.sendMessage(Text.error("ホラガイが不足しています（所持: " + (v == null ? 0 : v.conchShells) + "個）。"));
            return false;
        }
        v.conchShells--;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int roll = rnd.nextInt(100);
        EconomyManager eco = plugin.economy();
        EconomyManager.Wallet w = eco != null ? eco.wallet(player) : null;

        String reward;
        if (roll < 8) {
            if (eco != null && w != null) eco.addSeaSnails(w, 1);
            reward = "★大当たり！ スーパーサザエ +1個";
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.4f);
        } else if (roll < 45) {
            GearAbility[] pool = GearAbility.values();
            GearAbility chosen = GearAbility.INK_SAVER_MAIN;
            for (int tries = 0; tries < 20; tries++) {
                GearAbility cand = pool[rnd.nextInt(pool.length)];
                if (EconomyManager.isSubRollable(cand)) {
                    chosen = cand;
                    break;
                }
            }
            int amt = 3 + rnd.nextInt(6);
            if (eco != null && w != null) eco.addChunks(w, chosen, amt);
            reward = "ギアパワーのかけら「" + chosen.displayName() + "」×" + amt + "個";
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.55f);
        } else {
            long geso = (5 + rnd.nextInt(26)) * 100L; // 500..3000
            if (eco != null && w != null) eco.addCoins(w, geso);
            reward = geso + " ゲソ";
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        }
        save();
        player.sendMessage(Component.text("🐚 ホラガイくじ結果: ", NamedTextColor.AQUA, TextDecoration.BOLD)
                .append(Component.text(reward, NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(Component.text(" (残りホラガイ: " + v.conchShells + "個)", NamedTextColor.GRAY)));
        return true;
    }

    /** Rolls 1x / 10x / 100x / 333x multiplier when a match begins during Splatfest ACTIVE/HALFTIME. */
    public int rollMatchMultiplier(Match match) {
        if (phase != Phase.ACTIVE && phase != Phase.HALFTIME) {
            currentMatchMultiplier = 1;
            return 1;
        }
        int r = ThreadLocalRandom.current().nextInt(1000);
        if (r < 8) currentMatchMultiplier = 333;
        else if (r < 38) currentMatchMultiplier = 100;
        else if (r < 158) currentMatchMultiplier = 10;
        else currentMatchMultiplier = 1;

        if (currentMatchMultiplier > 1 && match != null) {
            Component title = Component.text(currentMatchMultiplier + "倍マッチ！！",
                    currentMatchMultiplier >= 100 ? NamedTextColor.GOLD : NamedTextColor.AQUA, TextDecoration.BOLD);
            Component sub = Component.text("勝利すると大量のこうけん度＆ホラガイを獲得！", NamedTextColor.YELLOW);
            match.broadcast(Component.text("★ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(title).append(Component.text(" が発生しました！", NamedTextColor.WHITE)));
            for (PlayerSession ps : match.allSessions()) {
                if (ps.player.isOnline()) {
                    ps.player.showTitle(Title.title(title, sub,
                            Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(400))));
                    ps.player.playSound(ps.player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.3f);
                }
            }
        }
        return currentMatchMultiplier;
    }

    /** Records match contribution (Fest Points, Clout, Conch Shells) for voted players. */
    public void recordFestMatch(PlayerSession session, boolean won) {
        if (phase == Phase.INACTIVE || session == null || session.player == null) return;
        Voter v = voters.get(session.uuid);
        if (v == null) return;
        v.lastName = session.player.getName();

        int oldRank = v.rankIndex();
        int gainedPt = won ? 200 : 80;
        v.festPoints += gainedPt;

        int shells = 0;
        if (won) {
            shells = currentMatchMultiplier >= 100 ? 5 : (currentMatchMultiplier >= 10 ? 2 : 1);
            v.conchShells += shells;
            v.totalConchEarned += shells;
        }
        long gainedClout = 0L;
        if ((phase == Phase.ACTIVE || phase == Phase.HALFTIME) && won) {
            gainedClout = (1000L + session.paintedBlocks) * Math.max(1, currentMatchMultiplier);
            v.clout += gainedClout;
        }

        if (session.player.isOnline()) {
            StringBuilder sb = new StringBuilder("フェス報酬: +" + gainedPt + "pt");
            if (gainedClout > 0) sb.append(" / こうけん度 +").append(gainedClout);
            if (shells > 0) sb.append(" / ホラガイ +").append(shells);
            session.player.sendMessage(Text.info(sb.toString()));
            if (v.rankIndex() > oldRank) {
                session.player.playSound(session.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.5f);
                session.player.sendMessage(Text.success("★ フェス称号アップ！「" + v.rankTitle(factions[v.faction]) + "」になった！"));
            }
        }
        save();
    }

    /** Tallies final results (Votes + Conch Shells + Clout), announces winner, and distributes Super Sea Snails. */
    public void finishFest() {
        if (phase == Phase.INACTIVE) return;
        int[] voteCounts = new int[3];
        long[] conchTotals = new long[3];
        long[] cloutTotals = new long[3];
        for (Voter v : voters.values()) {
            voteCounts[v.faction]++;
            conchTotals[v.faction] += v.totalConchEarned;
            cloutTotals[v.faction] += v.clout;
        }
        int[] score = new int[3];
        addCategoryPoints(score, voteCounts[0], voteCounts[1], voteCounts[2], 10);
        addCategoryPoints(score, conchTotals[0], conchTotals[1], conchTotals[2], 10);
        addCategoryPoints(score, cloutTotals[0], cloutTotals[1], cloutTotals[2], 20);

        int winner = 0;
        if (score[1] > score[winner]) winner = 1;
        if (score[2] > score[winner]) winner = 2;

        Bukkit.broadcast(Component.text("━━━━━━━━ フェス最終結果発表！ ━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        Bukkit.broadcast(Component.text(" お題: " + theme, NamedTextColor.YELLOW, TextDecoration.BOLD));
        for (int i = 0; i < 3; i++) {
            Bukkit.broadcast(Component.text(" [" + (i + 1) + "] " + factions[i] + ": ", FACTION_COLORS[i], TextDecoration.BOLD)
                    .append(Component.text("投票 " + voteCounts[i] + " | ホラガイ " + conchTotals[i]
                            + " | こうけん度 " + cloutTotals[i] + " → 総合 " + score[i] + "P", NamedTextColor.WHITE)));
        }
        Bukkit.broadcast(Component.text(" 🏆 優勝: 「" + factions[winner] + "」チーム！！",
                FACTION_COLORS[winner], TextDecoration.BOLD));

        // Distribute Super Sea Snails
        EconomyManager eco = plugin.economy();
        if (eco != null) {
            for (Voter v : voters.values()) {
                int snails = (v.faction == winner ? 10 : 5) + v.rankIndex();
                EconomyManager.Wallet w = eco.wallet(v.uuid);
                eco.addSeaSnails(w, snails);
                Player online = Bukkit.getPlayer(v.uuid);
                if (online != null && online.isOnline()) {
                    online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.35f);
                    online.sendMessage(Text.success("フェス報酬としてスーパーサザエ " + snails + "個 を受け取りました！"));
                }
            }
        }
        phase = Phase.INACTIVE;
        currentMatchMultiplier = 1;
        save();
    }

    private static void addCategoryPoints(int[] score, long a, long b, long c, int pts) {
        long max = Math.max(a, Math.max(b, c));
        if (max <= 0) return;
        if (a == max) score[0] += pts;
        if (b == max) score[1] += pts;
        if (c == max) score[2] += pts;
    }

    private int leadingFactionByClout() {
        long[] clout = new long[3];
        for (Voter v : voters.values()) {
            clout[v.faction] += v.clout;
        }
        int best = 0;
        if (clout[1] > clout[best]) best = 1;
        if (clout[2] > clout[best]) best = 2;
        return best;
    }

    public void sendStatus(CommandSender sender) {
        if (phase == Phase.INACTIVE) {
            sender.sendMessage(Text.info("現在フェスは開催されていません。（管理者: /spl fest start <お題> <勢力1> <勢力2> <勢力3>）"));
            return;
        }
        sender.sendMessage(Component.text("━━━━ フェス [" + phase.displayName() + "] ━━━━", phase.color(), TextDecoration.BOLD));
        sender.sendMessage(Component.text(" お題: " + theme, NamedTextColor.YELLOW, TextDecoration.BOLD));
        for (int i = 0; i < 3; i++) {
            sender.sendMessage(Component.text("  [" + (i + 1) + "] " + factions[i], FACTION_COLORS[i], TextDecoration.BOLD));
        }
        if (sender instanceof Player player) {
            Voter v = voters.get(player.getUniqueId());
            if (v == null) {
                player.sendMessage(Text.info("未投票です！ /spl fest vote <1|2|3> で参加しよう！"));
            } else {
                player.sendMessage(Component.text(" 所属: " + v.rankTitle(factions[v.faction])
                        + " | こうけん度: " + v.clout + " | ホラガイ: " + v.conchShells + "個",
                        FACTION_COLORS[v.faction]));
                player.sendMessage(Component.text(" ホラガイくじ: /spl fest gacha", NamedTextColor.GRAY));
            }
        }
    }

    // ------------------------------------------------------------------
    // Persistence (splatfest.yml)
    // ------------------------------------------------------------------

    public void load() {
        voters.clear();
        phase = Phase.INACTIVE;
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("splatfest.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        try {
            phase = Phase.valueOf(data.getString("phase", "INACTIVE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            phase = Phase.INACTIVE;
        }
        theme = data.getString("theme", "");
        factions[0] = data.getString("factions.0", "勢力A");
        factions[1] = data.getString("factions.1", "勢力B");
        factions[2] = data.getString("factions.2", "勢力C");
        ConfigurationSection vs = data.getConfigurationSection("voters");
        if (vs != null) {
            for (String key : vs.getKeys(false)) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(key);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                ConfigurationSection s = vs.getConfigurationSection(key);
                if (s == null) continue;
                Voter v = new Voter(uuid, s.getString("name", null), s.getInt("faction", 0));
                v.festPoints = s.getInt("points", 0);
                v.clout = s.getLong("clout", 0L);
                v.conchShells = s.getInt("conch", 0);
                v.totalConchEarned = s.getInt("total-conch", 0);
                voters.put(uuid, v);
            }
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        out.set("phase", phase.name());
        out.set("theme", theme);
        out.set("factions.0", factions[0]);
        out.set("factions.1", factions[1]);
        out.set("factions.2", factions[2]);
        for (Voter v : voters.values()) {
            String b = "voters." + v.uuid + ".";
            out.set(b + "name", v.lastName);
            out.set(b + "faction", v.faction);
            out.set(b + "points", v.festPoints);
            out.set(b + "clout", v.clout);
            out.set(b + "conch", v.conchShells);
            out.set(b + "total-conch", v.totalConchEarned);
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("splatfest.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
