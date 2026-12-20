package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerRepository;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRepository;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlayerServiceTest {
    private static final String PLAYER_ID = "76561198000000000";
    private final Player player = new Player(PLAYER_ID, "New player", "CH", 42);
    @Mock
    private PlayerRepository playerRepository;
    @Mock
    private ScoreRepository scoreRepository;
    @Mock
    private ScoresaberApiAdapter apiAdapter;
    private PlayerService service;

    @BeforeEach
    void setUp() {
        service = new PlayerService(playerRepository, scoreRepository, apiAdapter);
    }

    @Test
    void addPlayerImportsProfileAndScores() {
        List<ScoreRecord> scores = List.of(new ScoreRecord(
                new ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent(1, LocalDateTime.MIN, 0, 0, "hash", false),
                new ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata(1, "hash", "song", "author", 1, null)));
        when(apiAdapter.getPlayerDetails(PLAYER_ID)).thenReturn(Optional.of(player));
        when(apiAdapter.loadScores(PLAYER_ID, LocalDateTime.MIN, Realm.DEFAULT)).thenReturn(scores);

        assertThat(service.addPlayer(PLAYER_ID)).isEqualTo(player);

        verify(playerRepository).savePlayer(player);
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, scores, Realm.PPV3, List.of()), PLAYER_ID);
        verify(apiAdapter).loadScores(PLAYER_ID, LocalDateTime.MIN, Realm.PPV3);
    }

    @Test
    void addPlayerTracksPlayersEvenWithoutRankedScores() {
        when(apiAdapter.getPlayerDetails(PLAYER_ID)).thenReturn(Optional.of(player));
        when(apiAdapter.loadScores(PLAYER_ID, LocalDateTime.MIN, Realm.DEFAULT)).thenReturn(List.of());

        service.addPlayer(PLAYER_ID);

        verify(playerRepository).savePlayer(player);
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, List.of(), Realm.PPV3, List.of()), PLAYER_ID);
    }

    @Test
    void addPlayerDoesNotImportDuplicateScores() {
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(PLAYER_ID));
        when(playerRepository.getPlayer(PLAYER_ID)).thenReturn(Optional.of(player));

        assertThat(service.addPlayer(PLAYER_ID)).isEqualTo(player);

        verifyNoInteractions(apiAdapter);
        verify(scoreRepository, never()).addScores(anyMap(), anyString());
        verify(playerRepository, never()).savePlayer(any());
    }

    @Test
    void addPlayerRejectsInvalidIdsBeforeAccessingStorageOrScoresaber() {
        for (String invalidId : List.of("", "abc", "../players", "123/456", "123456789012345678901")) {
            var exception = assertThrows(ResponseStatusException.class, () -> service.addPlayer(invalidId));
            assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        verifyNoInteractions(apiAdapter, playerRepository, scoreRepository);
    }

    @Test
    void addPlayerDoesNotSaveUnknownPlayers() {
        when(apiAdapter.getPlayerDetails(PLAYER_ID)).thenReturn(Optional.empty());

        var exception = assertThrows(ResponseStatusException.class, () -> service.addPlayer(PLAYER_ID));

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(playerRepository);
        verify(apiAdapter, never()).loadScores(anyString(), any(), any());
        verify(scoreRepository, never()).addScores(anyMap(), anyString());
    }

    @Test
    void addPlayerDoesNotSaveWhenScoreImportFails() {
        when(apiAdapter.getPlayerDetails(PLAYER_ID)).thenReturn(Optional.of(player));
        when(apiAdapter.loadScores(PLAYER_ID, LocalDateTime.MIN, Realm.DEFAULT))
                .thenThrow(new RestClientException("ScoreSaber unavailable"));

        var exception = assertThrows(ResponseStatusException.class, () -> service.addPlayer(PLAYER_ID));

        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        verifyNoInteractions(playerRepository);
        verify(scoreRepository, never()).addScores(anyMap(), anyString());
    }
}