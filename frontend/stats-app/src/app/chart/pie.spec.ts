import {ComponentFixture, TestBed} from '@angular/core/testing';
import {ChartComponent} from './chart';
import {Stat} from '../models/stat';

const chartConfig = vi.hoisted(() => {
  vi.resetModules();
  return vi.fn();
});

vi.mock('chartjs-adapter-luxon', () => ({}));
vi.mock('chart.js', () => ({
  registerables: [],
  Chart: class {
    static register() {}
    constructor(_context: unknown, configuration: unknown) { chartConfig(configuration); }
    destroy() {}
  }
}));

describe('Pie charts', () => {
  let component: ChartComponent;
  let fixture: ComponentFixture<ChartComponent>;
  const stat: Stat = {id: 'food', title: 'Food', xAxisName: 'Date', yAxisName: 'Food',
    reverse: false, datasets: []};

  beforeEach(async () => {
    await TestBed.configureTestingModule({imports: [ChartComponent]}).compileComponents();
    fixture = TestBed.createComponent(ChartComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('sums raw dataset values into colored pie slices without changing measurements or selecting a recorded point', () => {
    const source = [
      {label: 'Pasta', index: 0, color: '230 210 81', smoothing: true, interpolateGaps: true,
        dataPoints: [{x: '2026-11-01', y: '1'}, {x: '2026-11-20', y: '2'}]},
      {label: 'Burger', index: 1, dataPoints: [{x: '2026-11-01', y: '1'}]},
      {label: 'Empty', index: 2, dataPoints: []}
    ];
    const original = JSON.stringify(source);
    fixture.componentRef.setInput('stat', {...stat, chartType: 'pie', datasets: source,
      yAxisFormat: 'percentage', stacked: true, effortComparison: true, reverse: true, yAxisMax: 1.2});
    fixture.detectChanges();
    const config = chartConfig.mock.lastCall![0];
    expect(config.type).toBe('pie');
    expect(config.data.labels).toEqual(['Pasta', 'Burger', 'Empty']);
    expect(config.data.datasets).toHaveLength(1);
    expect(config.data.datasets[0].data).toEqual([3, 1, 0]);
    expect(config.data.datasets[0].backgroundColor[0]).toBe('rgb(230 210 81 / 0.85)');
    expect(config.options.scales).toBeUndefined();
    expect(config.options.plugins.tooltip.callbacks.label({label: 'Pasta', dataIndex: 0, parsed: 3}))
      .toBe('Pasta: 3 (75%)');
    expect(config.options.onClick).toBeUndefined();
    expect(JSON.stringify(source)).toBe(original);
    expect(component.chartError()).toBe('');
  });

  it('reports empty and invalid pies explicitly, then recovers when values are corrected', () => {
    for (const value of ['0', '-1', 'invalid', '1oops', '', 'Infinity']) {
      fixture.componentRef.setInput('stat', {...stat, chartType: 'pie', datasets: [
        {label: 'Food', index: 0, dataPoints: [{x: '2026-11-01', y: value}]}
      ]});
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('[role="alert"]').textContent)
        .toContain(value === '0' ? 'No positive values' : 'finite, non-negative');
      expect(fixture.nativeElement.querySelector('canvas').hidden).toBe(true);
    }
    fixture.componentRef.setInput('stat', {...stat, chartType: 'pie', datasets: [
      {label: 'Food', index: 0, dataPoints: [{x: '2026-11-01', y: '1'}]}
    ]});
    fixture.detectChanges();
    expect(component.chartError()).toBe('');
    expect(fixture.nativeElement.querySelector('canvas').hidden).toBe(false);
    expect(chartConfig.mock.lastCall![0].data.datasets[0].data).toEqual([1]);
  });
});
