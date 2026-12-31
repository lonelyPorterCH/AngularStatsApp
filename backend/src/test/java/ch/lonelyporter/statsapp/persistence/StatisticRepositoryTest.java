package ch.lonelyporter.statsapp.persistence;

import ch.lonelyporter.statsapp.StorageProperties;
import ch.lonelyporter.statsapp.domain.statistic.Statistic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StatisticRepositoryTest {

    @TempDir
    Path tempDir;

    private StatisticRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        StorageProperties props = new StorageProperties();
        props.setStoragePath(tempDir.toString());
        repository = new StatisticRepository(props, new ObjectMapper());
        Files.createDirectory(tempDir.resolve("active"));
    }

    private static Statistic createStatisticWithUnsortedDataset() {
        Statistic statistic = new Statistic();
        statistic.setId("test-chart");
        statistic.setTitle("My Chart");
        statistic.setReverse(false);
        statistic.setXAxisName("Date");
        statistic.setYAxisName("Price");
        statistic.setDatasets(new ArrayList<>(List.of(
                new Statistic.Dataset("Price", new ArrayList<>(List.of(
                        new Statistic.DataPoint("2024-02-01", "130"),
                        new Statistic.DataPoint("2024-01-01", "100"),
                        new Statistic.DataPoint("2024-01-15", "150")
                )))
        )));
        return statistic;
    }

    @Test
    void createDoesNotOverwriteActiveOrArchivedGraphs() {
        Statistic original = createStatisticWithUnsortedDataset();
        repository.create(original);
        Statistic replacement = createStatisticWithUnsortedDataset();
        replacement.setTitle("Replacement");

        assertThatThrownBy(() -> repository.create(replacement))
                .isInstanceOf(ch.lonelyporter.statsapp.exception.StatisticConflictException.class);
        assertThat(repository.findById(original.getId()).getTitle()).isEqualTo("My Chart");

        repository.toggleArchive(original.getId());
        assertThatThrownBy(() -> repository.create(replacement))
                .isInstanceOf(ch.lonelyporter.statsapp.exception.StatisticConflictException.class);
        assertThat(repository.findById(original.getId()).getTitle()).isEqualTo("My Chart");
    }

    @Test
    void createRejectsUnsafeAndReservedIds() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        for (String id : List.of("", "../escape", "a/b", "a\\b", "archived", "ARCHIVED", "layout", "LAYOUT", "new", "NEW", "import", "IMPORT",
            "CON", "prn", "aux", "nul", "com1", "lpt1", "a:b")) {
            statistic.setId(id);
            assertThatThrownBy(() -> repository.create(statistic))
                    .isInstanceOf(ch.lonelyporter.statsapp.exception.StatisticConflictException.class);
        }
        statistic.setId(null);
        assertThatThrownBy(() -> repository.create(statistic))
                .isInstanceOf(ch.lonelyporter.statsapp.exception.StatisticConflictException.class);
        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void savePreservesEditingForLegacyIdsReservedOnlyForCreation() {
        for (String id : List.of("new", "import")) {
            Statistic statistic = createStatisticWithUnsortedDataset();
            statistic.setId(id);
            repository.save(statistic);
            statistic.setTitle("Edited legacy graph");

            repository.save(statistic);

            assertThat(repository.findById(id).getTitle()).isEqualTo("Edited legacy graph");
        }
    }

    @Test
    void createThenSavePreservesOrdinaryEditingAndSortedPoints() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        repository.create(statistic);
        statistic.setTitle("Edited");
        repository.save(statistic);
        Statistic loaded = repository.findById(statistic.getId());
        assertThat(loaded.getTitle()).isEqualTo("Edited");
        assertThat(loaded.getDatasets().getFirst().getDataPoints().getFirst().getX()).isEqualTo("2024-01-01");
    }

    @Test
    void saveWritesJsonFile() {
        Statistic statistic = createStatisticWithUnsortedDataset();

        repository.save(statistic);

        Path expectedFile = tempDir.resolve("active").resolve("test-chart.json");
        assertThat(expectedFile).exists();
    }

    @Test
    void saveThenFindByIdReturnsEquivalentStatistic() {
        Statistic original = createStatisticWithUnsortedDataset();

        repository.save(original);
        Statistic loaded = repository.findById("test-chart");

        assertThat(loaded.getId()).isEqualTo("test-chart");
        assertThat(loaded.getXAxisName()).isEqualTo("Date");
        assertThat(loaded.getYAxisName()).isEqualTo("Price");
        assertThat(loaded.getDatasets()).hasSize(1);
        assertThat(loaded.getDatasets().getFirst().getDataPoints()).containsExactly(
                new Statistic.DataPoint("2024-01-01", "100"),
                new Statistic.DataPoint("2024-01-15", "150"),
                new Statistic.DataPoint("2024-02-01", "130"));
    }

    @Test
    void toggleArchiveMovesStatisticBetweenFolders() {
        Statistic statistic = createStatisticWithUnsortedDataset();

        repository.save(statistic);
        repository.toggleArchive("test-chart");

        assertThat(tempDir.resolve("active").resolve("test-chart.json")).doesNotExist();
        assertThat(tempDir.resolve("archived").resolve("test-chart.json")).exists();
        assertThat(repository.isArchived("test-chart")).isTrue();

        repository.toggleArchive("test-chart");

        assertThat(tempDir.resolve("active").resolve("test-chart.json")).exists();
        assertThat(tempDir.resolve("archived").resolve("test-chart.json")).doesNotExist();
        assertThat(repository.isArchived("test-chart")).isFalse();
    }

    @Test
    void findAllReturnsAllSavedStatistics() {
        Statistic s1 = new Statistic();
        s1.setId("chart-1");
        s1.setTitle("Chart 1");
        s1.setXAxisName("Date");
        s1.setYAxisName("Price");
        s1.setDatasets(new ArrayList<>(List.of(new Statistic.Dataset("Price", new ArrayList<>(List.of(new Statistic.DataPoint("2024-01-01", "100")))))));
        Statistic s2 = new Statistic();
        s2.setId("chart-2");
        s2.setTitle("Chart 2");
        s2.setXAxisName("Date");
        s2.setYAxisName("Volume");
        s2.setDatasets(new ArrayList<>(List.of(new Statistic.Dataset("Volume", new ArrayList<>(List.of(new Statistic.DataPoint("2024-01-01", "200")))))));
        repository.save(s1);
        repository.save(s2);

        List<Statistic> all = repository.findAll();

        assertThat(all).hasSize(2);
        assertThat(all).extracting(Statistic::getId)
                .containsExactlyInAnyOrder("chart-1", "chart-2");
    }

    @Test
    void findAllArchivedReturnsOnlyArchivedStatistics() {
        Statistic active = new Statistic();
        active.setId("chart-1");
        active.setTitle("Chart 1");
        active.setXAxisName("Date");
        active.setYAxisName("Price");
        active.setDatasets(new ArrayList<>(List.of(new Statistic.Dataset("Price", new ArrayList<>(List.of(new Statistic.DataPoint("2024-01-01", "100")))))));

        Statistic archived = new Statistic();
        archived.setId("chart-2");
        archived.setTitle("Chart 2");
        archived.setXAxisName("Date");
        archived.setYAxisName("Volume");
        archived.setDatasets(new ArrayList<>(List.of(new Statistic.Dataset("Volume", new ArrayList<>(List.of(new Statistic.DataPoint("2024-01-01", "200")))))));

        repository.save(active);
        repository.save(archived);
        repository.toggleArchive("chart-2");

        List<Statistic> archivedStats = repository.findAllArchived();

        assertThat(archivedStats).hasSize(1);
        assertThat(archivedStats.getFirst().getId()).isEqualTo("chart-2");
    }

    @Test
    void findAllOnEmptyFolderReturnsEmptyList() {
        List<Statistic> all = repository.findAll();

        assertThat(all).isEmpty();
    }

    @Test
    void saveSortsDataPointsByDateAscending() {
        Statistic statistic = createStatisticWithUnsortedDataset();

        repository.save(statistic);
        Statistic loaded = repository.findById("test-chart");

        assertThat(loaded.getDatasets().getFirst().getDataPoints()).containsExactly(
                new Statistic.DataPoint("2024-01-01", "100"),
                new Statistic.DataPoint("2024-01-15", "150"),
                new Statistic.DataPoint("2024-02-01", "130")
        );
    }

    @Test
    void findByIdWhenFilledMissingDefaultsToFalse() throws Exception {
        String json = """
                {
                  "id": "legacy-scale-chart",
                  "title": "Legacy Chart",
                  "reverse": false,
                  "xAxisName": "Date",
                  "yAxisName": "Price",
                  "datasets": [
                    {
                      "label": "Price",
                      "index": 0,
                      "dataPoints": [
                        {"x": "2024-01-01", "y": "100"}
                      ]
                    }
                  ]
                }
                """;
        Files.writeString(tempDir.resolve("active").resolve("legacy-chart.json"), json);

        Statistic loaded = repository.findById("legacy-chart");

        assertThat(loaded.getDatasets()).hasSize(1);
        assertThat(loaded.getDatasets().getFirst().isFilled()).isFalse();
    }

    @Test
    void findByIdWhenXAxisScaleMissingDefaultsToTime() throws Exception {
        String json = """
                {
                                    "id": "legacy-scale-chart",
                  "title": "Legacy Chart",
                                      "reverse": false,
                  "xAxisName": "Date",
                  "yAxisName": "Value",
                  "datasets": []
                }
                """;
        Files.writeString(tempDir.resolve("active").resolve("legacy-scale-chart.json"), json);

        Statistic loaded = repository.findById("legacy-scale-chart");

        assertThat(loaded.getXAxisScaleType()).isEqualTo("time");
        assertThat(loaded.getXAxisUnit()).isEmpty();
    }

    @Test
    void savePersistsXAxisUnit() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        statistic.setXAxisScaleType("linear");
        statistic.setXAxisUnit("km");

        repository.save(statistic);

        assertThat(repository.findById("test-chart").getXAxisUnit()).isEqualTo("km");
    }

    @Test
    void saveLinearChartSortsDataPointsNumerically() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        statistic.setXAxisScaleType("linear");
        statistic.getDatasets().getFirst().getDataPoints().clear();
        statistic.getDatasets().getFirst().getDataPoints().addAll(List.of(
                new Statistic.DataPoint("10", "1000"),
                new Statistic.DataPoint("2", "200"),
                new Statistic.DataPoint("0.5", "50")
        ));

        repository.save(statistic);

        assertThat(repository.findById("test-chart").getDatasets().getFirst().getDataPoints())
                .extracting(Statistic.DataPoint::getX)
                .containsExactly("0.5", "2", "10");
    }

    @Test
    void saveWhenIdIsReservedThrowsConflict() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        statistic.setId("archived");

        assertThatThrownBy(() -> repository.save(statistic))
                .isInstanceOf(ch.lonelyporter.statsapp.exception.StatisticConflictException.class);
    }

    @Test
    void missingOrNullChartTypeDefaultsToLine() throws Exception {
        for (String property : List.of("", ",\"chartType\":null")) {
            Files.writeString(tempDir.resolve("active").resolve("legacy.json"),
                    "{\"id\":\"legacy\",\"reverse\":false,\"datasets\":[]" + property + "}");
            assertThat(repository.findById("legacy").getChartType()).isEqualTo("line");
        }
    }

    @Test
    void barChartTypeSurvivesPersistenceAndArchiving() {
        Statistic statistic = createStatisticWithUnsortedDataset();
        statistic.setChartType("bar");
        repository.create(statistic);
        assertThat(repository.findById("test-chart").getChartType()).isEqualTo("bar");
        repository.toggleArchive("test-chart");
        assertThat(repository.findAllArchived().getFirst().getChartType()).isEqualTo("bar");
        repository.toggleArchive("test-chart");
        assertThat(repository.findById("test-chart").getChartType()).isEqualTo("bar");
    }
}
