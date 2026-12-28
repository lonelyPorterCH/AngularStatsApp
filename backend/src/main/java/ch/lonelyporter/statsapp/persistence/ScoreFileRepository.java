package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresProperties;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

@Repository
@Slf4j
public class ScoreFileRepository implements ScoreRepository {
    public static final String JSON = ".json";
    private static final int LOCK_STRIPES = 64;
    private final Map<String, List<ScoreEvent>> playerScores = new ConcurrentHashMap<>();
    private final Object[] playerLocks = createPlayerLocks();
    private final ObjectMapper mapper;
    private final ScoresProperties properties;
    private final LeaderboardRepository leaderboardRepository;

    public ScoreFileRepository(ObjectMapper mapper, ScoresProperties properties, LeaderboardRepository leaderboardRepository) {
        this.mapper = mapper;
        this.properties = properties;
        this.leaderboardRepository = leaderboardRepository;
    }

    @PostConstruct
    void readScores() {
        Path directory = storageDirectory();
        ensureDirectoryExists(directory);
        if (Files.exists(directory.resolve("leaderboards.json"))) {
            throw new IllegalStateException("Move leaderboards.json to realms\\Default.json before starting StatsApp");
        }
        Set<LeaderboardKey> knownLeaderboards = knownLeaderboardKeys();
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(path -> path.toString().endsWith(JSON)
                            && !path.getFileName().toString().equals("players.json"))
                    .forEach(path -> readPlayerScoreFile(path, knownLeaderboards));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to list score files in directory " + directory, exception);
        }
    }

    @Override
    public List<Score> loadScores(String playerId, Realm realm) {
        synchronized (lockFor(playerId)) {
            Map<LeaderboardKey, LeaderboardMetadata> leaderboards = new HashMap<>();
            leaderboardRepository.getAllLeaderboardMetadata(realm).forEach(metadata ->
                    leaderboards.put(keyFor(metadata), metadata));
            return new ArrayList<>(playerScores.getOrDefault(playerId, List.of()).stream()
                    .filter(event -> leaderboards.containsKey(new LeaderboardKey(event.leaderboardId(), event.songHash())))
                    .map(event -> composeScore(event, leaderboards.get(new LeaderboardKey(event.leaderboardId(), event.songHash()))))
                    .toList());
        }
    }

    @Override
    public List<ScoreEvent> addScores(List<ScoreEvent> scores, String playerId) {
        synchronized (lockFor(playerId)) {
            return saveScoreEvents(scores, playerId);
        }
    }

    @Override
    public int addScores(Map<Realm, List<ScoreRecord>> scoresByRealm, String playerId) {
        synchronized (lockFor(playerId)) {
            List<ScoreEvent> events = new ArrayList<>();
            Map<Realm, List<LeaderboardMetadata>> metadataByRealm = new EnumMap<>(Realm.class);
            for (Map.Entry<Realm, List<ScoreRecord>> entry : scoresByRealm.entrySet()) {
                List<LeaderboardMetadata> metadata = new ArrayList<>();
                for (ScoreRecord score : entry.getValue()) {
                    validateScoreRecord(score);
                    events.add(score.event());
                    metadata.add(score.leaderboard());
                }
                metadataByRealm.put(entry.getKey(), metadata);
            }

            // Save realm metadata before advancing the shared score history.
            for (Realm realm : Realm.values()) {
                if (metadataByRealm.containsKey(realm)) {
                    leaderboardRepository.addScoreLeaderboards(metadataByRealm.get(realm), realm);
                }
            }
            return saveScoreEvents(events, playerId).size();
        }
    }

    private List<ScoreEvent> saveScoreEvents(List<ScoreEvent> events, String playerId) {
        events.forEach(ScoreFileRepository::validateScoreEvent);
        List<ScoreEvent> updatedScores = new ArrayList<>(playerScores.getOrDefault(playerId, List.of()));
        Map<EventKey, List<LocalDateTime>> existing = new HashMap<>();
        updatedScores.forEach(event -> existing.computeIfAbsent(eventKey(event), ignored -> new ArrayList<>())
                .add(event.timeSet()));
        List<ScoreEvent> additions = events.stream().filter(event -> {
            List<LocalDateTime> times = existing.computeIfAbsent(eventKey(event), ignored -> new ArrayList<>());
            boolean duplicate = times.stream().anyMatch(time -> time.equals(event.timeSet())
                    || time.getNano() == 0 || event.timeSet().getNano() == 0);
            if (!duplicate) {
                times.add(event.timeSet());
            }
            return !duplicate;
        }).toList();
        updatedScores.addAll(additions);
        try {
            AtomicFileWriter.replace(storageDirectory().resolve(playerId + JSON),
                    mapper.writeValueAsBytes(updatedScores));
            playerScores.put(playerId, updatedScores);
            return additions;
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Unable to save scores for player " + playerId, exception);
        }
    }

    @Override
    public Optional<LocalDateTime> mostRecentScoreDate(String playerId) {
        synchronized (lockFor(playerId)) {
            List<ScoreEvent> events = playerScores.getOrDefault(playerId, List.of());
            if (events.isEmpty()) {
                return Optional.empty();
            }
            // Hidden scores must not advance the update cutoff until metadata exists in either realm.
            Set<LeaderboardKey> knownLeaderboards = knownLeaderboardKeys();
            return events.stream()
                    .filter(event -> knownLeaderboards.contains(new LeaderboardKey(event.leaderboardId(), event.songHash())))
                    .map(ScoreEvent::timeSet).max(Comparator.naturalOrder());
        }
    }

    @Override
    public List<String> getAllPlayerIds() {
        return new ArrayList<>(playerScores.keySet());
    }

    private void readPlayerScoreFile(Path file, Set<LeaderboardKey> knownLeaderboards) {
        try {
            String filename = file.getFileName().toString();
            String playerId = filename.substring(0, filename.length() - JSON.length());
            List<ScoreEvent> events = mapper.readValue(file.toFile(), new TypeReference<>() {
            });
            for (ScoreEvent event : events) {
                validateScoreEvent(event);
                LeaderboardKey key = new LeaderboardKey(event.leaderboardId(), event.songHash());
                if (!knownLeaderboards.contains(key)) {
                    log.warn("Score for player {} on leaderboard {}/{} has no metadata in any realm; "
                                    + "it will remain hidden until leaderboard metadata is available",
                            playerId, event.leaderboardId(), event.songHash());
                }
            }
            playerScores.put(playerId, events);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Unable to read scores from file " + file, exception);
        }
    }

    private Score composeScore(ScoreEvent event, LeaderboardMetadata metadata) {
        if (metadata == null) {
            throw new IllegalStateException("No leaderboard metadata for score event "
                    + event.leaderboardId() + "/" + event.songHash());
        }
        return new Score(metadata.songName(), metadata.levelAuthorName(), event.timeSetMillis(), event.accuracy(),
                event.leaderboardId(), metadata.stars(), event.timeSet(), event.songHash(), metadata.difficulty(),
                event.noFail());
    }

    private static void validateScoreRecord(ScoreRecord score) {
        if (score == null || score.event() == null) {
            throw new IllegalArgumentException("Score event and leaderboard metadata are required");
        }
        validateScoreEvent(score.event());
        validateLeaderboard(score.leaderboard());
        if (score.event().leaderboardId() != score.leaderboard().leaderboardId()
                || !score.event().songHash().equals(score.leaderboard().songHash())) {
            throw new IllegalArgumentException("Score event and leaderboard metadata identities do not match");
        }
    }

    private static void validateScoreEvent(ScoreEvent event) {
        if (event == null || event.timeSet() == null || event.songHash() == null) {
            throw new IllegalArgumentException("Score event is missing its date or song hash");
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

    private Set<LeaderboardKey> knownLeaderboardKeys() {
        Set<LeaderboardKey> keys = new HashSet<>();
        for (Realm realm : Realm.values()) {
            leaderboardRepository.getAllLeaderboardMetadata(realm).forEach(metadata -> keys.add(keyFor(metadata)));
        }
        return keys;
    }

    private Path storageDirectory() {
        return Path.of(properties.storagePath());
    }

    private static EventKey eventKey(ScoreEvent event) {
        return new EventKey(event.leaderboardId(), event.songHash().toUpperCase(Locale.ROOT),
                event.timeSet().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private Object lockFor(String playerId) {
        return playerLocks[Math.floorMod(playerId.hashCode(), playerLocks.length)];
    }

    private static Object[] createPlayerLocks() {
        Object[] locks = new Object[LOCK_STRIPES];
        Arrays.setAll(locks, ignored -> new Object());
        return locks;
    }

    private void ensureDirectoryExists(Path directory) {
        try {
            Files.createDirectories(directory);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create score storage directory " + directory, exception);
        }
    }

    private record LeaderboardKey(long leaderboardId, String songHash) {
    }

    private record EventKey(long leaderboardId, String songHash, LocalDateTime timeSet) {
    }
}
