package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreEvent;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreRecord;
import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerScoresDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreRecordMapperTest {
    @Test
    void map() {
        var score = new PlayerScoresDto.Score(1, 0.9, 900, Instant.EPOCH, List.of(), false);
        var map = new PlayerScoresDto.Map("hash", "Song", "Mapper");
        var leaderboard = new PlayerScoresDto.Leaderboard(2, map, 1000,
                new PlayerScoresDto.Realm(1, "UNRANKED", 0), new PlayerScoresDto.Difficulty(5, "SoloStandard"));
        var expected = new ScoreRecord(
                new ScoreEvent(2, LocalDateTime.of(1970, 1, 1, 0, 0), 0, 90.0, "hash", false, false),
                new LeaderboardMetadata(2, "hash", "Song", "Mapper", 0,
                        new SongDifficulty("Standard", SongDifficulty.Level.HARD)));

        List<ScoreRecord> actual = ScoreRecordMapper.map(List.of(new PlayerScoresDto.PlayerScore(score, leaderboard)));

        assertThat(actual).containsExactly(expected);
    }
}
