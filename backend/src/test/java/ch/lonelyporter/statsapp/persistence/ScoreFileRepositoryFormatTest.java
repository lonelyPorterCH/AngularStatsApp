package ch.lonelyporter.statsapp.persistence;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import ch.lonelyporter.statsapp.service.ScoreService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ScoreFileRepositoryFormatTest {
    private static final String HASH = "00DB999DD09E123C963B909B731E5D8AA0FA8B82";
    private static final LocalDateTime FIRST_DATE = LocalDateTime.of(2022, 1, 19, 19, 9, 8);
    @TempDir
    Path tempDir;

    @BeforeEach
    void createRealmDirectory() throws Exception {
        Files.createDirectories(tempDir.resolve("realms"));
    }

    @Test
    void newFormatComposesScoreEventsWithCompositeLeaderboardMetadataAndPreservesApiShape() throws Exception {
        ScoreFileRepository repository = createRepository();
        repository.addScores(Map.of(Realm.DEFAULT, List.of(
                scoreRecord(407243, FIRST_DATE, 54.0, 6.14),
                scoreRecord(407243, FIRST_DATE.plusDays(2), 61.0, 5.0),
                scoreRecord(407355, FIRST_DATE.plusDays(3), 70.0, 4.65)
        )), "player-1");

        String eventFile = Files.readString(tempDir.resolve("player-1.json"));
        String leaderboardFile = Files.readString(tempDir.resolve("realms").resolve("Default.json"));
        assertThat(eventFile).contains("\"leaderboardId\"").doesNotContain("\"songName\"", "\"stars\"");
        assertThat(leaderboardFile).contains("\"songName\"", "\"stars\"", "\"difficulty\"", "\"characteristic\":\"Standard\"");

        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        List<Score> scores = reloaded.loadScores("player-1", Realm.DEFAULT);

        assertThat(scores).hasSize(3);
        assertThat(scores).extracting(Score::leaderboardId).containsExactly(407243L, 407243L, 407355L);
        assertThat(scores).extracting(Score::songHash).containsOnly(HASH);
        assertThat(scores).extracting(Score::accuracy).containsExactly(54.0, 61.0, 70.0);
        assertThat(scores).extracting(Score::songName).containsOnly("song");
        assertThat(scores).extracting(Score::stars).containsExactly(6.14, 6.14, 4.65);
        assertThat(scores).extracting(Score::difficulty)
                .containsOnly(new SongDifficulty("Standard", SongDifficulty.Level.HARD));
        assertThat(scores).extracting(Score::noFail).containsOnly(true);
        assertThat(reloaded.mostRecentScoreDate("player-1")).contains(FIRST_DATE.plusDays(3));
        assertThat(reloaded.getAllPlayerIds()).containsExactly("player-1");

        String response = new ObjectMapper().writeValueAsString(scores);
        assertThat(response)
                .contains("\"leaderboardId\":407243", "\"songName\":\"song\"", "\"accuracy\":54.0", "\"timeSet\":\"2022-01-19T19:09:08\"")
                .contains("\"difficulty\":{\"characteristic\":\"Standard\",\"name\":\"Hard\"}")
                .contains("\"noFail\":true")
                .doesNotContain("\"id\"", "gameMode");
    }

    @Test
    void refreshingMetadataChangesComposedScoresAndLeavesHistoricalEventsUnchanged() throws Exception {
        var leaderboards = createLeaderboardRepository();
        ScoreFileRepository repository = createRepository(leaderboards);
        ScoreRecord historical = scoreRecord(1475, FIRST_DATE, 88.25, 7.2);
        repository.addScores(Map.of(Realm.DEFAULT, List.of(historical)), "player-1");
        String originalEvents = Files.readString(tempDir.resolve("player-1.json"));
        Score before = repository.loadScores("player-1", Realm.DEFAULT).getFirst();

        leaderboards.refreshScoreLeaderboards(List.of(new LeaderboardMetadata(1475, HASH, "renamed song",
                "new author", 8.1, new SongDifficulty("Standard", SongDifficulty.Level.HARD))), Realm.DEFAULT);

        Score after = repository.loadScores("player-1", Realm.DEFAULT).getFirst();
        assertThat(Files.readString(tempDir.resolve("player-1.json"))).isEqualTo(originalEvents);
        assertThat(after.timeSet()).isEqualTo(before.timeSet());
        assertThat(after.timeSetMillis()).isEqualTo(before.timeSetMillis());
        assertThat(after.accuracy()).isEqualTo(before.accuracy());
        assertThat(after.noFail()).isTrue();
        assertThat(after.songName()).isEqualTo("song");
        assertThat(after.levelAuthorName()).isEqualTo("author");
        assertThat(after.stars()).isEqualTo(8.1);
    }

    @Test
    void legacyScoreImportDoesNotChangeExistingLeaderboardStars() {
        ScoreFileRepository repository = createRepository();
        repository.addScores(Map.of(Realm.DEFAULT, List.of(scoreRecord(1475, FIRST_DATE, 88.25, 7.2))), "player-1");

        repository.addScores(Map.of(Realm.DEFAULT, List.of(new ScoreRecord(
                new ScoreEvent(1475, FIRST_DATE.plusDays(2), FIRST_DATE.plusDays(2)
                        .toInstant(java.time.ZoneOffset.UTC).toEpochMilli(), 91.5, HASH, false),
                new LeaderboardMetadata(1475, HASH, "changed name", "changed author", 8.1, null)))), "player-1");

        List<Score> scores = repository.loadScores("player-1", Realm.DEFAULT);
        assertThat(scores).hasSize(2);
        assertThat(scores).extracting(Score::stars).containsExactly(7.2, 7.2);
        assertThat(scores).extracting(Score::songName).containsOnly("song");
        assertThat(scores).extracting(Score::levelAuthorName).containsOnly("author");
        assertThat(scores).extracting(Score::timeSet).containsExactly(FIRST_DATE, FIRST_DATE.plusDays(2));
        assertThat(scores).extracting(Score::accuracy).containsExactly(88.25, 91.5);
        assertThat(scores).extracting(Score::difficulty)
                .containsOnly(new SongDifficulty("Standard", SongDifficulty.Level.HARD));
        assertThat(scores).extracting(Score::noFail).containsExactly(true, false);
    }

    @Test
    void oldEventsWithoutNoFailRemainUnknownRatherThanBecomingFalse() throws Exception {
        Files.writeString(tempDir.resolve("realms").resolve("Default.json"), """
                [{"leaderboardId":1475,"songHash":"%s","songName":"song","levelAuthorName":"author","stars":7.2}]
                """.formatted(HASH));
        Files.writeString(tempDir.resolve("123.json"), """
                [{"leaderboardId":1475,"songHash":"%s","timeSet":"2022-01-19T19:09:08",
                  "timeSetMillis":1642619348000,"accuracy":80}]
                """.formatted(HASH));
        ScoreFileRepository repository = createRepository();
        repository.readScores();

        assertThat(repository.loadScores("123", Realm.DEFAULT).getFirst().noFail()).isNull();
        assertThat(new ObjectMapper().writeValueAsString(repository.loadScores("123", Realm.DEFAULT)))
                .contains("\"noFail\":null");
    }

    @Test
    void oldFilesRemainReadableAndRefreshBackfillsDifficultyWithoutChangingStarsOrEvents() throws Exception {
        Files.writeString(tempDir.resolve("realms").resolve("Default.json"), """
                [{"leaderboardId":1475,"songHash":"%s","songName":"song","levelAuthorName":"author","stars":7.2}]
                """.formatted(HASH));
        var leaderboards = createLeaderboardRepository();
        ScoreFileRepository repository = createRepository(leaderboards);
        repository.readScores();
        repository.addScores(Map.of(Realm.DEFAULT, List.of(new ScoreRecord(
                new ScoreEvent(1475, FIRST_DATE, 123, 80, HASH, null),
                new LeaderboardMetadata(1475, HASH, "song", "author", 7.2, null)))), "player-1");
        assertThat(repository.loadScores("player-1", Realm.DEFAULT).getFirst().difficulty()).isNull();
        String originalEvents = Files.readString(tempDir.resolve("player-1.json"));

        leaderboards.refreshScoreLeaderboards(List.of(
                new LeaderboardMetadata(1475, HASH, "renamed", "renamed", 7.2,
                        new SongDifficulty("OneSaber", SongDifficulty.Level.EXPERT_PLUS))), Realm.DEFAULT);

        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        Score score = reloaded.loadScores("player-1", Realm.DEFAULT).getFirst();
        assertThat(score.difficulty()).isEqualTo(new SongDifficulty("OneSaber", SongDifficulty.Level.EXPERT_PLUS));
        assertThat(score.stars()).isEqualTo(7.2);
        assertThat(score.songName()).isEqualTo("song");
        assertThat(Files.readString(tempDir.resolve("player-1.json"))).isEqualTo(originalEvents);
    }

    @Test
    void legacyScoreImportBackfillsDifficultyButDoesNotRefreshStars() {
        ScoreFileRepository repository = createRepository();
        repository.addScores(Map.of(Realm.DEFAULT, List.of(new ScoreRecord(new ScoreEvent(1475, FIRST_DATE, 123, 80, HASH, null),
                new LeaderboardMetadata(1475, HASH, "song", "author", 7.2, null)))), "player-1");

        repository.addScores(Map.of(Realm.DEFAULT, List.of(scoreRecord(1475, FIRST_DATE.plusDays(1), 90, 8.1))), "player-1");

        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::difficulty)
                .containsOnly(new SongDifficulty("Standard", SongDifficulty.Level.HARD));
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars).containsOnly(7.2);
    }

    @Test
    void emptyScoreHistoryStillTracksPlayer() {
        ScoreFileRepository repository = createRepository();
        repository.addScores(Map.of(Realm.DEFAULT, List.of()), "player-without-scores");

        assertThat(repository.getAllPlayerIds()).containsExactly("player-without-scores");
        assertThat(repository.loadScores("player-without-scores", Realm.DEFAULT)).isEmpty();
        assertThat(repository.mostRecentScoreDate("player-without-scores")).isEmpty();
    }

    @Test
    void realmsShareEventsAndKeepStarsSeparateAcrossRestarts() {
        ScoreFileRepository repository = createRepository();
        ScoreRecord original = scoreRecord(1475, FIRST_DATE, 88.25, 7.2);
        ScoreRecord otherRealm = scoreRecord(1475, FIRST_DATE, 88.25, 8.5);
        assertThat(repository.addScores(Map.of(Realm.DEFAULT, List.of(original)), "player-1")).isEqualTo(1);
        assertThat(repository.addScores(Map.of(Realm.PPV3, List.of(otherRealm)), "player-1")).isZero();
        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        assertThat(reloaded.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars).containsExactly(7.2);
        assertThat(reloaded.loadScores("player-1", Realm.PPV3)).extracting(Score::stars).containsExactly(8.5);
        assertThat(reloaded.mostRecentScoreDate("player-1")).contains(FIRST_DATE);
    }

    @Test
    void newRealmDoesNotAssumeExistingScoresHaveLeaderboardMetadata() {
        ScoreFileRepository repository = createRepository();
        repository.addScores(Map.of(Realm.DEFAULT, List.of(scoreRecord(1475, FIRST_DATE, 88.25, 7.2))), "player-1");
        assertThat(repository.loadScores("player-1", Realm.PPV3)).isEmpty();
        assertThat(repository.mostRecentScoreDate("player-1")).contains(FIRST_DATE);
    }

    @Test
    void deduplicatesAcrossRealmsWithoutDroppingDistinctSubsecondScores() {
        ScoreFileRepository repository = createRepository();
        ScoreRecord first = scoreRecord(1475, FIRST_DATE.plusNanos(100_000_000), 88, 7.2);
        ScoreRecord second = scoreRecord(1475, FIRST_DATE.plusNanos(200_000_000), 89, 7.2);
        assertThat(repository.addScores(Map.of(Realm.DEFAULT, List.of(first, second)), "player-1")).isEqualTo(2);
        assertThat(repository.addScores(Map.of(Realm.PPV3, List.of(first, second)), "player-1")).isZero();
        assertThat(repository.loadScores("player-1", Realm.PPV3)).hasSize(2);
    }

    @Test
    void failingToSaveSecondRealmDoesNotAdvanceLatestScoreAndRetrySucceeds() throws Exception {
        ScoreFileRepository repository = createRepository();
        ScoreRecord old = scoreRecord(1, FIRST_DATE, 80, 5);
        repository.addScores(Map.of(Realm.DEFAULT, List.of(old), Realm.PPV3, List.of(old)), "player-1");
        String oldEvents = Files.readString(tempDir.resolve("player-1.json"));
        Path ppv3File = tempDir.resolve("realms").resolve("PPv3.json");
        String oldPpv3 = Files.readString(ppv3File);
        Files.delete(ppv3File);
        Files.createDirectory(ppv3File);
        ScoreRecord newDefault = scoreRecord(2, FIRST_DATE.plusDays(1), 90, 6);
        ScoreRecord newPpv3 = scoreRecord(2, FIRST_DATE.plusDays(1), 90, 7);
        Map<Realm, List<ScoreRecord>> histories = Map.of(
                Realm.DEFAULT, List.of(newDefault), Realm.PPV3, List.of(newPpv3));

        assertThatThrownBy(() -> repository.addScores(histories, "player-1"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(FIRST_DATE);
        assertThat(Files.readString(tempDir.resolve("player-1.json"))).isEqualTo(oldEvents);

        Files.delete(ppv3File);
        Files.writeString(ppv3File, oldPpv3);
        assertThat(repository.addScores(histories, "player-1")).isEqualTo(1);
        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        assertThat(reloaded.mostRecentScoreDate("player-1")).contains(FIRST_DATE.plusDays(1));
        assertThat(reloaded.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars).containsExactly(5.0, 6.0);
        assertThat(reloaded.loadScores("player-1", Realm.PPV3)).extracting(Score::stars).containsExactly(5.0, 7.0);
        assertThat(Files.exists(tempDir.resolve("realms").resolve("Default.cursors.json"))).isFalse();
        assertThat(Files.exists(tempDir.resolve("realms").resolve("PPv3.cursors.json"))).isFalse();
    }

    @Test
    void fullRefreshPreservesUnrankedHistoryAndPersistsBothRealms() {
        var leaderboards = createLeaderboardRepository();
        ScoreFileRepository repository = createRepository(leaderboards);
        repository.addScores(Map.of(Realm.DEFAULT, List.of(
                scoreRecord(420813, FIRST_DATE, 80, 3.75),
                scoreRecord(378371, FIRST_DATE, 81, 5.25),
                scoreRecord(3, FIRST_DATE, 90, 6))), "player-1");
        repository.addScores(Map.of(Realm.PPV3, List.of(scoreRecord(3, FIRST_DATE, 90, 7))), "player-1");
        ScoresaberApiAdapter api = mock(ScoresaberApiAdapter.class);
        when(api.loadScores("player-1", Realm.DEFAULT)).thenReturn(List.of(scoreRecord(3, FIRST_DATE, 90, 8)));
        when(api.loadScores("player-1", Realm.PPV3)).thenReturn(List.of(scoreRecord(3, FIRST_DATE, 90, 9)));
        when(api.findRankedLeaderboard(420813, Realm.DEFAULT)).thenReturn(Optional.empty());
        when(api.findRankedLeaderboard(378371, Realm.DEFAULT)).thenReturn(Optional.empty());

        var summary = new ScoreService(repository, api, leaderboards)
                .updateAllScores(List.of(new Player("player-1", "Player", "CH", 1)), true);

        assertThat(summary.leaderboardsSkipped()).isEqualTo(2);
        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        assertThat(reloaded.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars)
                .containsExactly(3.75, 5.25, 8.0);
        assertThat(reloaded.loadScores("player-1", Realm.PPV3)).extracting(Score::stars).containsExactly(9.0);
    }

    @Test
    void newFullUpdatePersistsHistoryMetadataAndBackfillsMissingScores() {
        ScoreFileRepository repository = createRepository();
        ScoreRecord oldDefault = scoreRecord(1, FIRST_DATE, 80, 5);
        ScoreRecord oldPpv3 = scoreRecord(1, FIRST_DATE, 80, 6);
        repository.addScores(Map.of(Realm.DEFAULT, List.of(oldDefault), Realm.PPV3, List.of(oldPpv3)), "player-1");
        var leaderboards = new LeaderboardFileRepository(new ObjectMapper(), new ScoresProperties(tempDir.toString()));
        ScoresaberApiAdapter api = mock(ScoresaberApiAdapter.class);
        ScoreRecord newDefault = scoreRecord(2, FIRST_DATE.plusDays(1), 90, 8);
        ScoreRecord newPpv3 = scoreRecord(2, FIRST_DATE.plusDays(1), 90, 9);
        ScoreRecord older = scoreRecord(1, FIRST_DATE.minusDays(1), 75, 7);
        when(api.loadScores("player-1", Realm.DEFAULT))
                .thenReturn(List.of(older, scoreRecord(1, FIRST_DATE, 89, 7), newDefault));
        when(api.loadScores("player-1", Realm.PPV3))
                .thenReturn(List.of(scoreRecord(1, FIRST_DATE, 89, 8), newPpv3));

        Logger logger = (Logger) LoggerFactory.getLogger(ScoreService.class);
        Level previousLevel = logger.getLevel();
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        ScoreUpdateSummary summary;
        List<String> debugMessages;
        try {
            summary = new ScoreService(repository, api, leaderboards)
                    .updateAllScores(List.of(new Player("player-1", "Player", "CH", 1)));
            debugMessages = appender.list.stream().filter(event -> event.getLevel() == Level.DEBUG)
                    .map(ILoggingEvent::getFormattedMessage).toList();
        } finally {
            logger.setLevel(previousLevel);
            logger.detachAppender(appender);
            appender.stop();
        }

        assertThat(summary.leaderboardsChanged()).isEqualTo(2);
        assertThat(summary.leaderboardsChecked()).isEqualTo(2);
        assertThat(summary.players().getFirst().scoresAdded()).isEqualTo(2);
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars).containsExactly(7.0, 7.0, 8.0);
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::accuracy).containsExactly(80.0, 75.0, 90.0);
        assertThat(repository.loadScores("player-1", Realm.PPV3)).extracting(Score::stars).containsExactly(8.0, 8.0, 9.0);
        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        assertThat(reloaded.loadScores("player-1", Realm.DEFAULT)).extracting(Score::stars).containsExactly(7.0, 7.0, 8.0);
        assertThat(reloaded.loadScores("player-1", Realm.PPV3)).extracting(Score::stars).containsExactly(8.0, 8.0, 9.0);
        verify(api, never()).findRankedLeaderboard(anyLong(), any());
        assertThat(debugMessages.stream().filter(message -> message.startsWith("Found new score")))
                .hasSize(2)
                .anyMatch(message -> message.contains("2022-01-18T19:09:08"))
                .anyMatch(message -> message.contains("2022-01-20T19:09:08"))
                .noneMatch(message -> message.contains("2022-01-19T19:09:08"));
        assertThat(debugMessages)
                .anyMatch(message -> message.contains("Updated leaderboard") && message.contains("realm DEFAULT")
                        && message.contains("stars=5.0") && message.contains("stars=7.0"))
                .anyMatch(message -> message.contains("Updated leaderboard") && message.contains("realm PPV3")
                        && message.contains("stars=6.0") && message.contains("stars=8.0"))
                .anyMatch(message -> message.contains("Added leaderboard") && message.contains("leaderboard 2"));
    }

    private ScoreFileRepository createRepository() {
        return createRepository(createLeaderboardRepository());
    }

    private ScoreFileRepository createRepository(LeaderboardFileRepository leaderboards) {
        return new ScoreFileRepository(new ObjectMapper(), new ScoresProperties(tempDir.toString()), leaderboards);
    }

    private LeaderboardFileRepository createLeaderboardRepository() {
        return new LeaderboardFileRepository(new ObjectMapper(), new ScoresProperties(tempDir.toString()));
    }

    private static ScoreRecord scoreRecord(long leaderboardId, LocalDateTime date, double accuracy, double stars) {
        return new ScoreRecord(
                new ScoreEvent(leaderboardId, date, date.toInstant(java.time.ZoneOffset.UTC).toEpochMilli(),
                        accuracy, HASH, true),
                new LeaderboardMetadata(leaderboardId, HASH, "song", "author", stars,
                        new SongDifficulty("Standard", SongDifficulty.Level.HARD)));
    }
}
