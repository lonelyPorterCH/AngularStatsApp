package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.integration.scoresaber.config.ScoresConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ScoresaberApiAdapterTest {
    @Test
    void missingLeaderboardsAreCheckedInTheRequestedRealm() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String base = """
                {"id":7,"maxScore":1000,"map":{"hash":"HASH","songName":"Song","levelAuthorName":"Mapper"},
                 "difficulty":{"difficulty":5,"gameMode":"SoloStandard"},
                 "realm":{"realmId":%d,"realmName":"test","leaderboardStatus":"%s","stars":7.5}}
                """;
        String url = "https://scoresaber.test/api/v2/leaderboards/7?realmId=2";
        server.expect(requestTo(url)).andRespond(withSuccess(base.formatted(2, "RANKED"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess(base.formatted(2, "UNRANKED"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess(base.formatted(1, "RANKED"), MediaType.APPLICATION_JSON));

        assertThat(adapter.findRankedLeaderboard(7, Realm.PPV3)).hasValueSatisfying(
                metadata -> assertThat(metadata.stars()).isEqualTo(7.5));
        assertThat(adapter.findRankedLeaderboard(7, Realm.PPV3)).isEmpty();
        assertThat(adapter.findRankedLeaderboard(7, Realm.PPV3)).isEmpty();
        server.verify();
    }

    @Test
    void missingLeaderboardCheckRejectsIncompleteStatusData() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/leaderboards/7?realmId=1"))
                .andRespond(withSuccess("""
                        {"id":7,"maxScore":1000,"map":{"hash":"HASH","songName":"Song","levelAuthorName":"Mapper"},
                         "difficulty":{"difficulty":5,"gameMode":"SoloStandard"},
                         "realm":{"leaderboardStatus":"UNRANKED","stars":7.5}}
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.findRankedLeaderboard(7, Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("incomplete or mismatched");
        server.verify();
    }

    @Test
    void missingLeaderboardCheckRejectsUnexpectedRealm() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/leaderboards/7?realmId=1"))
                .andRespond(withSuccess("""
                        {"id":7,"maxScore":1000,"map":{"hash":"HASH","songName":"Song","levelAuthorName":"Mapper"},
                         "difficulty":{"difficulty":5,"gameMode":"SoloStandard"},
                         "realm":{"realmId":2,"leaderboardStatus":"RANKED","stars":7.5}}
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.findRankedLeaderboard(7, Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("unexpected realm");
        server.verify();
    }

    @Test
    void requestsPpv3ForRecentAndTopScores() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/123/scores?page=1&limit=100&sort=recent&realmId=2"))
                .andRespond(withSuccess("{\"data\":[],\"metadata\":{\"page\":1,\"itemsPerPage\":100,\"totalItems\":0,\"totalPages\":0}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://scoresaber.test/api/v2/players/123/scores?page=1&limit=10&sort=top&realmId=2"))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        assertThat(adapter.loadScores("123", Realm.PPV3)).isEmpty();
        assertThat(adapter.loadTopScores("123", Realm.PPV3)).isEmpty();
        server.verify();
    }

    @Test
    void configuredClientUsesScoresaberEndpoints() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://scoresaber.com/api/v2/players/123"))
                .andRespond(withSuccess("""
                        {"id":"123","name":"Player","country":"CH","stats":{"rank":42}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://scoresaber.com/api/v2/players/123/scores?page=1&limit=10&sort=top&realmId=1"))
                .andRespond(withSuccess(pageOne(), MediaType.APPLICATION_JSON));

        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(ScoresConfiguration.class, ScoresaberApiAdapter.class)
                .withBean(RestClient.Builder.class, () -> builder)
                .run(context -> {
                    ScoresaberApiAdapter adapter = context.getBean(ScoresaberApiAdapter.class);
                    assertThat(adapter.getPlayerDetails("123")).hasValueSatisfying(
                            player -> assertThat(player.name()).isEqualTo("Player"));
                    assertThat(adapter.loadTopScores("123", Realm.DEFAULT)).hasSize(1);
                });
        server.verify();
    }

    @Test
    void mapsPaginateAndFilterEachLeaderboardIncludingRangeBoundaries() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String base = "https://scoresaber.test/api/v2/maps?page=%d&limit=14&sortDirection=desc&minStars=7.0&maxStars=7.5&realmId=1";
        server.expect(requestTo(base.formatted(1))).andRespond(withSuccess("""
                {"data":[{"id":1719815,"hash":"HASH","songName":"Song","levelAuthorName":"Mapper","leaderboards":[
                  {"id":1,"difficulty":7,"gameMode":"SoloStandard","rawDifficulty":"_Expert_SoloStandard","realm":{"realmId":1,"leaderboardStatus":"RANKED","stars":7.0}},
                  {"id":2,"difficulty":2,"gameMode":"SoloStandard","realm":{"leaderboardStatus":"RANKED","stars":10.91}},
                  {"id":3,"difficulty":2,"gameMode":"SoloStandard","realm":{"leaderboardStatus":"UNRANKED","stars":7.2}}
                ]}],"metadata":{"page":1,"itemsPerPage":14,"totalItems":2,"totalPages":2}}
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(base.formatted(2))).andRespond(withSuccess("""
                {"data":[{"hash":"HASH","songName":"Song","levelAuthorName":"Mapper","leaderboards":[
                  {"id":4,"difficulty":9,"gameMode":"SoloOneSaber","realm":{"leaderboardStatus":"RANKED","stars":7.5}}
                ]}],"metadata":{"page":2,"itemsPerPage":14,"totalItems":2,"totalPages":2}}
                """, MediaType.APPLICATION_JSON));

        var result = adapter.getMaps(7, 7.5, Realm.DEFAULT);
        assertThat(result).extracting(LeaderboardMetadata::leaderboardId).containsExactly(1L, 4L);
        assertThat(result.get(1).difficulty())
                .isEqualTo(new SongDifficulty("OneSaber", SongDifficulty.Level.EXPERT_PLUS));
        server.verify();
    }

    @Test
    void mapsRejectMissingPaginationInsteadOfReturningIncompletePlaylist() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/maps?page=1&limit=14&sortDirection=desc&minStars=7.0&maxStars=7.5&realmId=1"))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.getMaps(7, 7.5, Realm.DEFAULT)).isInstanceOf(IllegalStateException.class);
        server.verify();
    }

    @Test
    void topScoresRequestsTenByPpAndFetchesAgainInsteadOfCachingOrPersistingPp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String withoutAccuracy = pageOne().replace("\"accuracy\": 0.90,", "")
                .replace("\"maxScore\": 1000", "\"maxScore\": 0");
        for (String page : new String[]{pageOne(), withoutAccuracy.replace("2022-01-19", "2022-01-20")}) {
            server.expect(requestTo("https://scoresaber.test/api/v2/players/123/scores?page=1&limit=10&sort=top&realmId=1"))
                    .andExpect(header("Cache-Control", "no-cache, no-store"))
                    .andRespond(withSuccess(page, MediaType.APPLICATION_JSON));
        }

        var first = adapter.loadTopScores("123", Realm.DEFAULT);
        var second = adapter.loadTopScores("123", Realm.DEFAULT);

        assertThat(first).hasSize(1);
        assertThat(first.getFirst().leaderboardId()).isEqualTo(1475);
        assertThat(first.getFirst().timeSet()).isEqualTo(LocalDateTime.of(2022, 1, 19, 19, 9, 8));
        assertThat(second.getFirst().timeSet()).isEqualTo(LocalDateTime.of(2022, 1, 20, 19, 9, 8));
        server.verify();
    }

    @Test
    void topScoreFailuresAndMissingDataAreNotReportedAsSuccessfulEmptyResults() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String url = "https://scoresaber.test/api/v2/players/123/scores?page=1&limit=10&sort=top&realmId=1";
        server.expect(requestTo(url)).andRespond(withServerError());
        server.expect(requestTo(url)).andRespond(withSuccess("{\"data\":null}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.loadTopScores("123", Realm.DEFAULT)).isInstanceOf(org.springframework.web.client.RestClientException.class);
        assertThatThrownBy(() -> adapter.loadTopScores("123", Realm.DEFAULT)).isInstanceOf(IllegalStateException.class);
        assertThat(adapter.loadTopScores("123", Realm.DEFAULT)).isEmpty();
        server.verify();
    }

    @Test
    void scoreHistoryRejectsNonFiniteReportedAccuracy() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/123/scores?page=1&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageOne().replace("0.90", "1e309"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.loadScores("123", Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("non-finite");
        server.verify();
    }

    @Test
    void rejectsTopScoreEntriesMissingTheirScoreOrLeaderboardAtTheApiBoundary() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String url = "https://scoresaber.test/api/v2/players/123/scores?page=1&limit=10&sort=top&realmId=1";
        String validScore = """
                {"id":10,"accuracy":0.9,"modifiedScore":900,"createdAt":"2022-01-19T19:09:08Z","mods":[]}
                """.trim();
        String validLeaderboard = """
                {"id":1475,"difficulty":{"difficulty":5,"gameMode":"SoloStandard"},
                 "map":{"hash":"song-hash","songName":"Song","levelAuthorName":"Mapper"},
                 "maxScore":1000,"realm":{"leaderboardStatus":"RANKED","stars":7.5}}
                """.trim();
        String missingCreatedAtScore = validScore.replace(
                "\"createdAt\":\"2022-01-19T19:09:08Z\",", "");
        String leaderboardWithoutMap = validLeaderboard.replace(
                "\"map\":{\"hash\":\"song-hash\",\"songName\":\"Song\",\"levelAuthorName\":\"Mapper\"},", "");
        String leaderboardWithoutHash = validLeaderboard.replace("\"hash\":\"song-hash\",", "");
        String[] invalidEntries = {
                "null",
                "{\"score\":null,\"leaderboard\":" + validLeaderboard + "}",
                "{\"score\":" + validScore + ",\"leaderboard\":null}",
                "{\"score\":" + missingCreatedAtScore + ",\"leaderboard\":" + validLeaderboard + "}",
                "{\"score\":" + validScore + ",\"leaderboard\":" + leaderboardWithoutMap + "}",
                "{\"score\":" + validScore + ",\"leaderboard\":" + leaderboardWithoutHash + "}"
        };
        for (String invalidEntry : invalidEntries) {
            server.expect(requestTo(url))
                    .andRespond(withSuccess("{\"data\":[" + invalidEntry + "]}", MediaType.APPLICATION_JSON));
        }
        for (String invalidEntry : invalidEntries) {
            assertThatThrownBy(() -> adapter.loadTopScores("123", Realm.DEFAULT))
                    .as("invalid entry: %s", invalidEntry)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("incomplete top-score data");
        }

        server.verify();
    }

    @Test
    void fullHistoryScanReturnsRankedScoresFromEveryPage() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=1&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageOne(), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=2&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageTwo(), MediaType.APPLICATION_JSON));

        List<ScoreRecord> result = adapter.loadScores("player-1", Realm.DEFAULT);

        server.verify();
        assertThat(result).hasSize(2);
        assertThat(result).extracting(score -> score.event().accuracy()).containsExactly(90.0, 95.0);
        assertThat(result.get(1).event().noFail()).isTrue();
        assertThat(result).extracting(score -> score.event().fullCombo()).containsExactly(false, true);
        assertThat(result).extracting(score -> score.leaderboard().leaderboardId()).containsOnly(1475L);
        assertThat(result.get(1).leaderboard().difficulty())
                .isEqualTo(new SongDifficulty("Standard", SongDifficulty.Level.HARD));
    }

    @Test
    void incrementalScanAlsoExcludesUnrankedScores() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=1&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageOne(), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=2&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageTwo(), MediaType.APPLICATION_JSON));

        List<ScoreRecord> scores = adapter.loadScores("player-1", LocalDateTime.of(2022, 1, 18, 0, 0), Realm.DEFAULT);

        assertThat(scores).extracting(score -> score.leaderboard().leaderboardId()).containsExactly(1475L, 1475L);
        server.verify();
    }

    @Test
    void continuesHistoryScanAfterAPageWithOnlyUnrankedScores() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=1&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageOne().replace("\"RANKED\"", "\"UNRANKED\""), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=2&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageTwo(), MediaType.APPLICATION_JSON));

        List<ScoreRecord> scores = adapter.loadScores("player-1", Realm.DEFAULT);

        assertThat(scores).extracting(score -> score.event().accuracy()).containsExactly(95.0);
        server.verify();
    }

    @Test
    void scoreHistoryOverloadsRejectMissingPaginationMetadata() {
        LocalDateTime startDate = LocalDateTime.of(2022, 1, 1, 0, 0);

        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        String url = "https://scoresaber.test/api/v2/players/player-1/scores?page=1&limit=100&sort=recent&realmId=1";
        server.expect(requestTo(url)).andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.loadScores("player-1", Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("pagination metadata");
        assertThatThrownBy(() -> adapter.loadScores("player-1", startDate, Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("pagination metadata");
        server.verify();
    }

    @Test
    void incrementalScanStopsAtExclusiveStartDate() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://scoresaber.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ScoresaberApiAdapter adapter = createAdapter(builder);
        server.expect(requestTo("https://scoresaber.test/api/v2/players/player-1/scores?page=1&limit=100&sort=recent&realmId=1"))
                .andRespond(withSuccess(pageOne(), MediaType.APPLICATION_JSON));

        assertThat(adapter.loadScores("player-1", LocalDateTime.of(2022, 1, 19, 19, 9, 8), Realm.DEFAULT)).isEmpty();
        server.verify();
    }

    private static ScoresaberApiAdapter createAdapter(RestClient.Builder builder) {
        return new ScoresaberApiAdapter(builder.build(),
                "/api/v2/players/{playerId}/scores", "/api/v2/players/{playerId}");
    }

    private static String pageOne() {
        return """
                {
                  "data": [{
                    "score": {"id": 10, "accuracy": 0.90, "modifiedScore": 900, "createdAt": "2022-01-19T19:09:08Z", "mods": [], "fullCombo": false},
                    "leaderboard": {
                      "id": 1475,
                      "difficulty": {"difficulty": 5, "gameMode": "SoloStandard", "rawDifficulty": "_Hard_SoloStandard"},
                      "map": {"hash": "song-hash", "songName": "Song", "levelAuthorName": "Mapper"},
                      "maxScore": 1000,
                      "realm": {"leaderboardStatus": "RANKED", "stars": 7.5}
                    }
                  }],
                  "metadata": {"page": 1, "itemsPerPage": 100, "totalItems": 2, "totalPages": 2}
                }
                """;
    }

    private static String pageTwo() {
        return """
                {
                  "data": [
                    {
                      "score": {"id": 11, "accuracy": 0.95, "modifiedScore": 950, "createdAt": "2022-01-21T19:09:08Z", "mods": ["FS", "NF"], "fullCombo": true},
                      "leaderboard": {
                        "id": 1475,
                        "difficulty": {"difficulty": 5, "gameMode": "SoloStandard"},
                        "map": {"hash": "song-hash", "songName": "Song", "levelAuthorName": "Mapper"},
                        "maxScore": 1000,
                        "realm": {"leaderboardStatus": "RANKED", "stars": 7.5}
                      }
                    },
                    {
                      "score": {"id": 12, "accuracy": 0.80, "modifiedScore": 800, "createdAt": "2022-01-22T19:09:08Z", "mods": []},
                      "leaderboard": {
                        "id": 2000,
                        "difficulty": {"difficulty": 9, "gameMode": "SoloOneSaber"},
                        "map": {"hash": "another-hash", "songName": "Other", "levelAuthorName": "Another Mapper"},
                        "maxScore": 1000,
                        "realm": {"leaderboardStatus": "UNRANKED", "stars": 0.0}
                      }
                    }
                  ],
                  "metadata": {"page": 2, "itemsPerPage": 100, "totalItems": 3, "totalPages": 2}
                }
                """;
    }
}
