package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.PlayerMapper;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.ScoreMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
    private final String scoresPath;
    private final String playerDetailsPath;
    private long nextScorePageRequestNanos;

    public ScoresaberApiAdapter(RestClient restClient,
                                @Value("${scoresaber.scores-path}") String scoresPath,
                                @Value("${scoresaber.player-details-path}") String playerDetailsPath) {
        this.restClient = restClient;
        this.scoresPath = scoresPath;
        this.playerDetailsPath = playerDetailsPath;
    }

    public Optional<Player> getPlayerDetails(String playerId) {
        awaitScoreSaberRequestSlot();
        try {
            PlayerDetailsDto details = restClient.get()
                    .uri(playerDetailsPath, playerId)
                    .retrieve()
                    .body(PlayerDetailsDto.class);
            return Optional.ofNullable(details).map(PlayerMapper::map);
        } catch (HttpClientErrorException.NotFound exception) {
            log.warn("ScoreSaber player not found: {}", playerId);
            return Optional.empty();
        }
    }

    /**
     * Loads all ranked scores after startDate from a player's ScoreSaber history.
     *
     * @param startDate exclusive lower bound for score timestamps in UTC
     * @param playerId  ScoreSaber player ID
     * @return ranked scores after the exclusive lower bound
     */
    public List<ScoreRecord> loadScores(String playerId, LocalDateTime startDate) {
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
                    && page <= response.metadata().totalPages();
        }
        return ScoreMapper.map(result);
    }

    /**
     * Loads all ranked scores from a player's full ScoreSaber history.
     *
     * @param playerId ScoreSaber player ID
     * @return ranked scores from all history pages
     */
    public List<ScoreRecord> loadScores(String playerId) {
        return loadScores(playerId, LocalDateTime.MIN);
    }

    /**
     * Returns the top 10 scores for a player
     *
     * @param playerId ScoreSaber player ID
     * @return Top 10 Scores
     */
    public List<TopScore> loadTopScores(String playerId) {
        PlayerScoresDto response = readTopScores(playerId);

        return ScoreMapper.mapTopScores(response.data());
    }

    public List<LeaderboardMetadata> getMaps(double minStars, double maxStars) {
        Map<LeaderboardKey, LeaderboardMetadata> result = new LinkedHashMap<>();
        int page = 1;
        int totalPages;
        do {
            MapsDto response = readMaps(minStars, maxStars, page++);
            totalPages = response.metadata().totalPages();
            for (MapsDto.Map map : response.data()) {
                for (MapsDto.Leaderboard leaderboard : map.leaderboards()) {
                    double stars = leaderboard.realm().stars();
                    if ("RANKED".equals(leaderboard.realm().leaderboardStatus())
                            && stars >= minStars && stars <= maxStars) {
                        var metadata = new LeaderboardMetadata(leaderboard.id(), map.hash(), map.songName(),
                                map.levelAuthorName(), stars, ScoreMapper.mapDifficulty(
                                new PlayerScoresDto.Difficulty(leaderboard.difficulty(), leaderboard.gameMode())));
                        result.put(new LeaderboardKey(metadata.leaderboardId(), metadata.songHash()), metadata);
                    }
                }
            }
        } while (page <= totalPages);
        return new ArrayList<>(result.values());
    }

    private PlayerScoresDto readTopScores(String playerId) {
        awaitScoreSaberRequestSlot();
        return Objects.requireNonNull(restClient.get()
                .uri(uriBuilder -> uriBuilder.path(scoresPath)
                        .queryParam("page", 1)
                        .queryParam("limit", 10)
                        .queryParam("sort", "top")
                        .build(playerId))
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store")
                .retrieve()
                .body(PlayerScoresDto.class), "ScoreSaber returned an empty top-scores response");
    }

    private MapsDto readMaps(double minStars, double maxStars, int requestedPage) {
        awaitScoreSaberRequestSlot();

        return Objects.requireNonNull(restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/api/v2/maps")
                        .queryParam("page", requestedPage)
                        .queryParam("limit", 14)
                        .queryParam("sortDirection", "desc")
                        .queryParam("minStars", minStars)
                        .queryParam("maxStars", maxStars)
                        .build())
                .retrieve().body(MapsDto.class), "ScoreSaber returned an empty maps response");
    }

    private PlayerScoresDto readPage(String playerId, int page) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto response = Objects.requireNonNull(restClient.get()
                .uri(uriBuilder -> uriBuilder.path(scoresPath)
                        .queryParam("page", page)
                        .queryParam("limit", PAGE_SIZE)
                        .queryParam("sort", "recent")
                        .build(playerId))
                .retrieve()
                .body(PlayerScoresDto.class), "ScoreSaber returned an empty response body");

        log.debug("Loaded score page {} for player {}", page, playerId);
        return response;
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

    private record LeaderboardKey(long leaderboardId, String songHash) {
    }
}
