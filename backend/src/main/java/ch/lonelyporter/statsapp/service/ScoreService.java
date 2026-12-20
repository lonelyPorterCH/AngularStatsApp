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

    public ScoreService(ScoreRepository scoreRepository, ScoresaberApiAdapter apiAdapter) {
        this.scoreRepository = scoreRepository;
        this.apiAdapter = apiAdapter;
    }

    public List<Score> getScores(String playerId, Realm realm) {
        return scoreRepository.loadScores(playerId, realm);
    }

    public List<TopScore> getTopScores(String playerId, Realm realm) {
        if (playerId == null || !playerId.matches("\\d{1,20}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric ScoreSaber player ID is required");
        }
        try {
            return apiAdapter.loadTopScores(playerId, realm);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not load top scores from ScoreSaber", exception);
        }
    }

    public Map<String, List<Score>> compare(String playerOneId, String playerTwoId, Realm realm) {
        Map<String, List<Score>> scores = new HashMap<>();
        scores.put(playerOneId, getScores(playerOneId, realm));
        scores.put(playerTwoId, getScores(playerTwoId, realm));
        return scores;
    }

    //TODO: what the heck is going on here? This method is way too long and does way too much. Refactor it into smaller
    // methods that do one thing each.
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
            List<LeaderboardMetadata> cachedLeaderboards = scoreRepository.getAllLeaderboardMetadata(realm).stream()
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
            scoreRepository.refreshLeaderboardMetadata(new ArrayList<>(refreshedLeaderboards.values()), realm);
        }
        return new ScoreUpdateSummary(playerUpdates, true, changedStars, checked, skipped);
    }

    public List<LeaderboardMetadata> getUnplayedScoresBetweenStars(double minStars, double maxStars, String playerId, Realm realm) {
        if (playerId == null || !playerId.matches("\\d{1,20}")
                || !Double.isFinite(minStars) || !Double.isFinite(maxStars)
                || minStars < 0 || maxStars < minStars) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid player ID or star range");
        }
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
}
