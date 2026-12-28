package ch.lonelyporter.statsapp;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingConfigurationTest {
    private static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");
    private final LoggingSystem loggingSystem = LoggingSystem.get(getClass().getClassLoader());
    private TimeZone originalTimeZone;

    @TempDir
    Path logDirectory;

    @BeforeEach
    void useUtcSystemTimeZone() {
        originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @AfterEach
    void restoreLogging() {
        TimeZone.setDefault(originalTimeZone);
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
                ZonedDateTime.now(ZURICH).plusDays(2).toInstant().toEpochMilli());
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
    void timestampsUseZurichTimeInWinterAndSummer() {
        initialize();
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        for (String appenderName : new String[]{"CONSOLE", "DAILY_FILE"}) {
            OutputStreamAppender<?> appender = (OutputStreamAppender<?>) root.getAppender(appenderName);
            PatternLayoutEncoder encoder = (PatternLayoutEncoder) appender.getEncoder();
            LoggingEvent event = new LoggingEvent(Logger.class.getName(), root, Level.INFO, "message", null, null);
            event.setTimeStamp(Instant.parse("2026-12-28T16:49:54.408Z").toEpochMilli());
            assertThat(encoder.getLayout().doLayout(event)).contains("2026-12-28T17:49:54.408+01:00");
            event.setTimeStamp(Instant.parse("2026-06-28T16:49:54.408Z").toEpochMilli());
            assertThat(encoder.getLayout().doLayout(event)).contains("2026-06-28T18:49:54.408+02:00");
        }
    }

    @Test
    void rollsOverAtZurichMidnightWhenSystemTimeZoneIsUtc() throws Exception {
        initialize();
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        RollingFileAppender<?> appender = (RollingFileAppender<?>) root.getAppender("DAILY_FILE");
        TimeBasedRollingPolicy<?> policy = (TimeBasedRollingPolicy<?>) appender.getRollingPolicy();
        ZonedDateTime now = ZonedDateTime.now(ZURICH);
        long midnight = now.toLocalDate().plusDays(1).atStartOfDay(ZURICH).toInstant().toEpochMilli();
        root.info("before-midnight");
        policy.getTimeBasedFileNamingAndTriggeringPolicy().setCurrentTime(midnight - 1);
        root.info("still-before-midnight");
        assertThat(dateFromLogFile(Path.of(policy.getActiveFileName()))).isEqualTo(now.toLocalDate());

        policy.getTimeBasedFileNamingAndTriggeringPolicy().setCurrentTime(midnight);
        root.info("after-midnight");
        assertThat(dateFromLogFile(Path.of(policy.getActiveFileName()))).isEqualTo(now.toLocalDate().plusDays(1));
        try (var files = Files.list(logDirectory)) {
            assertThat(files.count()).isEqualTo(2);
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
