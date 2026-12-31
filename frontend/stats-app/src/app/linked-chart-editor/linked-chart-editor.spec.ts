import {Component, Input} from '@angular/core';
import {TestBed} from '@angular/core/testing';
import {provideHttpClient} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {ActivatedRoute, convertToParamMap, provideRouter} from '@angular/router';
import {ChartComponent} from '../chart/chart';
import {Stat} from '../models/stat';
import {environment} from '../../environments/environment';
import {LinkedChartEditor} from './linked-chart-editor';

@Component({selector: 'app-chart', template: ''})
class ChartStub {
  @Input() stat!: Stat;
}

describe('LinkedChartEditor', () => {
  const master: Stat = {id: 'weather', title: 'Weather', xAxisName: 'Date', yAxisName: 'Days',
    reverse: false, chartType: 'bar', datasets: []};

  it('creates a linked chart without submitting measurements', async () => {
    await TestBed.configureTestingModule({
      imports: [LinkedChartEditor],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{path: 'stats', component: ChartStub}]),
        {provide: ActivatedRoute, useValue: {snapshot: {paramMap: convertToParamMap({id: 'weather'})}}}]
    }).overrideComponent(LinkedChartEditor, {
      remove: {imports: [ChartComponent]}, add: {imports: [ChartStub]}
    }).compileComponents();
    const fixture = TestBed.createComponent(LinkedChartEditor);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(`${environment.apiBaseUrl}/weather`).flush(master);
    http.expectOne(`${environment.apiBaseUrl}/weather/linked-charts`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/weather/archived`).flush(false);
    fixture.componentInstance.form.setValue({title: 'Winter', chartType: 'pie', from: '2025-12-01', to: ''});
    fixture.componentInstance.save();
    const request = http.expectOne(`${environment.apiBaseUrl}/weather/linked-charts`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({title: 'Winter', chartType: 'pie', from: '2025-12-01', to: null});
    request.flush({id: 'linked:one', masterId: 'weather', ...request.request.body});
    await fixture.whenStable();
    http.verify();
  });

  it('does not offer a create form when the requested linked chart is missing', async () => {
    await TestBed.configureTestingModule({
      imports: [LinkedChartEditor],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        {provide: ActivatedRoute, useValue: {snapshot: {
          paramMap: convertToParamMap({id: 'weather', chartId: 'linked:missing'})
        }}}]
    }).overrideComponent(LinkedChartEditor, {
      remove: {imports: [ChartComponent]}, add: {imports: [ChartStub]}
    }).compileComponents();
    const fixture = TestBed.createComponent(LinkedChartEditor);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(`${environment.apiBaseUrl}/weather`).flush(master);
    http.expectOne(`${environment.apiBaseUrl}/weather/linked-charts`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/weather/archived`).flush(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Linked chart not found');
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    http.verify();
  });
});
