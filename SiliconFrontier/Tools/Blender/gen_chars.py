import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm
from sfm import Model
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))

def worker(name, shirt, skin, hair, hairstyle=0):
    m = Model(name); g = m.g()
    g.box(0, 0, .3, .17 * 2.2, .22, .4, shirt, bevel=.06)                                   # torso
    g.box(0, 0, .2, .34, .2, .16, "pants", bevel=.05)                                       # hips
    g.ball(0, 0, .82, .19, skin, sz=1.0, seg=8)                                              # head
    g.ball(0, .02, .88, .205, hair, sz=.85, seg=8) if hairstyle == 0 else g.box(0, .03, .9, .4, .38, .14, hair, bevel=.05)
    g.box(-.07, -.17, .84, .04, .02, .04, "hair_dark", bevel=0); g.box(.07, -.17, .84, .04, .02, .04, "hair_dark", bevel=0)   # eyes
    for sx, key in ((-1, "arm_l"), (1, "arm_r")):
        a = m.anim(key, (sx * .24, 0, .66)); a.box(sx * .24, 0, .36, .1, .1, .32, shirt, bevel=.03); a.ball(sx * .24, 0, .34, .06, skin, seg=5)
    for sx, key in ((-1, "leg_l"), (1, "leg_r")):
        l = m.anim(key, (sx * .09, 0, .22)); l.box(sx * .09, 0, .06, .13, .13, .2, "pants", bevel=.03); l.box(sx * .09, -.03, 0, .15, .24, .07, "shoe", bevel=.025)
    m.export(os.path.join(OUT, "Characters", name + ".fbx"))

if __name__ == "__main__":
    for nm, sh, sk, hr, hs in (("worker_blue", "dept_blue", "skin1", "hair_brown", 0), ("worker_purple", "dept_purple", "skin2", "hair_dark", 1), ("worker_orange", "dept_orange", "skin3", "hair_dark", 0),
                               ("worker_cyan", "dept_cyan", "skin1", "hair_blond", 1), ("worker_green", "dept_green", "skin2", "hair_brown", 0)):
        sfm.reset(); worker(nm, sh, sk, hr, hs)
