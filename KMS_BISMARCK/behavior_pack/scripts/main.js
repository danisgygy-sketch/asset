// KMS BISMARCK — adaptive sea/harbour placement engine (Script API @minecraft/server 2.11.0, no experiments).
// Modelled on the "Regional Airport Peak v2" builder: survey -> tiled, chunk-loaded site preparation
// with progress in the action bar -> structure placement per 64-block segment -> post-placement (signs).
// Also: FuMO 23 A-scope radar consoles and the scripted main battery (/bismarck:fire, /bismarck:level).
import {
  BlockPermutation,
  BlockVolume,
  CommandPermissionLevel,
  CustomCommandParamType,
  CustomCommandStatus,
  StructureRotation,
  system,
  world
} from "@minecraft/server";
import { SHIP } from "./ship_data.js";

const CFG = {
  sizeX: SHIP.size[0],   // length, bow toward +X (east)
  sizeY: SHIP.size[1],
  sizeZ: SHIP.size[2],   // beam, port = -Z (north), starboard = +Z (south)
  waterTop: SHIP.waterTop,   // local Y of the highest water layer (keel = 0)
  margin: 6,             // open water kept around the hull
  basinBelowKeel: 2,     // water depth under the keel
  clearAbove: 6,         // extra air cleared above the mast heads
  surveyStep: 4,
  surveyRange: 48,
  tileX: 64,
  sweepTicks: 3,         // radar trace step (only runs while a radar lever is ON)
  gunRange: 480,         // max target distance from the player's eye (blocks)
  safeDistance: 40,      // no impact closer than this to any registered ship
  shellRadius: 6,        // HE: explosion power per shell
  levelRadius: 8,        // /bismarck:level: radius of the column cleared by each shell
  levelHeight: 160,      // /bismarck:level: blocks cleared above the flatten height
  salvoCooldown: 60      // ticks between salvos of one ship
};
const REGISTRY_KEY = "bismarck:ships";
const PREFIX = "§b[KMS Bismarck]§r ";
const MUSEUM = "kapal museum: tembakan dinonaktifkan (turret tetap bisa diputar).";
let activeBuild = false;

// ship-local block (x, y, z) -> world. A ship berthed bow-west (rot 180) is the same model turned half round inside its
// box, so both horizontal axes are mirrored. Wf is the same for continuous points (muzzles, aim points).
function W(s, x, y, z) {
  return s.rot === 180 ? { x: s.x + CFG.sizeX - 1 - x, y: s.y + y, z: s.z + CFG.sizeZ - 1 - z } : { x: s.x + x, y: s.y + y, z: s.z + z };
}
function Wf(s, x, y, z) {
  return s.rot === 180 ? { x: s.x + CFG.sizeX - x, y: s.y + y, z: s.z + CFG.sizeZ - z } : { x: s.x + x, y: s.y + y, z: s.z + z };
}
const same = (s, p, l) => { const w = W(s, p[0], p[1], p[2]); return w.x === l.x && w.y === l.y && w.z === l.z; };

// ----------------------------------------------------------------------------- helpers
const VEGETATION = ["leaves", "log", "wood", "stem", "sapling", "bush", "fern", "grass", "flower", "dandelion", "poppy",
  "orchid", "allium", "bluet", "tulip", "daisy", "cornflower", "lily", "rose", "peony", "lilac", "sunflower", "vine",
  "bamboo", "cactus", "sugar_cane", "reeds", "mushroom", "cocoa", "snow_layer", "carpet", "petals", "roots", "azalea",
  "kelp", "seagrass", "coral", "sea_pickle", "dripleaf"];

function isLiquid(typeId) {
  return typeId === "minecraft:water" || typeId === "minecraft:flowing_water" || typeId === "minecraft:lava" ||
    typeId === "minecraft:flowing_lava" || typeId === "minecraft:bubble_column";
}

function isSoft(typeId) {
  if (!typeId || typeId === "minecraft:air" || typeId === "minecraft:cave_air" || typeId === "minecraft:void_air") return true;
  if (typeId === "minecraft:grass_block") return false;
  const t = typeId.toLowerCase();
  return VEGETATION.some((v) => t.includes(v));
}

function fillBox(dim, x0, y0, z0, x1, y1, z1, block) {
  const r = dim.heightRange;
  const lo = Math.max(r.min, y0);
  const hi = Math.min(r.max - 1, y1);
  if (x0 > x1 || z0 > z1 || lo > hi) return;
  const step = 28;   // 28^3 < 32768, the fill volume limit
  for (let x = x0; x <= x1; x += step)
    for (let y = lo; y <= hi; y += step)
      for (let z = z0; z <= z1; z += step)
        dim.fillBlocks(new BlockVolume({ x, y, z },
          { x: Math.min(x1, x + step - 1), y: Math.min(hi, y + step - 1), z: Math.min(z1, z + step - 1) }), block);
}

let tickingSeq = 0;
async function withLoadedArea(dim, x0, z0, x1, z1, fn) {
  const tam = world.tickingAreaManager;
  tam.removeAllTickingAreas();
  const id = `bismarck_${++tickingSeq}`;
  await tam.createTickingArea(id, { dimension: dim, from: { x: x0, y: 0, z: z0 }, to: { x: x1, y: 0, z: z1 } });
  try {
    return await fn();
  } finally {
    if (tam.hasTickingArea(id)) tam.removeTickingArea(id);
    await system.waitTicks(1);
  }
}

