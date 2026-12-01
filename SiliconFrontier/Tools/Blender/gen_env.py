import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))

def exp(m, name): m.export(os.path.join(OUT, "Environments", name + ".fbx"))

def plot_plaza():
    m = Model("plot_plaza"); g = m.g(); g.box(0, 0, 0, 16, 16, .22, "sidewalk", bevel=.05); g.box(0, 0, .22, 15.4, 15.4, .02, "concrete", bevel=.01)
    for i in range(-3, 4): g.box(i * 2.2, 0, .24, .04, 15.4, .01, "sidewalk", bevel=0); g.box(0, i * 2.2, .24, 15.4, .04, .01, "sidewalk", bevel=0)
    exp(m, "plot_plaza")

def plot_grass():
    m = Model("plot_grass"); g = m.g(); g.box(0, 0, 0, 16, 16, .22, "sidewalk", bevel=.05); g.box(0, 0, .22, 15.2, 15.2, .08, "grass", bevel=.06)
    for x, y, w, d in ((-4, 3, 4, 3), (4, -3, 5, 3), (3, 5, 3, 2), (-5, -4, 3, 3)): g.box(x, y, .3, w, d, .015, "grass_dark", bevel=.01)
    exp(m, "plot_grass")

def road_straight():
    m = Model("road_straight"); g = m.g(); g.box(0, 0, 0, 4, 4, .16, "asphalt", bevel=.03); g.box(0, 0, .16, 2.0, .16, .01, "road_line", bevel=0)
    g.box(0, 1.95, .0, 4, .1, .2, "concrete", bevel=.02); g.box(0, -1.95, .0, 4, .1, .2, "concrete", bevel=.02); exp(m, "road_straight")

def road_cross():
    m = Model("road_cross"); g = m.g(); g.box(0, 0, 0, 4, 4, .16, "asphalt", bevel=.03)
    for i in range(-1, 2): g.box(i * .9, 1.4, .16, .5, 1.0, .01, "road_line", bevel=0); g.box(1.4, i * .9, .16, 1.0, .5, .01, "road_line", bevel=0) if False else None
    exp(m, "road_cross")

def tree_a():
    m = Model("tree_a"); g = m.g(); g.cyl(0, 0, 0, .16, 1.1, "trunk", seg=7, r2=.12); g.ball(0, 0, 1.7, .85, "natural_green", sz=1.05, seg=8); g.ball(.35, .1, 2.25, .55, "grass_dark", seg=7); g.ball(-.35, -.1, 1.45, .5, "grass_dark", seg=7); exp(m, "tree_a")

def tree_b():
    m = Model("tree_b"); g = m.g(); g.cyl(0, 0, 0, .14, .7, "trunk", seg=7)
    for i, (r, z) in enumerate(((.95, .6), (.75, 1.3), (.52, 1.9))): g.cyl(0, 0, z, r, .85, "natural_green" if i != 1 else "grass_dark", seg=8, r2=.05)
    exp(m, "tree_b")

def bush():
    m = Model("bush"); g = m.g(); g.ball(0, 0, .3, .5, "grass_dark", sz=.7, seg=7); g.ball(.35, .1, .25, .35, "natural_green", sz=.7, seg=6); exp(m, "bush")

def bench():
    m = Model("bench"); g = m.g()
    for sx in (-.6, .6): g.box(sx, 0, 0, .1, .5, .38, "metal_dark", bevel=.015)
    g.box(0, 0, .38, 1.5, .5, .07, "wood", bevel=.02); g.box(0, .24, .55, 1.5, .07, .35, "wood", bevel=.02); exp(m, "bench")

def lamp():
    m = Model("lamp"); g = m.g(); g.cyl(0, 0, 0, .14, .14, "metal_dark", seg=8); g.cyl(0, 0, .14, .05, 2.2, "metal_dark", seg=7)
    g.box(.28, 0, 2.3, .65, .08, .06, "metal_dark", bevel=.01); g.box(.55, 0, 2.22, .28, .2, .08, "window_warm", bevel=.02); exp(m, "lamp")

def planter():
    m = Model("planter"); g = m.g(); g.box(0, 0, 0, 1.3, .7, .38, "warm_white", bevel=.05); g.box(0, 0, .38, 1.18, .58, .05, "trunk", bevel=0)
    g.ball(-.3, 0, .62, .3, "natural_green", seg=6); g.ball(.25, .05, .7, .36, "grass_dark", seg=6); g.ball(0, -.1, .85, .2, "dept_green", seg=6); exp(m, "planter")

def sign_company():
    m = Model("sign_company"); g = m.g(); g.box(0, 0, 0, 3.6, .5, .3, "concrete_dark", bevel=.05); g.box(0, 0, .3, 3.2, .34, 1.6, "deep_navy", bevel=.06)
    g.box(0, -.18, .5, 3.0, .03, .02, "dept_cyan", bevel=0); g.text("SILICON", 0, -.2, 1.35, size=.5, depth=.05, mat="warm_white", rx=90); g.text("FRONTIER", 0, -.2, .85, size=.5, depth=.05, mat="logo_cyan", rx=90); exp(m, "sign_company")

def van(col="warm_white", name="van"):
    m = Model(name); g = m.g(); g.box(0, 0, .3, 2.3, 1.1, .75, col, bevel=.1); g.box(.55, 0, .75, 1.0, 1.02, .5, "glass_cyan", bevel=.06); g.box(-.4, 0, .3, 1.4, 1.12, .12, "dept_cyan", bevel=.02)
    for sx in (-.75, .75):
        for sy in (-.58, .58): g.cyl(sx, sy, .22, .22, .16, "rubber", seg=10, rx=90, anchor="c", bevel=.02)
    g.box(1.16, 0, .45, .04, .9, .1, "metal_dark", bevel=.01); exp(m, name)

def pond():
    m = Model("pond"); g = m.g(); g.cyl(0, 0, 0, 2.2, .12, "concrete", seg=14, bevel=.02); g.cyl(0, 0, .1, 1.9, .06, "glass_cyan", seg=14)
    g.cyl(0, 0, .12, .25, .4, "concrete", seg=8); g.cyl(0, 0, .5, .08, .5, "chrome", seg=8, r2=.04); exp(m, "pond")

def base_island():
    m = Model("base_island"); g = m.g(); g.box(0, 0, -.7, 70, 50, .7, "concrete_dark", bevel=.25); g.box(0, 0, -.02, 69, 49, .04, "slate_blue", bevel=.1); exp(m, "base_island")

def pedestal():
    m = Model("pedestal"); g = m.g(); g.cyl(0, 0, 0, 1.7, .22, "concrete", seg=24, bevel=.04); g.cyl(0, 0, .22, 1.45, .14, "warm_white", seg=24, bevel=.03); g.cyl(0, 0, .36, 1.5, .03, "dept_cyan", seg=24); exp(m, "pedestal")

if __name__ == "__main__":
    for fn in (plot_plaza, plot_grass, road_straight, road_cross, base_island, pedestal, tree_a, tree_b, bush, bench, lamp, planter, sign_company, van, pond): sfm.reset(); fn()
