// Offline self-test of behavior_pack/scripts/main.js against a mocked @minecraft/server.
// Run: node source/test/selftest.mjs   (from KMS_BISMARCK/). It is not a substitute for in-game testing.
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(here, "..", "..");
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "bismarck-test-"));
fs.mkdirSync(path.join(tmp, "node_modules", "@minecraft", "server"), { recursive: true });
fs.copyFileSync(path.join(here, "mock_server.mjs"), path.join(tmp, "node_modules", "@minecraft", "server", "index.mjs"));
fs.writeFileSync(path.join(tmp, "node_modules", "@minecraft", "server", "package.json"),
  JSON.stringify({ name: "@minecraft/server", type: "module", main: "index.mjs" }));
for (const f of ["main.js", "ship_data.js"]) fs.copyFileSync(path.join(root, "behavior_pack", "scripts", f), path.join(tmp, f));
fs.writeFileSync(path.join(tmp, "package.json"), JSON.stringify({ type: "module" }));

const mock = await import(pathToFileURL(path.join(tmp, "node_modules", "@minecraft", "server", "index.mjs")));
// terrain: sea (surface Y=62, seabed Y=50) for x < 80, land (grass at Y=66, hill to 75 near x=150) for x >= 80
const SEA = 62;
function terrain(x, y, z) {
  if (x < 80) {
    if (y <= 50) return "minecraft:stone";
    if (y <= SEA) return "minecraft:water";
    return "minecraft:air";
  }
  const g = x > 140 ? 75 : 66;
  if (y < g) return "minecraft:stone";
  if (y === g) return "minecraft:grass_block";
  if (y === g + 1 && (x + z) % 7 === 0) return "minecraft:short_grass";
  return "minecraft:air";
}
mock.setTerrain(terrain);
await import(pathToFileURL(path.join(tmp, "main.js")));
const { SHIP } = await import(pathToFileURL(path.join(tmp, "ship_data.js")));
const cmds = mock.startup();
assert.deepEqual(Object.keys(cmds).sort(), ["bismarck:berth", "bismarck:build", "bismarck:build_auto", "bismarck:fire", "bismarck:level",
  "bismarck:remove", "bismarck:survey"]);

// 1) build_auto at sea: origin x=-60 (whole footprint over water)
const player = mock.makePlayer({ x: -59.5, y: SEA + 1, z: 10.5 });
let res = cmds["bismarck:build_auto"]({ sourceEntity: player });
assert.equal(res.status, mock.CustomCommandStatus.Success);
await mock.drain();
const nSeg = SHIP.segments.length;
assert.equal(mock.placed.length, 2 * nSeg, "every segment placed twice (second pass over the closed hull)");
assert.deepEqual(mock.placed.map((p) => p.structure.id), [...SHIP.segments, ...SHIP.segments].map((sg) => sg.id));
const pl = mock.placed[0];
assert.deepEqual(pl.location, { x: -60, y: SEA - SHIP.waterTop, z: 10 }, "keel placed waterTop below the sea surface");
mock.placed.forEach((p, i) => assert.equal(p.location.x, -60 + SHIP.segments[i % nSeg].x, "segments placed end to end"));
// lanterns and doors are placed by the script, after the hull
const frag = (f) => ({ ...SHIP.fragilePalette[f[3]] });
for (const f of SHIP.fragile) {
  const k = mock.key(-60 + f[0], pl.location.y + f[1], 10 + f[2]);
  assert.equal(mock.types.get(k), frag(f).name);
  assert.deepEqual(mock.blockStates.get(k), frag(f).states);
}
assert.ok(SHIP.fragile.some((f) => frag(f).name === "minecraft:lantern") && SHIP.fragile.some((f) => frag(f).name === "minecraft:iron_door"));
assert.equal(pl.options.waterlogged, false);
assert.equal(mock.typeAt(-60 - 3, SEA, 10), "minecraft:water", "open water kept around the hull");
assert.equal(mock.typeAt(-60 + 50, SEA + 10, 10 + 5), "minecraft:air", "sky cleared over the footprint");
// post-placement: signs and alarm note blocks at their offsets
for (const s of SHIP.signs) {
  const k = mock.key(-60 + s.x, pl.location.y + s.y, 10 + s.z);
  assert.equal(mock.types.get(k), "minecraft:wall_sign");
  assert.equal(mock.signText.get(k), s.text);
}
for (const nb of SHIP.noteblocks) {
  assert.equal(mock.typeAt(-60 + nb.x, pl.location.y + nb.y, 10 + nb.z), "minecraft:noteblock");
}
for (const p of SHIP.sensors) {
  assert.equal(mock.typeAt(-60 + p[0], pl.location.y + p[1], 10 + p[2]), "minecraft:daylight_detector_inverted");
}
assert.ok(mock.maxFill <= 32768, `every fill <= 32768 blocks (max ${mock.maxFill})`);
assert.equal(mock.tickingAreas.size, 0, "ticking areas cleaned up");

