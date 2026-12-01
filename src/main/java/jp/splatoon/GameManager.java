package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Queueing, team balancing and the active match lifecycle. */
public final class GameManager {

    private final SplatoonPlugin plugin;
    private Settings settings;
    private final Arena arena;

    private final LinkedHashMap<UUID, GameTeam> queue = new LinkedHashMap<>();
    private PrivateMatchManager.MatchMode queueMode = PrivateMatchManager.MatchMode.REGULAR;
    private RuleType queueRule = RuleType.TURF_WAR;
    private final List<Match> activeMatches = new ArrayList<>();
    private final Map<String, Match> stageInUse = new LinkedHashMap<>();
    private static final String BUILTIN_KEY = "__builtin__";

    public RuleType queueRule() {
        return queueRule;
    }

    public void setQueueRule(RuleType rule) {
        this.queueRule = rule == null ? RuleType.TURF_WAR : rule;
    }
    private int queueCountdownSeconds = -1;
    private int queueTicker;

    public GameManager(SplatoonPlugin plugin, Settings settings, Arena arena) {
        this.plugin = plugin;
        this.settings = settings;
        this.arena = arena;
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
        trimQueue();
    }

    /** Returns the first active match, or null when no matches are running. */
    public Match active() {
        return activeMatches.isEmpty() ? null : activeMatches.get(0);
    }

    public List<Match> activeMatches() {
        return java.util.Collections.unmodifiableList(activeMatches);
    }

    public int activeMatchCount() {
        return activeMatches.size();
    }

    public boolean hasActiveMatches() {
        return !activeMatches.isEmpty();
    }

    public boolean isActiveMatch(Match match) {
        return match != null && activeMatches.contains(match);
    }

    /** Returns the specific Match that {@code player} is currently participating in, or null. */
    public Match matchOf(Player player) {
        return player == null ? null : matchOf(player.getUniqueId());
    }

    public Match matchOf(UUID uuid) {
        if (uuid == null) return null;
        for (Match m : activeMatches) {
            if (m.contains(uuid)) {
                return m;
            }
        }
        return null;
    }

    /** Returns the active Match whose Arena contains {@code loc}, or the first active match as fallback. */
    public Match matchAt(org.bukkit.Location loc) {
        if (loc != null) {
            for (Match m : activeMatches) {
                if (m.arena().contains(loc)) {
                    return m;
                }
            }
        }
        return active();
    }

    /** Returns the Arena containing {@code loc} among active matches, falling back to the default Arena. */
    public Arena arenaAt(org.bukkit.Location loc) {
        if (loc != null) {
            for (Match m : activeMatches) {
                if (m.arena().contains(loc)) {
                    return m.arena();
                }
            }
        }
        return arena;
    }

    /** True if {@code loc} lies inside any active match arena or the default built arena. */
    public boolean isAnyActiveArena(org.bukkit.Location loc) {
        if (loc == null) return false;
        for (Match m : activeMatches) {
            if (m.arena().contains(loc)) {
                return true;
            }
        }
        return arena.isBuilt() && arena.contains(loc);
    }

    public boolean isStageInUse(String stageName) {
        if (stageName == null || stageName.isBlank()) {
            return stageInUse.containsKey(BUILTIN_KEY);
        }
        return stageInUse.containsKey(stageName.toLowerCase(java.util.Locale.ROOT));
    }

    public boolean hasAvailableStage() {
        if (plugin.stages().stages().isEmpty()) {
            return !stageInUse.containsKey(BUILTIN_KEY);
        }
        return pickAvailableStage(null) != null;
    }

    /** Picks a free registered Stage not currently used by any running match, or null if all are busy. */
    public Stage pickAvailableStage(String preferredStageName) {
        Map<String, Stage> all = plugin.stages().stages();
        if (all.isEmpty()) {
            return null;
        }
        if (preferredStageName != null && !preferredStageName.isBlank()) {
            Stage pref = plugin.stages().get(preferredStageName);
            if (pref != null && !isStageInUse(pref.name())) {
                return pref;
            }
            return null;
        }
        Stage selected = plugin.stages().selected();
        if (selected != null && !isStageInUse(selected.name())) {
            return selected;
        }
        for (Stage st : all.values()) {
            if (!isStageInUse(st.name())) {
                return st;
            }
        }
        return null;
    }

