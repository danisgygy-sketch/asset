import crypto from 'node:crypto';
export const uid = (prefix = '') => prefix + crypto.randomBytes(6).toString('hex');
export const sleep = (ms: number, signal?: AbortSignal) => new Promise<void>((res) => {
  if (signal?.aborted) return res();
  const t = setTimeout(done, ms);
  function done() { signal?.removeEventListener('abort', done); clearTimeout(t); res(); }
  signal?.addEventListener('abort', done, { once: true });
});
export const clamp = (n: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, n));
export class Mutex {
  private p: Promise<unknown> = Promise.resolve();
  run<T>(fn: () => Promise<T>): Promise<T> {
    const r = this.p.then(fn, fn);
    this.p = r.catch(() => {});
    return r;
  }
}
