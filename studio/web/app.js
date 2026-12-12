'use strict';
// Kanvas: layer-based paint + layout editor. Every edit goes through `commands`,
// which is also what the MCP server calls, so the AI and the user edit the same document.
const $ = s => document.querySelector(s);
const view = $('#view'), vctx = view.getContext('2d');

const BLENDS = ['normal', 'multiply', 'screen', 'overlay', 'darken', 'lighten', 'color-dodge', 'color-burn',
  'hard-light', 'soft-light', 'difference', 'exclusion', 'hue', 'saturation', 'color', 'luminosity'];
const COMMON = ['name', 'visible', 'opacity', 'blend'];
const FIELDS = {
  raster: ['x', 'y'],
  text: ['text', 'x', 'y', 'fontSize', 'font', 'color', 'bold'],
  rect: ['x', 'y', 'w', 'h', 'fill', 'stroke', 'strokeWidth', 'radius'],
  ellipse: ['x', 'y', 'w', 'h', 'fill', 'stroke', 'strokeWidth'],
};
const NUM = new Set(['x', 'y', 'w', 'h', 'fontSize', 'strokeWidth', 'radius', 'opacity']);
const BOOL = new Set(['visible', 'bold']);
const COLOR = new Set(['color', 'fill', 'stroke']);
const DEFAULTS = {
  raster: () => ({ x: 0, y: 0, canvas: blank() }),
  text: () => ({ x: 100, y: 100, text: 'Teks', fontSize: 72, font: 'sans-serif', color: '#222222', bold: false }),
  rect: () => ({ x: 100, y: 100, w: 400, h: 250, fill: '#4f8cff', stroke: '#000000', strokeWidth: 0, radius: 0 }),
  ellipse: () => ({ x: 100, y: 100, w: 300, h: 300, fill: '#ff7a59', stroke: '#000000', strokeWidth: 0 }),
};

let doc = { width: 1080, height: 1080, background: '#ffffff', layers: [] };
let selected = null, tool = 'brush', nextId = 1;
const undoStack = [], redoStack = [];
let pushes = 0;
const UNDO_LIMIT = 20; // shortcut: full raster copies per step, switch to per-layer diffs if memory becomes a problem

// ---------- document ----------
function blank(w = doc.width, h = doc.height) { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; }
function cloneCanvas(src) { const c = blank(src.width, src.height); c.getContext('2d').drawImage(src, 0, 0); return c; }
function byId(id) { const L = doc.layers.find(l => l.id === id); if (!L) throw new Error('layer tidak ada: ' + id); return L; }
const sel = () => doc.layers.find(l => l.id === selected);

function setProps(L, props = {}) {
  const allowed = [...COMMON, ...FIELDS[L.type]], next = {};
  for (let [k, v] of Object.entries(props)) {
    if (k === 'src' && L.type === 'raster') continue;
    if (!allowed.includes(k)) throw new Error(`properti "${k}" tidak berlaku untuk layer ${L.type}`);
    if (NUM.has(k)) { v = Number(v); if (!Number.isFinite(v)) throw new Error(k + ' harus angka'); }
    if (BOOL.has(k)) v = v === true || v === 'true';
    if (k === 'opacity') v = Math.min(1, Math.max(0, v));
    if (k === 'radius' || k === 'strokeWidth' || k === 'fontSize') v = Math.max(0, v);
    if (k === 'blend' && !BLENDS.includes(v)) throw new Error('blend tidak dikenal: ' + v);
    next[k] = v;
  }
  Object.assign(L, next);
}

function addLayer(type, props = {}) {
  if (!DEFAULTS[type]) throw new Error('tipe layer tidak dikenal: ' + type);
  const n = nextId++;
  const L = { id: 'L' + n, type, name: `${type} ${n}`, visible: true, opacity: 1, blend: 'normal', ...DEFAULTS[type]() };
  setProps(L, props);
  doc.layers.push(L);
  selected = L.id;
  return L;
}

function loadImage(src) {
  return new Promise((ok, fail) => {
    const img = new Image();
    img.crossOrigin = 'anonymous'; // a non-CORS image fails here instead of silently breaking PNG export
    img.onload = () => ok(img);
    img.onerror = () => fail(new Error('gagal memuat gambar: ' + String(src).slice(0, 80)));
    img.src = src;
  });
}
async function drawImageInto(L, src) {
  const img = await loadImage(src);
  const s = Math.min(1, doc.width / img.width, doc.height / img.height);
  L.canvas.getContext('2d').drawImage(img, 0, 0, img.width * s, img.height * s);
}

