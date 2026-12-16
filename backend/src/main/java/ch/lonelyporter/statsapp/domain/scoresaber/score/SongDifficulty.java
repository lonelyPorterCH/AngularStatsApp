package ch.lonelyporter.statsapp.domain.scoresaber.score;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.logging.log4j.util.Strings;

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
