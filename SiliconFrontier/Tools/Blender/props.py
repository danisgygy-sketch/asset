"""Reusable props. Every function adds geometry to a Model (static parts to m.g(), animated parts to named groups).
Chunky stylised proportions: character 1.0 tall, desk 1.4x0.7, server rack 1.6 tall, conveyor 0.55 high."""
import math
import sfm

def _cs(rz):
    a = math.radians(rz); return math.cos(a), math.sin(a)

def L(x, y, rz, ox, oy):
    """Local offset (ox right, oy back) -> world, for a prop rotated rz about Z. Local front is -Y."""
    c, s = _cs(rz); return x + ox * c - oy * s, y + ox * s + oy * c

FACE = ["-Y", "+X", "+Y", "-X"]
def face(rz): return FACE[int(round(rz / 90.0)) % 4]
def fo(rz, d):
    return {"-Y": (0, -d), "+X": (d, 0), "+Y": (0, d), "-X": (-d, 0)}[face(rz)]

def desk(m, x, y, rz=0, w=1.5, d=.75, top="wood", leg="metal_dark"):
    g = m.g(); g.box(x, y, .6, w, d, .07, top, bevel=.025, rz=rz)
    for ox in (-w / 2 + .1, w / 2 - .1):
        for oy in (-d / 2 + .08, d / 2 - .08): lx, ly = L(x, y, rz, ox, oy); g.box(lx, ly, 0, .08, .08, .6, leg, bevel=.01, rz=rz)

def monitor(m, x, y, z, rz=0, w=.62, h=.38, key="screen_a"):
    g = m.g(); g.cyl(x, y, z, .09, .03, "metal_dark", seg=8, bevel=.005); g.box(x, y, z + .03, .05, .05, .16, "metal_dark", bevel=.008, rz=rz)
    g.box(x, y, z + .17, w, .05, h, "black", bevel=.02, rz=rz)
    ox, oy = fo(rz, .027); m.anim(key, (0, 0, 0)).quad(x + ox, y + oy, z + .17 + h / 2, w - .08, h - .07, face(rz), 1, 1)

def keyboard(m, x, y, z, rz=0):
    m.g().box(x, y, z, .5, .17, .03, "deep_navy", bevel=.01, rz=rz)

def chair(m, x, y, rz=0, col="dept_blue"):
    g = m.g(); g.cyl(x, y, 0, .06, .3, "metal_dark", seg=6); g.cyl(x, y, 0, .22, .05, "metal_dark", seg=6, bevel=.005)
    g.box(x, y, .3, .46, .46, .09, col, bevel=.035, rz=rz); bx, by = L(x, y, rz, 0, -.22); g.box(bx, by, .38, .44, .08, .42, col, bevel=.035, rz=rz)

def workstation(m, x, y, rz=0, col="dept_blue", dual=False, key="screen_a"):
    desk(m, x, y, rz); mx, my = L(x, y, rz, 0, .12); monitor(m, mx, my, .635, rz, key=key)
    if dual: mx2, my2 = L(x, y, rz, .6, .12); monitor(m, mx2, my2, .635, rz, w=.5, h=.32, key=key)
    kx, ky = L(x, y, rz, 0, -.2); keyboard(m, kx, ky, .635, rz)
    tx, ty = L(x, y, rz, -.55, .12); m.g().box(tx, ty, .635, .26, .3, .34, "metal_dark", bevel=.02, rz=rz)      # PC tower
    cx, cy = L(x, y, rz, 0, -.85); chair(m, cx, cy, rz, col)

def server_rack(m, x, y, rz=0, h=1.65):
    g = m.g(); g.box(x, y, 0, .68, .7, h, "metal_dark", bevel=.03, rz=rz); gl = m.anim("led_g", (0, 0, 0)); go = m.anim("led_o", (0, 0, 0))
    for i in range(7):
        fx, fy = L(x, y, rz, 0, -.357); g.box(fx, fy, .2 + i * .2, .56, .02, .14, "black", bevel=.008, rz=rz)
        lx, ly = L(x, y, rz, -.2, -.372); (gl if i % 2 == 0 else go).box(lx, ly, .26 + i * .2, .035, .02, .035, "led_green" if i % 2 == 0 else "led_orange", bevel=0, rz=rz)

