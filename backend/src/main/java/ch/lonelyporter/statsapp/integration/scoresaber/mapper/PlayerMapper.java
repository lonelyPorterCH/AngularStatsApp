package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.player.Player;
import ch.lonelyporter.statsapp.integration.scoresaber.dto.PlayerDetailsDto;

import java.util.Objects;

public final class PlayerMapper {
    private PlayerMapper() {
    }

    public static Player map(PlayerDetailsDto dto) {
        Objects.requireNonNull(dto, "dto must not be null");
        return new Player(dto.id(), dto.name(), dto.country(), dto.stats() == null ? null : dto.stats().rank());
    }
}