    public int queueSize() {
        return queue.size();
    }

    public int queueCountdown() {
        return queueCountdownSeconds;
    }

    public boolean isQueued(Player player) {
        return queue.containsKey(player.getUniqueId());
    }

    public GameTeam queuedTeam(Player player) {
        return queue.get(player.getUniqueId());
    }

    public boolean isPlaying(Player player) {
        return matchOf(player) != null;
    }

    public GameTeam teamOf(Player player) {
        Match m = matchOf(player);
        if (m != null) {
            PlayerSession session = m.session(player);
            if (session != null) {
                return session.team;
            }
        }
        return queue.get(player.getUniqueId());
    }

    public void tick() {
        if (!activeMatches.isEmpty()) {
            List<Match> finished = null;
            for (Match m : new ArrayList<>(activeMatches)) {
                m.tick();
                if (m.isFinished()) {
                    if (finished == null) finished = new ArrayList<>();
                    finished.add(m);
                }
            }
            if (finished != null) {
                for (Match m : finished) {
                    m.cleanup();
                    activeMatches.remove(m);
                    stageInUse.values().removeIf(val -> val == m);
                    Arena mArena = m.arena();
                    if (mArena == arena && activeMatches.isEmpty()) {
                        arena.onMatchFinished();
                    } else {
                        mArena.finishMatchOnThisArena();
                    }
                }
            }
        }

        if (queue.isEmpty() || !hasAvailableStage()) {
            if (queue.isEmpty()) {
                queueCountdownSeconds = -1;
                queueTicker = 0;
            }
            return;
        }

        if (queue.size() >= settings.maxPlayers) {
            startFromQueue(null);
            return;
        }

        if (queue.size() < settings.minPlayers) {
            if (queueCountdownSeconds >= 0) {
                queueCountdownSeconds = -1;
                queueTicker = 0;
                notifyQueue(Text.error("参加者が減ったためカウントダウンをキャンセルしました（"
                        + queue.size() + "/" + settings.minPlayers + "人）"));
            }
            return;
        }

        if (queueCountdownSeconds < 0) {
            queueCountdownSeconds = settings.queueCountdownSeconds;
            notifyQueue(Text.success("参加者が揃いました！ " + queueCountdownSeconds + "秒後に試合開始！"));
        }

        queueTicker++;
        if (queueTicker >= 20) {
            queueTicker = 0;
            queueCountdownSeconds--;
            if (queueCountdownSeconds <= 0) {
                startFromQueue(null);
                return;
            }
            sendQueueActionBars();
            if (queueCountdownSeconds % 10 == 0 || queueCountdownSeconds <= 3) {
                notifyQueue(Text.info("試合開始まで " + queueCountdownSeconds + "秒 ("
                        + queue.size() + "/" + settings.maxPlayers + ")"));
            }
        }
    }

    public PrivateMatchManager.MatchMode queueMode() {
        return queueMode;
    }

    public void join(Player player) {
        join(player, PrivateMatchManager.MatchMode.REGULAR);
    }

    public void join(Player player, PrivateMatchManager.MatchMode mode) {
        if (!player.hasPermission("splatoon.play")) {
            player.sendMessage(Text.error("ミニゲームに参加する権限がありません。"));
            return;
        }
        if (isPlaying(player)) {
            player.sendMessage(Text.error("すでに試合に参加中です。"));
            return;
        }
        if (!hasAvailableStage()) {
            player.sendMessage(Text.error("現在すべてのステージで試合が進行中です。空きができ次第参加できます。"));
            return;
        }
        if (queue.containsKey(player.getUniqueId())) {
            player.sendMessage(Text.error("すでに参加待機中です。 /splatoon leave で退出できます。"));
            return;
        }
        if (queue.size() >= settings.maxPlayers) {
            player.sendMessage(Text.error("満員です。少し待ってから参加してください。"));
            return;
        }
        if (queue.isEmpty() && mode != null && mode != PrivateMatchManager.MatchMode.PRIVATE) {
            queueMode = mode;
        }

        GameTeam team = pickTeam();
        if (team == null) {
            player.sendMessage(Text.error("満員です。少し待ってから参加してください。"));
            return;
        }
        queue.put(player.getUniqueId(), team);
        player.sendMessage(Text.success("【" + queueMode.displayName() + "】に参加しました！ チーム: ")
                .append(team.display())
                .append(Component.text(" (" + queue.size() + "/" + settings.maxPlayers + ")", NamedTextColor.GRAY)));
        if (queue.size() < settings.minPlayers) {
            player.sendMessage(Text.info("あと " + (settings.minPlayers - queue.size()) + " 人で試合開始できます。"));
        }
        if (queue.size() >= settings.maxPlayers) {
            startFromQueue(null);
        }
    }

