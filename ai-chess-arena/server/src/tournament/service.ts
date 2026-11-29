import type { MatchManager, CreateMatchInput } from '../match/manager.js';
import { HttpError, type PlayerService } from '../players.js';
import type { Storage } from '../storage/storage.js';
import type { MatchRecord } from '../types.js';
import { logger } from '../util/logger.js';
import { Mutex, clamp, uid } from '../util/misc.js';
import { advance, buildTournament, computeStandings, resolvePairing, validateFormat, type StandingRow, type TFormat, type TieBreak, type TournamentCore, type TPairing } from './logic.js';

export interface Tournament extends TournamentCore {
  id: string; name: string; createdAt: number; startedAt?: number; finishedAt?: number;
  matchSettings: Pick<CreateMatchInput, 'speedMs' | 'maxThinkMs' | 'maxPlies' | 'illegalPolicy' | 'chat'>;
  demo: boolean; note?: string;
}
export type TournamentView = Tournament & { standings: StandingRow[] };

/** Menjalankan turnamen secara otomatis: membuat & memulai match sesuai pairing, mencatat hasil, lanjut ke ronde berikutnya. */
export class TournamentService {
  private mutex = new Mutex();
  private cache = new Map<string, Tournament>();
  private inflight = new Map<string, string>(); // matchId -> tournamentId

  constructor(private storage: Storage, private matches: MatchManager, private players: PlayerService) {}

  async init() {
    for (const t of await this.storage.list<Tournament>('tournaments')) {
      if (t.status === 'running') { t.status = 'paused'; t.note = 'Server dimulai ulang — tekan Resume untuk melanjutkan'; await this.save(t); }
      this.cache.set(t.id, t);
    }
    this.matches.events.on('finished', (m: MatchRecord) => { if (m.tournamentId) void this.onMatchFinished(m); else void this.kick(); });
  }

  private async save(t: Tournament) { this.cache.set(t.id, t); await this.storage.put('tournaments', t.id, t); }
  private view(t: Tournament): TournamentView { return { ...t, standings: computeStandings(t) }; }

  list() { return [...this.cache.values()].sort((a, b) => b.createdAt - a.createdAt).map((t) => this.view(t)); }
  get(id: string): TournamentView {
    const t = this.cache.get(id); if (!t) throw new HttpError(404, 'Turnamen tidak ditemukan');
    return this.view(t);
  }

  async create(input: any): Promise<TournamentView> {
    const format = input.format as TFormat;
    const ids: string[] = Array.isArray(input.playerIds) ? [...new Set<string>(input.playerIds.map(String))] : [];
    const gamesPerTie = [1, 3, 5].includes(Number(input.gamesPerTie)) ? (Number(input.gamesPerTie) as 1 | 3 | 5) : 1;
    try { validateFormat(format, ids.length, gamesPerTie); } catch (e: any) { throw new HttpError(400, e.message); }
    const cfgs = await Promise.all(ids.map((id) => this.players.get(id)));
    if (cfgs.some((c) => !c)) throw new HttpError(400, 'Ada peserta yang tidak ditemukan');
    // seeding berdasarkan Elo (tertinggi = seed 1); stabil terhadap urutan input
    const ordered = ids.map((id, i) => ({ id, elo: cfgs[i]!.elo, i })).sort((a, b) => b.elo - a.elo || a.i - b.i).map((x) => x.id);
    const ms = input.matchSettings ?? {};
    const t: Tournament = {
      id: uid('t-'), name: String(input.name || 'Tournament').slice(0, 60), format, playerIds: ordered,
      settings: { gamesPerTie, tieBreak: (['sonneborn_berger', 'wins', 'seed'].includes(input.tieBreak) ? input.tieBreak : 'sonneborn_berger') as TieBreak, parallel: clamp(Number(input.parallel ?? 1), 1, 4) },
      rounds: buildTournament(format, ordered, gamesPerTie), status: 'created', createdAt: Date.now(),
      matchSettings: { speedMs: ms.speedMs, maxThinkMs: ms.maxThinkMs, maxPlies: ms.maxPlies, illegalPolicy: ms.illegalPolicy, chat: ms.chat },
      demo: cfgs.some((c) => c!.provider === 'mock'),
    };
    advance(t);
    await this.save(t);
    return this.view(t);
  }

  start(id: string) { return this.mutex.run(async () => {
    const t = this.must(id);
    if (t.status !== 'created') throw new HttpError(409, `Tidak bisa start dari status ${t.status}`);
    t.status = 'running'; t.startedAt = Date.now(); await this.save(t);
    await this.pump(t);
    return this.view(t);
  }); }

  pause(id: string) { return this.mutex.run(async () => {
    const t = this.must(id);
    if (t.status !== 'running') throw new HttpError(409, 'Turnamen tidak berjalan');
    t.status = 'paused'; await this.save(t); // game yang sedang berjalan diselesaikan; tidak ada game baru
    return this.view(t);
  }); }

