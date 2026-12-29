package ch.lonelyporter.statsapp.integration.scoresaber.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MapsDto(List<Map> data, PlayerScoresDto.Metadata metadata) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Map(String hash, String songName, String levelAuthorName, List<Leaderboard> leaderboards) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Leaderboard(long id, int difficulty, String gameMode, PlayerScoresDto.Realm realm) {
    }
}
