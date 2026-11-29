import { config } from './config.js';
import type { Storage } from './storage/storage.js';
import type { ChatIntensity } from './types.js';
import { clamp } from './util/misc.js';

export interface AppSettings {
  maxConcurrentGames: number;
  defaultSpeedMs: number;
  maxThinkMs: number;
  maxPlies: number;
  chat: { intensity: ChatIntensity; frequency: number; cooldownMs: number; maxMessages: number };
  illegalPolicy: 'fallback' | 'forfeit';
  maxIllegalIncidents: number;
}

export const defaultSettings = (): AppSettings => ({
  maxConcurrentGames: config.limits.maxConcurrentGames,
  defaultSpeedMs: 800,
  maxThinkMs: Math.min(30_000, config.limits.maxThinkMs),
  maxPlies: config.limits.maxPliesDefault,
  chat: { intensity: 'competitive', frequency: 0.5, cooldownMs: config.limits.chatCooldownMs, maxMessages: config.limits.chatMaxPerMatch },
  illegalPolicy: 'fallback',
  maxIllegalIncidents: 3,
});

export function sanitizeSettings(input: any, base: AppSettings): AppSettings {
  const n = (v: any, lo: number, hi: number, d: number) => (Number.isFinite(Number(v)) && v !== null && v !== '' ? clamp(Math.round(Number(v)), lo, hi) : d);
  const c = input?.chat ?? {};
  return {
    maxConcurrentGames: n(input?.maxConcurrentGames, 1, 10, base.maxConcurrentGames),
    defaultSpeedMs: n(input?.defaultSpeedMs, 0, 10_000, base.defaultSpeedMs),
    maxThinkMs: n(input?.maxThinkMs, 1000, config.limits.maxThinkMs, base.maxThinkMs),
    maxPlies: n(input?.maxPlies, 20, 1000, base.maxPlies),
    chat: {
      intensity: (['off', 'friendly', 'competitive', 'trash_talk'] as const).includes(c.intensity) ? c.intensity : base.chat.intensity,
      frequency: Number.isFinite(Number(c.frequency)) && c.frequency !== undefined ? clamp(Number(c.frequency), 0, 1) : base.chat.frequency,
      cooldownMs: n(c.cooldownMs, 0, 120_000, base.chat.cooldownMs),
      maxMessages: n(c.maxMessages, 0, 500, base.chat.maxMessages),
    },
    illegalPolicy: input?.illegalPolicy === 'forfeit' ? 'forfeit' : input?.illegalPolicy === 'fallback' ? 'fallback' : base.illegalPolicy,
    maxIllegalIncidents: n(input?.maxIllegalIncidents, 1, 20, base.maxIllegalIncidents),
  };
}

export class SettingsService {
  private cur = defaultSettings();
  constructor(private storage: Storage) {}
  async load() { const s = await this.storage.get<AppSettings>('settings', 'app'); if (s) this.cur = sanitizeSettings(s, defaultSettings()); }
  get() { return this.cur; }
  async update(patch: any) { this.cur = sanitizeSettings({ ...this.cur, ...patch, chat: { ...this.cur.chat, ...(patch?.chat ?? {}) } }, this.cur); await this.storage.put('settings', 'app', this.cur); return this.cur; }
}
