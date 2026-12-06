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
Main battery fire control on the navigating bridge: LOAD lever (barbette) AND FIRE button (bridge), torch AND gate
-> FIRE lamp + bell on the bridge; the LOAD signal climbs to the bridge through a torch tower.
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
# Fire control station on the navigating bridge (Y29 floor). One row per turret runs across the bridge (Z14..21):
# the turret's LOAD signal comes UP from its barbette through a torch tower (block / torch / block ...), and an AND gate
# on the bridge combines it with the FIRE button: FIRE lamp + bell light only while the turret is loaded and the button
# is held. Bt = tower top block at the bridge floor; side -1 puts Bt at Z14 (port lanes), +1 at Z21 (starboard lanes).
BRIDGE = {"Dora": (138, -1, +1), "Anton": (144, -1, +1), "Bruno": (146, +1, -1), "Caesar": (148, +1, -1)}  # x, side, button dx
BRIDGE_FLOOR = 29


def torch_tower(g, x, z, yb, ytop):
    """Blocks at yb, yb+2, ..., ytop with a standing torch between each pair: the top block is powered exactly when the
    bottom block is ((ytop - yb) / 2 must be even). Above the main deck the column is cased like a voice tube."""
    G = g.G
    assert (ytop - yb) % 4 == 0
    for y in range(yb, ytop + 1):
        G.set(x, y, z, g.DARK if (y - yb) % 2 == 0 else rs.torch_standing())
    for y in range(g.DECK[x] + 1, ytop):
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if G.get(x + dx, y, z + dz) in (None, g.AIR):
                G.set(x + dx, y, z + dz, g.SUP)


def fire_control(g, circuit):
    """Barbette working chamber: LOAD lever -> READY lamp, and the LOAD line along lane 8 to the turret's torch tower
    under the bridge. TRAIN LEFT / RIGHT buttons light the traverse motor lamps; the script turns the gun house."""
    G = g.G
    yf = BRIDGE_FLOOR
    for gun in g.GUNS:
        name, xr, fwd = gun["name"], gun["x"], gun["dir"]
        cdir = -fwd                               # toward the bridge
        sd = -cdir
        h = 9 if fwd > 0 else 12                  # Zwischendeck (forward turrets) / battery deck (aft turrets)
        xt, side, bdx = BRIDGE[name]
        port = side < 0
        lane8 = g.zk(8, side)
        zt = 14 if port else 21                   # tower column (inboard of the lane, under the bridge row)
        dzi = 1 if port else -1                   # from the lane toward the tower
        z_bb, z_ba = (15, 19) if port else (19, 15)
        xp, xu, xb = xr + 2 * cdir, xr + cdir, xr + 4 * cdir
        while any(abs(xb - b) <= 1 for b in g.BULK):            # turn inboard clear of bulkhead doors
            xb += cdir
        # LOAD lever on its block; READY lamp beside the block; the line starts on the block's inboard face
        G.set(xp, h, z_ba, g.DARK)
        load, ready = (xu, h, z_ba), (xp + cdir, h, z_ba)
        G.set(*load, g.lever_wall(E if cdir > 0 else W))
        G.set(*ready, g.LAMP)
        zs = 1 if z_bb > z_ba else -1
        yb = h if h == 9 else 13                   # tower base: (29 - yb) / 2 even
        pts = [(xp, h, z_ba + zs), (xp, h, z_bb), (xb, h, z_bb), (xb, h, lane8), (xt, h, lane8)]
        if yb == h:
            pts.append((xt, h, zt - dzi))
        else:
            pts += [(xt, h, g.zk(5, side)), (xt, yb, zt - dzi)]    # step up after crossing the corridor
        rs.lay_wire(G, rs.path_from(pts))
        torch_tower(g, xt, zt, yb, yf)
        # bridge row: Bt (tower top) | dust | O + output torch | dust | K + NOT-FIRE torch | step dust | dust | C + button
        dz = -side
        zz = [zt + dz * i for i in range(8)]
        G.set(xt, yf + 1, zz[0], rs.torch_standing())             # NOT LOAD
        G.set(xt, yf + 1, zz[1], rs.WIRE)
        G.set(xt, yf + 1, zz[2], g.DARK)                         # O
        G.set(xt, yf + 2, zz[2], rs.torch_standing())             # LOAD AND FIRE
        G.set(xt, yf + 1, zz[3], rs.WIRE)
        G.set(xt, yf, zz[4], g.DARK)                             # K
        G.set(xt, yf + 1, zz[4], rs.torch_standing())             # NOT FIRE
        G.set(xt, yf, zz[5], rs.WIRE)
        G.set(xt, yf - 1, zz[5], g.DARK)
        G.set(xt, yf + 1, zz[5], g.AIR)
        G.set(xt, yf + 1, zz[6], rs.WIRE)
        G.set(xt, yf + 1, zz[7], g.DARK)                         # C
        btn = (xt + bdx, yf + 1, zz[7])
        G.set(*btn, g.button(W if bdx > 0 else E))
        lamp, bell = (xt, yf + 2, zz[1]), (xt, yf + 2, zz[3])
        G.set(*lamp, g.LAMP)
        G.set(*bell, g.AIR)
        G.set(xt, yf + 2, zz[0], g.AIR)
        G.set(xt, yf + 2, zz[4], g.AIR)
        g.NOTEBLOCKS.append({"x": bell[0], "y": bell[1], "z": bell[2]})
        g.sign(xt, yf + 2, zz[7], N if dz < 0 else S,
               f"TEMBAK {name.upper()}\ntombol = tembak\nlampu = MUAT+TEMBAK\n(MUAT di barbette)")
        circuit(f"KENDALI TEMBAK {name}", [load, btn], [ready, lamp, bell],
                cases=[([load], [ready]), ([btn], []), ([load, btn], [ready, lamp, bell])])
        # training (traverse) panel on the far side of the chamber
        rot = {}
        for key, z in (("left", 15), ("right", 19)):
            blk, b2, motor = (xr + 2 * sd, h, z), (xr + sd, h, z), (xr + 2 * sd, h + 1, z)
            G.set(*blk, g.DARK)
            G.set(*b2, g.button(E if sd > 0 else W))
            G.set(*motor, g.LAMP)
            rot[key] = {"button": list(b2), "lamp": list(motor)}
            circuit(f"MOTOR PUTAR {name} {key}", [b2], [motor])
        # access: doorway from the corridor on the side away from the line, ladder up into the gun house
        zd = (22, 23) if port else (13, 12)
        for z in zd:
            for y in (h, h + 1):
                G.set(xr, y, z, g.AIR)
        g.ladder_run(xr, 17, h, gun["base"], S)
        g.sign(xr + sd, h + 1, 21 if port else 14, S if port else N,
               f"TURRET {name.upper()}\nMUAT: tuas | TEMBAK:\ndi ANJUNGAN\nPUTAR: tombol kiri/kanan")
        gun["control"] = {"central": list(btn), "load": list(load), "lamp": list(lamp),
                          "left": rot["left"], "right": rot["right"]}
    # shared range / mode levers: console at the aft end of the bridge
    rng = [(136, yf + 2, z) for z in (18, 19, 20)]
    mode = (136, yf + 2, 21)
    for p in rng + [mode]:
        G.set(p[0], yf + 1, p[2], g.DARK)
        G.set(*p, g.lever_floor("north_south"))
    g.CONTROLS["fireControl"] = {"range": [list(p) for p in rng], "mode": list(mode)}
    g.sign(151, 7, 16, W, "FEUERLEITSTAND\nkendali tembak kini\ndi ANJUNGAN (Y30)\nnaik tangga menara")
    g.sign(137, yf + 2, 21, S, "JARAK (tuas X136)\nZ18/19/20 = 1/2/4\n100+n*50 blok\nZ21 MODE: ON rata")


