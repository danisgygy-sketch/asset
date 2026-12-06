"""Redstone systems of the 1:1 Bismarck. Every circuit is checked with redstone.Sim by verify():
switching one circuit's inputs ON must light exactly its own outputs and nothing of the others.

1. Engine telegraph (3 shafts): levers in the Kommandozentrale (section XIV, platform deck) -> lines up through the
   armour deck, aft along the Zwischendeck centreline, down into the centre turbine room (VIII) and both wing
   turbine rooms (X). Lamp lit = engine order AHEAD.
2. Searchlights: one lever on the base of each searchlight.
3. Navigation lights on the bridge wings (port + starboard lever).
4. Hangar doors: one lever beside every iron hangar door.
Radar displays and alarm note blocks are driven by the script (see main.js)."""
import redstone as rs
from redstone import B, N, S, W, E, DVEC, OPP


def build(g):
    G, CIRCUITS, CONTROLS = g.G, g.CIRCUITS, g.CONTROLS

    def circuit(name, inputs, outputs):
        CIRCUITS.append({"name": name, "inputs": [list(p) for p in inputs], "expect_on": [list(p) for p in outputs]})

    # ---- 1. engine telegraph
    xk = 147                                       # console in the Kommandozentrale, floor Y5
    lines = [  # (name, console z, (lamp x, z), turn z on the Zwischendeck, drop x)
        ("TELEGRAF POROS KIRI", 15, (109, 12), 12, 113),
        ("TELEGRAF POROS TENGAH", 17, (89, 17), 17, 93),
        ("TELEGRAF POROS KANAN", 19, (109, 23), 23, 113),
    ]
    for name, zc, (lx, lz), zt, xd in lines:
        G.set(xk, 6, zc, g.lever_floor("east_west"))
        pts = [(xk - 1, 6, zc), (xk - 4, 9, zc), (xd, 9, zc), (xd, 9, zt), (lx + 1 + 3, 9, zt), (lx + 1, 6, zt)]
        rs.lay_wire(G, rs.path_from(pts))
        G.set(lx, 6, lz, g.LAMP)
        g.sign(xk + 2, 7, zc, E, f"{name}\nTuas ON = MAJU\nLampu di ruang turbin")
        circuit(name, [(xk, 6, zc)], [(lx, 6, lz)])

    # ---- 2. searchlights (lamp on a dark base block; the lever sits on the base)
    for x, y, z, facing in g.SEARCHLIGHTS:
        dx, dz = DVEC[facing]
        lx, lz = x - dx, z - dz
        G.set(lx, y, lz, g.lever_wall(facing))
        circuit(f"LAMPU SOROT {x},{y},{z}", [(lx, y, lz)], [(x, y + 1, z)])

    # ---- 3. navigation lights on the bridge wing ends
    for side, label in ((-1, "MERAH (KIRI)"), (1, "HIJAU (KANAN)")):
        zb, zl = g.zk(9, side), g.zk(8, side)
        G.set(148, 30, zb, g.DARK)
        G.set(148, 31, zb, g.LAMP)
        G.set(148, 30, zl, g.lever_wall(S if side > 0 else N))
        circuit("LAMPU NAVIGASI " + label, [(148, 30, zl)], [(148, 31, zb)])

    # ---- 4. hangar doors: a lever on the inner face of the wall block beside each door
    for x_wall, inside, pairs in g.HANGAR_DOORS:
        for z_door, z_wall in pairs:
            lx = x_wall + inside
            G.set(lx, 18, z_wall, g.lever_wall(W if inside > 0 else E))
            circuit(f"PINTU HANGAR {x_wall},{z_door}", [(lx, 18, z_wall)], [(x_wall, 18, z_door)])

    # ---- 5. FuMO 23 radar consoles (A-scope): a lever and a 6-cell trace in the aft wall; the script draws the trace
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
    every = {tuple(p) for c in g.CIRCUITS for p in c["expect_on"]}
    sim.run(set())
    lit = sorted(p for p in every if sim.component_powered(p))
    assert not lit, f"outputs lit with every input off: {lit}"
    for c in g.CIRCUITS:
        sim.run({tuple(p) for p in c["inputs"]})
        on = {p for p in every if sim.component_powered(p)}
        want = {tuple(p) for p in c["expect_on"]}
        assert on == want, f"{c['name']}: lit {sorted(on)} expected {sorted(want)}"
        c["expect_off"] = sorted(list(p) for p in every - want)
    return len(g.CIRCUITS)
