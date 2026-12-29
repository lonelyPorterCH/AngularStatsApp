package ch.lonelyporter.statsapp.domain.scoresaber.score;

/**
 * Pairs a player's score event with metadata for the leaderboard on which it was set.
 * The event describes the play, including its timestamp and accuracy, while the
 * leaderboard describes the song, difficulty, and star rating in the selected realm.
 * The event's leaderboard ID and song hash correspond to the leaderboard metadata.
 * <p>
 * Score events and leaderboard metadata can be stored separately after processing.
 *
 * @param event       the player's score event
 * @param leaderboard metadata for the event's leaderboard
 */
public record ScoreRecord(ScoreEvent event, LeaderboardMetadata leaderboard) {
}