function resize(w, h) {
  w = Math.round(w); h = Math.round(h);
  if (!(w >= 16 && w <= 8000 && h >= 16 && h <= 8000)) throw new Error('ukuran kanvas harus 16–8000 px');
  doc.width = w; doc.height = h;
  for (const L of doc.layers) if (L.canvas) { const c = blank(w, h); c.getContext('2d').drawImage(L.canvas, 0, 0); L.canvas = c; }
}

const info = L => { const { canvas, ...rest } = L; return canvas ? { ...rest, bitmapWidth: canvas.width, bitmapHeight: canvas.height } : rest; };
const describe = () => ({ width: doc.width, height: doc.height, background: doc.background, selected, layers: doc.layers.map(info) });

// ---------- drawing ----------
function drawLayer(ctx, L) {
  if (L.type === 'raster') return ctx.drawImage(L.canvas, L.x, L.y);
  if (L.type === 'text') {
    ctx.font = `${L.bold ? 'bold ' : ''}${L.fontSize}px ${L.font}`;
    ctx.fillStyle = L.color;
    ctx.textBaseline = 'top';
    String(L.text).split('\n').forEach((line, i) => ctx.fillText(line, L.x, L.y + i * L.fontSize * 1.2));
    return;
  }
  ctx.beginPath();
  if (L.type === 'rect') ctx.roundRect(L.x, L.y, L.w, L.h, L.radius);
  else ctx.ellipse(L.x + L.w / 2, L.y + L.h / 2, Math.abs(L.w / 2), Math.abs(L.h / 2), 0, 0, Math.PI * 2);
  if (L.fill) { ctx.fillStyle = L.fill; ctx.fill(); }
  if (L.strokeWidth > 0) { ctx.strokeStyle = L.stroke; ctx.lineWidth = L.strokeWidth; ctx.stroke(); }
}

function bounds(L) {
  if (L.type === 'raster') return { x: L.x, y: L.y, w: L.canvas.width, h: L.canvas.height };
  if (L.type === 'text') {
    vctx.save();
    vctx.font = `${L.bold ? 'bold ' : ''}${L.fontSize}px ${L.font}`;
    const lines = String(L.text).split('\n');
    const w = Math.max(...lines.map(t => vctx.measureText(t).width));
    vctx.restore();
    return { x: L.x, y: L.y, w, h: lines.length * L.fontSize * 1.2 };
  }
  return { x: L.x, y: L.y, w: L.w, h: L.h };
}
const inside = (b, p) => p.x >= b.x && p.y >= b.y && p.x <= b.x + b.w && p.y <= b.y + b.h;

function composite(ctx) {
  ctx.clearRect(0, 0, doc.width, doc.height);
  if (doc.background !== 'transparent') { ctx.fillStyle = doc.background; ctx.fillRect(0, 0, doc.width, doc.height); }
  for (const L of doc.layers) {
    if (!L.visible) continue;
    ctx.save();
    ctx.globalAlpha = L.opacity;
    ctx.globalCompositeOperation = L.blend === 'normal' ? 'source-over' : L.blend;
    drawLayer(ctx, L);
    ctx.restore();
  }
}

function render() {
  if (view.width !== doc.width || view.height !== doc.height) { view.width = doc.width; view.height = doc.height; }
  composite(vctx);
  const L = sel();
  if (L && L.type !== 'raster') {
    const b = bounds(L);
    vctx.save();
    vctx.strokeStyle = '#2b7cff'; vctx.lineWidth = Math.max(1, doc.width / 500); vctx.setLineDash([8, 6]);
    vctx.strokeRect(b.x, b.y, b.w, b.h);
    vctx.restore();
  }
}

function exportPNG() { const c = blank(); composite(c.getContext('2d')); return c.toDataURL('image/png'); }

function strokeSegment(L, a, b, color, size, erase) {
  const c = L.canvas.getContext('2d');
  c.save();
  c.globalCompositeOperation = erase ? 'destination-out' : 'source-over';
  c.strokeStyle = color; c.lineCap = 'round'; c.lineJoin = 'round';
  c.lineWidth = Math.max(0.5, size * b.p);
  c.beginPath(); c.moveTo(a.x - L.x, a.y - L.y); c.lineTo(b.x - L.x, b.y - L.y); c.stroke();
  c.restore();
}

