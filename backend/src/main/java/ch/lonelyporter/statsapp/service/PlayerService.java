package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerRepository;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardRepository;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRepository;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
public class PlayerService {
    private final PlayerRepository playerRepository;
    private final ScoreRepository scoreRepository;
    private final ScoresaberApiAdapter apiAdapter;
    private final LeaderboardRepository leaderboardRepository;

    public PlayerService(PlayerRepository playerRepository, ScoreRepository scoreRepository,
                         ScoresaberApiAdapter apiAdapter, LeaderboardRepository leaderboardRepository) {
        this.playerRepository = playerRepository;
        this.scoreRepository = scoreRepository;
        this.apiAdapter = apiAdapter;
        this.leaderboardRepository = leaderboardRepository;
    }

    public Player getPlayer(String playerId) {
        Optional<Player> player = playerRepository.getPlayer(playerId);
        return player.orElseGet(() -> apiAdapter.getPlayerDetails(playerId)
                .map(fetchedPlayer -> {
                    playerRepository.savePlayer(fetchedPlayer);
                    return fetchedPlayer;
                })
                .orElseGet(() -> new Player(playerId, playerId, "", null)));
    }

    public List<Player> getAllPlayers() {
        return scoreRepository.getAllPlayerIds().stream().map(this::getPlayer).toList();
    }

    public Player addPlayer(String playerId) {
        if (scoreRepository.getAllPlayerIds().contains(playerId)) {
            return getPlayer(playerId);
        }
        try {
            Player player = apiAdapter.getPlayerDetails(playerId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ScoreSaber player not found"));
            var histories = new EnumMap<Realm, List<ScoreRecord>>(Realm.class);
            for (Realm realm : Realm.values()) {
                histories.put(realm, apiAdapter.loadScores(playerId, LocalDateTime.MIN, realm));
            }
            histories.values().forEach(scores -> scores.forEach(PlayerService::validateScoreRecord));
            playerRepository.savePlayer(player);
            for (Realm realm : Realm.values()) {
                leaderboardRepository.updateLeaderboard(histories.get(realm).stream()
                        .map(ScoreRecord::leaderboard).toList(), realm);
            }
            scoreRepository.addScores(histories.values().stream().flatMap(List::stream)
                    .map(ScoreRecord::event).toList(), playerId);
            return player;
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not load player from ScoreSaber", exception);
        }
    }

    public List<String> getAllPlayerIds() {
        return scoreRepository.getAllPlayerIds();
    }

    public void updatePlayers() {
        scoreRepository.getAllPlayerIds().forEach(this::updatePlayerRank);
    }

    private void updatePlayerRank(String playerId) {
        apiAdapter.getPlayerDetails(playerId)
                .ifPresentOrElse(playerRepository::savePlayer,
                        () -> log.warn("Failed to update rank for player: {}", playerId));
    }

    private static void validateScoreRecord(ScoreRecord score) {
        if (score == null || score.event() == null || score.leaderboard() == null
                || score.event().timeSet() == null || score.event().songHash() == null
                || score.leaderboard().songHash() == null || score.leaderboard().songName() == null
                || score.leaderboard().levelAuthorName() == null) {
            throw new IllegalArgumentException("Score event and leaderboard metadata are missing required information");
        }
        if (score.event().leaderboardId() != score.leaderboard().leaderboardId()
                || !score.event().songHash().equals(score.leaderboard().songHash())) {
            throw new IllegalArgumentException("Score event and leaderboard metadata identities do not match");
        }
    }
}
