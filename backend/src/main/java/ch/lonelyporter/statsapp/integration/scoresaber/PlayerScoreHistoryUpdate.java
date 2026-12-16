package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;

import java.util.List;

public record PlayerScoreHistoryUpdate(List<ScoreRecord> newScores, List<LeaderboardMetadata> leaderboards) {
}
