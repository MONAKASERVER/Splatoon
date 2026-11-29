package jp.splatoon.integration.placeholder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable data exposed to PlaceholderAPI. Instances are assembled on the server thread;
 * placeholder evaluation only reads these copied values and is therefore safe from async callers.
 */
public final class PlaceholderSnapshot {

    private static final Pattern TOP_PATTERN = Pattern.compile(
            "^top_(rank|udemae|wins|painted)_([1-9][0-9]{0,2})_(name|value)$");

    public record PlayerProfile(
            String name,
            String rank,
            int level,
            int prestige,
            int exp,
            int expRequired,
            int expRemaining,
            double expPercent,
            String expBar,
            String udemae,
            int udemaePoints,
            int udemaeRequired,
            boolean inPromotion,
            int promotionWins,
            int promotionLosses,
            int matches,
            int wins,
            int losses,
            int draws,
            double winRate,
            int winStreak,
            int bestWinStreak,
            int kills,
            int deaths,
            double kdr,
            long painted,
            int goldMedals,
            int silverMedals,
            long rating,
            long coins,
            int tickets,
            int catalogLevel,
            int catalogExp,
            int catalogExpRequired,
            double catalogExpPercent,
            int ownedWeapons,
            int ownedGears,
            String weapon,
            String weaponId,
            String weaponCategory,
            String subWeapon,
            String specialWeapon,
            String loadout,
            String gearHead,
            String gearBody,
            String gearFeet,
            String species
    ) {
    }

    public record MatchPlayer(
            boolean queued,
            boolean playing,
            String team,
            String teamId,
            String teamColor,
            int kills,
            int deaths,
            double kdr,
            int painted,
            int specialUses,
            double ink,
            double inkPercent,
            String inkBar,
            double special,
            double specialPercent,
            String specialBar,
            boolean specialReady,
            boolean alive,
            boolean squidForm,
            boolean submerged,
            boolean superJumping,
            String weapon,
            String weaponId,
            String weaponCategory,
            String subWeapon,
            String specialWeapon
    ) {
    }

    public record TeamStats(int players, int painted, double percent) {
        private static final TeamStats EMPTY = new TeamStats(0, 0, 0.0);
    }

    public record ServerStatus(
            int queueSize,
            int queueCountdown,
            String queueRule,
            String queueMode,
            boolean matchActive,
            String matchState,
            int matchPlayers,
            String matchRule,
            String matchMode,
            String stage,
            String selectedStage,
            int remainingTime,
            String remainingTimeFormatted,
            Map<String, TeamStats> teams
    ) {
        public ServerStatus {
            teams = Map.copyOf(teams);
        }

        TeamStats team(String id) {
            return id == null ? TeamStats.EMPTY : teams.getOrDefault(id, TeamStats.EMPTY);
        }

        TeamStats uniqueEnemy(String ownId) {
            TeamStats found = null;
            for (Map.Entry<String, TeamStats> entry : teams.entrySet()) {
                if (entry.getKey().equals(ownId) || entry.getValue().players() <= 0) {
                    continue;
                }
                if (found != null) {
                    return TeamStats.EMPTY;
                }
                found = entry.getValue();
            }
            return found == null ? TeamStats.EMPTY : found;
        }
    }

    public record RankingEntry(String name, String value) {
    }

    private final Map<UUID, PlayerProfile> profiles;
    private final Map<UUID, MatchPlayer> matchPlayers;
    private final ServerStatus server;
    private final Map<String, List<RankingEntry>> rankings;

    PlaceholderSnapshot(Map<UUID, PlayerProfile> profiles,
                        Map<UUID, MatchPlayer> matchPlayers,
                        ServerStatus server,
                        Map<String, List<RankingEntry>> rankings) {
        this.profiles = Map.copyOf(profiles);
        this.matchPlayers = Map.copyOf(matchPlayers);
        this.server = server;
        Map<String, List<RankingEntry>> rankingCopy = new LinkedHashMap<>();
        rankings.forEach((key, value) -> rankingCopy.put(key, List.copyOf(value)));
        this.rankings = Map.copyOf(rankingCopy);
    }

    public static PlaceholderSnapshot empty() {
        return new PlaceholderSnapshot(Map.of(), Map.of(),
                new ServerStatus(0, 0, "-", "-", false, "idle", 0,
                        "-", "-", "-", "-", 0, "00:00",
                        Map.of("alpha", TeamStats.EMPTY, "bravo", TeamStats.EMPTY,
                                "charlie", TeamStats.EMPTY)),
                Map.of("rank", List.of(), "udemae", List.of(),
                        "wins", List.of(), "painted", List.of()));
    }

