package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.integration.scoresaber.MapsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.PlayerScoresDto;

public final class LeaderboardMapper {
    private LeaderboardMapper() {
    }

    public static LeaderboardMetadata map(MapsDto.Map map, MapsDto.Leaderboard leaderboard) {
        return new LeaderboardMetadata(
                leaderboard.id(),
                map.hash(),
                map.songName(),
                map.levelAuthorName(),
                leaderboard.realm().stars(),
                DifficultyMapper.map(leaderboard.difficulty(), leaderboard.gameMode())
        );
    }

    public static LeaderboardMetadata map(PlayerScoresDto.Leaderboard leaderboard) {
        var map = leaderboard.map();

        return new LeaderboardMetadata(
                leaderboard.id(),
                map.hash(),
                map.songName(),
                map.levelAuthorName(),
                leaderboard.realm().stars(),
                DifficultyMapper.map(leaderboard.difficulty().difficulty(), leaderboard.difficulty().gameMode())
        );
    }
}
