package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;

import java.time.ZoneOffset;
import java.util.List;

/**
 * Maps ScoreSaber player-score responses to {@link TopScore} matching keys.
 * Each key contains the leaderboard ID, map hash, and score creation time converted
 * to UTC. The mapper preserves the response order and does not rank or filter scores;
 * the caller selects the player's top scores when requesting the response.
 */
public final class TopScoreMapper {

    private TopScoreMapper() {
    }

    /**
     * Maps each player score to the fields used to match it to a plotted score.
     * For example, a score on leaderboard {@code 42} for map hash {@code ABC}
     * retains those values and its UTC creation time.
     *
     * @param playerScores the ScoreSaber player-score response
     * @return one top-score matching key per input score, in response order
     */
    public static List<TopScore> map(PlayerScoresDto playerScores) {
        return playerScores.data().stream().map(TopScoreMapper::map).toList();
    }

    private static TopScore map(PlayerScoresDto.PlayerScore playerScore) {
        return new TopScore(playerScore.leaderboard().id(),
                playerScore.leaderboard().map().hash(),
                playerScore.score().createdAt().atOffset(ZoneOffset.UTC).toLocalDateTime());
    }
}
