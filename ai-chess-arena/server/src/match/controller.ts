import type { AdapterRegistry } from '../ai/registry.js';
import { ProviderError, type MoveContext } from '../ai/types.js';
import { ChessGame } from '../chess/game.js';
import type { Storage } from '../storage/storage.js';
import { addUsage, type Color, type GameResult, type MatchEvent, type MatchRecord, type MatchSettings, type MoveRecord, type PlayerSnapshot, type Termination } from '../types.js';
import { logger } from '../util/logger.js';
import { sleep } from '../util/misc.js';
import { ChatDirector } from './chat.js';

export interface ControllerDeps {
  record: MatchRecord;
  registry: AdapterRegistry;
  storage: Storage;
  emit: (e: MatchEvent) => void;
  /** Dipanggil sekali saat match selesai (update Elo, dsb). */
  onFinish: (m: MatchRecord) => Promise<{ w: number; b: number } | undefined>;
  rng?: () => number;
  chatRng?: () => number;
}

const other = (c: Color): Color => (c === 'w' ? 'b' : 'w');

/** Satu pertandingan otomatis. Semua validasi terjadi di sini (backend), bukan di frontend. */
export class MatchController {
  readonly game: ChessGame;
  readonly chat: ChatDirector;
  private abort = new AbortController();
  private moveAbort?: AbortController;
  private pauseRequested = false;
  private gate?: { promise: Promise<void>; open: () => void };
  private loopPromise?: Promise<void>;
  private rng: () => number;
  private consecutiveIncidents: Record<Color, number> = { w: 0, b: 0 };

  constructor(private d: ControllerDeps) {
    const r = d.record;
    this.game = new ChessGame(r.startFen, r.moves.map((m) => m.san));
    this.rng = d.rng ?? Math.random;
    this.chat = new ChatDirector({ record: r, game: this.game, registry: d.registry, emit: d.emit, signal: () => this.abort.signal, rng: d.chatRng, persist: () => void this.persist() });
  }

  get record() { return this.d.record; }
  get isActive() { return this.record.status === 'running' || this.record.status === 'paused'; }

  // ---------- kontrol ----------
  start() {
    const r = this.record;
    if (r.status !== 'created') throw new Error(`Tidak bisa start dari status ${r.status} (gunakan resume untuk match yang dijeda)`);
    r.startedAt = Date.now();
    this.setStatus('running', 'Pertandingan dimulai');
    this.chat.notify('start', 'w');
    this.loopPromise = this.loop();
  }

  pause() {
    if (this.record.status !== 'running') throw new Error('Match tidak sedang berjalan');
    this.pauseRequested = true;
    this.setStatus('paused', 'Dijeda (berlaku setelah langkah yang sedang dihitung selesai)');
  }

  resume() {
    if (this.record.status !== 'paused') throw new Error('Match tidak sedang dijeda');
    this.pauseRequested = false;
    this.setStatus('running', 'Dilanjutkan');
    if (this.gate) { this.gate.open(); this.gate = undefined; }
    else if (!this.loopPromise) this.loopPromise = this.loop(); // setelah restart server
  }

  async abortMatch(reason = 'Dibatalkan pengguna') {
    if (!this.isActive && this.record.status !== 'created') return;
    this.abort.abort(); this.moveAbort?.abort();
    this.gate?.open(); this.gate = undefined;
    if (this.record.status !== 'finished') await this.finish('*', 'aborted', reason, 'aborted');
    await this.loopPromise?.catch(() => {});
  }

  updateSettings(patch: Partial<MatchSettings> & { chat?: Partial<MatchSettings['chat']> }) {
    const s = this.record.settings;
    if (patch.speedMs !== undefined) s.speedMs = Math.max(0, Math.min(10_000, Number(patch.speedMs)));
    if (patch.chat) {
      const c = patch.chat;
      if (c.intensity) s.chat.intensity = c.intensity;
      if (c.frequency !== undefined) s.chat.frequency = Math.max(0, Math.min(1, Number(c.frequency)));
      if (c.cooldownMs !== undefined) s.chat.cooldownMs = Math.max(0, Number(c.cooldownMs));
      if (c.maxMessages !== undefined) s.chat.maxMessages = Math.max(0, Number(c.maxMessages));
    }
    this.d.emit({ type: 'settings', settings: s });
    return this.persist();
  }

