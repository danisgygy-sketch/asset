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

    # ---- FuMO 23 radar consoles (A-scope): a lever and a 6-cell trace in the aft wall; the script draws the trace
    CONTROLS["radar"] = []
    for name, x0, floor in (("Vormars", 137, 37), ("anjungan navigasi", 134, 29), ("pos komando belakang", 84, 23)):
        cells = [[x0, floor + 2, z] for z in range(15, 21)]
        for c in cells:
            G.set(*c, g.B("black_concrete"))
        G.set(x0 + 1, floor + 1, 17, g.lever_wall(W))
        g.sign(x0 + 1, floor + 1, 19, W, f"RADAR FuMO 23\n{name}\nTuas = layar A-scope")
        CONTROLS["radar"].append({"name": name, "lever": [x0 + 1, floor + 1, 17], "cells": cells})

    fire_control(g, circuit)
    alarm(g, circuit)
    magazine_spray(g, circuit)

    # ---- 6. watertight doors with pressure plates
    def near_wire(q):
        return any(rs.name_of(G.get(q[0] + dx, q[1] + dy, q[2] + dz)) in ("redstone_wire", "unpowered_repeater")
                   for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0), (0, 1, 0)))

    inputs = {tuple(p) for c in CIRCUITS for p in c["inputs"]}
    for p, b in list(G.g.items()):                           # stray door buttons touching a cable would trigger it
        if rs.name_of(b) == "stone_button" and p not in inputs and near_wire(p):
            G.set(*p, g.AIR)
    for d, plates in g.PLATE_DOORS:
        plates[:] = [q for q in plates if rs.name_of(G.get(*q)) == "stone_pressure_plate"]
        for q in [q for q in plates if near_wire(q)]:     # a plate beside a cable would trigger it: buttons only
            G.set(*q, g.AIR)
            plates.remove(q)
        if plates:
            circuit(f"PINTU KEDAP AIR {d}", plates, [d], cases=[([q], [d]) for q in plates])

    CONTROLS["spawn"] = [30, g.DECK[30] + 1, 17]


# ----------------------------------------------------------------------------- main battery
CENTRAL = {"Anton": (155, 15, "fwd"), "Dora": (153, 15, "aft"), "Bruno": (155, 20, "fwd"), "Caesar": (153, 20, "aft")}


def fire_control(g, circuit):
    """Feuerleitstand (central fire control, section XV, platform deck Y6): one FIRE button per turret, wired by redstone
    to an AND gate in the turret's barbette working chamber (local LOAD lever AND central FIRE line -> FIRE lamp + bell).
    In the same chamber: TRAIN LEFT / RIGHT buttons light the traverse motor lamps; the script turns the gun house."""
    G = g.G
    for gun in g.GUNS:
        name, xr, fwd = gun["name"], gun["x"], gun["dir"]
        cdir = -fwd                               # toward the central station
        sd = -cdir
        h = 9 if fwd > 0 else 12                  # Zwischendeck (forward turrets) / battery deck (aft turrets)
        xc, zb_side, _ = CENTRAL[name]
        port = zb_side == 15
        lane8 = g.zk(8, -1 if port else 1)
        z_bb, z_ba = (15, 19) if port else (19, 15)
        xp, xu, xb = xr + 2 * cdir, xr + cdir, xr + 4 * cdir
        while any(abs(xb - b) <= 1 for b in g.BULK):            # turn inboard clear of bulkhead doors
            xb += cdir
        # central button: K block, button on its aisle side, line starts on the other side
        zstep = -1 if port else 1
        G.set(xc, 6, zb_side, g.DARK)
        G.set(xc, 6, zb_side - zstep, g.button(N if port else S))
        start = (xc, 6, zb_side + zstep)
        rise_x = xc + (3 if fwd > 0 else -6)
        pts = [start, (xc, 6, lane8), (rise_x, h, lane8), (xb, h, lane8), (xb, h, z_bb), (xp + cdir, h, z_bb)]
        rs.lay_wire(G, rs.path_from(pts))
        # AND gate (gate blocks on the deck, torches above, output torch through the deck overhead)
        for z in range(15, 20):
            G.set(xp, h, z, g.DARK)
        G.set(xp, h + 1, z_ba, rs.torch_standing())
        G.set(xp, h + 1, z_bb, rs.torch_standing())
        G.set(xp, h + 1, 16, rs.WIRE)
        G.set(xp, h + 1, 18, rs.WIRE)
        G.set(xp, h + 1, 17, g.DARK)
        G.set(xp, h + 2, 17, rs.torch_standing())
        load, ready, lamp, bell = (xu, h, z_ba), (xp + cdir, h, z_ba), (xu, h + 2, 17), (xp + cdir, h + 2, 17)
        G.set(*load, g.lever_wall(E if cdir > 0 else W))
        G.set(*ready, g.LAMP)
        G.set(*lamp, g.LAMP)
        G.set(xu, h + 1, 17, g.AIR)
        G.set(*bell, g.AIR)
        g.NOTEBLOCKS.append({"x": bell[0], "y": bell[1], "z": bell[2]})
        circuit(f"KENDALI TEMBAK {name}", [load, (xc, 6, zb_side - zstep)], [ready, lamp, bell],
                cases=[([load], [ready]), ([(xc, 6, zb_side - zstep)], []),
                       ([load, (xc, 6, zb_side - zstep)], [ready, lamp, bell])])
        # training (traverse) panel on the far side of the chamber
        rot = {}
        for key, z in (("left", 15), ("right", 19)):
            blk, btn, motor = (xr + 2 * sd, h, z), (xr + sd, h, z), (xr + 2 * sd, h + 1, z)
            G.set(*blk, g.DARK)
            G.set(*btn, g.button(E if sd > 0 else W))
            G.set(*motor, g.LAMP)
            rot[key] = {"button": list(btn), "lamp": list(motor)}
            circuit(f"MOTOR PUTAR {name} {key}", [btn], [motor])
        # access: doorway from the corridor on the side away from the fire line, ladder up into the gun house
        zd = (22, 23) if port else (13, 12)
        for z in zd:
            for y in (h, h + 1):
                G.set(xr, y, z, g.AIR)
        g.ladder_run(xr, 17, h, gun["base"], S)
        g.sign(xr + sd, h + 1, 21 if port else 14, S if port else N,
               f"TURRET {name.upper()}\nMUAT: tuas | TEMBAK:\nFeuerleitstand XV\nPUTAR: tombol {'kiri/kanan'}")
        gun["control"] = {"central": [xc, 6, zb_side - zstep], "load": list(load), "lamp": list(lamp),
                          "left": rot["left"], "right": rot["right"]}
    # shared range / mode levers on the forward bulkhead of the central station
    rng = [(158, 7, z) for z in (14, 15, 16)]
    for p in rng:
        G.set(*p, g.lever_wall(E))
    mode = (158, 7, 20)
    G.set(*mode, g.lever_wall(E))
    g.CONTROLS["fireControl"] = {"range": [list(p) for p in rng], "mode": list(mode)}
    g.sign(151, 7, 14, W, "FEUERLEITSTAND\npusat kendali tembak")
    g.sign(151, 7, 16, W, "TEMBAK kiri: Dora | Anton\nkanan: Caesar | Bruno\n(MUAT di barbette)")
    g.sign(151, 7, 19, W, "JARAK: 3 tuas depan\n1/2/4: 100+n*50 blok\nMODE: OFF ledak ON rata")


