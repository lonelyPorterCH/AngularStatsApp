package ch.lonelyporter.statsapp.domain.scoresaber.score;

import ch.lonelyporter.statsapp.domain.scoresaber.player.PlayerScoreUpdate;

import java.util.ArrayList;
import java.util.List;

public record ScoreUpdateSummary(List<PlayerScoreUpdate> players, boolean leaderboardStarsRefreshed,
                                 int leaderboardsChanged, int leaderboardsChecked, int leaderboardsSkipped) {
    public ScoreUpdateSummary withPlayerUpdate(PlayerScoreUpdate update) {
        List<PlayerScoreUpdate> updatedPlayers = new ArrayList<>(players);
        updatedPlayers.add(update);
        return new ScoreUpdateSummary(updatedPlayers, leaderboardStarsRefreshed,
                leaderboardsChanged, leaderboardsChecked, leaderboardsSkipped);
    }

    public ScoreUpdateSummary withCheckedLeaderboard(double previousStars, double currentStars) {
        int changed = Double.compare(previousStars, currentStars) != 0 ? 1 : 0;
        return new ScoreUpdateSummary(players, leaderboardStarsRefreshed,
                leaderboardsChanged + changed, leaderboardsChecked + 1, leaderboardsSkipped);
    }

    public ScoreUpdateSummary withSkippedLeaderboard() {
        return new ScoreUpdateSummary(players, leaderboardStarsRefreshed,
                leaderboardsChanged, leaderboardsChecked, leaderboardsSkipped + 1);
    }
}