    /** Resolves the part after {@code splatoon_}. Unknown parameters return {@code null}. */
    public String resolve(UUID playerId, String rawParameter) {
        if (rawParameter == null || rawParameter.isBlank()) {
            return null;
        }
        String parameter = rawParameter.trim().toLowerCase(Locale.ROOT);
        Matcher topMatcher = TOP_PATTERN.matcher(parameter);
        if (topMatcher.matches()) {
            return resolveRanking(topMatcher);
        }

        String serverValue = resolveServer(parameter);
        if (serverValue != null) {
            return serverValue;
        }

        PlayerProfile profile = playerId == null ? null : profiles.get(playerId);
        MatchPlayer match = playerId == null ? null : matchPlayers.get(playerId);
        return switch (parameter) {
            case "rank" -> profile == null ? "-" : profile.rank();
            case "level" -> integer(profile == null ? 0 : profile.level());
            case "prestige" -> integer(profile == null ? 0 : profile.prestige());
            case "exp" -> integer(profile == null ? 0 : profile.exp());
            case "exp_required" -> integer(profile == null ? 0 : profile.expRequired());
            case "exp_remaining" -> integer(profile == null ? 0 : profile.expRemaining());
            case "exp_percent" -> decimal(profile == null ? 0.0 : profile.expPercent());
            case "exp_bar" -> profile == null ? "-" : profile.expBar();
            case "udemae" -> profile == null ? "-" : profile.udemae();
            case "udemae_points" -> integer(profile == null ? 0 : profile.udemaePoints());
            case "udemae_required" -> integer(profile == null ? 0 : profile.udemaeRequired());
            case "in_promotion" -> bool(profile != null && profile.inPromotion());
            case "promotion_wins" -> integer(profile == null ? 0 : profile.promotionWins());
            case "promotion_losses" -> integer(profile == null ? 0 : profile.promotionLosses());

            case "matches" -> integer(profile == null ? 0 : profile.matches());
            case "wins" -> integer(profile == null ? 0 : profile.wins());
            case "losses" -> integer(profile == null ? 0 : profile.losses());
            case "draws" -> integer(profile == null ? 0 : profile.draws());
            case "winrate" -> decimal(profile == null ? 0.0 : profile.winRate());
            case "win_streak" -> integer(profile == null ? 0 : profile.winStreak());
            case "best_win_streak" -> integer(profile == null ? 0 : profile.bestWinStreak());
            case "kills" -> integer(profile == null ? 0 : profile.kills());
            case "deaths" -> integer(profile == null ? 0 : profile.deaths());
            case "kdr" -> decimal(profile == null ? 0.0 : profile.kdr());
            case "painted" -> longInteger(profile == null ? 0L : profile.painted());
            case "gold_medals" -> integer(profile == null ? 0 : profile.goldMedals());
            case "silver_medals" -> integer(profile == null ? 0 : profile.silverMedals());
            case "rating" -> longInteger(profile == null ? 0L : profile.rating());

            case "coins" -> longInteger(profile == null ? 0L : profile.coins());
            case "coins_formatted" -> grouped(profile == null ? 0L : profile.coins());
            case "tickets" -> integer(profile == null ? 0 : profile.tickets());
            case "catalog_level" -> integer(profile == null ? 0 : profile.catalogLevel());
            case "catalog_exp" -> integer(profile == null ? 0 : profile.catalogExp());
            case "catalog_exp_required" -> integer(profile == null ? 0 : profile.catalogExpRequired());
            case "catalog_exp_percent" -> decimal(profile == null ? 0.0 : profile.catalogExpPercent());
            case "owned_weapons" -> integer(profile == null ? 0 : profile.ownedWeapons());
            case "owned_gears" -> integer(profile == null ? 0 : profile.ownedGears());

            case "weapon" -> matchWeapon(match, profile, ValueKind.NAME);
            case "weapon_id" -> matchWeapon(match, profile, ValueKind.ID);
            case "weapon_category" -> matchWeapon(match, profile, ValueKind.CATEGORY);
            case "sub_weapon" -> matchWeapon(match, profile, ValueKind.SUB);
            case "special_weapon" -> matchWeapon(match, profile, ValueKind.SPECIAL);
            case "loadout" -> profile == null ? "-" : profile.loadout();
            case "gear_head" -> profile == null ? "-" : profile.gearHead();
            case "gear_body" -> profile == null ? "-" : profile.gearBody();
            case "gear_feet" -> profile == null ? "-" : profile.gearFeet();
            case "species" -> profile == null ? "-" : profile.species();

            case "queued" -> bool(match != null && match.queued());
            case "playing" -> bool(match != null && match.playing());
            case "team" -> match == null ? "-" : match.team();
            case "team_id" -> match == null ? "-" : match.teamId();
            case "team_color" -> match == null ? "-" : match.teamColor();
            case "match_kills" -> integer(match == null ? 0 : match.kills());
            case "match_deaths" -> integer(match == null ? 0 : match.deaths());
            case "match_kdr" -> decimal(match == null ? 0.0 : match.kdr());
            case "match_painted" -> integer(match == null ? 0 : match.painted());
            case "match_special_uses" -> integer(match == null ? 0 : match.specialUses());
            case "ink" -> decimal(match == null ? 0.0 : match.ink());
            case "ink_percent" -> decimal(match == null ? 0.0 : match.inkPercent());
            case "ink_bar" -> match == null || !match.playing() ? "-" : match.inkBar();
            case "special" -> decimal(match == null ? 0.0 : match.special());
            case "special_percent" -> decimal(match == null ? 0.0 : match.specialPercent());
            case "special_bar" -> match == null || !match.playing() ? "-" : match.specialBar();
            case "special_ready" -> bool(match != null && match.specialReady());
            case "alive" -> bool(match != null && match.playing() && match.alive());
            case "squid_form" -> bool(match != null && match.squidForm());
            case "submerged" -> bool(match != null && match.submerged());
            case "super_jumping" -> bool(match != null && match.superJumping());

            case "team_players" -> integer(ownTeam(match).players());
            case "team_painted" -> integer(ownTeam(match).painted());
            case "team_percent" -> decimal(ownTeam(match).percent());
            case "enemy_painted" -> integer(enemyTeam(match).painted());
            case "enemy_percent" -> decimal(enemyTeam(match).percent());
            default -> null;
        };
    }

