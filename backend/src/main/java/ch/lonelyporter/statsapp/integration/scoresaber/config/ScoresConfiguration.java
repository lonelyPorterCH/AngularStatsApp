package ch.lonelyporter.statsapp.integration.scoresaber.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(ScoresProperties.class)
public class ScoresConfiguration {

    @Bean
    public RestClient scoresaberRestClient(RestClient.Builder builder,
                                           @Value("${scoresaber.base-url}") String baseUrl) {
        return builder.baseUrl(baseUrl).build();
    }
}