def alarm(g, circuit):
    """General alarm (Alarmglocken): a button on the bridge; the signal goes down a cable trunk (dust spiral 2 x 3 with a
    repeater on every turn) to the battery deck, then aft along the centreline and forward to the Zwischendeck. Bells are
    note blocks on gold."""
    G = g.G
    yf = BRIDGE_FLOOR
    x0, z0 = 141, 16                              # trunk interior X141..142, Z16..18; casing X140..143, Z15..19
    for y in range(13, yf + 3):
        for x in range(x0 - 1, x0 + 3):
            for z in range(z0 - 1, z0 + 4):
                inner = x0 <= x <= x0 + 1 and z0 <= z <= z0 + 2
                if inner:
                    G.set(x, y, z, g.AIR)
                elif y < yf + 3 and not (y == yf + 2 and (x, z) == (x0 - 1, z0 + 1)):
                    G.set(x, y, z, g.SUP)
    k = (x0 - 1, yf + 1, z0 + 1)                  # button block on the bridge, button on top
    G.set(*k, g.DARK)
    btn = (x0 - 1, yf + 2, z0 + 1)
    G.set(*btn, B("stone_button", facing_direction=1, button_pressed_bit=0))
    loop = [(x0, z0), (x0, z0 + 1), (x0, z0 + 2), (x0 + 1, z0 + 2), (x0 + 1, z0 + 1), (x0 + 1, z0)]
    drop = [0, 0, 0, 1, 2, 3]
    cells, L, i = [], yf + 1, 1                   # start at the cell beside the button block
    while True:
        c = loop[i % 6]
        y = L - 4 * (i // 6) - drop[i % 6]
        cells.append((c[0], y, c[1]))
        if (c[0], y, c[1]) == (x0 + 1, 12, z0 + 1):
            break
        i += 1
    rs.lay_wire(G, cells, max_run=5)
    j = cells[-1]
    rs.lay_wire(G, rs.path_from([j, (76, 12, 17)]), max_run=7)
    rs.lay_wire(G, rs.path_from([j, (150, 12, 17), (156, 6, 17), (158, 6, 17), (161, 9, 17), (169, 9, 17)]), max_run=7)
    bells = []
    for xs, y in ((range(138, 77, -14), 12), (range(165, 166), 9)):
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
    g.sign(x0 - 2, yf + 2, z0 - 1, E, "ALARM UMUM\ntombol di atas blok:\nbel di seluruh\ndek awak")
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
