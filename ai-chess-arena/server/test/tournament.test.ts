import { describe, it, expect } from 'vitest';
import { advance, bracketOrder, buildTournament, computeStandings, resolvePairing, roundRobinRounds, type TournamentCore, type TPairing } from '../src/tournament/logic.js';
import type { GameResult } from '../src/types.js';

const mkT = (format: any, ids: string[], gamesPerTie: 1 | 3 | 5 = 1): TournamentCore => ({
  format, playerIds: ids, settings: { gamesPerTie, tieBreak: 'sonneborn_berger', parallel: 1 }, rounds: buildTournament(format, ids, gamesPerTie), status: 'running',
});

/** Simulasikan: pemain dengan indeks lebih kecil selalu menang (atau seri bila `draw`). */
function play(t: TournamentCore, pick: (white: string, black: string) => GameResult, maxSteps = 500) {
  for (let step = 0; step < maxSteps && (t.status as string) !== 'finished'; step++) {
    advance(t);
    if ((t.status as string) === 'finished') break;
    let progressed = false;
    for (const r of t.rounds) for (const p of r.pairings) {
      if (p.status === 'done') continue;
      const res = resolvePairing(p);
      if (res.next) {
        p.games.push({ index: res.next.index, whiteId: res.next.whiteId, blackId: res.next.blackId, status: 'done', result: pick(res.next.whiteId, res.next.blackId) });
        progressed = true;
      }
    }
    if (!progressed) advance(t);
  }
  advance(t);
}
const strongerWins = (t: TournamentCore) => (w: string, b: string): GameResult => (t.playerIds.indexOf(w) < t.playerIds.indexOf(b) ? '1-0' : '0-1');

describe('round robin', () => {
  it('every player meets every other exactly once', () => {
    const ids = ['a', 'b', 'c', 'd', 'e', 'f'];
    const rounds = roundRobinRounds(ids, false);
    expect(rounds).toHaveLength(5);
    const seen = new Set<string>();
    for (const r of rounds) {
      const inRound = new Set<string>();
      for (const p of r.pairings) { expect(inRound.has(p.a) || inRound.has(p.b!)).toBe(false); inRound.add(p.a); inRound.add(p.b!); seen.add([p.a, p.b].sort().join('-')); }
    }
    expect(seen.size).toBe(15);
  });
  it('handles odd players with byes', () => {
    const rounds = roundRobinRounds(['a', 'b', 'c'], false);
    expect(rounds).toHaveLength(3);
    expect(rounds.every((r) => r.pairings.filter((p) => p.bye).length === 1)).toBe(true);
  });
  it('double round robin = 2 games per pair with swapped colors', () => {
    const t = mkT('double_round_robin', ['a', 'b', 'c', 'd']);
    play(t, strongerWins(t));
    expect(t.status).toBe('finished');
    const games = t.rounds.flatMap((r) => r.pairings.flatMap((p) => p.games));
    expect(games).toHaveLength(12);
    const pairs = new Map<string, string[]>();
    for (const g of games) { const k = [g.whiteId, g.blackId].sort().join('-'); pairs.set(k, [...(pairs.get(k) ?? []), g.whiteId]); }
    for (const w of pairs.values()) { expect(w).toHaveLength(2); expect(w[0]).not.toBe(w[1]); }
  });
  it('standings: points 1/0.5/0 and ranking', () => {
    const t = mkT('round_robin', ['a', 'b', 'c', 'd']);
    play(t, strongerWins(t));
    const s = computeStandings(t);
    expect(s.map((r) => r.playerId)).toEqual(['a', 'b', 'c', 'd']);
    expect(s.map((r) => r.points)).toEqual([3, 2, 1, 0]);
    expect(t.winnerId).toBe('a');
  });
  it('draws give 0.5 each', () => {
    const t = mkT('round_robin', ['a', 'b', 'c']);
    play(t, () => '1/2-1/2');
    expect(computeStandings(t).map((r) => r.points)).toEqual([1, 1, 1]);
  });
});

describe('series', () => {
  it('bo3 ends once someone clinches 2 points, alternating colors', () => {
    const t = mkT('bo3', ['a', 'b']);
    play(t, strongerWins(t));
    const p = t.rounds[0].pairings[0];
    expect(p.games).toHaveLength(2);
    expect(p.games[0].whiteId).toBe('a'); expect(p.games[1].whiteId).toBe('b');
    expect(p.winnerId).toBe('a');
  });
  it('bo5 needs 3 points', () => {
    const t = mkT('bo5', ['a', 'b']);
    play(t, strongerWins(t));
    expect(t.rounds[0].pairings[0].games).toHaveLength(3);
  });
  it('all-draw series ends as a draw after tiebreak games', () => {
    const t = mkT('bo3', ['a', 'b']);
    play(t, () => '1/2-1/2');
    const p = t.rounds[0].pairings[0];
    expect(p.games).toHaveLength(5);
    expect(p.winnerId).toBeNull();
    expect(t.status).toBe('finished');
  });
});

describe('knockout', () => {
  it('bracket order seeds 1 vs 8, etc.', () => { expect(bracketOrder(8)).toEqual([1, 8, 4, 5, 2, 7, 3, 6]); });
  it('8 players: 3 rounds, strongest seed wins', () => {
    const t = mkT('knockout', ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h']);
    play(t, strongerWins(t));
    expect(t.rounds).toHaveLength(3);
    expect(t.winnerId).toBe('a');
  });
  it('6 players: top seeds get byes', () => {
    const t = mkT('knockout', ['a', 'b', 'c', 'd', 'e', 'f']);
    expect(t.rounds[0].pairings.filter((p) => p.bye).map((p) => p.a).sort()).toEqual(['a', 'b']);
    play(t, strongerWins(t));
    expect(t.winnerId).toBe('a');
  });
  it('drawn tie resolved by seed in knockout', () => {
    const t = mkT('knockout', ['a', 'b', 'c', 'd']);
    play(t, () => '1/2-1/2');
    expect(t.status).toBe('finished');
    expect(t.winnerId).toBe('a');
  });
  it('best-of-3 knockout ties', () => {
    const t = mkT('knockout', ['a', 'b', 'c', 'd'], 3);
    play(t, strongerWins(t));
    expect(t.rounds[0].pairings.every((p: TPairing) => p.games.length === 2)).toBe(true);
    expect(t.winnerId).toBe('a');
  });
});

describe('validation', () => {
  it('rejects bad sizes', () => {
    expect(() => buildTournament('single', ['a'])).toThrow();
    expect(() => buildTournament('round_robin', ['a', 'b'])).toThrow();
    expect(() => buildTournament('knockout', Array.from({ length: 17 }, (_, i) => String(i)))).toThrow();
  });
});
