import { describe, it, expect, afterAll } from 'vitest';
import { enginePool } from '../src/ai/providers/stockfishEngine.js';
import { ChessGame } from '../src/chess/game.js';

describe('Stockfish engine (WASM)', () => {
  afterAll(() => enginePool.shutdown());
  it('returns a legal best move and a score', async () => {
    const g = new ChessGame();
    const r = await enginePool.use((e) => e.search(g.fen, { depth: 6 }, 30_000));
    expect(g.resolve(r.bestMove)).not.toBeNull();
    expect(Number.isFinite(r.cp)).toBe(true);
  }, 40_000);
  it('finds mate in one', async () => {
    const fen = '6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1';
    const r = await enginePool.use((e) => e.search(fen, { depth: 8 }, 30_000));
    expect(r.bestMove).toBe('a1a8');
    expect(r.mate).toBe(1);
  }, 40_000);
});
