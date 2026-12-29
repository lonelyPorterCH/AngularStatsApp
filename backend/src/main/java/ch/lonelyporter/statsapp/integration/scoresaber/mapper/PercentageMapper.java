package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;

final class PercentageMapper {
    private PercentageMapper() {
    }

    /**
     * Converts reported accuracy to a percentage, or derives it from the scores when absent.
     */
    static double toAccuracyPercentage(PlayerScoresDto.PlayerScore playerScore) {
        Double reportedAccuracy = playerScore.score().accuracy();
        // If accuracy is not given, calculate from scores
        if (reportedAccuracy == null) {
            double percentage = (double) playerScore.score().modifiedScore() / playerScore.leaderboard().maxScore() * 100;
            if (!Double.isFinite(percentage)) {
                throw new IllegalArgumentException("Calculated accuracy is not finite");
            }
            return percentage;
        }
        if (!Double.isFinite(reportedAccuracy)) {
            throw new IllegalStateException("ScoreSaber returned non-finite accuracy");
        }
        return reportedAccuracy <= 1 ? reportedAccuracy * 100 : reportedAccuracy;
    }
}
