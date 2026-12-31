import {Component, inject, OnInit, signal} from '@angular/core';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {ActivatedRoute, Router, RouterLink} from '@angular/router';
import {MatButton} from '@angular/material/button';
import {MatDialog} from '@angular/material/dialog';
import {MatFormField, MatLabel} from '@angular/material/form-field';
import {MatInput} from '@angular/material/input';
import {MatOption, MatSelect} from '@angular/material/select';
import {forkJoin} from 'rxjs';
import {ChartComponent} from '../chart/chart';
import {ConfirmDialog} from '../confirm-dialog/confirm-dialog';
import {LinkedChart, linkedChartStat} from '../models/linked-chart';
import {Stat} from '../models/stat';
import {StatService} from '../services/stat-service';

@Component({
  selector: 'app-linked-chart-editor',
  imports: [ReactiveFormsModule, RouterLink, MatButton, ChartComponent,
    MatFormField, MatLabel, MatInput, MatSelect, MatOption],
  templateUrl: './linked-chart-editor.html',
  styleUrl: './linked-chart-editor.css'
})
export class LinkedChartEditor implements OnInit {
  master = signal<Stat | null>(null);
  chart = signal<LinkedChart | null>(null);
  archived = signal(false);
  error = signal('');
  saving = signal(false);
  readonly form = inject(FormBuilder).nonNullable.group({
    title: ['', Validators.required],
    chartType: ['pie' as NonNullable<Stat['chartType']>, Validators.required],
    from: [''],
    to: ['']
  }, {updateOn: 'blur'});

  constructor(private readonly service: StatService,
              private readonly route: ActivatedRoute, private readonly router: Router,
              private readonly dialog: MatDialog) {}

  ngOnInit(): void {
    const masterId = this.route.snapshot.paramMap.get('id');
    const chartId = this.route.snapshot.paramMap.get('chartId');
    if (!masterId) {
      this.error.set('Missing master chart ID.');
      return;
    }
    forkJoin({master: this.service.getStatById(masterId), charts: this.service.getLinkedCharts(masterId),
      archived: this.service.isArchived(masterId)}).subscribe({
      next: ({master, charts, archived}) => {
        if (chartId) {
          const chart = charts.find(item => item.id === chartId);
          if (!chart) {
            this.error.set('Linked chart not found.');
            return;
          }
          this.chart.set(chart);
          this.form.setValue({title: chart.title, chartType: chart.chartType,
            from: chart.from ?? '', to: chart.to ?? ''});
        }
        this.master.set(master);
        this.archived.set(archived);
      },
      error: () => this.error.set('Could not load the linked chart.')
    });
  }

  preview(): Stat | null {
    const master = this.master();
    const chart = this.chart();
    return master && chart ? linkedChartStat(master, chart) : null;
  }

  save(): void {
    const master = this.master();
    if (!master || this.archived() || this.saving()) return;
    const value = this.form.getRawValue();
    if (this.form.invalid || !value.title.trim()) {
      this.error.set('Enter a chart title.');
      return;
    }
    const settings = {title: value.title.trim(), chartType: value.chartType,
      from: String(value.from ?? '').trim() || null, to: String(value.to ?? '').trim() || null};
    const current = this.chart();
    this.saving.set(true);
    this.error.set('');
    const request = current ? this.service.updateLinkedChart(master.id, current.id, settings)
      : this.service.createLinkedChart(master.id, settings);
    request.subscribe({
      next: () => this.router.navigate(['/stats']),
      error: err => {
        this.saving.set(false);
        this.error.set(typeof err.error === 'string' ? err.error : 'Could not save the linked chart.');
      }
    });
  }

  delete(): void {
    const master = this.master();
    const chart = this.chart();
    if (!master || !chart || this.archived() || this.saving()) return;
    this.dialog.open(ConfirmDialog, {data: {title: 'Delete linked chart',
      message: 'Delete this linked chart? The master and its data will not be deleted.', confirm: 'Delete'}})
      .afterClosed().subscribe(confirmed => {
        if (!confirmed) return;
        this.saving.set(true);
        this.service.deleteLinkedChart(master.id, chart.id).subscribe({
          next: () => this.router.navigate(['/stats']),
          error: () => {
            this.saving.set(false);
            this.error.set('Could not delete the linked chart.');
          }
        });
      });
  }
}
