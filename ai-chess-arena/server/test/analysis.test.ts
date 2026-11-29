import { describe, it, expect, afterAll } from 'vitest';
import { makeCtx, wait } from './helpers.js';
import { AnalysisService, classify } from '../src/analysis/analyzer.js';
import { enginePool } from '../src/ai/providers/stockfishEngine.js';

describe('post-game analysis (real Stockfish)', () => {
  afterAll(() => enginePool.shutdown());
  it('classifies centipawn loss', () => {
    expect(classify(0, true)).toBe('best'); expect(classify(30, false)).toBe('good'); expect(classify(70, false)).toBe('inaccuracy');
    expect(classify(150, false)).toBe('mistake'); expect(classify(400, false)).toBe('blunder');
  });
  it('analyzes a finished game and flags a blunder', async () => {
    const ctx = await makeCtx();
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 20 });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id);
    const svc = new AnalysisService(ctx.storage, 6);
    expect(svc.job(m.id)).toBeUndefined(); // belum dianalisis: tidak ada angka karangan
    expect(m.analysis).toBeUndefined();
    svc.start(m);
    for (let i = 0; i < 100 && svc.job(m.id)?.status === 'running'; i++) await wait(300);
    expect(svc.job(m.id)?.status).toBe('done');
    const a = m.analysis!;
    expect(a.moves).toHaveLength(m.moves.length);
    expect(a.engine).toMatch(/Stockfish/);
    expect(a.moves.every((x) => Number.isFinite(x.evalAfterCp) && x.bestMove)).toBe(true);
    expect(a.opening!.length).toBeGreaterThan(0);
  }, 60_000);
});
