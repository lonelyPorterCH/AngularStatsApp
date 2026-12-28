package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.time.LocalDateTime;

public record ScoreEvent(
        long leaderboardId,
        LocalDateTime timeSet,
        long timeSetMillis,
        double accuracy,
        String songHash,
        Boolean noFail,
        Boolean fullCombo
) {
}
