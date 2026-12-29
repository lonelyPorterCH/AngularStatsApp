package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.MapsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;

import java.util.List;

/**
 * Maps ScoreSaber leaderboard response data to {@link LeaderboardMetadata}.
 * <p>
 * A maps response nests multiple leaderboards inside each map, with difficulty and game mode
 * directly on each leaderboard. A player-score leaderboard instead contains its map and a
 * nested difficulty object. Both representations produce the same metadata structure.
 * Difficulty values and game modes are converted by {@link DifficultyMapper}.
 */
public final class LeaderboardMapper {
    private LeaderboardMapper() {
    }

    /**
     * Maps every leaderboard in a maps response, combining it with its parent map's metadata.
     * For example, a map with {@code Standard / Hard} and {@code OneSaber / ExpertPlus}
     * leaderboards produces two entries with the same song hash and different difficulties.
     *
     * @param maps the maps response to convert
     * @return one metadata entry per leaderboard, in response order
     * @throws IllegalArgumentException if a difficulty or game mode cannot be mapped
     */
    public static List<LeaderboardMetadata> map(MapsDto maps) {
        return maps.data().stream()
                .flatMap(map -> map.leaderboards().stream()
                        .map(leaderboard -> new LeaderboardMetadata(
                                leaderboard.id(),
                                map.hash(),
                                map.songName(),
                                map.levelAuthorName(),
                                leaderboard.realm().stars(),
                                DifficultyMapper.map(leaderboard.difficulty(), leaderboard.gameMode())
                        )))
                .toList();
    }

    /**
     * Maps a leaderboard from a player-score or individual leaderboard response.
     *
     * @param leaderboard the leaderboard containing map and difficulty data
     * @return the corresponding leaderboard metadata
     * @throws IllegalArgumentException if the difficulty or game mode cannot be mapped
     */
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