def lab_bench(m, x, y, rz=0, w=2.6, d=.9, accent="dept_purple"):
    g = m.g(); c, s = math.cos(math.radians(rz)), math.sin(math.radians(rz))
    g.box(x, y, .0, w, d, .62, "warm_white", bevel=.03, rz=rz); g.box(x, y, .62, w + .06, d + .06, .07, "metal_dark", bevel=.02, rz=rz); g.box(x, y, .68, w, .05, .06, accent, bevel=.01, rz=rz)
    return c, s

def beaker(m, x, y, z, col="glass_cyan", h=.22):
    m.g().cyl(x, y, z, .07, h, col, seg=8, bevel=.005); m.g().cyl(x, y, z + h, .075, .015, "steel_gray", seg=8)

def microscope(m, x, y, z, rz=0):
    g = m.g(); g.box(x, y, z, .24, .2, .04, "metal_dark", bevel=.01, rz=rz); g.box(x, y + .06, z + .04, .06, .06, .3, "metal_light", bevel=.01, rz=rz)
    g.cyl(x, y, z + .2, .035, .2, "metal_light", seg=8, rx=-20, bevel=.004); g.box(x, y, z + .12, .14, .12, .015, "metal_light", bevel=.005, rz=rz)

def scope(m, x, y, z, rz=0):
    g = m.g(); g.box(x, y, z, .42, .3, .26, "metal_dark", bevel=.02, rz=rz)
    sc = m.anim("screen_b", (0, 0, 0)); sc.quad(x - .06, y - .152, z + .15, .22, .14, "-Y", 1, 1)
    for i in range(3): g.cyl(x + .13, y - .16, z + .06 + i * .06, .018, .02, "yellow", seg=6, rx=90, anchor="c")

def printer3d(m, x, y, z=0):
    g = m.g(); g.box(x, y, z, .9, .9, .08, "metal_dark", bevel=.02)
    for dx in (-.4, .4):
        for dy in (-.4, .4): g.box(x + dx, y + dy, z, .06, .06, .9, "steel_gray", bevel=.01)
    g.box(x, y, z + .9, .9, .9, .05, "metal_dark", bevel=.02); g.box(x, y + .1, z + .08, .5, .5, .03, "dept_purple", bevel=.01)
    h = m.anim("arm_printer", (x, y, z + .5)); h.box(x, y + .1, z + .5, .12, .12, .1, "dept_orange", bevel=.015); h.box(x, y + .1, z + .52, .8, .04, .04, "steel_gray", bevel=.005)

def shelf(m, x, y, rz=0, w=1.5, d=.55, levels=4, boxes=True, seed=0):
    g = m.g(); c, s = math.cos(math.radians(rz)), math.sin(math.radians(rz))
    for ox in (-w / 2 + .04, w / 2 - .04):
        for oy in (-d / 2 + .04, d / 2 - .04): g.box(x + ox * c - oy * s, y + ox * s + oy * c, 0, .06, .06, 1.9, "dept_orange", bevel=.01)
    cols = ["dept_cyan", "dept_blue", "wood", "concrete", "dept_green", "yellow"]
    for l in range(levels):
        zz = .08 + l * .46; g.box(x, y, zz, w, d, .05, "metal_light", bevel=.01, rz=rz)
        if boxes:
            n = 3 + (l + seed) % 2
            for k in range(n):
                ox = -w / 2 + .3 + k * (w - .5) / max(1, n - 1); mat = cols[(k + l * 2 + seed) % len(cols)]
                g.box(x + ox * c, y + ox * s, zz + .05, .34, .38, .26 + .06 * ((k + l) % 3), mat, bevel=.02, rz=rz)

def crate(m, x, y, z=0, rz=0, mat="wood", s=.5):
    m.g().box(x, y, z, s, s, s * .8, mat, bevel=.025, rz=rz); m.g().box(x, y, z + s * .8 * .5 - .01, s + .01, s * .12, s * .8 + .001, "wood_dark", bevel=0, rz=rz) if mat == "wood" else None

