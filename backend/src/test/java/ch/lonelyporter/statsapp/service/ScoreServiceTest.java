package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;
import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.integration.scoresaber.ScoresaberApiAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
        var played = new Score("Song", "Mapper", 0, 90, 1, 5, date, "hash", null, false);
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
        var played = new Score("Song", "Mapper", 0, 90, 1, 5, date, "hash", null, false);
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
        ScoreEvent event = new ScoreEvent(1, latest.plusDays(1), 1, 90, "hash", false);
        ScoreRecord record = new ScoreRecord(event, metadata);
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(second, first));
        when(scoreRepository.mostRecentScoreDate(first)).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(first, latest, Realm.DEFAULT)).thenReturn(List.of(record, record));
        when(scoreRepository.addScores(List.of(event, event), first)).thenReturn(1);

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
        String playerId = "player-1";
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(playerId));
        doNothing().when(leaderboardRepository).updateLeaderboard(List.of(), Realm.DEFAULT);
        doThrow(new IllegalStateException("Leaderboard write failed"))
                .when(leaderboardRepository).updateLeaderboard(List.of(), Realm.PPV3);

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateNewScores())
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
    void fullUpdateRefreshesSavedLeaderboardsThenAddsNewScores() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        LeaderboardMetadata oldDefault = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata newDefault = new LeaderboardMetadata(1, "hash", "song", "author", 7, null);
        LeaderboardMetadata unranked = new LeaderboardMetadata(2, "other", "song", "author", 4, null);
        LeaderboardMetadata ppv3 = new LeaderboardMetadata(1, "hash", "song", "author", 8, null);
        ScoreEvent event = new ScoreEvent(1, latest.plusDays(1), 1, 90, "hash", false);
        ScoreRecord score = new ScoreRecord(event, newDefault);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(oldDefault, unranked));
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.PPV3)).thenReturn(List.of(ppv3));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT)).thenReturn(Optional.of(newDefault));
        when(apiAdapter.findRankedLeaderboard(2, Realm.DEFAULT)).thenReturn(Optional.empty());
        when(apiAdapter.findRankedLeaderboard(1, Realm.PPV3)).thenReturn(Optional.of(ppv3));
        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(player.id(), latest, Realm.DEFAULT)).thenReturn(List.of(score));
        when(scoreRepository.addScores(List.of(event), player.id())).thenReturn(1);

        ScoreUpdateSummary summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(player));

        assertThat(summary.players()).containsExactly(new PlayerScoreUpdate(player.id(), player.name(), 1));
        assertThat(summary.leaderboardsChanged()).isEqualTo(1);
        assertThat(summary.leaderboardsChecked()).isEqualTo(2);
        assertThat(summary.leaderboardsSkipped()).isEqualTo(1);
        assertThat(summary.leaderboardStarsRefreshed()).isTrue();
        var order = inOrder(leaderboardRepository, scoreRepository);
        order.verify(leaderboardRepository).getAllLeaderboardMetadata(Realm.DEFAULT);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(newDefault), Realm.DEFAULT);
        order.verify(leaderboardRepository).getAllLeaderboardMetadata(Realm.PPV3);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(ppv3), Realm.PPV3);
        order.verify(scoreRepository).mostRecentScoreDate(player.id());
        order.verify(leaderboardRepository).updateLeaderboard(List.of(newDefault), Realm.DEFAULT);
        order.verify(leaderboardRepository).updateLeaderboard(List.of(), Realm.PPV3);
        order.verify(scoreRepository).addScores(List.of(event), player.id());
        verify(leaderboardRepository, never()).refreshScoreLeaderboards(anyList(), any());
    }

    @Test
    void fullUpdateRejectsMismatchedLeaderboardWithoutSavingScores() {
        LeaderboardMetadata saved = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        LeaderboardMetadata mismatch = new LeaderboardMetadata(1, "other", "song", "author", 7, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(saved));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT)).thenReturn(Optional.of(mismatch));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(new Player("player-1", "First", "CH", 1))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mismatched metadata");
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
        verify(scoreRepository, never()).addScores(anyList(), anyString());
    }

    @Test
    void fullUpdatePropagatesLeaderboardLookupFailures() {
        LeaderboardMetadata saved = new LeaderboardMetadata(1, "hash", "song", "author", 5, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(saved));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(new Player("player-1", "First", "CH", 1))))
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        verify(leaderboardRepository, never()).updateLeaderboard(anyList(), any());
        verify(scoreRepository, never()).addScores(anyList(), anyString());
    }

    @Test
    void updateAllPlayersRefreshesCachedStarsAndReportsPerPlayerCounts() {
        Player first = new Player("player-1", "First", "CH", 1);
        Player second = new Player("player-2", "Second", "US", 2);
        LeaderboardMetadata oldMetadata = new LeaderboardMetadata(1475, "hash", "song", "mapper", 6.0, null);
        LeaderboardMetadata currentMetadata = new LeaderboardMetadata(1475, "hash", "song", "mapper", 7.0, null);
        LocalDateTime scoreDate = LocalDateTime.of(2026, 11, 5, 12, 0);
        ScoreRecord newScore = new ScoreRecord(
                new ScoreEvent(1475, scoreDate, 1, 99.0, "hash", false),
                currentMetadata);
        when(scoreRepository.mostRecentScoreDate(first.id())).thenReturn(Optional.empty());
        when(scoreRepository.mostRecentScoreDate(second.id())).thenReturn(Optional.of(scoreDate));
        when(apiAdapter.loadScores(first.id(), Realm.DEFAULT)).thenReturn(List.of(newScore));
        when(apiAdapter.loadScores(second.id(), Realm.DEFAULT)).thenReturn(List.of(newScore));
        when(scoreRepository.addScores(Map.of(Realm.DEFAULT, List.of(newScore), Realm.PPV3, List.of()), first.id())).thenReturn(1);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(oldMetadata));
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(first.id()));
        when(scoreRepository.loadScores(first.id(), Realm.DEFAULT)).thenReturn(List.of(
                new Score("song", "mapper", 6, 99, 1475, 1, scoreDate, "hash", null, false)));

        ScoreUpdateSummary summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(second, first), true);

        assertThat(summary.players()).containsExactly(
                new PlayerScoreUpdate(first.id(), "First", 1),
                new PlayerScoreUpdate(second.id(), "Second", 0));
        assertThat(summary.leaderboardStarsRefreshed()).isTrue();
        assertThat(summary.leaderboardsChanged()).isEqualTo(1);
        assertThat(summary.leaderboardsChecked()).isEqualTo(1);
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, List.of(newScore), Realm.PPV3, List.of()), first.id());
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, List.of(newScore), Realm.PPV3, List.of()), second.id());
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(currentMetadata), Realm.DEFAULT);
    }

    @Test
    void refreshUsesFullHistoryAndReportsOnlyNewlyAddedEvents() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        LeaderboardMetadata oldLeaderboard = new LeaderboardMetadata(1, "old", "old song", "mapper", 6, null);
        LeaderboardMetadata newLeaderboard = new LeaderboardMetadata(2, "new", "new song", "mapper", 7, null);
        ScoreRecord older = new ScoreRecord(
                new ScoreEvent(1, latest.minusDays(1), 1, 90, "old", false), oldLeaderboard);
        ScoreRecord boundary = new ScoreRecord(
                new ScoreEvent(1, latest, 2, 91, "old", false), oldLeaderboard);
        ScoreRecord newer = new ScoreRecord(
                new ScoreEvent(2, latest.plusDays(1), 3, 92, "new", false), newLeaderboard);
        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(older, boundary, newer));
        when(scoreRepository.addScores(Map.of(Realm.DEFAULT, List.of(older, boundary, newer), Realm.PPV3, List.of()), player.id())).thenReturn(1);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(oldLeaderboard));
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(player.id()));
        when(scoreRepository.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(
                new Score("old song", "mapper", 6, 90, 1, 1, latest.minusDays(1), "old", null, false)));

        var summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), true);

        assertThat(summary.players()).containsExactly(new PlayerScoreUpdate(player.id(), "First", 1));
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, List.of(older, boundary, newer), Realm.PPV3, List.of()), player.id());
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(oldLeaderboard, newLeaderboard), Realm.DEFAULT);
    }

    @Test
    void refreshRetainsAndReportsUnrankedCachedLeaderboard() {
        Player player = new Player("player-1", "First", "CH", 1);
        List<Player> players = List.of(player);
        ScoreService scoreService = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository);
        LeaderboardMetadata cached = new LeaderboardMetadata(1, "hash", "song", "mapper", 6, null);

        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.empty());
        when(apiAdapter.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of());
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(cached));
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(player.id()));
        when(scoreRepository.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(
                new Score("song", "mapper", 6, 90, 1, 1, LocalDateTime.of(2026, 1, 1, 0, 0),
                        "hash", null, false)));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT)).thenReturn(Optional.empty());

        var summary = scoreService.updateAllScores(players, true);
        assertThat(summary.leaderboardsSkipped()).isEqualTo(1);
        assertThat(summary.leaderboardsChecked()).isZero();
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(), Realm.DEFAULT);
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(), Realm.PPV3);
    }

    @Test
    void refreshLoadsMissingRankedLeaderboardDirectly() {
        Player player = new Player("player-1", "First", "CH", 1);
        LeaderboardMetadata cached = new LeaderboardMetadata(1, "hash", "song", "mapper", 6, null);
        LeaderboardMetadata current = new LeaderboardMetadata(1, "hash", "song", "mapper", 7, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(cached));
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(player.id()));
        when(scoreRepository.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(
                new Score("song", "mapper", 6, 90, 1, 6, LocalDateTime.of(2026, 1, 1, 0, 0),
                        "hash", null, false)));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT)).thenReturn(Optional.of(current));

        var summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), true);
        assertThat(summary.leaderboardsSkipped()).isZero();
        assertThat(summary.leaderboardsChecked()).isEqualTo(1);
        assertThat(summary.leaderboardsChanged()).isEqualTo(1);
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(current), Realm.DEFAULT);
    }

    @Test
    void refreshPropagatesLeaderboardLookupFailures() {
        Player player = new Player("player-1", "First", "CH", 1);
        LeaderboardMetadata cached = new LeaderboardMetadata(1, "hash", "song", "mapper", 6, null);
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(cached));
        when(scoreRepository.getAllPlayerIds()).thenReturn(List.of(player.id()));
        when(scoreRepository.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of(
                new Score("song", "mapper", 6, 90, 1, 6, LocalDateTime.of(2026, 1, 1, 0, 0),
                        "hash", null, false)));
        when(apiAdapter.findRankedLeaderboard(1, Realm.DEFAULT))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), true))
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        verify(leaderboardRepository, never()).refreshScoreLeaderboards(anyList(), any());
    }

    @Test
    void refreshIgnoresUnreferencedCachedLeaderboardsFromEarlierUnrankedHistory() {
        Player player = new Player("player-1", "First", "CH", 1);
        LeaderboardMetadata unreferenced = new LeaderboardMetadata(2, "hash", "song", "mapper", 0, null);
        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.empty());
        when(apiAdapter.loadScores(player.id(), Realm.DEFAULT)).thenReturn(List.of());
        when(leaderboardRepository.getAllLeaderboardMetadata(Realm.DEFAULT)).thenReturn(List.of(unreferenced));

        var summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), true);

        assertThat(summary.leaderboardsChecked()).isZero();
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(), Realm.DEFAULT);
    }

    @Test
    void scoresOnlyUpdateSkipsFullHistoryScanAndLeaderboardRefresh() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        List<ScoreRecord> newScores = List.of();
        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(player.id(), latest, Realm.DEFAULT)).thenReturn(newScores);

        ScoreUpdateSummary summary = new ScoreService(scoreRepository, apiAdapter, leaderboardRepository)
                .updateAllScores(List.of(player), false);

        assertThat(summary.players()).containsExactly(new PlayerScoreUpdate(player.id(), "First", 0));
        assertThat(summary.leaderboardStarsRefreshed()).isFalse();
        assertThat(summary.leaderboardsChanged()).isZero();
        assertThat(summary.leaderboardsChecked()).isZero();
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, newScores, Realm.PPV3, List.of()), player.id());
        verify(apiAdapter).loadScores(player.id(), latest, Realm.PPV3);
        verify(leaderboardRepository, never()).refreshScoreLeaderboards(anyList(), any());
        verify(apiAdapter, never()).loadScores(anyString(), any(Realm.class));
    }

    @Test
    void fullUpdateDownloadsAndPersistsPpv3Metadata() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime date = LocalDateTime.of(2026, 11, 5, 12, 0);
        LeaderboardMetadata metadata = new LeaderboardMetadata(1, "hash", "song", "mapper", 8.5, null);
        ScoreRecord score = new ScoreRecord(new ScoreEvent(1, date, 1, 90, "hash", false), metadata);
        doReturn(List.of()).when(apiAdapter).loadScores(player.id(), Realm.DEFAULT);
        doReturn(List.of(score)).when(apiAdapter).loadScores(player.id(), Realm.PPV3);
        new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), true);
        verify(scoreRepository).addScores(Map.of(Realm.DEFAULT, List.of(), Realm.PPV3, List.of(score)), player.id());
        verify(leaderboardRepository).refreshScoreLeaderboards(List.of(metadata), Realm.PPV3);
    }

    @Test
    void scoresOnlyDoesNotSaveEitherRealmIfSecondRequestFails() {
        Player player = new Player("player-1", "First", "CH", 1);
        LocalDateTime latest = LocalDateTime.of(2026, 11, 5, 12, 0);
        when(scoreRepository.mostRecentScoreDate(player.id())).thenReturn(Optional.of(latest));
        when(apiAdapter.loadScores(player.id(), latest, Realm.DEFAULT)).thenReturn(List.of());
        when(apiAdapter.loadScores(player.id(), latest, Realm.PPV3))
                .thenThrow(new org.springframework.web.client.RestClientException("Unavailable"));

        assertThatThrownBy(() -> new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), false))
                .isInstanceOf(org.springframework.web.client.RestClientException.class);
        verify(scoreRepository, never()).addScores(anyMap(), anyString());
    }

    @Test
    void scoresOnlyStartsFromBeginningWhenPlayerHasNoSavedScores() {
        Player player = new Player("player-1", "First", "CH", 1);
        new ScoreService(scoreRepository, apiAdapter, leaderboardRepository).updateAllScores(List.of(player), false);
        verify(apiAdapter).loadScores(player.id(), LocalDateTime.MIN, Realm.DEFAULT);
        verify(apiAdapter).loadScores(player.id(), LocalDateTime.MIN, Realm.PPV3);
    }
}
