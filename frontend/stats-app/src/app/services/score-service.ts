import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../environments/environment';
import {LeaderboardMetadata, Player, Score, ScoreUpdateSummary, TopScore} from '../models/score';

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

  getScores(playerId: string): Observable<Score[]> {
    return this.http.get<Score[]>(`${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores`);
  }

  getTopScores(playerId: string): Observable<TopScore[]> {
    return this.http.get<TopScore[]>(`${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/top`, {
      headers: {'Cache-Control': 'no-cache, no-store'}
    });
  }

  getUnplayedScores(playerId: string, minStars: number, maxStars: number): Observable<LeaderboardMetadata[]> {
    return this.http.get<LeaderboardMetadata[]>(
      `${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/unplayed`,
      {params: {minStars, maxStars}, headers: {'Cache-Control': 'no-cache, no-store'}}
    );
  }

  compareScores(playerId: string, otherPlayerId: string): Observable<Record<string, Score[]>> {
    return this.http.get<Record<string, Score[]>>(
      `${this.baseUrl}/players/${encodeURIComponent(playerId)}/scores/compare/${encodeURIComponent(otherPlayerId)}`
    );
  }

  updateAllScores(refreshLeaderboardStars: boolean): Observable<ScoreUpdateSummary> {
    return this.http.post<ScoreUpdateSummary>(`${this.baseUrl}/players/scores/update`, {refreshLeaderboardStars});
  }
}
