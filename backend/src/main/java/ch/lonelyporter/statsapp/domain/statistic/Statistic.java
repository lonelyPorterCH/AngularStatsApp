package ch.lonelyporter.statsapp.domain.statistic;

import lombok.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Statistic {
    private static final String NUMBER = "number";
    private String id;
    private String title;
    private String chartType = "line";
    private boolean reverse;
    @Getter(AccessLevel.NONE)
    private Boolean effortComparison = false;
    private String yAxisFormat = NUMBER;
    private String percentageInputMode = NUMBER;
    @Getter(AccessLevel.NONE)
    private Boolean stacked = false;
    private Double yAxisMin;
    private Double yAxisMax;
    private String xAxisName;
    private String yAxisName;
    private String xAxisScaleType = "time";
    private String xAxisUnit = "";
    private List<Dataset> datasets = new ArrayList<>();

    public String getChartType() {
        return chartType == null ? "line" : chartType;
    }

    public boolean isEffortComparison() {
        return Boolean.TRUE.equals(effortComparison);
    }

    public String getYAxisFormat() {
        return yAxisFormat == null ? NUMBER : yAxisFormat;
    }

    public String getPercentageInputMode() {
        return percentageInputMode == null ? NUMBER : percentageInputMode;
    }

    public boolean isStacked() {
        return Boolean.TRUE.equals(stacked);
    }

    public String getXAxisScaleType() {
        return xAxisScaleType == null ? "time" : xAxisScaleType;
    }

    public String getXAxisUnit() {
        return xAxisUnit == null ? "" : xAxisUnit;
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Dataset {
        private String label;
        private int index;
        private boolean filled;
        @Getter(AccessLevel.NONE)
        private Boolean smoothing = false;
        @Getter(AccessLevel.NONE)
        private Integer smoothingWindow = 7;
        @Getter(AccessLevel.NONE)
        private Boolean interpolateGaps = false;
        private String color;
        @Getter(AccessLevel.NONE)
        private String unit = "";
        @Getter(AccessLevel.NONE)
        private Double percentageTarget = 100.0;
        private List<DataPoint> dataPoints = new ArrayList<>();

        public Dataset(String label, List<DataPoint> dataPoints) {
            this.label = label;
            this.dataPoints = dataPoints;
            this.filled = false;
        }

        public boolean isSmoothing() {
            return Boolean.TRUE.equals(smoothing);
        }

        public int getSmoothingWindow() {
            return smoothingWindow == null ? 7 : smoothingWindow;
        }

        public boolean isInterpolateGaps() {
            return Boolean.TRUE.equals(interpolateGaps);
        }

        public double getPercentageTarget() {
            return percentageTarget == null ? 100.0 : percentageTarget;
        }

        public String getUnit() {
            return unit == null ? "" : unit;
        }
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    @EqualsAndHashCode
    @ToString
    public static class DataPoint {
        private String x;
        private String y;
    }

    public void sortDatasets() {
        if (datasets != null) {
            datasets.sort(Comparator.comparingInt(Statistic.Dataset::getIndex));
        }
    }

    /**
     * Adds a new empty dataset
     */
    public void addDataset(String label) {
        var dataset = new Statistic.Dataset(label, new ArrayList<>());
        dataset.setIndex(getNextIndex());
        datasets.add(dataset);
    }

    private int getNextIndex() {
        if (datasets != null) {
            return datasets.stream()
                    .mapToInt(Statistic.Dataset::getIndex)
                    .max()
                    .orElse(-1) + 1;
        }
        return -1;
    }
}
