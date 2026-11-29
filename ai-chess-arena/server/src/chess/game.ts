import { Chess, type Move } from 'chess.js';
import type { Color, GameResult, MoveRecord, Termination } from '../types.js';

export const START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
export const PIECE_VALUE: Record<string, number> = { p: 1, n: 3, b: 3, r: 5, q: 9, k: 0 };

export interface Outcome { over: boolean; result: GameResult; termination?: Termination; winner?: Color }

/** Pembungkus chess.js: satu-satunya jalur yang boleh mengubah papan. */
export class ChessGame {
  private chess: Chess;
  readonly startFen: string;

  constructor(startFen: string = START_FEN, sanHistory: string[] = []) {
    this.startFen = startFen;
    this.chess = new Chess(startFen);
    for (const san of sanHistory) this.chess.move(san);
  }

  get fen() { return this.chess.fen(); }
  get turn(): Color { return this.chess.turn(); }
  get plyCount() { return this.chess.history().length; }
  get sanHistory() { return this.chess.history(); }
  inCheck() { return this.chess.inCheck(); }

  legalMoves(): Move[] { return this.chess.moves({ verbose: true }); }
  legalSan(): string[] { return this.chess.moves(); }
  legalUci(): string[] { return this.legalMoves().map(uciOf); }

  /**
   * Cocokkan teks dari AI ke tepat satu langkah legal (SAN atau UCI).
   * Mengembalikan null jika tidak cocok — papan tidak berubah.
   */
  resolve(input: string): Move | null {
    const cleaned = normalizeMoveText(input);
    if (!cleaned) return null;
    const legal = this.legalMoves();
    const strip = (s: string) => s.replace(/[+#!?]/g, '').replace(/0/g, 'O');
    const target = strip(cleaned);
    let m = legal.find((l) => strip(l.san) === target);
    if (m) return m;
    const uci = cleaned.toLowerCase().replace(/[-\s]/g, '');
    m = legal.find((l) => uciOf(l) === uci);
    if (m) return m;
    // promosi tanpa huruf, mis. "e7e8" tidak ambigu hanya jika tunggal -> tolak (ambigu)
    // SAN dengan huruf kecil pada bidak (mis. "nf3")
    m = legal.find((l) => strip(l.san).toLowerCase() === target.toLowerCase() && /^[a-h]/i.test(target) === false);
    return m ?? null;
  }

  /** Terapkan langkah yang SUDAH diverifikasi legal. Melempar jika tidak legal. */
  play(move: Move, thinkMs = 0, extra: Partial<MoveRecord> = {}): MoveRecord {
    const color = this.chess.turn();
    const res = this.chess.move({ from: move.from, to: move.to, promotion: move.promotion });
    return {
      ply: this.chess.history().length, color, san: res.san, uci: uciOf(res), fen: this.chess.fen(),
      thinkMs, capture: !!res.captured, check: this.chess.inCheck(), ...extra,
    };
  }

  outcome(): Outcome {
    const c = this.chess;
    if (c.isCheckmate()) {
      const winner: Color = c.turn() === 'w' ? 'b' : 'w';
      return { over: true, result: winner === 'w' ? '1-0' : '0-1', termination: 'checkmate', winner };
    }
    if (c.isStalemate()) return { over: true, result: '1/2-1/2', termination: 'stalemate' };
    if (c.isInsufficientMaterial()) return { over: true, result: '1/2-1/2', termination: 'insufficient_material' };
    if (c.isThreefoldRepetition()) return { over: true, result: '1/2-1/2', termination: 'threefold_repetition' };
    if (c.isDrawByFiftyMoves()) return { over: true, result: '1/2-1/2', termination: 'fifty_move' };
    return { over: false, result: '*' };
  }

  material(): { w: number; b: number } {
    const out = { w: 0, b: 0 };
    for (const row of this.chess.board()) for (const sq of row) if (sq) out[sq.color] += PIECE_VALUE[sq.type];
    return out;
  }

  /**
   * Heuristik blunder (BUKAN evaluasi engine): setelah langkah `mover`, apakah lawan
   * punya tangkapan yang memenangkan >= 3 poin material bersih (memperhitungkan rekapture)?
   */
  hangsMaterialAfterLastMove(): number {
    const opp = this.chess.turn();
    let best = 0;
    for (const m of this.chess.moves({ verbose: true })) {
      if (!m.captured) continue;
      const gain = PIECE_VALUE[m.captured];
      const probe = new Chess(this.chess.fen());
      probe.move({ from: m.from, to: m.to, promotion: m.promotion });
      const recapture = probe.moves({ verbose: true }).some((r) => r.to === m.to && r.captured);
      const net = gain - (recapture ? PIECE_VALUE[m.piece] : 0);
      if (net > best) best = net;
    }
    void opp;
    return best;
  }

  pgn(headers: Record<string, string>, result: GameResult): string {
    const c = new Chess(this.startFen);
    for (const [k, v] of Object.entries(headers)) c.setHeader(k, v);
    c.setHeader('Result', result);
    if (this.startFen !== START_FEN) { c.setHeader('SetUp', '1'); c.setHeader('FEN', this.startFen); }
    for (const san of this.sanHistory) c.move(san);
    return c.pgn();
  }

  /** Posisi sebelum ply tertentu (untuk replay/analisis). */
  static fensFromSan(startFen: string, sans: string[]): string[] {
    const c = new Chess(startFen);
    const out = [c.fen()];
    for (const s of sans) { c.move(s); out.push(c.fen()); }
    return out;
  }
}

export const uciOf = (m: { from: string; to: string; promotion?: string }) => `${m.from}${m.to}${m.promotion ?? ''}`;

/** Ambil kandidat langkah dari teks bebas / JSON dari model. */
export function normalizeMoveText(input: string): string {
  let s = (input ?? '').trim();
  if (!s) return '';
  // JSON {"move":"e4"}
  const j = s.match(/"move"\s*:\s*"([^"]+)"/i);
  if (j) s = j[1];
  s = s.replace(/^```[a-z]*|```$/gi, '').trim();
  s = s.replace(/^\d+\s*\.(\.\.)?\s*/, ''); // "12. Nf3"
  // ambil token pertama yang terlihat seperti langkah
  const tok = s.match(/([a-h][1-8][a-h][1-8][qrbnQRBN]?|O-O-O|O-O|0-0-0|0-0|[KQRBN]?[a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?)/);
  return tok ? tok[1] : s.split(/\s+/)[0];
}
