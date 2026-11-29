import type { Request, Response, NextFunction } from 'express';

/** Sliding-window rate limiter in-memory per IP (cukup untuk MVP satu proses). */
export function rateLimit(opts: { windowMs?: number; max: number; skip?: (req: Request) => boolean; name?: string }) {
  const windowMs = opts.windowMs ?? 60_000;
  const hits = new Map<string, number[]>();
  const timer = setInterval(() => {
    const cut = Date.now() - windowMs;
    for (const [k, v] of hits) { const f = v.filter((t) => t > cut); f.length ? hits.set(k, f) : hits.delete(k); }
  }, windowMs); timer.unref();
  return (req: Request, res: Response, next: NextFunction) => {
    if (opts.skip?.(req)) return next();
    const key = req.ip ?? 'unknown';
    const now = Date.now();
    const arr = (hits.get(key) ?? []).filter((t) => t > now - windowMs);
    if (arr.length >= opts.max) {
      res.setHeader('Retry-After', Math.ceil(windowMs / 1000));
      return res.status(429).json({ error: `Rate limit exceeded${opts.name ? ` (${opts.name})` : ''}. Coba lagi sebentar.` });
    }
    arr.push(now); hits.set(key, arr);
    next();
  };
}