// ---------- undo ----------
function snapshot() {
  return { width: doc.width, height: doc.height, background: doc.background, selected,
    layers: doc.layers.map(L => ({ ...L, canvas: L.canvas && cloneCanvas(L.canvas) })) };
}
function restore(s) { doc = { width: s.width, height: s.height, background: s.background, layers: s.layers }; selected = s.selected; }
function pushUndo() { pushes++; undoStack.push(snapshot()); if (undoStack.length > UNDO_LIMIT) undoStack.shift(); redoStack.length = 0; }
function undo() { if (undoStack.length) { redoStack.push(snapshot()); restore(undoStack.pop()); } }
function redo() { if (redoStack.length) { undoStack.push(snapshot()); restore(redoStack.pop()); } }

// ---------- commands (shared by UI and AI) ----------
function rasterLayer(id) { const L = byId(id); if (L.type !== 'raster') throw new Error(id + ' bukan layer raster'); return L; }
const commands = {
  get_document: () => describe(),
  set_canvas: ({ width, height, background }) => {
    pushUndo();
    if (width || height) resize(width || doc.width, height || doc.height);
    if (background) doc.background = String(background);
    return describe();
  },
  add_layer: async ({ type, props = {} }) => {
    pushUndo();
    const L = addLayer(type, props);
    if (props.src) await drawImageInto(L, props.src);
    return info(L);
  },
  update_layer: ({ id, props = {} }) => { const L = byId(id); pushUndo(); setProps(L, props); return info(L); },
  delete_layer: ({ id }) => {
    byId(id); pushUndo();
    doc.layers = doc.layers.filter(l => l.id !== id);
    if (selected === id) selected = null;
    return describe();
  },
  reorder_layer: ({ id, index }) => {
    const L = byId(id); pushUndo();
    doc.layers.splice(doc.layers.indexOf(L), 1);
    doc.layers.splice(Math.max(0, Math.min(doc.layers.length, Number(index) || 0)), 0, L);
    return describe();
  },
  draw_stroke: ({ layer_id, points, color = '#000000', size = 8, erase = false }) => {
    const L = rasterLayer(layer_id);
    if (!Array.isArray(points) || !points.length) throw new Error('points harus array [[x,y], ...]');
    const pts = points.map(p => ({ x: Number(p[0]), y: Number(p[1]), p: p[2] == null ? 1 : Number(p[2]) }));
    if (pts.some(p => !Number.isFinite(p.x + p.y + p.p))) throw new Error('points berisi nilai bukan angka');
    pushUndo();
    if (pts.length === 1) pts.push(pts[0]);
    for (let i = 1; i < pts.length; i++) strokeSegment(L, pts[i - 1], pts[i], color, Number(size), erase);
    return { ok: true, segments: pts.length - 1 };
  },
  fill_layer: ({ layer_id, color }) => {
    const L = rasterLayer(layer_id); pushUndo();
    const c = L.canvas.getContext('2d'); c.fillStyle = color; c.fillRect(0, 0, L.canvas.width, L.canvas.height);
    return { ok: true };
  },
  clear_layer: ({ layer_id }) => {
    const L = rasterLayer(layer_id); pushUndo();
    L.canvas.getContext('2d').clearRect(0, 0, L.canvas.width, L.canvas.height);
    return { ok: true };
  },
  export_png: () => ({ png: exportPNG().split(',')[1] }),
  undo: () => { undo(); return describe(); },
  redo: () => { redo(); return describe(); },
};
async function run(cmd, args) {
  const before = pushes;
  try { return await commands[cmd](args || {}); }
  catch (e) { if (pushes > before) restore(undoStack.pop()); throw e; } // a failed edit leaves no trace
  finally { render(); refreshUI(); }
}
const tryRun = (cmd, args) => run(cmd, args).catch(e => alert(e.message));

