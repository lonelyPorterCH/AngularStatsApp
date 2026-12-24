package ch.lonelyporter.statsapp.web.api;

import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.service.PlayerService;
import ch.lonelyporter.statsapp.service.ScoreService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ScoresApiControllerTest {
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
