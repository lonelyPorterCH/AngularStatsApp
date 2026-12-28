import {TestBed} from '@angular/core/testing';
import {of, Subject, throwError} from 'rxjs';
import {ScoreComparison} from './score-comparison';
import {ScoreService} from '../services/score-service';
import {Player, ScoreUpdateSummary, TopScore} from '../models/score';

describe('ScoreComparison player registration', () => {
  const player: Player = {id: '76561198000000000', name: 'New player', country: 'CH', rank: 42};
  let component: ScoreComparison;
  let service: {
    getPlayers: ReturnType<typeof vi.fn>;
    getScores: ReturnType<typeof vi.fn>;
    getTopScores: ReturnType<typeof vi.fn>;
    getUnplayedScores: ReturnType<typeof vi.fn>;
    addPlayer: ReturnType<typeof vi.fn>;
    updateAllScores: ReturnType<typeof vi.fn>;
    updateNewScores: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    service = {
      getPlayers: vi.fn().mockReturnValue(of([])),
      getScores: vi.fn().mockReturnValue(of([])),
      getTopScores: vi.fn().mockReturnValue(of([])),
      getUnplayedScores: vi.fn().mockReturnValue(of([])),
      addPlayer: vi.fn(),
      updateAllScores: vi.fn(),
      updateNewScores: vi.fn()
    };
    TestBed.configureTestingModule({providers: [{provide: ScoreService, useValue: service}]});
    component = TestBed.runInInjectionContext(() => new ScoreComparison(service as unknown as ScoreService));
    component.ngOnInit();
  });

  it('finishes loading an empty player list', () => {
    expect(component.loading()).toBe(false);
    expect(component.players()).toEqual([]);
  });

  it('validates star ranges and reports an empty result without downloading', () => {
    component.selectedPlayer = player.id;
    component.playlistForm.setValue({minStars: 8, maxStars: 7});
    component.generateUnplayedPlaylist();
    expect(component.playlistMessage()).toContain('valid star range');
    expect(service.getUnplayedScores).not.toHaveBeenCalled();
    component.playlistForm.setValue({minStars: 7, maxStars: 7.5});
    component.generateUnplayedPlaylist();
    expect(service.getUnplayedScores).toHaveBeenCalledWith(player.id, 7, 7.5, 'DEFAULT');
    expect(component.playlistMessage()).toContain('No unplayed');
    expect(component.generatingPlaylist()).toBe(false);
  });

  it('cancels a pending playlist when the player changes and reports failures', () => {
    const response = new Subject<never[]>();
    component.selectedPlayer = player.id;
    service.getUnplayedScores.mockReturnValueOnce(response).mockReturnValueOnce(throwError(() => new Error('offline')));
    component.generateUnplayedPlaylist();
    expect(component.generatingPlaylist()).toBe(true);
    component.selectedPlayer = '456';
    component.loadComparison();
    expect(response.observed).toBe(false);
    expect(component.generatingPlaylist()).toBe(false);
    component.generateUnplayedPlaylist();
    expect(component.playlistMessage()).toContain('Could not load');
  });

  it('downloads the returned unplayed difficulties as a playlist', () => {
    vi.useFakeTimers();
    const createObjectURL = vi.fn().mockReturnValue('blob:playlist');
    vi.stubGlobal('URL', {createObjectURL, revokeObjectURL: vi.fn()});
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    try {
      component.selectedPlayer = player.id;
      component.playerNames.set({[player.id]: player.name});
      service.getUnplayedScores.mockReturnValue(of([
        {leaderboardId: 7, songHash: 'A'.repeat(40), songName: 'Song', levelAuthorName: 'Mapper',
          stars: 7.4, difficulty: {characteristic: 'Standard', name: 'Expert'}}
      ]));
      component.generateUnplayedPlaylist();
      expect(createObjectURL).toHaveBeenCalledOnce();
      expect(click).toHaveBeenCalledOnce();
      expect(component.playlistMessage()).toContain('Exported 1 unplayed difficulties');
      expect(component.generatingPlaylist()).toBe(false);
    } finally {
      vi.runAllTimers();
      vi.useRealTimers();
      click.mockRestore();
      vi.unstubAllGlobals();
    }
  });

  it('uses the focused star input when the form is submitted with Enter', () => {
    service.getPlayers.mockReturnValue(new Subject<Player[]>());
    const fixture = TestBed.createComponent(ScoreComparison);
    fixture.componentInstance.selectedPlayer = player.id;
    fixture.componentInstance.showPlaylistOptions.set(true);
    fixture.detectChanges();
    const form: HTMLFormElement = fixture.nativeElement.querySelector('.unplayed-playlist');
    const input = form.querySelector<HTMLInputElement>('[formControlName="minStars"]')!;
    input.focus();
    input.value = '6.25';
    input.dispatchEvent(new Event('input', {bubbles: true}));
    form.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true}));
    expect(service.getUnplayedScores).toHaveBeenCalledWith(player.id, 6.25, 7.5, 'DEFAULT');
    fixture.destroy();
  });

  it('hides playlist options until opened and lets the user close them', () => {
    service.getPlayers.mockReturnValue(new Subject<Player[]>());
    const fixture = TestBed.createComponent(ScoreComparison);
    fixture.componentInstance.selectedPlayer = player.id;
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector(
      '.comparison-controls__actions button[aria-controls="unplayed-playlist-options"]');
    expect(button.textContent).toContain('Show unplayed playlist options');
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(fixture.nativeElement.querySelector('.unplayed-playlist')).toBeNull();
    button.click();
    fixture.detectChanges();
    expect(button.getAttribute('aria-expanded')).toBe('true');
    expect(button.textContent).toContain('Hide unplayed playlist options');
    expect(fixture.nativeElement.querySelector('.unplayed-playlist')).not.toBeNull();
    button.click();
    fixture.detectChanges();
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(fixture.nativeElement.querySelector('.unplayed-playlist')).toBeNull();
    fixture.destroy();
  });

  it('starts NF highlighting disabled', () => {
    expect(component.highlightNoFail).toBe(false);
  });

  it('starts the shared-song comparison filter disabled', () => {
    expect(component.sharedSongsOnly).toBe(false);
  });

  it('loads the selected player in both realms when comparing realms', () => {
    component.selectedPlayer = player.id;
    component.compareMode = true;
    component.compareRealms = true;
    component.loadComparison();
    expect(service.getScores).toHaveBeenCalledWith(player.id, 'DEFAULT');
    expect(service.getScores).toHaveBeenCalledWith(player.id, 'PPV3');
    expect(Object.keys(component.scores())).toEqual(['DEFAULT', 'PPV3']);
    expect(component.chartNames()).toEqual({DEFAULT: 'PPv2.9', PPV3: 'PPv3'});
    component.selectedRealm = 'PPV3';
    component.onRealmChange();
    expect(component.selectedOtherRealm).toBe('DEFAULT');
  });

  it('fetches top scores only on demand and refetches on player changes and re-enabling', () => {
    component.selectedPlayer = player.id;
    expect(component.highlightTopScores).toBe(false);
    component.refreshTopScores();
    expect(service.getTopScores).not.toHaveBeenCalled();
    component.highlightTopScores = true;
    component.refreshTopScores();
    component.refreshTopScores();
    expect(service.getTopScores).toHaveBeenCalledTimes(2);
    component.selectedPlayer = '456';
    component.loadComparison();
    expect(service.getTopScores).toHaveBeenLastCalledWith('456', 'DEFAULT');
    component.highlightTopScores = false;
    component.refreshTopScores();
    expect(component.topScores()).toEqual([]);
    component.highlightTopScores = true;
    component.refreshTopScores();
    expect(service.getTopScores).toHaveBeenCalledTimes(4);
    component.compareMode = true;
    component.onCompareModeChange();
    expect(component.topScores()).toEqual([]);
    expect(service.getTopScores).toHaveBeenCalledTimes(4);
  });

  it('cancels stale top-score requests when switching players, disabling the toggle, or destroying the view', () => {
    const first = new Subject<TopScore[]>();
    const second = new Subject<TopScore[]>();
    service.getTopScores.mockReturnValueOnce(first).mockReturnValueOnce(second);
    component.selectedPlayer = '123';
    component.highlightTopScores = true;
    component.refreshTopScores();
    component.selectedPlayer = '456';
    component.refreshTopScores();
    const top: TopScore = {leaderboardId: 1, songHash: 'hash', timeSet: '2026-01-01T12:00:00'};
    first.next([top]);
    first.complete();
    expect(component.topScores()).toEqual([]);
    second.next([top]);
    second.complete();
    expect(component.topScores()).toEqual([top]);
    component.highlightTopScores = false;
    component.refreshTopScores();
    expect(component.topScores()).toEqual([]);
    const last = new Subject<TopScore[]>();
    service.getTopScores.mockReturnValue(last);
    component.highlightTopScores = true;
    component.refreshTopScores();
    component.ngOnDestroy();
    last.next([top]);
    expect(component.topScores()).toEqual([]);
  });

  it('reports top-score failures without hiding the chart and allows a fresh retry', () => {
    component.selectedPlayer = player.id;
    component.highlightTopScores = true;
    service.getTopScores.mockReturnValue(throwError(() => new Error('Unavailable')));
    component.refreshTopScores();
    expect(component.topScoresError()).toContain('Could not load');
    expect(component.error()).toBe('');
    expect(component.topScores()).toEqual([]);
    service.getTopScores.mockReturnValue(of([]));
    component.refreshTopScores();
    expect(component.topScoresError()).toBe('');
  });

  it('adds and selects a player and loads their scores', () => {
    service.addPlayer.mockReturnValue(of(player));
    component.addPlayerForm.controls.playerId.setValue(` ${player.id} `);

    component.addPlayer();

    expect(service.addPlayer).toHaveBeenCalledWith(player.id);
    expect(component.players()).toEqual([player]);
    expect(component.playerNames()[player.id]).toBe(player.name);
    expect(component.selectedPlayer).toBe(player.id);
    expect(service.getScores).toHaveBeenCalledWith(player.id, 'DEFAULT');
    expect(component.addPlayerForm.controls.playerId.value).toBe('');
    expect(component.addingPlayer()).toBe(false);
  });

  it('shows the add-player form from the last player dropdown option', () => {
    service.getPlayers.mockReturnValue(new Subject<Player[]>());
    const fixture = TestBed.createComponent(ScoreComparison);
    fixture.componentInstance.players.set([player]);
    fixture.componentInstance.selectedPlayer = player.id;
    fixture.componentInstance.playerDropdownSelection = player.id;
    fixture.detectChanges();

    const playerSelect = fixture.nativeElement.querySelector('.comparison-controls select') as HTMLSelectElement;
    expect(playerSelect.options[playerSelect.options.length - 1].textContent).toBe('Add player');
    playerSelect.value = fixture.componentInstance.addPlayerOption;
    playerSelect.dispatchEvent(new Event('change', {bubbles: true}));
    fixture.detectChanges();

    expect(fixture.componentInstance.showAddPlayer()).toBe(true);
    expect(fixture.componentInstance.selectedPlayer).toBe(player.id);
    expect(fixture.nativeElement.querySelector('.add-player')).not.toBeNull();
    fixture.destroy();
  });

  it('places score update buttons inside the controls panel', () => {
    service.getPlayers.mockReturnValue(new Subject<Player[]>());
    const fixture = TestBed.createComponent(ScoreComparison);
    fixture.componentInstance.players.set([player]);
    fixture.componentInstance.selectedPlayer = player.id;
    fixture.componentInstance.playerDropdownSelection = player.id;
    fixture.detectChanges();

    const controls = fixture.nativeElement.querySelector('.comparison-controls');
    const footer = controls.querySelector('.comparison-controls__footer');
    expect(footer.querySelector('.highlight-options')).not.toBeNull();
    const actions = footer.querySelector('.comparison-controls__actions');
    expect(actions).not.toBeNull();
    expect(actions.firstElementChild).toBe(actions.querySelector('[aria-controls="unplayed-playlist-options"]'));
    expect(actions.textContent).toContain('Show unplayed playlist options');
    expect(fixture.nativeElement.querySelector('.comparison-page__header')).toBeNull();
    fixture.destroy();
  });

  it('rejects invalid and duplicate ids without an API call', () => {
    component.addPlayerForm.controls.playerId.setValue('../players');
    component.addPlayer();
    expect(component.addPlayerForm.invalid).toBe(true);
    component.players.set([player]);
    component.addPlayerForm.controls.playerId.setValue(player.id);
    component.addPlayer();
    expect(component.addPlayerError()).toContain('already tracked');
    expect(service.addPlayer).not.toHaveBeenCalled();
  });

  it('prevents repeated submissions while registration is pending', () => {
    const response = new Subject<Player>();
    service.addPlayer.mockReturnValue(response);
    component.addPlayerForm.controls.playerId.setValue(player.id);
    component.addPlayer();
    component.addPlayer();
    expect(component.addingPlayer()).toBe(true);
    expect(service.addPlayer).toHaveBeenCalledTimes(1);
    response.next(player);
    response.complete();
    expect(component.addingPlayer()).toBe(false);
  });

  it('keeps the existing comparison player when adding another player', () => {
    component.selectedPlayer = '123';
    component.selectedOtherPlayer = '456';
    service.addPlayer.mockReturnValue(of(player));
    component.addPlayerForm.controls.playerId.setValue(player.id);
    component.addPlayer();
    expect(component.selectedOtherPlayer).toBe('456');
  });

  it('shows a lookup error and allows retrying', () => {
    service.addPlayer.mockReturnValue(throwError(() => ({status: 404})));
    component.addPlayerForm.controls.playerId.setValue(player.id);
    component.addPlayer();
    expect(component.addPlayerError()).toContain('No ScoreSaber player');
    expect(component.addingPlayer()).toBe(false);
    expect(component.players()).toEqual([]);
    expect(component.addPlayerForm.controls.playerId.value).toBe(player.id);

    service.addPlayer.mockReturnValue(of(player));
    component.addPlayer();
    expect(component.addPlayerError()).toBe('');
    expect(component.players()).toEqual([player]);
  });

  it('stops loading when the score request fails', () => {
    component.selectedPlayer = player.id;
    service.getScores.mockReturnValue(throwError(() => new Error('Unavailable')));
    component.loadComparison();
    expect(component.loading()).toBe(false);
    expect(component.error()).toContain('Could not load');
  });

  it('updates all tracked players and shows the per-player popup summary', () => {
    const summary: ScoreUpdateSummary = {
      players: [{playerId: player.id, playerName: player.name, scoresAdded: 5}],
      leaderboardStarsRefreshed: true,
      leaderboardsChanged: 200,
      leaderboardsChecked: 2000,
      leaderboardsSkipped: 2
    };
    component.players.set([player]);
    component.selectedPlayer = player.id;
    service.updateAllScores.mockReturnValue(of(summary));

    component.refreshScores(true);

    expect(service.updateAllScores).toHaveBeenCalledWith();
    expect(service.updateNewScores).not.toHaveBeenCalled();
    expect(component.updateSummary()).toEqual(summary);
    expect(component.refreshing()).toBe(false);
    expect(service.getScores).toHaveBeenCalledWith(player.id, 'DEFAULT');
  });

  it('updates only new scores and displays counts with player names', () => {
    component.players.set([player]);
    component.playerNames.set({[player.id]: player.name});
    component.selectedPlayer = player.id;
    service.updateNewScores.mockReturnValue(of({[player.id]: 3, 'unknown': 1}));

    component.refreshScores(false);

    expect(service.updateNewScores).toHaveBeenCalledOnce();
    expect(service.updateAllScores).not.toHaveBeenCalled();
    expect(component.updateSummary()).toEqual({
      players: [
        {playerId: player.id, playerName: player.name, scoresAdded: 3},
        {playerId: 'unknown', playerName: 'unknown', scoresAdded: 1}
      ],
      leaderboardStarsRefreshed: false,
      leaderboardsChanged: 0,
      leaderboardsChecked: 0,
      leaderboardsSkipped: 0
    });
    expect(component.refreshing()).toBe(false);
    expect(service.getScores).toHaveBeenCalledWith(player.id, 'DEFAULT');
  });

  it('reports a scores-only update failure', () => {
    component.players.set([player]);
    service.updateNewScores.mockReturnValue(throwError(() => new Error('Unavailable')));

    component.refreshScores(false);

    expect(component.refreshing()).toBe(false);
    expect(component.updateSummary()).toBeNull();
    expect(component.error()).toContain('Could not complete');
  });

  it('renders the update summary as a labeled dialog and dismisses it', () => {
    const fixture = TestBed.createComponent(ScoreComparison);
    const summary: ScoreUpdateSummary = {
      players: [{playerId: player.id, playerName: player.name, scoresAdded: 5}],
      leaderboardStarsRefreshed: true,
      leaderboardsChanged: 0,
      leaderboardsChecked: 1,
      leaderboardsSkipped: 2
    };
    fixture.componentInstance.updateSummary.set(summary);
    fixture.detectChanges();
    const dialog: HTMLDialogElement = fixture.nativeElement.querySelector('dialog');
    expect(dialog.open).toBe(true);
    expect(dialog.getAttribute('aria-labelledby')).toBe('update-summary-title');
    expect(dialog.textContent).toContain('New player: 5 scores');
    expect(dialog.textContent).toContain('2 unranked or unavailable leaderboards kept their saved star values.');
    dialog.querySelector<HTMLButtonElement>('[aria-label="Close update summary"]')!.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('dialog')).toBeNull();
    fixture.destroy();
  });
});