function sampleColumn(dim, x, z, topY, bottomY) {
  let liquidTop = null;
  let ground = null;
  for (let y = topY; y >= bottomY; y--) {
    const b = dim.getBlock({ x, y, z });
    if (!b || b.isAir) continue;
    if (isLiquid(b.typeId)) {
      if (liquidTop === null) liquidTop = y;
      continue;
    }
    if (isSoft(b.typeId)) continue;
    ground = y;
    break;
  }
  return { liquidTop, ground };
}

function mode(values) {
  const count = new Map();
  let best = values[0];
  for (const v of values) {
    count.set(v, (count.get(v) ?? 0) + 1);
    if (count.get(v) > count.get(best)) best = v;
  }
  return best;
}

// ----------------------------------------------------------------------------- survey
async function surveySite(dim, ox, refY, oz) {
  const r = dim.heightRange;
  const top = Math.min(r.max - 1, refY + CFG.surveyRange);
  const bottom = Math.max(r.min, refY - CFG.surveyRange);
  const m = CFG.margin;
  const samples = [];
  for (let tx = -m; tx < CFG.sizeX + m; tx += CFG.tileX) {
    const tx1 = Math.min(CFG.sizeX + m - 1, tx + CFG.tileX - 1);
    await withLoadedArea(dim, ox + tx, oz - m, ox + tx1, oz + CFG.sizeZ + m - 1, () => {
      for (let lx = tx; lx <= tx1; lx += CFG.surveyStep)
        for (let lz = -m; lz < CFG.sizeZ + m; lz += CFG.surveyStep)
          samples.push(sampleColumn(dim, ox + lx, oz + lz, top, bottom));
    });
  }
  return summarizeSurvey(samples, refY);
}

function summarizeSurvey(samples, refY) {
  const wet = samples.filter((s) => s.liquidTop !== null);
  const grounds = samples.filter((s) => s.ground !== null).map((s) => s.ground).sort((a, b) => a - b);
  const waterFraction = samples.length ? wet.length / samples.length : 0;
  const atSea = waterFraction >= 0.5;
  const median = grounds.length ? grounds[Math.floor(grounds.length / 2)] : refY - 1;
  const waterline = atSea ? mode(wet.map((s) => s.liquidTop)) : median;
  const keelY = waterline - CFG.waterTop;
  const shallow = samples.filter((s) => s.ground !== null && s.ground >= keelY - 1).length;
  return {
    samples: samples.length,
    waterFraction,
    atSea,
    waterline,
    minGround: grounds[0] ?? null,
    maxGround: grounds[grounds.length - 1] ?? null,
    medianGround: median,
    shallowColumns: shallow
  };
}

function surveyReport(o, s) {
  const mode = s.atSea ? "§bLAUT TERBUKA§r" : "§6DARAT -> kolam pelabuhan digali§r";
  return `§b§l=== Survei Lokasi KMS Bismarck (${o.x}, ${o.z}) ===§r
§7• Area:§r ${CFG.sizeX + 2 * CFG.margin}×${CFG.sizeZ + 2 * CFG.margin} blok | Kolom air: §b${Math.round(s.waterFraction * 100)}%§r -> ${mode}
§7• Dasar alami:§r min Y=${s.minGround} | median Y=${s.medianGround} | max Y=${s.maxGround}
§7• Kolom terlalu dangkal untuk lunas (akan dikeruk):§r §e${s.shallowColumns}§r
§7• Garis air yang direkomendasikan:§r §a§lY = ${s.waterline}§r (lunas Y=${s.waterline - CFG.waterTop}, dek utama Y=${s.waterline + 6})
§7Jalankan §a/bismarck:build_auto§7 (otomatis) atau §e/bismarck:build§7 (garis air = blok di bawah kakimu).`;
}

