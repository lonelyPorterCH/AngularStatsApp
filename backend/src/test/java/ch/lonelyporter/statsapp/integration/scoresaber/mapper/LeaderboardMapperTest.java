package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.MapsDto;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LeaderboardMapperTest {
    @Test
    void map() {
        var maps = getMaps();

        assertThat(LeaderboardMapper.map(maps)).containsExactly(
                new LeaderboardMetadata(1, "HASH1", "Song 1", "Mapper 1", 7.5,
                        new SongDifficulty("Standard", SongDifficulty.Level.HARD)),
                new LeaderboardMetadata(2, "HASH1", "Song 1", "Mapper 1", 7.5,
                        new SongDifficulty("OneSaber", SongDifficulty.Level.EXPERT_PLUS)),
                new LeaderboardMetadata(3, "HASH2", "Song 2", "Mapper 2", 7.5,
                        new SongDifficulty("Standard", SongDifficulty.Level.EXPERT))
        );
    }

    private static MapsDto getMaps() {
        var realm = new PlayerScoresDto.Realm(1, "RANKED", 7.5);
        return new MapsDto(List.of(
                new MapsDto.Map("HASH1", "Song 1", "Mapper 1", List.of(
                        new MapsDto.Leaderboard(1, 5, "SoloStandard", realm),
                        new MapsDto.Leaderboard(2, 9, "SoloOneSaber", realm))),
                new MapsDto.Map("HASH2", "Song 2", "Mapper 2", List.of(
                        new MapsDto.Leaderboard(3, 7, "SoloStandard", realm))),
                new MapsDto.Map("HASH3", "Song 3", "Mapper 3", List.of())
        ), new PlayerScoresDto.Metadata(1, 3, 3, 1));
    }
}