// 2) radar levers: each console runs its own A-scope trace and clears it again
const keel = pl.location.y;
const cellType = (c) => mock.typeAt(-60 + c[0], keel + c[1], 10 + c[2]);
SHIP.radar.forEach((con) => {
  const leverPos = { x: -60 + con.lever[0], y: keel + con.lever[1], z: 10 + con.lever[2] };
  mock.fireLever(leverPos, true);
  assert.equal(mock.intervals.size, 1, `${con.name}: trace running`);
  mock.tickIntervals(3);
  assert.equal(cellType(con.cells[0]), "minecraft:verdant_froglight", "transmit pulse lit");
  mock.fireLever(leverPos, false);
  assert.equal(mock.intervals.size, 0, `${con.name}: trace stopped`);
  assert.ok(con.cells.every((c) => cellType(c) === "minecraft:black_concrete"));
});

// 3) guns: bow target -> forward turrets only; target near the ship refused; level clears above the flatten height
const gunner = mock.makePlayer({ x: 0, y: SEA + 20, z: 28 });
gunner.view = { x: -60 + 251 + 150, y: 70, z: 28 };              // dead ahead, 150 blocks off the bow
let r = cmds["bismarck:fire"]({ sourceEntity: gunner });
assert.equal(r.status, mock.CustomCommandStatus.Success);
await mock.drain();
assert.match(gunner.msgs.at(-1), /Salvo Anton, Bruno ->/, gunner.msgs.at(-1));
cmds["bismarck:fire"]({ sourceEntity: gunner });
await mock.drain();
assert.match(gunner.msgs.at(-1), /diisi ulang/, "cooldown between salvos");
mock.tickIntervals(80);
assert.equal(mock.explosions.length, 4, "4 forward barrels fired");
assert.ok(mock.explosions.every((e) => e.options.breaksBlocks && !e.options.causesFire));
assert.ok(mock.explosions.every((e) => Math.abs(e.location.x - gunner.view.x) <= 5), "impacts around the aim point");
mock.tickIntervals(80);
gunner.view = { x: -60 + 120, y: 70, z: 10 + 36 + 20 };          // 20 blocks off the starboard side
cmds["bismarck:fire"]({ sourceEntity: gunner });
await mock.drain();
assert.match(gunner.msgs.at(-1), /terlalu dekat/);
gunner.view = { x: -60 - 200, y: 70, z: 28 };                     // astern: Caesar + Dora
mock.setTerrain((x, y, z) => (x < -200 && y <= 90 ? "minecraft:stone" : terrain(x, y, z)));   // a hill astern
cmds["bismarck:level"]({ sourceEntity: gunner }, 75);
await mock.drain();
assert.match(gunner.msgs.at(-1), /Salvo Caesar, Dora ->.*Y=75/, gunner.msgs.at(-1));
mock.tickIntervals(80);
assert.equal(mock.typeAt(-260, 80, 28), "minecraft:air", "hill cleared above the flatten height");
assert.equal(mock.typeAt(-260, 75, 28), "minecraft:stone", "flatten height kept");
assert.equal(mock.explosions.length, 4, "level mode makes no explosions");
assert.ok(mock.maxFill <= 32768);

// 3b) turrets: JS rotation matches the generator; central FIRE waits for the barbette FIRE lamp; training
const fixture = JSON.parse(fs.readFileSync(path.join(here, "turret_fixture.json"), "utf8"));
const main = await import(pathToFileURL(path.join(tmp, "main.js")));
const fnv = (cells) => {
  let h = 0x811c9dc5;
  const str = cells.map((c) => c.join(",")).sort().join(";");
  for (const ch of Buffer.from(str)) h = Math.imul(h ^ ch, 0x01000193) >>> 0;
  return [cells.length, h];
};
for (const g of SHIP.guns) for (const hd of g.allowed)
  assert.deepEqual(fnv(main.turretCells(g, hd)), fixture[`${g.name}@${hd}`], `turret ${g.name} at ${hd} deg`);

