import { describe, it, expect } from 'vitest';
import { ChessGame, START_FEN, normalizeMoveText } from '../src/chess/game.js';

const play = (g: ChessGame, sans: string[]) => sans.forEach((s) => g.play(g.resolve(s)!));

describe('ChessGame rules', () => {
  it('starts with 20 legal moves and white to move', () => {
    const g = new ChessGame();
    expect(g.legalSan()).toHaveLength(20);
    expect(g.turn).toBe('w');
    expect(g.fen).toBe(START_FEN);
  });
  it('rejects illegal moves without changing the board', () => {
    const g = new ChessGame();
    const before = g.fen;
    expect(g.resolve('e5')).toBeNull();
    expect(g.resolve('Ke2')).toBeNull();
    expect(g.resolve('zzzz')).toBeNull();
    expect(g.fen).toBe(before);
  });
  it('accepts SAN, UCI and JSON-wrapped moves', () => {
    const g = new ChessGame();
    expect(g.resolve('e4')?.san).toBe('e4');
    expect(g.resolve('g1f3')?.san).toBe('Nf3');
    expect(g.resolve('{"move":"d4"}')?.san).toBe('d4');
    expect(g.resolve('1. Nf3')?.san).toBe('Nf3');
    expect(normalizeMoveText('```json\n{"move": "Nc3"}\n```')).toBe('Nc3');
  });
  it('detects fool\'s mate', () => {
    const g = new ChessGame();
    play(g, ['f3', 'e5', 'g4', 'Qh4#']);
    const o = g.outcome();
    expect(o).toMatchObject({ over: true, result: '0-1', termination: 'checkmate', winner: 'b' });
  });
  it('detects stalemate', () => {
    const g = new ChessGame('7k/5Q2/6K1/8/8/8/8/8 b - - 0 1');
    expect(g.outcome()).toMatchObject({ over: true, termination: 'stalemate', result: '1/2-1/2' });
  });
  it('supports castling', () => {
    const g = new ChessGame('r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1');
    expect(g.resolve('O-O')?.san).toBe('O-O');
    expect(g.resolve('O-O-O')?.san).toBe('O-O-O');
    g.play(g.resolve('O-O')!);
    expect(g.fen.startsWith('r3k2r/8/8/8/8/8/8/R4RK1')).toBe(true);
  });
  it('supports en passant', () => {
    const g = new ChessGame();
    play(g, ['e4', 'a6', 'e5', 'd5']);
    const ep = g.resolve('exd6');
    expect(ep).not.toBeNull();
    g.play(ep!);
    expect(g.fen).not.toContain('3p4');
  });
  it('supports promotion (all piece choices), rejects bare push when ambiguous', () => {
    const g = new ChessGame('8/P6k/8/8/8/8/8/K7 w - - 0 1');
    expect(g.legalUci().filter((u) => u.startsWith('a7a8')).sort()).toEqual(['a7a8b', 'a7a8n', 'a7a8q', 'a7a8r']);
    expect(g.resolve('a7a8q')?.promotion).toBe('q');
    expect(g.resolve('a8=N')?.promotion).toBe('n');
    expect(g.resolve('a7a8')).toBeNull();
  });
  it('detects threefold repetition', () => {
    const g = new ChessGame();
    play(g, ['Nf3', 'Nf6', 'Ng1', 'Ng8', 'Nf3', 'Nf6', 'Ng1', 'Ng8']);
    expect(g.outcome()).toMatchObject({ over: true, termination: 'threefold_repetition' });
  });
  it('detects fifty-move rule', () => {
    const g = new ChessGame('8/8/4k3/8/8/4K3/8/7R w - - 100 80');
    expect(g.outcome()).toMatchObject({ over: true, termination: 'fifty_move', result: '1/2-1/2' });
  });
  it('detects insufficient material', () => {
    const g = new ChessGame('8/8/4k3/8/8/4K3/8/8 w - - 0 1');
    expect(g.outcome()).toMatchObject({ over: true, termination: 'insufficient_material' });
  });
  it('produces PGN with headers and result', () => {
    const g = new ChessGame();
    play(g, ['e4', 'e5']);
    const pgn = g.pgn({ White: 'A', Black: 'B' }, '1/2-1/2');
    expect(pgn).toContain('[White "A"]');
    expect(pgn).toContain('1. e4 e5');
    expect(pgn).toContain('1/2-1/2');
  });
  it('flags hanging material heuristic', () => {
    const g = new ChessGame('4k3/8/4p3/8/8/8/8/3QK3 w - - 0 1');
    g.play(g.resolve('Qd5')!);
    expect(g.hangsMaterialAfterLastMove()).toBe(9);
    const h = new ChessGame('4k3/8/4p3/8/8/8/8/3QK3 w - - 0 1');
    h.play(h.resolve('Qd2')!);
    expect(h.hangsMaterialAfterLastMove()).toBe(0);
  });
});
