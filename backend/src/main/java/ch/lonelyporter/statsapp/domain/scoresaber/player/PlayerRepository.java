package ch.lonelyporter.statsapp.domain.scoresaber.player;

import java.util.Optional;

public interface PlayerRepository {
    Optional<Player> getPlayer(String playerId);

    void savePlayer(Player player);
}
