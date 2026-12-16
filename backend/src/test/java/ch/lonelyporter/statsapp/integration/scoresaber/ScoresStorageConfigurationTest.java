package ch.lonelyporter.statsapp.integration.scoresaber;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ScoresStorageConfigurationTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void defaultProfileUsesNasStoragePath() {
        contextRunner.run(context ->
                assertThat(context.getEnvironment().getProperty("app.scores.storage-path"))
                        .isEqualTo("/data/scores"));
    }

    @Test
    void devProfileUsesLocalStoragePath() {
        contextRunner.withPropertyValues("spring.profiles.active=dev").run(context ->
                assertThat(context.getEnvironment().getProperty("app.scores.storage-path"))
                        .isEqualTo(System.getProperty("user.home") + "/Documents/rankedScores"));
    }
}
