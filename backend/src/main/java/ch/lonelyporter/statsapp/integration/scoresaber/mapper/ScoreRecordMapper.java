package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.integration.scoresaber.PlayerScoresDto;

import java.time.ZoneOffset;
import java.util.List;

public final class ScoreRecordMapper {
    private ScoreRecordMapper() {
    }

    public static List<ScoreRecord> map(List<PlayerScoresDto.PlayerScore> playerScores) {
        return playerScores.stream()
                .filter(score -> "RANKED".equals(score.leaderboard().realm().leaderboardStatus()))
                .map(ScoreRecordMapper::map)
                .toList();
    }

    public static boolean mapNoFail(List<String> mods) {
        if (mods == null || mods.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("ScoreSaber omitted valid score modifiers");
        }
        return mods.contains("NF");
    }

    private static ScoreRecord map(PlayerScoresDto.PlayerScore playerScore) {
        var score = playerScore.score();
        var leaderboard = playerScore.leaderboard();
        var timeSet = score.createdAt().atOffset(ZoneOffset.UTC).toLocalDateTime();
        var metadata = LeaderboardMapper.map(leaderboard);
        var event = new ScoreEvent(leaderboard.id(), timeSet, score.createdAt().toEpochMilli(),
                PercentageMapper.toAccuracyPercentage(playerScore),
                metadata.songHash(),
                mapNoFail(score.mods()),
                score.fullCombo());
        return new ScoreRecord(event, metadata);
    }
}