// ----------------------------------------------------------------------------- build
async function buildShip(dim, ox, waterline, oz, player) {
  if (activeBuild) {
    player?.sendMessage(PREFIX + "Pembangunan lain sedang berjalan, tunggu hingga 100%.");
    return false;
  }
  const keel = waterline - CFG.waterTop;
  const r = dim.heightRange;
  const topY = keel + CFG.sizeY + CFG.clearAbove;
  if (keel - CFG.basinBelowKeel - 1 < r.min || topY > r.max - 1) {
    player?.sendMessage(PREFIX + `§cGaris air Y=${waterline} terlalu dekat batas dunia (${r.min}..${r.max - 1}).§r`);
    return false;
  }
  const missing = SHIP.segments.find((sg) => !world.structureManager.get(sg.id));
  if (missing) {
    player?.sendMessage(PREFIX + `§cStruktur ${missing.id} tidak ditemukan. Pastikan Behavior Pack aktif.§r`);
    return false;
  }
  activeBuild = true;
  const m = CFG.margin;
  const bed = keel - CFG.basinBelowKeel;     // lowest water layer
  const x0 = ox - m, x1 = ox + CFG.sizeX + m - 1;
  const z0 = oz - m, z1 = oz + CFG.sizeZ + m - 1;
  const progress = (pct, what) => player?.isValid &&
    player.onScreenDisplay.setActionBar(`§b§l[KMS Bismarck]§r §a${pct}%§r | garis air §eY=${waterline}§r | ${what}`);
  try {
    // keep the player out of the volume that is about to be cleared
    if (player?.isValid) {
      const p = player.location;
      if (p.x >= x0 - 1 && p.x <= x1 + 1 && p.z >= z0 - 1 && p.z <= z1 + 1) {
        player.teleport({ x: x0 - 3, y: Math.max(p.y, waterline + 2), z: z0 - 3 });
      }
    }
    const tiles = [];
    for (let tx = x0 - 1; tx <= x1 + 1; tx += CFG.tileX) tiles.push([tx, Math.min(x1 + 1, tx + CFG.tileX - 1)]);
    for (let i = 0; i < tiles.length; i++) {
      const [ta, tb] = tiles[i];
      await withLoadedArea(dim, ta, z0 - 1, tb, z1 + 1, async () => {
        const a = Math.max(ta, x0), b = Math.min(tb, x1);
        if (a <= b) {
          fillBox(dim, a, waterline + 1, z0, b, topY, z1, "minecraft:air");     // clear sky, terrain, trees
          fillBox(dim, a, bed, z0, b, waterline, z1, "minecraft:water");          // sea basin / harbour
          for (let x = a; x <= b; x++)                                           // seal the basin floor
            for (let z = z0; z <= z1; z++) {
              const blk = dim.getBlock({ x, y: bed - 1, z });
              if (blk && (blk.isAir || isSoft(blk.typeId)) && !isLiquid(blk.typeId)) blk.setType("minecraft:stone");
            }
        }
        // sea wall on the ring just outside the basin wherever the water could spill out
        for (let x = ta; x <= tb; x++)
          for (const z of [z0 - 1, z1 + 1]) sealColumn(dim, x, z, bed, waterline);
        for (const x of [x0 - 1, x1 + 1])
          if (x >= ta && x <= tb) for (let z = z0; z <= z1; z++) sealColumn(dim, x, z, bed, waterline);
        progress(Math.round(((i + 1) / (tiles.length + 1)) * 90), "menyiapkan laut, membersihkan area...");
        await system.waitTicks(1);
      });
    }
    await placeHull(dim, { x: ox, y: keel, z: oz }, (i, n) => progress(90 + Math.round((i / n) * 9), `memasang kapal ${i}/${n}...`));
    registerShip({ dim: dim.id, x: ox, y: keel, z: oz, radar: [], headings: {} });
    if (player?.isValid) {
      const sp = SHIP.spawn;
      player.teleport({ x: ox + sp[0] + 0.5, y: keel + sp[1], z: oz + sp[2] + 0.5 });
      player.onScreenDisplay.setActionBar(`§a§l[KMS Bismarck]§r §f100% SELESAI - garis air Y=${waterline}`);
      player.sendMessage(PREFIX + `Selesai! Lunas di §e(${ox}, ${keel}, ${oz})§r, haluan menghadap §etimur (+X)§r.
${bridgeText({ x: ox, y: keel, z: oz })}
§7• Telegraf mesin: Kommandozentrale (dek platform, seksi XIV). Radar: Vormars, anjungan, pos komando belakang.
§7• Meriam: lihat ke sasaran lalu §e/bismarck:fire§7, atau §e/bismarck:level [tinggi]§7 untuk meratakan bukit.
§7• Kamu dipindahkan ke geladak belakang. Lihat documentation/BUILD_REFERENCE.md untuk semua kontrol.`);
    }
    return true;
  } finally {
    activeBuild = false;
  }
}

// Museum berth: the basin already exists, so nothing is dug, filled or cleared. The ship's whole box (keel to masthead)
// must hold only air or water, otherwise nothing is placed. Firing is locked; turret training, radar and lights work.
const OPEN = ["minecraft:air", "minecraft:water", "minecraft:flowing_water"];

async function berthShip(dim, o, bowWest, player) {
  const say = (m) => player?.sendMessage(PREFIX + m);
  if (activeBuild) return say("Pembangunan lain sedang berjalan, tunggu hingga 100%.");
  const keel = o.y - CFG.waterTop;
  const r = dim.heightRange;
  if (keel < r.min || keel + CFG.sizeY - 1 > r.max - 1) return say(`§cGaris air Y=${o.y} terlalu dekat batas dunia.§r`);
  const missing = SHIP.segments.find((sg) => !world.structureManager.get(sg.id));
  if (missing) return say(`§cStruktur ${missing.id} tidak ditemukan. Pastikan Behavior Pack aktif.§r`);
  activeBuild = true;
  const s = { dim: dim.id, x: o.x, y: keel, z: o.z, rot: bowWest ? 180 : 0, museum: true, radar: [], headings: {} };
  const span = (sg) => spanOf(s, sg);
  const z1 = s.z + CFG.sizeZ - 1, top = keel + CFG.sizeY - 1;
  try {
    for (const sg of SHIP.segments) {
      const [a, b] = span(sg);
      const blocked = await withLoadedArea(dim, a, s.z, b, z1, () =>
        dim.containsBlock(new BlockVolume({ x: a, y: keel, z: s.z }, { x: b, y: top, z: z1 }), { excludeTypes: OPEN }, false));
      if (blocked) {
        return say(`§cBerth tidak kosong: ada blok padat di X ${a}..${b}, Y ${keel}..${top}, Z ${s.z}..${z1}. ` +
          "Tidak ada yang dipasang.§r");
      }
    }
    await placeHull(dim, s, (i, n) => player?.isValid && player.onScreenDisplay.setActionBar(`§b§l[KMS Bismarck]§r berth museum ${i}/${n}`));
    registerShip(s);
    if (player?.isValid) {
      const sp = SHIP.spawn;
      player.teleport(Wf(s, sp[0] + 0.5, sp[1], sp[2] + 0.5));
    }
    say(`Tertambat di berth museum: X ${s.x}..${s.x + CFG.sizeX - 1}, Z ${s.z}..${z1}, lunas Y=${keel}, garis air Y=${o.y}, ` +
      `haluan ke §e${bowWest ? "barat (-X), sisi kanan (starboard) menghadap utara" : "timur (+X)"}§r. Mode museum: tembakan dikunci.\n` +
      bridgeText(s));
  } finally {
    activeBuild = false;
  }
}

