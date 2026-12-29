package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.MapsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;

import java.util.Objects;

final class ScoresaberResponseValidator {
    private ScoresaberResponseValidator() {
    }

    static void validateLeaderboard(PlayerScoresDto.Leaderboard leaderboard, long leaderboardId, Realm realm) {
        Objects.requireNonNull(leaderboard, "ScoreSaber returned an empty leaderboard response");
        if (leaderboard.id() != leaderboardId || leaderboard.realm() == null
                || leaderboard.realm().realmId() == null || leaderboard.realm().leaderboardStatus() == null
                || leaderboard.realm().leaderboardStatus().isBlank()) {
            throw new IllegalStateException("ScoreSaber returned incomplete or mismatched leaderboard data");
        }
        if (leaderboard.realm().realmId() != realm.getId()) {
            throw new IllegalStateException("ScoreSaber returned an unexpected realm for leaderboard " + leaderboardId);
        }
    }

    static void validateMaps(MapsDto response) {
        Objects.requireNonNull(response, "ScoreSaber returned an empty maps response");
        if (response.metadata() == null) {
            throw new IllegalStateException("ScoreSaber omitted maps pagination metadata");
        }
    }

    static void validateTopScores(PlayerScoresDto response) {
        Objects.requireNonNull(response, "ScoreSaber returned an empty top-scores response");
        if (response.data() == null) {
            throw new IllegalStateException("ScoreSaber omitted top-score data");
        }
        for (PlayerScoresDto.PlayerScore playerScore : response.data()) {
            if (playerScore == null || playerScore.score() == null || playerScore.score().createdAt() == null
                    || playerScore.leaderboard() == null || playerScore.leaderboard().map() == null
                    || playerScore.leaderboard().map().hash() == null
                    || playerScore.leaderboard().map().hash().isBlank()) {
                throw new IllegalStateException("ScoreSaber returned incomplete top-score data");
            }
        }
    }

    static void validateScorePage(PlayerScoresDto response) {
        Objects.requireNonNull(response, "ScoreSaber returned an empty response body");
        if (response.data() == null) {
            throw new IllegalStateException("ScoreSaber omitted score data");
        }
        if (response.metadata() == null) {
            throw new IllegalStateException("ScoreSaber omitted score pagination metadata");
        }
    }
}
