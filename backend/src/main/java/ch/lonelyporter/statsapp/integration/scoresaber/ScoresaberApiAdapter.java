package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.PlayerMapper;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.ScoreMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class ScoresaberApiAdapter {
    private static final int PAGE_SIZE = 100;
    private static final long SCORE_PAGE_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(250);
    private final RestClient restClient;
    private final ScoresaberEndpoints endpoints;
    private long nextScorePageRequestNanos;

    public ScoresaberApiAdapter(RestClient restClient, ScoresaberEndpoints endpoints) {
        this.restClient = restClient;
        this.endpoints = endpoints;
    }

    public List<ScoreRecord> loadScoresStarting(String playerId, LocalDateTime startDate) {
        int page = 1;
        boolean loadNextPage = true;
        List<PlayerScoresDto.PlayerScore> result = new ArrayList<>();
        while (loadNextPage) {
            PlayerScoresDto response = readPage(playerId, page++);
            List<PlayerScoresDto.PlayerScore> playerScores = response.data() == null ? List.of() : response.data();
            List<PlayerScoresDto.PlayerScore> scoresAfter = playerScores.stream()
                    .filter(score -> score.score().createdAt().atOffset(java.time.ZoneOffset.UTC)
                            .toLocalDateTime().isAfter(startDate))
                    .toList();
            result.addAll(scoresAfter);
            loadNextPage = playerScores.size() == scoresAfter.size()
                    && !playerScores.isEmpty()
                    && response.metadata() != null
                    && page <= response.metadata().totalPages();
        }
        return ScoreMapper.map(result);
    }

    public PlayerScoreHistoryUpdate loadScoreHistoryForUpdate(String playerId, LocalDateTime startDate) {
        List<PlayerScoresDto.PlayerScore> history = new ArrayList<>();
        int page = 1;
        int totalPages;
        do {
            PlayerScoresDto response = readPage(playerId, page);
            if (response.metadata() == null) {
                throw new IllegalStateException("ScoreSaber omitted pagination metadata for player " + playerId);
            }
            totalPages = response.metadata().totalPages();
            List<PlayerScoresDto.PlayerScore> pageScores = response.data() == null ? List.of() : response.data();
            if (pageScores.isEmpty()) {
                break;
            }
            history.addAll(pageScores);
            page++;
        } while (page <= totalPages);

        List<ScoreRecord> rankedScores = ScoreMapper.map(history);
        List<ScoreRecord> newScores = rankedScores.stream()
                .filter(score -> score.event().timeSet().isAfter(startDate))
                .toList();
        Map<LeaderboardKey, LeaderboardMetadata> leaderboards = new LinkedHashMap<>();
        ScoreMapper.mapLeaderboards(history).forEach(metadata ->
                leaderboards.put(keyFor(metadata), metadata));
        return new PlayerScoreHistoryUpdate(newScores, new ArrayList<>(leaderboards.values()));
    }

    public List<TopScore> loadTopScores(String playerId) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto response = Objects.requireNonNull(restClient.get()
                .uri(uriBuilder -> uriBuilder.path(endpoints.scoresPath())
                        .queryParam("page", 1)
                        .queryParam("limit", 10)
                        .queryParam("sort", "top")
                        .build(playerId))
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store")
                .retrieve()
                .body(PlayerScoresDto.class), "ScoreSaber returned an empty top-scores response");
        if (response.data() == null || response.data().size() > 10) {
            throw new IllegalStateException("ScoreSaber returned invalid top-score data");
        }
        if (response.data().stream().anyMatch(score ->
                score == null || score.score() == null || score.leaderboard() == null
                        || score.score().createdAt() == null || score.leaderboard().map() == null
                        || score.leaderboard().map().hash() == null)) {
            throw new IllegalStateException("ScoreSaber returned incomplete top-score data");
        }
        validateReportedAccuracies(response.data());
        return response.data().stream().map(ScoreMapper::mapTopScore).toList();
    }


    public List<LeaderboardMetadata> getMaps(double minStars, double maxStars) {
        Map<LeaderboardKey, LeaderboardMetadata> result = new LinkedHashMap<>();
        int page = 1;
        int totalPages;
        do {
            awaitScoreSaberRequestSlot();
            int requestedPage = page;
            MapsDto response = Objects.requireNonNull(restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/v2/maps")
                            .queryParam("page", requestedPage)
                            .queryParam("limit", 14)
                            .queryParam("sortDirection", "desc")
                            .queryParam("minStars", minStars)
                            .queryParam("maxStars", maxStars)
                            .build())
                    .retrieve().body(MapsDto.class), "ScoreSaber returned an empty maps response");
            if (response.metadata() == null || response.data() == null
                    || response.metadata().page() != page || response.metadata().totalPages() < 0
                    || (response.metadata().totalPages() < page && !(page == 1
                    && response.metadata().totalPages() == 0 && response.data().isEmpty()))
                    || (response.data().isEmpty() && (page > 1 || page < response.metadata().totalPages()))) {
                throw new IllegalStateException("ScoreSaber returned invalid maps pagination");
            }
            totalPages = response.metadata().totalPages();
            for (MapsDto.Map map : response.data()) {
                if (map.hash() == null || map.songName() == null || map.levelAuthorName() == null
                        || map.leaderboards() == null) {
                    throw new IllegalStateException("ScoreSaber returned incomplete map metadata");
                }
                for (MapsDto.Leaderboard leaderboard : map.leaderboards()) {
                    if (leaderboard.realm() == null || leaderboard.realm().leaderboardStatus() == null) {
                        throw new IllegalStateException("ScoreSaber returned incomplete leaderboard metadata");
                    }
                    double stars = leaderboard.realm().stars();
                    if ("RANKED".equals(leaderboard.realm().leaderboardStatus())
                            && stars >= minStars && stars <= maxStars) {
                        var metadata = new LeaderboardMetadata(leaderboard.id(), map.hash(), map.songName(),
                                map.levelAuthorName(), stars, ScoreMapper.mapDifficulty(
                                new PlayerScoresDto.Difficulty(leaderboard.difficulty(), leaderboard.gameMode())));
                        result.put(keyFor(metadata), metadata);
                    }
                }
            }
            page++;
        } while (page <= totalPages);
        return new ArrayList<>(result.values());
    }

    private PlayerScoresDto readPage(String playerId, int page) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto response = Objects.requireNonNull(restClient.get()
                .uri(uriBuilder -> uriBuilder.path(endpoints.scoresPath())
                        .queryParam("page", page)
                        .queryParam("limit", PAGE_SIZE)
                        .queryParam("sort", "recent")
                        .build(playerId))
                .retrieve()
                .body(PlayerScoresDto.class), "ScoreSaber returned an empty response body");
        validateReportedAccuracies(response.data());
        log.debug("Loaded score page {} for player {}", page, playerId);
        return response;
    }

    private static void validateReportedAccuracies(List<PlayerScoresDto.PlayerScore> scores) {
        if (scores == null) {
            return;
        }
        for (PlayerScoresDto.PlayerScore playerScore : scores) {
            if (playerScore != null && playerScore.score() != null) {
                Double accuracy = playerScore.score().accuracy();
                if (accuracy != null && !Double.isFinite(accuracy)) {
                    throw new IllegalStateException("ScoreSaber returned a non-finite score accuracy");
                }
            }
        }
    }

    private synchronized void awaitScoreSaberRequestSlot() {
        while (true) {
            long delayNanos = nextScorePageRequestNanos - System.nanoTime();
            if (delayNanos <= 0) {
                break;
            }
            long delayMillis = TimeUnit.NANOSECONDS.toMillis(delayNanos);
            int additionalNanos = (int) (delayNanos - TimeUnit.MILLISECONDS.toNanos(delayMillis));
            try {
                wait(delayMillis, additionalNanos);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while pacing ScoreSaber score-page requests", exception);
            }
        }
        nextScorePageRequestNanos = System.nanoTime() + SCORE_PAGE_INTERVAL_NANOS;
    }

    private static LeaderboardKey keyFor(LeaderboardMetadata metadata) {
        return new LeaderboardKey(metadata.leaderboardId(), metadata.songHash());
    }

    private record LeaderboardKey(long leaderboardId, String songHash) {
    }

    public Optional<Player> getPlayerDetails(String playerId) {
        awaitScoreSaberRequestSlot();
        try {
            PlayerDetailsDto details = restClient.get()
                    .uri(endpoints.playerDetailsPath(), playerId)
                    .retrieve()
                    .body(PlayerDetailsDto.class);
            return Optional.ofNullable(details).map(PlayerMapper::map);
        } catch (HttpClientErrorException.NotFound exception) {
            log.warn("ScoreSaber player not found: {}", playerId);
            return Optional.empty();
        }
    }
}
