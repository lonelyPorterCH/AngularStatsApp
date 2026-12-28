package ch.lonelyporter.statsapp.domain.scoresaber.score;

import java.util.List;

public interface LeaderboardRepository {
    List<LeaderboardMetadata> getAllLeaderboardMetadata(Realm realm);

    void updateLeaderboard(List<LeaderboardMetadata> metadata, Realm realm);

    // Used by the deprecated score-update path until it is removed.
    void addScoreLeaderboards(List<LeaderboardMetadata> metadata, Realm realm);

    void refreshScoreLeaderboards(List<LeaderboardMetadata> metadata, Realm realm);
}
