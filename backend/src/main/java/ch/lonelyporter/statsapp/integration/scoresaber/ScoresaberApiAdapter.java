package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.MapsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerDetailsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.LeaderboardMapper;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.PlayerMapper;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.ScoreRecordMapper;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.TopScoreMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class ScoresaberApiAdapter {
    private static final int PAGE_SIZE = 100;
    private static final long SCORE_PAGE_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(250);

    //Query parameters
    private static final String REALM_ID = "realmId";
    private static final String LIMIT = "limit";
    private static final String SORT = "sort";
    private static final String PAGE = "page";

    //Score Status
    private static final String RANKED = "RANKED";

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

    /**
     * Loads a player's details from ScoreSaber.
     *
     * @param playerId ScoreSaber player ID
     * @return the mapped player, or an empty optional if the player is not found or the response body is empty
     */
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
     * Loads ranked scores after an exclusive UTC timestamp from a player's ScoreSaber history.
     * Pages are requested in recent-score order until the boundary or the last page is reached.
     *
     * @param playerId  ScoreSaber player ID
     * @param startDate exclusive lower bound for score timestamps in UTC
     * @param realm     ScoreSaber realm to query
     * @return ranked scores after the exclusive lower bound
     * @throws IllegalStateException if the response omits score data or pagination metadata
     */
    public List<ScoreRecord> loadScores(String playerId, LocalDateTime startDate, Realm realm) {
        int page = 1;
        boolean loadNextPage = true;
        List<ScoreRecord> result = new ArrayList<>();

        while (loadNextPage) {
            PlayerScoresDto response = readPage(playerId, page++, realm);
            List<PlayerScoresDto.PlayerScore> playerScores = response.data();
            List<PlayerScoresDto.PlayerScore> scoresAfter = playerScores.stream()
                    .filter(score -> score.score().createdAt().atOffset(java.time.ZoneOffset.UTC)
                            .toLocalDateTime().isAfter(startDate))
                    .toList();
            List<PlayerScoresDto.PlayerScore> rankedScores = scoresAfter.stream()
                    .filter(score -> RANKED.equals(score.leaderboard().realm().leaderboardStatus()))
                    .toList();
            result.addAll(ScoreRecordMapper.map(rankedScores));
            loadNextPage = playerScores.size() == scoresAfter.size()
                    && !playerScores.isEmpty()
                    && page <= response.metadata().totalPages();
        }
        return result;
    }

    /**
     * Loads all ranked scores from a player's full ScoreSaber history.
     *
     * @param playerId ScoreSaber player ID
     * @param realm    ScoreSaber realm to query
     * @return ranked scores from all history pages
     */
    public List<ScoreRecord> loadScores(String playerId, Realm realm) {
        return loadScores(playerId, LocalDateTime.MIN, realm);
    }

    /**
     * Fetches up to ten current top scores for a player, using ScoreSaber's top-score ordering.
     * Each result contains the fields used to match the play to a stored score.
     *
     * @param playerId ScoreSaber player ID
     * @param realm    ScoreSaber realm to query
     * @return top-score identifiers in ScoreSaber's response order
     * @throws IllegalStateException if the response omits score data or contains incomplete top-score data
     */
    public List<TopScore> loadTopScores(String playerId, Realm realm) {
        PlayerScoresDto response = readTopScores(playerId, realm);
        return TopScoreMapper.map(response);
    }

    /**
     * Loads leaderboard metadata if the leaderboard is ranked in the response.
     *
     * @param leaderboardId ScoreSaber leaderboard ID
     * @param realm         ScoreSaber realm to query
     * @return the leaderboard metadata, or an empty optional if its status is not ranked
     * @throws IllegalStateException if the response has incomplete or mismatched leaderboard or realm data
     */
    public Optional<LeaderboardMetadata> findRankedLeaderboard(long leaderboardId, Realm realm) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto.Leaderboard leaderboard = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/api/v2/leaderboards/{id}")
                        .queryParam(REALM_ID, realm.getId())
                        .build(leaderboardId))
                .retrieve().body(PlayerScoresDto.Leaderboard.class);
        ScoresaberResponseValidator.validateLeaderboard(leaderboard, leaderboardId, realm);
        if (!RANKED.equals(leaderboard.realm().leaderboardStatus())) {
            return Optional.empty();
        }
        return Optional.of(LeaderboardMapper.map(leaderboard));
    }

    /**
     * Loads ranked leaderboard metadata from maps in the given star range.
     * A map can contribute multiple leaderboards; each is filtered separately.
     *
     * @param minStars inclusive minimum star rating
     * @param maxStars inclusive maximum star rating
     * @param realm    ScoreSaber realm to query
     * @return matching leaderboard metadata from all response pages
     * @throws IllegalStateException if the response omits pagination metadata
     */
    public List<LeaderboardMetadata> getMaps(double minStars, double maxStars, Realm realm) {
        List<LeaderboardMetadata> result = new ArrayList<>();
        int page = 1;
        int totalPages;
        do {
            MapsDto response = readMaps(minStars, maxStars, page++, realm);
            totalPages = response.metadata().totalPages();

            List<MapsDto.Map> filteredMaps = response.data().stream()
                    .map(map -> new MapsDto.Map(map.hash(), map.songName(), map.levelAuthorName(),
                            map.leaderboards().stream()
                                    .filter(leaderboard -> RANKED.equals(leaderboard.realm().leaderboardStatus()))
                                    .filter(leaderboard -> leaderboard.realm().stars() >= minStars)
                                    .filter(leaderboard -> leaderboard.realm().stars() <= maxStars)
                                    .toList()))
                    .toList();
            result.addAll(LeaderboardMapper.map(new MapsDto(filteredMaps, response.metadata())));
        } while (page <= totalPages);
        return result;
    }

    private PlayerScoresDto readTopScores(String playerId, Realm realm) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path(scoresPath)
                        .queryParam(PAGE, 1)
                        .queryParam(LIMIT, 10)
                        .queryParam(SORT, "top")
                        .queryParam(REALM_ID, realm.getId())
                        .build(playerId))
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store")
                .retrieve()
                .body(PlayerScoresDto.class);
        ScoresaberResponseValidator.validateTopScores(response);
        return response;
    }

    private MapsDto readMaps(double minStars, double maxStars, int requestedPage, Realm realm) {
        awaitScoreSaberRequestSlot();

        MapsDto response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/api/v2/maps")
                        .queryParam(PAGE, requestedPage)
                        .queryParam(LIMIT, 14)
                        .queryParam("sortDirection", "desc")
                        .queryParam("minStars", minStars)
                        .queryParam("maxStars", maxStars)
                        .queryParam(REALM_ID, realm.getId())
                        .build())
                .retrieve().body(MapsDto.class);
        ScoresaberResponseValidator.validateMaps(response);
        return response;
    }

    private PlayerScoresDto readPage(String playerId, int page, Realm realm) {
        awaitScoreSaberRequestSlot();
        PlayerScoresDto response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path(scoresPath)
                        .queryParam(PAGE, page)
                        .queryParam(LIMIT, PAGE_SIZE)
                        .queryParam(SORT, "recent")
                        .queryParam(REALM_ID, realm.getId())
                        .build(playerId))
                .retrieve()
                .body(PlayerScoresDto.class);
        ScoresaberResponseValidator.validateScorePage(response);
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
}
