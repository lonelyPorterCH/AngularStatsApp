package ch.lonelyporter.statsapp.domain.scoresaber.score;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Realm {
    DEFAULT(1, "Default"),
    PPV3(2, "PPv3");

    private final int id;
    private final String fileName;
}
