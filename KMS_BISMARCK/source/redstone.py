"""Redstone toolkit for the ship generator: block constructors with verified Bedrock 1.26.60 states,
a wire layer (dust lines with staircases and repeaters) and a small steady-state simulator used to
check every circuit in the finished grid before export.

Verified state semantics (PrismarineJS minecraft-data 1.21.60 blocksJ2B + Microsoft block-state docs):
  * repeater  minecraft:cardinal_direction = the INPUT side ("direction from the output side to the input side");
    the repeater outputs toward the opposite side.
  * piston / sticky_piston facing_direction: Java facing=north (pushes north) -> 3, south -> 2, west -> 5,
    east -> 4, up -> 1, down -> 0 (horizontal values are mirrored compared with ladders/buttons).
  * redstone_torch torch_facing_direction "top" = standing on the block below (only standing torches are used).
The simulator follows the common Java/Bedrock rules for the parts used here: levers, buttons (held), dust
(with step-up/step-down and cut-off by opaque blocks), repeaters, standing torches, lamps, note blocks,
pistons and doors. It does not model timing, quasi-connectivity or update order; circuits are built so they
do not depend on those.
"""

N, S, W, E = "N", "S", "W", "E"
DVEC = {N: (0, -1), S: (0, 1), W: (-1, 0), E: (1, 0)}
OPP = {N: S, S: N, W: E, E: W}
CARD = {N: "north", S: "south", W: "west", E: "east"}
PISTON_FACE = {N: 3, S: 2, W: 5, E: 4, "up": 1, "down": 0}
H4 = (N, S, W, E)


def B(name, **st):
    return ("minecraft:" + name, tuple(sorted(st.items())))


def repeater(out_dir, delay=0):
    """Repeater that outputs toward out_dir (input on the opposite side)."""
    return B("unpowered_repeater", repeater_delay=delay, **{"minecraft:cardinal_direction": CARD[OPP[out_dir]]})


def sticky_piston(push):
    return B("sticky_piston", facing_direction=PISTON_FACE[push])


def torch_standing():
    return B("redstone_torch", torch_facing_direction="top")


WIRE = B("redstone_wire")
TRAY = B("smooth_stone")          # cable tray / support block under dust (solid, conductive)


def name_of(b):
    return b[0][10:] if b else "air"


def state(b, key):
    for k, v in b[1]:
        if k == key:
            return v
    return None


# blocks that are not full opaque conductive cubes for redstone purposes
NON_CONDUCTIVE = ("air", "glass", "pane", "bars", "slab", "stairs", "ladder", "lever", "button", "sign", "door",
                  "trapdoor", "_wall", "fence", "redstone_wire", "repeater", "torch", "piston", "chain", "lantern",
                  "carpet", "water", "grindstone", "campfire", "bell", "noteblock_placeholder", "cartography",
                  "froglight_placeholder", "rail", "banner", "flower", "pot")


def opaque(b):
    if b is None:
        return False
    n = name_of(b)
    if n == "air":
        return False
    return not any(k in n for k in NON_CONDUCTIVE)


# ----------------------------------------------------------------------------- wire layer
class WireError(Exception):
    pass


def path_from(points):
    """Expand waypoints into a contiguous cell path. Between two waypoints the path moves along X first,
    then Z; height changes are spread one block per horizontal step (dust staircase) starting immediately."""
    cells = [tuple(points[0])]
    for (tx, ty, tz) in points[1:]:
        x, y, z = cells[-1]
        while (x, z) != (tx, tz):
            if x != tx:
                x += 1 if tx > x else -1
            else:
                z += 1 if tz > z else -1
            if y != ty:
                y += 1 if ty > y else -1
            cells.append((x, y, z))
        if y != ty:
            raise WireError(f"waypoint {(tx, ty, tz)} needs more horizontal run to change height from {y}")
    return cells


