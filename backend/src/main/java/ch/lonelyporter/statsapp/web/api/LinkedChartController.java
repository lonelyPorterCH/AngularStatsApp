package ch.lonelyporter.statsapp.web.api;

import ch.lonelyporter.statsapp.service.LinkedChartService;
import ch.lonelyporter.statsapp.domain.statistic.LinkedChart;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/stats")
public class LinkedChartController {
    private final LinkedChartService service;

    @GetMapping("/linked-charts/all")
    public List<LinkedChart> activeCharts() {
        return service.activeCharts();
    }

    @GetMapping("/linked-charts/all-archived")
    public List<LinkedChart> archivedCharts() {
        return service.archivedCharts();
    }

    @GetMapping("/{masterId}/linked-charts")
    public List<LinkedChart> charts(@PathVariable String masterId) {
        return service.charts(masterId);
    }

    @PostMapping("/{masterId}/linked-charts")
    public LinkedChart create(@PathVariable String masterId, @RequestBody LinkedChart chart) {
        return service.create(masterId, chart);
    }

    @PutMapping("/{masterId}/linked-charts/{id}")
    public LinkedChart update(@PathVariable String masterId, @PathVariable String id, @RequestBody LinkedChart chart) {
        return service.update(masterId, id, chart);
    }

    @DeleteMapping("/{masterId}/linked-charts/{id}")
    public void delete(@PathVariable String masterId, @PathVariable String id) {
        service.delete(masterId, id);
    }
}
