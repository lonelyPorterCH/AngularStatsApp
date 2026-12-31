import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Archive } from './archive';
import {provideHttpClient} from '@angular/common/http';
import {HttpTestingController, provideHttpClientTesting} from '@angular/common/http/testing';
import {provideRouter} from '@angular/router';
import {environment} from '../../environments/environment';

describe('Archive', () => {
  let component: Archive;
  let fixture: ComponentFixture<Archive>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Archive],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([])
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(Archive);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('shows archived linked charts alongside their master', () => {
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(`${environment.apiBaseUrl}/archived`).flush([{
      id: 'weather', title: 'Weather', xAxisName: 'Date', yAxisName: 'Days',
      reverse: false, datasets: []
    }]);
    http.expectOne(`${environment.apiBaseUrl}/linked-charts/all-archived`).flush([{
      id: 'linked:one', masterId: 'weather', title: 'Winter', chartType: 'pie', from: null, to: null
    }]);
    expect(component.stats().map(stat => stat.title)).toEqual(['Weather', 'Winter']);
    expect(component.linkedFor('linked:one')?.masterId).toBe('weather');
    http.verify();
  });
});