// where the bridge fire control station is, for the chat message after building
function bridgeText(s) {
  const b = W(s, 141, 30, 17);
  return `§7• §eANJUNGAN§7 (kendali tembak, alarm, radar): sekitar (${b.x}, ${b.y}, ${b.z}). Masuk pintu samping rumah geladak depan, ` +
    "lalu naik tangga di sisi belakang menara sampai paling atas.";
}

// world X range of a segment
function spanOf(s, sg) {
  const a = s.rot === 180 ? s.x + CFG.sizeX - sg.x - sg.size[0] : s.x + sg.x;
  return [a, a + sg.size[0] - 1];
}

// Pass 1 places every segment; until its neighbour is placed, water can run in through the open cut and break fittings.
// Pass 2 places them again over the now closed hull (structure air replaces that water). Then: items dropped by anything
// that broke are removed, lanterns and doors are placed (stored as air in the structure), then signs, note blocks, sensors.
async function placeHull(dim, s, progress) {
  const n = SHIP.segments.length;
  const z1 = s.z + CFG.sizeZ - 1;
  for (let pass = 0; pass < 2; pass++) {
    for (let i = 0; i < n; i++) {
      const sg = SHIP.segments[i];
      const [a, b] = spanOf(s, sg);
      await withLoadedArea(dim, a, s.z, b, z1, async () => {
        world.structureManager.place(world.structureManager.get(sg.id), dim, { x: a, y: s.y, z: s.z },
          { includeEntities: false, waterlogged: false, rotation: s.rot === 180 ? StructureRotation.Rotate180 : StructureRotation.None });
        await system.waitTicks(2);
      });
      progress?.(pass * n + i + 1, 2 * n + 1);
    }
  }
  for (const sg of SHIP.segments) {
    const [a, b] = spanOf(s, sg);
    await withLoadedArea(dim, a, s.z, b, z1, async () => {
      for (const e of dim.getEntities({ type: "minecraft:item", location: { x: a, y: s.y, z: s.z },
        volume: { x: b - a, y: CFG.sizeY - 1, z: CFG.sizeZ - 1 } })) safe(() => e.remove());
      placeFragile(dim, s, sg.x, sg.x + sg.size[0] - 1);
      decorate(dim, s, sg.x, sg.x + sg.size[0] - 1);
      await system.waitTicks(1);
    });
  }
  progress?.(2 * n + 1, 2 * n + 1);
}

const FLIP = { north: "south", south: "north", east: "west", west: "east" };
function placeFragile(dim, s, xa, xb) {   // SHIP.fragile is sorted by Y: a door's lower half comes before its upper half
  const perms = SHIP.fragilePalette.map(({ name, states }) => {
    const st = { ...states };
    const k = "minecraft:cardinal_direction";
    if (s.rot === 180 && st[k]) st[k] = FLIP[st[k]];
    return BlockPermutation.resolve(name, st);
  });
  for (const [x, y, z, i] of SHIP.fragile) {
    if (x >= xa && x <= xb) safe(() => dim.getBlock(W(s, x, y, z))?.setPermutation(perms[i]));
  }
}

function sealColumn(dim, x, z, bed, waterline) {
  for (let y = bed; y <= waterline; y++) {
    const b = dim.getBlock({ x, y, z });
    if (b && (b.isAir || (isSoft(b.typeId) && !isLiquid(b.typeId)))) b.setType("minecraft:stone_bricks");
  }
}

function decorate(dim, s, xa, xb) {
  const at = (p) => (p.x >= xa && p.x <= xb ? dim.getBlock(W(s, p.x, p.y, p.z)) : undefined);
  const face = (f) => (s.rot === 180 ? [0, 1, 3, 2, 5, 4][f] : f);    // facing_direction turned half round
  for (const nb of SHIP.noteblocks) {
    at(nb)?.setType("minecraft:noteblock");
    if (nb.button) at(nb.button)?.setPermutation(BlockPermutation.resolve("minecraft:stone_button",
      { facing_direction: face(nb.button.facing), button_pressed_bit: false }));
  }
  for (const p of SHIP.sensors) {     // inverted daylight sensors: deck, navigation and masthead lights at night
    at({ x: p[0], y: p[1], z: p[2] })?.setType("minecraft:daylight_detector_inverted");
  }
  for (const sg of SHIP.signs) {
    const b = at(sg);
    if (!b) continue;
    b.setPermutation(BlockPermutation.resolve("minecraft:wall_sign", { facing_direction: face(sg.facing) }));
    const sign = b.getComponent("minecraft:sign");
    sign?.setText(sg.text);
    sign?.setWaxed(true);
  }
}

// ----------------------------------------------------------------------------- remove
async function removeNearest(player) {
  const ships = loadShips();
  const p = player.location;
  let best = -1, bestD = Infinity;
  ships.forEach((s, i) => {
    if (s.dim !== player.dimension.id) return;
    const d = Math.hypot(p.x - (s.x + CFG.sizeX / 2), p.z - (s.z + CFG.sizeZ / 2));
    if (d < bestD) { bestD = d; best = i; }
  });
  if (best < 0 || bestD > 200) {
    player.sendMessage(PREFIX + "Tidak ada kapal terdaftar dalam radius 200 blok.");
    return;
  }
  const s = ships[best];
  const dim = player.dimension;
  SHIP.radar.forEach((_, c) => stopRadar(s, c));
  for (const g of SHIP.guns) {         // a trained turret can reach past the ship's box: clear its cells first
    const o = W(s, g.x, 0, g.z);
    await withLoadedArea(dim, o.x - 22, o.z - 22, o.x + 22, o.z + 22, () => {
      for (const c of turretCells(g, headingOf(s, g)))
        safe(() => dim.getBlock(W(s, g.x + c[0], g.base + c[2], g.z + c[1]))?.setType("minecraft:air"));
    });
  }
  const waterline = s.y + CFG.waterTop;
  for (const sg of SHIP.segments) {
    const a = s.x + sg.x, b = a + sg.size[0] - 1;
    await withLoadedArea(dim, a, s.z, b, s.z + CFG.sizeZ - 1, () => {
      fillBox(dim, a, waterline + 1, s.z, b, s.y + CFG.sizeY, s.z + CFG.sizeZ - 1, "minecraft:air");
      fillBox(dim, a, s.y, s.z, b, waterline, s.z + CFG.sizeZ - 1, "minecraft:water");
    });
  }
  ships.splice(best, 1);
  saveShips(ships);
  player.sendMessage(PREFIX + `Kapal di (${s.x}, ${s.y}, ${s.z}) dihapus; area dikembalikan menjadi air.`);
}

