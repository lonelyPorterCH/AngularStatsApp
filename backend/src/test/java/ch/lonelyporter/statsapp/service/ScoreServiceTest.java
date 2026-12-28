package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;
import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScoreServiceTest {
    @Mock
    private ScoreRepository scoreRepository;
    @Mock
    private ScoresaberApiAdapter apiAdapter;
    @Mock
    private LeaderboardRepository leaderboardRepository;

    @BeforeEach
    void stubOtherRealm() {
        lenient().when(apiAdapter.loadScores(anyString(), eq(Realm.PPV3))).thenReturn(List.of());
        lenient().when(apiAdapter.loadScores(anyString(), any(LocalDateTime.class), eq(Realm.PPV3))).thenReturn(List.of());
        lenient().when(scoreRepository.loadScores(anyString(), eq(Realm.PPV3))).thenReturn(List.of());
        lenient().when(leaderboardRepository.getAllLeaderboardMetadata(Realm.PPV3)).thenReturn(List.of());
    }

    @Test
    void unplayedFiltersByLeaderboardAndHashRegardlessOfCachedStars() {
        var date = LocalDateTime.of(2026, 1, 1, 12, 0);
        var played = new Score("Song", "Mapper", 0, 90, 1, 5, date, "hash", null, false, false);
        var sameLeaderboard = new LeaderboardMetadata(1, "HASH", "Song", "Mapper", 7, null);
        var otherDifficulty = new LeaderboardMetadata(2, "HASH", "Song", "Mapper", 7.5, null);
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of("123"));
        when(scoreRepository.loadScores("123", Realm.DEFAULT)).thenReturn(List.of(played));
        when(apiAdapter.getMaps(7, 7.5, Realm.DEFAULT)).thenReturn(List.of(sameLeaderboard, otherDifficulty));

        assertThat(new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).getUnplayedScoresBetweenStars(7, 7.5, "123", Realm.DEFAULT))
                .containsExactly(otherDifficulty);
    }

    @Test
    void unplayedUsesSharedPlayHistoryEvenWhenTheSelectedRealmHasNotBeenLoaded() {
        var date = LocalDateTime.of(2026, 1, 1, 12, 0);
        var played = new Score("Song", "Mapper", 0, 90, 1, 5, date, "hash", null, false, false);
        var map = new LeaderboardMetadata(1, "HASH", "Song", "Mapper", 7, null);
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of("123"));
        when(scoreRepository.loadScores("123", Realm.DEFAULT)).thenReturn(List.of(played));
        when(apiAdapter.getMaps(7, 7.5, Realm.PPV3)).thenReturn(List.of(map));
        assertThat(new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .getUnplayedScoresBetweenStars(7, 7.5, "123", Realm.PPV3)).isEmpty();
    }

    @Test
    void unplayedRejectsUntrackedPlayers() {
        var service = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        assertThatThrownBy(() -> service.getUnplayedScoresBetweenStars(7, 8, "123", Realm.DEFAULT))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class).hasMessageContaining("404");
        verifyNoInteractions(apiAdapter);
    }

    @Test
    void topScoresAreFetchedLiveOnEveryCallWithoutTouchingStorage() {
        var top = new TopScore(1, "hash", LocalDateTime.of(2026, 1, 1, 12, 0));
        when(apiAdapter.loadTopScores("123", Realm.DEFAULT)).thenReturn(List.of(top)).thenReturn(List.of());
        ScoreService service = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        assertThat(service.getTopScores("123", Realm.DEFAULT)).containsExactly(top);
        assertThat(service.getTopScores("123", Realm.DEFAULT)).isEmpty();
        verify(apiAdapter, times(2)).loadTopScores("123", Realm.DEFAULT);
        verifyNoInteractions(scoreRepository);
    }

    @Test
    void topScoresReportUpstreamErrors() {
        ScoreService service = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        when(apiAdapter.loadTopScores("123", Realm.DEFAULT)).thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));
        assertThatThrownBy(() -> service.getTopScores("123", Realm.DEFAULT))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("502");
        verifyNoInteractions(scoreRepository);
    }

    @Test
    void updateNewScoresReturnsActualAddedCountsForEachPlayer() {
        String first = "player-1";
        String second = "player-2";
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        LeaderboardMetadata metadata = new LeaderboardMetadata(1, "hash", "song", "author", 7, null);
        ScoreEvent event = new ScoreEvent(1, latest.plusDays(1), 1, 90, "hash", false, false);
        ScoreRecord scoreRecord = new ScoreRecord(event, metadata);
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(second, first));
        when(scoreRepository.mostRecentScoreDate(first)).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(first, latest, Realm.DEFAULT)).thenReturn(List.of(scoreRecord, scoreRecord));
        when(scoreRepository.addScores(List.of(event, event), first)).thenReturn(List.of(event));

        var updates = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateNewScores();

        assertThat(updates).containsExactly(
                Map.entry(first, 1),
                Map.entry(second, 0));
        verify(apiAdapter).loadScores(first, latest, Realm.PPV3);
        verify(apiAdapter).loadScores(second, LocalDateTime.MIN, Realm.DEFAULT);
        verify(leaderboardRepository).updateLeaderboard(List.of(metadata, metadata), Realm.DEFAULT);
        verify(leaderboardRepository, times(2)).updateLeaderboard(List.of(), Realm.PPV3);
    }

    @Test
    void updateNewScoresDoesNotSaveEventsWhenLeaderboardUpdateFails() {
        ScoreService scoreService = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        String playerId = "player-1";
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(playerId));
        doNothing().when(leaderboardRepository).updateLeaderboard(List.of(), Realm.DEFAULT);
        doThrow(new IllegalStateException("Leaderboard write failed"))
                .when(leaderboardRepository).updateLeaderboard(List.of(), Realm.PPV3);

        assertThatThrownBy(scoreService::updateNewScores)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Leaderboard write failed");

        var order = inOrder(leaderboardRepository, scoreRepository);
        order.verify(scoreRepository).getAllPlayerIds();
        order.verify(scoreRepository).mostRecentScoreDate(playerId);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(), Realm.DEFAULT);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(), Realm.PPV3);
        verify(scoreRepository, never()).addScores(anyList(), anyString());
    }

    @Test
    void fullUpdateUsesHistoryAndOnlyLooksUpMissingLeaderboards() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime date = LocalDateTime.of(2026, 11, 5, 12, 0);
        LeaderboardMetadata oldDefault = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata newDefault = new LeaderboardMetadata(1, "hash", "song", "author", 7, null);
        LeaderboardMetadata unranked = new LeaderboardMetadata(2, "other", "song", "author", 4, null);
        LeaderboardMetadata missing = new LeaderboardMetadata(3, "missing", "song", "author", 4, null);
        LeaderboardMetadata currentMissing = new LeaderboardMetadata(3, "missing", "song", "author", 6, null);
        LeaderboardMetadata ppv3 = new LeaderboardMetadata(1, "hash", "song", "author", 8, null);
        LeaderboardMetadata currentPpv3 = new LeaderboardMetadata(1, "hash", "song", "author", 9, null);
        ScoreEvent oldEvent = new ScoreEvent(1, date, 1, 90, "hash", false, false);
        ScoreEvent newEvent = new ScoreEvent(1, date.plusDays(1), 2, 91, "hash", false, false);
        ScoreEvent mirrorEvent = new ScoreEvent(1, date.plusDays(2), 3, 92, "hash", false, false);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(oldDefault, unranked, missing));
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.PPV3)).thenReturn(List.of(ppv3));
        when(apiAdapter.findRankedLeaderboard(2, Realm.DEFAULT)).thenReturn(Optional.empty());
        when(apiAdapter.findRankedLeaderboard(3, Realm.DEFAULT)).thenReturn(Optional.of(currentMissing));
        when(apiAdapter.loadScores(player.id(), Realm.DEFAULT))
                .thenReturn(List.of(new ScoreRecord(oldEvent, newDefault), new ScoreRecord(newEvent, newDefault)));
        when(apiAdapter.loadScores(player.id(), Realm.PPV3)).thenReturn(List.of(new ScoreRecord(mirrorEvent, currentPpv3)));
        when(scoreRepository.addScores(List.of(oldEvent, newEvent), player.id())).thenReturn(List.of(newEvent));

        ScoreUpdateSummary summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(player));

        assertThat(summary.players()).containsExactly(new PlayerScoreUpdate(player.id(), player.name(), 1));
        assertThat(summary.leaderboardsChanged()).isEqualTo(3);
        assertThat(summary.leaderboardsChecked()).isEqualTo(3);
        assertThat(summary.leaderboardsSkipped()).isEqualTo(1);
        assertThat(summary.leaderboardStarsRefreshed()).isTrue();
        var order = inOrder(leaderboardRepository, scoreRepository);
        order.verify(leaderboardRepository).getAllLeaderboardMetadata(Realm.DEFAULT);
        order.verify(leaderboardRepository).getAllLeaderboardMetadata(Realm.PPV3);
        order.verify(scoreRepository).addScores(List.of(oldEvent, newEvent), player.id());
        order.verify(leaderboardRepository).updateLeaderboard(List.of(newDefault, currentMissing), Realm.DEFAULT);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(currentPpv3), Realm.PPV3);
        verify(apiAdapter, never()).findRankedLeaderboard(1, Realm.DEFAULT);
        verify(apiAdapter, never()).findRankedLeaderboard(1, Realm.PPV3);
        verify(scoreRepository, never()).mostRecentScoreDate(anyString());
    }

    @Test
    void fullUpdateCountsSharedLeaderboardsOnceAcrossPlayerHistories() {
        Player first = new Player("player-1", "First", "CH", 1);
        Player second = new Player("player-2", "Second", "CH", 2);
        LeaderboardMetadata saved = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata current = new LeaderboardMetadata(1, "hash", "song", "author", 7, null);
        ScoreEvent event = new ScoreEvent(1, LocalDateTime.of(2026, 1, 1, 0, 0), 1, 90, "hash", false, false);
        ScoreRecord scoreRecord = new ScoreRecord(event, current);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(saved));
        when(apiAdapter.loadScores(first.id(), Realm.DEFAULT)).thenReturn(List.of(scoreRecord));
        when(apiAdapter.loadScores(second.id(), Realm.DEFAULT)).thenReturn(List.of(scoreRecord));

        var summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(second, first));

        assertThat(summary.leaderboardsChecked()).isEqualTo(1);
        assertThat(summary.leaderboardsChanged()).isEqualTo(1);
        verify(leaderboardRepository).updateLeaderboard(List.of(current), Realm.DEFAULT);
        verify(apiAdapter, never()).findRankedLeaderboard(1, Realm.DEFAULT);
        verify(scoreRepository).addScores(List.of(event), first.id());
        verify(scoreRepository).addScores(List.of(event), second.id());
    }

    @Test
    void fullUpdateRejectsMismatchedLeaderboardAfterSavingScores() {
        ScoreService scoreService = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        Player player = new Player("player-1", "First", "CH", 1);
        List<Player> players = List.of(player);
        LeaderboardMetadata saved = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata mismatch = new LeaderboardMetadata(1, "other", "song", "author", 7, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(saved));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT)).thenReturn(Optional.of(mismatch));

        assertThatThrownBy(() -> scoreService
                .updateAllScores(players))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mismatched metadata");
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
        verify(scoreRepository).addScores(List.of(), player.id());
    }

    @Test
    void fullUpdatePropagatesLeaderboardLookupFailures() {
        Player player = new Player("player-1", "First", "CH", 1);
        LeaderboardMetadata saved = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(saved));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(player)))
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
        verify(scoreRepository).addScores(List.of(), player.id());
    }

    @Test
    void fullUpdateReportsLeaderboardWriteFailureAfterSavingScores() {
        ScoreService scoreService = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        Player player = new Player("player-1", "First", "CH", 1);
        List<Player> players = List.of(player);
        doNothing().when(leaderboardRepository).updateLeaderboard(anyList(), eq(Realm.DEFAULT));
        doThrow(new IllegalStateException("Leaderboard write failed"))
                .when(leaderboardRepository).updateLeaderboard(anyList(), eq(Realm.PPV3));

        assertThatThrownBy(() -> scoreService
                .updateAllScores(players))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Leaderboard write failed");
        var order = inOrder(scoreRepository, leaderboardRepository);
        order.verify(scoreRepository).addScores(List.of(), player.id());
        order.verify(leaderboardRepository).updateLeaderboard(List.of(), Realm.DEFAULT);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(), Realm.PPV3);
    }

    @Test
    void fullUpdateDoesNotLogLeaderboardChangesWhenTheirWriteFails() {
        ScoreService scoreService = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        Player player = new Player("player-1", "First", "CH", 1);
        List<Player> players = List.of(player);
        LeaderboardMetadata old = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata current = new LeaderboardMetadata(1, "hash", "song", "author", 7, null);
        ScoreEvent event = new ScoreEvent(1, LocalDateTime.of(2026, 1, 1, 0, 0), 1, 90, "hash", false, false);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(old));
        when(apiAdapter.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(new ScoreRecord(event, current)));
        when(scoreRepository.addScores(List.of(event), player.id())).thenReturn(List.of(event));
        doThrow(new IllegalStateException("Leaderboard write failed"))
                .when(leaderboardRepository).updateLeaderboard(List.of(current), Realm.DEFAULT);

        Logger logger = (Logger) LoggerFactory.getLogger(ScoreService.class);
        Level previousLevel = logger.getLevel();
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            assertThatThrownBy(() -> scoreService
                    .updateAllScores(players))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(appender.list.stream().map(ILoggingEvent::getFormattedMessage))
                    .anyMatch(message -> message.startsWith("Found new score"))
                    .noneMatch(message -> message.startsWith("Updated leaderboard"));
        } finally {
            logger.setLevel(previousLevel);
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void fullUpdateSavesEachPlayerBeforeLoadingTheNextHistory() {
        Player first = new Player("player-1", "First", "CH", 1);
        Player second = new Player("player-2", "Second", "CH", 2);
        when(apiAdapter.loadScores(first.id(), Realm.DEFAULT)).thenReturn(List.of());
        when(apiAdapter.loadScores(second.id(), Realm.DEFAULT))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(second, first)))
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        var order = inOrder(apiAdapter, scoreRepository);
        order.verify(apiAdapter).loadScores(first.id(), Realm.DEFAULT);
        order.verify(apiAdapter).loadScores(first.id(), Realm.PPV3);
        order.verify(scoreRepository).addScores(List.of(), first.id());
        order.verify(apiAdapter).loadScores(second.id(), Realm.DEFAULT);
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
    }

    @Test
    void scoresOnlyDoesNotSaveWhenSecondRealmRequestFails() {
        String playerId = "player-1";
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(playerId));
        when(scoreRepository.mostRecentScoreDate(playerId)).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(playerId, latest, Realm.DEFAULT)).thenReturn(List.of());
        when(apiAdapter.loadScores(playerId, latest, Realm.PPV3))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateNewScores())
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
        verify(scoreRepository, never()).addScores(anyList(), anyString());
    }

    @Test
    void scoresOnlyStartsFromBeginningWhenPlayerHasNoSavedScores() {
        String playerId = "player-1";
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(playerId));

        new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateNewScores();

        verify(apiAdapter).loadScores(playerId, LocalDateTime.MIN, Realm.DEFAULT);
        verify(apiAdapter).loadScores(playerId, LocalDateTime.MIN, Realm.PPV3);
    }

}
