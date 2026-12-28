package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ScoreRepository {
    List<Score> loadScores(String playerId, Realm realm);

    void addScores(List<ScoreEvent> scoreEvents, String playerId);

    int addScores(Map<Realm, List<ScoreRecord>> scoresByRealm, String playerId);

    void refreshLeaderboardMetadata(List<LeaderboardMetadata> leaderboards, Realm realm);

    List<LeaderboardMetadata> getAllLeaderboardMetadata(Realm realm);

    Optional<LocalDateTime> mostRecentScoreDate(String playerId);

    List<String> getAllPlayerIds();
}
