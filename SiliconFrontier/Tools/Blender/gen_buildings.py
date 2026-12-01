import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))

def facade(g, x, y, z0, w, d, floors, fh=1.0, mull=True, corner=True):
    """Curtain-wall tower: spandrel bands, inset glass, mullions on the two camera-facing sides, corner columns."""
    for f in range(floors):
        z = z0 + f * fh
        g.box(x, y, z, w, d, .3, "warm_white", bevel=.03); g.box(x, y, z + .3, w - .14, d - .14, fh - .3, "glass_cyan", bevel=.02)
        if mull:
            n = max(2, int(w // 1.15))
            for i in range(1, n): g.box(x - w / 2 + i * w / n, y - d / 2 + .03, z + .3, .09, .09, fh - .3, "steel_gray", bevel=.01)
            n = max(2, int(d // 1.15))
            for i in range(1, n): g.box(x + w / 2 - .03, y - d / 2 + i * d / n, z + .3, .09, .09, fh - .3, "steel_gray", bevel=.01)
    top = z0 + floors * fh
    g.box(x, y, top, w + .1, d + .1, .14, "concrete", bevel=.04)
    if corner:
        for sx in (-1, 1):
            for sy in (-1, 1): g.box(x + sx * (w / 2 - .06), y + sy * (d / 2 - .06), z0, .26, .26, floors * fh, "concrete_dark", bevel=.04)
    return top + .14

def hq(level):
    floors = {1: 6, 2: 9, 3: 12}[level]; m = Model("hq_l%d" % level); g = m.g(); FH = 1.0
    g.box(0, 0, 0, 10.0, 10.0, .3, "concrete", bevel=.08); g.box(0, -4.0, .3, 6.4, 1.6, .06, "sidewalk", bevel=.02); g.box(0, -4.6, .3, 5.2, .6, .1, "sidewalk", bevel=.02)
    W = 6.6; z0 = .36; LH = 2.4                                                         # lobby
    for sx in (-1, 1):
        for sy in (-1, 1): g.box(sx * (W / 2 - .17), sy * (W / 2 - .17), z0, .38, .38, LH, "concrete_dark", bevel=.05)
    g.box(0, -W / 2 + .2, z0 + .1, W - .5, .14, LH - .3, "glass_cyan", bevel=.02); g.box(W / 2 - .2, 0, z0 + .1, .14, W - .5, LH - .3, "glass_cyan", bevel=.02)
    g.box(0, W / 2 - .2, z0 + .1, W - .5, .14, LH - .3, "glass_cyan", bevel=.02); g.box(-W / 2 + .2, 0, z0 + .1, .14, W - .5, LH - .3, "glass_cyan", bevel=.02)
    for i in range(-2, 3):
        g.box(i * 1.2, -W / 2 + .12, z0 + .1, .08, .1, LH - .3, "steel_gray", bevel=.01); g.box(W / 2 - .12, i * 1.2, z0 + .1, .1, .08, LH - .3, "steel_gray", bevel=.01)
    g.box(0, -W / 2 + .12, z0 + .1, 1.8, .18, 1.7, "deep_navy", bevel=.03); g.box(0, -W / 2 + .06, z0 + .1, 1.5, .1, 1.55, "glass_cyan", bevel=.02)      # doors
    g.box(0, 0, z0 + LH, W + .7, W + .7, .26, "warm_white", bevel=.07)                   # lobby roof slab
    g.box(0, -W / 2 - .85, z0 + 1.95, 2.8, 1.8, .12, "warm_white", bevel=.04); g.box(-1.2, -W / 2 - 1.55, z0, .12, .12, 1.95, "steel_gray", bevel=.015); g.box(1.2, -W / 2 - 1.55, z0, .12, .12, 1.95, "steel_gray", bevel=.015)   # canopy
    g.box(0, -W / 2 - .85, z0 + 2.07, 2.8, 1.8, .06, "dept_cyan", bevel=.01)
    z1 = z0 + LH + .26; TW = 5.0
    top = facade(g, 0, 0, z1, TW, TW, floors, FH)
    if level >= 2: top2 = facade(g, -4.1, .8, z0 + LH + .26 - .26, 3.0, 4.6, 4 if level == 2 else 6, FH); g.box(-4.1, .8, top2 - .0, 3.0, 4.6, .0, "concrete", bevel=0) if False else None
    if level >= 3: facade(g, 4.0, 1.2, z0 + LH, 2.8, 4.0, 5, FH)
    g.box(0, 0, top, 3.2, 3.2, 1.0, "slate_blue", bevel=.05); g.box(0, 0, top + .3, 3.1, 3.1, .5, "glass_cyan", bevel=.03); g.box(0, 0, top + 1.0, 3.4, 3.4, .12, "concrete", bevel=.04)
    g.box(-1.0, -.6, top + 1.12, .9, .7, .55, "steel_gray", bevel=.04); g.box(.9, .7, top + 1.12, 1.0, .7, .45, "steel_gray", bevel=.04); g.cyl(1.0, -.9, top + 1.12, .07, 1.6, "chrome", seg=6)
    g.ball(1.0, -.9, top + 2.78, .09, "led_red", seg=6)
    g.text("SF", 0, -TW / 2 - .02, top - 1.9, size=1.5, depth=.14, mat="logo_cyan", rx=90)                 # landmark logo on the tower
    g.text("SILICON FRONTIER", 0, -W / 2 - .38, z0 + LH + .12, size=.42, depth=.07, mat="metal_dark", rx=90)
    for sx in (-1, 1): g.box(sx * 4.55, -3.3, .3, .5, .5, .3, "grass_dark", bevel=.04); g.ball(sx * 4.55, -3.3, .85, .4, "natural_green", seg=7)         # planters at the plaza
    m.export(os.path.join(OUT, "Buildings", "hq_l%d.fbx" % level))

def lab():
    m = Model("lab"); w, d, h = 10.5, 9.0, 2.7; pr.shell(m, w, d, h, "dept_purple", "floor_purple"); g = m.g()
    for i in range(5): pr.server_rack(m, -4.3 + i * .82, d / 2 - .85)
    g.box(0, d / 2 - .3, 2.0, 4.0, .04, .3, "deep_navy", bevel=.01); g.text("R&D LAB", 0, d / 2 - .34, 2.15, size=.34, depth=.03, mat="dept_purple", rx=90)
    pr.whiteboard(m, -w / 2 + .28, 1.0, 1.0, w=2.2, facing="+X"); m.anim("screen_c", (0, 0, 0)).quad(-w / 2 + .3, -2.1, 1.5, 2.2, 1.2, "+X", 1, 1); g.box(-w / 2 + .26, -2.1, 1.43, .04, 2.3, 1.34, "black", bevel=.01)
    pr.lab_bench(m, -.4, 0.3, w=3.6); pr.lab_bench(m, -.4, -2.3, w=3.6)
    for k, bx in enumerate((-1.6, -.2, 1.3)): pr.microscope(m, bx, .3 + (0.0 if k != 1 else .05), .69)
    pr.scope(m, .4, 0.15, .69); pr.beaker(m, -2.0, .55, .69); pr.beaker(m, -1.8, .2, .69, "dept_purple", .28); pr.beaker(m, 1.9, .5, .69, "yellow", .18)
    pr.monitor(m, -1.1, -2.1, .69, rz=0, key="screen_a"); pr.monitor(m, .3, -2.1, .69, rz=0, key="screen_a"); pr.keyboard(m, -1.1, -2.45, .69); pr.keyboard(m, .3, -2.45, .69)
    g.box(1.5, -2.3, .69, .5, .4, .12, "metal_dark", bevel=.02); g.box(1.5, -2.3, .81, .14, .14, .02, "dept_green", bevel=.005)     # chip test jig
    pr.workstation(m, 3.4, 1.0, 0, "dept_purple", dual=True); pr.workstation(m, 3.4, -1.2, 0, "dept_purple")
    pr.printer3d(m, -3.8, -2.6); g.box(-3.8, -1.6, 0, 1.2, .6, .62, "warm_white", bevel=.03); g.box(-3.8, -1.6, .62, 1.26, .66, .06, "metal_dark", bevel=.02)   # prototype table
    pr.plant(m, w / 2 - .6, -d / 2 + .6, pot="dept_purple"); pr.plant(m, -w / 2 + .6, -d / 2 + .6, pot="dept_purple", s=.8)
    m.export(os.path.join(OUT, "Buildings", "lab.fbx"))

def factory():
    m = Model("factory"); w, d, h = 14.0, 9.8, 3.1; pr.shell(m, w, d, h, "dept_orange", "floor_orange", trim_every=2.8); g = m.g()
    for i in range(5): g.box(-w / 2 + 1.0 + i * 3.0, 0, h - .2, .14, d - .3, .2, "metal_dark", bevel=.02) if i > 1 else None            # roof trusses, back half only
    for i in range(2, 5): g.cyl(-w / 2 + 1.0 + i * 3.0, 1.4, h - .75, .13, .22, "window_warm", seg=8); g.box(-w / 2 + 1.0 + i * 3.0, 1.4, h - .5, .03, .03, .3, "metal_dark", bevel=0)
    pr.conveyor(m, "a", -.8, 0.2, 11.0)
    for i, ax in enumerate((-4.2, -.8, 2.6)): pr.robot_arm(m, "r%d" % (i + 1), ax, 1.9)
    for i, tx in enumerate((-4.2, -.8, 2.6)): g.box(tx, -.9, 0, 1.3, .7, .58, "warm_white", bevel=.03); g.box(tx, -.9, .58, 1.36, .76, .06, "metal_dark", bevel=.02); g.box(tx, -.9, .64, .5, .4, .14, "dept_orange", bevel=.02)
    for i in range(3): pr.shelf(m, -w / 2 + 1.3 + i * 1.8, d / 2 - .7, rz=0, w=1.55, seed=i)
    pr.pallet(m, -5.5, -.9); pr.crate(m, -5.5, -.9, .14); pr.crate(m, -5.4, -.9, .66, 20, "dept_cyan", .42); pr.pallet(m, -5.6, -2.5, 0, 10); pr.crate(m, -5.6, -2.5, .14, 10, "wood", .6)
    pr.press_machine(m, "p1", 5.0, 2.8); pr.press_machine(m, "p2", 5.0, -.4)
    g.box(4.0, -3.0, 0, 2.0, .9, .6, "warm_white", bevel=.03); g.box(4.0, -3.0, .6, 2.08, .96, .06, "metal_dark", bevel=.02)                    # packaging table
    for i in range(4): g.box(3.5 + i * .3, -3.0, .66, .26, .38, .22 + .04 * (i % 2), "dept_orange" if i % 2 else "dept_cyan", bevel=.02)
    pr.pallet(m, 5.6, -3.1); [g.box(5.6, -3.1, .14 + k * .3, .7, .7, .3, "dept_orange" if k % 2 else "wood", bevel=.03) for k in range(3)]
    pr.workstation(m, -4.9, -3.2, 0, "dept_orange"); pr.plant(m, -w / 2 + .6, -d / 2 + .5, pot="dept_orange")
    for xx in (-5.4, 4.7): g.box(xx, d / 2 + .5, 0, .5, .5, 1.0, "concrete_dark", bevel=.04); g.cyl(xx, d / 2 + .5, 1.0, .26, 1.9, "concrete_dark", seg=10, bevel=.02); g.cyl(xx, d / 2 + .5, 2.9, .32, .12, "steel_gray", seg=10)   # chimneys
    for yy in (-3.6, 3.6): g.box(-.8, yy * .5 + .2, .27, 11.0, .06, .012, "yellow", bevel=0)                                                          # safety lines
    m.anim("led_o", (0, 0, 0)).box(-w / 2 + .5, d / 2 - .6, 1.9, .06, .03, .06, "led_orange", bevel=0)
    m.export(os.path.join(OUT, "Buildings", "factory.fbx"))

def studio():
    m = Model("studio"); w, d, h = 9.0, 7.6, 2.6; pr.shell(m, w, d, h, "dept_blue", "floor_blue"); g = m.g()
    for i, x in enumerate((-2.9, 0, 2.9)): pr.workstation(m, x, d / 2 - 1.1, 0, "dept_blue", dual=(i != 1), key="screen_a")
    g.box(-.4, -.4, 0, 2.8, 1.5, .64, "warm_white", bevel=.04); g.box(-.4, -.4, .64, 2.9, 1.6, .06, "metal_dark", bevel=.02); g.box(-.4, -.4, .7, 2.2, 1.1, .01, "dept_blue", bevel=0)
    for i in range(6): g.box(-1.2 + i * .35, -.4, .715, .02, .9, .004, "warm_white", bevel=0)
    m.anim("screen_c", (0, 0, 0)).quad(-w / 2 + .3, .2, 1.45, 2.4, 1.3, "+X", 1, 1); g.box(-w / 2 + .26, .2, 1.38, .04, 2.5, 1.44, "black", bevel=.01)
    for i, nm in enumerate(("cpu", "gpu", "laptop", "phone")):
        px = -3.0 + i * 1.6; g.cyl(px, -d / 2 + 1.1, .27, .62, .5, "warm_white", seg=14, bevel=.03); g.cyl(px, -d / 2 + 1.1, .77, .66, .05, "dept_cyan", seg=14, bevel=.01); m.empty("slot_" + nm, (px, -d / 2 + 1.1, .86))
    for i in range(2): pr.shelf(m, w / 2 - 1.0 - i * 1.7, d / 2 - .55, 0, w=1.5, levels=3, seed=i + 2)
    pr.plant(m, -w / 2 + .6, -d / 2 + .6, pot="dept_blue"); pr.plant(m, w / 2 - .6, -d / 2 + .6, pot="dept_blue", s=.85)
    g.text("DESIGN STUDIO", 0, d / 2 - .34, 2.0, size=.32, depth=.03, mat="dept_blue", rx=90)
    m.export(os.path.join(OUT, "Buildings", "studio.fbx"))

if __name__ == "__main__":
    for fn in (lambda: hq(1), lambda: hq(2), lambda: hq(3), lab, factory, studio): sfm.reset(); fn()
