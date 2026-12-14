// Drives the real bridge over stdio with the official MCP client, against a fake Muse adapter socket.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import net from 'node:net';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StdioClientTransport } from '@modelcontextprotocol/sdk/client/stdio.js';

const TOKEN = 'a'.repeat(64);
// MUSE_BRIDGE_BIN runs the same tests on the single-file bundle the app ships
const bin = process.env.MUSE_BRIDGE_BIN ? path.resolve(process.env.MUSE_BRIDGE_BIN) : path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'bin', 'muse-bridge.js');

function fakeMuse(port) {
  const calls = [];
  const server = net.createServer((s) => {
    let buf = '';
    let authed = false;
    s.setEncoding('utf8');
    s.on('data', (d) => {
      buf += d;
      let i;
      while ((i = buf.indexOf('\n')) >= 0) {
        const msg = JSON.parse(buf.slice(0, i));
        buf = buf.slice(i + 1);
        if (!authed) {
          if (msg.token === TOKEN) { authed = true; s.write(JSON.stringify({ type: 'welcome', session: 's1', readOnly: false }) + '\n'); }
          else { s.write(JSON.stringify({ type: 'error', error: 'Pairing token rejected.' }) + '\n'); s.end(); }
          continue;
        }
        calls.push(msg);
        let reply;
        if (msg.tool === 'app_get_capabilities') {
          reply = { ok: true, result: { tools: [
            { name: 'projects_list', description: 'List', readOnly: true, inputSchema: { type: 'object', properties: {} } },
            { name: 'projects_render_preview', description: 'Render', readOnly: true, inputSchema: { type: 'object', properties: { projectId: { type: 'string' } } } },
            { name: 'drawing_fill', description: 'Fill', readOnly: false, inputSchema: { type: 'object', properties: { returnPreview: { type: 'boolean' } } } },
          ] } };
        } else if (msg.tool === 'drawing_fill') {
          reply = { ok: true, result: { strokeId: 's1' }, changed: ['p1'], preview: { mimeType: 'image/png', imageBase64: 'iVBP', width: 1, height: 1 } };
        } else if (msg.tool === 'projects_render_preview') {
          reply = { ok: true, result: { mimeType: 'image/png', imageBase64: 'iVBO', width: 1, height: 1 } };
        } else if (msg.tool === 'projects_list') {
          reply = { ok: true, result: [{ id: 'p1' }], changed: [] };
        } else reply = { ok: false, error: `Unknown tool '${msg.tool}'.` };
        s.write(JSON.stringify({ id: msg.id, ...reply }) + '\n');
      }
    });
  });
  return new Promise((r) => server.listen(port, '127.0.0.1', () => r({ server, calls })));
}

async function connect(env) {
  const configDir = fs.mkdtempSync(path.join(os.tmpdir(), 'muse-bridge-'));
  const transport = new StdioClientTransport({ command: process.execPath, args: [bin], env: { ...process.env, MUSE_CONFIG_DIR: configDir, ...env }, stderr: 'pipe' });
  const client = new Client({ name: 'test', version: '0' });
  await client.connect(transport);
  return client;
}

test('lists the app tools and forwards calls, images included', async () => {
  const { server, calls } = await fakeMuse(47701);
  const client = await connect({ MUSE_TOKEN: TOKEN, MUSE_PORT: '47701' });
  try {
    const { tools } = await client.listTools();
    assert.deepEqual(tools.map((t) => t.name), ['muse_status', 'projects_list', 'projects_render_preview', 'drawing_fill']);
    assert.equal(tools[1].annotations.readOnlyHint, true);

    const list = await client.callTool({ name: 'projects_list', arguments: {} });
    assert.deepEqual(JSON.parse(list.content[0].text), { result: [{ id: 'p1' }] });

    // returnPreview: the result text, then the picture after the change
    const filled = await client.callTool({ name: 'drawing_fill', arguments: { returnPreview: true } });
    assert.deepEqual(JSON.parse(filled.content[0].text), { changed: ['p1'], result: { strokeId: 's1' } });
    assert.deepEqual([filled.content[1].type, filled.content[1].data], ['image', 'iVBP']);

    const img = await client.callTool({ name: 'projects_render_preview', arguments: { projectId: 'p1' } });
    assert.equal(img.content[0].type, 'image');
    assert.equal(img.content[0].data, 'iVBO');

    const bad = await client.callTool({ name: 'nope', arguments: {} });
    assert.equal(bad.isError, true);
    assert.match(bad.content[0].text, /Unknown tool/);
    assert.deepEqual(calls.at(-2).args, { projectId: 'p1' });
  } finally {
    await client.close();
    server.close();
  }
});

test('without the app it still starts and explains how to connect', async () => {
  const client = await connect({ MUSE_TOKEN: TOKEN, MUSE_PORT: '47702' });
  try {
    const { tools } = await client.listTools();
    assert.deepEqual(tools.map((t) => t.name), ['muse_status']);
    const status = await client.callTool({ name: 'muse_status', arguments: {} });
    assert.equal(status.isError, true);
    assert.match(status.content[0].text, /Allow AI agent/);
  } finally {
    await client.close();
  }
});

test('a wrong token is reported, not hidden', async () => {
  const { server } = await fakeMuse(47703);
  const client = await connect({ MUSE_TOKEN: 'b'.repeat(64), MUSE_PORT: '47703' });
  try {
    const status = await client.callTool({ name: 'muse_status', arguments: {} });
    assert.match(status.content[0].text, /token rejected/);
  } finally {
    await client.close();
    server.close();
  }
});