  /** Menunggu loop selesai (untuk tes). */
  async whenDone() { await this.loopPromise; await this.chat.idle(); }

  // ---------- loop ----------
  private setStatus(status: MatchRecord['status'], text?: string) {
    this.record.status = status;
    this.d.emit({ type: 'status', status, text });
    void this.persist();
  }

  private persist() { return this.d.storage.put('matches', this.record.id, this.record).catch((e) => logger.error('storage', `gagal simpan match: ${e.message}`)); }

  private async loop() {
    const r = this.record;
    try {
      while ((r.status as string) === 'running' || ((r.status as string) === 'paused' && this.pauseRequested)) {
        if (this.abort.signal.aborted) return;
        if (this.pauseRequested) {
          await new Promise<void>((res) => { this.gate = { promise: undefined as any, open: res }; });
          if (this.abort.signal.aborted || (r.status as string) === 'finished') return;
          continue;
        }
        const o = this.game.outcome();
        if (o.over) { await this.finish(o.result, o.termination!, o.termination!); return; }
        if (this.game.plyCount >= r.settings.maxPlies) { await this.finish('1/2-1/2', 'move_limit', `Batas ${r.settings.maxPlies} ply tercapai (adjudikasi seri)`); return; }
        const t0 = Date.now();
        const ended = await this.playOneMove();
        if (ended) return;
        const spent = Date.now() - t0;
        const wait = r.settings.speedMs - spent;
        if (wait > 0) await sleep(wait, this.abort.signal);
      }
    } catch (e: any) {
      logger.error('match', `${r.id}: loop error ${e?.stack ?? e}`);
      if (r.status !== 'finished') await this.finish('*', 'aborted', `Kesalahan internal: ${e?.message ?? e}`, 'aborted');
    }
  }

  /** Mengembalikan true bila match berakhir pada langkah ini. */
  private async playOneMove(): Promise<boolean> {
    const r = this.record;
    const color = this.game.turn;
    const snap: PlayerSnapshot = color === 'w' ? r.white : r.black;
    const adapter = this.d.registry.get(snap.config.provider);
    const avail = adapter.availability(snap.config);
    if (!avail.ok) { await this.finish(color === 'w' ? '0-1' : '1-0', 'forfeit_errors', `${snap.name} tidak tersedia: ${avail.reason}`); return true; }

    this.d.emit({ type: 'thinking', color, name: snap.name });
    const t0 = Date.now();
    const legalMoves = this.game.legalMoves();
    const legalSan = legalMoves.map((m) => m.san);
    const legalUci = this.game.legalUci();
    let chosen = null as ReturnType<ChessGame['resolve']>;
    let retried = false, fallback = false;
    let failKind: 'illegal' | 'error' = 'illegal';
    let feedback: MoveContext['feedback'];

    for (let attempt = 0; attempt < 2 && !chosen; attempt++) {
      this.moveAbort = new AbortController();
      const onAbort = () => this.moveAbort?.abort();
      this.abort.signal.addEventListener('abort', onAbort, { once: true });
      const timer = setTimeout(() => this.moveAbort?.abort(new Error('timeout')), r.settings.maxThinkMs);
      let raw = '';
      try {
        const res = await adapter.generateMove({
          player: snap.config, fen: this.game.fen, color, turn: color, history: this.game.sanHistory,
          legalSan, legalUci, feedback, opponentName: (color === 'w' ? r.black : r.white).name,
          signal: this.moveAbort.signal, timeoutMs: r.settings.maxThinkMs,
        });
        raw = res.move;
        if (res.usage) r.usage[color] = addUsage(r.usage[color], { inputTokens: res.usage.inputTokens, outputTokens: res.usage.outputTokens, requests: 1 });
        else r.usage[color] = addUsage(r.usage[color], { requests: 1 });
      } catch (e: any) {
        if (this.abort.signal.aborted) return true;
        const msg = this.moveAbort.signal.aborted ? `Melebihi batas berpikir ${r.settings.maxThinkMs}ms` : (e instanceof ProviderError || e instanceof Error ? e.message : String(e));
        r.errors[color]++;
        logger.error('match', `${r.id} ${snap.name}: ${msg}`);
        this.d.emit({ type: 'error', color, message: `${snap.name}: ${msg}`.slice(0, 300) });
        failKind = 'error';
        break; // error provider: tidak mengulang di sini (retry terbatas sudah ada di lapisan HTTP)
      } finally {
        clearTimeout(timer);
        this.abort.signal.removeEventListener('abort', onAbort);
      }
      const m = this.game.resolve(raw);
      if (m) { chosen = m; retried = attempt > 0; break; }
      // Langkah ilegal: tolak, papan TIDAK berubah.
      failKind = 'illegal';
      r.illegal[color]++;
      this.d.emit({ type: 'illegal', color, attempted: raw.slice(0, 40), attempt: attempt + 1, policy: attempt === 0 ? 'retry' : r.settings.illegalPolicy });
      feedback = { attempted: raw.slice(0, 40), legalSan };
    }

    const thinkMs = Date.now() - t0;
    if (!chosen) {
      this.consecutiveIncidents[color]++;
      if (r.settings.illegalPolicy === 'forfeit' || this.consecutiveIncidents[color] >= r.settings.maxIllegalIncidents) {
        const term: Termination = failKind === 'error' ? 'forfeit_errors' : 'forfeit_illegal';
        r.thinkMs[color] += thinkMs;
        await this.finish(color === 'w' ? '0-1' : '1-0', term, `${snap.name} kalah: ${term === 'forfeit_errors' ? 'error provider berulang' : 'langkah ilegal berulang'}`);
        return true;
      }
      chosen = legalMoves[Math.floor(this.rng() * legalMoves.length)];
      fallback = true;
    } else this.consecutiveIncidents[color] = 0;

    r.thinkMs[color] += thinkMs;
    const mv: MoveRecord = this.game.play(chosen, thinkMs, { fallback: fallback || undefined, retried: retried || undefined });
    r.moves.push(mv);
    r.fen = this.game.fen;
    r.pgn = this.game.pgn(this.pgnHeaders(), '*');
    this.d.emit({ type: 'move', move: mv, thinkMs, totals: { ...r.thinkMs } });
    void this.persist();

    const o = this.game.outcome();
    if (o.over) {
      if (o.termination === 'checkmate') this.chat.notify('checkmate', color);
      await this.finish(o.result, o.termination!, o.termination!);
      return true;
    }
    this.triggerChat(color, mv);
    return false;
  }

