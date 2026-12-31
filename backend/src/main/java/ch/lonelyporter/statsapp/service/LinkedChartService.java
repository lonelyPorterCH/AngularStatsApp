package ch.lonelyporter.statsapp.service;

import ch.lonelyporter.statsapp.exception.InvalidDataPointException;
import ch.lonelyporter.statsapp.exception.StatisticConflictException;
import ch.lonelyporter.statsapp.exception.StatisticNotFoundException;
import ch.lonelyporter.statsapp.persistence.LinkedChartRepository;
import ch.lonelyporter.statsapp.persistence.StatisticRepository;
import ch.lonelyporter.statsapp.service.validation.StatisticValidator;
import ch.lonelyporter.statsapp.domain.statistic.LinkedChart;
import ch.lonelyporter.statsapp.domain.statistic.Statistic;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LinkedChartService {
    private final LinkedChartRepository repository;
    private final StatisticRepository statistics;
    private final StatisticValidator validator;
    private final LayoutService layout;

    public List<LinkedChart> activeCharts() {
        return statistics.findAll().stream()
                .flatMap(stat -> repository.findByMaster(stat.getId()).stream()).toList();
    }

    public List<LinkedChart> archivedCharts() {
        return statistics.findAllArchived().stream()
                .flatMap(stat -> repository.findByMaster(stat.getId()).stream()).toList();
    }

    public List<LinkedChart> charts(String masterId) {
        statistics.findById(masterId);
        return repository.findByMaster(masterId);
    }

    public synchronized LinkedChart create(String masterId, LinkedChart input) {
        Statistic master = editableMaster(masterId);
        LinkedChart chart = validated(master, "linked:" + UUID.randomUUID(), input);
        List<LinkedChart> charts = new ArrayList<>(repository.findByMaster(masterId));
        charts.add(chart);
        repository.save(masterId, charts);
        return chart;
    }

    public synchronized LinkedChart update(String masterId, String id, LinkedChart input) {
        Statistic master = editableMaster(masterId);
        List<LinkedChart> charts = new ArrayList<>(repository.findByMaster(masterId));
        int index = indexOf(charts, id);
        LinkedChart chart = validated(master, id, input);
        charts.set(index, chart);
        repository.save(masterId, charts);
        return chart;
    }

    public synchronized void delete(String masterId, String id) {
        editableMaster(masterId);
        List<LinkedChart> charts = new ArrayList<>(repository.findByMaster(masterId));
        charts.remove(indexOf(charts, id));
        repository.save(masterId, charts);
        layout.removeStatistic(id);
    }

    public void removePlacements(String masterId) {
        repository.findByMaster(masterId).forEach(chart -> layout.removeStatistic(chart.id()));
    }

    public void deleteAll(String masterId) {
        removePlacements(masterId);
        repository.delete(masterId);
    }

    private Statistic editableMaster(String id) {
        Statistic master = statistics.findById(id);
        if (statistics.isArchived(id)) throw new StatisticConflictException("Statistic is archived: " + id);
        return master;
    }

    private int indexOf(List<LinkedChart> charts, String id) {
        for (int i = 0; i < charts.size(); i++) {
            if (charts.get(i).id().equals(id)) return i;
        }
        throw new StatisticNotFoundException(id);
    }

    private LinkedChart validated(Statistic master, String id, LinkedChart input) {
        if (input == null) throw new InvalidDataPointException("Linked chart is required");
        validator.validateTitle(input.title());
        validator.validateChartType(input.chartType());
        String from = normalize(input.from());
        String to = normalize(input.to());
        if ("linear".equals(master.getXAxisScaleType())) {
            Double min = number(from);
            Double max = number(to);
            if (min != null && max != null && min > max) {
                throw new InvalidDataPointException("From must not exceed to");
            }
        } else {
            LocalDate min = date(from);
            LocalDate max = date(to);
            if (min != null && max != null && min.isAfter(max)) {
                throw new InvalidDataPointException("From must not exceed to");
            }
        }
        return new LinkedChart(id, master.getId(), input.title().strip(), input.chartType(), from, to);
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private Double number(String value) {
        if (value == null) return null;
        try {
            double result = Double.parseDouble(value);
            if (!Double.isFinite(result) || result < 0) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException e) {
            throw new InvalidDataPointException("Range values must be non-negative finite numbers");
        }
    }

    private LocalDate date(String value) {
        if (value == null) return null;
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new InvalidDataPointException("Range values must be valid dates");
        }
    }
}
