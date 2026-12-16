package ch.lonelyporter.statsapp.integration.scoresaber;

import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import ch.lonelyporter.statsapp.integration.scoresaber.mapper.ScoreMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoreMapperTest {
    @Test
    void mapsNoFailOnlyWhenExactNfModifierIsPresent() {
        var modifiersWithNull = Arrays.asList("NF", null);
        assertThat(ScoreMapper.mapNoFail(List.of("NF"))).isTrue();
        assertThat(ScoreMapper.mapNoFail(List.of("FS", "NF"))).isTrue();
        assertThat(ScoreMapper.mapNoFail(List.of())).isFalse();
        assertThat(ScoreMapper.mapNoFail(List.of("FS", "NFS"))).isFalse();
        //noinspection DataFlowIssue
        assertThatThrownBy(() -> ScoreMapper.mapNoFail(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScoreMapper.mapNoFail(modifiersWithNull))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mapsEveryDifficultyToPlaylistNamesAndStripsOnlyTheSoloPrefix() {
        int[] values = {1, 3, 5, 7, 9};
        SongDifficulty.Level[] names = {
                SongDifficulty.Level.EASY,
                SongDifficulty.Level.NORMAL,
                SongDifficulty.Level.HARD,
                SongDifficulty.Level.EXPERT,
                SongDifficulty.Level.EXPERT_PLUS
        };
        for (int index = 0; index < values.length; index++) {
            assertThat(ScoreMapper.mapDifficulty(new PlayerScoresDto.Difficulty(values[index], "SoloStandard")))
                    .isEqualTo(new SongDifficulty("Standard", names[index]));
        }
        assertThat(ScoreMapper.mapDifficulty(new PlayerScoresDto.Difficulty(9, "Solo90Degree")))
                .isEqualTo(new SongDifficulty("90Degree", SongDifficulty.Level.EXPERT_PLUS));
    }

    @Test
    void rejectsMissingOrUnknownDifficultyRatherThanGuessing() {
        var unknownDifficulty = new PlayerScoresDto.Difficulty(2, "SoloStandard");
        var unknownCharacteristic = new PlayerScoresDto.Difficulty(5, "Unknown");
        //noinspection DataFlowIssue
        assertThatThrownBy(() -> ScoreMapper.mapDifficulty(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScoreMapper.mapDifficulty(unknownDifficulty))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScoreMapper.mapDifficulty(unknownCharacteristic))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNonFiniteAccuracyInTopScoresAndScoreHistory() {
        var score = new PlayerScoresDto.Score(1, null, 0, java.time.Instant.EPOCH, List.of());
        var map = new PlayerScoresDto.Map("hash", "Song", "Mapper");
        var leaderboard = new PlayerScoresDto.Leaderboard(1, map, 0,
                new PlayerScoresDto.Realm("RANKED", 0), new PlayerScoresDto.Difficulty(5, "SoloStandard"));
        var playerScore = new PlayerScoresDto.PlayerScore(score, leaderboard);
        var playerScores = List.of(playerScore);

        assertThatThrownBy(() -> ScoreMapper.mapTopScore(playerScore))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("accuracy");
        assertThatThrownBy(() -> ScoreMapper.map(playerScores))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("accuracy");
    }
}
