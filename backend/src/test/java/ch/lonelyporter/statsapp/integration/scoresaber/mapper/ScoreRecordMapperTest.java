package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.integration.scoresaber.PlayerScoresDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreRecordMapperTest {
    @Test
    void mapsScoresRegardlessOfLeaderboardStatus() {
        var score = new PlayerScoresDto.Score(1, 0.9, 900, Instant.EPOCH, List.of(), false);
        var map = new PlayerScoresDto.Map("hash", "Song", "Mapper");
        var leaderboard = new PlayerScoresDto.Leaderboard(2, map, 1000,
                new PlayerScoresDto.Realm(1, "UNRANKED", 0), new PlayerScoresDto.Difficulty(5, "SoloStandard"));

        assertThat(ScoreRecordMapper.map(List.of(new PlayerScoresDto.PlayerScore(score, leaderboard))))
                .singleElement()
                .satisfies(record -> assertThat(record.leaderboard().leaderboardId()).isEqualTo(2));
    }
}
