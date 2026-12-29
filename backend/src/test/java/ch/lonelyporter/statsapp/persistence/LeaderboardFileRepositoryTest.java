package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.integration.scoresaber.config.ScoresProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeaderboardFileRepositoryTest {
    @TempDir
    Path tempDir;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void replacesMatchingMetadataWhilePreservingOtherEntriesAndRealms() throws Exception {
        var repository = new LeaderboardFileRepository(mapper, new ScoresProperties(tempDir.toString()));
        var difficulty = new SongDifficulty("Standard", SongDifficulty.Level.HARD);
        var original = new LeaderboardMetadata(1, "hash", "song", "author", 5, difficulty);
        var other = new LeaderboardMetadata(2, "other", "other song", "author", 6, null);
        repository.updateLeaderboard(List.of(original, other), Realm.DEFAULT);
        repository.updateLeaderboard(List.of(original), Realm.PPV3);
        Path ppv3 = tempDir.resolve("realms").resolve("PPv3.json");
        String otherRealmBefore = Files.readString(ppv3);

        var updated = new LeaderboardMetadata(1, "hash", "new name", "new author", 7, null);
        var added = new LeaderboardMetadata(3, "new", "new song", "author", 8, null);
        repository.updateLeaderboard(List.of(updated, added), Realm.DEFAULT);

        List<LeaderboardMetadata> saved = mapper.readValue(
                tempDir.resolve("realms").resolve("Default.json").toFile(), new TypeReference<>() {
                });
        assertThat(saved).containsExactly(updated, other, added);
        assertThat(Files.readString(ppv3)).isEqualTo(otherRealmBefore);
    }

    @Test
    void readsChangesFromDiskOnEveryUpdate() throws Exception {
        var repository = new LeaderboardFileRepository(mapper, new ScoresProperties(tempDir.toString()));
        var first = new LeaderboardMetadata(1, "one", "song", "author", 5, null);
        var external = new LeaderboardMetadata(2, "two", "song", "author", 6, null);
        var third = new LeaderboardMetadata(3, "three", "song", "author", 7, null);
        repository.updateLeaderboard(List.of(first), Realm.DEFAULT);
        Path file = tempDir.resolve("realms").resolve("Default.json");
        Files.writeString(file, mapper.writeValueAsString(List.of(first, external)));

        repository.updateLeaderboard(List.of(third), Realm.DEFAULT);

        List<LeaderboardMetadata> saved = mapper.readValue(file.toFile(), new TypeReference<>() {
        });
        assertThat(saved).containsExactly(first, external, third);
    }

    @Test
    void readsLeaderboardMetadataForTheSelectedRealmFromDisk() throws Exception {
        var repository = new LeaderboardFileRepository(mapper, new ScoresProperties(tempDir.toString()));
        var first = new LeaderboardMetadata(1, "one", "song", "author", 5, null);
        var external = new LeaderboardMetadata(2, "two", "song", "author", 6, null);
        repository.updateLeaderboard(List.of(first), Realm.DEFAULT);
        Path file = tempDir.resolve("realms").resolve("Default.json");
        Files.writeString(file, mapper.writeValueAsString(List.of(first, external)));

        assertThat(repository.getAllLeaderboardMetadata(Realm.DEFAULT)).containsExactly(first, external);
        assertThat(repository.getAllLeaderboardMetadata(Realm.PPV3)).isEmpty();
    }

    @Test
    void concurrentUpdatesPreserveBothSetsOfLeaderboards() throws Exception {
        var repository = new LeaderboardFileRepository(mapper, new ScoresProperties(tempDir.toString()));
        var oldPath = LongStream.range(1, 21)
                .mapToObj(id -> new LeaderboardMetadata(id, "hash-" + id, "song", "author", 5, null)).toList();
        var newPath = LongStream.range(21, 41)
                .mapToObj(id -> new LeaderboardMetadata(id, "hash-" + id, "song", "author", 7, null)).toList();
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                repository.updateLeaderboard(oldPath, Realm.DEFAULT);
                return null;
            });
            var second = executor.submit(() -> {
                start.await();
                repository.updateLeaderboard(newPath, Realm.DEFAULT);
                return null;
            });
            start.countDown();
            first.get();
            second.get();
        }

        assertThat(repository.getAllLeaderboardMetadata(Realm.DEFAULT))
                .containsExactlyInAnyOrderElementsOf(java.util.stream.Stream.concat(oldPath.stream(), newPath.stream()).toList());
    }

    @Test
    void invalidInputAndCorruptFileDoNotOverwriteExistingData() throws Exception {
        var repository = new LeaderboardFileRepository(mapper, new ScoresProperties(tempDir.toString()));
        var valid = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        var invalid = new LeaderboardMetadata(2, null, "song", "author", 5, null);
        List<LeaderboardMetadata> validMetadataList = List.of(valid);

        repository.updateLeaderboard(validMetadataList, Realm.DEFAULT);
        Path file = tempDir.resolve("realms").resolve("Default.json");
        String before = Files.readString(file);
        List<LeaderboardMetadata> metadata = List.of(valid, invalid);

        assertThatThrownBy(() -> repository.updateLeaderboard(metadata, Realm.DEFAULT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.readString(file)).isEqualTo(before);
        Files.writeString(file, "{ invalid");
        assertThatThrownBy(() -> repository.updateLeaderboard(validMetadataList, Realm.DEFAULT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to read leaderboard metadata");
        assertThat(Files.readString(file)).isEqualTo("{ invalid");
    }
}
