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
import java.util.ArrayList;
import java.util.Collections;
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
 * Community & Public-Server Operations Manager:
 * <ul>
 *   <li><b>Clans / Teams ({@code /spl clan})</b>: Create, invite, join, leave, stats, and Top 10 leaderboard ({@code clans.yml}).</li>
 *   <li><b>Tournament Brackets ({@code /spl tournament})</b>: Registration, auto-shuffled bracket generation, match reporting, and champion crowning.</li>
 *   <li><b>Server Health Monitor ({@code /spl perf})</b>: Live TPS, JVM heap usage, painted block counts, and active match stats for 4GB hosting.</li>
 * </ul>
 */
public final class ClanManager {

    public static final class Clan {
        public final String tag;
        public String name;
        public UUID leader;
        public final Set<UUID> members = new LinkedHashSet<>();
        public final Map<UUID, String> memberNames = new LinkedHashMap<>();
        public int wins;
        public long totalPaint;

        Clan(String tag, String name, UUID leader) {
            this.tag = tag;
            this.name = name;
            this.leader = leader;
        }
    }

    private static final class TournamentMatch {
        final String sideA;
        final String sideB;
        String winner;

        TournamentMatch(String sideA, String sideB) {
            this.sideA = sideA;
            this.sideB = sideB;
        }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<String, Clan> clansByTag = new LinkedHashMap<>();
    private final Map<UUID, String> playerClanTag = new HashMap<>();
    private final Map<UUID, String> pendingInvites = new HashMap<>();

    // Active tournament state
    private String tourneyName;
    private boolean tourneyStarted;
    private int tourneyRound;
    private final List<String> tourneyEntrants = new ArrayList<>();
    private final List<TournamentMatch> tourneyBracket = new ArrayList<>();

