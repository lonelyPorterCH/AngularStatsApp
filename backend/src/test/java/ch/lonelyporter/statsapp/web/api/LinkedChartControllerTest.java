package ch.lonelyporter.statsapp.web.api;

import ch.lonelyporter.statsapp.StorageProperties;
import ch.lonelyporter.statsapp.persistence.LayoutRepository;
import ch.lonelyporter.statsapp.persistence.LinkedChartRepository;
import ch.lonelyporter.statsapp.persistence.StatisticRepository;
import ch.lonelyporter.statsapp.service.LayoutService;
import ch.lonelyporter.statsapp.service.LinkedChartService;
import ch.lonelyporter.statsapp.service.StatisticService;
import ch.lonelyporter.statsapp.service.validation.DashboardLayoutValidator;
import ch.lonelyporter.statsapp.service.validation.StatisticValidator;
import ch.lonelyporter.statsapp.web.handler.GlobalExceptionHandler;
import ch.lonelyporter.statsapp.domain.statistic.Statistic;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LinkedChartControllerTest {
    @TempDir Path directory;

    @Test
    void createsListsAndDeletesLinkedChartsThroughApi() throws Exception {
        var properties = new StorageProperties();
        properties.setStoragePath(directory.toString());
        var mapper = new ObjectMapper();
        var statistics = new StatisticRepository(properties, mapper);
        var validator = new StatisticValidator();
        var layout = new LayoutService(new LayoutRepository(properties, mapper), new DashboardLayoutValidator());
        var linked = new LinkedChartService(new LinkedChartRepository(properties, mapper), statistics, validator, layout);
        var masters = new StatisticService(statistics, layout, validator, linked);
        var master = new Statistic();
        master.setId("weather");
        master.setTitle("Weather");
        statistics.create(master);
        var mvc = MockMvcBuilders.standaloneSetup(new LinkedChartController(linked), new StatsApiController(masters))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(post("/api/stats/weather/linked-charts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Winter\",\"chartType\":\"pie\",\"from\":\"2025-12-01\",\"to\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.masterId").value("weather"));
        var chart = linked.charts("weather").getFirst();
        mvc.perform(get("/api/stats/linked-charts/all"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(chart.id()));
        mvc.perform(put("/api/stats/weather/linked-charts/{id}", chart.id()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Invalid\",\"chartType\":\"pie\",\"from\":\"2026-03-01\",\"to\":\"2026-02-01\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/stats/weather/linked-charts/{id}", chart.id()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/stats/weather")).andExpect(status().isOk());
        mvc.perform(get("/api/stats/weather/linked-charts")).andExpect(jsonPath("$").isEmpty());
    }
}
