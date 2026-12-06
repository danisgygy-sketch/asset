// Minimal in-memory stand-in for the parts of @minecraft/server that main.js uses.
export const CommandPermissionLevel = { Any: 0, GameDirectors: 1, Admin: 2, Host: 3, Owner: 4 };
export const CustomCommandStatus = { Success: 0, Failure: 1 };
export const CustomCommandParamType = { Boolean: 0, Integer: 1, Float: 2, String: 3, Location: 6, Enum: 7 };
export const StructureRotation = { None: "None", Rotate90: "Rotate90", Rotate180: "Rotate180", Rotate270: "Rotate270" };

let terrain = () => "minecraft:air";
export const types = new Map();
export const signText = new Map();
export const dynamic = new Map();
export const placed = [];
export const tickingAreas = new Map();
export const intervals = new Map();
export let maxFill = 0;
export const explosions = [];
export const particles = [];
let tick = 0;
const timeouts = [];
const pending = [];
const startupSubs = [];
const scriptEventSubs = [];
const leverSubs = [];
const buttonSubs = [];

export const key = (x, y, z) => `${x},${y},${z}`;
export const setTerrain = (fn) => { terrain = fn; };
export const typeAt = (x, y, z) => types.get(key(x, y, z)) ?? terrain(x, y, z);

export class BlockVolume {
  constructor(from, to) { this.from = from; this.to = to; }
}
export const blockStates = new Map();
const perm = (type, states = {}) => ({
  type, states,
  getState: (k) => states[k],
  withState: (k, v) => perm(type, { ...states, [k]: v })
});
export const BlockPermutation = { resolve: perm };

class Block {
  constructor(dim, x, y, z) { this.dimension = dim; this.location = { x, y, z }; }
  get typeId() { const l = this.location; return typeAt(l.x, l.y, l.z); }
  get isAir() { return this.typeId === "minecraft:air"; }
  get isLiquid() { return this.typeId.includes("water") || this.typeId.includes("lava"); }
  setType(t) { const l = this.location; types.set(key(l.x, l.y, l.z), t); blockStates.delete(key(l.x, l.y, l.z)); }
  setPermutation(p) { this.setType(p.type); const l = this.location; blockStates.set(key(l.x, l.y, l.z), p.states); }
  get permutation() { const l = this.location; return perm(this.typeId, blockStates.get(key(l.x, l.y, l.z)) ?? {}); }
  getComponent(id) {
    if (id !== "minecraft:sign" || this.typeId !== "minecraft:wall_sign") return undefined;
    const l = this.location;
    return { setText: (t) => signText.set(key(l.x, l.y, l.z), t), setWaxed: () => {} };
  }
}

const dimension = {
  id: "minecraft:overworld",
  heightRange: { min: -64, max: 320 },
  getBlock(l) {
    if (l.y < -64 || l.y >= 320) return undefined;
    return new Block(this, l.x, l.y, l.z);
  },
  getTopmostBlock({ x, z }) {
    for (let y = 319; y >= -64; y--) if (typeAt(x, y, z) !== "minecraft:air") return new Block(this, x, y, z);
    return undefined;
  },
  createExplosion(location, radius, options) { explosions.push({ location, radius, options }); return true; },
  spawnParticle(id, location) { particles.push({ id, location }); },
  playSound() {},
  getEntities: () => [],
  containsBlock(vol, filter) {
    const { from: a, to: b } = vol;
    for (let x = a.x; x <= b.x; x++)
      for (let y = a.y; y <= b.y; y++)
        for (let z = a.z; z <= b.z; z++) if (!filter.excludeTypes.includes(typeAt(x, y, z))) return true;
    return false;
  },
  fillBlocks(vol, block) {
    const { from: a, to: b } = vol;
    const n = (b.x - a.x + 1) * (b.y - a.y + 1) * (b.z - a.z + 1);
    if (n > 32768) throw new Error(`fill volume ${n} > 32768`);
    maxFill = Math.max(maxFill, n);
    for (let x = a.x; x <= b.x; x++)
      for (let y = a.y; y <= b.y; y++)
        for (let z = a.z; z <= b.z; z++) types.set(key(x, y, z), block);
  }
};

export const world = {
  getDimension: () => dimension,
  getDynamicProperty: (k) => dynamic.get(k),
  setDynamicProperty: (k, v) => dynamic.set(k, v),
  tickingAreaManager: {
    async createTickingArea(id, o) {
      const cx = Math.floor(o.to.x / 16) - Math.floor(o.from.x / 16) + 1;
      const cz = Math.floor(o.to.z / 16) - Math.floor(o.from.z / 16) + 1;
      if (cx * cz > 100) throw new Error(`ticking area too large: ${cx}x${cz} chunks`);
      tickingAreas.set(id, o);
    },
    hasTickingArea: (id) => tickingAreas.has(id),
    removeTickingArea: (id) => tickingAreas.delete(id),
    removeAllTickingAreas: () => tickingAreas.clear()
  },
  structureManager: {
    get: (id) => (/^bismarck:kms_bismarck_\d+$/.test(id) ? { id } : undefined),
    place(structure, dim, location, options) {
      if (tickingAreas.size === 0) throw new Error("placing structure with no loaded area");
      placed.push({ structure, location, options });
    }
  },
  afterEvents: {
    leverAction: { subscribe: (f) => leverSubs.push(f) },
    buttonPush: { subscribe: (f) => buttonSubs.push(f) },
    worldLoad: { subscribe: () => {} }
  }
};

export const system = {
  beforeEvents: { startup: { subscribe: (f) => startupSubs.push(f) } },
  afterEvents: { scriptEventReceive: { subscribe: (f) => scriptEventSubs.push(f) } },
  run: (f) => { pending.push(Promise.resolve().then(f)); },
  waitTicks: () => Promise.resolve(),
  runInterval(f) { const id = intervals.size + 1 + Math.random(); intervals.set(id, f); return id; },
  runTimeout(f, delay = 0) { timeouts.push({ at: tick + delay, f }); return Math.random(); },
  get currentTick() { return tick; },
  clearRun: (id) => intervals.delete(id)
};

export function startup() {
  const cmds = {};
  for (const f of startupSubs) f({ customCommandRegistry: { registerCommand: (def, cb) => { cmds[def.name] = cb; },
    registerEnum: () => {} } });
  return cmds;
}

export async function drain() {
  for (let i = 0; i < 50; i++) {
    await Promise.all(pending.splice(0));
    await new Promise((r) => setTimeout(r, 5));
    if (pending.length === 0) return;
  }
}

export function makePlayer(location) {
  const msgs = [];
  return {
    typeId: "minecraft:player", isValid: true, location, dimension, msgs,
    sendMessage: (m) => msgs.push(m),
    view: null,      // block location the player looks at
    getBlockFromViewDirection() { return this.view ? { block: new Block(dimension, this.view.x, this.view.y, this.view.z) } : undefined; },
    teleport(l) { this.location = l; },
    onScreenDisplay: { setActionBar: () => {} }
  };
}

export function fireLever(location, isPowered) {
  for (const f of leverSubs) f({ block: new Block(dimension, location.x, location.y, location.z), dimension, isPowered });
}

export function pushButton(location, source) {
  for (const f of buttonSubs) f({ block: new Block(dimension, location.x, location.y, location.z), dimension, source });
}

export function tickIntervals(n) {
  for (let i = 0; i < n; i++) {
    tick++;
    for (const t of timeouts.splice(0)) if (t.at <= tick) t.f(); else timeouts.push(t);
    for (const f of [...intervals.values()]) f();
  }
}