// ----------------------------------------------------------------------------- registry + radar
function loadShips() {
  try {
    return JSON.parse(world.getDynamicProperty(REGISTRY_KEY) ?? "[]");
  } catch {
    return [];
  }
}
function saveShips(ships) {
  world.setDynamicProperty(REGISTRY_KEY, JSON.stringify(ships));
}
function registerShip(ship) {
  const ships = loadShips().filter((s) => !(s.dim === ship.dim && s.x === ship.x && s.y === ship.y && s.z === ship.z));
  ships.push(ship);
  saveShips(ships);
}

// FuMO 23 A-scope: cell 0 = transmitted pulse (always bright), a trace runs along the cells and a target echo
// stands at one range cell, changing after every few sweeps.
const sweeps = new Map();   // ship key|console -> runInterval id
const keyOf = (s, c) => `${s.dim}|${s.x}|${s.y}|${s.z}|${c}`;

function radarCells(s, c) {
  const dim = world.getDimension(s.dim);
  return SHIP.radar[c].cells.map((p) => () => dim.getBlock(W(s, p[0], p[1], p[2])));
}

function startRadar(s, c) {
  if (sweeps.has(keyOf(s, c))) return;
  const cells = radarCells(s, c);
  let step = 0, echo = 2 + Math.floor(Math.random() * (cells.length - 2)), sweepsDone = 0;
  const id = system.runInterval(() => {
    try {
      cells.forEach((cell, i) => {
        const bright = i === 0 || i === step || (i === echo && step >= echo);
        cell()?.setType(bright ? "minecraft:verdant_froglight" : "minecraft:black_concrete");
      });
    } catch {
      // chunk unloaded: skip this frame
    }
    step = (step + 1) % cells.length;
    if (step === 0 && ++sweepsDone % 4 === 0) echo = 2 + Math.floor(Math.random() * (cells.length - 2));
  }, CFG.sweepTicks);
  sweeps.set(keyOf(s, c), id);
}

function stopRadar(s, c) {
  const id = sweeps.get(keyOf(s, c));
  if (id !== undefined) system.clearRun(id);
  sweeps.delete(keyOf(s, c));
  for (const cell of radarCells(s, c)) {
    try {
      cell()?.setType("minecraft:black_concrete");
    } catch {
      // unloaded
    }
  }
}

function radarOn(s) {
  return Array.isArray(s.radar) ? s.radar : [];
}

world.afterEvents.leverAction.subscribe((ev) => {
  const l = ev.block.location;
  const dimId = ev.dimension.id;
  const ships = loadShips();
  for (const s of ships) {
    if (s.dim !== dimId) continue;
    const c = SHIP.radar.findIndex((r) => same(s, r.lever, l));
    if (c < 0) continue;
    s.radar = radarOn(s).filter((i) => i !== c).concat(ev.isPowered ? [c] : []);
    saveShips(ships);
    if (ev.isPowered) startRadar(s, c); else stopRadar(s, c);
    return;
  }
});

world.afterEvents.worldLoad.subscribe(() => {
  for (const s of loadShips()) for (const c of radarOn(s)) startRadar(s, c);
});

// ----------------------------------------------------------------------------- main battery (scripted)
// Shells are simulated by the script: muzzle flash at the gun, a particle trail along a ballistic arc, then either an
// HE explosion (/bismarck:fire) or a cleared cylinder above a flatten height (/bismarck:level). No TNT is used: TNT
// entities would fall back onto the ship and their flight cannot be aimed reliably.
const lastSalvo = new Map();

function nearestShip(player, maxD) {
  let best, bestD = Infinity;
  for (const s of loadShips()) {
    if (s.dim !== player.dimension.id) continue;
    const d = Math.hypot(player.location.x - (s.x + CFG.sizeX / 2), player.location.z - (s.z + CFG.sizeZ / 2));
    if (d < bestD) { bestD = d; best = s; }
  }
  return bestD <= maxD ? best : undefined;
}

// relative bearing of a point from the ship, clockwise from the bow (+X); starboard (+Z) = 90
export function bearing(s, p) {
  const deg = Math.atan2(p.z - (s.z + CFG.sizeZ / 2), p.x - (s.x + CFG.sizeX / 2)) * 180 / Math.PI;
  return (deg - (s.rot ?? 0) + 720) % 360;
}

export function inArc(b, [from, to]) {
  return from > to ? b >= from || b <= to : b >= from && b <= to;
}

function distanceToShips(dimId, p) {
  let d = Infinity;
  for (const s of loadShips()) {
    if (s.dim !== dimId) continue;
    const dx = Math.max(s.x - p.x, 0, p.x - (s.x + CFG.sizeX - 1));
    const dz = Math.max(s.z - p.z, 0, p.z - (s.z + CFG.sizeZ - 1));
    const dy = Math.max(s.y - p.y, 0, p.y - (s.y + CFG.sizeY - 1));
    d = Math.min(d, Math.hypot(dx, dy, dz));
  }
  return d;
}

