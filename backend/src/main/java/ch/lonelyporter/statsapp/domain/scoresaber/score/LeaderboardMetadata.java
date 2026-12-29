package ch.lonelyporter.statsapp.domain.scoresaber.score;

/**
 * Describes a ScoreSaber leaderboard for a particular song and beatmap difficulty.
 * The same song can have multiple leaderboards, for example for {@code Standard / Hard}
 * and {@code OneSaber / ExpertPlus}. The star rating is associated with the realm from
 * which the metadata was retrieved; the realm is managed separately.
 *
 * @param leaderboardId   the ScoreSaber leaderboard ID
 * @param songHash        the hash identifying the song map
 * @param songName        the song title
 * @param levelAuthorName the map creator's name
 * @param stars           the leaderboard's star rating in the selected realm
 * @param difficulty      the beatmap characteristic and difficulty level
 */
public record LeaderboardMetadata(
        long leaderboardId,
        String songHash,
        String songName,
        String levelAuthorName,
        double stars,
        SongDifficulty difficulty
) {
}
