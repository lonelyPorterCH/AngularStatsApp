package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    private ScoreFileRepository createRepository() {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        return new ScoreFileRepository(mapper, properties, new LeaderboardFileRepository(mapper, properties));
    }
}
