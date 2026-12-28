import {Component, inject, OnDestroy, OnInit, signal} from '@angular/core';
import {forkJoin, map, Subscription} from 'rxjs';
import {DatePipe} from '@angular/common';
import {FormBuilder, FormsModule, ReactiveFormsModule, Validators} from '@angular/forms';
import {MatButton} from '@angular/material/button';
import {MatIcon} from '@angular/material/icon';
import {Player, Score, ScoreUpdateSummary, TopScore} from '../models/score';
import {Realm, ScoreService} from '../services/score-service';
import {ScoreScatterPlot} from '../score-scatter-plot/score-scatter-plot';
import {buildBeatSaberPlaylist, downloadBeatSaberPlaylist} from '../score-scatter-plot/beatsaber-playlist';

@Component({
  selector: 'app-score-comparison',
  imports: [DatePipe, FormsModule, ReactiveFormsModule, MatButton, MatIcon, ScoreScatterPlot],
  templateUrl: './score-comparison.html',
  styleUrl: './score-comparison.scss'
})
export class ScoreComparison implements OnInit, OnDestroy {
  players = signal<Player[]>([]);
  playerNames = signal<Record<string, string>>({});
  chartNames = signal<Record<string, string>>({});
  scores = signal<Record<string, Score[]>>({});
  selectedPlayer = '';
  playerDropdownSelection = '';
  readonly addPlayerOption = '__add_player__';
  readonly showAddPlayer = signal(false);
  selectedOtherPlayer = '';
  selectedRealm: Realm = 'DEFAULT';
  selectedOtherRealm: Realm = 'PPV3';
  compareRealms = false;
  readonly realms: {id: Realm; name: string}[] = [
    {id: 'DEFAULT', name: 'PPv2.9'},
    {id: 'PPV3', name: 'PPv3'}
  ];
  compareMode = false;
  sharedSongsOnly = false;
  highlightNoFail = false;
  highlightFullCombo = false;
  highlightTopScores = false;
  readonly topScores = signal<TopScore[]>([]);
  readonly topScoresError = signal('');
  private topScoresRequest?: Subscription;
  private unplayedRequest?: Subscription;
  private scoresRequest?: Subscription;
  readonly showPlaylistOptions = signal(false);
  readonly generatingPlaylist = signal(false);
  readonly playlistMessage = signal('');
  readonly playlistForm = inject(FormBuilder).group({
    minStars: [7 as number | null, [Validators.required, Validators.min(0)]],
    maxStars: [7.5 as number | null, [Validators.required, Validators.min(0)]]
  }, {updateOn: 'blur'});
  maximumDate = '';
  earliestScoreTimestamp = Date.now();
  latestScoreTimestamp = Date.now();
  selectedDateTimestamp = Date.now();
  loading = signal(true);
  refreshing = signal(false);
  updateSummary = signal<ScoreUpdateSummary | null>(null);
  error = signal('');
  addingPlayer = signal(false);
  addPlayerError = signal('');
  readonly addPlayerForm = inject(FormBuilder).nonNullable.group({
    playerId: ['', [Validators.required, Validators.pattern(/^\d{1,20}$/)]]
  }, {updateOn: 'blur'});

  constructor(private readonly scoreService: ScoreService) {
  }

  ngOnInit(): void {
    this.loadPlayers();
  }

  ngOnDestroy(): void {
    this.topScoresRequest?.unsubscribe();
    this.unplayedRequest?.unsubscribe();
    this.scoresRequest?.unsubscribe();
  }

