package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ScoreRepository {
    List<Score> loadScores(String playerId, Realm realm);

    List<ScoreEvent> addScores(List<ScoreEvent> scoreEvents, String playerId);

    int addScores(Map<Realm, List<ScoreRecord>> scoresByRealm, String playerId);

    Optional<LocalDateTime> mostRecentScoreDate(String playerId);

    List<String> getAllPlayerIds();
}
