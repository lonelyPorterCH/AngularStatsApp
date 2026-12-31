import {Component, OnInit, signal} from '@angular/core';
import {Stat} from '../models/stat';
import {StatService} from '../services/stat-service';
import {ActivatedRoute, Router, RouterLink} from '@angular/router';
import {MatButton} from '@angular/material/button';
import {ChartComponent} from '../chart/chart';
import {MatIcon} from '@angular/material/icon';
import {MatDialog} from '@angular/material/dialog';
import {ConfirmDialog} from '../confirm-dialog/confirm-dialog';
import {Title} from '@angular/platform-browser';
import {forkJoin} from 'rxjs';

@Component({
  selector: 'app-stat-details',
  imports: [MatButton, RouterLink, ChartComponent, MatIcon],
  templateUrl: './stat-details.html',
  styleUrl: './stat-details.css',
})
export class StatDetails implements OnInit {
  stat = signal<Stat | undefined>(undefined);
  archived = signal(false);
  loading = signal(true);
  notFound = signal(false);
  actionError = signal('');

  constructor(
    private readonly statService: StatService,
    private readonly route: ActivatedRoute,
    private readonly dialog: MatDialog,
    private readonly router: Router,
    private readonly title: Title) {
  }

  ngOnInit(): void {
    this.route.paramMap.subscribe(params => {
      const id = params.get('id');
      if (id) this.loadStatById(id);
    });
  }

  loadStatById(id: string): void {
    this.loading.set(true);
    this.notFound.set(false);
    forkJoin({
      stat: this.statService.getStatById(id),
      archived: this.statService.isArchived(id)
    }).subscribe({
      next: result => {
        this.stat.set(result.stat);
        this.archived.set(result.archived);
        this.loading.set(false);
        this.title.setTitle(`StatsApp - ${result.stat.title}`);
      },
      error: err => {
        this.loading.set(false);
        if (err.status === 404) this.notFound.set(true);
        else console.error(err);
      }
    });
  }

  onArchiveToggle(): void {
    const stat = this.stat();
    if (!stat) return;
    if (this.archived()) {
      this.toggleArchive(stat.id);
      return;
    }
    this.actionError.set('');
    this.statService.getLinkedCharts(stat.id).subscribe({
      next: charts => {
        if (!charts.length) {
          this.toggleArchive(stat.id);
          return;
        }
        this.dialog.open(ConfirmDialog, {data: {title: 'Archive chart',
          message: `This chart has ${charts.length} linked chart(s). They will also be archived.`,
          confirm: 'Archive'}}).afterClosed().subscribe(confirmed => {
          if (confirmed) this.toggleArchive(stat.id);
        });
      },
      error: () => this.actionError.set('Could not check for linked charts. Please try again.')
    });
  }

  onDelete(): void {
    const stat = this.stat();
    if (!stat) return;
    this.actionError.set('');
    this.statService.getLinkedCharts(stat.id).subscribe({
      next: charts => {
        const message = charts.length
          ? `This chart has ${charts.length} linked chart(s). They will also be deleted.`
          : 'Are you sure you want to delete this chart?';
        this.dialog.open(ConfirmDialog, {data: {title: 'Delete chart', message, confirm: 'Delete'}})
          .afterClosed().subscribe(confirmed => {
            if (confirmed) this.statService.deleteStat(stat.id).subscribe({
              next: () => this.router.navigate(['/stats']),
              error: () => this.actionError.set('Could not delete the chart. Please try again.')
            });
          });
      },
      error: () => this.actionError.set('Could not check for linked charts. Please try again.')
    });
  }

  private toggleArchive(id: string): void {
    this.statService.toggleArchive(id).subscribe({
      next: () => this.loadStatById(id),
      error: () => this.actionError.set('Could not change the archive state. Please try again.')
    });
  }
}
