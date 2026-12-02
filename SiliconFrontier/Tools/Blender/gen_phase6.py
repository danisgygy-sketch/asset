"""Phase 6 models: people, ecosystem devices and landmarks. Museum of products, wind turbines, ground station, quantum lab,
founder statue, food truck, hot-air balloon, bus, EV, plus the watch / earbuds / tablet / AR glasses / router shown in the app store.
Spinning parts are named fan_*; screens screen_*; characters keep arm_l/arm_r/leg_l/leg_r so the campus can animate them."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
import gen_chars
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, name, sub): m.export(os.path.join(OUT, sub, name + ".fbx"))

# ---------- people ----------
def people():
    for nm, sh, sk, hr, hs, co, ht in (("worker_ceo", "deep_navy", "skin2", "hair_dark", 0, False, False), ("worker_courier", "red", "skin3", "hair_dark", 1, False, True), ("worker_chef", "warm_white", "skin1", "hair_brown", 0, True, False)):
        sfm.reset(); gen_chars.worker(nm, sh, sk, hr, hs, co, ht)

# ---------- devices (app store, museum, showcase) ----------
def smartwatch():
    m = Model("smartwatch"); g = m.g(); g.box(0, 0, .32, .56, .56, .16, "metal_dark", bevel=.08); g.box(0, 0, .48, .46, .46, .02, "screen_dark", bevel=.04)
    m.anim("screen_w", (0, 0, 0)).quad(0, 0, .5, .4, .4, "+Z" if False else "-Y", 1, 1) if False else None
    g.box(0, -.01, .49, .34, .34, .012, "screen_cyan", bevel=.02)
    for s in (-1, 1): g.box(0, s * .5, .3, .32, .5, .06, "rubber", bevel=.03); g.box(0, s * .78, .3, .34, .08, .06, "dept_cyan", bevel=.02)
    g.cyl(.34, 0, .36, .05, .08, "chrome", seg=8, ry=90); exp(m, "smartwatch", "Products")

def earbuds():
    m = Model("earbuds"); g = m.g(); g.box(0, 0, 0, .9, .6, .34, "warm_white", bevel=.12); g.box(0, 0, .34, .92, .62, .08, "metal_light", bevel=.04); g.box(0, -.31, .12, .2, .02, .08, "led_green", bevel=0)
    for s in (-1, 1): g.ball(s * .55, .1, .22, .13, "warm_white", seg=8); g.box(s * .55, .1, .0, .07, .07, .22, "warm_white", bevel=.02)
    exp(m, "earbuds", "Products")

def tablet():
    m = Model("tablet"); g = m.g(); g.box(0, 0, 0, 1.5, 1.05, .08, "metal_light", bevel=.05); g.box(0, 0, .08, 1.38, .93, .012, "screen_dark", bevel=.03)
    m.anim("screen_t", (0, 0, 0)).quad(0, 0, .095, 1.3, .85, "+Z" if False else "-Y", 1, 1) if False else None
    g.box(0, 0, .09, 1.3, .85, .01, "screen_blue", bevel=.02); g.cyl(.72, 0, .05, .025, .04, "black", seg=6); exp(m, "tablet", "Products")

def ar_glasses():
    m = Model("ar_glasses"); g = m.g(); g.box(0, 0, .4, 1.5, .1, .5, "black", bevel=.1)
    for s in (-1, 1): g.box(s * .4, -.06, .4, .5, .03, .36, "glass_cyan", bevel=.06); g.box(s * .8, .5, .4, .06, 1.0, .08, "black", bevel=.02); g.box(s * .78, 1.0, .32, .08, .1, .16, "dept_cyan", bevel=.02)
    g.box(0, -.05, .55, .1, .04, .05, "led_green", bevel=0); exp(m, "ar_glasses", "Products")

def router():
    m = Model("router"); g = m.g(); g.box(0, 0, 0, 1.0, .7, .14, "warm_white", bevel=.05); g.box(0, -.36, .05, .5, .02, .04, "led_green", bevel=0)
    for i in range(3): g.cyl(-.35 + i * .35, .25, .14, .035, .8, "black", seg=6)
    exp(m, "router", "Products")

# ---------- landmarks ----------
def museum():
    m = Model("museum"); g = m.g(); w, d, h = 9.0, 6.0, 4.2
    g.box(0, 0, 0, w + 1.0, d + 1.0, .22, "concrete", bevel=.05)
    for i in range(4): g.box(0, -d / 2 - .2 - i * .18, .22, w * .5 - i * .3, .3, .1 + i * .08, "concrete", bevel=.02)
    g.box(0, 0, .22, w, d, h, "warm_white", bevel=.1); g.box(0, 0, h + .22, w + .5, d + .5, .25, "dept_purple", bevel=.05)
    g.box(0, -d / 2 - .02, .9, w - 2.4, .1, 2.4, "glass_cyan", bevel=.02)
    for i in range(5): g.cyl(-w / 2 + .9 + i * (w - 1.8) / 4, -d / 2 - .45, .22, .24, h - .2, "concrete", seg=10)
    g.box(0, -d / 2 - .55, h + .05, w - .6, .5, .3, "concrete", bevel=.05)
    for i, mat in enumerate(("dept_cyan", "dept_orange", "dept_green")): g.box(-2 + i * 2, -d / 2 - 1.5, .22, .9, .9, .5, "concrete", bevel=.03); g.ball(-2 + i * 2, -d / 2 - 1.5, .9, .3, mat, seg=8)
    g.text("MUSEUM OF TECH", 0, -d / 2 - .9, 3.3, size=.45, depth=.04, mat="dept_purple", rx=90); exp(m, "museum", "Buildings")

def wind_turbine():
    m = Model("wind_turbine"); g = m.g(); g.cyl(0, 0, 0, .9, .3, "concrete_dark", seg=10); g.cyl(0, 0, .3, .35, 6.0, "warm_white", seg=10, r2=.2); g.box(0, -.1, 6.1, .8, 1.5, .8, "warm_white", bevel=.1)
    f = m.anim("fan_t", (0, -.9, 6.5))
    for i in range(3): a = i * 120; f.box(math.sin(math.radians(a)) * 1.5, -.9, 6.5 + math.cos(math.radians(a)) * 1.5, .14, .06, 3.0, "warm_white", bevel=.02, ry=-a)
    f.ball(0, -.9, 6.5, .22, "dept_green", seg=8); exp(m, "wind_turbine", "Buildings")

def ground_station():
    m = Model("ground_station"); g = m.g(); g.box(0, 0, 0, 7.0, 6.0, .14, "concrete", bevel=.05); g.box(-1.8, -1.2, .14, 2.4, 2.0, 1.6, "warm_white", bevel=.08); g.box(-1.8, -1.2, 1.74, 2.6, 2.2, .12, "dept_blue", bevel=.03)
    f = m.anim("fan_dish", (1.6, .8, 1.2)); f.cyl(1.6, .8, 1.2, 1.5, .18, "metal_light", seg=16, r2=.4); f.cyl(1.6, .8, 1.38, 1.3, .06, "chrome", seg=16, r2=.3); f.box(1.6, .8, 1.5, .08, .08, 1.2, "steel_gray", bevel=0)
    g.cyl(1.6, .8, .14, .3, 1.1, "steel_gray", seg=8); g.box(2.4, -1.4, .14, 1.4, .8, .9, "metal_dark", bevel=.04); g.box(2.4, -1.45, 1.04, 1.5, .85, .05, "led_orange", bevel=.01); exp(m, "ground_station", "Buildings")

def quantum_lab():
    m = Model("quantum_lab"); g = m.g(); w, d, h = 8.0, 6.0, 3.6
    g.box(0, 0, 0, w + .6, d + .6, .2, "concrete", bevel=.05); g.box(0, 0, .2, w, d, h, "deep_navy", bevel=.1); g.box(0, 0, h + .2, w + .3, d + .3, .2, "dept_purple", bevel=.05)
    g.box(0, -d / 2 - .02, .8, w - 1.6, .1, 2.0, "glass_cyan", bevel=.02)
    for i in range(3):
        cx = -2.2 + i * 2.2; g.cyl(cx, 0, .2, .55, .5, "metal_light", seg=12); g.cyl(cx, 0, .7, .35, 2.2, "chrome", seg=12, r2=.18); g.ball(cx, 0, 3.0, .26, "dept_cyan", seg=8)
    f = m.anim("fan_q", (0, 0, h + .4)); f.cyl(0, 0, h + .4, 1.0, .08, "dept_cyan", seg=16); f.cyl(0, 0, h + .48, .5, .08, "white" if False else "warm_white", seg=12)
    g.text("QUANTUM LAB", 0, -d / 2 - .1, 3.0, size=.42, depth=.04, mat="dept_cyan", rx=90); exp(m, "quantum_lab", "Buildings")

def statue():
    m = Model("statue"); g = m.g(); g.cyl(0, 0, 0, 1.0, .5, "concrete", seg=12, r2=.8); g.box(0, 0, .5, 1.1, 1.1, .6, "concrete_dark", bevel=.05)
    g.box(0, 0, 1.1, .5, .3, .8, "gold", bevel=.08); g.ball(0, 0, 2.0, .22, "gold", seg=8); g.box(.4, 0, 1.55, .12, .12, .6, "gold", bevel=.03, ry=-30); g.box(0, -.2, 1.0, .9, .05, .2, "dept_cyan", bevel=0)
    exp(m, "statue", "Environments")

def food_truck():
    m = Model("food_truck"); g = m.g(); g.box(0, 0, .35, 3.2, 1.6, 1.5, "dept_orange", bevel=.1); g.box(1.3, 0, .35, 1.2, 1.5, 1.0, "warm_white", bevel=.08); g.box(1.55, 0, 1.0, .6, 1.4, .5, "glass_cyan", bevel=.04)
    g.box(-.3, -.82, 1.0, 1.7, .05, .7, "black", bevel=.02); g.box(-.3, -.95, 1.55, 2.0, .6, .06, "red", bevel=.01, rx=-12)
    for x in (-1.0, 1.0): g.cyl(x, -.78, .3, .35, .25, "rubber", seg=10, rx=90); g.cyl(x, .78, .3, .35, .25, "rubber", seg=10, rx=90)
    g.text("TACOS", -.3, -.84, 1.9, size=.3, depth=.03, mat="warm_white", rx=90); exp(m, "food_truck", "Environments")

def balloon():
    m = Model("hot_air_balloon"); g = m.g(); g.ball(0, 0, 3.0, 1.6, "dept_cyan", sz=1.2, seg=12); g.ball(0, 0, 3.0, 1.62, "dept_orange", sx=.35, sz=1.2, seg=10); g.box(0, 0, .5, .8, .8, .5, "wood", bevel=.04)
    for sx in (-1, 1):
        for sy in (-1, 1): g.box(sx * .35, sy * .35, 1.0, .03, .03, 1.5, "steel_gray", bevel=0)
    exp(m, "hot_air_balloon", "Props")

def bus():
    m = Model("bus"); g = m.g(); g.box(0, 0, .3, 4.6, 1.5, 1.5, "dept_cyan", bevel=.12); g.box(0, 0, .85, 4.5, 1.52, .55, "glass_cyan", bevel=.05); g.box(0, 0, 1.85, 4.4, 1.4, .06, "warm_white", bevel=.02)
    for x in (-1.4, 1.4):
        for y in (-.7, .7): g.cyl(x, y, .3, .32, .22, "rubber", seg=10, rx=90)
    g.box(2.28, 0, .6, .04, 1.2, .3, "led_orange", bevel=0); exp(m, "bus", "Environments")

def ev_car():
    m = Model("ev_car"); g = m.g(); g.box(0, 0, .3, 3.2, 1.5, .55, "dept_green", bevel=.12); g.box(.1, 0, .85, 1.8, 1.3, .5, "glass_cyan", bevel=.1)
    for x in (-1.0, 1.0):
        for y in (-.7, .7): g.cyl(x, y, .3, .3, .22, "rubber", seg=10, rx=90)
    g.box(1.6, 0, .6, .05, 1.0, .1, "led_green", bevel=0); exp(m, "ev_car", "Environments")

if __name__ == "__main__":
    people()
    for fn in (smartwatch, earbuds, tablet, ar_glasses, router, museum, wind_turbine, ground_station, quantum_lab, statue, food_truck, balloon, bus, ev_car): sfm.reset(); fn()
