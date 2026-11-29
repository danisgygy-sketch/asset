import { EventEmitter } from 'node:events';
import type { AdapterRegistry } from '../ai/registry.js';
import { START_FEN, ChessGame } from '../chess/game.js';
import { HttpError, type PlayerService } from '../players.js';
import type { SettingsService } from '../settings.js';
import type { Storage } from '../storage/storage.js';
import type { ChatTrigger, Color, MatchEvent, MatchRecord, MatchSettings } from '../types.js';
import { logger } from '../util/logger.js';
import { clamp, uid } from '../util/misc.js';
import { MatchController } from './controller.js';

export interface CreateMatchInput {
  whiteId: string; blackId: string;
  speedMs?: number; maxThinkMs?: number; maxPlies?: number;
  illegalPolicy?: 'fallback' | 'forfeit';
  chat?: Partial<MatchSettings['chat']>;
  tournamentId?: string;
  startFen?: string;
}

/** Mengelola semua match: pembuatan, kontrol, langganan event (SSE), dan pemulihan setelah restart. */
export class MatchManager {
  private controllers = new Map<string, MatchController>();
  private buses = new Map<string, EventEmitter>();
  readonly events = new EventEmitter();
  /** Opsi injeksi untuk tes. */
  chatRng?: () => number;
  moveRng?: () => number;

  constructor(
    private storage: Storage, private registry: AdapterRegistry,
    private players: PlayerService, private settings: SettingsService,
  ) {}

  /** Match yang sedang 'running' saat server mati ditandai 'paused' agar bisa dilanjutkan. */
  async init() {
    for (const m of await this.storage.list<MatchRecord>('matches')) {
      if (m.status === 'running') { m.status = 'paused'; await this.storage.put('matches', m.id, m); }
    }
  }

  runningCount() { return [...this.controllers.values()].filter((c) => c.record.status === 'running').length; }

  async create(input: CreateMatchInput): Promise<MatchRecord> {
    if (!input.whiteId || !input.blackId) throw new HttpError(400, 'whiteId dan blackId wajib');
    if (input.whiteId === input.blackId) throw new HttpError(400, 'Pilih dua player berbeda (duplikat player untuk mirror match)');
    const [white, black] = await Promise.all([this.players.snapshot(input.whiteId), this.players.snapshot(input.blackId)]);
    for (const s of [white, black]) {
      const a = this.registry.get(s.config.provider).availability(s.config);
      if (!a.ok) throw new HttpError(400, `${s.name}: ${a.reason}`);
    }
    const app = this.settings.get();
    const chat = { ...app.chat, ...(input.chat ?? {}) };
    const settings: MatchSettings = {
      speedMs: clamp(Number(input.speedMs ?? app.defaultSpeedMs), 0, 10_000),
      maxThinkMs: clamp(Number(input.maxThinkMs ?? app.maxThinkMs), 1000, 120_000),
      maxPlies: clamp(Number(input.maxPlies ?? app.maxPlies), 20, 1000),
      illegalPolicy: input.illegalPolicy ?? app.illegalPolicy,
      maxIllegalIncidents: app.maxIllegalIncidents,
      chat: { intensity: chat.intensity, frequency: clamp(Number(chat.frequency), 0, 1), cooldownMs: clamp(Number(chat.cooldownMs), 0, 120_000), maxMessages: clamp(Number(chat.maxMessages), 0, 500) },
    };
    const startFen = input.startFen ?? START_FEN;
    try { new ChessGame(startFen); } catch { throw new HttpError(400, 'FEN awal tidak valid'); }
    const rec: MatchRecord = {
      id: uid('m-'), status: 'created', white, black, settings, demo: white.isDemo || black.isDemo,
      fen: startFen, startFen, moves: [], chat: [], result: '*',
      createdAt: Date.now(), thinkMs: { w: 0, b: 0 }, illegal: { w: 0, b: 0 }, errors: { w: 0, b: 0 },
      usage: { w: { inputTokens: 0, outputTokens: 0, requests: 0 }, b: { inputTokens: 0, outputTokens: 0, requests: 0 } },
      tournamentId: input.tournamentId, pgn: '',
    };
    rec.pgn = new ChessGame(startFen).pgn({ White: white.name, Black: black.name }, '*');
    await this.storage.put('matches', rec.id, rec);
    this.ensureController(rec);
    return rec;
  }

  private bus(id: string) {
    let b = this.buses.get(id);
    if (!b) { b = new EventEmitter(); b.setMaxListeners(100); this.buses.set(id, b); }
    return b;
  }

  private ensureController(rec: MatchRecord): MatchController {
    let c = this.controllers.get(rec.id);
    if (c) return c;
    c = new MatchController({
      record: rec, registry: this.registry, storage: this.storage,
      emit: (e) => this.bus(rec.id).emit('event', e),
      onFinish: async (m) => {
        const rc = await this.players.applyResult(m);
        queueMicrotask(() => this.events.emit('finished', m));
        return rc;
      },
      rng: this.moveRng, chatRng: this.chatRng,
    });
    this.controllers.set(rec.id, c);
    return c;
  }

