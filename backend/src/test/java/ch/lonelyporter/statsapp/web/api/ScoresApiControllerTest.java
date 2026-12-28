package ch.lonelyporter.statsapp.web.api;

import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreUpdateSummary;
import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;
import ch.lonelyporter.statsapp.service.PlayerService;
import ch.lonelyporter.statsapp.service.ScoreService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ScoresApiControllerTest {
    @Test
    void fullUpdateUsesNewMethodAndRefreshesPlayerProfiles() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        PlayerService players = mock(PlayerService.class);
        var tracked = List.of(new Player("123", "Player", "CH", 1));
        var summary = new ScoreUpdateSummary(List.of(new PlayerScoreUpdate("123", "Player", 2)), true, 1, 3, 0);
        when(players.getAllPlayers()).thenReturn(tracked);
        when(scores.updateAllScores(tracked)).thenReturn(summary);
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, players)).build();

        mvc.perform(post("/api/scores/players/scores/update"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players[0].playerId").value("123"))
                .andExpect(jsonPath("$.players[0].scoresAdded").value(2))
                .andExpect(jsonPath("$.leaderboardStarsRefreshed").value(true))
                .andExpect(jsonPath("$.leaderboardsChanged").value(1));
        var order = inOrder(players, scores);
        order.verify(players).getAllPlayers();
        order.verify(scores).updateAllScores(tracked);
        order.verify(players).updatePlayers();
    }

    @Test
    void updateNewScoresReturnsCountsWithoutUpdatingPlayerProfiles() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        PlayerService players = mock(PlayerService.class);
        when(scores.updateNewScores()).thenReturn(Map.of("123", 3, "456", 0));
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, players)).build();

        mvc.perform(post("/api/scores/players/scores/update-new"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['123']").value(3))
                .andExpect(jsonPath("$['456']").value(0));
        verify(scores).updateNewScores();
        verifyNoInteractions(players);
    }

    @Test
    void unplayedEndpointReturnsPlaylistMetadata() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        when(scores.getUnplayedScoresBetweenStars(7, 7.5, "123", Realm.DEFAULT)).thenReturn(List.of(
                new LeaderboardMetadata(7, "hash", "Song", "Mapper", 7.4,
                        new SongDifficulty("Standard", SongDifficulty.Level.EXPERT))));
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, mock(PlayerService.class))).build();
        mvc.perform(get("/api/scores/players/123/scores/unplayed").param("minStars", "7").param("maxStars", "7.5"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$[0].leaderboardId").value(7))
                .andExpect(jsonPath("$[0].difficulty.name").value("Expert"));
    }

    @Test
    void topScoresResponseDisablesCachingAndExposesOnlyLivePlayIdentity() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        when(scores.getTopScores("123", Realm.DEFAULT)).thenReturn(List.of(
                new TopScore(7, "hash", LocalDateTime.of(2026, 1, 1, 12, 0))));
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, mock(PlayerService.class))).build();

        mvc.perform(get("/api/scores/players/123/scores/top"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$[0].leaderboardId").value(7))
                .andExpect(jsonPath("$[0].timeSet").value("2026-01-01T12:00:00"))
                .andExpect(jsonPath("$[0].accuracy").doesNotExist())
                .andExpect(jsonPath("$[0].pp").doesNotExist());
        verify(scores).getTopScores("123", Realm.DEFAULT);
    }

    @Test
    void rejectsInvalidPlayerIdsBeforeCallingServices() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        PlayerService players = mock(PlayerService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, players)).build();

        mvc.perform(get("/api/scores/players/not-a-number/scores/top"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/scores/players/123456789012345678901"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(scores, players);
    }

    @Test
    void rejectsInvalidStarRangesBeforeCallingService() throws Exception {
        ScoreService scores = mock(ScoreService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new ScoresApiController(scores, mock(PlayerService.class))).build();

        mvc.perform(get("/api/scores/players/123/scores/unplayed")
                        .param("minStars", "8")
                        .param("maxStars", "7"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(scores);
    }
}
