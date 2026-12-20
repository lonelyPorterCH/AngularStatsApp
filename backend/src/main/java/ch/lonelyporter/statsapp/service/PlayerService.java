package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerRepository;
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

    public PlayerService(PlayerRepository playerRepository, ScoreRepository scoreRepository,
                         ScoresaberApiAdapter apiAdapter) {
        this.playerRepository = playerRepository;
        this.scoreRepository = scoreRepository;
        this.apiAdapter = apiAdapter;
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
        if (playerId == null || !playerId.matches("\\d{1,20}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric ScoreSaber player ID is required");
        }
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
            playerRepository.savePlayer(player);
            scoreRepository.addScores(histories, playerId);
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
}
