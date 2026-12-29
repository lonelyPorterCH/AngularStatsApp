package ch.lonelyporter.statsapp.integration.scoresaber.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.scores")
public record ScoresProperties(String storagePath) {
}
