import { ProviderError } from './types.js';
import { sleep } from '../util/misc.js';

export interface PostOptions {
  url: string; headers: Record<string, string>; body: unknown;
  timeoutMs: number; signal?: AbortSignal; maxRetries: number;
}

/**
 * POST JSON dengan timeout, retry terbatas (429/5xx/jaringan) dan backoff.
 * Tidak pernah loop tanpa batas: maksimal maxRetries+1 percobaan.
 */
export async function postJson<T = any>(o: PostOptions): Promise<T> {
  let lastErr: unknown;
  for (let attempt = 0; attempt <= o.maxRetries; attempt++) {
    if (o.signal?.aborted) throw new ProviderError('Dibatalkan', undefined, false);
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(new Error('timeout')), o.timeoutMs);
    const onAbort = () => ctl.abort(new Error('aborted'));
    o.signal?.addEventListener('abort', onAbort, { once: true });
    try {
      const res = await fetch(o.url, {
        method: 'POST', signal: ctl.signal,
        headers: { 'content-type': 'application/json', ...o.headers },
        body: JSON.stringify(o.body),
      });
      const text = await res.text();
      if (!res.ok) {
        const retryable = res.status === 429 || res.status >= 500;
        let detail = text.slice(0, 300);
        try { const j = JSON.parse(text); detail = j?.error?.message ?? j?.message ?? detail; } catch { /* teks mentah */ }
        const err = new ProviderError(`HTTP ${res.status}: ${detail}`, res.status, retryable);
        if (!retryable || attempt === o.maxRetries) throw err;
        lastErr = err;
        const ra = Number(res.headers.get('retry-after'));
        await sleep(Math.min(Number.isFinite(ra) && ra > 0 ? ra * 1000 : 800 * 2 ** attempt, 8000), o.signal);
        continue;
      }
      try { return JSON.parse(text) as T; } catch { throw new ProviderError('Respons provider bukan JSON valid'); }
    } catch (e: any) {
      if (e instanceof ProviderError && !e.retryable) throw e;
      if (o.signal?.aborted) throw new ProviderError('Dibatalkan', undefined, false);
      const timedOut = ctl.signal.aborted;
      const err = e instanceof ProviderError ? e : new ProviderError(timedOut ? `Timeout setelah ${o.timeoutMs}ms` : `Kesalahan jaringan: ${e?.message ?? e}`, undefined, true);
      lastErr = err;
      if (attempt === o.maxRetries) throw err;
      await sleep(Math.min(800 * 2 ** attempt, 8000), o.signal);
    } finally {
      clearTimeout(timer);
      o.signal?.removeEventListener('abort', onAbort);
    }
  }
  throw lastErr instanceof Error ? lastErr : new ProviderError('Gagal memanggil provider');
}