  private triggerChat(color: Color, mv: MoveRecord) {
    // blunder heuristik: lawan bisa menang >= 3 poin material bersih setelah langkah ini
    if (this.game.hangsMaterialAfterLastMove() >= 3) { this.chat.notify('blunder', color); return; }
    if (mv.check) { this.chat.notify('check', color); return; }
    if (mv.capture) { this.chat.notify('capture', color); return; }
    this.chat.notify('move', color);
  }

  private pgnHeaders(): Record<string, string> {
    const r = this.record;
    return {
      Event: 'AI Chess Arena', Site: 'AI Chess Arena', Date: new Date(r.createdAt).toISOString().slice(0, 10).replace(/-/g, '.'),
      Round: '-', White: r.white.name, Black: r.black.name,
      WhiteModel: `${r.white.provider}:${r.white.modelId}`, BlackModel: `${r.black.provider}:${r.black.modelId}`,
      ...(r.demo ? { Annotator: 'DEMO (mock AI involved)' } : {}),
    };
  }

  private async finish(result: GameResult, termination: Termination, text: string, status: 'finished' | 'aborted' = 'finished') {
    const r = this.record;
    if (r.status === 'finished' || r.status === 'aborted') return;
    r.result = result; r.termination = termination; r.finishedAt = Date.now();
    r.pgn = this.game.pgn({ ...this.pgnHeaders(), Termination: termination }, result);
    r.status = status;
    if (status === 'finished') {
      try { r.ratingChange = await this.d.onFinish(r); } catch (e: any) { logger.error('match', `onFinish: ${e.message}`); }
    }
    this.d.emit({ type: 'status', status, text });
    this.d.emit({ type: 'finished', result, termination, ratingChange: r.ratingChange });
    await this.persist();
    if (status === 'finished') {
      const winner: Color | null = result === '1-0' ? 'w' : result === '0-1' ? 'b' : null;
      if (termination !== 'checkmate') this.chat.notify('end', winner ?? 'w');
      else this.chat.notify('end', other(winner!)); // yang kalah menutup (menjawab)
    }
  }
}
