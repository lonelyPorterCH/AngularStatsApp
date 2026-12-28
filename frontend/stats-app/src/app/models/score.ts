export interface Player {
  id: string;
  name: string;
  country: string;
  rank: number | null;
}

export interface SongDifficulty {
  characteristic: string;
  name: 'Easy' | 'Normal' | 'Hard' | 'Expert' | 'ExpertPlus';
}

export interface LeaderboardMetadata {
  leaderboardId: number;
  songName: string;
  levelAuthorName: string;
  stars: number;
  songHash: string;
  difficulty?: SongDifficulty | null;
}

export interface Score extends LeaderboardMetadata {
  timeSetMillis: number;
  accuracy: number;
  timeSet: string;
  noFail?: boolean | null;
  fullCombo?: boolean | null;
}

export interface PlayerScoreUpdate {
  playerId: string;
  playerName: string;
  scoresAdded: number;
}

export interface TopScore {
  leaderboardId: number;
  songHash: string;
  timeSet: string;
}

export interface ScoreUpdateSummary {
  players: PlayerScoreUpdate[];
  leaderboardStarsRefreshed: boolean;
  leaderboardsChanged: number;
  leaderboardsChecked: number;
  leaderboardsSkipped: number;
}