    public ClanManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "clans.yml");
        load();
    }

    public Clan clanOf(UUID uuid) {
        String tag = playerClanTag.get(uuid);
        return tag == null ? null : clansByTag.get(tag);
    }

    public boolean createClan(Player player, String rawTag, String name) {
        if (clanOf(player.getUniqueId()) != null) {
            player.sendMessage(Text.error("すでにクランに所属しています。先に /spl clan leave で脱退してください。"));
            return false;
        }
        String tag = rawTag == null ? "" : rawTag.trim().toUpperCase(Locale.ROOT);
        if (tag.length() < 2 || tag.length() > 6 || !tag.matches("[A-Z0-9_]+")) {
            player.sendMessage(Text.error("クランタグは英数字 2〜6文字 で指定してください。"));
            return false;
        }
        if (clansByTag.containsKey(tag)) {
            player.sendMessage(Text.error("タグ [" + tag + "] はすでに使用されています。"));
            return false;
        }
        Clan c = new Clan(tag, name == null || name.isBlank() ? tag : name.trim(), player.getUniqueId());
        c.members.add(player.getUniqueId());
        c.memberNames.put(player.getUniqueId(), player.getName());
        clansByTag.put(tag, c);
        playerClanTag.put(player.getUniqueId(), tag);
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        player.sendMessage(Text.success("クラン [" + tag + "] " + c.name + " を結成しました！"));
        return true;
    }

    public boolean invite(Player leader, String targetName) {
        Clan c = clanOf(leader.getUniqueId());
        if (c == null || !c.leader.equals(leader.getUniqueId())) {
            leader.sendMessage(Text.error("クランリーダーのみ招待できます。"));
            return false;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            leader.sendMessage(Text.error("プレイヤー '" + targetName + "' がオンラインで見つかりません。"));
            return false;
        }
        if (clanOf(target.getUniqueId()) != null) {
            leader.sendMessage(Text.error(target.getName() + " はすでに別のクランに所属しています。"));
            return false;
        }
        pendingInvites.put(target.getUniqueId(), c.tag);
        leader.sendMessage(Text.success(target.getName() + " をクラン [" + c.tag + "] に招待しました。"));
        target.sendMessage(Text.info(leader.getName() + " からクラン [" + c.tag + "] " + c.name
                + " に招待されました！ 参加するには /spl clan join " + c.tag));
        return true;
    }

    public boolean joinClan(Player player, String rawTag) {
        if (clanOf(player.getUniqueId()) != null) {
            player.sendMessage(Text.error("すでにクランに所属しています。"));
            return false;
        }
        String tag = rawTag == null ? "" : rawTag.trim().toUpperCase(Locale.ROOT);
        String invited = pendingInvites.get(player.getUniqueId());
        if (invited == null || !invited.equals(tag)) {
            player.sendMessage(Text.error("クラン [" + tag + "] からの招待が届いていません。"));
            return false;
        }
        Clan c = clansByTag.get(tag);
        if (c == null) {
            player.sendMessage(Text.error("そのクランは存在しません。"));
            return false;
        }
        pendingInvites.remove(player.getUniqueId());
        c.members.add(player.getUniqueId());
        c.memberNames.put(player.getUniqueId(), player.getName());
        playerClanTag.put(player.getUniqueId(), tag);
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
        player.sendMessage(Text.success("クラン [" + c.tag + "] " + c.name + " に加入しました！"));
        return true;
    }

    public boolean leaveClan(Player player) {
        Clan c = clanOf(player.getUniqueId());
        if (c == null) {
            player.sendMessage(Text.info("現在はクランに所属していません。"));
            return false;
        }
        c.members.remove(player.getUniqueId());
        c.memberNames.remove(player.getUniqueId());
        playerClanTag.remove(player.getUniqueId());
        if (c.members.isEmpty()) {
            clansByTag.remove(c.tag);
            player.sendMessage(Text.info("最後のメンバーだったためクラン [" + c.tag + "] を解散しました。"));
        } else {
            if (c.leader.equals(player.getUniqueId())) {
                c.leader = c.members.iterator().next();
            }
            player.sendMessage(Text.info("クラン [" + c.tag + "] から脱退しました。"));
        }
        save();
        return true;
    }

    public void recordClanMatch(PlayerSession session, boolean won) {
        if (session == null) return;
        Clan c = clanOf(session.uuid);
        if (c == null) return;
        c.memberNames.put(session.uuid, session.player.getName());
        if (won) c.wins++;
        c.totalPaint += Math.max(0, session.paintedBlocks);
        save();
    }

    public void sendClanInfo(CommandSender sender, String rawTag) {
        Clan c = (rawTag != null && !rawTag.isBlank())
                ? clansByTag.get(rawTag.trim().toUpperCase(Locale.ROOT))
                : (sender instanceof Player p ? clanOf(p.getUniqueId()) : null);
        if (c == null) {
            sender.sendMessage(Text.info("クランに未所属です。/spl clan create <タグ> <名前> で作成できます。"));
            return;
        }
        sender.sendMessage(Component.text("━━━━ クラン [" + c.tag + "] " + c.name + " ━━━━",
                NamedTextColor.AQUA, TextDecoration.BOLD));
        sender.sendMessage(Text.info("メンバー (" + c.members.size() + "人): " + String.join(", ", c.memberNames.values())));
        sender.sendMessage(Text.info("累計勝利: " + c.wins + "勝 | 累計塗り: " + c.totalPaint + "p"));
    }

    public void sendClanTop(CommandSender sender) {
        sender.sendMessage(Component.text("━━━ クランランキング TOP10 ━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        List<Clan> list = new ArrayList<>(clansByTag.values());
        list.sort(Comparator.comparingInt((Clan c) -> c.wins).thenComparingLong(c -> c.totalPaint).reversed());
        if (list.isEmpty()) {
            sender.sendMessage(Component.text(" まだ登録されているクランがありません。", NamedTextColor.GRAY));
            return;
        }
        for (int i = 0; i < Math.min(10, list.size()); i++) {
            Clan c = list.get(i);
            sender.sendMessage(Component.text(" #" + (i + 1) + " [" + c.tag + "] ",
                    i < 3 ? NamedTextColor.GOLD : NamedTextColor.GRAY, TextDecoration.BOLD)
                    .append(Component.text(c.name, NamedTextColor.WHITE))
                    .append(Component.text("  " + c.wins + "勝 / " + c.totalPaint + "p (" + c.members.size() + "人)",
                            NamedTextColor.AQUA)));
        }
    }

    // ------------------------------------------------------------------
    // Tournament Bracket Support (/spl tournament)
    // ------------------------------------------------------------------

    public void createTournament(String name) {
        this.tourneyName = name;
        this.tourneyStarted = false;
        this.tourneyRound = 0;
        this.tourneyEntrants.clear();
        this.tourneyBracket.clear();
        Bukkit.broadcast(Component.text("━━━━━━━━ 大会エントリー開始！ ━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        Bukkit.broadcast(Component.text(" 大会名: " + name, NamedTextColor.YELLOW, TextDecoration.BOLD));
        Bukkit.broadcast(Text.info("/spl tournament join でエントリーしよう！"));
    }

    public void joinTournament(Player player) {
        if (tourneyName == null) {
            player.sendMessage(Text.error("現在エントリー受付中の大会はありません。"));
            return;
        }
        if (tourneyStarted) {
            player.sendMessage(Text.error("大会はすでに開始されています。"));
            return;
        }
        Clan c = clanOf(player.getUniqueId());
        String entry = c != null ? ("[" + c.tag + "] " + c.name) : player.getName();
        if (tourneyEntrants.contains(entry)) {
            player.sendMessage(Text.error("すでに「" + entry + "」でエントリー済みです。"));
            return;
        }
        tourneyEntrants.add(entry);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
        Bukkit.broadcast(Text.success("大会「" + tourneyName + "」に " + entry + " がエントリーしました！（計 " + tourneyEntrants.size() + "組）"));
    }

    public void startTournament(CommandSender admin) {
        if (tourneyName == null) {
            admin.sendMessage(Text.error("先に /spl tournament create <大会名> で大会を作成してください。"));
            return;
        }
        if (tourneyEntrants.size() < 2) {
            admin.sendMessage(Text.error("参加者が2組以上必要です（現在 " + tourneyEntrants.size() + "組）。"));
            return;
        }
        tourneyStarted = true;
        tourneyRound = 1;
        List<String> shuffled = new ArrayList<>(tourneyEntrants);
        Collections.shuffle(shuffled);
        buildRound(shuffled);
        Bukkit.broadcast(Component.text("★ 大会「" + tourneyName + "」開幕！ 第1回戦 対戦表:", NamedTextColor.GOLD, TextDecoration.BOLD));
        broadcastBracket();
    }

    public void reportTournamentWinner(CommandSender admin, String winnerQuery) {
        if (!tourneyStarted || tourneyBracket.isEmpty()) {
            admin.sendMessage(Text.error("進行中のトーナメント試合がありません。"));
            return;
        }
        TournamentMatch matched = null;
        for (TournamentMatch m : tourneyBracket) {
            if (m.winner != null) continue;
            if (m.sideA.toLowerCase(Locale.ROOT).contains(winnerQuery.toLowerCase(Locale.ROOT))) {
                m.winner = m.sideA;
                matched = m;
                break;
            }
            if (m.sideB != null && m.sideB.toLowerCase(Locale.ROOT).contains(winnerQuery.toLowerCase(Locale.ROOT))) {
                m.winner = m.sideB;
                matched = m;
                break;
            }
        }
        if (matched == null) {
            admin.sendMessage(Text.error("未完了の試合に '" + winnerQuery + "' が見つかりません。"));
            return;
        }
        Bukkit.broadcast(Text.success("大会試合結果: " + matched.winner + " が勝利し次ラウンド進出！"));

        // Check if round complete
        List<String> nextRound = new ArrayList<>();
        for (TournamentMatch m : tourneyBracket) {
            if (m.winner == null) return;
            nextRound.add(m.winner);
        }
        if (nextRound.size() == 1) {
            String champ = nextRound.get(0);
            Bukkit.broadcast(Component.text("━━━━━━━━ 大会結果発表！ ━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
            Bukkit.broadcast(Component.text(" 🏆 大会「" + tourneyName + "」優勝: " + champ + "！！",
                    NamedTextColor.YELLOW, TextDecoration.BOLD));
            tourneyStarted = false;
            tourneyName = null;
            tourneyBracket.clear();
            tourneyEntrants.clear();
        } else {
            tourneyRound++;
            buildRound(nextRound);
            Bukkit.broadcast(Component.text("★ 大会「" + tourneyName + "」第" + tourneyRound + "回戦 対戦表:",
                    NamedTextColor.GOLD, TextDecoration.BOLD));
            broadcastBracket();
        }
    }

    private void buildRound(List<String> entrants) {
        tourneyBracket.clear();
        for (int i = 0; i < entrants.size(); i += 2) {
            String a = entrants.get(i);
            String b = (i + 1 < entrants.size()) ? entrants.get(i + 1) : null;
            TournamentMatch m = new TournamentMatch(a, b);
            if (b == null) {
                m.winner = a; // Bye
            }
            tourneyBracket.add(m);
        }
    }

    private void broadcastBracket() {
        for (int i = 0; i < tourneyBracket.size(); i++) {
            TournamentMatch m = tourneyBracket.get(i);
            String line = m.sideB == null
                    ? (" 第" + (i + 1) + "試合: " + m.sideA + " (シード通過)")
                    : (" 第" + (i + 1) + "試合: " + m.sideA + " vs " + m.sideB
                    + (m.winner != null ? " → 勝者: " + m.winner : ""));
            Bukkit.broadcast(Component.text(line, NamedTextColor.AQUA));
        }
    }

    public void sendTournamentStatus(CommandSender sender) {
        if (tourneyName == null) {
            sender.sendMessage(Text.info("現在開催中の大会はありません。（管理者: /spl tournament create <大会名>）"));
            return;
        }
        sender.sendMessage(Component.text("━━━━ 大会「" + tourneyName + "」 ━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (!tourneyStarted) {
            sender.sendMessage(Text.info("エントリー受付中 (" + tourneyEntrants.size() + "組): " + String.join(", ", tourneyEntrants)));
        } else {
            sender.sendMessage(Text.info("第" + tourneyRound + "回戦 進行中:"));
            for (int i = 0; i < tourneyBracket.size(); i++) {
                TournamentMatch m = tourneyBracket.get(i);
                sender.sendMessage(Component.text(" #" + (i + 1) + " " + m.sideA
                        + (m.sideB == null ? " (シード)" : " vs " + m.sideB)
                        + (m.winner != null ? " [勝: " + m.winner + "]" : ""), NamedTextColor.AQUA));
            }
        }
    }

    // ------------------------------------------------------------------
    // Public Server Performance / Health Monitor (/spl perf)
    // ------------------------------------------------------------------

    public void sendPerfReport(CommandSender sender) {
        double[] tps = Bukkit.getTPS();
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long maxMb = rt.maxMemory() / (1024L * 1024L);
        int matchCount = plugin.games().activeMatchCount();
        StringBuilder running = new StringBuilder();
        for (Match m : plugin.games().activeMatches()) {
            if (!running.isEmpty()) running.append(", ");
            String stName = m.arena().stage() != null ? m.arena().stage().name() : "builtin";
            running.append(stName).append("(").append(m.rule().displayName()).append(" ").append(m.allSessions().size()).append("人)");
        }

        sender.sendMessage(Component.text("━━━━ Splatoon サーバー負荷監視 ━━━━", NamedTextColor.GREEN, TextDecoration.BOLD));
        sender.sendMessage(Component.text(String.format(Locale.ROOT,
                " TPS (1m/5m/15m): %.2f / %.2f / %.2f", tps[0], tps[1], tps[2]),
                tps[0] >= 19.0 ? NamedTextColor.GREEN : (tps[0] >= 16.0 ? NamedTextColor.YELLOW : NamedTextColor.RED)));
        sender.sendMessage(Component.text(" メモリ使用量: " + usedMb + " MB / " + maxMb + " MB ("
                + (maxMb > 0 ? (usedMb * 100 / maxMb) : 0) + "%)", NamedTextColor.AQUA));
        sender.sendMessage(Component.text(" オンライン: " + Bukkit.getOnlinePlayers().size() + "人"
                + " | キュー待機: " + plugin.games().queueSize() + "人"
                + " | 同時進行試合: " + matchCount + (matchCount > 0 ? " [" + running + "]" : ""),
                NamedTextColor.WHITE));
        sender.sendMessage(Component.text(" ロビー試し打ち塗装中: " + plugin.lobby().paintedBlockCount() + " ブロック"
                + " | 登録クラン数: " + clansByTag.size(), NamedTextColor.GRAY));
    }

    // ------------------------------------------------------------------
    // Persistence (clans.yml)
    // ------------------------------------------------------------------

    public void load() {
        clansByTag.clear();
        playerClanTag.clear();
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("clans.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection sec = data.getConfigurationSection("clans");
        if (sec == null) return;
        for (String tag : sec.getKeys(false)) {
            ConfigurationSection cs = sec.getConfigurationSection(tag);
            if (cs == null) continue;
            UUID leader;
            try {
                leader = UUID.fromString(cs.getString("leader", ""));
            } catch (IllegalArgumentException ex) {
                continue;
            }
            Clan c = new Clan(tag, cs.getString("name", tag), leader);
            c.wins = cs.getInt("wins", 0);
            c.totalPaint = cs.getLong("total-paint", 0L);
            ConfigurationSection ms = cs.getConfigurationSection("members");
            if (ms != null) {
                for (String mkey : ms.getKeys(false)) {
                    try {
                        UUID mu = UUID.fromString(mkey);
                        c.members.add(mu);
                        c.memberNames.put(mu, ms.getString(mkey, mkey.substring(0, 8)));
                        playerClanTag.put(mu, tag);
                    } catch (IllegalArgumentException ignored) {}
                }
            }
            if (!c.members.isEmpty()) {
                clansByTag.put(tag, c);
            }
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (Clan c : clansByTag.values()) {
            String b = "clans." + c.tag + ".";
            out.set(b + "name", c.name);
            out.set(b + "leader", c.leader.toString());
            out.set(b + "wins", c.wins);
            out.set(b + "total-paint", c.totalPaint);
            for (UUID mu : c.members) {
                out.set(b + "members." + mu, c.memberNames.getOrDefault(mu, mu.toString().substring(0, 8)));
            }
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("clans.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