function safe(fn) {
  try {
    fn();
  } catch {
    // unloaded chunk or unknown particle on this platform: skip
  }
}

function clearColumn(dim, c, floorY) {
  const r = CFG.levelRadius;
  const hi = Math.min(dim.heightRange.max - 1, floorY + CFG.levelHeight);
  for (let dx = -r; dx <= r; dx++) {
    const w = Math.floor(Math.sqrt(r * r - dx * dx));
    fillBox(dim, c.x + dx, floorY + 1, c.z - w, c.x + dx, hi, c.z + w, "minecraft:air");
  }
}

// mode "fire": HE salvo; mode "level": flatten everything above floorY around each impact
function salvo(player, mode, floorY) {
  const s = nearestShip(player, 300);
  if (!s) return "Tidak ada KMS Bismarck terdaftar dalam radius 300 blok.";
  if (s.museum) return MUSEUM;
  const k = keyOf(s, "guns");
  if (system.currentTick - (lastSalvo.get(k) ?? -1e9) < CFG.salvoCooldown) return "Meriam sedang diisi ulang...";
  const hit = player.getBlockFromViewDirection({ maxDistance: CFG.gunRange, includeLiquidBlocks: true });
  if (!hit) return `Tidak ada sasaran dalam ${CFG.gunRange} blok (atau chunk belum dimuat).`;
  const t = hit.block.location;
  if (distanceToShips(s.dim, t) < CFG.safeDistance) return `Sasaran terlalu dekat dengan kapal (< ${CFG.safeDistance} blok).`;
  const b = bearing(s, t);
  const guns = SHIP.guns.filter((g) => inArc(b, g.arc));
  if (!guns.length) return `Baringan ${Math.round(b)}° di luar sektor tembak semua turret.`;
  if (mode === "level" && floorY === undefined) floorY = s.y + CFG.waterTop + 1;
  lastSalvo.set(k, system.currentTick);
  launch(player.dimension, s, guns, t, mode, floorY);
  return `Salvo ${guns.map((g) => g.name).join(", ")} -> baringan ${Math.round(b)}°, ` +
    `jarak ${Math.round(Math.hypot(t.x - player.location.x, t.z - player.location.z))} blok` +
    (mode === "level" ? `, meratakan di atas Y=${floorY}` : "");
}

function launch(dim, s, guns, t, mode, floorY) {
  guns.forEach((g, gi) => muzzlesOf(s, g).forEach((from, mi) => {
    const spread = mode === "fire" ? 4 : 2;
    const to = { x: t.x + 0.5 + (Math.random() - 0.5) * spread * 2, y: t.y + 0.5, z: t.z + 0.5 + (Math.random() - 0.5) * spread * 2 };
    system.runTimeout(() => fireShell(dim, from, to, mode, floorY), gi * 4 + mi * 2);
  }));
}

// ----------------------------------------------------------------------------- turrets: training + fire control
// The gun house is a block shape (generated with the ship, see generate_ship.turret_shape) that the script redraws at
// 45-degree steps around the centre cell (x, 17) - same inverse sampling as generate_ship.turret_cells.
// Redstone: in each barbette chamber the TRAIN buttons light a traverse motor lamp, and the local LOAD lever AND the FIRE
// line from the central fire control station (section XV) light the FIRE lamp. The script acts only while those lamps
// are actually lit, so a broken circuit means no training / no shot.
const snap = (v) => Math.round(v * 1e6) / 1e6;

export function turretCells(g, heading) {
  const R = 22;
  const c = Math.cos(heading * Math.PI / 180), sn = Math.sin(heading * Math.PI / 180);
  const cols = new Map();
  for (const [u, v, dy, i] of g.shape) {
    const k = `${u},${v}`;
    if (!cols.has(k)) cols.set(k, []);
    cols.get(k).push([dy, g.shapeBlocks[i]]);
  }
  const out = [];
  for (let a = -R; a <= R; a++)
    for (let b = -R; b <= R; b++) {
      const u = snap(a * c + b * sn), v = snap(-a * sn + b * c);
      const col = cols.get(`${Math.floor(u + 0.5)},${Math.floor(v + 0.5)}`);
      if (col) for (const [dy, n] of col) out.push([a, b, dy, n]);
    }
  return out;
}

function headingOf(s, g) {
  return s.headings?.[g.name] ?? g.heading;
}

function muzzlesOf(s, g) {
  const h = headingOf(s, g) * Math.PI / 180, c = Math.cos(h), sn = Math.sin(h);
  return [-2, 2].map((v) => Wf(s, g.x + 0.5 + 21 * c - v * sn, g.base + 3.5, g.z + 0.5 + 21 * sn + v * c));
}

function blockAt(dim, s, p) {
  return dim.getBlock(W(s, p[0], p[1], p[2]));
}

function leverOn(dim, s, p) {
  return blockAt(dim, s, p)?.permutation.getState("open_bit") === true;
}

const lampLit = (dim, s, p) => blockAt(dim, s, p)?.typeId === "minecraft:lit_redstone_lamp";

