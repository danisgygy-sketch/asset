import { describe, it, expect } from 'vitest';
import { makeCtx, wait } from './helpers.js';

async function waitTournament(ctx: any, id: string, ms = 60_000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) { const t = ctx.tournaments.get(id); if (t.status === 'finished') return t; await wait(100); }
  throw new Error('tournament timeout: ' + JSON.stringify(ctx.tournaments.get(id).status));
}

describe('TournamentService (automatic scheduling)', () => {
  it('round robin with 3 mock players runs every pairing and ranks them', async () => {
    const ctx = await makeCtx();
    const t = await ctx.tournaments.create({ name: 'RR', format: 'round_robin', playerIds: ['mock-alpha', 'mock-beta', 'mock-glitch'], matchSettings: { speedMs: 0, maxPlies: 30 }, parallel: 2 });
    await ctx.tournaments.start(t.id);
    const done = await waitTournament(ctx, t.id);
    expect(done.demo).toBe(true);
    const games = done.rounds.flatMap((r: any) => r.pairings.flatMap((p: any) => p.games));
    expect(games).toHaveLength(3);
    expect(games.every((g: any) => g.status === 'done' && g.matchId)).toBe(true);
    const total = done.standings.reduce((a: number, r: any) => a + r.points, 0);
    expect(total).toBe(3); // 1 poin per game (menang 1 / seri .5+.5)
    expect(done.winnerId).toBe(done.standings[0].playerId);
    const matches = await ctx.matches.list();
    expect(matches.every((m) => m.tournamentId === t.id)).toBe(true);
  });

  it('knockout with 4 players produces a champion', async () => {
    const ctx = await makeCtx();
    const t = await ctx.tournaments.create({ name: 'KO', format: 'knockout', playerIds: ['mock-alpha', 'mock-beta', 'mock-glitch', 'stockfish-lv5'], matchSettings: { speedMs: 0, maxPlies: 24 }, parallel: 2 });
    await ctx.tournaments.start(t.id);
    const done = await waitTournament(ctx, t.id);
    expect(done.rounds).toHaveLength(2);
    expect(done.playerIds).toContain(done.winnerId);
  }, 90_000);

  it('best-of-3 series between two players', async () => {
    const ctx = await makeCtx();
    const t = await ctx.tournaments.create({ name: 'Bo3', format: 'bo3', playerIds: ['mock-alpha', 'mock-beta'], matchSettings: { speedMs: 0, maxPlies: 24 } });
    await ctx.tournaments.start(t.id);
    const done = await waitTournament(ctx, t.id);
    const g = done.rounds[0].pairings[0].games;
    expect(g.length).toBeGreaterThanOrEqual(2); expect(g.length).toBeLessThanOrEqual(5);
    expect(g[0].whiteId).not.toBe(g[1].whiteId); // warna bergantian
  }, 90_000);

  it('rejects invalid configurations', async () => {
    const ctx = await makeCtx();
    await expect(ctx.tournaments.create({ format: 'round_robin', playerIds: ['mock-alpha', 'mock-beta'] })).rejects.toMatchObject({ status: 400 });
    await expect(ctx.tournaments.create({ format: 'bo3', playerIds: ['mock-alpha', 'nope'] })).rejects.toMatchObject({ status: 400 });
  });

  it('pause stops scheduling new games, resume continues', async () => {
    const ctx = await makeCtx();
    const t = await ctx.tournaments.create({ name: 'P', format: 'round_robin', playerIds: ['mock-alpha', 'mock-beta', 'mock-glitch'], matchSettings: { speedMs: 30, maxPlies: 30 }, parallel: 1 });
    await ctx.tournaments.start(t.id);
    await ctx.tournaments.pause(t.id);
    await wait(2500);
    const mid = ctx.tournaments.get(t.id);
    expect(mid.status).toBe('paused');
    expect(mid.rounds.flatMap((r: any) => r.pairings.flatMap((p: any) => p.games)).length).toBeLessThanOrEqual(1);
    await ctx.tournaments.resume(t.id);
    await waitTournament(ctx, t.id);
  }, 90_000);
});
