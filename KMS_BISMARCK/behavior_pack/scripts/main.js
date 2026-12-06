// KMS BISMARCK — adaptive sea/harbour placement engine (Script API @minecraft/server 2.11.0, no experiments).
// Modelled on the "Regional Airport Peak v2" builder: survey -> tiled, chunk-loaded site preparation
// with progress in the action bar -> structure placement -> post-placement (signs, alarm note blocks).
import {
  BlockPermutation,
  BlockVolume,
  CommandPermissionLevel,
  CustomCommandStatus,
  system,
  world
} from "@minecraft/server";
import { SHIP } from "./ship_data.js";

const CFG = {
  structureId: "bismarck:kms_bismarck",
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
  sweepTicks: 4          // radar sweep step (only runs while a radar lever is ON)
};
const REGISTRY_KEY = "bismarck:ships";
const PREFIX = "§b[KMS Bismarck]§r ";
let activeBuild = false;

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
§7• Garis air yang direkomendasikan:§r §a§lY = ${s.waterline}§r (lunas Y=${s.waterline - CFG.waterTop}, dek utama Y=${s.waterline + 5})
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
  const structure = world.structureManager.get(CFG.structureId);
  if (!structure) {
    player?.sendMessage(PREFIX + `§cStruktur ${CFG.structureId} tidak ditemukan. Pastikan Behavior Pack aktif.§r`);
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
    await withLoadedArea(dim, ox, oz, ox + CFG.sizeX - 1, oz + CFG.sizeZ - 1, async () => {
      world.structureManager.place(structure, dim, { x: ox, y: keel, z: oz }, { includeEntities: false, waterlogged: false });
      await system.waitTicks(2);
      decorate(dim, ox, keel, oz);
      progress(99, "memasang papan tanda & alarm...");
      await system.waitTicks(1);
    });
    registerShip({ dim: dim.id, x: ox, y: keel, z: oz, radar: false });
    if (player?.isValid) {
      player.teleport({ x: ox + 12.5, y: keel + 9, z: oz + 9.5 });
      player.onScreenDisplay.setActionBar(`§a§l[KMS Bismarck]§r §f100% SELESAI - garis air Y=${waterline}`);
      player.sendMessage(PREFIX + `Selesai! Lunas di §e(${ox}, ${keel}, ${oz})§r, haluan menghadap §etimur (+X)§r.
§7• Panel listrik pusat: ruang komando (deckhouse depan). Lampu navigasi: anjungan. Radar: ruang peta.
§7• Kamu dipindahkan ke geladak belakang. Lihat documentation/BUILD_REFERENCE.md untuk semua kontrol.`);
    }
    return true;
  } finally {
    activeBuild = false;
  }
}

function sealColumn(dim, x, z, bed, waterline) {
  for (let y = bed; y <= waterline; y++) {
    const b = dim.getBlock({ x, y, z });
    if (b && (b.isAir || (isSoft(b.typeId) && !isLiquid(b.typeId)))) b.setType("minecraft:stone_bricks");
  }
}

function decorate(dim, ox, oy, oz) {
  const at = (p) => dim.getBlock({ x: ox + p.x, y: oy + p.y, z: oz + p.z });
  for (const nb of SHIP.noteblocks) {
    at(nb)?.setType("minecraft:noteblock");
    at(nb.button)?.setPermutation(BlockPermutation.resolve("minecraft:stone_button",
      { facing_direction: nb.button.facing, button_pressed_bit: false }));
  }
  for (const s of SHIP.signs) {
    const b = at(s);
    if (!b) continue;
    b.setPermutation(BlockPermutation.resolve("minecraft:wall_sign", { facing_direction: s.facing }));
    const sign = b.getComponent("minecraft:sign");
    sign?.setText(s.text);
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
  stopRadar(s);
  const waterline = s.y + CFG.waterTop;
  await withLoadedArea(dim, s.x, s.z, s.x + CFG.sizeX - 1, s.z + CFG.sizeZ - 1, () => {
    fillBox(dim, s.x, waterline + 1, s.z, s.x + CFG.sizeX - 1, s.y + CFG.sizeY, s.z + CFG.sizeZ - 1, "minecraft:air");
    fillBox(dim, s.x, s.y, s.z, s.x + CFG.sizeX - 1, waterline, s.z + CFG.sizeZ - 1, "minecraft:water");
  });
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

const sweeps = new Map();   // ship key -> runInterval id
const keyOf = (s) => `${s.dim}|${s.x}|${s.y}|${s.z}`;

function startRadar(s) {
  if (sweeps.has(keyOf(s))) return;
  let step = 0;
  const id = system.runInterval(() => {
    const dim = world.getDimension(s.dim);
    const ring = SHIP.radar.ring;
    const cell = (i) => dim.getBlock({ x: s.x + ring[i][0], y: s.y + ring[i][1], z: s.z + ring[i][2] });
    try {
      cell((step + ring.length - 2) % ring.length)?.setType("minecraft:black_concrete");
      cell((step + ring.length - 1) % ring.length)?.setType("minecraft:green_concrete");   // afterglow
      cell(step)?.setType("minecraft:verdant_froglight");
    } catch {
      // chunk unloaded: skip this frame
    }
    step = (step + 1) % ring.length;
  }, CFG.sweepTicks);
  sweeps.set(keyOf(s), id);
}

function stopRadar(s) {
  const id = sweeps.get(keyOf(s));
  if (id !== undefined) system.clearRun(id);
  sweeps.delete(keyOf(s));
  const dim = world.getDimension(s.dim);
  for (const c of SHIP.radar.ring) {
    try {
      dim.getBlock({ x: s.x + c[0], y: s.y + c[1], z: s.z + c[2] })?.setType("minecraft:black_concrete");
    } catch {
      // unloaded
    }
  }
}

world.afterEvents.leverAction.subscribe((ev) => {
  const l = ev.block.location;
  const dimId = ev.dimension.id;
  const ships = loadShips();
  const s = ships.find((sh) => sh.dim === dimId && l.x - sh.x === SHIP.radar.lever[0] &&
    l.y - sh.y === SHIP.radar.lever[1] && l.z - sh.z === SHIP.radar.lever[2]);
  if (!s) return;
  s.radar = ev.isPowered;
  saveShips(ships);
  if (ev.isPowered) startRadar(s); else stopRadar(s);
});

world.afterEvents.worldLoad.subscribe(() => {
  for (const s of loadShips()) if (s.radar) startRadar(s);
});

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
  reg("bismarck:survey", "Survei laut/daratan untuk KMS Bismarck (126x19, haluan ke timur)", async (p) => {
    const o = originOf(p);
    p.sendMessage(PREFIX + "Memindai lokasi...");
    p.sendMessage(surveyReport(o, await surveySite(p.dimension, o.x, o.y, o.z)));
  });
  reg("bismarck:build_auto", "Survei otomatis lalu bangun KMS Bismarck di garis air yang terdeteksi", runAuto);
  reg("bismarck:build", "Bangun KMS Bismarck: blok di bawah kakimu menjadi lapisan air teratas", (p) => {
    const o = originOf(p);
    return buildShip(p.dimension, o.x, o.y - 1, o.z, p);
  });
  reg("bismarck:remove", "Hapus KMS Bismarck terdekat yang dibangun oleh add-on ini", removeNearest);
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