def alarm(g, circuit):
    """General alarm (Alarmglocken): a button in the central station rings bells (note blocks on gold) along the
    battery deck aft and the Zwischendeck forward; one bell in the station itself."""
    G = g.G
    k, btn = (157, 6, 17), (157, 6, 18)
    G.set(*k, g.DARK)
    G.set(*btn, g.button(N))
    bells = [(157, 7, 17)]
    rs.lay_wire(G, rs.path_from([(156, 6, 17), (150, 12, 17), (76, 12, 17)]))
    rs.lay_wire(G, rs.path_from([(158, 6, 17), (161, 9, 17), (169, 9, 17)]))
    for xs, y in ((range(144, 77, -14), 12), (range(165, 166), 9)):
        for x in xs:
            for dx in range(0, 6):
                xx = x - dx
                if rs.name_of(G.get(xx, y, 17)) != "redstone_wire" or \
                        any(G.get(xx, y, z) not in (None, g.AIR) for z in (18, 19)) or \
                        any(rs.name_of(G.get(xx + d, y, 17)) != "redstone_wire" for d in (-1, 1)):
                    continue
                G.set(xx, y, 18, rs.WIRE)
                G.set(xx, y - 1, 19, B("gold_block"))           # bell sound (note block on gold)
                bells.append((xx, y, 19))
                break
    for b in bells:
        G.set(*b, g.AIR)
        g.NOTEBLOCKS.append({"x": b[0], "y": b[1], "z": b[2]})
    g.sign(156, 7, 18, N, "ALARM UMUM\ntombol: bel di seluruh\ndek awak")
    circuit("ALARM UMUM", [btn], bells)


def magazine_spray(g, circuit):
    """Magazine spray (Berieselung): a lever in each 38 cm propellant room lights the SPRAY lamp."""
    G = g.G
    for gun in g.GUNS:
        xr = gun["x"]
        for x in list(range(xr + 6, xr + 10)) + list(range(xr - 9, xr - 5)):
            cells = [(x, 6, 17), (x, 6, 18), (x, 7, 18), (x, 7, 17)]
            if x in g.BULK or g.in_barbette(x, 17, 0.6) or any(G.get(*c) not in (None, g.AIR) for c in cells) or \
                    not all(rs.opaque(G.get(x, 5, z)) for z in (17, 18)):
                continue
            G.set(x, 6, 18, g.DARK)
            G.set(x, 6, 17, g.lever_wall(S))
            G.set(x, 7, 18, g.LAMP)
            circuit(f"SEMPROT MAGASIN {gun['name']}", [(x, 6, 17)], [(x, 7, 18)])
            break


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
