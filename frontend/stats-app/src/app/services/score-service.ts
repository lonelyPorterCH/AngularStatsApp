import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../environments/environment';
import {LeaderboardMetadata, Player, Score, ScoreUpdateSummary, TopScore} from '../models/score';

export type Realm = 'DEFAULT' | 'PPV3';

@Injectable({providedIn: 'root'})
export class ScoreService {
  private readonly baseUrl = environment.scoresApiBaseUrl;

  constructor(private readonly http: HttpClient) {
  }

  getPlayers(): Observable<Player[]> {
    return this.http.get<Player[]>(`${this.baseUrl}/players/details`);
  }

  addPlayer(playerId: string): Observable<Player> {
    return this.http.post<Player>(`${this.baseUrl}/players/${encodeURIComponent(playerId)}`, {});
  }

  getScores(playerId: string, realm: Realm = 'DEFAULT'): Observable<Score[]> {
    return this.http.get<Score[]>(`${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores`, {params: {realm}});
  }

  getTopScores(playerId: string, realm: Realm = 'DEFAULT'): Observable<TopScore[]> {
    return this.http.get<TopScore[]>(`${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/top`, {
      headers: {'Cache-Control': 'no-cache, no-store'}, params: {realm}
    });
  }

  getUnplayedScores(playerId: string, minStars: number, maxStars: number, realm: Realm = 'DEFAULT'): Observable<LeaderboardMetadata[]> {
    return this.http.get<LeaderboardMetadata[]>(
      `${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/unplayed`,
      {params: {minStars, maxStars, realm}, headers: {'Cache-Control': 'no-cache, no-store'}}
    );
  }

  compareScores(playerId: string, otherPlayerId: string, realm: Realm = 'DEFAULT'): Observable<Record<string, Score[]>> {
    return this.http.get<Record<string, Score[]>>(
      `${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/compare/${encodeURIComponent(otherPlayerId)}`,
      {params: {realm}}
    );
  }

  updateAllScores(): Observable<ScoreUpdateSummary> {
    return this.http.post<ScoreUpdateSummary>(`${this.baseUrl}/players/scores/update`, {});
  }

  updateNewScores(): Observable<Record<string, number>> {
    return this.http.post<Record<string, number>>(`${this.baseUrl}/players/scores/update-new`, {});
  }
}
