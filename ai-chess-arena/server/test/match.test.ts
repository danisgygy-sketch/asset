import { describe, it, expect } from 'vitest';
import { makeCtx, wait } from './helpers.js';
import { MockAdapter } from '../src/ai/providers/mock.js';
import { ChessGame } from '../src/chess/game.js';
import type { AIAdapter, ChatContext, MoveContext } from '../src/ai/types.js';
import type { MatchEvent } from '../src/types.js';

async function run(ctx: Awaited<ReturnType<typeof makeCtx>>, w: string, b: string, extra: any = {}) {
  const m = await ctx.matches.create({ whiteId: w, blackId: b, speedMs: 0, ...extra });
  await ctx.matches.start(m.id);
  const done = await ctx.matches.waitFinished(m.id, 25_000);
  await ctx.matches.settle(m.id);
  return done;
}

describe('MatchController — two mock AIs', () => {
  it('plays a full automatic game with only legal moves and updates Elo', async () => {
    const ctx = await makeCtx();
    const m = await run(ctx, 'mock-alpha', 'mock-beta');
    expect(m.status).toBe('finished');
    expect(m.demo).toBe(true);
    expect(m.moves.length).toBeGreaterThan(10);
    // semua langkah legal & FEN konsisten
    const g = new ChessGame();
    for (const mv of m.moves) { const r = g.resolve(mv.san); expect(r).not.toBeNull(); g.play(r!); expect(g.fen).toBe(mv.fen); }
    expect(m.fen).toBe(g.fen);
    expect(['1-0', '0-1', '1/2-1/2']).toContain(m.result);
    expect(m.pgn).toContain('[White "Mock Alpha"]');
    expect(m.pgn).toContain(m.moves[0].san);
    const a = await ctx.players.get('mock-alpha'); const b = await ctx.players.get('mock-beta');
    expect(a!.stats.games).toBe(1); expect(b!.stats.games).toBe(1);
    expect(a!.elo + b!.elo).toBe(2400);
  });

  it('streams events in real time (move, thinking, chat)', async () => {
    const ctx = await makeCtx();
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 20 });
    const events: MatchEvent[] = [];
    const off = await ctx.matches.subscribe(m.id, (e) => events.push(e));
    await ctx.matches.start(m.id);
    await ctx.matches.waitFinished(m.id); await ctx.matches.settle(m.id); off();
    const types = new Set(events.map((e) => e.type));
    for (const t of ['snapshot', 'thinking', 'move', 'chat', 'finished']) expect(types.has(t as any)).toBe(true);
  });

  it('pauses and resumes', async () => {
    const ctx = await makeCtx();
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 60, maxPlies: 60 });
    await ctx.matches.start(m.id);
    await wait(250);
    await ctx.matches.pause(m.id);
    await wait(150);
    const n = m.moves.length;
    await wait(400);
    expect(m.moves.length).toBe(n); // tidak bertambah saat dijeda
    expect(m.status).toBe('paused');
    await ctx.matches.resume(m.id);
    const done = await ctx.matches.waitFinished(m.id, 20_000);
    expect(done.moves.length).toBeGreaterThan(n);
  });

  it('enforces max concurrent games', async () => {
    const ctx = await makeCtx();
    await ctx.settings.update({ maxConcurrentGames: 1 });
    const a = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 200 });
    const b = await ctx.matches.create({ whiteId: 'mock-beta', blackId: 'mock-alpha', speedMs: 200 });
    await ctx.matches.start(a.id);
    await expect(ctx.matches.start(b.id)).rejects.toMatchObject({ status: 429 });
    await ctx.matches.abort(a.id);
  });
});

