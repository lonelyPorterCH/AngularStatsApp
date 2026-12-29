package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;

import java.time.ZoneOffset;
import java.util.List;

/**
 * Maps ScoreSaber player scores to {@link ScoreRecord} instances, combining each play
 * with its leaderboard metadata.
 * <p>
 * The score's creation time becomes a UTC timestamp and epoch milliseconds. Accuracy
 * is converted to a percentage, or calculated from the modified and maximum scores
 * when not reported. The {@code NF} modifier marks a score as no-fail; a missing
 * modifiers list is treated as not containing {@code NF}.
 * <p>
 * Leaderboard details are converted by {@link LeaderboardMapper}. This mapper does
 * not filter scores by leaderboard status.
 */
public final class ScoreRecordMapper {
    private ScoreRecordMapper() {
    }

    /**
     * Maps each player score to a score event and its leaderboard metadata.
     * For example, an accuracy of {@code 0.9} becomes {@code 90.0} percent, and
     * a modifiers list containing {@code NF} sets the event's no-fail flag.
     *
     * @param playerScores the ScoreSaber player scores to convert
     * @return one score record per input score, in input order
     * @throws IllegalArgumentException if calculated accuracy is not finite or difficulty data cannot be mapped
     * @throws IllegalStateException    if reported accuracy is not finite
     */
    public static List<ScoreRecord> map(List<PlayerScoresDto.PlayerScore> playerScores) {
        return playerScores.stream()
                .map(ScoreRecordMapper::map)
                .toList();
    }

    private static ScoreRecord map(PlayerScoresDto.PlayerScore playerScore) {
        var score = playerScore.score();
        var leaderboard = playerScore.leaderboard();
        var timeSet = score.createdAt().atOffset(ZoneOffset.UTC).toLocalDateTime();
        var metadata = LeaderboardMapper.map(leaderboard);
        var event = new ScoreEvent(leaderboard.id(), timeSet, score.createdAt().toEpochMilli(),
                PercentageMapper.toAccuracyPercentage(playerScore),
                metadata.songHash(),
                score.mods() != null && score.mods().contains("NF"),
                score.fullCombo());
        return new ScoreRecord(event, metadata);
    }

}