// redraw turret g of ship s from its current heading to `to`; refuses if a new cell is occupied by anything else
function trainTurret(dim, s, g, to) {
  const from = headingOf(s, g);
  const key = (c) => `${c[0]},${c[1]},${c[2]}`;
  const oldCells = turretCells(g, from), newCells = turretCells(g, to);
  const old = new Set(oldCells.map(key));
  const at = (c) => dim.getBlock(W(s, g.x + c[0], g.base + c[2], g.z + c[1]));
  for (const c of newCells) {
    if (old.has(key(c))) continue;
    const b = at(c);
    if (!b) return "area belum dimuat";
    if (!b.isAir && !b.isLiquid) return `terhalang ${b.typeId.replace("minecraft:", "")}`;
  }
  const keep = new Set(newCells.map(key));
  for (const c of oldCells) if (!keep.has(key(c))) at(c)?.setType("minecraft:air");
  for (const c of newCells) at(c)?.setType(c[3] === "air" ? "minecraft:air" : `minecraft:${c[3]}`);
  const ships = loadShips();
  const rec = ships.find((r) => keyOf(r, "") === keyOf(s, ""));
  s.headings = { ...(s.headings ?? {}), [g.name]: to };
  if (rec) { rec.headings = s.headings; saveShips(ships); }
  return null;
}

function rotateStep(dim, s, g, dir, say) {
  const list = g.allowed, h = headingOf(s, g);
  const i = list.indexOf(h) + dir;
  if (i < 0 || i >= list.length) return say(`Turret ${g.name}: batas sektor latih (${h}°).`);
  const err = trainTurret(dim, s, g, list[i]);
  if (err) return say(`Turret ${g.name}: tidak bisa berputar ke ${list[i]}° (${err}).`);
  safe(() => dim.playSound("random.anvil_land", W(s, g.x, g.base + 2, g.z), { volume: 0.6, pitch: 0.5 }));
  say(`Turret ${g.name} -> ${list[i]}° (dari haluan, searah jarum jam).`);
}

function turretFire(dim, s, g, say) {
  if (s.museum) return say(`Turret ${g.name}: ${MUSEUM}`);
  const k = keyOf(s, g.name);
  if (system.currentTick - (lastSalvo.get(k) ?? -1e9) < CFG.salvoCooldown) return say(`Turret ${g.name}: sedang diisi ulang...`);
  const fc = SHIP.fireControl;
  const n = fc.range.reduce((acc, p, i) => acc + (leverOn(dim, s, p) ? 1 << i : 0), 0);
  const range = 100 + n * 50;
  const mode = leverOn(dim, s, fc.mode) ? "level" : "fire";
  const h = headingOf(s, g), rad = h * Math.PI / 180;
  const aim = Wf(s, g.x + 0.5 + (21 + range) * Math.cos(rad), 0, g.z + 0.5 + (21 + range) * Math.sin(rad));
  const tx = Math.floor(aim.x), tz = Math.floor(aim.z);
  const top = dim.getTopmostBlock({ x: tx, z: tz });
  if (!top) return say(`Turret ${g.name}: titik jatuh (${tx}, ${tz}) belum dimuat. Kurangi jarak atau mendekatlah.`);
  const t = top.location;
  if (distanceToShips(s.dim, t) < CFG.safeDistance) return say(`Turret ${g.name}: titik jatuh terlalu dekat dengan kapal.`);
  lastSalvo.set(k, system.currentTick);
  const floorY = s.y + CFG.waterTop + 1;
  launch(dim, s, [g], t, mode, floorY);
  const load = blockAt(dim, s, g.control.load);
  safe(() => load.setPermutation(load.permutation.withState("open_bit", false)));
  say(`Turret ${g.name} TEMBAK: ${mode === "fire" ? "HE" : `ratakan di atas Y=${floorY}`}, baringan ${h}°, jarak ${range} blok. ` +
    "Tuas MUAT kembali OFF: isi ulang.");
}

// watch a lamp for up to `ticks` ticks after a button press (signals need time to travel through the repeaters)
function whenLit(dim, s, lamp, ticks, then, otherwise) {
  let n = 0;
  const id = system.runInterval(() => {
    n++;
    let lit = false;
    try {
      lit = lampLit(dim, s, lamp);
    } catch {
      // unloaded
    }
    if (lit) { system.clearRun(id); then(); } else if (n >= ticks) { system.clearRun(id); otherwise(); }
  }, 1);
}

world.afterEvents.buttonPush.subscribe((ev) => {
  const l = ev.block.location;
  const player = ev.source?.typeId === "minecraft:player" ? ev.source : undefined;
  const say = (m) => player?.sendMessage(PREFIX + m);
  for (const s of loadShips()) {
    if (s.dim !== ev.dimension.id) continue;
    for (const g of SHIP.guns) {
      const c = g.control;
      if (same(s, c.central, l)) {
        whenLit(ev.dimension, s, c.lamp, 60, () => turretFire(ev.dimension, s, g, say),
          () => say(`Turret ${g.name} tidak menjawab: tuas MUAT di ruang barbette belum ON (lampu TEMBAK tidak menyala).`));
        return;
      }
      for (const [side, dir] of [["left", -1], ["right", 1]]) {
        if (same(s, c[side].button, l)) {
          whenLit(ev.dimension, s, c[side].lamp, 10, () => rotateStep(ev.dimension, s, g, dir, say),
            () => say(`Turret ${g.name}: motor putar tidak mendapat arus.`));
          return;
        }
      }
    }
  }
});

