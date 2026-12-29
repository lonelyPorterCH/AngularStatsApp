package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DifficultyMapperTest {
    @ParameterizedTest
    @CsvSource({
            "1, SoloStandard, Standard, EASY",
            "3, SoloOneSaber, OneSaber, NORMAL",
            "5, SoloNoArrows, NoArrows, HARD",
            "7, Solo360Degree, 360Degree, EXPERT",
            "9, Solo90Degree, 90Degree, EXPERT_PLUS",
            "5, SoloLawless, Lawless, HARD",
            "7, SoloLegacy, Legacy, EXPERT",
            "9, SoloLightshow, Lightshow, EXPERT_PLUS"
    })
    void map(int difficulty, String gameMode, String characteristic, SongDifficulty.Level level) {
        SongDifficulty expected = new SongDifficulty(characteristic, level);

        SongDifficulty actual = DifficultyMapper.map(difficulty, gameMode);

        assertThat(actual).isEqualTo(expected);
    }
}
