package ch.lonelyporter.statsapp.domain.scoresaber.score;

import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;

import java.util.List;

public record ScoreUpdateSummary(List<PlayerScoreUpdate> players, boolean leaderboardStarsRefreshed,
                                 int leaderboardsChanged, int leaderboardsChecked, int leaderboardsSkipped) {
}
