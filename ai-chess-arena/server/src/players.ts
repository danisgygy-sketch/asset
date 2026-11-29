import { config } from './config.js';
import { DEFAULT_ELO, eloDelta } from './rating/elo.js';
import type { AdapterRegistry } from './ai/registry.js';
import type { Storage } from './storage/storage.js';
import { INTENSITIES, PERSONAS, PLAY_STYLES, emptyStats, type GameResult, type MatchRecord, type PlayerConfig, type PlayerSnapshot, type ProviderId } from './types.js';
import { clamp, uid } from './util/misc.js';

const PROVIDERS: ProviderId[] = ['openai', 'gemini', 'anthropic', 'deepseek', 'stockfish', 'mock'];
void INTENSITIES;

export class PlayerService {
  constructor(private storage: Storage, private registry: AdapterRegistry) {}

  async init() {
    const existing = await this.storage.list<PlayerConfig>('players');
    if (existing.length) return;
    const P = config.providers;
    const mk = (id: string, name: string, provider: ProviderId, modelId: string, persona: PlayerConfig['persona'], playStyle: PlayerConfig['playStyle'], color: string, extra: Partial<PlayerConfig> = {}): PlayerConfig => ({
      id, name, provider, modelId, persona, playStyle, chatEnabled: true, color, builtin: true, createdAt: Date.now(), elo: DEFAULT_ELO, stats: emptyStats(), ...extra,
    });
    const seeds = [
      mk('mock-alpha', 'Mock Alpha', 'mock', 'mock-greedy', 'competitive', 'aggressive', '#22d3ee'),
      mk('mock-beta', 'Mock Beta', 'mock', 'mock-greedy', 'trash_talker', 'tactical', '#f472b6'),
      mk('mock-glitch', 'Mock Glitch', 'mock', 'mock-buggy', 'humorous', 'balanced', '#fbbf24'),
      mk('stockfish', 'Stockfish', 'stockfish', 'stockfish-19', 'silent_professional', 'balanced', '#a3e635', { engine: { skillLevel: 20, moveTimeMs: 400 } }),
      mk('stockfish-lv5', 'Stockfish Lv5', 'stockfish', 'stockfish-19', 'silent_professional', 'balanced', '#84cc16', { engine: { skillLevel: 5, moveTimeMs: 150 } }),
      mk('gpt', 'GPT', 'openai', P.openai.defaultModel, 'competitive', 'balanced', '#34d399', { temperature: undefined }),
      mk('gemini', 'Gemini', 'gemini', P.gemini.defaultModel, 'sarcastic', 'tactical', '#60a5fa'),
      mk('claude', 'Claude', 'anthropic', P.anthropic.defaultModel || 'claude-sonnet-5-5', 'calm', 'positional', '#fb923c'),
      mk('deepseek', 'DeepSeek', 'deepseek', P.deepseek.defaultModel || 'deepseek-chat', 'analytical', 'defensive', '#818cf8'),
    ];
    for (const s of seeds) await this.storage.put('players', s.id, s);
  }

  async list() { return (await this.storage.list<PlayerConfig>('players')).sort((a, b) => a.createdAt - b.createdAt || a.name.localeCompare(b.name)); }
  get(id: string) { return this.storage.get<PlayerConfig>('players', id); }