    public void leave(Player player) {
        Match m = matchOf(player);
        if (m != null) {
            m.removePlayer(player, false);
            player.sendMessage(Text.info("試合から退出しました。"));
            return;
        }
        GameTeam team = queue.remove(player.getUniqueId());
        if (team != null) {
            player.sendMessage(Text.info("参加待機をキャンセルしました。"));
            notifyQueue(Text.info(plugin.bedrock().displayName(player) + " が退出しました ("
                    + queue.size() + "/" + settings.maxPlayers + ")"));
            if (queue.size() < settings.minPlayers && queueCountdownSeconds >= 0) {
                queueCountdownSeconds = -1;
                queueTicker = 0;
                notifyQueue(Text.error("参加者が減ったためカウントダウンをキャンセルしました。"));
            }
            return;
        }
        player.sendMessage(Text.error("参加していません。 /splatoon join で参加できます。"));
    }

    public void startFromQueue(CommandSender sender) {
        if (!hasAvailableStage()) {
            if (sender != null) {
                sender.sendMessage(Text.error("現在すべてのステージで試合が進行中です。別ステージを登録するか試合終了をお待ちください。"));
            }
            return;
        }
        if (queue.isEmpty() && sender instanceof Player player && !isPlaying(player)) {
            queue.put(player.getUniqueId(), GameTeam.ORANGE);
        }
        if (queue.isEmpty()) {
            if (sender != null) {
                sender.sendMessage(Text.error("参加者がいません。先に /splatoon join してください。"));
            }
            return;
        }

        Arena matchArena;
        String stageKey;
        if (plugin.stages().stages().isEmpty()) {
            if (!arena.ensureBuilt()) {
                if (sender != null) {
                    sender.sendMessage(Text.error("アリーナの建築に失敗しました。コンソールを確認してください。"));
                }
                return;
            }
            matchArena = arena;
            stageKey = BUILTIN_KEY;
        } else {
            Stage chosen = pickAvailableStage(null);
            if (chosen == null) {
                if (sender != null) {
                    sender.sendMessage(Text.error("空いているステージがありません。"));
                }
                return;
            }
            matchArena = new Arena(plugin, settings, plugin.stages());
            if (!matchArena.loadSpecificStage(chosen)) {
                if (sender != null) {
                    sender.sendMessage(Text.error("ステージ '" + chosen.name() + "' の準備に失敗しました。"));
                }
                return;
            }
            stageKey = chosen.name().toLowerCase(java.util.Locale.ROOT);
            if (settings.stageRotate && plugin.stages().stages().size() > 1) {
                plugin.stages().rotateToNext();
            }
        }

        trimQueue();
        RuleType rule = queueRule;
        if (rule == RuleType.TRICOLOR) {
            balanceTricolorTeams();
        } else {
            balanceTeams();
        }

        Map<UUID, GameTeam> participants = new LinkedHashMap<>(queue);
        PrivateMatchManager.MatchMode mode = queueMode;
        queue.clear();
        queueMode = PrivateMatchManager.MatchMode.REGULAR;
        queueCountdownSeconds = -1;
        queueTicker = 0;

        Match match = new Match(plugin, matchArena, settings, participants, mode, null, rule);
        if (match.sessions().isEmpty()) {
            if (sender != null) {
                sender.sendMessage(Text.error("オンラインの参加者がいません。"));
            }
            return;
        }
        activeMatches.add(match);
        stageInUse.put(stageKey, match);
        match.start();
        if (sender != null) {
            String stLabel = matchArena.stage() != null ? "（ステージ: " + matchArena.stage().name() + "）" : "";
            sender.sendMessage(Text.success("試合を開始しました" + stLabel + "。"));
        }
    }

