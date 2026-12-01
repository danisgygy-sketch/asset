import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sfm
from sfm import Model, G
from mathutils import Matrix
OUT = os.environ.get("SF_OUT", os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Models")))

def xform(g, m):
    import bmesh; bmesh.ops.transform(g.bm, matrix=m, verts=list(g.bm.verts))

def fan(m, key, x, y, z, r, blades=7, hub="steel_gray", blade="metal_dark"):
    g = m.anim(key, (x, y, z))
    g.cyl(x, y, z, r * .26, .05, hub, seg=10)
    for i in range(blades):
        a = i * 360 / blades
        import math as mm
        cx, cy = x + mm.cos(mm.radians(a)) * r * .5, y + mm.sin(mm.radians(a)) * r * .5
        g.box(cx, cy, z, r * .62, r * .2, .025, blade, bevel=.008, rz=a + 28, anchor="b")
    return g

def cpu():
    m = Model("cpu"); g = m.g()
    g.box(0, 0, 0, 1.2, 1.2, .07, "pcb_green", bevel=.02)
    g.box(-.5, -.5, .07, .12, .12, .006, "gold", bevel=.004, rz=45)                      # pin-1 marker
    for i in range(-2, 3):                                                                 # edge contact pads
        for s in (-1, 1):
            g.box(i * .18, s * .53, .07, .08, .05, .008, "gold", bevel=.004); g.box(s * .53, i * .18, .07, .05, .08, .008, "gold", bevel=.004)
    g.box(0, .385, .07, .86, .1, .1, "metal_light", bevel=.025); g.box(0, -.385, .07, .86, .1, .1, "metal_light", bevel=.025)   # IHS frame
    g.box(-.385, 0, .07, .1, .66, .1, "metal_light", bevel=.025); g.box(.385, 0, .07, .1, .66, .1, "metal_light", bevel=.025)
    g.box(0, 0, .07, .62, .62, .05, "deep_navy", bevel=.015)                                # exposed die
    for i in range(-3, 4): g.box(0, i * .075, .12, .5, .018, .006, "dept_cyan", bevel=0)    # die circuit lines
    g.box(0, 0, .12, .1, .5, .006, "steel_gray", bevel=0)
    for i in range(-3, 4):                                                                  # SMD capacitors
        g.box(i * .12, .52 - .02 * (abs(i) % 2), .07, .06, .1, .035, "concrete_dark", bevel=.008); g.box(i * .12, -.52 + .02 * (abs(i) % 2), .07, .06, .1, .035, "concrete_dark", bevel=.008)
    m.export(os.path.join(OUT, "Products", "cpu.fbx"))

def gpu():
    m = Model("gpu"); g = m.g()
    g.box(0, 0, 0, 2.2, .9, .03, "metal_light", bevel=.01)                                    # backplate
    g.box(0, 0, .03, 2.2, .86, .05, "pcb_green", bevel=.01)                                   # PCB
    g.box(0, 0, .08, 2.06, .96, .3, "metal_dark", bevel=.05)                                  # shroud
    g.box(0, -.3, .38, 1.9, .12, .02, "dept_cyan", bevel=.005)                                # accent stripe
    g.box(0, .47, .1, 1.9, .03, .22, "deep_navy", bevel=.01)
    for fx in (-.62, .62):                                                                    # fan bays + fans
        g.cyl(fx, .05, .37, .4, .02, "black", seg=14); g.cyl(fx, .05, .385, .42, .015, "deep_navy", seg=14, r2=.38)
        fan(m, "fan_%d" % (1 if fx < 0 else 2), fx, .05, .39, .4)
    for i in range(9): g.box(1.13, -.36 + i * .09, .09, .08, .045, .28, "metal_light", bevel=.006)   # heatsink fins at the end
    g.box(-1.12, 0, 0, .04, .9, .62, "steel_gray", bevel=.01)                                 # I/O bracket
    for i in range(3): g.box(-1.14, -.28 + i * .28, .3, .03, .2, .07, "black", bevel=.01)     # DP / HDMI ports
    g.box(-1.14, .3, .08, .03, .22, .22, "concrete_dark", bevel=.005)
    g.box(.2, -.5, -.0, 1.1, .1, .1, "gold", bevel=.008); g.box(-.28, -.5, -.0, .08, .1, .1, "black", bevel=.004)   # PCIe edge connector
    g.box(.55, .3, .38, .35, .16, .12, "black", bevel=.015)                                     # power connector
    for i in range(3): g.box(.45 + i * .1, .3, .5, .05, .1, .015, "yellow", bevel=.003)
    g.box(.9, .47, .22, .12, .02, .1, "logo_cyan", bevel=.004)
    m.export(os.path.join(OUT, "Products", "gpu.fbx"))

def laptop():
    m = Model("laptop"); g = m.g()
    g.box(0, 0, 0, 2.2, 1.5, .09, "metal_light", bevel=.04)                                   # chassis
    g.box(0, .12, .09, 1.96, .78, .012, "black", bevel=.01)                                    # keyboard well
    for r in range(4):
        for c in range(13):
            w = 0.135
            g.box(-.85 + c * .1415, .38 - r * .15 + .08 - .08, .1, w, .115, .035, "deep_navy", bevel=.012) if r < 3 or c < 2 or c > 10 else None
    g.box(0, -.07, .1, 1.1, .115, .035, "deep_navy", bevel=.012)                               # space bar
    g.box(0, -.55, .09, .72, .42, .008, "slate_blue", bevel=.012)                              # trackpad
    for sx in (-.95, .95): g.cyl(sx, .74, .1, .06, .22, "steel_gray", seg=8, ry=90, anchor="c")   # hinges
    g.box(-1.05, -.4, .0, .02, .3, .015, "led_green", bevel=0) if False else None
    for i in range(3): g.box(1.101, -.2 + i * .14, .035, .01, .08, .02, "black", bevel=.004)  # ports
    lid = m.anim("lid", (0, .74, .1)); body = G()
    lid.box(0, .74, .1, 2.2, .06, 1.42, "metal_light", bevel=.04, anchor="b")                  # lid shell (vertical, rotated later)
    lid.box(0, .705, .1, 2.12, .02, 1.34, "black", bevel=.02)                                   # bezel
    lid.cyl(0, .78, .8, .13, .01, "chrome", seg=12, rx=90, anchor="c")                         # back logo disc
    lid.cyl(0, .68, 1.46, .02, .01, "black", seg=8, rx=90, anchor="c")                          # webcam
    xform(lid, Matrix.Translation((0, .74, .1)) @ Matrix.Rotation(math.radians(-18), 4, 'X') @ Matrix.Translation((0, -.74, -.1)))
    sc = m.anim("screen_lid", (0, .74, .1)); sc.box(0, .69, .12, 2.0, .01, 1.22, "screen_cyan", bevel=0, uv="cube")
    xform(sc, Matrix.Translation((0, .74, .1)) @ Matrix.Rotation(math.radians(-18), 4, 'X') @ Matrix.Translation((0, -.74, -.1)))
    m.export(os.path.join(OUT, "Products", "laptop.fbx"))

def phone():
    m = Model("phone"); g = m.g()
    g.box(0, 0, 0, .52, .075, 1.08, "metal_light", bevel=.07)                                 # frame
    g.box(0, .036, .03, .47, .01, 1.02, "deep_navy", bevel=.04)                                # back glass
    g.box(-.12, .05, .76, .24, .02, .24, "black", bevel=.04)                                   # camera module
    for i, (lx, lz) in enumerate(((-.17, .83), (-.17, .69), (-.07, .76))): g.cyl(lx, .066, lz, .045, .014, "metal_dark", seg=10, rx=90, anchor="c"); g.cyl(lx, .074, lz, .028, .006, "screen_dark", seg=8, rx=90, anchor="c")
    g.cyl(-.07, .066, .85, .014, .008, "yellow", seg=6, rx=90, anchor="c")                      # flash
    g.cyl(0, .043, .58, .05, .006, "chrome", seg=12, rx=90, anchor="c")                         # logo
    g.box(.265, 0, .74, .02, .035, .15, "steel_gray", bevel=.006); g.box(.265, 0, .54, .02, .035, .1, "steel_gray", bevel=.006); g.box(.265, 0, .4, .02, .035, .1, "steel_gray", bevel=.006)   # buttons
    for i in range(5): g.box(-.09 + i * .035, -.03, .0, .015, .03, .012, "black", bevel=0)      # speaker slits
    g.box(0, -.0, -.0, .08, .04, .014, "black", bevel=.004)                                    # USB-C
    s = m.anim("screen_phone", (0, 0, .54)); s.box(0, -.034, .03, .47, .012, 1.02, "screen_blue", bevel=0, uv="cube")
    g.box(0, -.04, .99, .06, .02, .016, "black", bevel=.007)                                    # punch hole / speaker
    m.export(os.path.join(OUT, "Products", "phone.fbx"))

if __name__ == "__main__":
    sfm.reset(); cpu(); sfm.reset(); gpu(); sfm.reset(); laptop(); sfm.reset(); phone()