  resume(id: string) { return this.mutex.run(async () => {
    const t = this.must(id);
    if (t.status !== 'paused') throw new HttpError(409, 'Turnamen tidak dijeda');
    t.status = 'running'; t.note = undefined; await this.save(t);
    // lanjutkan game yang tertunda (mis. setelah restart server)
    for (const p of t.rounds.flatMap((r) => r.pairings)) for (const g of p.games) {
      if (g.status !== 'running' || !g.matchId) continue;
      try {
        const m = await this.matches.get(g.matchId);
        if (m.status === 'finished') { g.status = 'done'; g.result = m.result; }
        else if (m.status === 'aborted') { p.games = p.games.filter((x) => x !== g); }
        else { this.inflight.set(g.matchId, t.id); if (m.status === 'paused') await this.matches.resume(g.matchId); }
      } catch (e: any) { logger.warn('tournament', `resume game: ${e.message}`); p.games = p.games.filter((x) => x !== g); }
    }
    await this.pump(t);
    return this.view(t);
  }); }

  async abort(id: string) {
    const t = this.must(id);
    t.status = 'aborted'; t.finishedAt = Date.now(); await this.save(t);
    for (const [mid, tid] of this.inflight) if (tid === id) { this.inflight.delete(mid); await this.matches.abort(mid).catch(() => {}); }
    return this.view(t);
  }

  async remove(id: string) {
    const t = this.must(id);
    if (t.status === 'running') throw new HttpError(409, 'Hentikan turnamen terlebih dahulu');
    this.cache.delete(id); await this.storage.delete('tournaments', id);
  }

  private must(id: string) { const t = this.cache.get(id); if (!t) throw new HttpError(404, 'Turnamen tidak ditemukan'); return t; }

  private async onMatchFinished(m: MatchRecord) {
    await this.mutex.run(async () => {
      const t = m.tournamentId ? this.cache.get(m.tournamentId) : undefined;
      if (!t || !this.inflight.has(m.id)) return;
      this.inflight.delete(m.id);
      for (const p of t.rounds.flatMap((r) => r.pairings)) {
        const g = p.games.find((x) => x.matchId === m.id);
        if (!g) continue;
        if (m.status === 'aborted') { p.games = p.games.filter((x) => x !== g); if (t.status === 'running') { t.status = 'paused'; t.note = 'Sebuah game dibatalkan — Resume untuk mengulang game itu'; } }
        else { g.status = 'done'; g.result = m.result; }
      }
      await this.pump(t);
    });
  }

  /** Dipanggil saat kapasitas global bebas: coba lanjutkan turnamen yang sedang menunggu slot. */
  private async kick() {
    for (const t of this.cache.values()) if (t.status === 'running') await this.mutex.run(() => this.pump(t)).catch(() => {});
  }

  /** Mulai game berikutnya yang siap (mengikuti batas paralel & kapasitas global). Dipanggil di dalam mutex. */
  private async pump(t: Tournament) {
    advance(t);
    if (t.status === 'finished') { t.finishedAt = Date.now(); await this.save(t); return; }
    if (t.status !== 'running') { await this.save(t); return; }
    const active = () => [...this.inflight.values()].filter((x) => x === t.id).length;
    const roundNo = this.currentRound(t);
    outer: for (const r of t.rounds) {
      if (r.round !== roundNo && t.format !== 'round_robin' && t.format !== 'double_round_robin') continue;
      for (const p of r.pairings) {
        if (p.status === 'done') continue;
        if (active() >= t.settings.parallel) break outer;
        const res = resolvePairing(p);
        if (!res.next) continue;
        try {
          await this.launch(t, p, res.next);
        } catch (e: any) {
          if (e instanceof HttpError && e.status === 429) break outer; // menunggu slot kosong
          logger.error('tournament', `${t.id}: ${e.message}`);
          t.status = 'paused'; t.note = `Gagal memulai game: ${e.message}`; break outer;
        }
      }
    }
    advance(t);
    await this.save(t);
  }

  private currentRound(t: Tournament) {
    for (const r of t.rounds) if (r.pairings.some((p) => p.status !== 'done')) return r.round;
    return t.rounds[t.rounds.length - 1].round;
  }

  private async launch(t: Tournament, p: TPairing, next: { index: number; whiteId: string; blackId: string }) {
    const m = await this.matches.create({ whiteId: next.whiteId, blackId: next.blackId, tournamentId: t.id, ...t.matchSettings });
    p.games.push({ index: next.index, whiteId: next.whiteId, blackId: next.blackId, matchId: m.id, status: 'running' });
    p.status = 'running';
    this.inflight.set(m.id, t.id);
    try { await this.matches.start(m.id); }
    catch (e) { this.inflight.delete(m.id); p.games.pop(); await this.matches.delete(m.id).catch(() => {}); throw e; }
  }
}