// ---------- UI ----------
function refreshUI() {
  const ul = $('#layers'); ul.innerHTML = '';
  for (const L of [...doc.layers].reverse()) {
    const li = document.createElement('li'); if (L.id === selected) li.className = 'sel';
    const vis = document.createElement('input');
    vis.type = 'checkbox'; vis.checked = L.visible; vis.setAttribute('aria-label', 'Tampilkan ' + L.name);
    vis.onchange = () => tryRun('update_layer', { id: L.id, props: { visible: vis.checked } });
    const b = document.createElement('button');
    b.textContent = `${L.name} · ${L.id}`;
    b.onclick = () => { selected = L.id; render(); refreshUI(); };
    li.append(vis, b); ul.append(li);
  }
  const box = $('#props'); box.innerHTML = '';
  const L = sel();
  if (!L) box.textContent = 'Pilih layer.';
  else for (const k of [...COMMON, ...FIELDS[L.type]]) box.append(field(L, k));
  $('#cw').value = doc.width; $('#ch').value = doc.height;
  if (/^#[0-9a-f]{6}$/i.test(doc.background)) $('#cbg').value = doc.background;
}

function field(L, k) {
  const lab = document.createElement('label'); lab.textContent = k;
  let inp;
  if (k === 'blend') { inp = document.createElement('select'); for (const b of BLENDS) inp.add(new Option(b, b)); }
  else if (k === 'text') inp = document.createElement('textarea');
  else {
    inp = document.createElement('input');
    inp.type = BOOL.has(k) ? 'checkbox' : NUM.has(k) ? 'number' : COLOR.has(k) ? 'color' : 'text';
    if (k === 'opacity') Object.assign(inp, { min: 0, max: 1, step: 0.05 });
  }
  if (inp.type === 'checkbox') inp.checked = L[k]; else inp.value = L[k] ?? '';
  inp.onchange = () => tryRun('update_layer', { id: L.id, props: { [k]: inp.type === 'checkbox' ? inp.checked : inp.value } });
  lab.append(inp);
  return lab;
}

let color = '#222222', size = 12, drag = null;
$('#color').oninput = e => color = e.target.value;
$('#size').oninput = e => size = Number(e.target.value);
for (const b of document.querySelectorAll('[data-tool]')) b.onclick = () => {
  tool = b.dataset.tool;
  document.querySelectorAll('[data-tool]').forEach(x => x.classList.toggle('on', x === b));
};

function toDoc(e) {
  const r = view.getBoundingClientRect();
  return { x: (e.clientX - r.left) * doc.width / r.width, y: (e.clientY - r.top) * doc.height / r.height,
    p: e.pointerType === 'pen' ? Math.max(0.1, e.pressure) : 1 };
}

view.addEventListener('pointerdown', e => {
  const pt = toDoc(e);
  if (tool === 'brush' || tool === 'eraser') {
    let L = sel();
    if (!L || L.type !== 'raster') {
      if (tool === 'eraser') return alert('Pilih layer raster untuk dihapus.');
      pushUndo(); L = addLayer('raster');
    } else pushUndo();
    drag = { mode: 'paint', L, last: pt };
    strokeSegment(L, pt, pt, color, size, tool === 'eraser');
  } else if (tool === 'move') {
    const hit = [...doc.layers].reverse().find(l => l.visible && l.type !== 'raster' && inside(bounds(l), pt));
    if (hit) selected = hit.id;
    const L = sel();
    if (L) { pushUndo(); drag = { mode: 'move', L, start: pt, ox: L.x, oy: L.y }; }
  } else if (tool === 'rect' || tool === 'ellipse') {
    pushUndo();
    drag = { mode: 'shape', L: addLayer(tool, { x: pt.x, y: pt.y, w: 1, h: 1, fill: color }), start: pt };
  } else if (tool === 'text') {
    const t = prompt('Tulis teks:');
    if (t) { pushUndo(); addLayer('text', { x: pt.x, y: pt.y, text: t, color }); }
  }
  if (drag) view.setPointerCapture(e.pointerId);
  render(); refreshUI();
});
view.addEventListener('pointermove', e => {
  if (!drag) return;
  const pt = toDoc(e), { L } = drag;
  if (drag.mode === 'paint') { strokeSegment(L, drag.last, pt, color, size, tool === 'eraser'); drag.last = pt; }
  if (drag.mode === 'move') { L.x = drag.ox + pt.x - drag.start.x; L.y = drag.oy + pt.y - drag.start.y; }
  if (drag.mode === 'shape') {
    L.x = Math.min(pt.x, drag.start.x); L.y = Math.min(pt.y, drag.start.y);
    L.w = Math.abs(pt.x - drag.start.x); L.h = Math.abs(pt.y - drag.start.y);
  }
  render();
});
const endDrag = () => {
  if (drag?.mode === 'shape' && drag.L.w < 4 && drag.L.h < 4) Object.assign(drag.L, { w: 200, h: 200 });
  if (drag) { drag = null; render(); refreshUI(); }
};
view.addEventListener('pointerup', endDrag);
view.addEventListener('pointercancel', endDrag);

const moveSel = d => { const L = sel(); if (L) tryRun('reorder_layer', { id: L.id, index: doc.layers.indexOf(L) + d }); };
$('#undo').onclick = () => run('undo');
$('#redo').onclick = () => run('redo');
$('#addRaster').onclick = () => tryRun('add_layer', { type: 'raster' });
$('#up').onclick = () => moveSel(1);
$('#down').onclick = () => moveSel(-1);
$('#del').onclick = () => { const L = sel(); if (L) tryRun('delete_layer', { id: L.id }); };
$('#cw').onchange = $('#ch').onchange = () => tryRun('set_canvas', { width: Number($('#cw').value), height: Number($('#ch').value) });
$('#cbg').onchange = e => tryRun('set_canvas', { background: e.target.value });

function download(name, href) { const a = document.createElement('a'); a.download = name; a.href = href; a.click(); }
$('#export').onclick = () => download('kanvas.png', exportPNG());
$('#save').onclick = () => {
  const data = { app: 'kanvas', version: 1, width: doc.width, height: doc.height, background: doc.background, nextId,
    layers: doc.layers.map(L => ({ ...info(L), data: L.canvas?.toDataURL() })) };
  const url = URL.createObjectURL(new Blob([JSON.stringify(data)], { type: 'application/json' }));
  download('proyek.kanvas.json', url);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  saved = undoStack.length;
};
$('#open').onclick = () => $('#openFile').click();
$('#openFile').onchange = async e => {
  const f = e.target.files[0]; e.target.value = '';
  if (!f) return;
  try {
    const p = JSON.parse(await f.text());
    if (p.app !== 'kanvas' || !Array.isArray(p.layers)) throw new Error('bukan file proyek Kanvas');
    const layers = [];
    for (const raw of p.layers) {
      if (!DEFAULTS[raw.type]) throw new Error('tipe layer tidak dikenal: ' + raw.type);
      const { id, type, data, bitmapWidth, bitmapHeight, ...props } = raw;
      const L = { id, type, visible: true, opacity: 1, blend: 'normal', ...DEFAULTS[type]() };
      if (type === 'raster') { L.canvas = blank(bitmapWidth || p.width, bitmapHeight || p.height); if (data) L.canvas.getContext('2d').drawImage(await loadImage(data), 0, 0); }
      setProps(L, props);
      layers.push(L);
    }
    pushUndo();
    doc = { width: p.width, height: p.height, background: p.background, layers };
    nextId = p.nextId; selected = null;
  } catch (err) { alert('Gagal membuka: ' + err.message); }
  render(); refreshUI();
};
$('#import').onclick = () => $('#importFile').click();
$('#importFile').onchange = e => {
  const f = e.target.files[0]; e.target.value = '';
  if (f) tryRun('add_layer', { type: 'raster', props: { name: f.name, src: URL.createObjectURL(f) } });
};

let saved = 0;
window.addEventListener('beforeunload', e => { if (undoStack.length !== saved) e.preventDefault(); });
window.addEventListener('keydown', e => {
  if (/INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName)) return;
  const mod = e.ctrlKey || e.metaKey, k = e.key.toLowerCase();
  if (mod && k === 'z') { e.preventDefault(); run(e.shiftKey ? 'redo' : 'undo'); }
  else if (mod && k === 'y') { e.preventDefault(); run('redo'); }
  else if ((k === 'delete' || k === 'backspace') && sel()) tryRun('delete_layer', { id: selected });
});

// ---------- AI bridge: the MCP server pushes commands over SSE, we post results back ----------
if (location.protocol.startsWith('http')) {
  const ai = $('#ai'), es = new EventSource('/events');
  es.onopen = () => { ai.className = 'on'; ai.textContent = 'AI: terhubung'; };
  es.onerror = () => { ai.className = 'off'; ai.textContent = 'AI: tidak terhubung'; };
  es.onmessage = async ev => {
    const { id, cmd, args } = JSON.parse(ev.data);
    let body;
    try {
      if (!commands[cmd]) throw new Error('perintah tidak dikenal: ' + cmd);
      body = { id, result: await run(cmd, args) };
    } catch (err) { body = { id, error: err.message }; }
    fetch('/result', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  };
}

addLayer('raster', { name: 'Layer 1' });
render(); refreshUI();
