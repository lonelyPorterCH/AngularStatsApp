package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;
import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class ScoreService {
    private final ScoreRepository scoreRepository;
    private final ScoresaberApiAdapter apiAdapter;
    private final LeaderboardRepository leaderboardRepository;

    public ScoreService(ScoreRepository scoreRepository, ScoresaberApiAdapter apiAdapter, LeaderboardRepository leaderboardRepository) {
        this.scoreRepository = scoreRepository;
        this.apiAdapter = apiAdapter;
        this.leaderboardRepository = leaderboardRepository;
    }

    /**
     * Returns all scores for the specified player in the given realm.
     */
    public List<Score> getScores(String playerId, Realm realm) {
        return scoreRepository.loadScores(playerId, realm);
    }

    /**
     * Returns the top scores for the specified player in the given realm.
     */
    public List<TopScore> getTopScores(String playerId, Realm realm) {
        try {
            return apiAdapter.loadTopScores(playerId, realm);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not load top scores from ScoreSaber", exception);
        }
    }

    /**
     * Returns the scores of the two specified players in the given realm.
     * The key for each player's scores in the returned map is their player ID.
     */
    public Map<String, List<Score>> compare(String playerOneId, String playerTwoId, Realm realm) {
        Map<String, List<Score>> scores = new HashMap<>();
        scores.put(playerOneId, getScores(playerOneId, realm));
        scores.put(playerTwoId, getScores(playerTwoId, realm));
        return scores;
    }

    /**
     * Updates the scores for all tracked players with new scores since the last update.
     *
     * @return A map where the key is the player ID and the value is the number of new scores added for that player.
     */
    public Map<String, Integer> updateNewScores() {
        Map<String, Integer> updates = new LinkedHashMap<>();
        for (String playerId : scoreRepository.getAllPlayerIds().stream().sorted().toList()) {
            LocalDateTime startDate = scoreRepository.mostRecentScoreDate(playerId).orElse(LocalDateTime.MIN);
            updates.put(playerId, updateScoresAndLeaderboards(playerId, startDate));
        }
        return updates;
    }

    /**
     * Refreshes all saved leaderboard metadata and adds new scores for the tracked players.
     */
    public ScoreUpdateSummary updateAllScores(List<Player> trackedPlayers) {
        LeaderboardRefreshStats stats = refreshAllLeaderboards();
        List<PlayerScoreUpdate> updates = new ArrayList<>(trackedPlayers.size());

        for (Player player : trackedPlayers.stream().sorted(Comparator.comparing(Player::id)).toList()) {
            LocalDateTime startDate = scoreRepository.mostRecentScoreDate(player.id()).orElse(LocalDateTime.MIN);
            int added = updateScoresAndLeaderboards(player.id(), startDate);
            updates.add(new PlayerScoreUpdate(player.id(), player.name(), added));
        }

        return new ScoreUpdateSummary(updates, true, stats.changed(), stats.checked(), stats.skipped());
    }

    private int updateScoresAndLeaderboards(String playerId, LocalDateTime startDate) {
        //1. Get new Scores
        List<ScoreRecord> defaultScores = apiAdapter.loadScores(playerId, startDate, Realm.DEFAULT);
        List<ScoreRecord> ppv3Scores = apiAdapter.loadScores(playerId, startDate, Realm.PPV3);

        //2. Update leaderboard per realm
        leaderboardRepository.updateLeaderboard(defaultScores.stream().map(ScoreRecord::leaderboard).toList(), Realm.DEFAULT);
        leaderboardRepository.updateLeaderboard(ppv3Scores.stream().map(ScoreRecord::leaderboard).toList(), Realm.PPV3);

        //3. Save new Plays (PPv3 is a mirror realm, so we only save default scores)
        return scoreRepository.addScores(defaultScores.stream().map(ScoreRecord::event).toList(), playerId);
    }

    private LeaderboardRefreshStats refreshAllLeaderboards() {
        int changed = 0;
        int checked = 0;
        int skipped = 0;
        for (Realm realm : Realm.values()) {
            LeaderboardRefreshStats stats = refreshLeaderboards(realm);
            changed += stats.changed();
            checked += stats.checked();
            skipped += stats.skipped();
        }
        return new LeaderboardRefreshStats(changed, checked, skipped);
    }

    private LeaderboardRefreshStats refreshLeaderboards(Realm realm) {
        List<LeaderboardMetadata> saved = leaderboardRepository.getAllLeaderboardMetadata(realm);
        List<LeaderboardMetadata> refreshed = new ArrayList<>();
        int changed = 0;
        int skipped = 0;
        for (LeaderboardMetadata previous : saved) {
            Optional<LeaderboardMetadata> current = apiAdapter.findRankedLeaderboard(previous.leaderboardId(), realm);
            if (current.isEmpty()) {
                log.warn("Leaderboard {} in realm {} is unranked or unavailable; retaining saved stars",
                        keyFor(previous), realm);
                skipped++;
                continue;
            }
            LeaderboardMetadata metadata = current.orElseThrow();
            if (!keyFor(previous).equals(keyFor(metadata))) {
                throw new IllegalStateException("ScoreSaber returned mismatched metadata for " + keyFor(previous));
            }
            if (Double.compare(previous.stars(), metadata.stars()) != 0) {
                changed++;
            }
            refreshed.add(metadata);
        }
        leaderboardRepository.updateLeaderboard(refreshed, realm);
        return new LeaderboardRefreshStats(changed, refreshed.size(), skipped);
    }

    /**
     * @deprecated complexity way too high, readability poor. Refactoring is in progress.
     */
    @Deprecated(forRemoval = true, since = "2.7.5")
    public ScoreUpdateSummary updateAllScores(List<Player> trackedPlayers, boolean refreshLeaderboardStars) {
        List<Player> players = trackedPlayers.stream()
                .sorted(Comparator.comparing(Player::id))
                .toList();
        List<PlayerScoreUpdate> playerUpdates = new ArrayList<>(players.size());
        Map<Realm, Map<LeaderboardKey, LeaderboardMetadata>> refreshed = new EnumMap<>(Realm.class);
        for (Realm realm : Realm.values()) {
            refreshed.put(realm, new LinkedHashMap<>());
        }
        for (Player player : players) {
            LocalDateTime startDate = scoreRepository.mostRecentScoreDate(player.id()).orElse(LocalDateTime.MIN);
            Map<Realm, List<ScoreRecord>> histories = new EnumMap<>(Realm.class);
            for (Realm realm : Realm.values()) {
                List<ScoreRecord> history = refreshLeaderboardStars
                        ? apiAdapter.loadScores(player.id(), realm)
                        : apiAdapter.loadScores(player.id(), startDate, realm);
                logNewScores(player, history.stream().filter(score -> score.event().timeSet().isAfter(startDate)).toList());
                histories.put(realm, history);
                if (refreshLeaderboardStars) {
                    history.stream().map(ScoreRecord::leaderboard).forEach(metadata ->
                            refreshed.get(realm).put(keyFor(metadata), metadata));
                }
            }
            int added = scoreRepository.addScores(histories, player.id());
            playerUpdates.add(new PlayerScoreUpdate(player.id(), player.name(), added));
        }

        if (!refreshLeaderboardStars) {
            return new ScoreUpdateSummary(playerUpdates, false, 0, 0, 0);
        }

        int changedStars = 0;
        int checked = 0;
        int skipped = 0;
        for (Realm realm : Realm.values()) {
            Map<LeaderboardKey, LeaderboardMetadata> refreshedLeaderboards = refreshed.get(realm);
            Set<LeaderboardKey> savedScoreKeys = new HashSet<>();
            for (String playerId : scoreRepository.getAllPlayerIds()) {
                scoreRepository.loadScores(playerId, realm).forEach(score ->
                        savedScoreKeys.add(new LeaderboardKey(score.leaderboardId(), score.songHash())));
            }
            List<LeaderboardMetadata> cachedLeaderboards = leaderboardRepository.getAllLeaderboardMetadata(realm).stream()
                    .filter(metadata -> savedScoreKeys.contains(keyFor(metadata)))
                    .toList();
            List<LeaderboardKey> missingLeaderboards = cachedLeaderboards.stream()
                    .map(ScoreService::keyFor)
                    .filter(key -> !refreshedLeaderboards.containsKey(key))
                    .toList();
            for (LeaderboardKey key : missingLeaderboards) {
                Optional<LeaderboardMetadata> current = apiAdapter.findRankedLeaderboard(key.leaderboardId(), realm);
                if (current.isEmpty()) {
                    log.warn("Leaderboard {} in realm {} is unranked or unavailable; retaining saved stars",
                            key, realm);
                    skipped++;
                    continue;
                }
                LeaderboardMetadata metadata = current.orElseThrow();
                if (!key.equals(keyFor(metadata))) {
                    throw new IllegalStateException("ScoreSaber returned mismatched metadata for " + key);
                }
                refreshedLeaderboards.put(key, metadata);
            }

            Map<LeaderboardKey, LeaderboardMetadata> existingLeaderboards = new HashMap<>();
            cachedLeaderboards.forEach(metadata -> existingLeaderboards.put(keyFor(metadata), metadata));
            List<LeaderboardMetadata> changedLeaderboards = refreshedLeaderboards.values().stream()
                    .filter(metadata -> {
                        LeaderboardMetadata existing = existingLeaderboards.get(keyFor(metadata));
                        return existing != null && Double.compare(existing.stars(), metadata.stars()) != 0;
                    })
                    .toList();
            changedLeaderboards.forEach(metadata -> {
                LeaderboardMetadata existing = existingLeaderboards.get(keyFor(metadata));
                log.debug("Updated stars for song '{}' (leaderboard {}, realm {}): {} -> {}",
                        metadata.songName(), metadata.leaderboardId(), realm, existing.stars(), metadata.stars());
            });
            changedStars += changedLeaderboards.size();
            checked += (int) cachedLeaderboards.stream()
                    .filter(metadata -> refreshedLeaderboards.containsKey(keyFor(metadata))).count();
            leaderboardRepository.refreshScoreLeaderboards(new ArrayList<>(refreshedLeaderboards.values()), realm);
        }
        return new ScoreUpdateSummary(playerUpdates, true, changedStars, checked, skipped);
    }

    public List<LeaderboardMetadata> getUnplayedScoresBetweenStars(double minStars, double maxStars, String playerId, Realm realm) {
        if (!scoreRepository.getAllPlayerIds().contains(playerId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Player is not tracked");
        }
        Set<LeaderboardKey> played = Arrays.stream(Realm.values())
                .flatMap(scoreRealm -> scoreRepository.loadScores(playerId, scoreRealm).stream())
                .map(score -> new LeaderboardKey(score.leaderboardId(), score.songHash().toUpperCase(Locale.ROOT)))
                .collect(java.util.stream.Collectors.toSet());
        try {
            return apiAdapter.getMaps(minStars, maxStars, realm).stream()
                    .filter(map -> !played.contains(new LeaderboardKey(map.leaderboardId(),
                            map.songHash().toUpperCase(Locale.ROOT))))
                    .toList();
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not load maps from ScoreSaber", exception);
        }
    }

    private static void logNewScores(Player player, List<ScoreRecord> scores) {
        scores.forEach(score ->
                log.debug("Found new score for player '{}' ({}): song '{}' (leaderboard {}), accuracy {}, set at {}",
                        player.name(), player.id(), score.leaderboard().songName(),
                        score.event().leaderboardId(), score.event().accuracy(), score.event().timeSet()));
    }

    private static LeaderboardKey keyFor(LeaderboardMetadata metadata) {
        return new LeaderboardKey(metadata.leaderboardId(), metadata.songHash());
    }

    private record LeaderboardKey(long leaderboardId, String songHash) {
    }

    private record LeaderboardRefreshStats(int changed, int checked, int skipped) {
    }
}
