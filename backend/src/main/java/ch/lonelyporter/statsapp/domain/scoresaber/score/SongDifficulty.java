package ch.lonelyporter.statsapp.domain.scoresaber.score;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.logging.log4j.util.Strings;

/**
 * Identifies a specific Beat Saber beatmap variant.
 * <p>
 * The {@code characteristic} identifies the map mode, such as {@code Standard}, {@code OneSaber},
 * or {@code 90Degree}. The {@code name} identifies the difficulty level, such as {@code Expert}
 * or {@code ExpertPlus}. Together, they distinguish a complete difficulty, for example
 * {@code Standard / Expert}.
 * <p>
 * The characteristic is used by the UI and Beat Saber playlist generation to display and export
 * beatmaps without confusing map modes, while the name identifies the selected difficulty level.
 *
 * @param characteristic the Beat Saber map characteristic
 * @param name           the Beat Saber difficulty level
 */
public record SongDifficulty(String characteristic, Level name) {

    public SongDifficulty {
        if (Strings.isBlank(characteristic) || name == null) {
            throw new IllegalArgumentException("A characteristic and a valid Beat Saber difficulty name are required");
        }
    }

    public enum Level {
        @JsonProperty("Easy") EASY,
        @JsonProperty("Normal") NORMAL,
        @JsonProperty("Hard") HARD,
        @JsonProperty("Expert") EXPERT,
        @JsonProperty("ExpertPlus") EXPERT_PLUS
    }
}