  generateUnplayedPlaylist(form?: HTMLFormElement): void {
    if (this.generatingPlaylist() || this.refreshing() || !this.selectedPlayer || this.compareMode) {
      return;
    }
    const activeElement = document.activeElement;
    if (activeElement instanceof HTMLElement && form?.contains(activeElement)) {
      activeElement.blur();
    }
    this.playlistMessage.set('');
    const {minStars, maxStars} = this.playlistForm.getRawValue();
    if (this.playlistForm.invalid || minStars === null || maxStars === null
      || !Number.isFinite(minStars) || !Number.isFinite(maxStars) || minStars > maxStars) {
      this.playlistForm.markAllAsTouched();
      this.playlistMessage.set('Enter a valid star range: minimum must be non-negative and no greater than maximum.');
      return;
    }
    const playerId = this.selectedPlayer;
    const author = this.playerNames()[playerId] ?? 'StatsApp';
    this.generatingPlaylist.set(true);
    this.unplayedRequest = this.scoreService.getUnplayedScores(playerId, minStars, maxStars, this.selectedRealm).subscribe({
      next: leaderboards => {
        if (!leaderboards.length) {
          this.playlistMessage.set('No unplayed ranked difficulties were found in this star range.');
          return;
        }
        try {
          const playlist = buildBeatSaberPlaylist(leaderboards, author, `Unplayed ${minStars}-${maxStars} stars`);
          downloadBeatSaberPlaylist(playlist, 'statsapp-unplayed.bplist');
          this.playlistMessage.set(`Exported ${leaderboards.length} unplayed difficulties in ${playlist.songs.length} songs.`);
        } catch (error) {
          this.playlistMessage.set(error instanceof Error ? error.message : 'Could not export the playlist.');
        }
      },
      error: () => {
        this.generatingPlaylist.set(false);
        this.playlistMessage.set('Could not load unplayed maps from ScoreSaber. Please try again.');
      },
      complete: () => this.generatingPlaylist.set(false)
    });
  }

  refreshTopScores(): void {
    this.topScoresRequest?.unsubscribe();
    this.topScores.set([]);
    this.topScoresError.set('');
    if (!this.highlightTopScores || this.compareMode || !this.selectedPlayer) {
      return;
    }
    this.topScoresRequest = this.scoreService.getTopScores(this.selectedPlayer, this.selectedRealm).subscribe({
      next: scores => this.topScores.set(scores),
      error: () => this.topScoresError.set(
        'Could not load the current top 10 from ScoreSaber. Uncheck and recheck the option to retry.')
    });
  }

  addPlayer(): void {
    if (this.addingPlayer()) {
      return;
    }
    const playerId = this.addPlayerForm.controls.playerId.value.trim();
    this.addPlayerForm.controls.playerId.setValue(playerId);
    this.addPlayerError.set('');
    if (this.addPlayerForm.invalid) {
      this.addPlayerForm.markAllAsTouched();
      return;
    }
    if (this.players().some(player => player.id === playerId)) {
      this.addPlayerError.set('This player is already tracked.');
      return;
    }
    this.addingPlayer.set(true);
    this.scoreService.addPlayer(playerId).subscribe({
      next: player => {
        this.players.update(players => [...players.filter(existing => existing.id !== player.id), player]);
        this.playerNames.update(names => ({...names, [player.id]: player.name}));
        this.selectedOtherPlayer ||= this.selectedPlayer || player.id;
        this.selectedPlayer = player.id;
        this.playerDropdownSelection = player.id;
        this.showAddPlayer.set(false);
        this.addPlayerForm.reset();
        this.loadComparison();
      },
      error: error => {
        this.addingPlayer.set(false);
        this.addPlayerError.set(error.status === 404
          ? 'No ScoreSaber player was found with this ID.'
          : 'Could not add the player. Please try again.');
      },
      complete: () => this.addingPlayer.set(false)
    });
  }

  onPlayerSelectionChange(playerId: string): void {
    if (playerId === this.addPlayerOption) {
      this.showAddPlayer.set(true);
      this.addPlayerError.set('');
      return;
    }
    this.selectedPlayer = playerId;
    this.showAddPlayer.set(false);
    this.addPlayerError.set('');
    this.loadComparison();
  }

  cancelAddPlayer(): void {
    this.showAddPlayer.set(false);
    this.playerDropdownSelection = this.selectedPlayer;
    this.addPlayerError.set('');
    this.addPlayerForm.reset();
  }