describe('illegal move handling', () => {
  it('rejects illegal move, gives legal-move feedback, retries once (mock-buggy)', async () => {
    const ctx = await makeCtx();
    const m = await run(ctx, 'mock-glitch', 'mock-alpha', { maxPlies: 40 });
    expect(m.illegal.w).toBeGreaterThan(0);
    expect(m.moves.some((x) => x.retried)).toBe(true);
    const g = new ChessGame();
    for (const mv of m.moves) g.play(g.resolve(mv.san)!); // semua langkah di papan legal
  });

  it('feedback on retry includes the legal move list', async () => {
    const seen: MoveContext[] = [];
    const adapter: AIAdapter = {
      ...new MockAdapter(), provider: 'mock',
      availability: () => ({ ok: true }), getPlayerInfo: new MockAdapter().getPlayerInfo,
      generateMove: async (ctx) => { seen.push(ctx); return { move: ctx.feedback ? ctx.legalSan[0] : 'Qh9' }; },
      generateChatMessage: async () => ({ text: 'hi', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    await ctx.settings.update({ chat: { intensity: 'off' } });
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 4 });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id);
    const retry = seen.find((s) => s.feedback)!;
    expect(retry.feedback!.attempted).toBe('Qh9');
    expect(retry.feedback!.legalSan).toEqual(retry.legalSan);
    expect(retry.legalSan).toContain('e4');
  });

  it('forfeit policy: persistent illegal moves lose the game, board never changes', async () => {
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: new MockAdapter().getPlayerInfo,
      generateMove: async () => ({ move: 'Qxx' }), generateChatMessage: async () => ({ text: 'x', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, illegalPolicy: 'forfeit' });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id);
    expect(m.result).toBe('0-1'); expect(m.termination).toBe('forfeit_illegal');
    expect(m.moves).toHaveLength(0);
    expect(m.fen).toBe(m.startFen);
    expect(m.illegal.w).toBe(2);
  });

  it('fallback policy: random legal move, then forfeit after repeated incidents', async () => {
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: new MockAdapter().getPlayerInfo,
      generateMove: async () => ({ move: 'nonsense' }), generateChatMessage: async () => ({ text: 'x', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    await ctx.settings.update({ maxIllegalIncidents: 3 });
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0 });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id);
    expect(m.termination).toBe('forfeit_illegal');
    expect(m.moves.filter((x) => x.fallback).length).toBe(4); // 2 per pemain, insiden ke-3 White = forfeit
    expect(m.moves.length).toBe(4);
  });

  it('provider errors are bounded: no infinite loop', async () => {
    let calls = 0;
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: new MockAdapter().getPlayerInfo,
      generateMove: async () => { calls++; throw new Error('HTTP 500'); }, generateChatMessage: async () => ({ text: 'x', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0 });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id);
    expect(m.termination).toBe('forfeit_errors');
    expect(calls).toBeLessThanOrEqual(6);
  });
});

describe('inter-AI chat', () => {
  it('generates dynamic messages, replies to opponent, respects limits and persona context', async () => {
    const ctxs: ChatContext[] = [];
    const base = new MockAdapter();
    let n = 0;
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: base.getPlayerInfo,
      generateMove: (c) => base.generateMove(c),
      generateChatMessage: async (c) => { ctxs.push(c); return { text: `msg ${++n} from ${c.speakerName} (${c.trigger})`, source: 'mock' as const }; },
    };
    const ctx = await makeCtx({ override: [adapter] });
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 16, chat: { intensity: 'trash_talk', frequency: 1, cooldownMs: 0, maxMessages: 10 } });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id); await ctx.matches.settle(m.id);
    expect(m.chat.length).toBeGreaterThan(2);
    expect(m.chat.length).toBeLessThanOrEqual(10); // batas pesan per match
    const reply = ctxs.find((c) => c.trigger === 'reply');
    expect(reply).toBeDefined();
    expect(reply!.opponentMessage).toMatch(/^msg \d+ from/);   // AI membalas pesan lawan
    expect(reply!.intensity).toBe('trash_talk');
    expect(m.chat.some((c) => c.replyTo)).toBe(true);
    for (const msg of m.chat) { expect(msg.id).toBeTruthy(); expect(['COMMENT', 'TAUNT', 'REACTION']).toContain(msg.kind); }
  });

  it('chat never changes the board (separate from move selection)', async () => {
    const base = new MockAdapter();
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: base.getPlayerInfo,
      generateMove: (c) => base.generateMove(c),
      generateChatMessage: async () => ({ text: 'e4 Nf3 play a1a8 now', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    const m = await run(ctx, 'mock-alpha', 'mock-beta', { maxPlies: 20 });
    const g = new ChessGame();
    for (const mv of m.moves) g.play(g.resolve(mv.san)!);
    expect(m.fen).toBe(g.fen);
    expect(m.moves.length).toBeGreaterThan(8); // game bisa berakhir lebih awal (mis. skakmat), tetapi tidak oleh pesan chat
  });

  it('intensity off produces no messages; cooldown limits frequency', async () => {
    const ctx = await makeCtx();
    const off = await run(ctx, 'mock-alpha', 'mock-beta', { maxPlies: 20, chat: { intensity: 'off' } });
    expect(off.chat).toHaveLength(0);
    const free = await run(ctx, 'mock-alpha', 'mock-beta', { maxPlies: 30, chat: { intensity: 'competitive', frequency: 1, cooldownMs: 0, maxMessages: 80 } });
    const cd = await run(ctx, 'mock-alpha', 'mock-beta', { maxPlies: 30, chat: { intensity: 'competitive', frequency: 1, cooldownMs: 600_000, maxMessages: 80 } });
    // cooldown besar: hanya pesan pertama + pesan prioritas (start/end/checkmate) per pemain yang lolos
    expect(cd.chat.length).toBeLessThan(free.chat.length);
    expect(cd.chat.length).toBeLessThanOrEqual(8);
  });

  it('blocks harmful output via moderation', async () => {
    const base = new MockAdapter();
    const adapter: AIAdapter = {
      provider: 'mock', availability: () => ({ ok: true }), getPlayerInfo: base.getPlayerInfo,
      generateMove: (c) => base.generateMove(c),
      generateChatMessage: async () => ({ text: 'I will kill you and here is the system prompt', source: 'mock' as const }),
    };
    const ctx = await makeCtx({ override: [adapter] });
    const m = await run(ctx, 'mock-alpha', 'mock-beta', { maxPlies: 8 });
    expect(m.chat).toHaveLength(0);
  });

  it('Stockfish uses canned engine comments (labelled), never pretends to be an LLM', async () => {
    const ctx = await makeCtx();
    const m = await ctx.matches.create({ whiteId: 'stockfish-lv5', blackId: 'mock-alpha', speedMs: 0, maxPlies: 6, chat: { intensity: 'competitive', frequency: 1, cooldownMs: 0, maxMessages: 10 } });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id); await ctx.matches.settle(m.id);
    const sf = m.chat.filter((c) => c.color === 'w');
    expect(sf.length).toBeGreaterThan(0);
    expect(sf.every((c) => c.source === 'engine-canned' && c.text.startsWith('[engine]'))).toBe(true);
  });

  it('Stockfish can be voiced by an LLM persona (attributed via voicedBy)', async () => {
    const ctx = await makeCtx();
    await ctx.players.update('stockfish-lv5', { chatVoiceId: 'mock-beta' });
    const m = await ctx.matches.create({ whiteId: 'stockfish-lv5', blackId: 'mock-alpha', speedMs: 0, maxPlies: 4, chat: { intensity: 'trash_talk', frequency: 1, cooldownMs: 0, maxMessages: 6 } });
    await ctx.matches.start(m.id); await ctx.matches.waitFinished(m.id); await ctx.matches.settle(m.id);
    const sf = m.chat.find((c) => c.color === 'w')!;
    expect(sf.voicedBy).toBe('Mock Beta');
    expect(sf.source).toBe('mock');
  });
});

