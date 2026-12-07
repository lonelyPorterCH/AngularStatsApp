package ch.lonelyporter.statsapp.integration.scoresaber;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
record MapsDto(List<Map> data, PlayerScoresDto.Metadata metadata) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Map(String hash, String songName, String levelAuthorName, List<Leaderboard> leaderboards) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Leaderboard(long id, int difficulty, String gameMode, PlayerScoresDto.Realm realm) {
    }
}
