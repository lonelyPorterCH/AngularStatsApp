package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.time.LocalDateTime;

public record TopScore(long leaderboardId, String songHash, LocalDateTime timeSet, double accuracy) {
}
