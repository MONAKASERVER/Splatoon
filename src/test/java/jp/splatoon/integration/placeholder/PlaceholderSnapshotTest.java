package jp.splatoon.integration.placeholder;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;

class PlaceholderSnapshotTest {

    private static final UUID PLAYER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");

    @Test
    void resolvesProfileMatchAndServerValuesWithStableFormatting() {
        PlaceholderSnapshot snapshot = populatedSnapshot(false);

        assertEquals("A-", snapshot.resolve(PLAYER_ID, "rank"));
        assertEquals("25", snapshot.resolve(PLAYER_ID, "level"));
        assertEquals("50.00", snapshot.resolve(PLAYER_ID, "exp_percent"));
        assertEquals("12.35", snapshot.resolve(PLAYER_ID, "winrate"));
        assertEquals("1,234,567", snapshot.resolve(PLAYER_ID, "coins_formatted"));
        assertEquals("true", snapshot.resolve(PLAYER_ID, "playing"));
        assertEquals("#FF7A00", snapshot.resolve(PLAYER_ID, "team_color"));
        assertEquals("4.00", snapshot.resolve(PLAYER_ID, "match_kdr"));
        assertEquals("01:35", snapshot.resolve(null, "remaining_time_formatted"));
        assertEquals("45.50", snapshot.resolve(null, "alpha_percent"));
    }

    @Test
    void returnsDocumentedDefaultsWithoutCreatingPlayerData() {
        PlaceholderSnapshot empty = PlaceholderSnapshot.empty();
        UUID unknown = UUID.fromString("20000000-0000-0000-0000-000000000002");

        assertEquals("0", empty.resolve(unknown, "coins"));
        assertEquals("-", empty.resolve(unknown, "weapon"));
        assertEquals("false", empty.resolve(unknown, "queued"));
        assertEquals("0", empty.resolve(null, "queue_size"));
        assertNull(empty.resolve(unknown, "does_not_exist"));
        assertNull(empty.resolve(unknown, ""));
        assertNull(empty.resolve(unknown, null));
    }

    @Test
    void resolvesOnlyExistingLeaderboardKindsAndPositionsOneToOneHundred() {
        PlaceholderSnapshot snapshot = populatedSnapshot(false);

        assertEquals("Alice", snapshot.resolve(null, "top_rank_1_name"));
        assertEquals("250", snapshot.resolve(null, "top_rank_1_value"));
        assertEquals("-", snapshot.resolve(null, "top_rank_100_name"));
        assertEquals("0", snapshot.resolve(null, "top_rank_100_value"));
        assertNull(snapshot.resolve(null, "top_rank_101_name"));
        assertNull(snapshot.resolve(null, "top_kills_1_name"));
    }

    @Test
    void doesNotInventAnEnemyValueWhenMultipleEnemyTeamsAreActive() {
        PlaceholderSnapshot ambiguous = populatedSnapshot(true);
        PlaceholderSnapshot unambiguous = populatedSnapshot(false);

        assertEquals("0", ambiguous.resolve(PLAYER_ID, "enemy_painted"));
        assertEquals("0.00", ambiguous.resolve(PLAYER_ID, "enemy_percent"));
        assertEquals("800", unambiguous.resolve(PLAYER_ID, "enemy_painted"));
        assertEquals("40.00", unambiguous.resolve(PLAYER_ID, "enemy_percent"));
        assertEquals("300", ambiguous.resolve(null, "charlie_players"));
    }

    @Test
    void remainsReadOnlyAndThreadSafeUnderRepeatedParallelEvaluation() {
        PlaceholderSnapshot snapshot = populatedSnapshot(false);
        assertTimeout(Duration.ofSeconds(3), () ->
                IntStream.range(0, 20_000).parallel().forEach(index -> {
                    String value = snapshot.resolve(PLAYER_ID,
                            index % 2 == 0 ? "coins" : "match_painted");
                    assertEquals(index % 2 == 0 ? "1234567" : "345", value);
                }));
        assertEquals("1234567", snapshot.resolve(PLAYER_ID, "coins"));
    }

