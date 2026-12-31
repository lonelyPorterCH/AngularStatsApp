import {Stat} from './stat';

export interface LinkedChart {
  id: string;
  masterId: string;
  title: string;
  chartType: NonNullable<Stat['chartType']>;
  from: string | null;
  to: string | null;
}

export type LinkedChartSettings = Pick<LinkedChart, 'title' | 'chartType' | 'from' | 'to'>;

export function linkedChartStat(master: Stat, chart: LinkedChart): Stat {
  const linear = master.xAxisScaleType === 'linear';
  return {
    ...master,
    id: chart.id,
    title: chart.title,
    chartType: chart.chartType,
    datasets: master.datasets.map(dataset => ({
      ...dataset,
      dataPoints: dataset.dataPoints.filter(point => {
        const x = linear ? Number(point.x) : point.x.slice(0, 10);
        const from = chart.from === null ? null : linear ? Number(chart.from) : chart.from;
        const to = chart.to === null ? null : linear ? Number(chart.to) : chart.to;
        return (from === null || x >= from) && (to === null || x <= to);
      })
    }))
  };
}
