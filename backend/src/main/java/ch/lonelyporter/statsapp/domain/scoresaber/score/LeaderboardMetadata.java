package ch.lonelyporter.statsapp.domain.scoresaber.score;

public record LeaderboardMetadata(
        long leaderboardId,
        String songHash,
        String songName,
        String levelAuthorName,
        double stars,
        SongDifficulty difficulty
) {
}