    @Test
    void everyDocumentedPlaceholderResolves() {
        PlaceholderSnapshot snapshot = populatedSnapshot(false);
        List<String> parameters = List.of(
                "rank", "level", "prestige", "exp", "exp_required", "exp_remaining", "exp_percent",
                "exp_bar", "udemae", "udemae_points", "udemae_required", "in_promotion",
                "promotion_wins", "promotion_losses", "matches", "wins", "losses", "draws", "winrate",
                "win_streak", "best_win_streak", "kills", "deaths", "kdr", "painted", "gold_medals",
                "silver_medals", "rating", "coins", "coins_formatted", "tickets", "catalog_level",
                "catalog_exp", "catalog_exp_required", "catalog_exp_percent", "owned_weapons", "owned_gears",
                "weapon", "weapon_id", "weapon_category", "sub_weapon", "special_weapon", "loadout",
                "gear_head", "gear_body", "gear_feet", "species", "queue_size", "queue_countdown",
                "queue_rule", "queue_mode", "match_active", "match_state", "match_players", "match_rule",
                "match_mode", "stage", "selected_stage", "remaining_time", "remaining_time_formatted",
                "queued", "playing", "team", "team_id", "team_color", "match_kills", "match_deaths",
                "match_kdr", "match_painted", "match_special_uses", "ink", "ink_percent", "ink_bar",
                "special", "special_percent", "special_bar", "special_ready", "alive", "squid_form",
                "submerged", "super_jumping", "team_players", "team_painted", "team_percent",
                "enemy_painted", "enemy_percent", "alpha_percent", "bravo_percent", "charlie_percent",
                "alpha_players", "bravo_players", "charlie_players", "top_rank_1_name", "top_rank_1_value",
                "top_udemae_1_name", "top_udemae_1_value", "top_wins_1_name", "top_wins_1_value",
                "top_painted_1_name", "top_painted_1_value");

        for (String parameter : parameters) {
            String value = snapshot.resolve(PLAYER_ID, parameter);
            if (value == null) {
                throw new AssertionError("Documented placeholder did not resolve: " + parameter);
            }
        }
    }

    private static PlaceholderSnapshot populatedSnapshot(boolean thirdTeamActive) {
        PlaceholderSnapshot.PlayerProfile profile = new PlaceholderSnapshot.PlayerProfile(
                "Alice", "A-", 25, 2, 500, 1000, 500, 50.0, "█████░░░░░",
                "S", 600, 900, true, 2, 1,
                81, 50, 25, 6, 12.345, 3, 10,
                120, 60, 2.0, 456_789L, 20, 30, 9876L,
                1_234_567L, 9, 40, 4750, 9500, 50.0, 12, 15,
                "スプラシューター", "splattershot", "シューター", "スプラッシュボム", "ウルトラショット",
                "セット 2", "ヘッドバンド", "Tシャツ", "スニーカー", "インクリング");
        PlaceholderSnapshot.MatchPlayer match = new PlaceholderSnapshot.MatchPlayer(
                false, true, "オレンジ", "alpha", "#FF7A00",
                8, 2, 4.0, 345, 2, 75.0, 75.0, "████████░░",
                80.0, 80.0, "████████░░", false, true, false, true, false,
                "スプラシューター", "splattershot", "シューター", "スプラッシュボム", "ウルトラショット");
        Map<String, PlaceholderSnapshot.TeamStats> teams = Map.of(
                "alpha", new PlaceholderSnapshot.TeamStats(4, 910, 45.5),
                "bravo", new PlaceholderSnapshot.TeamStats(4, 800, 40.0),
                "charlie", new PlaceholderSnapshot.TeamStats(thirdTeamActive ? 300 : 0,
                        thirdTeamActive ? 300 : 0, thirdTeamActive ? 15.0 : 0.0));
        PlaceholderSnapshot.ServerStatus server = new PlaceholderSnapshot.ServerStatus(
                3, 12, "ナワバリバトル", "レギュラーマッチ", true, "playing", 8,
                "ナワバリバトル", "レギュラーマッチ", "ユノハナ大渓谷", "ユノハナ大渓谷",
                95, "01:35", teams);
        Map<String, List<PlaceholderSnapshot.RankingEntry>> rankings = Map.of(
                "rank", List.of(new PlaceholderSnapshot.RankingEntry("Alice", "250")),
                "udemae", List.of(new PlaceholderSnapshot.RankingEntry("Alice", "9876")),
                "wins", List.of(new PlaceholderSnapshot.RankingEntry("Alice", "50")),
                "painted", List.of(new PlaceholderSnapshot.RankingEntry("Alice", "456789")));
        return new PlaceholderSnapshot(Map.of(PLAYER_ID, profile), Map.of(PLAYER_ID, match), server, rankings);
    }
}
