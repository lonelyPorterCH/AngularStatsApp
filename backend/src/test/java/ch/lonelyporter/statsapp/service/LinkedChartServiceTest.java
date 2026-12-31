package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.StorageProperties;
import ch.lonelyporter.statsapp.exception.InvalidDataPointException;
import ch.lonelyporter.statsapp.persistence.LayoutRepository;
import ch.lonelyporter.statsapp.persistence.LinkedChartRepository;
import ch.lonelyporter.statsapp.persistence.StatisticRepository;
import ch.lonelyporter.statsapp.service.validation.DashboardLayoutValidator;
import ch.lonelyporter.statsapp.service.validation.StatisticValidator;
import ch.lonelyporter.statsapp.domain.dashboard.DashboardLayout;
import ch.lonelyporter.statsapp.domain.statistic.LinkedChart;
import ch.lonelyporter.statsapp.domain.statistic.Statistic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LinkedChartServiceTest {
    @TempDir Path directory;
    private StatisticRepository statistics;
    private LinkedChartRepository repository;
    private LinkedChartService linked;
    private StatisticService masters;
    private LayoutService layout;

    @BeforeEach
    void setUp() {
        var properties = new StorageProperties();
        properties.setStoragePath(directory.toString());
        var mapper = new ObjectMapper();
        var validator = new StatisticValidator();
        statistics = new StatisticRepository(properties, mapper);
        repository = new LinkedChartRepository(properties, mapper);
        layout = new LayoutService(new LayoutRepository(properties, mapper), new DashboardLayoutValidator());
        linked = new LinkedChartService(repository, statistics, validator, layout);
        masters = new StatisticService(statistics, layout, validator, linked);
        var master = new Statistic();
        master.setId("weather");
        master.setTitle("Weather");
        statistics.create(master);
    }

    @Test
    void persistsOnlyDefinitionsAndFollowsMasterLifecycle() {
        var chart = linked.create("weather", new LinkedChart(null, null, "Winter", "pie", "2025-12-01", "2026-02-28"));
        assertThat(chart.id()).startsWith("linked:");
        assertThat(linked.activeCharts()).containsExactly(chart);
        assertThat(statistics.findById("weather").getDatasets()).isEmpty();
        layout.save(new DashboardLayout(List.of(new DashboardLayout.Chart(chart.id(), 0, 0, 6, 4)), List.of()));

        masters.toggleArchive("weather");
        assertThat(linked.activeCharts()).isEmpty();
        assertThat(linked.archivedCharts()).containsExactly(chart);
        assertThat(linked.charts("weather")).containsExactly(chart);
        assertThat(layout.load().charts()).isEmpty();
        masters.toggleArchive("weather");
        assertThat(linked.activeCharts()).containsExactly(chart);
        masters.deleteStatisticById("weather");
        assertThat(repository.findByMaster("weather")).isEmpty();
    }

    @Test
    void validatesRangesAndUpdatesOrDeletesIndependently() {
        assertThatThrownBy(() -> linked.create("weather",
                new LinkedChart(null, null, "Winter", "pie", "2026-03-01", "2026-02-28")))
                .isInstanceOf(InvalidDataPointException.class);
        var chart = linked.create("weather", new LinkedChart(null, null, "Winter", "pie", null, null));
        var updated = linked.update("weather", chart.id(),
                new LinkedChart(null, null, "Year", "line", "2026-01-01", null));
        assertThat(linked.charts("weather")).containsExactly(updated);
        assertThatThrownBy(() -> masters.renameAxes("weather", null, null, "linear", null))
                .isInstanceOf(InvalidDataPointException.class);
        linked.delete("weather", chart.id());
        assertThat(linked.charts("weather")).isEmpty();
        assertThat(statistics.findById("weather")).isNotNull();
    }

    @Test
    void validatesNumericRangesNumerically() {
        masters.renameAxes("weather", null, null, "linear", null);
        var chart = linked.create("weather", new LinkedChart(null, null, "Numeric", "bar", "2", "10"));
        assertThat(chart.from()).isEqualTo("2");
        assertThatThrownBy(() -> linked.create("weather",
                new LinkedChart(null, null, "Bad", "pie", "10", "2")))
                .isInstanceOf(InvalidDataPointException.class);
    }
}