    /** Launches an explicit Private Match with custom stage, teams, and ink palette (runs concurrently on free stages!). */
    public boolean startPrivateMatch(Player host, Map<UUID, GameTeam> participants,
                                     String stageName, String paletteSpec) {
        return startPrivateMatch(host, participants, stageName, paletteSpec, RuleType.TURF_WAR);
    }

    public boolean startPrivateMatch(Player host, Map<UUID, GameTeam> participants,
                                     String stageName, String paletteSpec, RuleType rule) {
        for (UUID pid : participants.keySet()) {
            if (matchOf(pid) != null) {
                host.sendMessage(Text.error("すでに別の試合に参加中のプレイヤーが含まれています。"));
                return false;
            }
        }
        Arena matchArena;
        String stageKey;
        if (plugin.stages().stages().isEmpty()) {
            if (stageInUse.containsKey(BUILTIN_KEY)) {
                host.sendMessage(Text.error("現在組み込みアリーナで試合が進行中です。別ステージを登録すると同時開催できます。"));
                return false;
            }
            if (!arena.ensureBuilt()) {
                host.sendMessage(Text.error("ステージの準備に失敗しました。管理者に確認してください。"));
                return false;
            }
            matchArena = arena;
            stageKey = BUILTIN_KEY;
        } else {
            Stage chosen = pickAvailableStage(stageName);
            if (chosen == null) {
                host.sendMessage(Text.error(stageName != null && !stageName.isBlank()
                        ? "ステージ '" + stageName + "' は現在使用中か見つかりません。別の空きステージを指定してください。"
                        : "現在すべての登録ステージで試合が進行中です。"));
                return false;
            }
            matchArena = new Arena(plugin, settings, plugin.stages());
            if (!matchArena.loadSpecificStage(chosen)) {
                host.sendMessage(Text.error("ステージ '" + chosen.name() + "' の準備に失敗しました。"));
                return false;
            }
            stageKey = chosen.name().toLowerCase(java.util.Locale.ROOT);
        }

        Match match = new Match(plugin, matchArena, settings, participants,
                PrivateMatchManager.MatchMode.PRIVATE, paletteSpec, rule);
        if (match.sessions().isEmpty()) {
            host.sendMessage(Text.error("オンラインの参加者がいません。"));
            return false;
        }
        activeMatches.add(match);
        stageInUse.put(stageKey, match);
        match.start();
        return true;
    }

    public void stop(CommandSender sender) {
        if (activeMatches.isEmpty()) {
            sender.sendMessage(Text.error("進行中の試合はありません。"));
            return;
        }
        if (sender instanceof Player p) {
            Match mine = matchOf(p);
            if (mine != null) {
                mine.forceStop();
                sender.sendMessage(Text.success("参加中の試合を終了します。"));
                return;
            }
        }
        int count = activeMatches.size();
        for (Match m : new ArrayList<>(activeMatches)) {
            m.forceStop();
        }
        sender.sendMessage(Text.success("進行中の試合（" + count + "試合）を終了します。"));
    }

    public void handleQuit(Player player) {
        queue.remove(player.getUniqueId());
        Match m = matchOf(player);
        if (m != null) {
            m.removePlayer(player, true);
        }
    }

    public void shutdown() {
        for (Match m : new ArrayList<>(activeMatches)) {
            m.cleanup();
        }
        activeMatches.clear();
        stageInUse.clear();
        queue.clear();
        queueCountdownSeconds = -1;
        queueTicker = 0;
    }

    /** Picks the smaller team, or null when both teams are full. */
    private GameTeam pickTeam() {
        int orange = 0;
        int blue = 0;
        for (GameTeam team : queue.values()) {
            if (team == GameTeam.ORANGE) {
                orange++;
            } else {
                blue++;
            }
        }
        if (orange >= settings.teamSize && blue >= settings.teamSize) {
            return null;
        }
        if (orange >= settings.teamSize) {
            return GameTeam.BLUE;
        }
        if (blue >= settings.teamSize) {
            return GameTeam.ORANGE;
        }
        if (orange < blue) {
            return GameTeam.ORANGE;
        }
        if (blue < orange) {
            return GameTeam.BLUE;
        }
        return (queue.size() % 2 == 0) ? GameTeam.ORANGE : GameTeam.BLUE;
    }

