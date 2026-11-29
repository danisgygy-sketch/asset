import type { GameResult } from '../types.js';

export type TFormat = 'single' | 'bo3' | 'bo5' | 'round_robin' | 'double_round_robin' | 'knockout';
export type TieBreak = 'sonneborn_berger' | 'wins' | 'seed';
export const FORMATS: TFormat[] = ['single', 'bo3', 'bo5', 'round_robin', 'double_round_robin', 'knockout'];

export interface TGame { index: number; whiteId: string; blackId: string; matchId?: string; status: 'pending' | 'running' | 'done'; result?: GameResult }
export interface TPairing {
  id: string; round: number; a: string; b: string | null; bye?: boolean;
  /** 'fixed' = mainkan semua game (round robin); 'series' = berhenti saat ada yang meraih mayoritas. */
  kind: 'fixed' | 'series';
  baseGames: number;
  tieResolution: 'seed' | 'draw';
  /** urutan seed (0 = terkuat) untuk penyelesaian seri di knockout */
  seedA: number; seedB: number;
  games: TGame[];
  status: 'pending' | 'running' | 'done';
  winnerId?: string | null; // null = seri
}
export interface TRound { round: number; pairings: TPairing[] }
export interface TSettings { gamesPerTie: 1 | 3 | 5; tieBreak: TieBreak; parallel: number }

export interface TournamentCore {
  format: TFormat; playerIds: string[]; settings: TSettings; rounds: TRound[];
  status: 'created' | 'running' | 'paused' | 'finished' | 'aborted'; winnerId?: string | null;
}

export const EXTRA_TIEBREAK_GAMES = 2;
export const gameScore = (r?: GameResult, forWhite = true) => (r === '1/2-1/2' ? 0.5 : r === '1-0' ? (forWhite ? 1 : 0) : r === '0-1' ? (forWhite ? 0 : 1) : 0);

/** Poin pemain `pid` dalam satu pairing. */
export function pairingPoints(p: TPairing, pid: string) {
  let s = 0;
  for (const g of p.games) if (g.status === 'done') s += gameScore(g.result, g.whiteId === pid);
  return s;
}

export function validateFormat(format: TFormat, n: number, gamesPerTie?: number) {
  if (!FORMATS.includes(format)) throw new Error('Format turnamen tidak dikenal');
  if (['single', 'bo3', 'bo5'].includes(format) && n !== 2) throw new Error('Format ini membutuhkan tepat 2 peserta');
  if (['round_robin', 'double_round_robin'].includes(format) && (n < 3 || n > 12)) throw new Error('Round robin membutuhkan 3–12 peserta');
  if (format === 'knockout' && (n < 3 || n > 16)) throw new Error('Knockout membutuhkan 3–16 peserta');
  if (gamesPerTie !== undefined && ![1, 3, 5].includes(gamesPerTie)) throw new Error('gamesPerTie harus 1, 3 atau 5');
}

function mk(round: number, idx: number, a: string, b: string | null, o: Partial<TPairing>): TPairing {
  return { id: `r${round}-p${idx}`, round, a, b, kind: 'fixed', baseGames: 1, tieResolution: 'draw', seedA: 0, seedB: 0, games: [], status: 'pending', ...o };
}

/** Jadwal round-robin (metode lingkaran). Bye bila peserta ganjil. */
export function roundRobinRounds(ids: string[], double: boolean): TRound[] {
  const list: (string | null)[] = [...ids];
  if (list.length % 2) list.push(null);
  const n = list.length;
  const base: { a: string | null; b: string | null }[][] = [];
  const arr = [...list];
  for (let r = 0; r < n - 1; r++) {
    const pairs: { a: string | null; b: string | null }[] = [];
    for (let i = 0; i < n / 2; i++) {
      let a = arr[i], b = arr[n - 1 - i];
      if (i === 0 && r % 2 === 1) [a, b] = [b, a]; // seimbangkan warna
      else if (i > 0 && (r + i) % 2 === 1) [a, b] = [b, a];
      pairs.push({ a, b });
    }
    base.push(pairs);
    arr.splice(1, 0, arr.pop()!); // rotasi, posisi 0 tetap
  }
  const rounds: TRound[] = [];
  const seed = (id: string | null) => (id ? ids.indexOf(id) : 0);
  const add = (pairs: { a: string | null; b: string | null }[], roundNo: number, swap: boolean) => {
    const pairings: TPairing[] = [];
    let i = 0;
    for (const { a, b } of pairs) {
      const x = swap ? b : a, y = swap ? a : b;
      if (x === null && y === null) continue;
      if (x === null || y === null) {
        const real = (x ?? y)!;
        pairings.push(mk(roundNo, i++, real, null, { bye: true, status: 'done', winnerId: real, seedA: seed(real) }));
      } else pairings.push(mk(roundNo, i++, x, y, { baseGames: 1, seedA: seed(x), seedB: seed(y) }));
    }
    rounds.push({ round: roundNo, pairings });
  };
  base.forEach((p, i) => add(p, i + 1, false));
  if (double) base.forEach((p, i) => add(p, base.length + i + 1, true));
  return rounds;
}

