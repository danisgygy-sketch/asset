import dotenv from 'dotenv';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const num = (v: string | undefined, d: number) => { const n = Number(v); return v !== undefined && v !== '' && Number.isFinite(n) ? n : d; };
const here = path.dirname(fileURLToPath(import.meta.url));
// .env di root repo (../../.env dari server/src maupun server/dist), lalu cwd. Variabel yang sudah ada di environment tidak ditimpa.
dotenv.config({ path: path.join(here, '../../.env'), quiet: true } as any);
dotenv.config({ quiet: true } as any);

export const config = {
  port: num(process.env.PORT, 8787),
  dataDir: path.resolve(process.env.DATA_DIR ?? path.join(here, '../../data')),
  webDist: path.resolve(process.env.WEB_DIST ?? path.join(here, '../../web/dist')),
  corsOrigin: process.env.CORS_ORIGIN ?? '',
  /** Batas biaya & keselamatan */
  limits: {
    maxConcurrentGames: num(process.env.MAX_CONCURRENT_GAMES, 3),
    requestTimeoutMs: num(process.env.AI_REQUEST_TIMEOUT_MS, 45_000),
    maxRetries: num(process.env.AI_MAX_RETRIES, 1),
    moveMaxTokens: num(process.env.AI_MOVE_MAX_TOKENS, 200),
    chatMaxTokens: num(process.env.AI_CHAT_MAX_TOKENS, 120),
    maxThinkMs: num(process.env.MAX_THINK_MS, 60_000),
    maxPliesDefault: num(process.env.MAX_PLIES, 300),
    chatCooldownMs: num(process.env.CHAT_COOLDOWN_MS, 8_000),
    chatMaxPerMatch: num(process.env.CHAT_MAX_PER_MATCH, 60),
    rateLimitPerMin: num(process.env.RATE_LIMIT_PER_MIN, 240),
    writeRateLimitPerMin: num(process.env.WRITE_RATE_LIMIT_PER_MIN, 60),
  },
  /** API key hanya dibaca di backend. */
  providers: {
    openai: { apiKey: process.env.OPENAI_API_KEY ?? '', baseUrl: process.env.OPENAI_BASE_URL || 'https://api.openai.com/v1', defaultModel: process.env.OPENAI_MODEL ?? '' },
    gemini: { apiKey: process.env.GEMINI_API_KEY ?? '', baseUrl: process.env.GEMINI_BASE_URL || 'https://generativelanguage.googleapis.com/v1beta', defaultModel: process.env.GEMINI_MODEL ?? '' },
    anthropic: { apiKey: process.env.ANTHROPIC_API_KEY ?? '', baseUrl: (process.env.ANTHROPIC_BASE_URL || 'https://api.anthropic.com').replace(/\/+$/, '').replace(/\/v1$/, ''), defaultModel: process.env.ANTHROPIC_MODEL ?? '' },
    deepseek: { apiKey: process.env.DEEPSEEK_API_KEY ?? '', baseUrl: process.env.DEEPSEEK_BASE_URL || 'https://api.deepseek.com', defaultModel: process.env.DEEPSEEK_MODEL ?? '' },
  },
  stockfish: {
    /** Path biner Stockfish native (opsional). Jika kosong, pakai paket npm `stockfish` (WASM). */
    binaryPath: process.env.STOCKFISH_PATH ?? '',
    wasmFlavor: process.env.STOCKFISH_FLAVOR ?? 'lite-single',
  },
};
export type AppConfig = typeof config;
