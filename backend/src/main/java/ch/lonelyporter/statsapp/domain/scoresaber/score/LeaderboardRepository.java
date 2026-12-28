package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.util.List;

public interface LeaderboardRepository {
    List<LeaderboardMetadata> getAllLeaderboardMetadata(Realm realm);

    void updateLeaderboard(List<LeaderboardMetadata> metadata, Realm realm);

}
