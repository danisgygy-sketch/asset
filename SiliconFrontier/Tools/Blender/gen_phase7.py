"""Phase 7 models: visible cause and effect for a tycoon. Shoppers queue when a product sells, a stock exchange appears after the IPO,
a university feeds hiring, a cell tower marks the platform, plus parking and EV charging. Characters keep arm/leg parts."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm, props as pr
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))
def exp(m, name, sub): m.export(os.path.join(OUT, sub, name + ".fbx"))

def shoppers():
    m = Model("shopper_queue"); g = m.g(); shirts = ("red", "dept_blue", "yellow", "dept_green", "dept_purple", "dept_orange", "dept_cyan", "warm_white"); skins = ("skin1", "skin2", "skin3")
    g.box(0, -.4, 0, 6.0, .12, .5, "concrete_dark", bevel=.03)                                                    # rope line
    for i in range(7): g.cyl(-2.9 + i, -.4, 0, .05, .9, "steel_gray", seg=6)
    for i in range(7):
        x = -2.7 + i * .9; y = .3 + (i % 2) * .1
        g.box(x, y, 0, .3, .2, .8, "pants", bevel=.02); g.box(x, y, .8, .4, .28, .6, shirts[i % 8], bevel=.04); g.ball(x, y, 1.55, .17, skins[i % 3], seg=6)
        g.box(x + .26, y - .08, .55, .22, .14, .28, "warm_white" if i % 2 else "red", bevel=.02)                      # shopping bag
    g.box(0, 1.3, 0, 5.4, .4, 1.1, "dept_cyan", bevel=.06); g.box(0, 1.1, 1.1, 5.6, .7, .08, "yellow", bevel=.02)     # shop counter
    exp(m, "shopper_queue", "Props")

def stock_exchange():
    m = Model("stock_exchange"); g = m.g(); w, d, h = 8.0, 6.0, 4.0
    g.box(0, 0, 0, w + 1.0, d + 1.0, .22, "concrete", bevel=.05)
    for i in range(5): g.box(0, -d / 2 - .2 - i * .16, .22, w * .6 - i * .3, .28, .08 + i * .06, "concrete", bevel=.02)
    g.box(0, 0, .22, w, d, h, "warm_white", bevel=.1); g.poly([(-w / 2 - .2, 0), (w / 2 + .2, 0), (0, 1.8)], .5, 0, -d / 2 - .1, h + .22, "concrete_dark")
    for i in range(6): g.cyl(-w / 2 + .9 + i * (w - 1.8) / 5, -d / 2 - .55, .22, .26, h - .2, "concrete", seg=10)
    m.anim("screen_tick", (0, 0, 0)).quad(0, -d / 2 - 1.1, h + 1.5, 4.2, .6, "-Y", 1, 1)
    g.box(0, -d / 2 - 1.0, h + 1.4, 4.4, .12, .8, "black", bevel=.02); g.text("EXCHANGE", 0, -d / 2 - 1.06, h + 1.9, size=.5, depth=.03, mat="dept_green", rx=90)
    g.cyl(0, 0, h + .3, .2, 2.2, "steel_gray", seg=6); g.box(.6, 0, h + 2.2, 1.0, .06, .5, "dept_green", bevel=0); exp(m, "stock_exchange", "Buildings")

def university():
    m = Model("university"); g = m.g(); w, d, h = 10.0, 6.0, 3.4
    g.box(0, 0, 0, w + .8, d + .8, .2, "concrete", bevel=.05); g.box(0, 0, .2, w, d, h, "floor_orange", bevel=.1); g.box(0, 0, h + .2, w + .3, d + .3, .2, "dept_orange", bevel=.05)
    g.box(0, -d / 2 - .02, .8, w - 1.6, .1, 2.0, "glass_cyan", bevel=.02)
    g.box(0, 0, h + .4, 3.0, 3.0, 1.6, "floor_orange", bevel=.08); g.poly([(-1.8, -1.8), (1.8, -1.8), (0, 1.8)], .1, 0, 0, h + 2.0, "dept_orange")   # clock tower base + roof
    g.cyl(0, -1.55, h + .9, .35, .06, "warm_white", seg=14, rx=90); g.text("UNIVERSITY", 0, -d / 2 - .1, 2.6, size=.45, depth=.04, mat="dept_orange", rx=90)
    for i in range(3): g.cyl(-3.4 + i * 3.4, -d / 2 - 1.8, 0, .6, .1, "grass", seg=10); g.ball(-3.4 + i * 3.4, -d / 2 - 1.8, 1.2, .55, "natural_green", sz=1.2, seg=8)
    exp(m, "university", "Buildings")

def cell_tower():
    m = Model("cell_tower"); g = m.g(); g.box(0, 0, 0, 2.2, 2.2, .2, "concrete_dark", bevel=.04)
    for sx in (-1, 1):
        for sy in (-1, 1): g.box(sx * .45, sy * .45, .2, .12, .12, 8.5, "steel_gray", bevel=.01)
    for z in (1.5, 3.0, 4.5, 6.0, 7.5): g.box(0, 0, z, 1.0, 1.0, .06, "steel_gray", bevel=0); g.box(0, 0, z, .06, 1.0, .06, "red" if z > 7 else "steel_gray", bevel=0, rz=45)
    for a in (0, 120, 240): g.box(math.cos(math.radians(a)) * .7, math.sin(math.radians(a)) * .7, 8.0, .35, .12, 1.0, "warm_white", bevel=.02, rz=a)
    g.ball(0, 0, 8.9, .15, "led_red", seg=6); g.box(1.4, 0, .2, 1.0, 1.0, 1.0, "metal_dark", bevel=.04); exp(m, "cell_tower", "Buildings")

def parking_garage():
    m = Model("parking_garage"); g = m.g(); w, d = 9.0, 5.0
    g.box(0, 0, 0, w, d, .2, "concrete_dark", bevel=.04)
    for lv in range(3): g.box(0, 0, .2 + lv * 1.5, w, d, .22, "concrete", bevel=.03); g.box(0, -d / 2 + .1, .42 + lv * 1.5, w, .12, .7, "concrete_dark", bevel=.02)
    for x in (-w / 2 + .2, 0, w / 2 - .2):
        for y in (-d / 2 + .2, d / 2 - .2): g.box(x, y, .2, .3, .3, 4.5, "concrete", bevel=.03)
    for lv in range(3):
        for i in range(4): g.box(-3.2 + i * 2.1, 0, .42 + lv * 1.5, 1.5, 3.2, .02, "road_line", bevel=0)
        g.box(-3.0 + lv * 2.5, 0, .44 + lv * 1.5, 1.4, .8, .45, ("dept_blue", "red", "dept_green")[lv], bevel=.08)
    g.text("P", 0, -d / 2 - .02, 4.1, size=.9, depth=.04, mat="dept_blue", rx=90); exp(m, "parking_garage", "Buildings")

def ev_charger():
    m = Model("ev_charger"); g = m.g()
    for x in (-.9, .9): g.box(x, 0, 0, .45, .35, 1.4, "warm_white", bevel=.05); g.box(x, -.19, .9, .3, .02, .4, "screen_dark", bevel=0); g.box(x, -.19, .5, .12, .03, .12, "led_green", bevel=0); g.cyl(x + .3, 0, 1.0, .03, .4, "black", seg=6)
    g.box(0, 0, 0, 2.6, 1.0, .06, "concrete_dark", bevel=.02); exp(m, "ev_charger", "Props")

if __name__ == "__main__":
    for fn in (shoppers, stock_exchange, university, cell_tower, parking_garage, ev_charger): sfm.reset(); fn()
