package ch.lonelyporter.statsapp;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingConfigurationTest {
    private final LoggingSystem loggingSystem = LoggingSystem.get(getClass().getClassLoader());

    @TempDir
    Path logDirectory;

    @AfterEach
    void restoreLogging() {
        initialize("dev");
        loggingSystem.cleanUp();
    }

    @Test
    void defaultProfileWritesDailyFilesWithoutRemovingPreviousLogs() throws Exception {
        initialize();
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender("CONSOLE")).isNotNull();
        assertThat(root.getAppender("DAILY_FILE")).isInstanceOf(RollingFileAppender.class);
        RollingFileAppender<?> appender = (RollingFileAppender<?>) root.getAppender("DAILY_FILE");
        assertThat(appender.isStarted()).isTrue();
        assertThat(appender.getRollingPolicy()).isInstanceOf(TimeBasedRollingPolicy.class);
        TimeBasedRollingPolicy<?> policy = (TimeBasedRollingPolicy<?>) appender.getRollingPolicy();
        assertThat(policy.getMaxHistory()).isZero();

        root.info("first-day-message");
        policy.getTimeBasedFileNamingAndTriggeringPolicy().setCurrentTime(
                ZonedDateTime.now().plusDays(2).toInstant().toEpochMilli());
        root.info("later-day-message");

        try (var files = Files.list(logDirectory)) {
            var logs = files.sorted().toList();
            assertThat(logs).hasSize(2);
            LocalDate firstDate = dateFromLogFile(logs.get(0));
            LocalDate laterDate = dateFromLogFile(logs.get(1));
            assertThat(ChronoUnit.DAYS.between(firstDate, laterDate)).isEqualTo(2);
            assertThat(Files.readString(logs.get(0))).contains("first-day-message");
            assertThat(Files.readString(logs.get(1))).contains("later-day-message");
        }
    }

    @Test
    void otherNonDevProfilesWriteToFile() {
        initialize("other");
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender("CONSOLE")).isNotNull();
        assertThat(root.getAppender("DAILY_FILE")).isNotNull();
    }

    @Test
    void developmentLogsOnlyToConsole() throws Exception {
        initialize("dev");
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender("CONSOLE")).isNotNull();
        assertThat(root.getAppender("DAILY_FILE")).isNull();
        try (var files = Files.list(logDirectory)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void developmentWithAnotherProfileLogsOnlyToConsole() {
        initialize("dev", "other");
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender("CONSOLE")).isNotNull();
        assertThat(root.getAppender("DAILY_FILE")).isNull();
    }

    private void initialize(String... profiles) {
        var environment = new StandardEnvironment();
        if (profiles.length > 0) {
            environment.setActiveProfiles(profiles);
        }
        environment.getPropertySources().addFirst(
                new MapPropertySource("test", Map.of("app.logging.path", logDirectory.toString())));
        loggingSystem.cleanUp();
        loggingSystem.beforeInitialize();
        loggingSystem.initialize(new LoggingInitializationContext(environment), null, null);
    }

    private LocalDate dateFromLogFile(Path path) {
        String fileName = path.getFileName().toString();
        assertThat(fileName).matches("statsapp\\.\\d{4}-\\d{2}-\\d{2}\\.log");
        return LocalDate.parse(fileName.substring("statsapp.".length(), fileName.length() - ".log".length()));
    }
}
