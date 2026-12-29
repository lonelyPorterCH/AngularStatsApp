package ch.lonelyporter.statsapp.integration.scoresaber.mapper;

import ch.lonelyporter.statsapp.domain.scoresaber.score.SongDifficulty;

/**
 * Maps ScoreSaber difficulty data to a {@link SongDifficulty}.
 * <p>
 * ScoreSaber encodes the characteristic in a game mode prefixed with {@code Solo}, for example
 * {@code SoloStandard}, {@code SoloOneSaber}, {@code Solo90Degree}, or {@code SoloLawless}.
 * This mapper removes the {@code Solo} prefix and preserves the remaining characteristic.
 * Known numeric difficulty values are {@code 1} ({@code Easy}), {@code 3} ({@code Normal}),
 * {@code 5} ({@code Hard}), {@code 7} ({@code Expert}), and {@code 9} ({@code ExpertPlus}).
 */
public final class DifficultyMapper {
    private DifficultyMapper() {
    }

    /**
     * Maps a ScoreSaber numeric difficulty and game mode to a song difficulty.
     * <p>
     * For example, {@code map(5, "SoloStandard")} produces a {@code Standard / Hard}
     * {@link SongDifficulty}, while {@code map(9, "SoloOneSaber")} produces
     * {@code OneSaber / ExpertPlus}.
     *
     * @param difficulty the ScoreSaber numeric difficulty value
     * @param gameMode   the ScoreSaber game mode, including the {@code Solo} prefix
     * @return the mapped characteristic and difficulty level
     * @throws IllegalArgumentException if the game mode or numeric difficulty is unsupported
     */
    public static SongDifficulty map(int difficulty, String gameMode) {
        // ScoreSaber game modes must have a characteristic after the "Solo" prefix, e.g. "SoloStandard".
        if (gameMode == null || !gameMode.startsWith("Solo") || gameMode.length() == 4) {
            throw new IllegalArgumentException("ScoreSaber omitted a supported song characteristic");
        }
        SongDifficulty.Level name = switch (difficulty) {
            case 1 -> SongDifficulty.Level.EASY;
            case 3 -> SongDifficulty.Level.NORMAL;
            case 5 -> SongDifficulty.Level.HARD;
            case 7 -> SongDifficulty.Level.EXPERT;
            case 9 -> SongDifficulty.Level.EXPERT_PLUS;
            default -> throw new IllegalArgumentException("Unknown ScoreSaber difficulty: " + difficulty);
        };
        return new SongDifficulty(gameMode.substring(4), name);
    }
}