  loadComparison(): void {
    this.scoresRequest?.unsubscribe();
    this.unplayedRequest?.unsubscribe();
    this.generatingPlaylist.set(false);
    this.playlistMessage.set('');
    this.refreshTopScores();
    if (!this.selectedPlayer) {
      return;
    }
    this.loading.set(true);
    this.error.set('');
    if (this.compareMode && this.compareRealms) {
      const realm = this.selectedRealm;
      const other = this.selectedOtherRealm;
      this.chartNames.set(Object.fromEntries(this.realms.map(item => [item.id, item.name])));
      this.scoresRequest = forkJoin({
        first: this.scoreService.getScores(this.selectedPlayer, realm),
        second: this.scoreService.getScores(this.selectedPlayer, other)
      }).subscribe({
        next: result => {
          const scores = {[realm]: result.first, [other]: result.second};
          this.scores.set(scores);
          this.updateDateRange(scores);
        },
        error: () => {
          this.loading.set(false);
          this.error.set('Could not load the realm comparison.');
        },
        complete: () => this.loading.set(false)
      });
      return;
    }
    this.chartNames.set(this.playerNames());
    if (this.compareMode && this.selectedOtherPlayer) {
      this.scoresRequest = this.scoreService.compareScores(this.selectedPlayer, this.selectedOtherPlayer, this.selectedRealm).subscribe({
        next: scores => {
          this.scores.set(scores);
          this.updateDateRange(scores);
        },
        error: () => {
          this.loading.set(false);
          this.error.set('Could not load the score comparison.');
        },
        complete: () => this.loading.set(false)
      });
      return;
    }
    this.scoresRequest = this.scoreService.getScores(this.selectedPlayer, this.selectedRealm).subscribe({
      next: scores => {
        const scoreMap = {[this.selectedPlayer]: scores};
        this.scores.set(scoreMap);
        this.updateDateRange(scoreMap);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Could not load the score comparison.');
      },
      complete: () => this.loading.set(false)
    });
  }

  onDateSliderChange(value: string): void {
    this.selectedDateTimestamp = Number(value);
    this.maximumDate = new Date(this.selectedDateTimestamp).toISOString();
  }

  onCompareModeChange(): void {
    this.loadComparison();
  }

  onRealmChange(): void {
    if (this.selectedRealm === this.selectedOtherRealm) {
      this.selectedOtherRealm = this.selectedRealm === 'DEFAULT' ? 'PPV3' : 'DEFAULT';
    }
    this.loadComparison();
  }

  refreshScores(refreshLeaderboardStars: boolean): void {
    if (!this.players().length || this.refreshing() || this.generatingPlaylist()) {
      return;
    }
    this.error.set('');
    this.updateSummary.set(null);
    this.refreshing.set(true);
    const update = refreshLeaderboardStars
      ? this.scoreService.updateAllScores()
      : this.scoreService.updateNewScores().pipe(map(counts => ({
        players: Object.entries(counts).map(([playerId, scoresAdded]) => ({
          playerId, playerName: this.playerNames()[playerId] ?? playerId, scoresAdded
        })),
        leaderboardStarsRefreshed: false,
        leaderboardsChanged: 0,
        leaderboardsChecked: 0,
        leaderboardsSkipped: 0
      })));
    update.subscribe({
      next: summary => {
        this.updateSummary.set(summary);
        this.loadComparison();
      },
      error: () => {
        this.refreshing.set(false);
        this.error.set('Could not complete the ScoreSaber update. Some earlier updates may already have been saved; try again.');
      },
      complete: () => this.refreshing.set(false)
    });
  }

  dismissUpdateSummary(): void {
    this.updateSummary.set(null);
  }

  private loadPlayers(): void {
    this.scoreService.getPlayers().subscribe({
      next: players => {
        this.players.set(players);
        this.playerNames.set(Object.fromEntries(players.map(player => [player.id, player.name])));
        this.selectedPlayer = players[0]?.id ?? '';
        this.playerDropdownSelection = this.selectedPlayer;
        this.selectedOtherPlayer = players[1]?.id ?? players[0]?.id ?? '';
        this.loading.set(false);
        this.loadComparison();
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Could not load ScoreSaber players.');
      }
    });
  }

  private updateDateRange(scores: Record<string, Score[]>): void {
    const timestamps = Object.values(scores)
      .flat()
      .map(score => score.timeSetMillis)
      .filter(timestamp => Number.isFinite(timestamp));
    this.earliestScoreTimestamp = timestamps.length ? Math.min(...timestamps) : Date.now();
    this.latestScoreTimestamp = Date.now();
    this.selectedDateTimestamp = this.latestScoreTimestamp;
    this.maximumDate = new Date(this.selectedDateTimestamp).toISOString();
  }
}