  private sanitize(input: any, base?: PlayerConfig): PlayerConfig {
    const name = String(input.name ?? base?.name ?? '').trim().slice(0, 40);
    if (!name) throw new HttpError(400, 'Nama wajib diisi');
    const provider = (input.provider ?? base?.provider) as ProviderId;
    if (!PROVIDERS.includes(provider) || !this.registry.has(provider)) throw new HttpError(400, 'Provider tidak valid');
    const persona = input.persona ?? base?.persona ?? 'competitive';
    const playStyle = input.playStyle ?? base?.playStyle ?? 'balanced';
    if (!PERSONAS.includes(persona)) throw new HttpError(400, 'Persona tidak valid');
    if (!PLAY_STYLES.includes(playStyle)) throw new HttpError(400, 'Gaya bermain tidak valid');
    const t = input.temperature === null || input.temperature === '' ? undefined : input.temperature ?? base?.temperature;
    const mt = input.maxTokens === null || input.maxTokens === '' ? undefined : input.maxTokens ?? base?.maxTokens;
    const eng = input.engine ?? base?.engine;
    return {
      id: base?.id ?? (String(input.id ?? '').match(/^[a-z0-9-]{2,40}$/) ? String(input.id) : uid('p-')),
      name, provider,
      modelId: String(input.modelId ?? base?.modelId ?? '').trim().slice(0, 120),
      persona, playStyle,
      temperature: t === undefined ? undefined : clamp(Number(t), 0, 2),
      maxTokens: mt === undefined ? undefined : clamp(Math.round(Number(mt)), 16, 4000),
      chatEnabled: input.chatEnabled ?? base?.chatEnabled ?? true,
      chatVoiceId: input.chatVoiceId === '' ? undefined : (input.chatVoiceId ?? base?.chatVoiceId),
      engine: provider === 'stockfish' ? {
        skillLevel: clamp(Math.round(Number(eng?.skillLevel ?? 20)), 0, 20),
        moveTimeMs: clamp(Math.round(Number(eng?.moveTimeMs ?? 400)), 20, 10_000),
      } : undefined,
      color: String(input.color ?? base?.color ?? '#22d3ee').slice(0, 9),
      builtin: base?.builtin,
      createdAt: base?.createdAt ?? Date.now(),
      elo: base?.elo ?? DEFAULT_ELO,
      stats: base?.stats ?? emptyStats(),
    };
  }

  async create(input: any) { const p = this.sanitize(input); if (await this.get(p.id)) throw new HttpError(409, 'ID sudah dipakai'); await this.storage.put('players', p.id, p); return p; }
  async update(id: string, input: any) {
    const base = await this.get(id); if (!base) throw new HttpError(404, 'Player tidak ditemukan');
    const p = this.sanitize({ ...input, provider: input.provider ?? base.provider }, base); await this.storage.put('players', id, p); return p;
  }
  async remove(id: string) { if (!(await this.get(id))) throw new HttpError(404, 'Player tidak ditemukan'); await this.storage.delete('players', id); }

  async snapshot(id: string): Promise<PlayerSnapshot> {
    const p = await this.get(id);
    if (!p) throw new HttpError(404, `Player ${id} tidak ditemukan`);
    const info = this.registry.get(p.provider).getPlayerInfo(p);
    let voice: PlayerConfig | undefined;
    if (p.provider === 'stockfish' && p.chatVoiceId) {
      voice = (await this.get(p.chatVoiceId)) ?? undefined;
      if (voice && voice.provider === 'stockfish') voice = undefined;
    }
    return { id: p.id, name: p.name, provider: p.provider, modelId: info.modelId, persona: p.persona, playStyle: p.playStyle, color: p.color, isDemo: info.isDemo, chatEnabled: p.chatEnabled, chatVoice: voice?.name, eloBefore: p.elo, config: p, voiceConfig: voice };
  }

  /** Perbarui Elo + statistik setelah match selesai. */
  async applyResult(m: MatchRecord): Promise<{ w: number; b: number } | undefined> {
    if (m.result === '*') return undefined;
    const [w, b] = await Promise.all([this.get(m.white.id), this.get(m.black.id)]);
    const score = m.result === '1-0' ? 1 : m.result === '0-1' ? 0 : 0.5;
    const [dw, db] = eloDelta(w?.elo ?? m.white.eloBefore, b?.elo ?? m.black.eloBefore, score);
    const upd = async (p: PlayerConfig | null, color: 'w' | 'b', delta: number, sc: number) => {
      if (!p) return;
      p.elo += delta; p.stats.games++;
      if (sc === 1) p.stats.wins++; else if (sc === 0) p.stats.losses++; else p.stats.draws++;
      const own = m.moves.filter((x) => x.color === color && !x.fallback);
      p.stats.totalThinkMs += own.reduce((a, x) => a + x.thinkMs, 0); p.stats.thinkMoves += own.length;
      p.stats.illegalMoves += m.illegal[color]; p.stats.providerErrors += m.errors[color];
      await this.storage.put('players', p.id, p);
    };
    await upd(w, 'w', dw, score); await upd(b, 'b', db, 1 - score);
    return { w: dw, b: db };
  }
}

export class HttpError extends Error { constructor(public status: number, message: string) { super(message); } }
export type { GameResult };
