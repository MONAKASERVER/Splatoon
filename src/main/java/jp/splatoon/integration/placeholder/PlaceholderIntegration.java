package jp.splatoon.integration.placeholder;

import jp.splatoon.Arena;
import jp.splatoon.EconomyManager;
import jp.splatoon.GameManager;
import jp.splatoon.GameTeam;
import jp.splatoon.GearItem;
import jp.splatoon.GearSlot;
import jp.splatoon.LoadoutManager;
import jp.splatoon.Match;
import jp.splatoon.PlayerSession;
import jp.splatoon.PrivateMatchManager;
import jp.splatoon.RankManager;
import jp.splatoon.RuleType;
import jp.splatoon.SplatoonPlugin;
import jp.splatoon.Stage;
import jp.splatoon.WeaponType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Optional PlaceholderAPI lifecycle and main-thread snapshot producer. */
public final class PlaceholderIntegration {

    private static final long FAST_INTERVAL_TICKS = 5L;
    private static final long PROFILE_INTERVAL_TICKS = 20L;
    private static final long RANKING_INTERVAL_TICKS = 200L;

    private final SplatoonPlugin plugin;
    private final AtomicReference<PlaceholderSnapshot> current =
            new AtomicReference<>(PlaceholderSnapshot.empty());
    private Map<UUID, PlaceholderSnapshot.PlayerProfile> profiles = Map.of();
    private Map<String, List<PlaceholderSnapshot.RankingEntry>> rankings = Map.of();
    private SplatoonExpansion expansion;
    private BukkitTask task;
    private long elapsedTicks;
    private long lastErrorLogAt;

    public PlaceholderIntegration(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean enable() {
        if (expansion != null || task != null) {
            return true;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return false;
        }
        try {
            refreshProfiles();
            refreshRankings();
            refreshFast();
            SplatoonExpansion candidate = new SplatoonExpansion(plugin, current::get);
            if (!candidate.register()) {
                plugin.getLogger().warning("PlaceholderAPI expansion 'splatoon' を登録できませんでした。");
                return false;
            }
            expansion = candidate;
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick,
                    FAST_INTERVAL_TICKS, FAST_INTERVAL_TICKS);
            plugin.getLogger().info("PlaceholderAPI 連携を有効化しました (%splatoon_rank%)。");
            return true;
        } catch (LinkageError | RuntimeException ex) {
            plugin.getLogger().warning("PlaceholderAPI 連携の初期化に失敗しました。本体は継続します: "
                    + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            disable();
            return false;
        }
    }

    public void disable() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (expansion != null) {
            try {
                expansion.unregister();
            } catch (LinkageError | RuntimeException ex) {
                plugin.getLogger().fine("PlaceholderAPI expansionの解除を省略しました: " + ex.getMessage());
            }
            expansion = null;
        }
        current.set(PlaceholderSnapshot.empty());
        profiles = Map.of();
        rankings = Map.of();
        elapsedTicks = 0L;
    }