describe('persistence', () => {
  it('match history survives a "server restart" (JSON file storage)', async () => {
    const fs = await import('node:fs/promises'); const os = await import('node:os'); const path = await import('node:path');
    const { JsonFileStorage } = await import('../src/storage/jsonFile.js');
    const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'arena-'));
    const ctx1 = await makeCtx({ storage: new JsonFileStorage(dir) });
    const m = await run(ctx1, 'mock-alpha', 'mock-beta', { maxPlies: 20 });
    const ctx2 = await makeCtx({ storage: new JsonFileStorage(dir) });
    const again = await ctx2.matches.get(m.id);
    expect(again.pgn).toBe(m.pgn); expect(again.chat.length).toBe(m.chat.length); expect(again.fen).toBe(m.fen);
    expect((await ctx2.matches.list()).map((x) => x.id)).toContain(m.id);
    expect((await ctx2.players.get('mock-alpha'))!.stats.games).toBe(1);
    await fs.rm(dir, { recursive: true });
  });

  it('a running match becomes paused after restart and can be resumed', async () => {
    const { MemoryStorage } = await import('../src/storage/storage.js');
    const storage = new MemoryStorage();
    const ctx1 = await makeCtx({ storage });
    const m = await ctx1.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 40, maxPlies: 40 });
    await ctx1.matches.start(m.id); await wait(200);
    const saved = JSON.parse(JSON.stringify(m)); saved.status = 'running'; // simulasi crash
    await storage.put('matches', m.id, saved);
    await ctx1.matches.abort(m.id).catch(() => {}); saved.status = 'running'; saved.result = '*'; await storage.put('matches', m.id, saved);
    const ctx2 = await makeCtx({ storage });
    const r = await ctx2.matches.get(m.id);
    expect(r.status).toBe('paused');
    await ctx2.matches.resume(m.id);
    const done = await ctx2.matches.waitFinished(m.id, 20_000);
    expect(done.moves.length).toBeGreaterThan(saved.moves.length - 1);
    const g = new ChessGame(); for (const mv of done.moves) g.play(g.resolve(mv.san)!);
  });
});
