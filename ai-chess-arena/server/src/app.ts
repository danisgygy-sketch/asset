import cors from 'cors';
import express, { type NextFunction, type Request, type Response } from 'express';
import fs from 'node:fs';
import path from 'node:path';
import { AnalysisService } from './analysis/analyzer.js';
import { config } from './config.js';
import type { Context } from './context.js';
import { HttpError } from './players.js';
import { INTENSITIES, PERSONAS, PLAY_STYLES, type MatchRecord } from './types.js';
import { logger } from './util/logger.js';
import { rateLimit } from './util/rateLimit.js';
import { FORMATS } from './tournament/logic.js';

const summary = (m: MatchRecord) => {
  const { moves, chat, analysis, ...rest } = m;
  return { ...rest, moveCount: moves.length, chatCount: chat.length, analyzed: !!analysis, lastMove: moves[moves.length - 1]?.san };
};

const wrap = (fn: (req: Request, res: Response) => Promise<unknown>) => (req: Request, res: Response, next: NextFunction) => fn(req, res).catch(next);

export function createApp(ctx: Context, opts: { analysisDepth?: number } = {}) {
  const app = express();
  const analysis = new AnalysisService(ctx.storage, opts.analysisDepth ?? 10);
  app.disable('x-powered-by');
  app.set('trust proxy', 'loopback');
  app.use((_req, res, next) => {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('X-Frame-Options', 'DENY');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Content-Security-Policy', "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'");
    next();
  });
  if (config.corsOrigin) app.use(cors({ origin: config.corsOrigin.split(',') }));
  app.use(express.json({ limit: '100kb' }));
  const isSse = (req: Request) => req.path.endsWith('/events');
  app.use('/api', rateLimit({ max: config.limits.rateLimitPerMin, skip: isSse, name: 'api' }));
  app.use('/api', rateLimit({ max: config.limits.writeRateLimitPerMin, skip: (r) => r.method === 'GET', name: 'write' }));

  const api = express.Router();

  // ---------- meta ----------
  api.get('/health', (_req, res) => res.json({ ok: true, time: Date.now() }));
  api.get('/meta', (_req, res) => {
    const P = config.providers;
    res.json({
      providers: (['openai', 'gemini', 'anthropic', 'deepseek', 'stockfish', 'mock'] as const).map((id) => ({
        id, configured: id === 'stockfish' || id === 'mock' ? true : !!(P as any)[id].apiKey, // hanya boolean — key tidak pernah dikirim
        defaultModel: (P as any)[id]?.defaultModel ?? '', demo: id === 'mock',
      })),
      personas: PERSONAS, playStyles: PLAY_STYLES, intensities: INTENSITIES, formats: FORMATS,
      limits: { maxConcurrentGames: ctx.settings.get().maxConcurrentGames, running: ctx.matches.runningCount() },
    });
  });
  api.get('/settings', (_req, res) => res.json(ctx.settings.get()));
  api.put('/settings', wrap(async (req, res) => res.json(await ctx.settings.update(req.body))));
  api.get('/usage', (_req, res) => res.json({ usage: ctx.usage.all(), errors: logger.recent('error').slice(0, 50), note: 'Token dilaporkan provider. Biaya tidak diestimasi.' }));

  // ---------- players ----------
  api.get('/players', wrap(async (_req, res) => {
    const list = await ctx.players.list();
    res.json(list.map((p) => ({ ...p, availability: ctx.registry.availability(p), info: ctx.registry.get(p.provider).getPlayerInfo(p) })));
  }));
  api.post('/players', wrap(async (req, res) => res.status(201).json(await ctx.players.create(req.body))));
  api.put('/players/:id', wrap(async (req, res) => res.json(await ctx.players.update(req.params.id, req.body))));
  api.delete('/players/:id', wrap(async (req, res) => { await ctx.players.remove(req.params.id); res.status(204).end(); }));
  api.get('/leaderboard', wrap(async (_req, res) => {
    const list = await ctx.players.list();
    res.json(list.map((p) => ({
      id: p.id, name: p.name, provider: p.provider, modelId: p.modelId, color: p.color, demo: p.provider === 'mock', elo: p.elo, ...p.stats,
      winRate: p.stats.games ? p.stats.wins / p.stats.games : 0,
      avgThinkMs: p.stats.thinkMoves ? Math.round(p.stats.totalThinkMs / p.stats.thinkMoves) : 0,
    })).sort((a, b) => b.elo - a.elo));
  }));

  // ---------- matches ----------
  api.get('/matches', wrap(async (_req, res) => res.json((await ctx.matches.list()).map(summary))));
  api.post('/matches', wrap(async (req, res) => {
    const b = req.body ?? {};
    res.status(201).json(await ctx.matches.create({ whiteId: b.whiteId, blackId: b.blackId, speedMs: b.speedMs, maxThinkMs: b.maxThinkMs, maxPlies: b.maxPlies, illegalPolicy: b.illegalPolicy, chat: b.chat }));
  }));
  api.get('/matches/:id', wrap(async (req, res) => res.json(await ctx.matches.get(req.params.id))));
  api.delete('/matches/:id', wrap(async (req, res) => { await ctx.matches.delete(req.params.id); res.status(204).end(); }));
  api.post('/matches/:id/start', wrap(async (req, res) => res.json(await ctx.matches.start(req.params.id))));
  api.post('/matches/:id/pause', wrap(async (req, res) => res.json(await ctx.matches.pause(req.params.id))));
  api.post('/matches/:id/resume', wrap(async (req, res) => res.json(await ctx.matches.resume(req.params.id))));
  api.post('/matches/:id/abort', wrap(async (req, res) => res.json(await ctx.matches.abort(req.params.id))));
  api.post('/matches/:id/restart', wrap(async (req, res) => res.status(201).json(await ctx.matches.restart(req.params.id))));
  api.patch('/matches/:id/settings', wrap(async (req, res) => res.json((await ctx.matches.updateSettings(req.params.id, req.body ?? {})).settings)));
  api.post('/matches/:id/chat', wrap(async (req, res) => {
    const b = req.body ?? {};
    if (b.ask === 'w' || b.ask === 'b') { await ctx.matches.askToTalk(req.params.id, b.ask); return res.status(202).json({ ok: true }); }
    res.status(201).json(await ctx.matches.chatSpectator(req.params.id, b.text));
  }));
  api.get('/matches/:id/replay', wrap(async (req, res) => {
    const m = await ctx.matches.get(req.params.id);
    const { ChessGame } = await import('./chess/game.js');
    res.json({
      id: m.id, white: m.white, black: m.black, result: m.result, termination: m.termination, startFen: m.startFen, demo: m.demo,
      fens: ChessGame.fensFromSan(m.startFen, m.moves.map((x) => x.san)), moves: m.moves, chat: m.chat, analysis: m.analysis,
    });
  }));
  api.get('/matches/:id/pgn', wrap(async (req, res) => {
    const m = await ctx.matches.get(req.params.id);
    res.setHeader('Content-Type', 'application/x-chess-pgn; charset=utf-8');
    res.setHeader('Content-Disposition', `attachment; filename="${m.id}.pgn"`);
    res.send(m.pgn + '\n');
  }));
  api.post('/matches/:id/analyze', wrap(async (req, res) => {
    const m = await ctx.matches.get(req.params.id);
    try { res.status(202).json(analysis.start(m)); } catch (e: any) { throw new HttpError(409, e.message); }
  }));
  api.get('/matches/:id/analysis', wrap(async (req, res) => {
    const m = await ctx.matches.get(req.params.id);
    res.json({ job: analysis.job(m.id) ?? null, analysis: m.analysis ?? null });
  }));

  // SSE
  const sseCount = new Map<string, number>();
  api.get('/matches/:id/events', async (req, res, next) => {
    const ip = req.ip ?? 'x';
    if ((sseCount.get(ip) ?? 0) >= 20) return res.status(429).json({ error: 'Terlalu banyak koneksi live' });
    try {
      res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache, no-transform', Connection: 'keep-alive', 'X-Accel-Buffering': 'no' });
      sseCount.set(ip, (sseCount.get(ip) ?? 0) + 1);
      const send = (e: unknown) => res.write(`data: ${JSON.stringify(e)}\n\n`);
      const off = await ctx.matches.subscribe(req.params.id, send);
      const hb = setInterval(() => res.write(': hb\n\n'), 15_000);
      req.on('close', () => { clearInterval(hb); off(); sseCount.set(ip, Math.max(0, (sseCount.get(ip) ?? 1) - 1)); });
    } catch (e) {
      if (!res.headersSent) return next(e);
      res.write(`data: ${JSON.stringify({ type: 'error', message: (e as Error).message })}\n\n`); res.end();
    }
  });

  // ---------- tournaments ----------
  api.get('/tournaments', (_req, res) => res.json(ctx.tournaments.list()));
  api.post('/tournaments', wrap(async (req, res) => res.status(201).json(await ctx.tournaments.create(req.body ?? {}))));
  api.get('/tournaments/:id', wrap(async (req, res) => res.json(ctx.tournaments.get(req.params.id))));
  api.post('/tournaments/:id/start', wrap(async (req, res) => res.json(await ctx.tournaments.start(req.params.id))));
  api.post('/tournaments/:id/pause', wrap(async (req, res) => res.json(await ctx.tournaments.pause(req.params.id))));
  api.post('/tournaments/:id/resume', wrap(async (req, res) => res.json(await ctx.tournaments.resume(req.params.id))));
  api.post('/tournaments/:id/abort', wrap(async (req, res) => res.json(await ctx.tournaments.abort(req.params.id))));
  api.delete('/tournaments/:id', wrap(async (req, res) => { await ctx.tournaments.remove(req.params.id); res.status(204).end(); }));

  api.use((_req, res) => res.status(404).json({ error: 'Endpoint tidak ditemukan' }));
  app.use('/api', api);

  // ---------- static (produksi) ----------
  if (fs.existsSync(path.join(config.webDist, 'index.html'))) {
    app.use(express.static(config.webDist, { maxAge: '1h', setHeaders: (res, p) => { if (/sw\.js$|index\.html$/.test(p)) res.setHeader('Cache-Control', 'no-cache'); } }));
    app.get('*', (_req, res) => res.sendFile(path.join(config.webDist, 'index.html')));
  }

  app.use((err: any, _req: Request, res: Response, _next: NextFunction) => {
    if (err instanceof HttpError) return res.status(err.status).json({ error: err.message });
    if (err?.type === 'entity.parse.failed') return res.status(400).json({ error: 'JSON tidak valid' });
    logger.error('http', err?.stack ?? String(err));
    res.status(500).json({ error: 'Kesalahan server' });
  });
  return app;
}
