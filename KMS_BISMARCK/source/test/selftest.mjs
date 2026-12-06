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
assert.deepEqual(Object.keys(cmds).sort(), ["bismarck:build", "bismarck:build_auto", "bismarck:fire", "bismarck:level",
  "bismarck:remove", "bismarck:survey"]);

// 1) build_auto at sea: origin x=-60 (whole footprint over water)
const player = mock.makePlayer({ x: -59.5, y: SEA + 1, z: 10.5 });
let res = cmds["bismarck:build_auto"]({ sourceEntity: player });
assert.equal(res.status, mock.CustomCommandStatus.Success);
await mock.drain();
assert.equal(mock.placed.length, SHIP.segments.length, "one placement per structure segment");
assert.deepEqual(mock.placed.map((p) => p.structure.id), SHIP.segments.map((sg) => sg.id));
const pl = mock.placed[0];
assert.deepEqual(pl.location, { x: -60, y: SEA - SHIP.waterTop, z: 10 }, "keel placed waterTop below the sea surface");
mock.placed.forEach((p, i) => assert.equal(p.location.x, -60 + SHIP.segments[i].x, "segments placed end to end"));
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

// 3b) turret fire control: button only fires while the AND-gate lamp is lit; range from binary levers; LOAD reset
const anton = SHIP.guns.find((g) => g.name === "Anton");
const at = (p) => ({ x: -60 + p[0], y: keel + p[1], z: 10 + p[2] });
const loadPos = at(anton.control.load);
mock.types.set(mock.key(loadPos.x, loadPos.y, loadPos.z), "minecraft:lever");
mock.blockStates.set(mock.key(loadPos.x, loadPos.y, loadPos.z), { open_bit: true });
const before = mock.explosions.length;
mock.pushButton(at(anton.control.button), gunner);
mock.tickIntervals(5);
assert.match(gunner.msgs.at(-1), /belum siap/, "lamp unlit (gate not satisfied): no shot");
const lamp = at(anton.control.lamp);
mock.types.set(mock.key(lamp.x, lamp.y, lamp.z), "minecraft:lit_redstone_lamp");     // what the AND gate would do
const r1 = at(anton.control.range[1]);                                                   // n = 2 -> 200 blocks
mock.types.set(mock.key(r1.x, r1.y, r1.z), "minecraft:lever");
mock.blockStates.set(mock.key(r1.x, r1.y, r1.z), { open_bit: true });
mock.pushButton(at(anton.control.button), gunner);
mock.tickIntervals(80);
assert.match(gunner.msgs.at(-1), /Turret Anton TEMBAK: HE, jarak 200/, gunner.msgs.at(-1));
assert.equal(mock.explosions.length, before + 2, "2 barrels of Anton");
const ex = -60 + anton.muzzles[0][0] + 200;
assert.ok(mock.explosions.slice(before).every((e) => Math.abs(e.location.x - ex) <= 5), "impact 200 blocks ahead of the muzzle");
assert.equal(mock.blockStates.get(mock.key(loadPos.x, loadPos.y, loadPos.z)).open_bit, false, "LOAD lever thrown back");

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

fs.rmSync(tmp, { recursive: true, force: true });
console.log("selftest: all assertions passed");