/** Urutan posisi bracket standar: [1,16,8,9,4,13,5,12,...] (seed 1-indexed). */
export function bracketOrder(size: number): number[] {
  let o = [1];
  while (o.length < size) { const n = o.length * 2; o = o.flatMap((s) => [s, n + 1 - s]); }
  return o;
}

export function knockoutRound(round: number, entrants: { id: string; seed: number }[], gamesPerTie: number, bracket = false): TPairing[] {
  const mkSeries = (a: { id: string; seed: number }, b: { id: string; seed: number } | null, i: number) =>
    b ? mk(round, i, a.id, b.id, { kind: 'series', baseGames: gamesPerTie, tieResolution: 'seed', seedA: a.seed, seedB: b.seed })
      : mk(round, i, a.id, null, { bye: true, status: 'done', winnerId: a.id, seedA: a.seed, kind: 'series', tieResolution: 'seed' });
  if (!bracket) {
    const out: TPairing[] = [];
    for (let i = 0; i < entrants.length; i += 2) out.push(mkSeries(entrants[i], entrants[i + 1] ?? null, i / 2));
    return out;
  }
  const size = 2 ** Math.ceil(Math.log2(entrants.length));
  const bySeed = new Map(entrants.map((e) => [e.seed + 1, e]));
  const order = bracketOrder(size);
  const out: TPairing[] = [];
  for (let i = 0; i < order.length; i += 2) {
    const x = bySeed.get(order[i]) ?? null, y = bySeed.get(order[i + 1]) ?? null;
    if (!x && !y) continue;
    const [hi, lo] = x && y ? (x.seed <= y.seed ? [x, y] : [y, x]) : [(x ?? y)!, null];
    out.push(mkSeries(hi, lo, out.length));
  }
  return out;
}

/** Bangun struktur awal turnamen. `playerIds` harus sudah terurut berdasarkan seed (Elo tertinggi dulu). */
export function buildTournament(format: TFormat, playerIds: string[], gamesPerTie: 1 | 3 | 5 = 1): TRound[] {
  validateFormat(format, playerIds.length, gamesPerTie);
  const seed = (id: string) => playerIds.indexOf(id);
  switch (format) {
    case 'single': return [{ round: 1, pairings: [mk(1, 0, playerIds[0], playerIds[1], { kind: 'series', baseGames: 1, seedA: 0, seedB: 1 })] }];
    case 'bo3':
    case 'bo5': return [{ round: 1, pairings: [mk(1, 0, playerIds[0], playerIds[1], { kind: 'series', baseGames: format === 'bo3' ? 3 : 5, seedA: 0, seedB: 1 })] }];
    case 'round_robin': return roundRobinRounds(playerIds, false);
    case 'double_round_robin': return roundRobinRounds(playerIds, true);
    case 'knockout': return [{ round: 1, pairings: knockoutRound(1, playerIds.map((id) => ({ id, seed: seed(id) })), gamesPerTie, true) }];
  }
}

// ---------- status pairing / game berikutnya ----------
export interface NextGame { index: number; whiteId: string; blackId: string }

