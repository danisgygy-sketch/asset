"""Redstone systems of the 1:1 Bismarck. Every circuit is checked with redstone.Sim by verify():
with every input off only the 'idle' outputs are lit, and each test case of a circuit lights exactly its expected
outputs while every other circuit stays in its idle state.

Non-combat:
 1. Engine telegraph (3 shafts): levers in the Kommandozentrale -> AHEAD lamps in the turbine rooms; a torch (NOT gate)
    on each AHEAD lamp lights the STOP lamp beside it while the order is off.
 2. Automatic deck lighting: inverted daylight sensors on the deckhouse roof edges light lamps at night.
 3. Navigation lights: lever OR daylight sensor (automatic at night). Masthead lights: daylight sensor.
 4. Searchlights: one lever on each base.
 5. Hangar doors: one lever beside every iron hangar door.
 6. Watertight doors: pressure plates either side open the iron doors automatically.
Main battery fire control (in each turret): LOAD lever AND FIRE button (torch AND gate) -> FIRE lamp + bell.
The script fires the turret only while that lamp is lit (see main.js); range levers and mode lever are read by the script.
Radar displays are driven by the script."""
import redstone as rs
from redstone import B, N, S, W, E, DVEC


def build(g):
    G, CIRCUITS, CONTROLS = g.G, g.CIRCUITS, g.CONTROLS

    def circuit(name, inputs, outputs, cases=None, idle=()):
        """cases: [(inputs on, outputs lit)] - default: all inputs on lights all outputs."""
        cases = cases or [(inputs, outputs)]
        CIRCUITS.append({"name": name, "inputs": [list(p) for p in inputs], "outputs": [list(p) for p in outputs],
                         "idle": [list(p) for p in idle],
                         "cases": [[[list(p) for p in i], [list(p) for p in o]] for i, o in cases]})

    def sensor(p):
        g.DAYLIGHT.append(tuple(p))
        G.set(*p, B("daylight_detector_inverted", redstone_signal=0))

    # ---- 1. engine telegraph with STOP indication
    xk = 147                                       # console in the Kommandozentrale, floor Y5
    lines = [  # (name, console z, (lamp x, z), turn z on the Zwischendeck, drop x)
        ("TELEGRAF POROS KIRI", 15, (109, 12), 12, 113),
        ("TELEGRAF POROS TENGAH", 17, (89, 17), 17, 93),
        ("TELEGRAF POROS KANAN", 19, (109, 23), 23, 113),
    ]
    for name, zc, (lx, lz), zt, xd in lines:
        G.set(xk, 6, zc, g.lever_floor("east_west"))
        pts = [(xk - 1, 6, zc), (xk - 4, 9, zc), (xd, 9, zc), (xd, 9, zt), (lx + 4, 9, zt), (lx + 1, 6, zt)]
        rs.lay_wire(G, rs.path_from(pts))
        ahead, stop = (lx, 6, lz), (lx - 1, 7, lz)
        G.set(*ahead, g.LAMP)
        G.set(lx, 7, lz, rs.torch_standing())      # NOT gate: off while the AHEAD lamp is powered
        G.set(*stop, g.LAMP)
        g.sign(xk + 2, 7, zc, E, f"{name}\nTuas ON = MAJU\nOFF = STOP")
        circuit(name, [(xk, 6, zc)], [ahead, stop], cases=[([(xk, 6, zc)], [ahead])], idle=[stop])

    # ---- 2. automatic deck lighting on the deckhouse roof edges
    for h in g.HOUSES:
        if h["floor"] != 14:
            continue
        for x in range(h["x0"] + 3, h["x1"] - 2, 8):
            for side in (-1, 1):
                z = g.zk(h["kmax"](x), side)
                y = h["roof"]
                if G.get(x, y, z) != g.SUP or G.get(x, y + 1, z) not in (None, g.AIR, g.BARS):
                    continue
                if any(G.get(x + dx, y + dy, z + dz) not in (None, g.AIR, g.SUP, g.BARS, g.FLOOR)
                       for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0), (0, 2, 0))):
                    continue
                G.set(x, y, z, g.LAMP)
                sensor((x, y + 1, z))
                circuit(f"LAMPU GELADAK OTOMATIS {x},{z}", [(x, y + 1, z)], [(x, y, z)])

    # ---- 3. navigation lights (lever OR automatic) and masthead lights (automatic)
    for side, label in ((-1, "MERAH (KIRI)"), (1, "HIJAU (KANAN)")):
        zb, zl = g.zk(9, side), g.zk(8, side)
        G.set(148, 30, zb, g.DARK)
        G.set(148, 31, zb, g.LAMP)
        G.set(148, 30, zl, g.lever_wall(S if side > 0 else N))
        sensor((148, 32, zb))
        circuit("LAMPU NAVIGASI " + label, [(148, 30, zl), (148, 32, zb)], [(148, 31, zb)],
                cases=[([(148, 30, zl)], [(148, 31, zb)]), ([(148, 32, zb)], [(148, 31, zb)])])
    for x, ytop in ((105, 58), (136, 53)):
        G.set(x, ytop, 17, g.LAMP)
        sensor((x, ytop + 1, 17))
        circuit(f"LAMPU TIANG {x}", [(x, ytop + 1, 17)], [(x, ytop, 17)])

    # ---- 4. searchlights (lamp on a dark base block; the lever sits on the base)
    for x, y, z, facing in g.SEARCHLIGHTS:
        dx, dz = DVEC[facing]
        lx, lz = x - dx, z - dz
        G.set(lx, y, lz, g.lever_wall(facing))
        circuit(f"LAMPU SOROT {x},{y},{z}", [(lx, y, lz)], [(x, y + 1, z)])

    # ---- 5. hangar doors: a lever on the inner face of the wall block beside each door
    for x_wall, inside, pairs in g.HANGAR_DOORS:
        for z_door, z_wall in pairs:
            lx = x_wall + inside
            G.set(lx, 18, z_wall, g.lever_wall(W if inside > 0 else E))
            circuit(f"PINTU HANGAR {x_wall},{z_door}", [(lx, 18, z_wall)], [(x_wall, 18, z_door)])

    # ---- 6. watertight doors with pressure plates
    def near_wire(q):
        return any(rs.name_of(G.get(q[0] + dx, q[1] + dy, q[2] + dz)) in ("redstone_wire", "unpowered_repeater")
                   for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0), (0, 1, 0)))

    for d, plates in g.PLATE_DOORS:
        for q in [q for q in plates if near_wire(q)]:     # a plate beside a cable would trigger it: buttons only
            G.set(*q, g.AIR)
            plates.remove(q)
        if plates:
            circuit(f"PINTU KEDAP AIR {d}", plates, [d], cases=[([q], [d]) for q in plates])

    # ---- main battery fire control inside each turret
    def turret_panel(gun):
        s, xr, base = gun["dir"], gun["x"], gun["y"] - 3
        h = base + 1
        xp, xu = xr - 4 * s, xr - 5 * s          # gate column / operator side
        toward = E if s > 0 else W               # from the operator toward the gate
        for z in range(15, 20):
            G.set(xp, h, z, g.DARK)
        G.set(xp, h + 1, 15, rs.torch_standing())
        G.set(xp, h + 1, 19, rs.torch_standing())
        G.set(xp, h + 1, 16, rs.WIRE)
        G.set(xp, h + 1, 18, rs.WIRE)
        G.set(xp, h + 1, 17, g.DARK)
        G.set(xp, h + 2, 17, rs.torch_standing())
        load, fire_btn = (xu, h, 15), (xu, h, 19)
        G.set(*load, g.lever_wall(toward))
        G.set(*fire_btn, g.button(toward))
        ready, fire_lamp, bell = (xp + s, h, 15), (xu, h + 2, 17), (xp + s, h + 2, 17)
        G.set(*ready, g.LAMP)
        G.set(*fire_lamp, g.LAMP)
        G.set(xu, h + 1, 17, g.AIR)
        G.set(*bell, g.AIR)                      # note block placed by the script
        g.NOTEBLOCKS.append({"x": bell[0], "y": bell[1], "z": bell[2]})
        rng = [(xr - 6 * s, base + 2, 21), (xr - 5 * s, base + 2, 21), (xr - 4 * s, base + 2, 21)]
        for p in rng:
            G.set(*p, g.lever_wall(S))
        mode = (xr - 6 * s, base + 2, 14)
        G.set(*mode, g.lever_wall(N))
        g.sign(xr - 5 * s, base + 3, 21, S, "JARAK: 3 tuas biner\n1 / 2 / 4\n100 + n x 50 blok")
        g.sign(xr - 3 * s, base + 3, 21, S, f"TURRET {gun['name'].upper()}\nMUAT + TEMBAK\nlampu atas = tembak")
        g.sign(xr - 6 * s, base + 3, 14, N, "MODE\nOFF = LEDAK\nON = RATAKAN")
        gun["control"] = {"load": list(load), "button": list(fire_btn), "lamp": list(fire_lamp),
                          "range": [list(p) for p in rng], "mode": list(mode)}
        circuit(f"KENDALI TEMBAK {gun['name']}", [load, fire_btn], [ready, fire_lamp, bell],
                cases=[([load], [ready]), ([fire_btn], []), ([load, fire_btn], [ready, fire_lamp, bell])])

    for gun in g.GUNS:
        turret_panel(gun)

    # ---- FuMO 23 radar consoles (A-scope): a lever and a 6-cell trace in the aft wall; the script draws the trace
    CONTROLS["radar"] = []
    for name, x0, floor in (("Vormars", 137, 37), ("anjungan navigasi", 134, 29), ("pos komando belakang", 84, 23)):
        cells = [[x0, floor + 2, z] for z in range(15, 21)]
        for c in cells:
            G.set(*c, g.B("black_concrete"))
        G.set(x0 + 1, floor + 1, 17, g.lever_wall(W))
        g.sign(x0 + 1, floor + 1, 19, W, f"RADAR FuMO 23\n{name}\nTuas = layar A-scope")
        CONTROLS["radar"].append({"name": name, "lever": [x0 + 1, floor + 1, 17], "cells": cells})

    CONTROLS["spawn"] = [30, g.DECK[30] + 1, 17]


def verify(g):
    sim = rs.Sim(g.G.g)
    every = {tuple(p) for c in g.CIRCUITS for p in c["outputs"]}
    idle = {tuple(p) for c in g.CIRCUITS for p in c["idle"]}

    def lit():
        return {p for p in every if sim.component_powered(p)}

    sim.run(set())
    got = lit()
    assert got == idle, f"idle state: lit {sorted(got - idle)}, dark {sorted(idle - got)}"
    for c in g.CIRCUITS:
        own = {tuple(p) for p in c["outputs"]}
        for inputs, outs in c["cases"]:
            sim.run({tuple(p) for p in inputs})
            want = (idle - own) | {tuple(p) for p in outs}
            got = lit()
            assert got == want, f"{c['name']} {inputs}: extra {sorted(got - want)}, missing {sorted(want - got)}"
    return len(g.CIRCUITS)