def pallet(m, x, y, z=0, rz=0):
    g = m.g(); g.box(x, y, z + .08, 1.0, 1.0, .06, "wood", bevel=.01, rz=rz); g.box(x, y, z, 1.0, .12, .08, "wood_dark", bevel=.008, rz=rz)
    g.box(x, y - .4, z, 1.0, .12, .08, "wood_dark", bevel=.008, rz=rz); g.box(x, y + .4, z, 1.0, .12, .08, "wood_dark", bevel=.008, rz=rz)

def conveyor(m, key, x, y, length, z=0, width=.85, rz=0):
    """Frame + rails + animated belt top (belt_<key>, UV-scrolled in Unity)."""
    g = m.g()
    for i in range(int(length // 1.4) + 2):
        ox = -length / 2 + i * (length / max(1, int(length // 1.4) + 1))
        g.box(x + ox, y - width / 2 + .05, z, .08, .08, .44, "metal_dark", bevel=.01); g.box(x + ox, y + width / 2 - .05, z, .08, .08, .44, "metal_dark", bevel=.01)
    g.box(x, y, z + .42, length, width, .1, "metal_dark", bevel=.025)
    g.box(x, y - width / 2, z + .52, length, .06, .1, "dept_orange", bevel=.015); g.box(x, y + width / 2, z + .52, length, .06, .1, "dept_orange", bevel=.015)
    g.cyl(x - length / 2, y, z + .47, .12, width, "steel_gray", seg=10, rx=90, anchor="c"); g.cyl(x + length / 2, y, z + .47, .12, width, "steel_gray", seg=10, rx=90, anchor="c")
    b = m.anim("belt_" + key, (0, 0, 0)); b.quad(x, y, z + .521, length - .1, width - .12, "+Z", length / .5, 1)

def robot_arm(m, key, x, y, z=0, reach=1.1):
    """Base + animated arm (arm_<key>, yaw-swept in Unity) reaching toward -Y (the conveyor)."""
    g = m.g(); g.cyl(x, y, z, .38, .22, "metal_dark", seg=12, bevel=.02); g.cyl(x, y, z + .22, .3, .08, "dept_orange", seg=12, bevel=.015)
    a = m.anim("arm_" + key, (x, y, z + .3))
    a.cyl(x, y, z + .3, .2, .22, "dept_orange", seg=10, bevel=.015); a.box(x, y - .22, z + .4, .24, .16, .75, "metal_light", bevel=.025)
    a.box(x, y - reach * .45, z + 1.08, .2, reach * .95, .18, "metal_light", bevel=.025); a.cyl(x, y - reach * .95, z + .93, .06, .3, "steel_gray", seg=8)
    a.box(x, y - reach * .95, z + .86, .26, .2, .06, "dept_orange", bevel=.01); a.box(x, y - reach * .95 - .07, z + .73, .22, .04, .14, "metal_dark", bevel=.005); a.box(x, y - reach * .95 + .07, z + .73, .22, .04, .14, "metal_dark", bevel=.005)

def press_machine(m, key, x, y, z=0, rz=0):
    g = m.g(); g.box(x, y, z, 1.5, 1.2, .9, "metal_dark", bevel=.04); g.box(x, y + .35, z + .9, 1.2, .5, .9, "dept_orange", bevel=.04); g.box(x, y - .1, z + .9, 1.3, 1.0, .12, "metal_dark", bevel=.03)
    g.box(x, y - .62, z + .2, .5, .03, .3, "screen_dark", bevel=.005)
    p = m.anim("piston_" + key, (x, y - .1, z + 1.0)); p.box(x, y - .1, z + 1.0, .3, .3, .5, "steel_gray", bevel=.02); p.box(x, y - .1, z + .78, .5, .5, .22, "metal_light", bevel=.025)
    m.anim("led_g", (0, 0, 0)).box(x + .55, y - .62, z + .7, .05, .03, .05, "led_green", bevel=0); m.anim("led_o", (0, 0, 0)).box(x + .4, y - .62, z + .7, .05, .03, .05, "led_orange", bevel=0)

def plant(m, x, y, z=0, s=1.0, pot="dept_cyan"):
    g = m.g(); g.cyl(x, y, z, .2 * s, .28 * s, pot, seg=8, r2=.15 * s, bevel=.01); g.ball(x, y, z + .5 * s, .28 * s, "natural_green", sz=1.15, seg=7); g.ball(x + .12 * s, y, z + .72 * s, .18 * s, "grass_dark", seg=6)

def whiteboard(m, x, y, z, w=1.9, h=1.05, facing="+X"):
    g = m.g()
    if facing == "+X": g.box(x, y, z, .05, w + .1, h + .1, "steel_gray", bevel=.01); g.box(x + .03, y, z + .05, .02, w, h, "warm_white", bevel=0)
    else: g.box(x, y, z, w + .1, .05, h + .1, "steel_gray", bevel=.01); g.box(x, y - .03, z + .05, w, .02, h, "warm_white", bevel=0)
    for i in range(4):
        if facing == "+X": g.box(x + .045, y - w / 2 + .25 + i * .4, z + .2 + (i % 2) * .4, .01, .3, .035, ["dept_purple", "dept_cyan", "dept_orange", "dept_green"][i], bevel=0)
        else: g.box(x - w / 2 + .25 + i * .4, y - .045, z + .2 + (i % 2) * .4, .3, .01, .035, ["dept_purple", "dept_cyan", "dept_orange", "dept_green"][i], bevel=0)

def shell(m, w, d, h, accent, floor, trim_every=2.2, wall="warm_white", fh=0.0):
    """Dollhouse: back walls north (+Y) and west (-X) with window bands, low front/east edges with accent, floor slab."""
    g = m.g(); t = .22
    g.box(0, 0, 0, w + .5, d + .5, .22, "concrete", bevel=.06)                                   # base slab
    g.box(0, 0, .22, w, d, .05, floor, bevel=.01)                                                  # interior floor
    g.box(0, 0, .27, w - .2, .12, .01, accent, bevel=0) if False else None
    # north wall (back): sill, window band with mullions, header
    g.box(0, d / 2 - t / 2, .27, w, t, .6, wall, bevel=.03); g.box(0, d / 2 - t / 2, .87, w - .1, t * .6, .95, "glass_cyan", bevel=.02); g.box(0, d / 2 - t / 2, 1.82, w, t, h - 1.55, wall, bevel=.03)
    n = int(w // trim_every)
    for i in range(n + 1): g.box(-w / 2 + i * w / n, d / 2 - t / 2, .87, .1, t * .8, .95, "steel_gray", bevel=.01)
    # west wall
    g.box(-w / 2 + t / 2, 0, .27, t, d, .6, wall, bevel=.03); g.box(-w / 2 + t / 2, 0, .87, t * .6, d - .1, .95, "glass_cyan", bevel=.02); g.box(-w / 2 + t / 2, 0, 1.82, t, d, h - 1.55, wall, bevel=.03)
    n2 = int(d // trim_every)
    for i in range(n2 + 1): g.box(-w / 2 + t / 2, -d / 2 + i * d / n2, .87, t * .8, .1, .95, "steel_gray", bevel=.01)
    g.box(-w / 2 + t / 2, d / 2 - t / 2, .27, t, t, h, "concrete_dark", bevel=.03)                    # NW corner column
    g.box(0, d / 2 - t / 2, h + .05, w + .1, t + .08, .1, accent, bevel=.02); g.box(-w / 2 + t / 2, 0, h + .05, t + .08, d + .1, .1, accent, bevel=.02)   # top trim (department colour)
    # front + east low curbs with accent, corner posts
    g.box(0, -d / 2 + .06, .27, w, .12, .18, accent, bevel=.03); g.box(w / 2 - .06, 0, .27, .12, d, .18, accent, bevel=.03)
    for px, py in ((-w / 2 + .1, -d / 2 + .1), (w / 2 - .1, -d / 2 + .1), (w / 2 - .1, d / 2 - .1)): g.box(px, py, .27, .2, .2, .9, "concrete_dark", bevel=.03); g.box(px, py, 1.17, .24, .24, .06, accent, bevel=.01)
