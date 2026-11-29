import type { MatchRecord, PlayerConfig, MatchEvent, ChatMessage } from '@server/types';

export type { MatchRecord, PlayerConfig, MatchEvent, ChatMessage };
export type PlayerRow = PlayerConfig & { availability: { ok: boolean; reason?: string }; info: { label: string; isDemo: boolean; isLLM: boolean } };
export type MatchSummary = Omit<MatchRecord, 'moves' | 'chat' | 'analysis'> & { moveCount: number; chatCount: number; analyzed: boolean; lastMove?: string };
export interface Meta {
  providers: { id: string; configured: boolean; defaultModel: string; demo: boolean }[];
  personas: string[]; playStyles: string[]; intensities: string[]; formats: string[];
  limits: { maxConcurrentGames: number; running: number };
}
export interface AppSettings {
  maxConcurrentGames: number; defaultSpeedMs: number; maxThinkMs: number; maxPlies: number;
  chat: { intensity: string; frequency: number; cooldownMs: number; maxMessages: number };
  illegalPolicy: 'fallback' | 'forfeit'; maxIllegalIncidents: number;
}
export interface LeaderRow { id: string; name: string; provider: string; modelId: string; color?: string; demo: boolean; elo: number; games: number; wins: number; losses: number; draws: number; winRate: number; avgThinkMs: number; illegalMoves: number; providerErrors: number }
export interface TGame { index: number; whiteId: string; blackId: string; matchId?: string; status: string; result?: string }
export interface TPairing { id: string; round: number; a: string; b: string | null; bye?: boolean; games: TGame[]; status: string; winnerId?: string | null; baseGames: number }
export interface Tournament {
  id: string; name: string; format: string; playerIds: string[]; status: string; winnerId?: string | null; note?: string; demo: boolean; createdAt: number;
  settings: { gamesPerTie: number; tieBreak: string; parallel: number };
  rounds: { round: number; pairings: TPairing[] }[];
  standings: { playerId: string; played: number; wins: number; draws: number; losses: number; points: number; sonnebornBerger: number; rank: number }[];
}

export class ApiError extends Error { constructor(public status: number, message: string) { super(message); } }

async function req<T>(method: string, url: string, body?: unknown): Promise<T> {
  const res = await fetch(url, { method, headers: body !== undefined ? { 'content-type': 'application/json' } : undefined, body: body !== undefined ? JSON.stringify(body) : undefined });
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  let data: any; try { data = text ? JSON.parse(text) : undefined; } catch { data = undefined; }
  if (!res.ok) throw new ApiError(res.status, data?.error ?? `HTTP ${res.status}`);
  return data as T;
}
const get = <T,>(u: string) => req<T>('GET', u);
const post = <T,>(u: string, b: unknown = {}) => req<T>('POST', u, b);

export const api = {
  meta: () => get<Meta>('/api/meta'),
  settings: () => get<AppSettings>('/api/settings'),
  saveSettings: (s: Partial<AppSettings>) => req<AppSettings>('PUT', '/api/settings', s),
  usage: () => get<{ usage: { provider: string; modelId: string; requests: number; inputTokens: number; outputTokens: number; errors: number; lastError?: string }[]; errors: { ts: number; scope: string; message: string }[]; note: string }>('/api/usage'),
  players: () => get<PlayerRow[]>('/api/players'),
  createPlayer: (p: unknown) => post<PlayerConfig>('/api/players', p),
  updatePlayer: (id: string, p: unknown) => req<PlayerConfig>('PUT', `/api/players/${id}`, p),
  deletePlayer: (id: string) => req<void>('DELETE', `/api/players/${id}`),
  leaderboard: () => get<LeaderRow[]>('/api/leaderboard'),
  matches: () => get<MatchSummary[]>('/api/matches'),
  match: (id: string) => get<MatchRecord>(`/api/matches/${id}`),
  createMatch: (b: unknown) => post<MatchRecord>('/api/matches', b),
  startMatch: (id: string) => post<MatchRecord>(`/api/matches/${id}/start`),
  pauseMatch: (id: string) => post<MatchRecord>(`/api/matches/${id}/pause`),
  resumeMatch: (id: string) => post<MatchRecord>(`/api/matches/${id}/resume`),
  abortMatch: (id: string) => post<MatchRecord>(`/api/matches/${id}/abort`),
  restartMatch: (id: string) => post<MatchRecord>(`/api/matches/${id}/restart`),
  deleteMatch: (id: string) => req<void>('DELETE', `/api/matches/${id}`),
  matchSettings: (id: string, b: unknown) => req('PATCH', `/api/matches/${id}/settings`, b),
  sendChat: (id: string, text: string) => post<ChatMessage>(`/api/matches/${id}/chat`, { text }),
  askToTalk: (id: string, color: 'w' | 'b') => post(`/api/matches/${id}/chat`, { ask: color }),
  analyze: (id: string) => post(`/api/matches/${id}/analyze`),
  analysis: (id: string) => get<{ job: { status: string; progress: number; total: number; error?: string } | null; analysis: MatchRecord['analysis'] | null }>(`/api/matches/${id}/analysis`),
  tournaments: () => get<Tournament[]>('/api/tournaments'),
  tournament: (id: string) => get<Tournament>(`/api/tournaments/${id}`),
  createTournament: (b: unknown) => post<Tournament>('/api/tournaments', b),
  tAction: (id: string, a: 'start' | 'pause' | 'resume' | 'abort') => post<Tournament>(`/api/tournaments/${id}/${a}`),
  deleteTournament: (id: string) => req<void>('DELETE', `/api/tournaments/${id}`),
};

export const pgnUrl = (id: string) => `/api/matches/${id}/pgn`;
