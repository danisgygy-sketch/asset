// End-to-end check: MCP client -> server -> browser tab -> result. Run: node studio/test.js
'use strict';
const { spawn } = require('child_process');
const assert = require('assert');
const { chromium } = require('playwright');

const PORT = 7799;
const srv = spawn('node', [__dirname + '/server.js'], { env: { ...process.env, PORT } });
let buf = '', nextId = 1;
const waiting = new Map();
srv.stdout.on('data', d => {
  buf += d;
  let i;
  while ((i = buf.indexOf('\n')) >= 0) { const m = JSON.parse(buf.slice(0, i)); buf = buf.slice(i + 1); waiting.get(m.id)?.(m); }
});
const rpc = (method, params) => new Promise(r => { const id = nextId++; waiting.set(id, r); srv.stdin.write(JSON.stringify({ jsonrpc: '2.0', id, method, params }) + '\n'); });
const tool = async (name, args = {}) => {
  const m = await rpc('tools/call', { name, arguments: args });
  assert(!m.error, JSON.stringify(m.error));
  return m.result;
};
const json = r => JSON.parse(r.content[0].text);

(async () => {
  const init = await rpc('initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 't', version: '0' } });
  assert.equal(init.result.serverInfo.name, 'kanvas');
  const list = await rpc('tools/list', {});
  assert(list.result.tools.length >= 10);

  const offline = await tool('get_document');
  assert(offline.isError, 'should report that no tab is open');

  const browser = await chromium.launch();
  const page = await browser.newPage();
  page.on('pageerror', e => { throw e; });
  await page.goto(`http://localhost:${PORT}`);
  await page.waitForSelector('#ai.on');

  const doc = json(await tool('get_document'));
  assert.equal(doc.layers.length, 1);
  await tool('set_canvas', { width: 800, height: 600, background: '#fff4e0' });
  await tool('add_layer', { type: 'rect', props: { x: 50, y: 50, w: 300, h: 200, fill: '#2b7cff', radius: 24 } });
  const text = json(await tool('add_layer', { type: 'text', props: { text: 'Halo dari AI', x: 60, y: 300, fontSize: 64, bold: true } }));
  await tool('update_layer', { id: text.id, props: { color: '#c0392b', blend: 'multiply' } });
  await tool('draw_stroke', { layer_id: 'L1', points: [[400, 100], [600, 300], [700, 150, 0.4]], color: '#16a085', size: 20 });

  const bad = await tool('update_layer', { id: text.id, props: { radius: 5 } });
  assert(bad.isError, 'invalid prop must be rejected');
  const bad2 = await tool('draw_stroke', { layer_id: text.id, points: [[0, 0]] });
  assert(bad2.isError, 'stroke on text layer must be rejected');

  const after = json(await tool('get_document'));
  assert.equal(after.width, 800);
  assert.deepEqual(after.layers.map(l => l.type), ['raster', 'rect', 'text']);

  const png = await tool('export_png');
  assert.equal(png.content[0].type, 'image');
  require('fs').writeFileSync(process.env.OUT || '/dev/null', Buffer.from(png.content[0].data, 'base64'));

  // pixel checks: rect is blue, stroke is green
  const px = await page.evaluate(() => {
    const c = document.querySelector('#view').getContext('2d');
    const at = (x, y) => Array.from(c.getImageData(x, y, 1, 1).data.slice(0, 3));
    return { rect: at(200, 150), stroke: at(500, 200), bg: at(780, 580) };
  });
  assert.deepEqual(px.rect, [43, 124, 255]);
  assert.deepEqual(px.stroke, [22, 160, 133]);
  assert.deepEqual(px.bg, [255, 244, 224]);

  // undo removes the stroke, user and AI share one history
  await tool('undo');
  const undone = await page.evaluate(() => Array.from(document.querySelector('#view').getContext('2d').getImageData(500, 200, 1, 1).data.slice(0, 3)));
  assert.deepEqual(undone, [255, 244, 224]);

  // a user brush stroke in the UI
  const box = await page.locator('#view').boundingBox();
  await page.mouse.move(box.x + 10, box.y + box.height - 20);
  await page.mouse.down();
  await page.mouse.move(box.x + 100, box.y + box.height - 20, { steps: 5 });
  await page.mouse.up();
  const painted = await page.evaluate(() => Array.from(document.querySelector('#view').getContext('2d').getImageData(50, 580, 1, 1).data.slice(0, 3)));
  assert.notDeepEqual(painted, [255, 244, 224]);

  await browser.close();
  srv.kill();
  console.log('ok: all checks passed');
})().catch(e => { console.error(e); srv.kill(); process.exit(1); });