    private String resolveServer(String parameter) {
        return switch (parameter) {
            case "queue_size" -> integer(server.queueSize());
            case "queue_countdown" -> integer(server.queueCountdown());
            case "queue_rule" -> server.queueRule();
            case "queue_mode" -> server.queueMode();
            case "match_active" -> bool(server.matchActive());
            case "match_state" -> server.matchState();
            case "match_players" -> integer(server.matchPlayers());
            case "match_rule" -> server.matchRule();
            case "match_mode" -> server.matchMode();
            case "stage" -> server.stage();
            case "selected_stage" -> server.selectedStage();
            case "remaining_time" -> integer(server.remainingTime());
            case "remaining_time_formatted" -> server.remainingTimeFormatted();
            case "alpha_percent" -> decimal(server.team("alpha").percent());
            case "bravo_percent" -> decimal(server.team("bravo").percent());
            case "charlie_percent" -> decimal(server.team("charlie").percent());
            case "alpha_players" -> integer(server.team("alpha").players());
            case "bravo_players" -> integer(server.team("bravo").players());
            case "charlie_players" -> integer(server.team("charlie").players());
            default -> null;
        };
    }

    private String resolveRanking(Matcher matcher) {
        int position;
        try {
            position = Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException ignored) {
            return null;
        }
        if (position < 1 || position > 100) {
            return null;
        }
        List<RankingEntry> entries = rankings.get(matcher.group(1));
        RankingEntry entry = entries != null && entries.size() >= position
                ? entries.get(position - 1) : null;
        if ("name".equals(matcher.group(3))) {
            return entry == null ? "-" : entry.name();
        }
        return entry == null ? "0" : entry.value();
    }

    private TeamStats ownTeam(MatchPlayer match) {
        return match == null ? TeamStats.EMPTY : server.team(match.teamId());
    }

    private TeamStats enemyTeam(MatchPlayer match) {
        return match == null ? TeamStats.EMPTY : server.uniqueEnemy(match.teamId());
    }

    private enum ValueKind { NAME, ID, CATEGORY, SUB, SPECIAL }

    private static String matchWeapon(MatchPlayer match, PlayerProfile profile, ValueKind kind) {
        if (match != null && match.playing()) {
            return switch (kind) {
                case NAME -> match.weapon();
                case ID -> match.weaponId();
                case CATEGORY -> match.weaponCategory();
                case SUB -> match.subWeapon();
                case SPECIAL -> match.specialWeapon();
            };
        }
        if (profile == null) {
            return "-";
        }
        return switch (kind) {
            case NAME -> profile.weapon();
            case ID -> profile.weaponId();
            case CATEGORY -> profile.weaponCategory();
            case SUB -> profile.subWeapon();
            case SPECIAL -> profile.specialWeapon();
        };
    }

    private static String integer(int value) {
        return Integer.toString(value);
    }

    private static String longInteger(long value) {
        return Long.toString(value);
    }

    private static String decimal(double value) {
        double safe = Double.isFinite(value) ? value : 0.0;
        return String.format(Locale.ROOT, "%.2f", safe);
    }

    private static String grouped(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String bool(boolean value) {
        return Boolean.toString(value);
    }
}
