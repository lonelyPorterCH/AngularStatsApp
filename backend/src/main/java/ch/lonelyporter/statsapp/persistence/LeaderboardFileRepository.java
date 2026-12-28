package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardRepository;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class LeaderboardFileRepository implements LeaderboardRepository {
    private final ObjectMapper mapper;
    private final ScoresProperties properties;

    public LeaderboardFileRepository(ObjectMapper mapper, ScoresProperties properties) {
        this.mapper = mapper;
        this.properties = properties;
    }

    @Override
    public synchronized List<LeaderboardMetadata> getAllLeaderboardMetadata(Realm realm) {
        return new ArrayList<>(readLeaderboards(leaderboardFile(realm)).values());
    }

    @Override
    public synchronized void updateLeaderboard(List<LeaderboardMetadata> metadata, Realm realm) {
        Path file = leaderboardFile(realm);
        Map<LeaderboardKey, LeaderboardMetadata> existing = readLeaderboards(file);
        Map<LeaderboardKey, LeaderboardMetadata> updated = new LinkedHashMap<>(existing);
        for (LeaderboardMetadata entry : metadata) {
            validateLeaderboard(entry);
            updated.put(keyFor(entry), entry);
        }

        if (!updated.equals(existing)) {
            writeLeaderboards(file, new ArrayList<>(updated.values()));
        }
    }

    @Override
    public synchronized void addScoreLeaderboards(List<LeaderboardMetadata> metadata, Realm realm) {
        mergeScoreLeaderboards(metadata, realm, false);
    }

    @Override
    public synchronized void refreshScoreLeaderboards(List<LeaderboardMetadata> metadata, Realm realm) {
        mergeScoreLeaderboards(metadata, realm, true);
    }

    private void mergeScoreLeaderboards(List<LeaderboardMetadata> metadata, Realm realm, boolean refreshStars) {
        Path file = leaderboardFile(realm);
        Map<LeaderboardKey, LeaderboardMetadata> existing = readLeaderboards(file);
        Map<LeaderboardKey, LeaderboardMetadata> updated = new LinkedHashMap<>(existing);
        for (LeaderboardMetadata entry : metadata) {
            validateLeaderboard(entry);
            LeaderboardKey key = keyFor(entry);
            LeaderboardMetadata previous = updated.get(key);
            if (previous == null) {
                updated.put(key, entry);
            } else {
                updated.put(key, new LeaderboardMetadata(previous.leaderboardId(), previous.songHash(),
                        previous.songName(), previous.levelAuthorName(), refreshStars ? entry.stars() : previous.stars(),
                        entry.difficulty() != null ? entry.difficulty() : previous.difficulty()));
            }
        }
        if (!updated.equals(existing)) {
            writeLeaderboards(file, new ArrayList<>(updated.values()));
        }
    }

    private Path leaderboardFile(Realm realm) {
        return Path.of(properties.storagePath()).resolve("realms").resolve(realm.getFileName() + ".json");
    }

    private void writeLeaderboards(Path file, List<LeaderboardMetadata> updated) {
        try {
            Files.createDirectories(file.getParent());
            AtomicFileWriter.replace(file, mapper.writeValueAsBytes(updated));
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Unable to save leaderboard metadata to file " + file, exception);
        }
    }

    private Map<LeaderboardKey, LeaderboardMetadata> readLeaderboards(Path file) {
        Map<LeaderboardKey, LeaderboardMetadata> leaderboards = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return leaderboards;
        }
        try {
            List<LeaderboardMetadata> entries = mapper.readValue(file.toFile(), new TypeReference<>() {
            });
            for (LeaderboardMetadata entry : entries) {
                validateLeaderboard(entry);
                if (leaderboards.putIfAbsent(keyFor(entry), entry) != null) {
                    throw new IllegalStateException("Duplicate leaderboard metadata for " + keyFor(entry));
                }
            }
            return leaderboards;
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Unable to read leaderboard metadata from file " + file, exception);
        }
    }

    private static void validateLeaderboard(LeaderboardMetadata metadata) {
        if (metadata == null || metadata.songHash() == null || metadata.songName() == null
                || metadata.levelAuthorName() == null) {
            throw new IllegalArgumentException("Leaderboard metadata is missing required song information");
        }
    }

    private static LeaderboardKey keyFor(LeaderboardMetadata metadata) {
        return new LeaderboardKey(metadata.leaderboardId(), metadata.songHash());
    }

    private record LeaderboardKey(long leaderboardId, String songHash) {
    }
}
