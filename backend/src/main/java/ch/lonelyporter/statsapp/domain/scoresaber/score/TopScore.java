package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.time.LocalDateTime;

/**
 * Identifies a play returned among a player's current top scores for a selected realm.
 * The player and realm are supplied by the request and are not stored in this record.
 * <p>
 * The plot uses the leaderboard ID, song hash, and play time to match a top score to
 * an existing score and highlight it. These fields are a matching key, not a
 * guaranteed globally unique score ID.
 *
 * @param leaderboardId the ScoreSaber leaderboard ID
 * @param songHash      the song map hash
 * @param timeSet       the play time in UTC, without an offset
 */
public record TopScore(long leaderboardId, String songHash, LocalDateTime timeSet) {
}
