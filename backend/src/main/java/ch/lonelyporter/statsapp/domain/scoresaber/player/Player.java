package ch.lonelyporter.statsapp.domain.scoresaber.player;

import org.apache.logging.log4j.util.Strings;

public record Player(String id, String name, String country, Integer rank) {

    public Player {
        if (Strings.isBlank(id)) {
            throw new IllegalArgumentException("Player ID cannot be null or blank");
        }
        if (Strings.isBlank(name)) {
            name = id;
        }
    }
}