function fireShell(dim, from, to, mode, floorY) {
  safe(() => dim.spawnParticle("minecraft:huge_explosion_emitter", from));
  safe(() => dim.playSound("random.explode", from, { volume: 4, pitch: 0.5 }));
  const dist = Math.hypot(to.x - from.x, to.z - from.z);
  const ticks = Math.max(8, Math.min(60, Math.round(dist / 12)));
  const apex = Math.min(80, dist * 0.18);
  let i = 0;
  const id = system.runInterval(() => {
    i++;
    const f = i / ticks;
    const p = {
      x: from.x + (to.x - from.x) * f,
      y: from.y + (to.y - from.y) * f + 4 * apex * f * (1 - f),
      z: from.z + (to.z - from.z) * f
    };
    safe(() => dim.spawnParticle("minecraft:basic_flame_particle", p));
    if (i < ticks) return;
    system.clearRun(id);
    if (mode === "fire") {
      safe(() => dim.createExplosion(to, CFG.shellRadius, { breaksBlocks: true, causesFire: false, allowUnderwater: true }));
    } else {
      safe(() => clearColumn(dim, { x: Math.floor(to.x), z: Math.floor(to.z) }, floorY));
      safe(() => dim.spawnParticle("minecraft:huge_explosion_emitter", to));
      safe(() => dim.playSound("random.explode", to, { volume: 4 }));
    }
  }, 1);
}

// ----------------------------------------------------------------------------- commands
function originOf(player) {
  return { x: Math.floor(player.location.x), y: Math.floor(player.location.y), z: Math.floor(player.location.z) };
}

async function runAuto(player) {
  const o = originOf(player);
  player.sendMessage(PREFIX + "Memindai laut/daratan di area kapal...");
  const s = await surveySite(player.dimension, o.x, o.y, o.z);
  player.sendMessage(surveyReport(o, s));
  await buildShip(player.dimension, o.x, s.waterline, o.z, player);
}

system.beforeEvents.startup.subscribe(({ customCommandRegistry }) => {
  const reg = (name, description, action) => customCommandRegistry.registerCommand(
    { name, description, permissionLevel: CommandPermissionLevel.GameDirectors, cheatsRequired: true },
    (origin) => {
      const e = origin.sourceEntity;
      if (!e || e.typeId !== "minecraft:player") {
        return { status: CustomCommandStatus.Failure, message: "Jalankan perintah ini sebagai pemain." };
      }
      system.run(() => void action(e));
      return { status: CustomCommandStatus.Success, message: "KMS Bismarck: perintah diterima." };
    });
  reg("bismarck:survey", `Survei laut/daratan untuk KMS Bismarck 1:1 (${CFG.sizeX}x${CFG.sizeZ}, haluan ke timur)`, async (p) => {
    const o = originOf(p);
    p.sendMessage(PREFIX + "Memindai lokasi...");
    p.sendMessage(surveyReport(o, await surveySite(p.dimension, o.x, o.y, o.z)));
  });
  reg("bismarck:build_auto", "Survei otomatis lalu bangun KMS Bismarck di garis air yang terdeteksi", runAuto);
  reg("bismarck:build", "Bangun KMS Bismarck: blok di bawah kakimu menjadi lapisan air teratas", (p) => {
    const o = originOf(p);
    return buildShip(p.dimension, o.x, o.y - 1, o.z, p);
  });
  customCommandRegistry.registerEnum("bismarck:haluan", ["barat", "timur"]);
  customCommandRegistry.registerCommand({
    name: "bismarck:berth",
    description: "Tambatkan KMS Bismarck di kolam museum yang sudah ada: sudut barat-laut kotak kapal, Y = lapisan air teratas",
    permissionLevel: CommandPermissionLevel.GameDirectors, cheatsRequired: true,
    mandatoryParameters: [{ name: "sudut", type: CustomCommandParamType.Location }],
    optionalParameters: [{ name: "bismarck:haluan", type: CustomCommandParamType.Enum }]
  }, (origin, corner, bow) => {
    const e = origin.sourceEntity;
    if (!e || e.typeId !== "minecraft:player") {
      return { status: CustomCommandStatus.Failure, message: "Jalankan perintah ini sebagai pemain." };
    }
    const o = { x: Math.floor(corner.x), y: Math.floor(corner.y), z: Math.floor(corner.z) };
    system.run(() => void berthShip(e.dimension, o, (bow ?? "barat") === "barat", e));
    return { status: CustomCommandStatus.Success, message: "KMS Bismarck: perintah tambat diterima." };
  });
  reg("bismarck:remove", "Hapus KMS Bismarck terdekat yang dibangun oleh add-on ini", removeNearest);
  const gun = (name, description, mode, params) => customCommandRegistry.registerCommand(
    { name, description, permissionLevel: CommandPermissionLevel.GameDirectors, cheatsRequired: true, optionalParameters: params },
    (origin, height) => {
      const e = origin.sourceEntity;
      if (!e || e.typeId !== "minecraft:player") {
        return { status: CustomCommandStatus.Failure, message: "Jalankan perintah ini sebagai pemain." };
      }
      system.run(() => e.sendMessage(PREFIX + salvo(e, mode, height)));
      return { status: CustomCommandStatus.Success, message: "KMS Bismarck: perintah tembak diterima." };
    });
  gun("bismarck:fire", "Salvo meriam 38 cm (ledakan HE) ke blok yang kamu lihat", "fire", []);
  gun("bismarck:level", "Salvo peratakan: hapus bukit di atas tinggi Y (default garis air + 1) di titik yang kamu lihat", "level",
    [{ name: "tinggi", type: CustomCommandParamType.Integer }]);
});

system.afterEvents.scriptEventReceive.subscribe((ev) => {
  if (ev.id !== "bismarck:build_here") return;
  const player = ev.sourceEntity?.typeId === "minecraft:player" ? ev.sourceEntity : undefined;
  if (!player) return;
  if (ev.message.trim().toLowerCase() === "manual") {
    const o = originOf(player);
    void buildShip(player.dimension, o.x, o.y - 1, o.z, player);
  } else {
    void runAuto(player);
  }
});
