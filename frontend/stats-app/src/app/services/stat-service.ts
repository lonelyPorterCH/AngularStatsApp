import {Injectable} from '@angular/core';
import {DataPoint, Stat} from '../models/stat';
import {HttpClient} from '@angular/common/http';
import {catchError, map, Observable, of} from 'rxjs';
import {environment} from '../../environments/environment';
import {DashboardLayout} from '../models/dashboard-layout';
import {LinkedChart, LinkedChartSettings} from '../models/linked-chart';

@Injectable({
  providedIn: 'root',
})
export class StatService {

  private readonly baseUrl = environment.apiBaseUrl;

  constructor(private readonly http: HttpClient) {
  }

  getStats(): Observable<Stat[]> {
    return this.http.get<Stat[]>(this.baseUrl);
  }

  getLinkedCharts(masterId?: string): Observable<LinkedChart[]> {
    return this.http.get<LinkedChart[]>(masterId
      ? `${this.baseUrl}/${masterId}/linked-charts` : `${this.baseUrl}/linked-charts/all`);
  }

  getArchivedLinkedCharts(): Observable<LinkedChart[]> {
    return this.http.get<LinkedChart[]>(`${this.baseUrl}/linked-charts/all-archived`);
  }

  createLinkedChart(masterId: string, settings: LinkedChartSettings): Observable<LinkedChart> {
    return this.http.post<LinkedChart>(`${this.baseUrl}/${masterId}/linked-charts`, settings);
  }

  updateLinkedChart(masterId: string, id: string, settings: LinkedChartSettings): Observable<LinkedChart> {
    return this.http.put<LinkedChart>(`${this.baseUrl}/${masterId}/linked-charts/${encodeURIComponent(id)}`, settings);
  }

  deleteLinkedChart(masterId: string, id: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${masterId}/linked-charts/${encodeURIComponent(id)}`);
  }

  getLayout(): Observable<DashboardLayout> {
    return this.http.get<DashboardLayout>(`${this.baseUrl}/layout`);
  }

  saveLayout(layout: DashboardLayout): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/layout`, layout);
  }

  getArchivedStats(): Observable<Stat[]> {
    return this.http.get<Stat[]>(`${this.baseUrl}/archived`);
  }

  getStatById(id: string): Observable<Stat> {
    return this.http.get<Stat>(`${this.baseUrl}/${id}`);
  }

  existsById(id: string): Observable<boolean> {
    if (id.toLowerCase() === 'archived' || id.toLowerCase() === 'layout') {
      return of(true);
    }
    return this.http.get<Stat>(`${this.baseUrl}/${id}`).pipe(
      map(() => true),
      catchError(() => of(false))
    );
  }

  isArchived(id: string): Observable<boolean> {
    return this.http.get<boolean>(`${this.baseUrl}/${id}/archived`);
  }

  addStat(stat: Stat): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}`, stat);
  }

  deleteStat(id: string) {
    return this.http.delete<Stat>(`${this.baseUrl}/${id}`);
  }

  toggleArchive(id: string): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/archived`, {});
  }

  setEffortComparison(id: string, effortComparison: boolean): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/effort-comparison`, {effortComparison});
  }

  setYAxisFormat(id: string, yAxisFormat: 'number' | 'pace' | 'percentage'): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/y-axis-format`, {yAxisFormat});
  }

  setPercentageInputMode(id: string, percentageInputMode: 'number' | 'percentage'): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/percentage-input-mode`, {percentageInputMode});
  }

  setChartType(id: string, chartType: NonNullable<Stat['chartType']>): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/chart-type`, {chartType});
  }

  renameStat(id: string, title: string): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/title`, {title});
  }

  setStacked(id: string, stacked: boolean): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/stacked`, {stacked});
  }

  setYAxisBounds(id: string, yAxisMin: number | null, yAxisMax: number | null): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/y-axis-bounds`, {yAxisMin, yAxisMax});
  }

  addDataset(id: string, label: string): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/${id}/dataset`, {label});
  }

  deleteDataset(id: string, label: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}`);
  }

  renameDataset(id: string, oldLabel: string, newLabel: string): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(oldLabel)}`, {label: newLabel});
  }

  setDatasetFilled(id: string, label: string, filled: boolean): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/filled`, {filled});
  }

  setDatasetSmoothing(id: string, label: string, smoothing: boolean): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/smoothing`, {smoothing});
  }

  setDatasetSmoothingWindow(id: string, label: string, smoothingWindow: number): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/smoothing-window`, {smoothingWindow});
  }

  setDatasetInterpolateGaps(id: string, label: string, interpolateGaps: boolean): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/interpolate-gaps`, {interpolateGaps});
  }

  setDatasetPercentageTarget(id: string, label: string, percentageTarget: number): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/percentage-target`, {percentageTarget});
  }

  setDatasetColor(id: string, label: string, color: string): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/color`, {color});
  }

  setDatasetUnit(id: string, label: string, unit: string): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/dataset/${encodeURIComponent(label)}/unit`, {unit});
  }

  renameAxes(id: string, xAxisName: string, yAxisName: string, xAxisScaleType: 'time' | 'linear' = 'time', xAxisUnit = ''): Observable<void> {
    return this.http.patch<void>(`${this.baseUrl}/${id}/axes`, {xAxisName, yAxisName, xAxisScaleType, xAxisUnit});
  }

  reorderDatasets(id: string, orderedLabels: string[]): Observable<void> {
    return this.http.put<void>(`${this.baseUrl}/${id}/datasets/reorder`, orderedLabels);
  }

  addDataPoint(id: string, datasetLabel: string, dataPoint: DataPoint): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/${id}/datapoint`, {
      datasetLabel,
      x: dataPoint.x,
      y: dataPoint.y
    });
  }

  deleteDataPoint(id: string, datasetLabel: string, dataPoint: DataPoint): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${id}/datapoint`, {
      body: {datasetLabel, x: dataPoint.x, y: dataPoint.y}
    });
  }
}
