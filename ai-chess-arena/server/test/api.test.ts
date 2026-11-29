import { describe, it, expect } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { makeCtx } from './helpers.js';

describe('HTTP API', () => {
  it('never exposes API keys', async () => {
    const app = createApp(await makeCtx());
    const bodies = [
      JSON.stringify((await request(app).get('/api/meta')).body),
      JSON.stringify((await request(app).get('/api/players')).body),
      JSON.stringify((await request(app).get('/api/settings')).body),
      JSON.stringify((await request(app).get('/api/usage')).body),
    ].join('');
    expect(bodies).not.toMatch(/KEY-0000/);
    const meta = (await request(app).get('/api/meta')).body;
    expect(meta.providers.find((p: any) => p.id === 'openai').configured).toBe(true);
    expect(Object.keys(meta.providers[0])).not.toContain('apiKey');
  });

  it('creates, starts, exports PGN, replays and lists a match', async () => {
    const ctx = await makeCtx();
    const app = createApp(ctx);
    const c = await request(app).post('/api/matches').send({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 20 }).expect(201);
    expect(c.body.demo).toBe(true);
    await request(app).post(`/api/matches/${c.body.id}/start`).expect(200);
    await ctx.matches.waitFinished(c.body.id);
    const pgn = await request(app).get(`/api/matches/${c.body.id}/pgn`).expect(200);
    expect(pgn.headers['content-type']).toContain('chess-pgn'); expect(pgn.text).toContain('[White "Mock Alpha"]');
    const rp = await request(app).get(`/api/matches/${c.body.id}/replay`).expect(200);
    expect(rp.body.fens).toHaveLength(rp.body.moves.length + 1);
    const list = await request(app).get('/api/matches').expect(200);
    expect(list.body[0].id).toBe(c.body.id); expect(list.body[0].moves).toBeUndefined();
    const lb = await request(app).get('/api/leaderboard').expect(200);
    expect(lb.body.find((p: any) => p.id === 'mock-alpha').games).toBe(1);
  });

  it('validates input and returns clean errors', async () => {
    const app = createApp(await makeCtx());
    await request(app).post('/api/matches').send({ whiteId: 'mock-alpha', blackId: 'mock-alpha' }).expect(400);
    await request(app).post('/api/matches').send({ whiteId: 'nope', blackId: 'mock-beta' }).expect(404);
    await request(app).get('/api/matches/does-not-exist').expect(404);
    await request(app).post('/api/players').send({ name: 'x', provider: 'bogus' }).expect(400);
    await request(app).post('/api/matches').set('content-type', 'application/json').send('{bad').expect(400);
  });

  it('refuses to start a match for a provider without API key', async () => {
    const { config } = await import('../src/config.js');
    const saved = config.providers.openai.apiKey; config.providers.openai.apiKey = '';
    try {
      const app = createApp(await makeCtx());
      const r = await request(app).post('/api/matches').send({ whiteId: 'gpt', blackId: 'mock-beta' }).expect(400);
      expect(r.body.error).toMatch(/API key/);
    } finally { config.providers.openai.apiKey = saved; }
  });

  it('player manager CRUD', async () => {
    const app = createApp(await makeCtx());
    const c = await request(app).post('/api/players').send({ name: 'My Claude', provider: 'anthropic', modelId: 'claude-x', persona: 'sarcastic', playStyle: 'gambit', temperature: 0.4 }).expect(201);
    expect(c.body).toMatchObject({ persona: 'sarcastic', playStyle: 'gambit', temperature: 0.4 });
    const u = await request(app).put(`/api/players/${c.body.id}`).send({ modelId: 'claude-y', chatEnabled: false }).expect(200);
    expect(u.body).toMatchObject({ modelId: 'claude-y', chatEnabled: false });
    await request(app).delete(`/api/players/${c.body.id}`).expect(204);
    await request(app).get('/api/players').expect(200);
  });

  it('spectator chat is stored, moderated and rate-limited paths exist', async () => {
    const ctx = await makeCtx();
    const app = createApp(ctx);
    const m = (await request(app).post('/api/matches').send({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0 })).body;
    await request(app).post(`/api/matches/${m.id}/chat`).send({ text: 'Go Alpha!' }).expect(201);
    await request(app).post(`/api/matches/${m.id}/chat`).send({ text: 'I will kill you' }).expect(400);
    expect((await ctx.matches.get(m.id)).chat[0]).toMatchObject({ source: 'spectator', senderName: 'Spectator' });
  });

  it('SSE streams events', async () => {
    const ctx = await makeCtx();
    const app = createApp(ctx);
    const server = app.listen(0);
    const port = (server.address() as any).port;
    const m = await ctx.matches.create({ whiteId: 'mock-alpha', blackId: 'mock-beta', speedMs: 0, maxPlies: 20 });
    const res = await fetch(`http://127.0.0.1:${port}/api/matches/${m.id}/events`);
    expect(res.headers.get('content-type')).toContain('text/event-stream');
    const reader = res.body!.getReader(); const dec = new TextDecoder(); let buf = '';
    await ctx.matches.start(m.id);
    const t0 = Date.now();
    while (!buf.includes('"type":"finished"') && Date.now() - t0 < 15_000) { const { value, done } = await reader.read(); if (done) break; buf += dec.decode(value); }
    await reader.cancel(); server.close();
    expect(buf).toContain('"type":"snapshot"'); expect(buf).toContain('"type":"move"'); expect(buf).toContain('"type":"chat"'); expect(buf).toContain('"type":"finished"');
  });
});
