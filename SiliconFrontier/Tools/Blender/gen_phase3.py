"""Phase 3 models: rival corporate towers (5 accent variants), AI datacenter, expo hall, AI accelerator module."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
import gen_buildings as gb
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, folder, name): m.export(os.path.join(OUT, folder, name + ".fbx"))

def rival_tower(i, accent):
    m = Model("rival_tower_%d" % i); g = m.g()
    g.box(0, 0, 0, 6.0, 6.0, .3, "concrete", bevel=.06); g.box(0, 0, .3, 4.6, 4.6, 1.0, "warm_white", bevel=.05); g.box(0, -2.31, .5, 3.0, .08, .8, "glass_cyan", bevel=.02)
    top = gb.facade(g, 0, 0, 1.3, 3.8, 3.8, 8, 1.0)
    g.box(0, 0, top, 2.6, 2.6, .5, accent, bevel=.04); g.box(0, 0, top + .5, 2.8, 2.8, .1, "concrete", bevel=.03); g.cyl(.8, .8, top + .6, .06, 1.1, "chrome", seg=6)
    g.box(0, -1.93, 6.2, 2.4, .1, .7, accent, bevel=.03); g.box(0, -1.95, 6.2, 1.9, .06, .4, "warm_white", bevel=.01)     # company sign block
    exp(m, "Buildings", "rival_tower_%d" % i)

def datacenter():
    m = Model("datacenter"); w, d, h = 11.0, 9.0, 2.7; pr.shell(m, w, d, h, "dept_cyan", "floor_cyan"); g = m.g()
    for row, y in enumerate((2.6, .6)):
        for i in range(7): pr.server_rack(m, -4.0 + i * 1.15, y, 0 if row == 0 else 0)
    for i in range(7): pr.server_rack(m, -4.0 + i * 1.15, -2.2, 180)
    g.box(0, 1.6, .27, 8.6, .9, .012, "dept_cyan", bevel=0); g.box(0, -.7, .27, 8.6, .9, .012, "red", bevel=0)                  # cold / hot aisle floor markings
    for i in range(3): g.box(-3 + i * 3, -3.7, 0, 1.4, .9, 1.5, "warm_white", bevel=.05); g.box(-3 + i * 3, -3.7, 1.5, 1.4, .9, .06, "metal_dark", bevel=.02)       # power cabinets
    for i in range(3):                                                                                                             # rooftop-style cooling units behind the hall, fans spin
        cx = -3.2 + i * 3.2; g.box(cx, d / 2 + 1.3, 0, 2.2, 1.6, 1.0, "metal_light", bevel=.05)
        f = m.anim("fan_c%d" % i, (cx, d / 2 + 1.3, 1.02)); f.cyl(cx, d / 2 + 1.3, 1.02, .22, .06, "steel_gray", seg=10)
        for b in range(6): a = b * 60; f.box(cx + math.cos(math.radians(a)) * .42, d / 2 + 1.3 + math.sin(math.radians(a)) * .42, 1.02, .8, .22, .04, "metal_dark", bevel=.01, rz=a + 25)
    g.text("AI DATACENTER", 0, d / 2 - .34, 2.0, size=.32, depth=.03, mat="dept_cyan", rx=90)
    exp(m, "Buildings", "datacenter")

def expo_hall():
    m = Model("expo_hall"); w, d, h = 15.0, 10.0, 3.0; pr.shell(m, w, d, h, "dept_cyan", "floor_light", trim_every=3.0); g = m.g()
    g.box(0, d / 2 - 1.3, .27, 6.0, 2.0, .45, "metal_dark", bevel=.04); g.box(0, d / 2 - 1.3, .72, 6.0, 2.0, .06, "dept_cyan", bevel=.01)                      # stage
    m.anim("screen_x", (0, 0, 0)).quad(0, d / 2 - .45, 1.9, 5.2, 1.7, "-Y", 1, 1); g.box(0, d / 2 - .4, 1.82, 5.4, .06, 1.84, "black", bevel=.02)
    cols = ["dept_blue", "dept_purple", "dept_orange", "dept_green", "dept_cyan", "red"]
    for i in range(6):
        bx = -5.6 + i * 2.25; by = -1.2 if i % 2 == 0 else -3.2
        g.box(bx, by, .27, 1.7, 1.0, .12, "warm_white", bevel=.03); g.box(bx, by + .5, .39, 1.7, .08, 1.6, cols[i], bevel=.03); g.box(bx, by - .1, .39, 1.0, .5, .6, "warm_white", bevel=.03); g.box(bx, by - .1, .99, 1.1, .6, .05, "metal_dark", bevel=.01)
        m.anim("led_g", (0, 0, 0)).box(bx + .7, by - .45, .8, .05, .03, .05, "led_green", bevel=0)
    for i in range(4): g.box(-4.5 + i * 3.0, -d / 2 + 1.0, 2.55, 2.0, .06, .9, cols[i], bevel=.02)                                                            # hanging banners
    g.text("TECH EXPO", 0, d / 2 - .34, 2.55, size=.4, depth=.03, mat="dept_cyan", rx=90)
    exp(m, "Buildings", "expo_hall")

def ai_accelerator():
    m = Model("ai_accelerator"); g = m.g()
    g.box(0, 0, 0, 2.2, 2.2, .08, "pcb_green", bevel=.03)
    g.box(0, 0, .08, 1.0, 1.0, .1, "deep_navy", bevel=.02); g.box(0, 0, .18, .8, .8, .012, "steel_gray", bevel=0)
    for k in range(-2, 3): g.box(0, k * .14, .192, .7, .02, .006, "dept_cyan", bevel=0)
    for sx in (-1, 1):
        for sy in (-.55, 0, .55): g.box(sx * .88, sy, .08, .56, .44, .14, "metal_dark", bevel=.02); g.box(sx * .88, sy, .22, .56, .44, .012, "metal_light", bevel=0)    # six HBM stacks
    g.box(0, 0, .08, 2.0, 2.0, .0, "metal_light", bevel=0) if False else None
    for i in range(10): g.box(-.9 + i * .2, -1.05, .0, .1, .12, .06, "gold", bevel=.004)                                                                              # OAM edge connector
    for i in range(8): g.box(-.95 + i * .27, .95, .08, .12, .12, .1, "metal_dark", bevel=.02)                                                                          # power inductors
    g.box(0, 0, .22, .22, .22, .01, "logo_cyan", bevel=0)
    exp(m, "Products", "ai_accelerator")

if __name__ == "__main__":
    for i, a in enumerate(("dept_orange", "dept_purple", "dept_cyan", "dept_green", "dept_blue")): sfm.reset(); rival_tower(i, a)
    sfm.reset(); datacenter(); sfm.reset(); expo_hall(); sfm.reset(); ai_accelerator()