export function resolvePairing(p: TPairing): { decided: boolean; winnerId?: string | null; next?: NextGame } {
  if (p.bye) return { decided: true, winnerId: p.a };
  const b = p.b!;
  const done = p.games.filter((g) => g.status === 'done');
  const active = p.games.some((g) => g.status !== 'done');
  const pa = pairingPoints(p, p.a), pb = pairingPoints(p, b);
  const idx = p.games.length;
  const nextFor = (i: number): NextGame => (i % 2 === 0 ? { index: i, whiteId: p.a, blackId: b } : { index: i, whiteId: b, blackId: p.a });
  if (p.kind === 'fixed') {
    if (done.length >= p.baseGames) return { decided: true, winnerId: pa > pb ? p.a : pb > pa ? b : null };
    return active ? { decided: false } : { decided: false, next: nextFor(idx) };
  }
  const n = p.baseGames;
  const clinch = n / 2;
  const decideTie = () => (p.tieResolution === 'seed' ? (p.seedA <= p.seedB ? p.a : b) : null);
  if (pa > clinch && pa > pb) return { decided: true, winnerId: p.a };
  if (pb > clinch && pb > pa) return { decided: true, winnerId: b };
  if (done.length >= n) {
    if (pa !== pb) return { decided: true, winnerId: pa > pb ? p.a : b };
    // seri setelah n game: game tambahan (maks EXTRA_TIEBREAK_GAMES)
    if (done.length >= n + EXTRA_TIEBREAK_GAMES) return { decided: true, winnerId: decideTie() };
  }
  return active ? { decided: false } : { decided: false, next: nextFor(idx) };
}

/** Sinkronkan status/winner semua pairing dan tambahkan ronde knockout berikutnya. Mengembalikan true bila ada perubahan. */
export function advance(t: TournamentCore): boolean {
  let changed = false;
  for (const r of t.rounds) for (const p of r.pairings) {
    const res = resolvePairing(p);
    const status: TPairing['status'] = res.decided ? 'done' : p.games.some((g) => g.status === 'running') || p.games.length ? 'running' : 'pending';
    if (p.status !== status || (res.decided && p.winnerId !== res.winnerId)) { p.status = status; if (res.decided) p.winnerId = res.winnerId; changed = true; }
  }
  const last = t.rounds[t.rounds.length - 1];
  const allDone = last.pairings.every((p) => p.status === 'done');
  if (allDone) {
    if (t.format === 'knockout') {
      const winners = last.pairings.map((p) => p.winnerId!).filter(Boolean);
      if (winners.length === 1) { t.status = 'finished'; t.winnerId = winners[0]; changed = true; }
      else {
        const seed = (id: string) => t.playerIds.indexOf(id);
        const ents = winners.map((id) => ({ id, seed: seed(id) }));
        t.rounds.push({ round: last.round + 1, pairings: knockoutRound(last.round + 1, ents, t.settings.gamesPerTie, false) });
        changed = true;
      }
    } else if (t.status !== 'finished') {
      t.status = 'finished'; changed = true;
      if (['single', 'bo3', 'bo5'].includes(t.format)) t.winnerId = last.pairings[0].winnerId ?? null;
      else t.winnerId = computeStandings(t)[0]?.playerId ?? null;
    }
  }
  return changed;
}

// ---------- klasemen ----------
export interface StandingRow { playerId: string; played: number; wins: number; draws: number; losses: number; points: number; sonnebornBerger: number; seed: number; rank: number }

export function computeStandings(t: Pick<TournamentCore, 'playerIds' | 'rounds' | 'settings'>): StandingRow[] {
  const rows = new Map<string, StandingRow>();
  t.playerIds.forEach((id, i) => rows.set(id, { playerId: id, played: 0, wins: 0, draws: 0, losses: 0, points: 0, sonnebornBerger: 0, seed: i, rank: 0 }));
  const games: { w: string; b: string; r: GameResult }[] = [];
  for (const rd of t.rounds) for (const p of rd.pairings) for (const g of p.games) if (g.status === 'done' && g.result && g.result !== '*') games.push({ w: g.whiteId, b: g.blackId, r: g.result });
  for (const g of games) {
    const W = rows.get(g.w)!, B = rows.get(g.b)!;
    W.played++; B.played++;
    if (g.r === '1-0') { W.wins++; B.losses++; W.points += 1; }
    else if (g.r === '0-1') { B.wins++; W.losses++; B.points += 1; }
    else { W.draws++; B.draws++; W.points += 0.5; B.points += 0.5; }
  }
  for (const g of games) {
    const W = rows.get(g.w)!, B = rows.get(g.b)!;
    W.sonnebornBerger += gameScore(g.r, true) * B.points;
    B.sonnebornBerger += gameScore(g.r, false) * W.points;
  }
  const tb = t.settings.tieBreak;
  const arr = [...rows.values()].sort((x, y) =>
    y.points - x.points
    || (tb === 'wins' ? y.wins - x.wins || y.sonnebornBerger - x.sonnebornBerger : tb === 'seed' ? 0 : y.sonnebornBerger - x.sonnebornBerger || y.wins - x.wins)
    || x.seed - y.seed);
  arr.forEach((r, i) => (r.rank = i + 1));
  return arr;
}
