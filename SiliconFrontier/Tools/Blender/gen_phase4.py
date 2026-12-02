"""Phase 4 models: AI infrastructure district. Datacenter halls (small, hyperscale) and the plants that feed them
(solar field, gas turbines, SMR nuclear plant, grid substation, liquid chiller plant). Spinning fans are named fan_* parts."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, name): m.export(os.path.join(OUT, "Buildings", name + ".fbx"))

def fan(m, key, cx, cy, z, r=.42, blades=6):
    f = m.anim(key, (cx, cy, z)); f.cyl(cx, cy, z, .2, .06, "steel_gray", seg=10)
    for b in range(blades): a = b * 360 / blades; f.box(cx + math.cos(math.radians(a)) * r, cy + math.sin(math.radians(a)) * r, z, .8 * r / .42, .22, .04, "metal_dark", bevel=.01, rz=a + 25)

def rack_lite(m, x, y, rz=0):
    g = m.g(); g.box(x, y, 0, .68, .7, 1.65, "metal_dark", bevel=.03, rz=rz); fx, fy = pr.L(x, y, rz, 0, -.357); g.box(fx, fy, .2, .56, .02, 1.25, "black", bevel=.008, rz=rz)
    lx, ly = pr.L(x, y, rz, -.2, -.372); m.anim("led_g", (0, 0, 0)).box(lx, ly, .26, .035, .02, .035, "led_green", bevel=0, rz=rz)

def dc_small():
    m = Model("dc_small"); w, d, h = 7.0, 6.0, 2.5; pr.shell(m, w, d, h, "dept_cyan", "floor_cyan"); g = m.g()
    for i in range(4): pr.server_rack(m, -2.1 + i * 1.15, 1.7, 0); pr.server_rack(m, -2.1 + i * 1.15, -.5, 180)
    g.box(0, .6, .27, 5.2, .8, .012, "dept_cyan", bevel=0)
    g.box(-2.2, -2.2, 0, 1.2, .8, 1.4, "warm_white", bevel=.05); g.box(-.8, -2.2, 0, 1.2, .8, 1.4, "warm_white", bevel=.05)
    for i in range(2):
        cx = -1.4 + i * 2.8; g.box(cx, d / 2 + 1.1, 0, 2.0, 1.4, .9, "metal_light", bevel=.05); fan(m, "fan_s%d" % i, cx, d / 2 + 1.1, .92)
    g.text("AI DC", 0, d / 2 - .34, 1.9, size=.3, depth=.03, mat="dept_cyan", rx=90); exp(m, "dc_small")

def dc_large():
    m = Model("dc_large"); w, d, h = 16.0, 12.0, 3.2; pr.shell(m, w, d, h, "dept_cyan", "floor_cyan", trim_every=2.6); g = m.g()
    for row, y in enumerate((4.2, 2.0, -.2)):
        for i in range(12): (pr.server_rack if row == 0 else rack_lite)(m, -6.3 + i * 1.15, y, 0 if row < 2 else 180)
    for i in range(12): rack_lite(m, -6.3 + i * 1.15, -2.4, 0)
    g.box(0, 3.1, .27, 14, .9, .012, "dept_cyan", bevel=0); g.box(0, .9, .27, 14, .9, .012, "red", bevel=0); g.box(0, -1.3, .27, 14, .9, .012, "dept_cyan", bevel=0)
    for i in range(6): g.box(-6 + i * 2.4, -4.6, 0, 1.6, .9, 1.7, "warm_white", bevel=.05); g.box(-6 + i * 2.4, -4.6, 1.7, 1.6, .9, .06, "metal_dark", bevel=.02)
    for i in range(5):
        cx = -6.4 + i * 3.2; g.box(cx, d / 2 + 1.5, 0, 2.6, 2.0, 1.2, "metal_light", bevel=.05); fan(m, "fan_L%d" % i, cx, d / 2 + 1.5, 1.22, .55)
    for i in range(3): g.box(w / 2 + 1.0, -3.5 + i * 3.4, 0, 1.4, 1.6, 1.9, "steel_gray", bevel=.05); g.box(w / 2 + 1.0, -3.5 + i * 3.4, 1.9, 1.5, 1.7, .08, "yellow", bevel=.02)   # on-site transformers
    g.text("HYPERSCALE AI CAMPUS", 0, d / 2 - .34, 2.5, size=.34, depth=.03, mat="dept_cyan", rx=90); exp(m, "dc_large")

def solar_array():
    m = Model("solar_array"); g = m.g(); g.box(0, 0, 0, 12.0, 9.0, .12, "concrete_dark", bevel=.05)
    for r in range(4):
        for c in range(6):
            x = -5.0 + c * 2.0; y = -3.2 + r * 2.1
            g.box(x, y, .12, .12, .12, .5, "steel_gray", bevel=.01); g.box(x, y, .62, 1.8, 1.3, .06, "slate_blue", bevel=.02, rx=-28)
            g.box(x, y + .04, .66, 1.7, .02, .01, "screen_cyan", bevel=0, rx=-28)
    g.box(5.2, 3.4, .12, 1.4, 1.0, .9, "warm_white", bevel=.05); g.box(5.2, 3.4, 1.02, 1.5, 1.1, .05, "led_green", bevel=.01)                   # battery storage
    g.box(3.6, 3.4, .12, 1.4, 1.0, .9, "warm_white", bevel=.05); g.box(3.6, 3.4, 1.02, 1.5, 1.1, .05, "led_green", bevel=.01); exp(m, "solar_array")

def gas_plant():
    m = Model("gas_plant"); g = m.g(); g.box(0, 0, 0, 12.0, 8.0, .14, "concrete", bevel=.05)
    for i in range(3):
        x = -3.6 + i * 3.6; g.box(x, 0, .14, 2.8, 5.0, 1.8, "metal_light", bevel=.08); g.cyl(x, -1.6, 1.94, .7, 1.3, "steel_gray", seg=12); g.box(x, 1.2, 1.94, 1.8, 2.0, .6, "metal_dark", bevel=.05)
        g.cyl(x + .9, 2.0, .14, .35, 4.4, "steel_gray", seg=10); g.cyl(x + .9, 2.0, 4.5, .4, .08, "red", seg=10)                       # exhaust stack with red band
        fan(m, "fan_g%d" % i, x, -1.6, 3.26, .5)
    g.cyl(-5.0, -3.2, .14, 1.1, 1.7, "warm_white", seg=14); g.cyl(-5.0, -3.2, 1.84, 1.1, .06, "yellow", seg=14); g.box(0, -3.4, .14, 9.0, .18, .18, "yellow", bevel=.03)   # fuel tank + pipe
    exp(m, "gas_plant")

def smr_plant():
    m = Model("smr_plant"); g = m.g(); g.box(0, 0, 0, 12.0, 9.0, .14, "concrete", bevel=.05)
    g.box(-2.8, 0, .14, 5.0, 5.0, 2.4, "warm_white", bevel=.1); g.cyl(-2.8, 0, 2.54, 2.0, 1.0, "warm_white", seg=18, r2=1.4); g.ball(-2.8, 0, 3.5, 1.4, "metal_light", sz=.7, seg=14)   # containment dome
    g.box(-2.8, -2.55, .6, 2.4, .08, 1.2, "dept_green", bevel=.02); g.text("SMR", -2.8, -2.6, 1.6, size=.4, depth=.03, mat="logo_cyan", rx=90)
    g.box(2.2, 2.4, .14, 3.2, 2.2, 2.0, "metal_light", bevel=.06); g.box(2.2, -2.4, .14, 3.2, 2.0, 1.4, "steel_gray", bevel=.05)               # turbine hall + control
    for i in range(2):
        cx = 4.2; cy = -3.0 + i * 5.2; g.cyl(cx, cy, .14, 1.0, 3.2, "concrete_dark", seg=16, r2=.65); fan(m, "fan_n%d" % i, cx, cy, 3.4, .45)   # cooling towers
    exp(m, "smr_plant")

def substation():
    m = Model("substation"); g = m.g(); g.box(0, 0, 0, 8.0, 6.0, .12, "concrete_dark", bevel=.04)
    for i in range(3):
        x = -2.4 + i * 2.4; g.box(x, -.6, .12, 1.5, 1.3, 1.5, "steel_gray", bevel=.05); g.box(x, -.6, 1.62, 1.6, 1.4, .08, "yellow", bevel=.02)
        for k in range(3): g.cyl(x - .45 + k * .45, -.6, 1.7, .08, .7, "warm_white", seg=6)
    for sx in (-3.6, 3.6): g.box(sx, 2.2, .12, .22, .22, 5.0, "steel_gray", bevel=.02); g.box(sx, 2.2, 4.6, .22, 1.8, .14, "steel_gray", bevel=.02); g.box(sx, 2.2, 5.0, .22, 1.2, .1, "steel_gray", bevel=.02)   # pylons
    g.box(0, 2.2, 4.9, 7.2, .04, .04, "metal_dark", bevel=0); g.box(1.2, -2.2, .12, 2.2, 1.2, 1.1, "warm_white", bevel=.05); exp(m, "substation")

def chiller_plant():
    m = Model("chiller_plant"); g = m.g(); g.box(0, 0, 0, 7.0, 5.0, .12, "concrete", bevel=.04)
    for i in range(2):
        x = -1.9 + i * 3.8; g.box(x, 0, .12, 3.0, 3.0, 2.0, "metal_light", bevel=.06); g.box(x, 0, 2.12, 3.1, 3.1, .08, "dept_cyan", bevel=.02); fan(m, "fan_c%d" % i, x, 0, 2.2, .7)
    g.cyl(0, -2.0, .12, .5, 1.6, "glass_cyan", seg=12); g.box(0, -2.0, 1.2, 7.0, .14, .14, "dept_cyan", bevel=.02); exp(m, "chiller_plant")

if __name__ == "__main__":
    for fn in (dc_small, dc_large, solar_array, gas_plant, smr_plant, substation, chiller_plant): sfm.reset(); fn()
