import {Component, OnInit, signal} from '@angular/core';
import {Stat} from '../models/stat';
import {StatService} from '../services/stat-service';
import {MatButton} from '@angular/material/button';
import {MatIcon} from '@angular/material/icon';
import {RouterLink} from '@angular/router';
import {StatsCard} from '../stats-card/stats-card';
import {LinkedChart, linkedChartStat} from '../models/linked-chart';
import {forkJoin} from 'rxjs';

@Component({
  selector: 'app-archive',
  imports: [
    StatsCard,
    MatButton,
    MatIcon,
    RouterLink
  ],
  templateUrl: './archive.html',
  styleUrl: './archive.scss',
})
export class Archive implements OnInit {
  stats = signal<Stat[]>([]);
  linkedCharts = signal<LinkedChart[]>([]);
  error = signal('');

  constructor(private readonly statService: StatService) {
  }

  ngOnInit(): void {
    forkJoin({stats: this.statService.getArchivedStats(), linked: this.statService.getArchivedLinkedCharts()}).subscribe({
      next: ({stats, linked}) => {
        if (linked.some(chart => !stats.some(stat => stat.id === chart.masterId))) {
          this.error.set('Charts changed while loading. Please reload the page.');
          return;
        }
        this.linkedCharts.set(linked);
        const charts = linked.map(chart => {
          const master = stats.find(stat => stat.id === chart.masterId)!;
          return linkedChartStat(master, chart);
        });
        this.stats.set([...stats, ...charts]);
      },
      error: () => this.error.set('Could not load archived charts.')
    });
  }

  linkedFor(id: string): LinkedChart | undefined {
    return this.linkedCharts().find(chart => chart.id === id);
  }
}
