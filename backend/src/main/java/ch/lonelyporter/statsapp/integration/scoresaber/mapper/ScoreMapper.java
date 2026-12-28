package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.*;
import ch.lonelyporter.statsapp.integration.scoresaber.PlayerScoresDto;

import java.time.ZoneOffset;
import java.util.List;

public final class ScoreMapper {
    private ScoreMapper() {
    }

    public static List<ScoreRecord> map(List<PlayerScoresDto.PlayerScore> playerScores) {
        return playerScores.stream()
                .filter(score -> "RANKED".equals(score.leaderboard().realm().leaderboardStatus()))
                .map(ScoreMapper::map)
                .toList();
    }

    public static List<TopScore> mapTopScores(List<PlayerScoresDto.PlayerScore> playerScores) {
        return playerScores.stream().map(ScoreMapper::mapTopScore).toList();
    }

    private static TopScore mapTopScore(PlayerScoresDto.PlayerScore playerScore) {
        if (playerScore == null || playerScore.score() == null || playerScore.score().createdAt() == null
                || playerScore.leaderboard() == null || playerScore.leaderboard().map() == null
                || playerScore.leaderboard().map().hash() == null) {
            throw new IllegalStateException("ScoreSaber returned incomplete top-score data");
        }
        return new TopScore(playerScore.leaderboard().id(),
                playerScore.leaderboard().map().hash(),
                playerScore.score().createdAt().atOffset(ZoneOffset.UTC).toLocalDateTime());
    }

    public static LeaderboardMetadata mapLeaderboard(PlayerScoresDto.Leaderboard leaderboard) {
        var map = leaderboard.map();
        return new LeaderboardMetadata(leaderboard.id(), map.hash(), map.songName(),
                map.levelAuthorName(), leaderboard.realm().stars(), mapDifficulty(leaderboard.difficulty()));
    }

    public static SongDifficulty mapDifficulty(PlayerScoresDto.Difficulty difficulty) {
        // ScoreSaber game modes must have a characteristic after the "Solo" prefix, e.g. "SoloStandard".
        if (difficulty == null || difficulty.gameMode() == null
                || !difficulty.gameMode().startsWith("Solo") || difficulty.gameMode().length() == 4) {
            throw new IllegalArgumentException("ScoreSaber omitted a supported song characteristic");
        }
        SongDifficulty.Level name = switch (difficulty.difficulty()) {
            case 1 -> SongDifficulty.Level.EASY;
            case 3 -> SongDifficulty.Level.NORMAL;
            case 5 -> SongDifficulty.Level.HARD;
            case 7 -> SongDifficulty.Level.EXPERT;
            case 9 -> SongDifficulty.Level.EXPERT_PLUS;
            default -> throw new IllegalArgumentException("Unknown ScoreSaber difficulty: " + difficulty.difficulty());
        };
        return new SongDifficulty(difficulty.gameMode().substring(4), name);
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
        var metadata = mapLeaderboard(leaderboard);
        var event = new ScoreEvent(leaderboard.id(), timeSet, score.createdAt().toEpochMilli(),
                PercentageMapper.toAccuracyPercentage(playerScore),
                metadata.songHash(),
                mapNoFail(score.mods()),
                score.fullCombo());
        return new ScoreRecord(event, metadata);
    }
}
