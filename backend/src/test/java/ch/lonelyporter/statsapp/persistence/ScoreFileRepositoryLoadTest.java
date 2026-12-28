package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Score;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import ch.lonelyporter.statsapp.service.ScoreService;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ScoreFileRepositoryLoadTest {
    @TempDir
    Path tempDir;

    @Test
    void readScoresFailsAndPreservesUnreadableScoreFile() throws Exception {
        Path scoreFile = tempDir.resolve("player-1.json");
        String invalidJson = "{ invalid json";
        Files.writeString(scoreFile, invalidJson);
        ScoreFileRepository repository = createRepository();

        assertThatThrownBy(repository::readScores)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to read scores from file");

        assertThat(Files.readString(scoreFile)).isEqualTo(invalidJson);
    }

    @Test
    void readScoresFailsAndPreservesUnreadableLeaderboardFile() throws Exception {
        Path leaderboardFile = Files.createDirectories(tempDir.resolve("realms")).resolve("Default.json");
        String invalidJson = "{ invalid json";
        Files.writeString(leaderboardFile, invalidJson);
        ScoreFileRepository repository = createRepository();

        assertThatThrownBy(repository::readScores)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to read leaderboard metadata from file");

        assertThat(Files.readString(leaderboardFile)).isEqualTo(invalidJson);
    }

    @Test
    void legacyLeaderboardFileMustBeMovedExplicitly() throws Exception {
        Files.writeString(tempDir.resolve("leaderboards.json"), "[]");
        ScoreFileRepository repository = createRepository();
        assertThatThrownBy(repository::readScores)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Move leaderboards.json");
        assertThat(Files.exists(tempDir.resolve("leaderboards.json"))).isTrue();
    }

    @Test
    void missingLeaderboardIsWarnedHiddenAndPreservedUntilMetadataIsRestored() throws Exception {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        var leaderboards = new LeaderboardFileRepository(mapper, properties);
        var repository = new ScoreFileRepository(mapper, properties, leaderboards);
        LocalDateTime date = LocalDateTime.of(2026, 1, 1, 0, 0);
        ScoreEvent known = new ScoreEvent(1, date, 1, 80, "known", false);
        ScoreEvent missing = new ScoreEvent(2, date.plusDays(2), 2, 90, "missing", false);
        ScoreEvent added = new ScoreEvent(1, date.plusDays(1), 3, 85, "known", false);
        LeaderboardMetadata knownMetadata = new LeaderboardMetadata(1, "known", "song", "author", 5, null);
        LeaderboardMetadata missingMetadata = new LeaderboardMetadata(2, "missing", "song", "author", 6, null);
        leaderboards.updateLeaderboard(List.of(knownMetadata), Realm.DEFAULT);
        Path scoreFile = tempDir.resolve("player-1.json");
        byte[] original = mapper.writeValueAsBytes(List.of(known, missing));
        Files.write(scoreFile, original);

        Logger logger = (Logger) LoggerFactory.getLogger(ScoreFileRepository.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            repository.readScores();
            assertThat(appender.list.stream().filter(event -> event.getLevel() == Level.WARN)
                    .map(ILoggingEvent::getFormattedMessage))
                    .singleElement().asString().contains("player-1", "2/missing", "hidden");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        assertThat(Files.readAllBytes(scoreFile)).isEqualTo(original);
        assertThat(repository.getAllPlayerIds()).containsExactly("player-1");
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::leaderboardId).containsExactly(1L);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(date);
        repository.addScores(List.of(added), "player-1");
        assertThat(mapper.readValue(scoreFile.toFile(), new TypeReference<List<ScoreEvent>>() {}))
                .containsExactly(known, missing, added);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(added.timeSet());

        var restarted = new ScoreFileRepository(mapper, properties, leaderboards);
        restarted.readScores();
        assertThat(restarted.loadScores("player-1", Realm.DEFAULT))
                .extracting(Score::leaderboardId).containsExactly(1L, 1L);
        assertThat(restarted.mostRecentScoreDate("player-1")).contains(added.timeSet());
        leaderboards.updateLeaderboard(List.of(missingMetadata), Realm.DEFAULT);
        assertThat(restarted.loadScores("player-1", Realm.DEFAULT))
                .extracting(Score::leaderboardId).containsExactly(1L, 2L, 1L);
        assertThat(restarted.mostRecentScoreDate("player-1")).contains(missing.timeSet());
        assertThat(restarted.addScores(List.of(missing), "player-1")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @SuppressWarnings("removal")
    void fullUpdateRecoversAnOrphanOnlyPlayerWithoutDuplicatingTheScore(boolean legacy) throws Exception {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        var leaderboards = new LeaderboardFileRepository(mapper, properties);
        var repository = new ScoreFileRepository(mapper, properties, leaderboards);
        ScoreEvent event = new ScoreEvent(2, LocalDateTime.of(2026, 1, 1, 0, 0), 2, 90, "missing", false);
        LeaderboardMetadata metadata = new LeaderboardMetadata(2, "missing", "song", "author", 6, null);
        Path scoreFile = tempDir.resolve("player-1.json");
        Files.write(scoreFile, mapper.writeValueAsBytes(List.of(event)));
        repository.readScores();
        assertThat(repository.getAllPlayerIds()).containsExactly("player-1");
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).isEmpty();
        assertThat(repository.mostRecentScoreDate("player-1")).isEmpty();

        var api = mock(ScoresaberApiAdapter.class);
        when(api.loadScores("player-1", Realm.DEFAULT)).thenReturn(List.of(new ScoreRecord(event, metadata)));
        when(api.loadScores("player-1", Realm.PPV3)).thenReturn(List.of());
        var service = new ScoreService(repository, api, leaderboards);
        var players = List.of(new Player("player-1", "Player", "CH", 1));
        var summary = legacy ? service.updateAllScores(players, true) : service.updateAllScores(players);

        assertThat(summary.players().getFirst().scoresAdded()).isZero();
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(Score::leaderboardId).containsExactly(2L);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(event.timeSet());
        assertThat(mapper.readValue(scoreFile.toFile(), new TypeReference<List<ScoreEvent>>() {}))
                .containsExactly(event);
    }

    private ScoreFileRepository createRepository() {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        return new ScoreFileRepository(mapper, properties, new LeaderboardFileRepository(mapper, properties));
    }
}
