import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process';
import { createRequire } from 'node:module';
import { config } from '../../config.js';
import { logger } from '../../util/logger.js';

const require = createRequire(import.meta.url);

export interface EngineEval { cp: number; mate?: number; bestMove: string; depth: number }

/** Pembungkus UCI untuk satu proses Stockfish. Perintah diserialkan oleh pemanggil (lihat EnginePool). */
export class UciEngine {
  private proc: ChildProcessWithoutNullStreams;
  private buf = '';
  private listeners = new Set<(line: string) => void>();
  dead = false;

  constructor() {
    const bin = config.stockfish.binaryPath;
    if (bin) this.proc = spawn(bin, [], { stdio: 'pipe' });
    else {
      const findEngine = require('stockfish').findEngine as (f: string) => string;
      this.proc = spawn(process.execPath, [findEngine(config.stockfish.wasmFlavor)], { stdio: 'pipe' });
    }
    this.proc.stdout.on('data', (d: Buffer) => {
      this.buf += d.toString();
      let i;
      while ((i = this.buf.indexOf('\n')) >= 0) {
        const line = this.buf.slice(0, i).trim(); this.buf = this.buf.slice(i + 1);
        if (line) for (const l of this.listeners) l(line);
      }
    });
    this.proc.stderr.on('data', () => {});
    this.proc.on('exit', () => { this.dead = true; for (const l of this.listeners) l('__exit__'); });
    this.proc.on('error', (e) => { this.dead = true; logger.error('stockfish', `proses gagal: ${e.message}`); for (const l of this.listeners) l('__exit__'); });
  }

  send(cmd: string) { if (!this.dead) this.proc.stdin.write(cmd + '\n'); }

  waitFor(match: (line: string) => boolean, timeoutMs: number, signal?: AbortSignal): Promise<string> {
    return new Promise((resolve, reject) => {
      const cleanup = () => { this.listeners.delete(fn); clearTimeout(t); signal?.removeEventListener('abort', onAbort); };
      const fn = (line: string) => {
        if (line === '__exit__') { cleanup(); reject(new Error('Proses Stockfish berhenti')); }
        else if (match(line)) { cleanup(); resolve(line); }
      };
      const onAbort = () => { cleanup(); this.send('stop'); reject(new Error('Dibatalkan')); };
      const t = setTimeout(() => { cleanup(); this.send('stop'); reject(new Error(`Stockfish timeout ${timeoutMs}ms`)); }, timeoutMs);
      this.listeners.add(fn);
      if (signal?.aborted) return onAbort();
      signal?.addEventListener('abort', onAbort, { once: true });
    });
  }

  async init() {
    this.send('uci'); await this.waitFor((l) => l === 'uciok', 20_000);
    this.send('isready'); await this.waitFor((l) => l === 'readyok', 20_000);
  }

  async search(fen: string, opts: { depth?: number; moveTimeMs?: number; skill?: number }, timeoutMs: number, signal?: AbortSignal): Promise<EngineEval> {
    this.send(`setoption name Skill Level value ${opts.skill ?? 20}`);
    this.send('ucinewgame');
    this.send(`position fen ${fen}`);
    this.send('isready'); await this.waitFor((l) => l === 'readyok', 10_000, signal);
    let cp = 0, mate: number | undefined, depth = 0;
    const off = (line: string) => {
      const m = line.match(/^info .*\bdepth (\d+).*\bscore (cp|mate) (-?\d+)/);
      if (m && !/lowerbound|upperbound/.test(line)) { depth = +m[1]; if (m[2] === 'cp') { cp = +m[3]; mate = undefined; } else { mate = +m[3]; cp = (+m[3] > 0 ? 1 : -1) * 100000; } }
    };
    this.listeners.add(off);
    try {
      this.send(opts.moveTimeMs ? `go movetime ${opts.moveTimeMs}` : `go depth ${opts.depth ?? 12}`);
      const line = await this.waitFor((l) => l.startsWith('bestmove'), timeoutMs, signal);
      const best = line.split(/\s+/)[1];
      if (!best || best === '(none)') throw new Error('Stockfish tidak menemukan langkah');
      // skor UCI dari sudut pandang pihak yang jalan -> konversi ke sudut pandang White
      const stm = fen.split(' ')[1];
      const sign = stm === 'w' ? 1 : -1;
      return { cp: cp * sign, mate: mate === undefined ? undefined : mate * sign, bestMove: best, depth };
    } finally { this.listeners.delete(off); }
  }

  quit() { try { this.send('quit'); this.proc.kill(); } catch { /* sudah mati */ } this.dead = true; }
}

/** Kolam kecil engine agar beberapa match bisa memakai Stockfish tanpa tabrakan perintah. */
export class EnginePool {
  private free: UciEngine[] = [];
  private total = 0;
  private waiters: ((e: UciEngine) => void)[] = [];
  constructor(private max = 2) {}

  private async acquire(): Promise<UciEngine> {
    while (this.free.length) { const e = this.free.pop()!; if (!e.dead) return e; this.total--; }
    if (this.total < this.max) {
      this.total++;
      try { const e = new UciEngine(); await e.init(); return e; } catch (err) { this.total--; throw err; }
    }
    return new Promise((res) => this.waiters.push(res));
  }
  private release(e: UciEngine) {
    if (e.dead) { this.total--; return; }
    const w = this.waiters.shift();
    if (w) w(e); else this.free.push(e);
  }
  async use<T>(fn: (e: UciEngine) => Promise<T>): Promise<T> {
    const e = await this.acquire();
    try { return await fn(e); } finally { this.release(e); }
  }
  shutdown() { for (const e of this.free) e.quit(); this.free = []; this.total = 0; }
}

export const enginePool = new EnginePool(2);
