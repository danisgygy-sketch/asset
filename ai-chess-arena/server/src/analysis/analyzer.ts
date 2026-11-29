import { ChessGame } from '../chess/game.js';
import { enginePool } from '../ai/providers/stockfishEngine.js';
import type { Storage } from '../storage/storage.js';
import type { MatchAnalysis, MatchRecord, MoveAnalysis } from '../types.js';
import { logger } from '../util/logger.js';

export interface AnalysisJob { status: 'running' | 'done' | 'error'; progress: number; total: number; error?: string }

const cap = (cp: number) => Math.max(-1000, Math.min(1000, cp));

export function classify(cpLoss: number, isBest: boolean): MoveAnalysis['classification'] {
  if (isBest || cpLoss <= 10) return 'best';
  if (cpLoss < 50) return 'good';
  if (cpLoss < 100) return 'inaccuracy';
  if (cpLoss < 200) return 'mistake';
  return 'blunder';
}

/** Analisis pasca-game dengan Stockfish sungguhan. Tidak ada angka "accuracy" yang diarang. */
export class AnalysisService {
  private jobs = new Map<string, AnalysisJob>();
  constructor(private storage: Storage, private depth = 10) {}

  job(id: string) { return this.jobs.get(id); }

  start(m: MatchRecord): AnalysisJob {
    const cur = this.jobs.get(m.id);
    if (cur?.status === 'running') return cur;
    if (m.status !== 'finished' && m.status !== 'aborted') throw new Error('Match belum selesai');
    if (!m.moves.length) throw new Error('Match tidak punya langkah');
    const job: AnalysisJob = { status: 'running', progress: 0, total: m.moves.length + 1 };
    this.jobs.set(m.id, job);
    void this.run(m, job);
    return job;
  }

  private async run(m: MatchRecord, job: AnalysisJob) {
    try {
      const fens = ChessGame.fensFromSan(m.startFen, m.moves.map((x) => x.san));
      const evals: { cp: number; best: string }[] = [];
      for (let i = 0; i < fens.length; i++) {
        const g = new ChessGame(fens[i]);
        const o = g.outcome();
        if (o.over) {
          evals.push({ cp: o.winner === 'w' ? 1000 : o.winner === 'b' ? -1000 : 0, best: '' });
        } else {
          const r = await enginePool.use((e) => e.search(fens[i], { depth: this.depth }, 60_000));
          evals.push({ cp: cap(r.cp), best: r.bestMove });
        }
        job.progress = i + 1;
      }
      const moves: MoveAnalysis[] = m.moves.map((mv, i) => {
        const before = evals[i].cp, after = evals[i + 1].cp;
        const loss = Math.max(0, mv.color === 'w' ? before - after : after - before);
        const bestSan = evals[i].best ? (new ChessGame(fens[i]).resolve(evals[i].best)?.san ?? evals[i].best) : '';
        return { ply: mv.ply, san: mv.san, color: mv.color, evalBeforeCp: before, evalAfterCp: after, bestMove: evals[i].best, bestMoveSan: bestSan, cpLoss: Math.round(loss), classification: classify(loss, evals[i].best === mv.uci) };
      });
      const sum = (c: 'w' | 'b') => {
        const out: Record<string, number> = { best: 0, good: 0, inaccuracy: 0, mistake: 0, blunder: 0 };
        for (const x of moves) if (x.color === c) out[x.classification]++;
        return out;
      };
      const analysis: MatchAnalysis = { engine: 'Stockfish 19 (WASM)', depth: this.depth, analyzedAt: Date.now(), moves, summary: { w: sum('w'), b: sum('b') }, opening: m.moves.slice(0, 8).map((x) => x.san) };
      m.analysis = analysis;
      await this.storage.put('matches', m.id, m);
      job.status = 'done';
    } catch (e: any) {
      logger.error('analysis', `${m.id}: ${e.message}`);
      job.status = 'error'; job.error = e.message;
    }
  }
}
