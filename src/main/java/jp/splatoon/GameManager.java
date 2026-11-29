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
    private Match active;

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

    public Match active() {
        return active;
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
        return active != null && active.contains(player.getUniqueId());
    }

    public GameTeam teamOf(Player player) {
        if (active != null) {
            PlayerSession session = active.session(player);
            if (session != null) {
                return session.team;
            }
        }
        return queue.get(player.getUniqueId());
    }

    public void tick() {
        if (active != null) {
            active.tick();
            if (active.isFinished()) {
                active.cleanup();
                active = null;
                queueCountdownSeconds = -1;
                queueTicker = 0;
                // Reset the stage to its saved baseline and rotate to the next map.
                arena.onMatchFinished();
            }
            return;
        }

        if (queue.isEmpty()) {
            queueCountdownSeconds = -1;
            queueTicker = 0;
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
        if (active != null) {
            player.sendMessage(Text.error("試合中です。終了後にもう一度参加してください。"));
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
        if (!arena.ensureBuilt()) {
            player.sendMessage(Text.error("アリーナの準備に失敗しました。管理者に連絡してください。"));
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
        if (active != null && active.contains(player.getUniqueId())) {
            active.removePlayer(player, false);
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
        if (active != null) {
            if (sender != null) {
                sender.sendMessage(Text.error("すでに試合が進行中です。 /splatoon stop で終了できます。"));
            }
            return;
        }
        if (queue.isEmpty() && sender instanceof Player player) {
            queue.put(player.getUniqueId(), GameTeam.ORANGE);
        }
        if (queue.isEmpty()) {
            if (sender != null) {
                sender.sendMessage(Text.error("参加者がいません。先に /splatoon join してください。"));
            }
            return;
        }
        if (!arena.ensureBuilt()) {
            if (sender != null) {
                sender.sendMessage(Text.error("アリーナの建築に失敗しました。コンソールを確認してください。"));
            }
            return;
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

        Match match = new Match(plugin, arena, settings, participants, mode, null, rule);
        if (match.sessions().isEmpty()) {
            if (sender != null) {
                sender.sendMessage(Text.error("オンラインの参加者がいません。"));
            }
            return;
        }
        active = match;
        match.start();
        if (sender != null) {
            sender.sendMessage(Text.success("試合を開始しました。"));
        }
    }

    /** Launches an explicit Private Match with custom stage, teams, and ink palette. */
    public boolean startPrivateMatch(Player host, Map<UUID, GameTeam> participants,
                                     String stageName, String paletteSpec) {
        return startPrivateMatch(host, participants, stageName, paletteSpec, RuleType.TURF_WAR);
    }

    public boolean startPrivateMatch(Player host, Map<UUID, GameTeam> participants,
                                     String stageName, String paletteSpec, RuleType rule) {
        if (active != null) {
            host.sendMessage(Text.error("現在別の試合が進行中です。終了後に開始してください。"));
            return false;
        }
        if (stageName != null && !stageName.isBlank() && plugin.stages().has(stageName)) {
            if (!stageName.equalsIgnoreCase(plugin.stages().selectedName())) {
                plugin.stages().select(stageName);
                arena.rebuild();
            }
        }
        if (!arena.ensureBuilt()) {
            host.sendMessage(Text.error("ステージの準備に失敗しました。管理者に確認してください。"));
            return false;
        }
        Match match = new Match(plugin, arena, settings, participants,
                PrivateMatchManager.MatchMode.PRIVATE, paletteSpec, rule);
        if (match.sessions().isEmpty()) {
            host.sendMessage(Text.error("オンラインの参加者がいません。"));
            return false;
        }
        active = match;
        match.start();
        return true;
    }

    public void stop(CommandSender sender) {
        if (active == null) {
            sender.sendMessage(Text.error("進行中の試合はありません。"));
            return;
        }
        active.forceStop();
        sender.sendMessage(Text.success("試合を終了します。"));
    }

    public void handleQuit(Player player) {
        queue.remove(player.getUniqueId());
        if (active != null && active.contains(player.getUniqueId())) {
            active.removePlayer(player, true);
        }
    }

    public void shutdown() {
        if (active != null) {
            active.cleanup();
            active = null;
        }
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
