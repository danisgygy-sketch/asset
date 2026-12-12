#!/usr/bin/env node
// Kanvas MCP server: speaks MCP (JSON-RPC over stdio) to the AI client and serves the
// web app on localhost. Tool calls are forwarded to the open browser tab over SSE.
'use strict';
const http = require('http'), fs = require('fs'), path = require('path');

const PORT = Number(process.env.PORT) || 7777;
const HOSTS = [`localhost:${PORT}`, `127.0.0.1:${PORT}`];
const log = (...a) => console.error('[kanvas]', ...a); // stdout belongs to MCP

const xy = 'Coordinates are canvas pixels, origin top-left.';
const TOOLS = [
  ['get_document', 'Read the canvas: size, background, selected layer and every layer (bottom to top) with its properties. Call this before editing.', {}],
  ['set_canvas', 'Resize the canvas and/or set its background (CSS color or "transparent").',
    { width: { type: 'integer' }, height: { type: 'integer' }, background: { type: 'string' } }],
  ['add_layer', 'Add a layer on top and select it. Types: raster (paintable bitmap; props.src = image URL or data URL to place on it), ' +
    'text, rect, ellipse. Optional props: all types name, visible, opacity (0-1), blend (normal, multiply, screen, overlay, darken, lighten, ' +
    'color-dodge, color-burn, hard-light, soft-light, difference, exclusion, hue, saturation, color, luminosity); raster x,y; ' +
    'text text (\\n for new lines), x, y, fontSize, font (CSS font family), color, bold; rect x,y,w,h,fill,stroke,strokeWidth,radius; ' +
    'ellipse x,y,w,h,fill,stroke,strokeWidth. ' + xy,
    { type: { type: 'string', enum: ['raster', 'text', 'rect', 'ellipse'] }, props: { type: 'object' } }, ['type']],
  ['update_layer', 'Change properties of a layer (same props as add_layer for its type).',
    { id: { type: 'string' }, props: { type: 'object' } }, ['id', 'props']],
  ['delete_layer', 'Delete a layer.', { id: { type: 'string' } }, ['id']],
  ['reorder_layer', 'Move a layer in the stack. index 0 = bottom.', { id: { type: 'string' }, index: { type: 'integer' } }, ['id', 'index']],
  ['draw_stroke', 'Paint a brush stroke on a raster layer through the given points. ' + xy,
    { layer_id: { type: 'string' },
      points: { type: 'array', description: '[[x,y], ...] or [[x,y,pressure 0-1], ...]', items: { type: 'array', items: { type: 'number' } } },
      color: { type: 'string' }, size: { type: 'number', description: 'brush diameter in px' },
      erase: { type: 'boolean', description: 'erase instead of paint' } }, ['layer_id', 'points']],
  ['fill_layer', 'Fill a whole raster layer with a color.', { layer_id: { type: 'string' }, color: { type: 'string' } }, ['layer_id', 'color']],
  ['clear_layer', 'Erase everything on a raster layer.', { layer_id: { type: 'string' } }, ['layer_id']],
  ['export_png', 'Render the canvas and return it as a PNG image, to look at the result.', {}],
  ['undo', 'Undo the last edit (yours or the user\'s).', {}],
  ['redo', 'Redo the last undone edit.', {}],
].map(([name, description, properties, required]) =>
  ({ name, description, inputSchema: { type: 'object', properties, ...(required && { required }) } }));

// ---------- browser bridge ----------
let clients = [];
const pending = new Map();
let seq = 0;

function askBrowser(cmd, args) {
  const c = clients[clients.length - 1]; // newest tab only, so one command never runs twice
  if (!c) return Promise.reject(new Error(`Kanvas is not open. Ask the user to open http://localhost:${PORT} in a browser.`));
  const id = ++seq;
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => { pending.delete(id); reject(new Error('The browser did not answer within 20 s.')); }, 20000);
    pending.set(id, { resolve: v => { clearTimeout(timer); resolve(v); }, reject: e => { clearTimeout(timer); reject(e); } });
    c.write(`data: ${JSON.stringify({ id, cmd, args })}\n\n`);
  });
}

const FILES = { 'index.html': 'text/html', 'app.js': 'text/javascript', 'style.css': 'text/css' };
const server = http.createServer((req, res) => {
  // only localhost pages may talk to us (blocks DNS rebinding and other sites posting fake results)
  if (!HOSTS.includes(req.headers.host)) { res.writeHead(403); return res.end(); }
  const origin = req.headers.origin;
  if (origin && !HOSTS.some(h => origin === 'http://' + h)) { res.writeHead(403); return res.end(); }

  if (req.url === '/events') {
    res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache' });
    res.write(':ok\n\n');
    clients.push(res);
    req.on('close', () => { clients = clients.filter(c => c !== res); });
    return;
  }
  if (req.url === '/result' && req.method === 'POST') {
    let body = '';
    req.on('data', d => { body += d; if (body.length > 100e6) req.destroy(); });
    req.on('end', () => {
      try {
        const { id, result, error } = JSON.parse(body);
        const p = pending.get(id);
        if (p) { pending.delete(id); error ? p.reject(new Error(error)) : p.resolve(result); }
        res.end('ok');
      } catch { res.writeHead(400); res.end(); }
    });
    return;
  }
  const f = req.url === '/' ? 'index.html' : req.url.slice(1);
  if (!FILES[f]) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'Content-Type': FILES[f] + '; charset=utf-8' });
  fs.createReadStream(path.join(__dirname, 'web', f)).pipe(res);
});
server.on('error', e => log('HTTP server error:', e.message));
server.listen(PORT, '127.0.0.1', () => log(`open http://localhost:${PORT}`));

// ---------- MCP over stdio ----------
const send = m => process.stdout.write(JSON.stringify(m) + '\n');
const rpcError = (code, message) => Object.assign(new Error(message), { code });

async function callTool(name, args) {
  if (!TOOLS.some(t => t.name === name)) throw rpcError(-32602, 'Unknown tool: ' + name);
  try {
    const r = await askBrowser(name, args);
    if (name === 'export_png') return { content: [{ type: 'image', data: r.png, mimeType: 'image/png' }] };
    return { content: [{ type: 'text', text: JSON.stringify(r) }] };
  } catch (e) {
    return { content: [{ type: 'text', text: 'Error: ' + e.message }], isError: true };
  }
}

async function dispatch(method, params) {
  switch (method) {
    case 'initialize':
      return { protocolVersion: params.protocolVersion || '2025-06-18', capabilities: { tools: {} },
        serverInfo: { name: 'kanvas', version: '0.1.0' },
        instructions: 'Kanvas is a layer-based drawing and design app open in the user\'s browser. Call get_document first, use export_png to check your work.' };
    case 'ping': return {};
    case 'tools/list': return { tools: TOOLS };
    case 'tools/call': return callTool(params.name, params.arguments || {});
    default: throw rpcError(-32601, 'Method not found: ' + method);
  }
}

async function handle(line) {
  let msg;
  try { msg = JSON.parse(line); } catch { return send({ jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Parse error' } }); }
  if (msg.id === undefined) return; // notification
  try { send({ jsonrpc: '2.0', id: msg.id, result: await dispatch(msg.method, msg.params || {}) }); }
  catch (e) { send({ jsonrpc: '2.0', id: msg.id, error: { code: e.code || -32603, message: e.message } }); }
}

let buf = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', d => {
  buf += d;
  let i;
  while ((i = buf.indexOf('\n')) >= 0) { const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1); if (line) handle(line); }
});
process.stdin.on('end', () => process.exit(0));
