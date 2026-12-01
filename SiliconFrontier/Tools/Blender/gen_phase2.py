"""Phase 2: remaining product models, standalone supporting props, extra outdoor decor and cars."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, folder, name): m.export(os.path.join(OUT, folder, name + ".fbx"))

# ---------------- products ----------------
def ram():
    m = Model("ram"); g = m.g()
    g.box(0, 0, .0, 2.3, .07, .72, "pcb_green", bevel=.025)
    for i in range(8):
        for side in (-1,):
            g.box(-.85 + i * .24, -.045, .22, .2, .03, .3, "black", bevel=.01)
    g.box(0, .06, .12, 2.1, .06, .55, "metal_light", bevel=.03); g.box(0, .1, .62, 2.1, .04, .07, "dept_cyan", bevel=.01)           # heat spreader + light bar
    g.box(0, .105, .3, 1.2, .01, .14, "metal_dark", bevel=.004); g.text("SF", 0, .112, .3, size=.12, depth=.01, mat="warm_white", rx=-90) if False else None
    for i in range(22):
        if abs(i - 11) > 1: g.box(-1.0 + i * .095 - .0, 0, -.0, .07, .075, .1, "gold", bevel=.004)                                    # contacts
    g.box(-1.17, 0, .12, .06, .1, .5, "steel_gray", bevel=.01); g.box(1.17, 0, .12, .06, .1, .5, "steel_gray", bevel=.01)           # clips
    exp(m, "Products", "ram")

def ssd():
    m = Model("ssd"); g = m.g()
    g.box(0, 0, 0, 2.3, .7, .05, "deep_navy", bevel=.02)
    g.box(.2, 0, .05, 1.5, .62, .11, "black", bevel=.025); g.box(.2, 0, .16, 1.3, .5, .01, "warm_white", bevel=.005); g.box(.2, .12, .17, .9, .06, .008, "dept_cyan", bevel=0); g.box(.1, -.1, .17, .6, .05, .008, "metal_dark", bevel=0)
    g.box(-.85, 0, .05, .4, .5, .08, "metal_dark", bevel=.02); g.box(-.85, .0, .13, .26, .26, .01, "steel_gray", bevel=0)
    for i in range(6): g.box(1.12, -.27 + i * .11, 0, .1, .06, .05, "gold", bevel=.004)
    g.cyl(1.0, 0, .0, .1, .06, "metal_light", seg=10); g.cyl(1.0, 0, .06, .05, .02, "metal_dark", seg=8)
    exp(m, "Products", "ssd")

def battery():
    m = Model("battery"); g = m.g()
    g.box(0, 0, 0, 2.1, 1.05, .32, "deep_navy", bevel=.07); g.box(0, 0, .32, 1.9, .9, .02, "metal_light", bevel=.01)
    g.box(0, 0, .34, 1.5, .5, .006, "dept_green", bevel=0)
    g.poly([(-.12, -.2), (.1, -.2), (0, -.02), (.16, -.02), (-.1, .22), (-.02, .0), (-.2, .0)], .01, 0, 0, .345, "warm_white")      # charge bolt
    for i in range(1, 4): g.box(-1.05 + i * .525, 0, .32, .02, .9, .012, "metal_dark", bevel=0)
    g.box(1.2, 0, .04, .26, .5, .22, "black", bevel=.03)
    for i in range(4): g.box(1.34, -.18 + i * .12, .08, .08, .05, .1, "gold", bevel=.005)
    g.box(-.7, -.0, .345, .5, .14, .004, "yellow", bevel=0)
    exp(m, "Products", "battery")

def board():
    m = Model("board"); g = m.g()
    g.box(0, 0, 0, 2.4, 2.4, .07, "deep_navy", bevel=.03)
    g.box(-.2, .1, .07, .56, .56, .05, "steel_gray", bevel=.01); g.box(-.2, .1, .12, .42, .42, .01, "gold", bevel=0)                                  # CPU socket
    for sx, sy, w, d in ((-.2, .75, 1.0, .3), (-.8, .1, .3, .8)): g.box(sx, sy, .07, w, d, .22, "metal_dark", bevel=.03); [g.box(sx - w / 2 + .1 + k * .14, sy, .29, .05, d - .06, .06, "metal_light", bevel=.005) for k in range(int(w / .14) - 1)] if w > d else None   # VRM
    for i in range(4): g.box(.7 + i * .13, .35, .07, .07, 1.25, .1, "black", bevel=.012); g.box(.7 + i * .13, 1.0, .12, .08, .04, .05, "steel_gray", bevel=.005)   # RAM slots
    for yy in (-.55, -.95): g.box(-.1, yy, .07, 1.7, .12, .09, "black", bevel=.015)                                                                  # PCIe
    g.box(.35, -.2, .07, .55, .55, .16, "metal_dark", bevel=.03); g.box(.35, -.2, .23, .3, .3, .01, "dept_cyan", bevel=0)                              # chipset heatsink
    g.box(-1.0, -.3, .07, .22, .55, .06, "black", bevel=.01)
    g.box(-1.1, 1.0, .07, .2, .6, .45, "metal_dark", bevel=.02); g.box(-1.05, .9, .2, .1, .5, .22, "metal_light", bevel=.02)                          # I/O shield
    for i in range(3): g.box(-1.19, .8 + i * .1, .15, .02, .07, .05, "dept_blue", bevel=0)
    g.box(1.1, .1, .07, .12, .5, .22, "black", bevel=.01)                                                                                              # 24-pin
    for i in range(8): g.cyl(-.95 + i * .12, 1.05, .07, .035, .1, "metal_light", seg=8)                                                               # capacitors
    for i in range(4): g.box(.8 + i * .14, -1.0, .07, .1, .2, .06, "led_red", bevel=.005) if False else g.box(.8 + i * .14, -1.0, .07, .1, .2, .05, "black", bevel=.005)
    exp(m, "Products", "board")

def os_panel():
    m = Model("os_panel"); g = m.g()
    g.cyl(0, 0, 0, .55, .08, "metal_dark", seg=14, bevel=.02); g.box(0, 0, .08, .16, .1, .5, "metal_dark", bevel=.02)
    g.box(0, 0, .55, 2.3, .12, 1.45, "deep_navy", bevel=.07)
    m.anim("screen_os", (0, 0, 0)).quad(0, -.065, 1.28, 2.1, 1.25, "-Y", 1, 1)
    for i, c in enumerate(("dept_blue", "dept_purple", "dept_orange", "dept_cyan")): g.box(-.7 + (i % 2) * .5, -.075, 1.15 + (i // 2) * .5, .42, .02, .42, c, bevel=.03)
    exp(m, "Products", "os_panel")

# ---------------- standalone props ----------------
def standalone(name, builder, folder="Props"):
    sfm.reset(); m = Model(name); builder(m); exp(m, folder, name)

def p_monitor(m): pr.monitor(m, 0, 0, 0, 0, w=.9, h=.55)
def p_workstation(m): pr.workstation(m, 0, 0, 0, "dept_blue", dual=True)
def p_rack(m): pr.server_rack(m, 0, 0)
def p_bench(m):
    pr.lab_bench(m, 0, 0, w=2.6); pr.microscope(m, -.7, 0, .69); pr.scope(m, .3, 0, .69); pr.beaker(m, .95, .1, .69); pr.beaker(m, 1.1, -.1, .69, "dept_purple", .26)
def p_robot(m):
    pr.robot_arm(m, "r1", 0, .0)
def p_shelf(m): pr.shelf(m, 0, 0, 0, w=1.55, seed=1)
def p_desk(m):
    pr.desk(m, 0, 0, 0); pr.chair(m, 0, -.85, 0, "dept_blue")
def p_conveyor(m): pr.conveyor(m, "a", 0, 0, 4.0)
def p_printer(m): pr.printer3d(m, 0, 0)
def p_press(m): pr.press_machine(m, "p1", 0, 0)
def p_pallet(m):
    pr.pallet(m, 0, 0); [m.g().box(0, 0, .14 + k * .3, .7, .7, .3, "dept_orange" if k % 2 else "wood", bevel=.03) for k in range(3)]
def p_packing(m):
    g = m.g(); g.box(0, 0, 0, 2.0, .9, .6, "warm_white", bevel=.03); g.box(0, 0, .6, 2.08, .96, .06, "metal_dark", bevel=.02)
    for i in range(4): g.box(-.5 + i * .3, 0, .66, .26, .38, .22 + .04 * (i % 2), "dept_orange" if i % 2 else "dept_cyan", bevel=.02)
def p_plant(m): pr.plant(m, 0, 0)
def p_item_box(m):
    g = m.g(); g.box(0, 0, 0, .5, .4, .32, "wood", bevel=.03); g.box(0, 0, .31, .52, .09, .02, "dept_orange", bevel=0); g.box(0, 0, 0, .52, .09, .32, "dept_orange", bevel=.0) if False else None
def p_item_chip(m):
    g = m.g(); g.box(0, 0, 0, .36, .36, .04, "pcb_green", bevel=.01); g.box(0, 0, .04, .22, .22, .05, "metal_light", bevel=.015)

# ---------------- outdoor decor + cars ----------------
def kiosk():
    m = Model("kiosk"); g = m.g()
    g.box(0, 0, 0, 2.4, 1.6, .9, "warm_white", bevel=.06); g.box(0, 0, .9, 2.6, 1.8, .08, "dept_cyan", bevel=.03); g.box(0, -.6, .4, 2.0, .06, .4, "glass_cyan", bevel=.02)
    for sx in (-1.15, 1.15): g.box(sx, -.7, .9, .08, .08, 1.0, "steel_gray", bevel=.01)
    g.box(0, -.85, 1.9, 2.6, 1.5, .08, "dept_orange", bevel=.03); g.box(0, -.85, 1.85, 2.6, 1.5, .03, "warm_white", bevel=0)
    for i in range(5): g.box(-1.0 + i * .5, -1.62, 1.88, .28, .02, .06, "warm_white", bevel=0)
    g.cyl(.9, .2, .98, .1, .28, "dept_green", seg=8); g.cyl(.55, .2, .98, .08, .22, "chrome", seg=8)
    exp(m, "Environments", "kiosk")

def umbrella_table():
    m = Model("umbrella_table"); g = m.g()
    g.cyl(0, 0, 0, .55, .06, "metal_dark", seg=12); g.cyl(0, 0, .06, .05, .75, "metal_dark", seg=6); g.cyl(0, 0, .8, .6, .05, "warm_white", seg=12, bevel=.01)
    g.cyl(0, 0, .85, .04, 1.2, "chrome", seg=6); g.cyl(0, 0, 1.9, 1.35, .3, "dept_cyan", seg=10, r2=.1, rz=0)
    for a in (0, 120, 240): g.box(math.cos(math.radians(a)) * .95, math.sin(math.radians(a)) * .95, 0, .4, .4, .42, "dept_blue", bevel=.04)
    exp(m, "Environments", "umbrella_table")

def bike_rack():
    m = Model("bike_rack"); g = m.g()
    for i in range(4): g.cyl(-.6 + i * .4, 0, 0, .04, .5, "steel_gray", seg=6); g.cyl(-.6 + i * .4, 0, .5, .04, .5, "steel_gray", seg=6, rx=90, anchor="c") if False else None
    g.box(0, 0, 0, 1.8, .05, .04, "steel_gray", bevel=.01); g.box(0, 0, .5, 1.8, .05, .04, "steel_gray", bevel=.01)
    exp(m, "Environments", "bike_rack")

def bus_stop():
    m = Model("bus_stop"); g = m.g()
    g.box(0, 0, 0, 3.0, 1.0, .12, "concrete", bevel=.03)
    for sx in (-1.3, 1.3): g.box(sx, .35, .12, .08, .08, 1.9, "metal_dark", bevel=.01)
    g.box(0, .1, 2.02, 3.0, 1.1, .1, "warm_white", bevel=.04); g.box(0, .1, 2.12, 3.0, 1.1, .04, "dept_cyan", bevel=.01); g.box(0, .38, .6, 2.6, .05, 1.3, "glass_cyan", bevel=.01)
    g.box(-.9, .1, .12, 1.2, .35, .06, "wood", bevel=.02); g.box(1.25, -.35, .12, .08, .08, 1.9, "metal_dark", bevel=.01); g.box(1.25, -.35, 1.6, .5, .05, .42, "dept_blue", bevel=.02)
    exp(m, "Environments", "bus_stop")

def fountain():
    m = Model("fountain"); g = m.g()
    g.cyl(0, 0, 0, 1.6, .3, "concrete", seg=16, bevel=.04); g.cyl(0, 0, .3, 1.4, .08, "glass_cyan", seg=16); g.cyl(0, 0, .3, .35, .8, "concrete", seg=10); g.cyl(0, 0, 1.1, .8, .12, "concrete", seg=14, r2=.5); g.cyl(0, 0, 1.22, .66, .05, "glass_cyan", seg=14)
    g.cyl(0, 0, 1.27, .08, 1.0, "glass_cyan", seg=8, r2=.02)
    exp(m, "Environments", "fountain")

def car(col, name):
    m = Model(name); g = m.g()
    g.box(0, 0, .28, 2.3, 1.05, .42, col, bevel=.1); g.box(-.1, 0, .66, 1.2, .95, .36, "glass_cyan", bevel=.09); g.box(-.1, 0, .64, 1.3, .98, .06, col, bevel=.02)
    for sx in (-.75, .75):
        for sy in (-.52, .52): g.cyl(sx, sy, .22, .22, .16, "rubber", seg=10, rx=90, anchor="c", bevel=.02)
    g.box(1.13, .3, .45, .05, .24, .1, "window_warm", bevel=.01); g.box(1.13, -.3, .45, .05, .24, .1, "window_warm", bevel=.01); g.box(-1.13, .3, .45, .05, .24, .1, "led_red", bevel=.01); g.box(-1.13, -.3, .45, .05, .24, .1, "led_red", bevel=.01)
    exp(m, "Environments", name)

def tree_c():
    m = Model("tree_c"); g = m.g(); g.cyl(0, 0, 0, .2, 1.4, "trunk", seg=7, r2=.14)
    for x, y, z, r, c in ((0, 0, 2.4, 1.1, "natural_green"), (.7, .3, 2.1, .75, "grass_dark"), (-.6, -.3, 2.0, .8, "natural_green"), (.1, -.5, 3.0, .7, "grass_dark")): g.ball(x, y, z, r, c, seg=8)
    exp(m, "Environments", "tree_c")

def flower_bed():
    m = Model("flower_bed"); g = m.g(); g.box(0, 0, 0, 2.0, .8, .2, "concrete", bevel=.04); g.box(0, 0, .2, 1.84, .64, .06, "trunk", bevel=0)
    for i in range(8):
        x = -.78 + i * .22; g.ball(x, ((i % 2) - .5) * .3, .34, .11, ["dept_orange", "dept_purple", "red", "yellow"][i % 4], seg=5); g.cyl(x, ((i % 2) - .5) * .3, .22, .015, .12, "natural_green", seg=4)
    exp(m, "Environments", "flower_bed")

if __name__ == "__main__":
    for fn in (ram, ssd, battery, board, os_panel, kiosk, umbrella_table, bike_rack, bus_stop, fountain, tree_c, flower_bed): sfm.reset(); fn()
    sfm.reset(); car("dept_blue", "car_blue"); sfm.reset(); car("red", "car_red"); sfm.reset(); car("warm_white", "car_white")
    for name, b in (("monitor", p_monitor), ("workstation", p_workstation), ("server_rack", p_rack), ("lab_bench", p_bench), ("assembly_robot", p_robot), ("storage_shelf", p_shelf), ("office_desk", p_desk), ("conveyor_segment", p_conveyor),
                    ("printer3d", p_printer), ("press_machine", p_press), ("pallet_crates", p_pallet), ("packing_station", p_packing), ("plant", p_plant), ("item_box", p_item_box), ("item_chip", p_item_chip)): standalone(name, b)
