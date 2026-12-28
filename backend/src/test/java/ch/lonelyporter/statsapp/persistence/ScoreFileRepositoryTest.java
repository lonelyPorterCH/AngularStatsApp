package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoreFileRepositoryTest {
    @TempDir
    Path tempDir;

    @Test
    void concurrentUpdatesPreserveScoresInMemoryAndOnDisk() throws Exception {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        var leaderboards = new LeaderboardFileRepository(mapper, properties);
        var repository = new ScoreFileRepository(mapper, properties, leaderboards);
        int threadCount = 8;
        int scoresPerThread = 10;
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(threadCount)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int thread = 0; thread < threadCount; thread++) {
                int threadId = thread;
                futures.add(executor.submit(() -> {
                    start.await();
                    List<ScoreRecord> scores = new ArrayList<>();
                    for (int scoreIndex = 0; scoreIndex < scoresPerThread; scoreIndex++) {
                        long id = (long) threadId * scoresPerThread + scoreIndex;
                        scores.add(score(id));
                    }
                    leaderboards.updateLeaderboard(scores.stream().map(ScoreRecord::leaderboard).toList(), Realm.DEFAULT);
                    repository.addScores(scores.stream().map(ScoreRecord::event).toList(), "player-1");
                    return null;
                }));
            }
            start.countDown();
            for (var future : futures) {
                future.get();
            }
        }

        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).hasSize(threadCount * scoresPerThread);

        ScoreFileRepository reloadedRepository = createRepository();
        reloadedRepository.readScores();
        assertThat(reloadedRepository.loadScores("player-1", Realm.DEFAULT)).hasSize(threadCount * scoresPerThread);
    }

    @Test
    void failedWriteDoesNotChangeInMemoryScores() throws Exception {
        Path scoreDirectory = Files.createDirectory(tempDir.resolve("player-1.json"));
        Files.writeString(scoreDirectory.resolve("existing"), "keep");
        ScoreFileRepository repository = createRepository();
        List<ScoreRecord> scores = List.of(score(1));
        assertThatThrownBy(() -> repository.addScores(scores.stream().map(ScoreRecord::event).toList(), "player-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to save scores");

        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).isEmpty();
        assertThat(Files.readString(scoreDirectory.resolve("existing"))).isEqualTo("keep");
    }

    @Test
    void eventOnlyUpdatesAppendAndDeduplicateWithoutChangingLeaderboardFiles() throws Exception {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        var leaderboards = new LeaderboardFileRepository(mapper, properties);
        var repository = new ScoreFileRepository(mapper, properties, leaderboards);
        ScoreRecord first = score(1);
        ScoreRecord second = score(2);
        leaderboards.updateLeaderboard(List.of(first.leaderboard(), second.leaderboard()), Realm.DEFAULT);
        repository.addScores(List.of(first.event(), second.event()), "player-1");
        Path leaderboardFile = tempDir.resolve("realms").resolve("Default.json");
        String leaderboardBefore = Files.readString(leaderboardFile);
        ScoreEvent third = score(3).event();

        assertThat(repository.addScores(List.of(first.event(), third, third), "player-1")).containsExactly(third);
        assertThat(repository.addScores(List.of(third), "player-1")).isEmpty();

        List<ScoreEvent> saved = new ObjectMapper().readValue(tempDir.resolve("player-1.json").toFile(),
                new TypeReference<>() {});
        assertThat(saved).containsExactly(first.event(), second.event(), third);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(second.event().timeSet());
        assertThat(Files.readString(leaderboardFile)).isEqualTo(leaderboardBefore);
        assertThat(Files.exists(tempDir.resolve("realms").resolve("PPv3.json"))).isFalse();

        leaderboards.updateLeaderboard(List.of(score(3).leaderboard()), Realm.DEFAULT);
        assertThat(repository.mostRecentScoreDate("player-1")).contains(third.timeSet());
        ScoreFileRepository reloaded = createRepository();
        reloaded.readScores();
        assertThat(reloaded.loadScores("player-1", Realm.DEFAULT)).hasSize(3);
    }

    @Test
    void eventOnlyUpdateRejectsInvalidEventsWithoutWriting() {
        ScoreFileRepository repository = createRepository();
        ScoreEvent invalid = new ScoreEvent(2, null, 2, 100, "hash-2", false, false);

        assertThatThrownBy(() -> repository.addScores(List.of(score(1).event(), invalid), "player-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(tempDir.resolve("player-1.json"))).isFalse();
        assertThat(repository.getAllPlayerIds()).isEmpty();
    }

    @Test
    void eventOnlyFailedWriteDoesNotUpdateMemory() throws Exception {
        Path scoreDirectory = Files.createDirectory(tempDir.resolve("player-1.json"));
        Files.writeString(scoreDirectory.resolve("existing"), "keep");
        ScoreFileRepository repository = createRepository();

        assertThatThrownBy(() -> repository.addScores(List.of(score(1).event()), "player-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to save scores");
        assertThat(repository.getAllPlayerIds()).isEmpty();
        assertThat(Files.readString(scoreDirectory.resolve("existing"))).isEqualTo("keep");
        assertThat(Files.exists(tempDir.resolve("realms"))).isFalse();
    }

    @Test
    void leaderboardUpdatesAreVisibleImmediatelyAndScoreWritesKeepMetadata() {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        var leaderboards = new LeaderboardFileRepository(mapper, properties);
        var repository = new ScoreFileRepository(mapper, properties, leaderboards);
        ScoreRecord first = score(1);
        leaderboards.updateLeaderboard(List.of(first.leaderboard()), Realm.DEFAULT);
        repository.addScores(List.of(first.event()), "player-1");
        var refreshed = new LeaderboardMetadata(1, "hash-1", "updated song", "author", 8, null);

        leaderboards.updateLeaderboard(List.of(refreshed), Realm.DEFAULT);
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(s -> s.stars()).containsExactly(8.0);
        leaderboards.updateLeaderboard(List.of(score(2).leaderboard()), Realm.DEFAULT);
        repository.addScores(List.of(first.event(), score(2).event()), "player-2");

        assertThat(leaderboards.getAllLeaderboardMetadata(Realm.DEFAULT))
                .containsExactly(refreshed, score(2).leaderboard());
        assertThat(repository.loadScores("player-1", Realm.DEFAULT)).extracting(s -> s.songName())
                .containsExactly("updated song");
    }

    private ScoreFileRepository createRepository() {
        var mapper = new ObjectMapper();
        var properties = new ScoresProperties(tempDir.toString());
        return new ScoreFileRepository(mapper, properties, new LeaderboardFileRepository(mapper, properties));
    }

    private static ScoreRecord score(long id) {
        String hash = "hash-" + id;
        var date = LocalDateTime.of(2026, 10, 30, 12, 0).plusSeconds(id);
        return new ScoreRecord(
                new ScoreEvent(id, date, id, 100, hash, false, false),
                new LeaderboardMetadata(id, hash, "song", "author", 1.0, null));
    }
}
