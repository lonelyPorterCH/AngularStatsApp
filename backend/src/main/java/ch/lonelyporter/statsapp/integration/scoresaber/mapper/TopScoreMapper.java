package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import ch.lonelyporter.statsapp.integration.scoresaber.PlayerScoresDto;

import java.time.ZoneOffset;
import java.util.List;

public final class TopScoreMapper {

    private TopScoreMapper() {
    }

    public static List<TopScore> map(PlayerScoresDto playerScores) {
        return playerScores.data().stream().map(TopScoreMapper::map).toList();
    }

    private static TopScore map(PlayerScoresDto.PlayerScore playerScore) {
        return new TopScore(playerScore.leaderboard().id(),
                playerScore.leaderboard().map().hash(),
                playerScore.score().createdAt().atOffset(ZoneOffset.UTC).toLocalDateTime());
    }
}
