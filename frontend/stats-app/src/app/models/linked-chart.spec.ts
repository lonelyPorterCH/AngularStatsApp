import {linkedChartStat, LinkedChart} from './linked-chart';
import {Stat} from './stat';

describe('linkedChartStat', () => {
  const master: Stat = {id: 'weather', title: 'Weather', xAxisName: 'Date', yAxisName: 'Days',
    reverse: false, chartType: 'bar', datasets: [{label: 'Good', index: 0, dataPoints: [
      {x: '2025-11-30', y: '1'}, {x: '2025-12-01', y: '1'},
      {x: '2026-02-28T12:00:00', y: '1'}, {x: '2026-03-01', y: '1'}
    ]}]};
  const chart: LinkedChart = {id: 'linked:one', masterId: 'weather', title: 'Winter',
    chartType: 'pie', from: '2025-12-01', to: '2026-02-28'};

  it('uses inclusive date boundaries without changing the master', () => {
    const result = linkedChartStat(master, chart);
    expect(result.chartType).toBe('pie');
    expect(result.datasets[0].dataPoints.map(point => point.x)).toEqual([
      '2025-12-01', '2026-02-28T12:00:00'
    ]);
    expect(master.datasets[0].dataPoints).toHaveLength(4);
  });

  it('compares numeric bounds numerically and supports an open end', () => {
    const numeric = {...master, xAxisScaleType: 'linear' as const, datasets: [
      {...master.datasets[0], dataPoints: [{x: '2', y: '1'}, {x: '10', y: '2'}, {x: '20', y: '3'}]}
    ]};
    const result = linkedChartStat(numeric, {...chart, from: '10', to: null, chartType: 'line'});
    expect(result.datasets[0].dataPoints.map(point => point.x)).toEqual(['10', '20']);
  });
});
