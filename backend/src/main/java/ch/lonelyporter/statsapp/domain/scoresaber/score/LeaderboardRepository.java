package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.util.List;

public interface LeaderboardRepository {
    void updateLeaderboard(List<LeaderboardMetadata> metadata, Realm realm);
}
