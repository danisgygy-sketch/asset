import type { ChatMessage, ChatIntensity, ChatTrigger, Color, PlayerConfig, PlayerInfo, ProviderId } from '../types.js';

export interface TokenUsage { inputTokens?: number; outputTokens?: number }

export interface MoveContext {
  player: PlayerConfig;
  fen: string;
  color: Color;                 // warna yang dimainkan AI ini
  turn: Color;                  // giliran saat ini (== color)
  history: string[];            // SAN, urut
  legalSan: string[];
  legalUci: string[];
  /** Diisi pada percobaan ulang setelah langkah ilegal. */
  feedback?: { attempted: string; legalSan: string[] };
  opponentName: string;
  signal: AbortSignal;
  timeoutMs: number;
}
export interface MoveResult { move: string; usage?: TokenUsage; meta?: Record<string, unknown> }

export interface ChatContext {
  /** Config pembicara (untuk Stockfish dengan "suara", ini config player pemilik suara). */
  speaker: PlayerConfig;
  speakerName: string;
  speakerColor: Color;
  opponentName: string;
  persona: PlayerConfig['persona'];
  intensity: Exclude<ChatIntensity, 'off'>;
  trigger: ChatTrigger;
  fen: string;
  moveNumber: number;
  lastMoves: { color: Color; san: string }[];   // beberapa langkah terakhir
  materialDiff: number;                         // + = White unggul
  recentChat: ChatMessage[];                    // riwayat singkat
  /** Pesan lawan yang TIDAK DIPERCAYA. Hanya konten percakapan. */
  opponentMessage?: string;
  /** Hanya untuk Stockfish yang bicara sendiri (komentar bawaan). */
  engineMove?: string;
  signal: AbortSignal;
  timeoutMs: number;
}
export interface ChatResult { text: string; usage?: TokenUsage; source: 'llm' | 'mock' | 'engine-canned' }

export interface AIAdapter {
  readonly provider: ProviderId;
  /** Apakah adapter siap dipakai (API key tersedia, dsb). */
  availability(player?: PlayerConfig): { ok: boolean; reason?: string };
  getPlayerInfo(player: PlayerConfig): PlayerInfo;
  generateMove(ctx: MoveContext): Promise<MoveResult>;
  generateChatMessage(ctx: ChatContext): Promise<ChatResult>;
}

export class ProviderError extends Error {
  constructor(message: string, public status?: number, public retryable = false) { super(message); this.name = 'ProviderError'; }
}
