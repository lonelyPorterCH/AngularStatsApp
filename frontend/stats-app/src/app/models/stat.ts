export interface Stat {
  id: string;
  title: string;
  xAxisName: string;
  yAxisName: string;
  chartType?: 'line' | 'bar' | 'pie';
  xAxisScaleType?: 'time' | 'linear';
  xAxisUnit?: string;
  reverse: boolean;
  effortComparison?: boolean;
  yAxisFormat?: 'number' | 'pace' | 'percentage';
  percentageInputMode?: 'number' | 'percentage';
  stacked?: boolean;
  yAxisMin?: number | null;
  yAxisMax?: number | null;
  datasets: Dataset[];
}

export interface Dataset {
  label: string;
  index: number;
  unit?: string;
  filled?: boolean;
  smoothing?: boolean;
  smoothingWindow?: number;
  interpolateGaps?: boolean;
  percentageTarget?: number;
  dataPoints: DataPoint[];
  color?: string;
}

export interface DataPoint {
  x: string;
  y: string;
}