const anton = SHIP.guns.find((g) => g.name === "Anton");
const at = (p) => ({ x: -60 + p[0], y: keel + p[1], z: 10 + p[2] });
const setLit = (p, on) => { const q = at(p); mock.types.set(mock.key(q.x, q.y, q.z), on ? "minecraft:lit_redstone_lamp" : "minecraft:redstone_lamp"); };
const loadPos = at(anton.control.load);
mock.types.set(mock.key(loadPos.x, loadPos.y, loadPos.z), "minecraft:lever");
mock.blockStates.set(mock.key(loadPos.x, loadPos.y, loadPos.z), { open_bit: true });
const before = mock.explosions.length;
mock.pushButton(at(anton.control.central), gunner);
mock.tickIntervals(70);
assert.match(gunner.msgs.at(-1), /tidak menjawab/, "FIRE lamp never lit: no shot");
const r1 = at(SHIP.fireControl.range[1]);                                     // n = 2 -> 200 blocks
mock.types.set(mock.key(r1.x, r1.y, r1.z), "minecraft:lever");
mock.blockStates.set(mock.key(r1.x, r1.y, r1.z), { open_bit: true });
mock.pushButton(at(anton.control.central), gunner);
mock.tickIntervals(5);
setLit(anton.control.lamp, true);                                             // the signal arrives through the repeaters
mock.tickIntervals(80);
setLit(anton.control.lamp, false);
assert.match(gunner.msgs.at(-1), /Turret Anton TEMBAK: HE, baringan 0°, jarak 200/, gunner.msgs.at(-1));
assert.equal(mock.explosions.length, before + 2, "2 barrels of Anton");
const ex = -60 + anton.x + 0.5 + 21 + 200;
assert.ok(mock.explosions.slice(before).every((e) => Math.abs(e.location.x - ex) <= 5), "impact 200 blocks ahead of the muzzle");
assert.equal(mock.blockStates.get(mock.key(loadPos.x, loadPos.y, loadPos.z)).open_bit, false, "LOAD lever thrown back");
// training: draw Anton at rest in the mock world, turn right twice (0 -> 45 -> 90), then back left
const cellAt = (g, hd) => main.turretCells(g, hd).filter((c) => c[3] !== "air")
  .map((c) => [-60 + g.x + c[0], keel + g.base + c[2], 10 + g.z + c[1], c[3]]);
for (const [x, y, z, n] of cellAt(anton, 0)) mock.types.set(mock.key(x, y, z), "minecraft:" + n);
const turn = (side) => {
  setLit(anton.control[side].lamp, true);
  mock.pushButton(at(anton.control[side].button), gunner);
  mock.tickIntervals(3);
  setLit(anton.control[side].lamp, false);
};
turn("right"); turn("right");
assert.match(gunner.msgs.at(-1), /Anton -> 90/, gunner.msgs.at(-1));
for (const [x, y, z, n] of cellAt(anton, 90)) assert.equal(mock.typeAt(x, y, z), "minecraft:" + n);
const tip0 = cellAt(anton, 0).find((c) => c[0] === -60 + anton.x + 21);
assert.equal(mock.typeAt(tip0[0], tip0[1], tip0[2]), "minecraft:air", "old barrel tip removed");
assert.equal(JSON.parse(mock.dynamic.get("bismarck:ships"))[0].headings.Anton, 90, "heading saved");
const block = at([anton.x + 2, anton.base + 3, anton.z - 19]);                // in the path of a barrel at 270 deg
turn("left");
assert.match(gunner.msgs.at(-1), /Anton -> 45/);
gunner.msgs.length = 0;
mock.types.set(mock.key(block.x, block.y, block.z), "minecraft:stone");
turn("left"); turn("left"); turn("left");
assert.match(gunner.msgs.at(-1), /tidak bisa berputar ke 270° \(terhalang stone\)/, gunner.msgs.join("|"));

// 4) build on land (manual): harbour basin dug, seawall where the ground is lower than the water
mock.placed.length = 0;
const p2 = mock.makePlayer({ x: 100.5, y: 70, z: 40.5 });    // stands at Y=70 -> waterline Y=69 (above the grass at 66)
cmds["bismarck:build"]({ sourceEntity: p2 });
await mock.drain();
assert.equal(mock.placed[0].location.y, 69 - SHIP.waterTop);
assert.equal(mock.typeAt(100 - 7, 67, 45), "minecraft:stone_bricks", "seawall where land (66) is below waterline (69)");
assert.equal(mock.typeAt(100 - 3, 68, 45), "minecraft:water", "basin filled up to the waterline");

// 5) remove the nearest ship
cmds["bismarck:remove"]({ sourceEntity: p2 });
await mock.drain();
assert.equal(mock.typeAt(250, 90, 45), "minecraft:air");
assert.equal(JSON.parse(mock.dynamic.get("bismarck:ships")).length, 1, "registry keeps the sea ship only");

