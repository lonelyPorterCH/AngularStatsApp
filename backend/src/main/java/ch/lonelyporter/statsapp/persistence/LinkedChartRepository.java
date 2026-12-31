package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.StorageProperties;
import ch.lonelyporter.statsapp.exception.StatisticStorageException;
import ch.lonelyporter.statsapp.domain.statistic.LinkedChart;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class LinkedChartRepository {
    private final StorageProperties storageProperties;
    private final ObjectMapper objectMapper;

    public record Charts(List<LinkedChart> charts) {}

    public List<LinkedChart> findByMaster(String masterId) {
        Path file = file(masterId);
        if (Files.notExists(file)) return List.of();
        try {
            return objectMapper.readValue(file.toFile(), Charts.class).charts();
        } catch (Exception e) {
            throw new StatisticStorageException("Failed to read linked charts for " + masterId, e);
        }
    }

    public void save(String masterId, List<LinkedChart> charts) {
        Path file = file(masterId);
        try {
            Files.createDirectories(file.getParent());
            AtomicFileWriter.replace(file, objectMapper.writeValueAsBytes(new Charts(charts)));
        } catch (IOException e) {
            throw new StatisticStorageException("Failed to save linked charts for " + masterId, e);
        }
    }

    public void delete(String masterId) {
        try {
            Files.deleteIfExists(file(masterId));
        } catch (IOException e) {
            throw new StatisticStorageException("Failed to delete linked charts for " + masterId, e);
        }
    }

    private Path file(String masterId) {
        if (masterId == null || !masterId.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,99}")) {
            throw new IllegalArgumentException("Invalid statistic ID");
        }
        return Path.of(storageProperties.getStoragePath()).resolve("linked-charts").resolve(masterId + ".json");
    }
}