def lay_wire(G, cells, support=TRAY, max_run=14, clear=True):
    """Place dust along a contiguous path, a support block under every dust, and repeaters on straight
    level runs so that no dust is more than max_run blocks from its source/repeater. Returns placed cells."""
    run = 0
    placed = []
    for i, (x, y, z) in enumerate(cells):
        prev = cells[i - 1] if i else None
        nxt = cells[i + 1] if i + 1 < len(cells) else None
        straight = prev and nxt and prev[1] == y == nxt[1] and \
            (x - prev[0], z - prev[2]) == (nxt[0] - x, nxt[2] - z)
        if run >= max_run and straight:
            d = {(1, 0): E, (-1, 0): W, (0, 1): S, (0, -1): N}[(nxt[0] - x, nxt[2] - z)]
            G.set(x, y, z, repeater(d))
            run = 0
        else:
            if run >= max_run + 1:
                raise WireError(f"no straight level cell for a repeater near {(x, y, z)}")
            G.set(x, y, z, WIRE)
            run += 1
        below = G.get(x, y - 1, z)
        if not opaque(below):
            G.set(x, y - 1, z, support)
        if clear and prev and prev[1] != y:
            # staircase: the block diagonally above the lower dust must not be opaque
            hi, lo = (prev, (x, y, z)) if prev[1] > y else ((x, y, z), prev)
            cx, cz = lo[0], lo[2]
            if opaque(G.get(cx, lo[1] + 1, cz)):
                G.set(cx, lo[1] + 1, cz, B("air"))
        placed.append((x, y, z))
    return placed