// 6) museum berth: existing basin (brick floor Y=29, water Y=30..40), bow west, nothing dug or cleared, firing locked
mock.setTerrain((x, y, z) => (x >= 900 ? (y <= 29 ? "minecraft:bricks" : y <= 40 ? "minecraft:water" : "minecraft:air") : terrain(x, y, z)));
mock.placed.length = 0;
const curator = mock.makePlayer({ x: 1100.5, y: 49, z: 340.5 });
mock.types.set(mock.key(1200, 60, 370), "minecraft:stone");                   // something left in the berth
cmds["bismarck:berth"]({ sourceEntity: curator }, { x: 1084.2, y: 40, z: 352.7 });
await mock.drain();
assert.match(curator.msgs.at(-1), /Berth tidak kosong/, curator.msgs.at(-1));
assert.equal(mock.placed.length, 0, "nothing placed into an occupied berth");
mock.types.delete(mock.key(1200, 60, 370));
cmds["bismarck:berth"]({ sourceEntity: curator }, { x: 1084.2, y: 40, z: 352.7 });
await mock.drain();
assert.match(curator.msgs.at(-1), /haluan ke .*barat/, curator.msgs.at(-1));
const LX = SHIP.size[0], LZ = SHIP.size[2], mk = 40 - SHIP.waterTop;
assert.equal(mock.placed.length, 2 * nSeg);
mock.placed.forEach((p, i) => {
  const sg = SHIP.segments[i % nSeg];
  assert.deepEqual(p.location, { x: 1084 + LX - sg.x - sg.size[0], y: mk, z: 352 }, "segments mirrored end to end");
  assert.equal(p.options.rotation, "Rotate180");
});
const Wm = (p) => ({ x: 1084 + LX - 1 - p[0], y: mk + p[1], z: 352 + LZ - 1 - p[2] });
for (const sg of SHIP.signs) {
  const q = Wm([sg.x, sg.y, sg.z]), k = mock.key(q.x, q.y, q.z);
  assert.equal(mock.signText.get(k), sg.text);
  assert.equal(mock.blockStates.get(k).facing_direction, [0, 1, 3, 2, 5, 4][sg.facing], "sign turned with the ship");
}
const door = SHIP.fragile.find((f) => frag(f).states["minecraft:cardinal_direction"] === "east");
const dq = Wm(door);
assert.equal(mock.blockStates.get(mock.key(dq.x, dq.y, dq.z))["minecraft:cardinal_direction"], "west", "door turned with the ship");
assert.equal(mock.typeAt(1084 + 100, 29, 360), "minecraft:bricks", "basin floor untouched");
assert.equal(mock.typeAt(1084 - 3, 40, 360), "minecraft:water", "basin around the berth untouched");
const museum = JSON.parse(mock.dynamic.get("bismarck:ships")).find((x) => x.museum);
assert.equal(main.bearing(museum, { x: 500, z: 352 + 18 }), 0, "dead west is dead ahead");
assert.equal(main.bearing(museum, { x: 1084 + LX / 2, z: 0 }), 90, "north is starboard");
const con = SHIP.radar[0], lv = Wm(con.lever);
mock.fireLever(lv, true);
mock.tickIntervals(3);
const c0 = Wm(con.cells[0]);
assert.equal(mock.typeAt(c0.x, c0.y, c0.z), "minecraft:verdant_froglight", "radar works on the mirrored ship");
mock.fireLever(lv, false);
const visitor = mock.makePlayer({ x: 1200, y: 60, z: 340 });
visitor.view = { x: 600, y: 41, z: 370 };
cmds["bismarck:fire"]({ sourceEntity: visitor });
await mock.drain();
assert.match(visitor.msgs.at(-1), /kapal museum/);
const nExp = mock.explosions.length;
const ml = Wm(anton.control.lamp);
mock.types.set(mock.key(ml.x, ml.y, ml.z), "minecraft:lit_redstone_lamp");
mock.pushButton(Wm(anton.control.central), visitor);
mock.tickIntervals(3);
assert.match(visitor.msgs.at(-1), /Turret Anton: kapal museum/);
assert.equal(mock.explosions.length, nExp, "museum ship never fires");
const cellW = (g, hd) => main.turretCells(g, hd).filter((c) => c[3] !== "air").map((c) => [Wm([g.x + c[0], g.base + c[2], g.z + c[1]]), c[3]]);
for (const [q, n] of cellW(anton, 0)) mock.types.set(mock.key(q.x, q.y, q.z), "minecraft:" + n);
const rl = Wm(anton.control.right.lamp);
mock.types.set(mock.key(rl.x, rl.y, rl.z), "minecraft:lit_redstone_lamp");
mock.pushButton(Wm(anton.control.right.button), visitor);
mock.tickIntervals(3);
assert.match(visitor.msgs.at(-1), /Anton -> 45/, visitor.msgs.at(-1));
for (const [q, n] of cellW(anton, 45)) assert.equal(mock.typeAt(q.x, q.y, q.z), "minecraft:" + n, "trained on the mirrored ship");

fs.rmSync(tmp, { recursive: true, force: true });
console.log("selftest: all assertions passed");
