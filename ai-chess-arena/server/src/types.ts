export type ProviderId = 'openai' | 'gemini' | 'anthropic' | 'deepseek' | 'stockfish' | 'mock';
export type Persona =
  | 'competitive' | 'aggressive' | 'calm' | 'sarcastic' | 'humorous'
  | 'analytical' | 'friendly' | 'trash_talker' | 'silent_professional';
export type PlayStyle = 'aggressive' | 'defensive' | 'positional' | 'tactical' | 'gambit' | 'balanced';
export type ChatIntensity = 'off' | 'friendly' | 'competitive' | 'trash_talk';
export type Color = 'w' | 'b';

export const PERSONAS: Persona[] = ['competitive', 'aggressive', 'calm', 'sarcastic', 'humorous', 'analytical', 'friendly', 'trash_talker', 'silent_professional'];
export const PLAY_STYLES: PlayStyle[] = ['aggressive', 'defensive', 'positional', 'tactical', 'gambit', 'balanced'];
export const INTENSITIES: ChatIntensity[] = ['off', 'friendly', 'competitive', 'trash_talk'];

/** Konfigurasi satu AI player (disimpan, bisa diedit lewat Player Manager). */
export interface PlayerConfig {
  id: string;
  name: string;
  provider: ProviderId;
  modelId: string;
  persona: Persona;
  playStyle: PlayStyle;
  temperature?: number;
  maxTokens?: number;
  chatEnabled: boolean;
  /** Hanya Stockfish: pakai persona LLM milik player lain sebagai "suara" chat. */
  chatVoiceId?: string;
  /** Hanya Stockfish: kekuatan engine. */
  engine?: { skillLevel?: number; moveTimeMs?: number; depth?: number };
  color?: string; // warna avatar
  builtin?: boolean;
  createdAt: number;
  // statistik & rating
  elo: number;
  stats: PlayerStats;
}

export interface PlayerStats {
  games: number; wins: number; losses: number; draws: number;
  totalThinkMs: number; thinkMoves: number; illegalMoves: number; providerErrors: number;
}
export const emptyStats = (): PlayerStats => ({ games: 0, wins: 0, losses: 0, draws: 0, totalThinkMs: 0, thinkMoves: 0, illegalMoves: 0, providerErrors: 0 });

export interface PlayerInfo {
  name: string; provider: ProviderId; modelId: string; persona: Persona; playStyle: PlayStyle;
  isLLM: boolean; isDemo: boolean; canChat: boolean; label: string;
}

export interface Usage { inputTokens: number; outputTokens: number; requests: number }
export const addUsage = (a: Usage, b: Partial<Usage>): Usage => ({
  inputTokens: a.inputTokens + (b.inputTokens ?? 0),
  outputTokens: a.outputTokens + (b.outputTokens ?? 0),
  requests: a.requests + (b.requests ?? 0),
});

export type GameResult = '1-0' | '0-1' | '1/2-1/2' | '*';
export type MatchStatus = 'created' | 'running' | 'paused' | 'finished' | 'aborted';
export type Termination =
  | 'checkmate' | 'stalemate' | 'threefold_repetition' | 'fifty_move' | 'insufficient_material'
  | 'resignation' | 'forfeit_illegal' | 'forfeit_errors' | 'forfeit_timeout' | 'move_limit' | 'aborted';

export interface MoveRecord {
  ply: number; color: Color; san: string; uci: string; fen: string;
  thinkMs: number; capture?: boolean; check?: boolean;
  /** true jika langkah diganti langkah acak karena AI gagal. */
  fallback?: boolean; retried?: boolean;
}

export type ChatKind = 'COMMENT' | 'TAUNT' | 'REACTION' | 'SYSTEM';
export interface ChatMessage {
  id: string; ts: number; ply: number;
  kind: ChatKind;
  /** null = pesan sistem / penonton */
  color: Color | null;
  senderName: string;
  text: string;
  trigger: ChatTrigger | 'spectator';
  /** sumber teks: model LLM, mock (DEMO), atau komentar bawaan engine */
  source: 'llm' | 'mock' | 'engine-canned' | 'system' | 'spectator';
  voicedBy?: string;
  replyTo?: string;
}
export type ChatTrigger = 'start' | 'move' | 'capture' | 'check' | 'blunder' | 'checkmate' | 'reply' | 'end';

export interface MatchSettings {
  speedMs: number;            // jeda minimal antar langkah (untuk tontonan)
  maxThinkMs: number;         // batas berpikir per langkah
  maxPlies: number;           // batas langkah (adjudikasi seri)
  illegalPolicy: 'fallback' | 'forfeit';
  maxIllegalIncidents: number; // forfeit setelah sekian insiden
  chat: { intensity: ChatIntensity; frequency: number; cooldownMs: number; maxMessages: number };
}

export interface PlayerSnapshot {
  id: string; name: string; provider: ProviderId; modelId: string;
  persona: Persona; playStyle: PlayStyle; color?: string; isDemo: boolean;
  chatEnabled: boolean; chatVoice?: string; eloBefore: number;
  config: PlayerConfig; voiceConfig?: PlayerConfig;
}

export interface MatchRecord {
  id: string;
  status: MatchStatus;
  white: PlayerSnapshot; black: PlayerSnapshot;
  settings: MatchSettings;
  demo: boolean;
  fen: string; startFen: string;
  moves: MoveRecord[];
  chat: ChatMessage[];
  result: GameResult; termination?: Termination;
  createdAt: number; startedAt?: number; finishedAt?: number;
  thinkMs: { w: number; b: number };
  illegal: { w: number; b: number };
  errors: { w: number; b: number };
  usage: { w: Usage; b: Usage };
  tournamentId?: string;
  ratingChange?: { w: number; b: number };
  analysis?: MatchAnalysis;
  pgn: string;
}

export interface MoveAnalysis {
  ply: number; san: string; color: Color; evalBeforeCp: number; evalAfterCp: number;
  bestMove: string; bestMoveSan: string; cpLoss: number;
  classification: 'best' | 'good' | 'inaccuracy' | 'mistake' | 'blunder';
}
export interface MatchAnalysis {
  engine: string; depth: number; analyzedAt: number;
  moves: MoveAnalysis[];
  summary: { w: Record<string, number>; b: Record<string, number> };
  opening?: string[];
}

export type MatchEvent =
  | { type: 'snapshot'; match: MatchRecord }
  | { type: 'status'; status: MatchStatus; text?: string }
  | { type: 'thinking'; color: Color; name: string }
  | { type: 'move'; move: MoveRecord; thinkMs: number; totals: { w: number; b: number } }
  | { type: 'illegal'; color: Color; attempted: string; attempt: number; policy: string }
  | { type: 'chat'; message: ChatMessage }
  | { type: 'chat_typing'; color: Color; name: string }
  | { type: 'error'; color?: Color; message: string }
  | { type: 'finished'; result: GameResult; termination: Termination; ratingChange?: { w: number; b: number } }
  | { type: 'settings'; settings: MatchSettings };