    /** Refreshes all caches without waiting or touching Bukkit from an async caller. */
    public void refreshNow() {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, this::refreshNow);
            return;
        }
        try {
            refreshProfiles();
            refreshRankings();
            refreshFast();
            elapsedTicks = 0L;
        } catch (RuntimeException ex) {
            logRefreshError(ex);
        }
    }

    PlaceholderSnapshot snapshot() {
        return current.get();
    }

    private void tick() {
        try {
            elapsedTicks += FAST_INTERVAL_TICKS;
            if (elapsedTicks % PROFILE_INTERVAL_TICKS == 0L) {
                refreshProfiles();
            }
            if (elapsedTicks % RANKING_INTERVAL_TICKS == 0L) {
                refreshRankings();
            }
            refreshFast();
        } catch (RuntimeException ex) {
            logRefreshError(ex);
        }
    }

    private void logRefreshError(RuntimeException ex) {
        long now = System.currentTimeMillis();
        if (now - lastErrorLogAt < 60_000L) {
            return;
        }
        lastErrorLogAt = now;
        plugin.getLogger().warning("PlaceholderAPI用スナップショットの更新に失敗しました。直前値を維持します: "
                + ex.getClass().getSimpleName() + ": " + ex.getMessage());
    }

    private void refreshProfiles() {
        Map<UUID, RankManager.Record> rankRecords = plugin.ranks().records();
        Map<UUID, EconomyManager.Wallet> wallets = plugin.economy().wallets();
        Map<UUID, LoadoutManager.LoadoutView> loadouts = plugin.loadouts().readOnlyViews();
        Set<UUID> ids = new LinkedHashSet<>();
        ids.addAll(rankRecords.keySet());
        ids.addAll(wallets.keySet());
        ids.addAll(loadouts.keySet());

        Map<UUID, PlaceholderSnapshot.PlayerProfile> next = new LinkedHashMap<>();
        for (UUID uuid : ids) {
            RankManager.Record rank = rankRecords.get(uuid);
            EconomyManager.Wallet wallet = wallets.get(uuid);
            LoadoutManager.LoadoutView loadout = loadouts.get(uuid);
            next.put(uuid, profile(uuid, rank, wallet, loadout));
        }
        profiles = Map.copyOf(next);
    }

    private PlaceholderSnapshot.PlayerProfile profile(
            UUID uuid,
            RankManager.Record rank,
            EconomyManager.Wallet wallet,
            LoadoutManager.LoadoutView loadout) {
        String name = rank != null && rank.lastName != null ? rank.lastName
                : wallet != null && wallet.lastName != null ? wallet.lastName
                : uuid.toString().substring(0, 8);

        int expRequired = rank == null ? 0 : rank.expNeededForNextLevel();
        int exp = rank == null ? 0 : Math.max(0, rank.exp);
        int expRemaining = Math.max(0, expRequired - exp);
        double expPercent = percent(exp, expRequired);
        int udemaeRequired = rank == null || rank.udemae.isMax() ? 0 : rank.udemae.pointsToNext();

        int catalogRequired = wallet == null || wallet.catalogLevel >= EconomyManager.MAX_CATALOG_LEVEL
                ? 0 : EconomyManager.CATALOG_EXP_PER_LEVEL;
        double catalogPercent = wallet == null ? 0.0
                : wallet.catalogLevel >= EconomyManager.MAX_CATALOG_LEVEL
                ? 100.0 : percent(wallet.catalogExp, catalogRequired);

        WeaponType weapon = loadout == null ? null : loadout.weapon();
        return new PlaceholderSnapshot.PlayerProfile(
                name,
                rank == null ? "-" : rank.rankLabel(),
                rank == null ? 0 : rank.level,
                rank == null ? 0 : rank.prestige,
                exp,
                expRequired,
                expRemaining,
                expPercent,
                rank == null ? "-" : RankManager.progressBar(exp, expRequired, 10),
                rank == null ? "-" : rank.udemae.displayName(),
                rank == null ? 0 : rank.udemaePoints,
                udemaeRequired,
                rank != null && rank.inPromotion,
                rank == null ? 0 : rank.promoWins,
                rank == null ? 0 : rank.promoLosses,
                rank == null ? 0 : rank.totalMatches(),
                rank == null ? 0 : rank.wins,
                rank == null ? 0 : rank.losses,
                rank == null ? 0 : rank.draws,
                rank == null ? 0.0 : rank.winRate(),
                rank == null ? 0 : rank.winStreak,
                rank == null ? 0 : rank.bestWinStreak,
                rank == null ? 0 : rank.totalKills,
                rank == null ? 0 : rank.totalDeaths,
                rank == null ? 0.0 : rank.kdRatio(),
                rank == null ? 0L : rank.totalPainted,
                rank == null ? 0 : rank.goldMedals,
                rank == null ? 0 : rank.silverMedals,
                rank == null ? 0L : rank.ratingScore(),
                wallet == null ? 0L : wallet.coins,
                wallet == null ? 0 : wallet.weaponTickets,
                wallet == null ? 0 : wallet.catalogLevel,
                wallet == null ? 0 : wallet.catalogExp,
                catalogRequired,
                catalogPercent,
                wallet == null ? 0 : wallet.ownedWeapons.size(),
                wallet == null ? 0 : wallet.ownedGears.size(),
                weapon == null ? "-" : weapon.displayName(),
                weapon == null ? "-" : weapon.id(),
                weapon == null ? "-" : weapon.category(),
                weapon == null ? "-" : weapon.subWeapon().displayName(),
                weapon == null ? "-" : weapon.specialWeapon().displayName(),
                loadout == null ? "-" : "セット " + (loadout.activeSet() + 1),
                gearName(wallet, GearSlot.HEAD),
                gearName(wallet, GearSlot.CLOTHING),
                gearName(wallet, GearSlot.SHOES),
                wallet == null || wallet.species == null ? "-" : wallet.species.fullName());
    }

    private static String gearName(EconomyManager.Wallet wallet, GearSlot slot) {
        if (wallet == null) {
            return "-";
        }
        String id = wallet.equippedGear.get(slot);
        GearItem gear = GearItem.byId(id);
        return gear == null ? "-" : gear.displayName();
    }

    private void refreshRankings() {
        Map<String, List<PlaceholderSnapshot.RankingEntry>> next = new LinkedHashMap<>();
        next.put("rank", ranking(RankManager.LeaderboardKind.RANK));
        next.put("udemae", ranking(RankManager.LeaderboardKind.UDEMAE));
        next.put("wins", ranking(RankManager.LeaderboardKind.WINS));
        next.put("painted", ranking(RankManager.LeaderboardKind.PAINT));
        rankings = Map.copyOf(next);
    }

    private List<PlaceholderSnapshot.RankingEntry> ranking(RankManager.LeaderboardKind kind) {
        List<PlaceholderSnapshot.RankingEntry> result = new ArrayList<>();
        for (RankManager.Record record : plugin.ranks().leaderboard(kind, 100)) {
            String value = switch (kind) {
                case RANK -> Integer.toString(record.effectiveRank());
                case UDEMAE -> Long.toString(record.ratingScore());
                case WINS -> Integer.toString(record.wins);
                case PAINT -> Long.toString(record.totalPainted);
            };
            result.add(new PlaceholderSnapshot.RankingEntry(
                    record.lastName == null ? "-" : record.lastName, value));
        }
        return List.copyOf(result);
    }

    private void refreshFast() {
        GameManager games = plugin.games();
        Match active = games.active();
        Map<UUID, PlaceholderSnapshot.MatchPlayer> players = new LinkedHashMap<>();
        EnumMap<GameTeam, Integer> counts = new EnumMap<>(GameTeam.class);
        for (GameTeam team : GameTeam.values()) {
            counts.put(team, 0);
        }

        if (active != null) {
            for (PlayerSession session : active.allSessions()) {
                counts.merge(session.team, 1, Integer::sum);
                players.put(session.uuid, matchPlayer(session));
            }
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!players.containsKey(player.getUniqueId()) && games.isQueued(player)) {
                GameTeam team = games.queuedTeam(player);
                players.put(player.getUniqueId(), queuedPlayer(team));
            }
        }

        Map<String, PlaceholderSnapshot.TeamStats> teams = new LinkedHashMap<>();
        for (GameTeam team : GameTeam.values()) {
            String id = teamId(team);
            int painted = active == null ? 0 : plugin.arena().paintedCount(team);
            double pct = active == null ? 0.0 : plugin.arena().percent(team);
            teams.put(id, new PlaceholderSnapshot.TeamStats(counts.getOrDefault(team, 0), painted, pct));
        }

        Stage stage = active == null ? null : plugin.arena().stage();
        int remaining = active == null ? 0 : active.remainingSeconds();
        RuleType queueRule = games.queueRule();
        PrivateMatchManager.MatchMode queueMode = games.queueMode();
        PlaceholderSnapshot.ServerStatus server = new PlaceholderSnapshot.ServerStatus(
                games.queueSize(),
                Math.max(0, games.queueCountdown()),
                queueRule == null ? "-" : queueRule.displayName(),
                queueMode == null ? "-" : queueMode.displayName(),
                active != null,
                active == null ? "idle" : active.state().name().toLowerCase(Locale.ROOT),
                active == null ? 0 : active.sessions().size(),
                active == null ? "-" : active.rule().displayName(),
                active == null ? "-" : active.matchMode().displayName(),
                stage == null ? "-" : stage.name(),
                plugin.stages().selectedName() == null ? "-" : plugin.stages().selectedName(),
                remaining,
                formatTime(remaining),
                teams);
        current.set(new PlaceholderSnapshot(profiles, players, server, rankings));
    }

    private PlaceholderSnapshot.MatchPlayer matchPlayer(PlayerSession session) {
        double inkPercent = percent(session.ink, plugin.settings().inkMax);
        double specialPercent = Math.max(0.0, Math.min(100.0, session.special));
        WeaponType weapon = session.weapon;
        return new PlaceholderSnapshot.MatchPlayer(
                false,
                true,
                session.team.displayName(),
                teamId(session.team),
                teamColor(session.team),
                session.kills,
                session.deaths,
                session.deaths <= 0 ? session.kills : (double) session.kills / session.deaths,
                session.paintedBlocks,
                session.specialUses,
                Math.max(0.0, session.ink),
                inkPercent,
                RankManager.progressBar((int) Math.round(Math.max(0.0, session.ink)),
                        (int) Math.round(plugin.settings().inkMax), 10),
                Math.max(0.0, session.special),
                specialPercent,
                RankManager.progressBar((int) Math.round(specialPercent), 100, 10),
                session.specialFull(),
                session.alive,
                session.squidForm,
                session.submergedInInk,
                session.superJumping,
                weapon == null ? "-" : weapon.displayName(),
                weapon == null ? "-" : weapon.id(),
                weapon == null ? "-" : weapon.category(),
                weapon == null ? "-" : weapon.subWeapon().displayName(),
                weapon == null ? "-" : weapon.specialWeapon().displayName());
    }

    private PlaceholderSnapshot.MatchPlayer queuedPlayer(GameTeam team) {
        return new PlaceholderSnapshot.MatchPlayer(
                true, false,
                team == null ? "-" : team.displayName(),
                team == null ? "-" : teamId(team),
                team == null ? "-" : teamColor(team),
                0, 0, 0.0, 0, 0,
                0.0, 0.0, "-", 0.0, 0.0, "-",
                false, false, false, false, false,
                "-", "-", "-", "-", "-");
    }

    private static String teamId(GameTeam team) {
        return switch (team) {
            case ORANGE -> "alpha";
            case BLUE -> "bravo";
            case GREEN -> "charlie";
        };
    }

    private static String teamColor(GameTeam team) {
        return String.format(Locale.ROOT, "#%06X", team.colorDef().rgb());
    }

    private static double percent(double value, double max) {
        if (!Double.isFinite(value) || !Double.isFinite(max) || max <= 0.0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(100.0, value * 100.0 / max));
    }

    private static String formatTime(int seconds) {
        int safe = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60);
    }
}