# ----------------------------------------------------------------------------- simulator
class Sim:
    """Steady-state redstone evaluation over a block dict {(x,y,z): block}."""

    def __init__(self, blocks, extra=None):
        self.g = dict(blocks)
        for k, v in (extra or {}).items():
            self.g[k] = v
        self.on_inputs = set()

    def get(self, p):
        return self.g.get(p)

    def n(self, p):
        return name_of(self.g.get(p))

    def is_dust(self, p):
        return self.n(p) == "redstone_wire"

    def run(self, on_inputs):
        """on_inputs: set of lever/button positions that are ON. Returns (dust_levels, powered_components)."""
        g = self.g
        self.on_inputs = set(on_inputs)
        torches = {p for p, b in g.items() if name_of(b) in ("redstone_torch", "unlit_redstone_torch")}
        reps = {p: OPP[{v: k for k, v in CARD.items()}[state(b, "minecraft:cardinal_direction")]]
                for p, b in g.items() if name_of(b) in ("unpowered_repeater", "powered_repeater")}
        torch_on = {p: True for p in torches}
        rep_on = {p: False for p in reps}
        for _ in range(400):
            strong = set()
            for p in self.on_inputs:
                strong.add(self.attached(p))
            for p, on in torch_on.items():
                if on:
                    strong.add((p[0], p[1] + 1, p[2]))
            for p, d in reps.items():
                if rep_on[p]:
                    q = self.step(p, d)
                    if opaque(g.get(q)):
                        strong.add(q)
            strong = {q for q in strong if opaque(g.get(q))}
            # dust
            level = {}
            frontier = []

            def seed(q, v):
                if self.is_dust(q) and level.get(q, 0) < v:
                    level[q] = v
                    frontier.append(q)

            for p in self.on_inputs:
                for d in H4:
                    seed(self.step(p, d), 15)
                seed((p[0], p[1] - 1, p[2]), 15)
            for p, on in torch_on.items():
                if on:
                    for d in H4:
                        seed(self.step(p, d), 15)
            for p, d in reps.items():
                if rep_on[p]:
                    seed(self.step(p, d), 15)
            for q in strong:
                for d in H4:
                    seed(self.step(q, d), 15)
                seed((q[0], q[1] + 1, q[2]), 15)
            while frontier:
                frontier.sort(key=lambda q: -level[q])
                q = frontier.pop(0)
                for r in self.dust_links(q):
                    if level.get(r, 0) < level[q] - 1:
                        level[r] = level[q] - 1
                        frontier.append(r)
            weak = set()
            for q, v in level.items():
                if v <= 0:
                    continue
                below = (q[0], q[1] - 1, q[2])
                if opaque(g.get(below)):
                    weak.add(below)
                for d in self.points(q):
                    r = self.step(q, d)
                    if opaque(g.get(r)) or self.n(r) in ("noteblock", "piston", "sticky_piston", "iron_door"):
                        weak.add(r)
            powered_block = strong | weak
            # update torches and repeaters
            changed = False
            for p in torches:
                sup = (p[0], p[1] - 1, p[2])
                new = sup not in powered_block
                if new != torch_on[p]:
                    torch_on[p] = new
                    changed = True
            for p, d in reps.items():
                back = self.step(p, OPP[d])
                bn = self.n(back)
                new = level.get(back, 0) > 0 or back in powered_block or back in self.on_inputs or \
                    (bn.startswith("redstone_torch") and torch_on.get(back, False)) or \
                    (back in reps and reps[back] == d and rep_on[back])
                if new != rep_on[p]:
                    rep_on[p] = new
                    changed = True
            if not changed:
                break
        else:
            raise RuntimeError("redstone simulation did not settle (oscillation?)")
        self.level, self.strong, self.weak, self.torch_on, self.rep_on = level, strong, weak, torch_on, rep_on
        return level

    def step(self, p, d):
        dx, dz = DVEC[d]
        return (p[0] + dx, p[1], p[2] + dz)

    def attached(self, p):
        b = self.g.get(p)
        n = name_of(b)
        if n == "lever":
            ld = state(b, "lever_direction")
            if ld.startswith("up"):
                return (p[0], p[1] - 1, p[2])
            if ld.startswith("down"):
                return (p[0], p[1] + 1, p[2])
            facing = {"north": N, "south": S, "west": W, "east": E}[ld]
            return self.step(p, OPP[facing])
        if n.endswith("pressure_plate"):
            return (p[0], p[1] - 1, p[2])          # a pressed plate strongly powers the block under it
        if n.endswith("button"):
            fd = state(b, "facing_direction")
            return {0: (p[0], p[1] + 1, p[2]), 1: (p[0], p[1] - 1, p[2]), 2: self.step(p, S), 3: self.step(p, N),
                    4: self.step(p, E), 5: self.step(p, W)}[fd]
        return p

    def dust_links(self, q):
        """Dust cells that dust at q exchanges signal with."""
        out = []
        x, y, z = q
        for d in H4:
            r = self.step(q, d)
            if self.is_dust(r):
                out.append(r)
                continue
            up = (r[0], y + 1, r[2])
            if self.is_dust(up) and not opaque(self.g.get((x, y + 1, z))):
                out.append(up)
            down = (r[0], y - 1, r[2])
            if self.is_dust(down) and not opaque(self.g.get(r)):
                out.append(down)
        return out

    def dust_conn_dirs(self, q):
        dirs = set()
        x, y, z = q
        for d in H4:
            r = self.step(q, d)
            n = self.n(r)
            if n == "redstone_wire" or n == "lever" or n.endswith("button") or n.startswith("redstone_torch") \
                    or n == "redstone_block":
                dirs.add(d)
            elif n in ("unpowered_repeater", "powered_repeater"):
                rd = {v: k for k, v in CARD.items()}[state(self.g[r], "minecraft:cardinal_direction")]
                if rd in (d, OPP[d]):
                    dirs.add(d)
            elif self.is_dust((r[0], y + 1, r[2])) and not opaque(self.g.get((x, y + 1, z))):
                dirs.add(d)
            elif self.is_dust((r[0], y - 1, r[2])) and not opaque(self.g.get(r)):
                dirs.add(d)
        return dirs

    def points(self, q):
        c = self.dust_conn_dirs(q)
        if not c:
            return set()      # isolated dot: not relied upon (differs between editions)
        if len(c) == 1:
            (d,) = c
            return {d, OPP[d]}
        return c

    def component_powered(self, p):
        """Lamp / note block / piston / door at p is activated."""
        level, strong, weak = self.level, self.strong, self.weak
        if p in strong or p in weak:
            return True
        for d in list(H4) + ["up", "down"]:
            if d == "up":
                r = (p[0], p[1] + 1, p[2])
            elif d == "down":
                r = (p[0], p[1] - 1, p[2])
            else:
                r = self.step(p, d)
            if r in strong or r in weak:
                return True
            if r in self.on_inputs:
                return True
            n = self.n(r)
            if n.startswith("redstone_torch") and self.torch_on.get(r) and d != "up":
                return True
            if n in ("unpowered_repeater", "powered_repeater") and self.rep_on.get(r):
                rd = OPP[{v: k for k, v in CARD.items()}[state(self.g[r], "minecraft:cardinal_direction")]]
                if self.step(r, rd) == p:
                    return True
            if n == "redstone_wire" and level.get(r, 0) > 0:
                if d == "up":                       # dust on top of the component
                    return True
                if d in H4 and OPP[d] in self.points(r):
                    return True
        return False