  private async controllerFor(id: string): Promise<MatchController> {
    const live = this.controllers.get(id);
    if (live) return live;
    const rec = await this.storage.get<MatchRecord>('matches', id);
    if (!rec) throw new HttpError(404, 'Match tidak ditemukan');
    return this.ensureController(rec);
  }

  async get(id: string): Promise<MatchRecord> { return (await this.controllerFor(id)).record; }

  async list(): Promise<MatchRecord[]> {
    const stored = await this.storage.list<MatchRecord>('matches');
    return stored.map((m) => this.controllers.get(m.id)?.record ?? m).sort((a, b) => b.createdAt - a.createdAt);
  }

  private guardConcurrency() {
    if (this.runningCount() >= this.settings.get().maxConcurrentGames) {
      throw new HttpError(429, `Batas ${this.settings.get().maxConcurrentGames} pertandingan simultan tercapai`);
    }
  }

  async start(id: string) { const c = await this.controllerFor(id); this.guardConcurrency(); try { c.start(); } catch (e: any) { throw new HttpError(409, e.message); } return c.record; }
  async pause(id: string) { const c = await this.controllerFor(id); try { c.pause(); } catch (e: any) { throw new HttpError(409, e.message); } return c.record; }
  async resume(id: string) {
    const c = await this.controllerFor(id); this.guardConcurrency();
    try { c.resume(); } catch (e: any) { throw new HttpError(409, e.message); } return c.record;
  }
  async abort(id: string) { const c = await this.controllerFor(id); await c.abortMatch(); return c.record; }
  async updateSettings(id: string, patch: any) { const c = await this.controllerFor(id); await c.updateSettings(patch); return c.record; }

  /** Restart = buat match baru dengan pengaturan sama, lalu mulai. Match lama dibatalkan jika masih aktif. */
  async restart(id: string) {
    const old = await this.controllerFor(id);
    const o = old.record;
    if (old.isActive) await old.abortMatch('Direstart');
    const rec = await this.create({ whiteId: o.white.id, blackId: o.black.id, ...o.settings, chat: o.settings.chat, startFen: o.startFen, tournamentId: o.tournamentId });
    await this.start(rec.id);
    return rec;
  }

  async chatSpectator(id: string, text: string) {
    const c = await this.controllerFor(id);
    const m = c.chat.addSpectator(String(text ?? ''));
    if (!m) throw new HttpError(400, 'Pesan kosong atau ditolak moderasi');
    void this.storage.put('matches', id, c.record);
    return m;
  }

  /** Minta salah satu AI berbicara sekarang (mis. dari tombol "Ask to talk"). */
  async askToTalk(id: string, color: Color, trigger: ChatTrigger = 'move') {
    const c = await this.controllerFor(id);
    if (!c.isActive) throw new HttpError(409, 'Match tidak aktif');
    try { c.chat.ask(color, trigger); } catch (e: any) { throw new HttpError(409, e.message); }
  }

  /** Langganan event. Mengirim snapshot awal lebih dulu. Mengembalikan fungsi unsubscribe. */
  async subscribe(id: string, cb: (e: MatchEvent) => void): Promise<() => void> {
    const c = await this.controllerFor(id);
    const bus = this.bus(id);
    cb({ type: 'snapshot', match: c.record });
    bus.on('event', cb);
    return () => bus.off('event', cb);
  }

  async waitFinished(id: string, timeoutMs = 600_000): Promise<MatchRecord> {
    const c = await this.controllerFor(id);
    if (c.record.status === 'finished' || c.record.status === 'aborted') return c.record;
    return new Promise((resolve, reject) => {
      const t = setTimeout(() => { off(); reject(new Error('waitFinished timeout')); }, timeoutMs);
      const off = () => { clearTimeout(t); this.bus(id).off('event', fn); };
      const fn = (e: MatchEvent) => { if (e.type === 'finished' || (e.type === 'status' && e.status === 'aborted')) { off(); resolve(c.record); } };
      this.bus(id).on('event', fn);
    });
  }

  /** Untuk tes: tunggu loop + antrean chat selesai. */
  async settle(id: string) { await (await this.controllerFor(id)).whenDone(); }

  async delete(id: string) {
    const c = this.controllers.get(id);
    if (c?.isActive) throw new HttpError(409, 'Hentikan match sebelum menghapus');
    this.controllers.delete(id); this.buses.delete(id);
    await this.storage.delete('matches', id);
  }

  async shutdown() {
    for (const c of this.controllers.values()) {
      if (c.record.status === 'running') { try { c.pause(); } catch { /* ignore */ } }
    }
    await Promise.all([...this.controllers.values()].map((c) => this.storage.put('matches', c.record.id, c.record)));
    logger.info('manager', 'match disimpan sebelum shutdown');
  }
}
