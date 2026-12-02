"""Phase 5 models: city life and the wider industry. Cafe, gym, billboard, delivery drone, wafer fab, port crane + containers,
app-store campus, Gulugulu tower, court house, protest crowd. Spinning rotors are named fan_* parts, screens are screen_*."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, name, sub="Buildings"): m.export(os.path.join(OUT, sub, name + ".fbx"))

def cafe():
    m = Model("cafe"); g = m.g(); w, d, h = 6.0, 4.6, 3.0
    g.box(0, 0, 0, w + .6, d + .6, .18, "concrete", bevel=.05); g.box(0, 0, .18, w, d, h - .18, "warm_white", bevel=.08); g.box(0, 0, h, w + .3, d + .3, .16, "dept_orange", bevel=.04)
    g.box(0, -d / 2 - .02, .6, w - .8, .1, 1.8, "glass_cyan", bevel=.02); g.box(0, -d / 2 - .06, .5, 1.1, .14, 2.2, "wood_dark", bevel=.03)                       # shop window + door
    for i in range(7): g.box(-w / 2 + .4 + i * (w - .8) / 6, -d / 2 - .55, 2.3, .8, 1.0, .06, "red" if i % 2 == 0 else "warm_white", bevel=.01, rx=-14)            # striped awning
    g.text("CAFE", 0, -d / 2 - .1, 2.65, size=.5, depth=.04, mat="dept_orange", rx=90)
    for x in (-2.0, 2.0):
        g.cyl(x, -d / 2 - 1.5, 0, .5, .05, "steel_gray", seg=10); g.cyl(x, -d / 2 - 1.5, .05, .05, .7, "steel_gray", seg=6); g.cyl(x, -d / 2 - 1.5, .75, .45, .04, "wood", seg=10)
        g.cyl(x, -d / 2 - 1.5, .8, .03, 1.5, "steel_gray", seg=6); g.cyl(x, -d / 2 - 1.5, 2.1, 1.0, .3, "dept_orange", seg=10, r2=.1)
    g.box(w / 2 - .6, d / 2 - .5, h + .16, .5, .5, .8, "steel_gray", bevel=.03); g.cyl(w / 2 - .6, d / 2 - .5, h + .96, .15, .5, "warm_white", seg=8)           # chimney with steam
    exp(m, "cafe")

def gym():
    m = Model("gym"); g = m.g(); w, d, h = 7.0, 5.0, 3.4
    g.box(0, 0, 0, w + .6, d + .6, .18, "concrete", bevel=.05); g.box(0, 0, .18, w, d, h - .18, "warm_white", bevel=.08); g.box(0, 0, h, w + .3, d + .3, .18, "dept_green", bevel=.04)
    g.box(0, -d / 2 - .02, .6, w - 1.0, .1, 2.0, "glass_cyan", bevel=.02)
    for i in range(5): g.box(-w / 2 + .7 + i * (w - 1.4) / 4, -d / 2 - .05, .6, .1, .14, 2.0, "steel_gray", bevel=.01)
    g.text("GYM", 0, -d / 2 - .1, 2.9, size=.55, depth=.04, mat="dept_green", rx=90)
    for dx in (-2.4, 2.4): g.box(dx, -d / 2 - 1.2, 0, 1.4, .5, .1, "rubber", bevel=.02); g.cyl(dx, -d / 2 - 1.2, .1, .08, 1.0, "chrome", seg=6, ry=90)
    g.cyl(-1.0, -d / 2 - 1.2, .1, .3, .12, "metal_dark", seg=10); g.cyl(1.0, -d / 2 - 1.2, .1, .3, .12, "metal_dark", seg=10)                               # plates
    exp(m, "gym")

def billboard():
    m = Model("billboard"); g = m.g()
    for x in (-2.2, 2.2): g.box(x, 0, 0, .35, .35, 5.6, "steel_gray", bevel=.04)
    g.box(0, 0, 4.9, 7.2, .5, 3.4, "metal_dark", bevel=.05); g.box(0, 0, 1.4, 6.6, .16, .16, "steel_gray", bevel=.02)
    m.anim("screen_ad", (0, 0, 0)).quad(0, -.27, 6.6, 6.7, 3.0, "-Y", 1, 1)
    g.box(0, -.3, 4.95, 6.9, .06, .12, "dept_cyan", bevel=0); g.box(0, -.3, 8.2, 6.9, .06, .12, "dept_cyan", bevel=0)
    exp(m, "billboard", "Props")

def drone():
    m = Model("drone"); g = m.g(); g.box(0, 0, 0, .9, .9, .25, "warm_white", bevel=.06); g.box(0, 0, -.3, .5, .5, .3, "wood", bevel=.03)                   # body + parcel
    for i, (x, y) in enumerate(((.7, .7), (-.7, .7), (.7, -.7), (-.7, -.7))):
        g.box(x / 2, y / 2, .1, .12, .12, .06, "metal_dark", bevel=.01, rz=45); g.cyl(x, y, .08, .08, .08, "metal_dark", seg=8)
        f = m.anim("fan_%d" % i, (x, y, .18)); f.box(x, y, .18, .9, .09, .025, "steel_gray", bevel=.005); f.box(x, y, .18, .09, .9, .025, "steel_gray", bevel=.005)
    g.box(0, -.5, .1, .15, .02, .08, "led_green", bevel=0)
    exp(m, "drone", "Props")

def wafer_fab():
    m = Model("wafer_fab"); g = m.g(); w, d, h = 12.0, 8.0, 3.6
    g.box(0, 0, 0, w + .6, d + .6, .2, "concrete", bevel=.05); g.box(0, 0, .2, w, d, h, "warm_white", bevel=.1); g.box(0, 0, h + .2, w + .3, d + .3, .2, "dept_purple", bevel=.05)
    g.box(0, -d / 2 - .02, .9, w - 1.4, .1, 1.6, "glass_cyan", bevel=.02)                                                                                   # cleanroom viewing window
    for i in range(4): g.box(-4.2 + i * 2.8, -d / 2 - .1, .9, .1, .16, 1.6, "steel_gray", bevel=.01)
    for i in range(6): g.box(-5 + i * 2.0, d / 2 + 1.2, .2, 1.6, 1.4, 1.1, "metal_light", bevel=.05); f = m.anim("fan_f%d" % i, (-5 + i * 2.0, d / 2 + 1.2, 1.3)); f.cyl(-5 + i * 2.0, d / 2 + 1.2, 1.3, .55, .06, "steel_gray", seg=10); f.box(-5 + i * 2.0, d / 2 + 1.2, 1.36, 1.0, .12, .04, "metal_dark", bevel=0)
    g.cyl(w / 2 + 1.2, -1.0, .2, .9, 3.2, "metal_light", seg=14); g.cyl(w / 2 + 1.2, -1.0, 3.4, .95, .08, "dept_purple", seg=14)                                 # ultrapure water tank
    g.cyl(0, -d / 2 - 1.4, .2, 1.2, .05, "dept_cyan", seg=24); g.ball(0, -d / 2 - 1.4, .6, .8, "silver" if False else "chrome", sz=.12, seg=16)           # wafer showpiece disc
    g.text("SILICON FAB", 0, -d / 2 - .1, 3.0, size=.5, depth=.04, mat="dept_purple", rx=90); exp(m, "wafer_fab")

def port_crane():
    m = Model("port_crane"); g = m.g(); g.box(0, 0, 0, 14.0, 7.0, .14, "concrete_dark", bevel=.05)
    for x in (-3.2, 3.2):
        for y in (-1.4, 1.4): g.box(x, y, .14, .35, .35, 6.4, "dept_orange", bevel=.04)
    g.box(0, 0, 6.5, 8.6, 3.6, .35, "dept_orange", bevel=.05); g.box(0, 0, 6.85, 8.0, .5, .4, "steel_gray", bevel=.03); g.box(4.0, 0, 6.7, 7.0, .6, .3, "steel_gray", bevel=.03)   # gantry + boom
    g.box(5.0, 0, 5.0, .08, .08, 1.9, "black", bevel=0); g.box(5.0, 0, 4.4, 2.4, 1.0, .9, "red", bevel=.03)                                                    # hoisted container
    for r, (c, mat) in enumerate((("red", "red"), ("dept_blue", "dept_blue"), ("yellow", "yellow"))):
        g.box(-5.0, -2.4 + r * 1.35, .14, 2.4, 1.2, .9, mat, bevel=.03); g.box(-5.0, -2.4 + r * 1.35, 1.04, 2.4, 1.2, .9, ("dept_cyan", "dept_orange", "dept_green")[r], bevel=.03)
    g.box(-1.0, -3.0, .14, 5.0, 1.0, .1, "asphalt", bevel=0); exp(m, "port_crane")

def app_store():
    m = Model("app_store"); g = m.g(); w, d, h = 9.0, 6.0, 4.0
    g.box(0, 0, 0, w + .6, d + .6, .2, "concrete", bevel=.05); g.box(0, 0, .2, w, d, h, "warm_white", bevel=.1); g.box(0, 0, h + .2, w + .4, d + .4, .2, "dept_blue", bevel=.05)
    g.box(0, -d / 2 - .02, .5, w - 1.2, .1, 2.8, "glass_cyan", bevel=.02)
    for i in range(6): g.box(-w / 2 + .6 + i * (w - 1.2) / 5, -d / 2 - .06, .5, .1, .14, 2.8, "steel_gray", bevel=.01)
    m.anim("screen_store", (0, 0, 0)).quad(0, -d / 2 - .2, 3.3, 3.0, 1.2, "-Y", 1, 1)
    g.text("APP STORE", 0, -d / 2 - .12, 3.7, size=.5, depth=.04, mat="dept_blue", rx=90)
    for i in range(3): g.box(-2.6 + i * 2.6, -d / 2 - 1.4, .2, 1.4, .8, .9, "dept_blue", bevel=.04); g.box(-2.6 + i * 2.6, -d / 2 - 1.4, 1.1, 1.1, .6, .06, "screen_dark", bevel=.01)   # developer desks
    exp(m, "app_store")

def gulugulu_tower():
    m = Model("gulugulu_tower"); g = m.g(); g.box(0, 0, 0, 6.0, 6.0, .3, "concrete_dark", bevel=.08)
    g.box(0, 0, .3, 4.6, 4.6, 9.0, "warm_white", bevel=.12); g.box(0, 0, 9.3, 3.4, 3.4, 4.0, "glass_cyan", bevel=.1); g.box(0, 0, 13.3, 2.2, 2.2, 3.0, "warm_white", bevel=.1); g.cyl(0, 0, 16.3, .08, 1.4, "steel_gray", seg=6)
    for i, mat in enumerate(("dept_blue", "red", "yellow", "dept_green")): g.box(-1.5 + i * 1.0, -2.32, 4.6, .8, .06, .8, mat, bevel=.02)                          # four-colour logo parody
    for z in range(3, 13, 2): g.box(0, 0, z + .3, 4.8, 4.8, .12, "steel_gray", bevel=.02)
    g.text("GULUGULU", 0, -2.35, 7.2, size=.62, depth=.04, mat="deep_navy", rx=90); exp(m, "gulugulu_tower")

def court():
    m = Model("court"); g = m.g(); w, d = 7.0, 4.6
    g.box(0, 0, 0, w + 1.0, d + 1.0, .22, "concrete", bevel=.05)
    for i in range(4): g.box(0, -d / 2 - .1 - i * .15, .22 + i * .1, w + .6 - i * .3, .3, .12, "concrete", bevel=.02)                                           # steps
    g.box(0, 0, .6, w - 1.0, d - .6, 3.0, "warm_white", bevel=.08)
    for i in range(6): g.cyl(-w / 2 + .8 + i * (w - 1.6) / 5, -d / 2 + .1, .6, .26, 3.0, "concrete", seg=10)
    g.box(0, -d / 2 + .1, 3.6, w + .2, .8, .4, "concrete", bevel=.04); g.poly([(-w / 2 - .1, 0), (w / 2 + .1, 0), (0, 1.5)], .6, 0, -d / 2 + .1, 4.0, "concrete_dark", rz=0)
    g.box(0, 0, 3.6, 1.0, 1.0, .2, "gold", bevel=.02); g.cyl(0, 0, 3.8, .45, .5, "gold", seg=10, r2=.2); g.box(0, -d / 2 + .12, 3.0, .9, .1, .5, "gold", bevel=.02)
    exp(m, "court")

def protest_crowd():
    m = Model("protest_crowd"); g = m.g(); skins = ("skin1", "skin2", "skin3"); shirts = ("red", "dept_blue", "yellow", "dept_green", "dept_purple", "dept_orange")
    n = 0
    for r in range(2):
        for i in range(5):
            x = -2.2 + i * 1.1 + (.5 if r else 0); y = r * 1.0; s = skins[(i + r) % 3]
            g.box(x, y, 0, .3, .2, .8, "pants", bevel=.02); g.box(x, y, .8, .4, .28, .6, shirts[(i * 2 + r) % 6], bevel=.04); g.ball(x, y, 1.55, .17, s, seg=6)
            g.box(x + .26, y, 1.0, .1, .1, .6, s, bevel=.01, ry=-20)
            a = m.anim("sign_%d" % n, (x + .3, y, 1.3)); a.box(x + .3, y, 1.3, .06, .06, .9, "wood_dark", bevel=0); a.box(x + .3, y, 2.0, .9, .05, .55, "warm_white" if (i + r) % 2 else "yellow", bevel=.01); a.box(x + .3, y - .03, 2.12, .55, .03, .1, "red", bevel=0); n += 1
    exp(m, "protest_crowd", "Props")

if __name__ == "__main__":
    for fn in (cafe, gym, billboard, drone, wafer_fab, port_crane, app_store, gulugulu_tower, court, protest_crowd): sfm.reset(); fn()
