package ch.lonelyporter.statsapp.web.api;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.domain.scoresaber.score.LeaderboardMetadata;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Score;
import ch.lonelyporter.statsapp.domain.scoresaber.score.Realm;
import ch.lonelyporter.statsapp.domain.scoresaber.score.ScoreUpdateSummary;
import ch.lonelyporter.statsapp.domain.scoresaber.score.TopScore;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import ch.lonelyporter.statsapp.service.PlayerService;
import ch.lonelyporter.statsapp.service.ScoreService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/scores")
public class ScoresApiController {
    private final ScoreService scoreService;
    private final PlayerService playerService;

    public ScoresApiController(ScoreService scoreService, PlayerService playerService) {
        this.scoreService = scoreService;
        this.playerService = playerService;
    }

    @GetMapping("/players")
    public List<String> getPlayerIds() {
        return playerService.getAllPlayerIds();
    }

    @GetMapping("/players/details")
    public List<Player> getPlayers() {
        return playerService.getAllPlayers();
    }

    @GetMapping("/players/{playerId}")
    public Player getPlayer(@PathVariable String playerId) {
        validatePlayerId(playerId);
        return playerService.getPlayer(playerId);
    }

    @PostMapping("/players/{playerId}")
    public Player addPlayer(@PathVariable String playerId) {
        validatePlayerId(playerId);
        return playerService.addPlayer(playerId);
    }

    @GetMapping("/players/{playerId}/scores")
    public List<Score> getScores(@PathVariable String playerId, @RequestParam(defaultValue = "DEFAULT") Realm realm) {
        validatePlayerId(playerId);
        return scoreService.getScores(playerId, realm);
    }

    @GetMapping("/players/{playerId}/scores/compare/{otherPlayerId}")
    public Map<String, List<Score>> compareScores(@PathVariable String playerId,
                                                  @PathVariable String otherPlayerId,
                                                  @RequestParam(defaultValue = "DEFAULT") Realm realm) {
        validatePlayerId(playerId);
        validatePlayerId(otherPlayerId);
        return scoreService.compare(playerId, otherPlayerId, realm);
    }

    @GetMapping("/players/{playerId}/scores/top")
    public ResponseEntity<List<TopScore>> getTopScores(@PathVariable String playerId, @RequestParam(defaultValue = "DEFAULT") Realm realm) {
        validatePlayerId(playerId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(scoreService.getTopScores(playerId, realm));
    }

    @GetMapping("/players/{playerId}/scores/unplayed")
    public ResponseEntity<List<LeaderboardMetadata>> getUnplayedScores(@PathVariable String playerId,
                                                                       @RequestParam double minStars, @RequestParam double maxStars,
                                                                       @RequestParam(defaultValue = "DEFAULT") Realm realm) {
        validatePlayerId(playerId);
        if (!Double.isFinite(minStars) || !Double.isFinite(maxStars) || minStars < 0 || maxStars < minStars) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid star range");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(scoreService.getUnplayedScoresBetweenStars(minStars, maxStars, playerId, realm));
    }

    @PostMapping("/players/scores/update")
    public ScoreUpdateSummary updateAllScores(@RequestBody ScoreUpdateRequest request) {
        ScoreUpdateSummary result = scoreService.updateAllScores(
                playerService.getAllPlayers(), request.refreshLeaderboardStars());
        playerService.updatePlayers();
        return result;
    }

    private static void validatePlayerId(String playerId) {
        if (playerId == null || !playerId.matches("\\d{1,20}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A numeric ScoreSaber player ID is required");
        }
    }
}