    /** Assigns players to Tricolor 2v4v2 teams (ORANGE=攻撃A(2), BLUE=守備(4), GREEN=攻撃B(2)). */
    private void balanceTricolorTeams() {
        List<UUID> ids = new ArrayList<>(queue.keySet());
        GameTeam[] pattern = {
                GameTeam.BLUE, GameTeam.ORANGE, GameTeam.GREEN, GameTeam.BLUE,
                GameTeam.ORANGE, GameTeam.BLUE, GameTeam.GREEN, GameTeam.BLUE
        };
        for (int i = 0; i < ids.size(); i++) {
            queue.put(ids.get(i), pattern[i % pattern.length]);
        }
    }

    /** Balances teams by player count and (when enabled) snake-drafts by Udemae rating. */
    private void balanceTeams() {
        int total = queue.size();
        if (total == 0) {
            return;
        }
        if (settings.rankEnabled && settings.rankBalanceTeams && total >= 3 && plugin.ranks() != null) {
            List<UUID> sorted = new ArrayList<>(queue.keySet());
            sorted.sort((a, b) -> Long.compare(
                    plugin.ranks().ratingForTeamBalance(b),
                    plugin.ranks().ratingForTeamBalance(a)));
            int orangeCount = 0;
            int blueCount = 0;
            // Snake draft: O, B, B, O, O, B, B, O
            for (int i = 0; i < sorted.size(); i++) {
                boolean preferOrange = (i % 4 == 0 || i % 4 == 3);
                GameTeam chosen;
                if (preferOrange && orangeCount < settings.teamSize) {
                    chosen = GameTeam.ORANGE;
                    orangeCount++;
                } else if (!preferOrange && blueCount < settings.teamSize) {
                    chosen = GameTeam.BLUE;
                    blueCount++;
                } else if (orangeCount < settings.teamSize) {
                    chosen = GameTeam.ORANGE;
                    orangeCount++;
                } else {
                    chosen = GameTeam.BLUE;
                    blueCount++;
                }
                queue.put(sorted.get(i), chosen);
            }
            return;
        }
        int orange = 0;
        int blue = 0;
        for (GameTeam team : queue.values()) {
            if (team == GameTeam.ORANGE) {
                orange++;
            } else {
                blue++;
            }
        }
        if (orange <= settings.teamSize && blue <= settings.teamSize
                && Math.abs(orange - blue) <= 1) {
            return;
        }
        int orangeTarget = Math.min(settings.teamSize, (total + 1) / 2);
        int index = 0;
        for (Map.Entry<UUID, GameTeam> entry : queue.entrySet()) {
            entry.setValue(index < orangeTarget ? GameTeam.ORANGE : GameTeam.BLUE);
            index++;
        }
    }

    /** Drops the most recently queued players when the configured capacity shrinks. */
    private void trimQueue() {
        if (queue.size() <= settings.maxPlayers) {
            return;
        }
        List<UUID> uuids = new ArrayList<>(queue.keySet());
        for (int i = settings.maxPlayers; i < uuids.size(); i++) {
            UUID uuid = uuids.get(i);
            queue.remove(uuid);
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.sendMessage(Text.error("設定変更により参加待機から外れました。"));
            }
        }
        if (queueCountdownSeconds >= 0 && queue.size() < settings.minPlayers) {
            queueCountdownSeconds = -1;
            queueTicker = 0;
        }
    }

    private void notifyQueue(Component message) {
        for (UUID uuid : queue.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.sendMessage(message);
            }
        }
    }

    private void sendQueueActionBars() {
        for (UUID uuid : queue.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.sendActionBar(Component.text("試合開始まで ", NamedTextColor.GRAY)
                        .append(Component.text(queueCountdownSeconds + "秒", NamedTextColor.YELLOW))
                        .append(Component.text("  (" + queue.size() + "/" + settings.maxPlayers + ")",
                                NamedTextColor.DARK_GRAY)));
            }
        }
    }
}