def selftest():
    """Unit checks of the simulator on tiny circuits (run by build.py)."""
    def grid(cells):
        return {k: v for k, v in cells.items()}

    lever_e = B("lever", lever_direction="east", open_bit=0)   # on the east face of the block to its west
    stone = B("stone")
    lamp = B("redstone_lamp")
    # lever -> 3 dust -> lamp at the end
    g = {(0, 0, 0): stone, (1, 0, 0): lever_e}
    for x in range(2, 5):
        g[(x, 0, 0)] = WIRE
        g[(x, -1, 0)] = stone
    g[(5, 0, 0)] = lamp
    s = Sim(g)
    s.run({(1, 0, 0)})
    assert s.component_powered((5, 0, 0)), "line end powers lamp"
    s.run(set())
    assert not s.component_powered((5, 0, 0)), "lamp off when lever off"
    # repeater keeps 30 blocks alive, staircase down 3
    g = {(0, 0, 0): stone, (1, 0, 0): lever_e}
    cells = path_from([(2, 0, 0), (20, 0, 0), (23, -3, 0), (40, -3, 0)])

    class _G:
        def __init__(self, d):
            self.d = d

        def set(self, x, y, z, b):
            self.d[(x, y, z)] = b

        def get(self, x, y, z):
            return self.d.get((x, y, z))

    gg = _G(g)
    lay_wire(gg, cells)
    g[(41, -3, 0)] = lamp
    s = Sim(g)
    s.run({(1, 0, 0)})
    assert s.component_powered((41, -3, 0)), "repeated staircase line reaches the lamp"
    s.run(set())
    assert not s.component_powered((41, -3, 0))
    # NOT gate: dust into block, torch on top of block, lamp above torch
    g = {(0, 0, 0): stone, (1, 0, 0): lever_e, (2, -1, 0): stone, (2, 0, 0): WIRE, (3, 0, 0): stone,
         (3, 1, 0): torch_standing(), (3, 2, 0): lamp}
    s = Sim(g)
    s.run(set())
    assert s.component_powered((3, 2, 0)), "torch lights lamp above when input off"
    s.run({(1, 0, 0)})
    assert not s.component_powered((3, 2, 0)), "torch off when its block is powered"
    # AND gate: two inverted inputs on a dust bar into a block, output torch on top of that block
    blk = B("stone")
    lev = B("lever", lever_direction="west", open_bit=0)    # support block to its east
    g = {(0, 0, z): blk for z in range(5)}
    g.update({(-1, 0, 0): lev, (-1, 0, 4): lev, (0, 1, 0): torch_standing(), (0, 1, 4): torch_standing(),
              (0, 1, 1): WIRE, (0, 1, 3): WIRE, (0, 1, 2): blk, (0, 2, 2): torch_standing(), (-1, 2, 2): lamp})
    s = Sim(g)
    for on, want in ((set(), False), ({(-1, 0, 0)}, False), ({(-1, 0, 4)}, False), ({(-1, 0, 0), (-1, 0, 4)}, True)):
        s.run(on)
        assert s.component_powered((-1, 2, 2)) == want, f"AND gate with {on}"
    return True


if __name__ == "__main__":
    selftest()
    print("redstone selftest ok")
