"""Seo-yeon head and face.

Head = lofted horizontal sections (half-width / front / back profiles over height above the chin), subdivided,
then small sculpt-like displacements (nose, cheeks). Facial features follow the game-industry approach:
painted eye/brow/mouth decals conformed to the face surface + real 3D lash geometry for the silhouette.
"""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Vector

from .. import common as C

CHIN = 1.415         # chin z: crown stays at 1.62 m with HEAD_H 0.205
HEAD_H = 0.205       # user: cranium was rising too high vs the ref; dome lowered + widened
# Landmarks measured on the reference front portrait (sheet crop 28,300; 1 px = 0.00257 m from eye-to-chin 37 px):
EYE_H = 0.095        # eye-opening centre above chin (ref y87 vs chin y124)
EYE_X = 0.0545       # eye centre from midline; inner-corner gap = 1.3 eye widths (ref 24 px / 18.5 px)
EYE_W = 0.054        # eye opening width, inner to outer corner (lash wing extends beyond)
EYE_YAW = 0.30       # eye plane turned outward (rad)
EYE_RECESS = 0.0012
NOSE_H = 0.059       # ref nose dot y101
MOUTH_H = 0.036      # ref mouth y110
COLL = "CHARACTER_FACE"

# profiles over h (metres above chin): half-width, front depth (-Y), back depth (+Y)
# user note: upper jaw and upper face a little wider than the trace.
# W below h=0.07 is the traced jaw: narrow rounded tip, V up to h~0.026, then near-straight slightly slanted sides.
W = [(0.0, 0.003), (0.004, 0.011), (0.010, 0.023), (0.017, 0.038), (0.026, 0.052), (0.036, 0.060), (0.046, 0.065),
     (0.06, 0.071), (0.075, 0.077), (0.09, 0.082), (0.11, 0.085), (0.13, 0.087), (0.16, 0.086), (0.185, 0.077),
     (0.20, 0.062), (0.212, 0.043), (0.2185, 0.020), (0.22, 0.0)]
F = [(0.0, 0.050), (0.015, 0.062), (0.035, 0.071), (0.06, 0.076), (0.09, 0.079), (0.12, 0.080), (0.15, 0.078),
     (0.175, 0.071), (0.195, 0.058), (0.21, 0.040), (0.2185, 0.018), (0.22, 0.0)]
B = [(0.0, -0.036), (0.015, 0.000), (0.03, 0.040), (0.05, 0.068), (0.08, 0.087), (0.11, 0.095), (0.14, 0.097),
     (0.17, 0.091), (0.195, 0.073), (0.21, 0.048), (0.2185, 0.022), (0.22, 0.0)]
HS = [0.0, 0.003, 0.007, 0.012, 0.018, 0.026, 0.036, 0.046, 0.060, 0.072, 0.084, 0.094, 0.104, 0.114, 0.126, 0.14,
      0.155, 0.17, 0.183, 0.195, 0.204, 0.211, 0.2165, 0.22]


def _squash(table, h0=0.11):
    """Tables are authored for a 0.22 head; compress everything above h0 (forehead/dome) to HEAD_H."""
    k = (HEAD_H - h0) / (0.22 - h0)
    return [((h0 + (h - h0) * k) if h > h0 else h, *rest) for h, *rest in table]


W, F, B = _squash(W), _squash(F), _squash(B)
HS = [h for (h,) in _squash([(h,) for h in HS])]
SEG = 32


def _section(h):
    w = float(np.interp(h, *zip(*W)))   # linear: straight jaw lines
    f, b = C.interp(F, h), C.interp(B, h)
    cy, d = (b - f) / 2, (f + b) / 2
    ring = []
    for j in range(SEG):
        phi = 2 * math.pi * j / SEG             # 0 = front (-Y), pi/2 = +X
        s, c = math.sin(phi), math.cos(phi)
        n = 2.7 if c > 0 else 2.1              # flatter face front
        e = 2.0 / n
        x = w * math.copysign(abs(s) ** e, s)
        y = cy - d * (abs(c) ** e) if c > 0 else cy + d * (abs(c) ** e)
        ring.append(Vector((x, y, CHIN + h)))
    return ring


def head_mesh():
    rings = [_section(h) for h in HS[1:-1]]
    verts, faces = C.loft(rings)
    bot = len(verts); verts.append(Vector((0, -C.interp(F, 0) * 0.7, CHIN)))
    top = len(verts); verts.append(Vector((0, 0.004, CHIN + HEAD_H)))
    n = SEG
    last = (len(rings) - 1) * n
    faces += [(bot, (j + 1) % n, j) for j in range(n)]
    faces += [(last + j, last + (j + 1) % n, top) for j in range(n)]
    ob = C.mesh_obj(C.PREFIX + "Head", verts, faces, COLL)
    C.add_mod(ob, "SUBSURF", levels=2)
    C.apply_mods(ob)
    _sculpt(ob)
    return ob


def _sculpt(ob):
    """Small displacements on the subdivided head: nose, soft cheeks, slight eye-area flattening."""
    for v in ob.data.vertices:
        p = v.co
        h = p.z - CHIN
        if p.y > -0.04:
            continue
        # nose: small forward point + tiny ridge, anime-minimal
        dn = ((p.x / 0.005) ** 2 + ((h - NOSE_H) / 0.007) ** 2)
        p.y -= 0.0026 * math.exp(-dn)
        dr = ((p.x / 0.005) ** 2 + ((h - NOSE_H - 0.018) / 0.018) ** 2)
        p.y -= 0.0008 * math.exp(-dr)
        # cheeks: soft fullness below the eyes
        for sx in (1, -1):
            dc = (((p.x - sx * 0.048) / 0.022) ** 2 + ((h - 0.058) / 0.025) ** 2)
            p.y -= 0.0025 * math.exp(-dc)
    # eye sockets: flatten the eye area onto a plane turned EYE_YAW outward and set it back slightly
    # (anime "fake eyeball": flat socket + painted sclera keeps the eye from wrapping round the head in 3/4/side views)
    for sx in (1, -1):
        ex = sx * EYE_X
        front = [v.co for v in ob.data.vertices if v.co.y < -0.03]
        ys = min(front, key=lambda c: (c.x - ex) ** 2 + (c.z - CHIN - EYE_H) ** 2).y
        t = math.tan(EYE_YAW)
        for v in ob.data.vertices:
            p = v.co
            if p.y > -0.03:
                continue
            r2 = ((p.x - ex) / 0.034) ** 2 + ((p.z - CHIN - EYE_H) / 0.024) ** 2
            w = math.exp(-r2 * r2)                     # plateau falloff
            yp = ys + t * (p.x - ex) * sx + EYE_RECESS
            p.y += w * max(0.0, yp - p.y)          # only push back: pulling forward bulges the 3/4 silhouette
    ob.data.update()


def face_normals(head):
    """Transfer custom normals from a smooth ellipsoid proxy (community method; Genshin itself uses a face SDF map)."""
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=48, v_segments=32, radius=1.0)
    bmesh.ops.scale(bm, vec=Vector((0.088, 0.082, 0.110)), verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector((0, 0.010, CHIN + 0.098)), verts=bm.verts)
    me = bpy.data.meshes.new("PROXY_FaceNormals")
    bm.to_mesh(me); bm.free()
    proxy = bpy.data.objects.new("PROXY_FaceNormals", me)
    C.col(COLL).objects.link(proxy)
    for p in me.polygons:
        p.use_smooth = True
    proxy.hide_render = True
    proxy.hide_set(True)
    dt = head.modifiers.new("FaceNormals", "DATA_TRANSFER")
    dt.object = proxy
    dt.use_loop_data = True
    dt.data_types_loops = {"CUSTOM_NORMAL"}
    dt.loop_mapping = "POLYINTERP_NEAREST"
    return proxy


def ears(head):
    out = []
    for sx, tag in ((1, "L"), (-1, "R")):
        bm = bmesh.new()
        bmesh.ops.create_uvsphere(bm, u_segments=12, v_segments=8, radius=1.0)
        for v in bm.verts:
            x, y, z = v.co
            # ref side view: small, flat to the head, a little wider at the top (teardrop)
            v.co = Vector((sx * (0.0022 + 0.0018 * x * sx), 0.010 * y * (1 + 0.22 * z), 0.016 * z))
        ob = bpy.data.objects.new(C.PREFIX + "Ear_" + tag, bpy.data.meshes.new(C.PREFIX + "Ear_" + tag))
        bm.to_mesh(ob.data); bm.free()
        C.col(COLL).objects.link(ob)
        for p in ob.data.polygons:
            p.use_smooth = True
        ob.data.transform(__import__("mathutils").Matrix.Rotation(sx * 0.12, 4, "Z"))
        hit = C.bvh([head]).ray_cast(Vector((sx * 0.2, 0.016, CHIN + EYE_H - 0.004)), Vector((-sx, 0, 0)))   # ref: ear at eye level
        ob.location = hit[0] + Vector((-sx * 0.0012, 0.0, 0.0))
        out.append(ob)
    return out


# --------------------------------------------------------------------------- painted textures (numpy)
def _ss(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


# Eye curves traced from the reference eye-detail panel (sheet crop 1345,60-1515,200), in eye units:
# u = 0 inner corner .. 1 outer corner, v = same scale as u (square), measured upward from the eye box bottom.
UP = [(0.0, 0.36), (0.03, 0.44), (0.10, 0.50), (0.22, 0.54), (0.40, 0.555), (0.60, 0.55), (0.75, 0.52),
      (0.86, 0.515), (0.905, 0.50), (1.0, 0.50)]   # upper lid edge; ref: stays high, sclera corner at (0.905, 0.50)
LO = [(0.0, 0.33), (0.03, 0.26), (0.10, 0.16), (0.20, 0.08), (0.35, 0.05), (0.60, 0.05), (0.75, 0.08),
      (0.78, 0.13), (0.85, 0.25), (0.90, 0.36), (1.0, 0.45)]                                     # lower lid edge
# lash band = lid line + _band_w thickness (portrait: solid dark arc, heaviest in the outer half, tapering into the wing)


def _band_w(u):
    """Lash-band thickness: grows from the inner corner, peaks mid/outer, then thins steadily into the wing
    (a constant-growth band ended at full width at the corner and read as a black triangle)."""
    grow = (0.035 + 0.05 * min(u, 0.75)) * min(1.0, u / 0.15)
    return grow * (1.0 - 0.25 * min(1.0, max(0.0, u - 0.75) / 0.21))


BAND_TOP = [(0.0, 0.36)] + [(u, v + _band_w(u)) for u, v in UP[1:-1]] + \
    [(1.0, 0.508), (1.05, 0.487), (1.083, 0.469)]   # wider wing base (user)          # wing top: thins onto the wing bottom at the tip
BAND_BOT = UP[:-1] + [(0.95, 0.465), (1.0, 0.455), (1.05, 0.462), (1.083, 0.468)]   # ref: wing sweeps OUT to (1.083, .468)
# Outer-corner wedge under the wing, traced from the ref close-up: reddish-brown, wide under the wing, tapering
# down to a point at (0.78, 0.13) where it joins the lower lash line (measured on the aligned ref panel). (v, u):
WEDGE_IN = [(0.13, 0.78), (0.277, 0.84), (0.463, 0.89), (0.52, 0.90), (1.0, 0.90)]
WEDGE_OUT = [(0.13, 0.79), (0.277, 0.88), (0.463, 0.946), (0.50, 0.97)]
C_WEDGE, C_WEDGE_LO = (0.37, 0.16, 0.20), (0.27, 0.16, 0.18)
# iris/pupil from the ref panel (cv2 fit): iris centre (.459,.332), tall:wide 1.21; pupil centred (.456,.329), 1.42.
# ry is in texture v, which is stretched by EYE_VSTRETCH on the face, so ry = rx * ratio / EYE_VSTRETCH.
# rx 0.29 makes the on-face iris span lid to lid (bottom on the lower lid, top under the lash band).
IRIS = (0.459, 0.332, 0.29, 0.281)
PUPIL = (0.456, 0.332, 0.095, 0.108)
TEX_SCALE, TEX_VC = 1.25, 0.32            # texture spans 1.25 eye widths; texture centre = eye v 0.32
EYE_VC = 0.29                             # centre of the open eye (between lids) in eye v
EYE_VSTRETCH = 1.25                       # portrait eyes are rounder than the detail panel
# colours sampled from the reference panel
C_LASH, C_LASH_IN, C_SHEEN = (0.15, 0.06, 0.11), (0.36, 0.19, 0.25), (0.62, 0.40, 0.55)
C_IRIS_TOP, C_IRIS_MID, C_IRIS_LOW = (0.33, 0.16, 0.12), (0.90, 0.62, 0.30), (1.0, 0.86, 0.55)   # portrait: golden amber
C_PUPIL, C_RIM = (0.25, 0.11, 0.11), (0.33, 0.15, 0.12)
C_SCLERA, C_SCLERA_SH = (0.99, 0.98, 0.98), (0.88, 0.83, 0.92)
C_LOWLASH, C_CREASE = (0.42, 0.22, 0.25), (0.86, 0.56, 0.58)


def _c(table, u):
    """Smooth curve through the traced points (linear interp would leave facets/corners on the lids)."""
    xs = np.linspace(table[0][0], table[-1][0], 400)
    ys = np.interp(xs, *zip(*table))
    k = np.hanning(41); k /= k.sum()
    ys = np.convolve(np.pad(ys, 20, mode="edge"), k, mode="valid")
    return np.interp(u, xs, ys)


def _seg(u, v, p0, p1, w0, aa):
    """Tapered stroke from p0 (width w0) to p1 (width 0)."""
    p0, p1 = np.array(p0), np.array(p1)
    d = p1 - p0
    t = np.clip(((u - p0[0]) * d[0] + (v - p0[1]) * d[1]) / (d @ d), 0, 1)
    dist = np.hypot(u - p0[0] - t * d[0], v - p0[1] - t * d[1])
    return _ss(aa, -aa, dist - w0 * (1 - t) * 0.5)


def eye_texture(size=512, flip_hl=False):
    """RGBA eye for the character's LEFT eye (+X side; outer corner at u = 1). Mirror UVs for the right eye.
    flip_hl: mirror the highlights about the iris centre so both eyes show them on the same screen side (ref)."""
    tv, tu = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)   # Blender pixel order: row 0 = bottom
    u = 0.5 + (tu - 0.5) * TEX_SCALE
    v = TEX_VC + (tv - 0.5) * TEX_SCALE
    aa = 1.5 * TEX_SCALE / size
    up, lo = _c(UP, u), _c(LO, u)
    edge_u = np.interp(v, *zip(*WEDGE_IN))                          # outer boundary of the opening at height v
    inside = _ss(-aa, aa, up - v) * _ss(-aa, aa, v - lo) * _ss(-aa, aa, u) * _ss(-aa, aa, edge_u - u)
    def over(rgb, col, a):
        return rgb * (1 - a[..., None]) + np.asarray(col) * a[..., None]
    # sclera: white, lavender shade under the upper lid and toward the inner corner
    rgb = np.ones((size, size, 3), np.float32) * np.array(C_SCLERA)
    rgb = over(rgb, C_SCLERA_SH, np.clip(_ss(0.225, 0.215, up - v) + _ss(0.25, 0.0, u) * 0.3, 0, 1))   # ref: hard-edged lavender block
    # iris: dark brown top -> amber -> pale gold bottom, light crescent, dark rim, faint radial streaks
    cx, cy, rx, ry = IRIS
    dx, dy = (u - cx) / rx, (v - cy) / ry
    r = np.hypot(dx, dy)
    iris = _ss(1.0 + aa * 2 / rx, 1.0 - aa * 2 / rx, r)
    t = np.clip((v - (cy - ry)) / (2 * ry), 0, 1)                     # 0 bottom .. 1 top
    ic = np.where((t < 0.40)[..., None],
                  np.array(C_IRIS_LOW) + (np.array(C_IRIS_MID) - C_IRIS_LOW) * _ss(0.05, 0.40, t)[..., None],
                  np.array(C_IRIS_MID) + (np.array(C_IRIS_TOP) - C_IRIS_MID) * _ss(0.40, 0.58, t)[..., None])
    cres = _ss(0.06, 0.0, np.abs(r - 0.62)) * _ss(0.05, -0.15, dy)            # lighter band in the lower half
    ic = ic + (np.array([1.0, 0.92, 0.70]) - ic) * (cres * 0.35)[..., None]
    ic = over(ic, C_RIM, _ss(0.83, 0.95, r))   # ref: clear dark iris rim
    rgb = over(rgb, ic, iris)
    pcx, pcy, prx, pry = PUPIL
    pupil = _ss(1.0 + aa * 2 / prx, 1.0 - aa * 2 / prx, np.hypot((u - pcx) / prx, (v - pcy) / pry))
    rgb = over(rgb, C_PUPIL, pupil * iris)
    rgb *= (1 - 0.35 * _ss(0.07, 0.0, up - v) * iris)[..., None]          # lid shadow on iris top
    # highlights: big round top-left, small top dot, dot on pupil, two short side dashes at mid height
    for hx, hy, hrx, hry in ((0.335, 0.435, 0.058, 0.058), (0.459, 0.505, 0.016, 0.016), (0.456, 0.42, 0.012, 0.012),
                             (0.185, 0.24, 0.036, 0.016), (0.733, 0.24, 0.036, 0.016)):
        hx = 2 * cx - hx if flip_hl else hx
        hm = _ss(1.0 + aa * 4 / hry, 1.0 - aa * 4 / hry, np.hypot((u - hx) / hrx, (v - hy) / hry)) * iris
        rgb = over(rgb, (1, 1, 1), hm)
    alpha = inside.copy()
    # upper lash band (with outer wing) + pinkish sheen + individual spikes
    bt, bb = _c(BAND_TOP, u), _c(BAND_BOT, u)
    tip = np.clip((1.10 - u) / 0.14, 0, 1)                    # extra band weight fades out toward the wing tip
    band = _ss(-aa, aa, v - (bb - 0.012 * tip)) * _ss(-aa, aa, bt + 0.022 * tip - v) * _ss(-0.01, 0.0, u) * _ss(1.11, 1.10, u)   # tip stays inside the texture (u <= 1.125)
    spikes = np.zeros_like(u)
    for p0, p1, w0 in (((0.42, 0.56), (0.45, 0.71), 0.022), ((0.47, 0.56), (0.53, 0.66), 0.016),
                       ((0.86, 0.57), (0.93, 0.66), 0.018),
                       ((0.80, 0.59), (0.86, 0.65), 0.014), ((0.96, 0.45), (1.06, 0.49), 0.008),
                       ((0.04, 0.44), (-0.08, 0.30), 0.016), ((0.08, 0.49), (-0.05, 0.41), 0.014),
                       ((0.12, 0.52), (-0.02, 0.48), 0.012),
                       ((0.95, 0.47), (1.09, 0.50), 0.007),
                       ((0.84, 0.59), (0.93, 0.70), 0.014), ((0.88, 0.555), (1.0, 0.55), 0.010), ((0.99, 0.43), (1.09, 0.46), 0.006)):                       # last: outer corner flick down
        spikes = np.maximum(spikes, _seg(u, v, p0, p1, w0, aa))
    wedge = _ss(-aa, aa, u - np.interp(v, *zip(*WEDGE_IN))) * _ss(-aa, aa, np.interp(v, *zip(*WEDGE_OUT)) - u) \
        * _ss(-aa, aa, v - 0.13) * _ss(-aa, aa, bb + 0.01 - v)
    rgb = over(rgb, np.array(C_WEDGE_LO) + (np.array(C_WEDGE) - C_WEDGE_LO) * _ss(0.15, 0.40, v)[..., None], wedge)
    alpha = np.maximum(alpha, wedge)
    lash = np.maximum(band, spikes)
    lc = np.array(C_LASH) + (np.array(C_LASH_IN) - C_LASH) * _ss(0.25, 0.0, u)[..., None]
    rgb = over(rgb, lc, lash)
    sheen = band * _ss(0.012, 0.0, np.abs(v - (bt - 0.018))) * _ss(0.12, 0.25, u) * _ss(0.75, 0.6, u)
    rgb = over(rgb, C_SHEEN, sheen * 0.55)   # ref: pink-purple sheen along the band
    alpha = np.maximum(alpha, lash)
    # lower lash line: thin, thicker at the outer third, with small downward spikes
    lw = 0.006 + 0.016 * _ss(0.55, 0.95, u)
    llash = _ss(-aa, aa, v - (lo - lw)) * _ss(-aa, aa, lo + 0.002 - v) * _ss(0.18, 0.3, u) * _ss(0.80, 0.78, u)
    for x in (0.28, 0.36, 0.45, 0.54, 0.63):
        llash = np.maximum(llash, _seg(u, v, (x, _c(LO, x) - 0.004), (x - 0.01, _c(LO, x) - 0.03), 0.008, aa))
    rgb = over(rgb, C_LOWLASH, llash)
    alpha = np.maximum(alpha, llash * 0.95)
    # pink lid crease above the band
    cr = _c(BAND_TOP, np.clip(u, 0.0, 1.0)) + 0.07 - 0.04 * np.clip(-u, 0, 1) / 0.1
    crease = _ss(0.016, 0.006, np.abs(v - cr)) * _ss(-0.10, 0.05, u) * _ss(0.97, 0.82, u)   # ref: soft pink arc
    rgb = over(rgb, C_CREASE, crease)
    alpha = np.maximum(alpha, crease * 0.6)
    return np.concatenate([rgb, alpha[..., None]], -1)


def blush_texture(size=128):
    v, u = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)
    r = np.sqrt(((u - 0.5) / 0.5) ** 2 + ((v - 0.5) / 0.5) ** 2)
    a = _ss(1.0, 0.2, r) * 0.45
    rgb = np.ones((size, size, 3), np.float32) * np.array([1.0, 0.55, 0.55])
    return np.concatenate([rgb, a[..., None]], -1)


def make_image(name, rgba):
    h, w = rgba.shape[:2]
    img = bpy.data.images.new(name, w, h, alpha=True)
    img.pixels.foreach_set(np.clip(rgba, 0, 1).astype(np.float32).ravel())
    img.pack()
    return img


# --------------------------------------------------------------------------- decals
def _decal(name, center, size, head, nx=16, nz=12, mirror_u=False, offset=0.0006, yaw=0.0):
    """Grid projected onto the head along its local +Y (object turned `yaw` about Z, pivot on the surface),
    with planar UVs; faces landing on grazing surface or missing the head are removed (no stretched streaks)."""
    cx, cz = center
    w, h = size
    hit = C.bvh([head]).ray_cast(Vector((cx, -0.3, cz)), Vector((0, 1, 0)))
    ys = hit[0].y if hit[0] is not None else -0.08
    verts, faces = [], []
    for iz in range(nz + 1):
        for ix in range(nx + 1):
            verts.append(Vector(((ix / nx - 0.5) * w, -0.1, (iz / nz - 0.5) * h)))
    for iz in range(nz):
        for ix in range(nx):
            a = iz * (nx + 1) + ix
            faces.append((a, a + 1, a + nx + 2, a + nx + 1))
    ob = C.mesh_obj(C.PREFIX + name, verts, faces, COLL)
    ob.location = (cx, ys, cz)
    ob.rotation_euler.z = yaw
    uv = ob.data.uv_layers.new(name="UVMap")
    for p in ob.data.polygons:
        for li in p.loop_indices:
            co = ob.data.vertices[ob.data.loops[li].vertex_index].co
            u = co.x / w + 0.5
            uv.data[li].uv = ((1 - u) if mirror_u else u, co.z / h + 0.5)
    C.add_mod(ob, "SHRINKWRAP", target=head, wrap_method="PROJECT", use_project_y=True,
              use_negative_direction=True, use_positive_direction=True, offset=offset)
    C.apply_mods(ob)
    bm = bmesh.new(); bm.from_mesh(ob.data)
    bm.normal_update()
    bad = [f for f in bm.faces if f.normal.y > -0.35 or any(v.co.y < -0.05 for v in f.verts)]
    bmesh.ops.delete(bm, geom=bad, context="FACES")
    bm.to_mesh(ob.data); bm.free()
    for p in ob.data.polygons:
        p.use_smooth = True
    return ob


def _eye_to_world(sx, ex, ez, u, v):
    """Eye units -> world X/Z on the decal plane (eye v EYE_VC sits at ez)."""
    return ex + sx * (u - 0.5) * EYE_W, ez + (v - EYE_VC) * EYE_W * EYE_VSTRETCH


# brow centre line in front view (x from midline, z above CHIN + 0.128), per ref + user notes:
# thin, nearly flat arch; both the inner and the outer end turn DOWN and taper to a blade point
BROW = [(0.012, -0.0030), (0.015, -0.0012), (0.019, 0.0010), (0.023, 0.0028), (0.027, 0.0046), (0.036, 0.0065), (0.047, 0.0075), (0.058, 0.007),
        (0.066, 0.0052), (0.071, 0.0025), (0.074, -0.0025)]   # ref: near-flat line, BOTH ends bend down and taper


def brow(head, sx):
    tree = C.bvh([head])
    pts = np.array(BROW)
    seg = np.r_[0, np.cumsum(np.hypot(*np.diff(pts, axis=0).T))]
    n = 28
    verts, faces = [], []
    for k in range(n + 1):
        t = k / n
        x = float(np.interp(t * seg[-1], seg, pts[:, 0]))
        z = CHIN + 0.128 + float(np.interp(t * seg[-1], seg, pts[:, 1]))
        a = 0.25 * max(0.0, (x - 0.055) / 0.02)          # cast obliquely where the forehead turns to the side
        org = Vector((sx * (x + 0.3 * math.sin(a)), -0.3 * math.cos(a), z))
        hit = tree.ray_cast(org, Vector((-sx * math.sin(a), math.cos(a), 0)))
        p = hit[0] + hit[1] * 0.0007
        ti = math.sin(0.5 * math.pi * min(1.0, t / 0.30)) ** 1.3       # inner: long, progressive brushstroke taper
        to = math.sin(0.5 * math.pi * min(1.0, (1 - t) / 0.18)) ** 0.8  # outer: short taper (unchanged look)
        th = 0.0008 * ti * to * (1 - 0.3 * t)   # thin; blade taper toward the hooked tail
        up = hit[1].cross(Vector((0, 0, 1))).cross(hit[1]).normalized()
        verts += [p + up * th, p - up * th]
    for k in range(n):
        faces.append((2 * k, 2 * k + 2, 2 * k + 3, 2 * k + 1))
    ob = C.mesh_obj(C.PREFIX + ("Brow_L" if sx > 0 else "Brow_R"), verts, faces, COLL)
    C.add_mod(ob, "SOLIDIFY", thickness=0.0004, offset=0)
    return ob


def _stroke(head, name, pts, th, lift=0.0004):
    """Thin strip through (x, z, half_thickness_scale) points, snapped onto the face along +Y."""
    tree = C.bvh([head])
    verts, faces = [], []
    for x, z, k in pts:
        hit = tree.ray_cast(Vector((x, -0.3, z)), Vector((0, 1, 0)))
        p = hit[0] + Vector((0, -lift, 0))
        verts += [p + Vector((0, 0, th * k)), p - Vector((0, 0, th * k))]
    for k in range(len(pts) - 1):
        faces.append((2 * k, 2 * k + 2, 2 * k + 3, 2 * k + 1))
    return C.mesh_obj(C.PREFIX + name, verts, faces, COLL)


def mouth(head):
    """Ref: short closed mouth line with a faint lower-lip hint below it."""
    n = 8
    line = [((t - 0.5) * 0.019, CHIN + MOUTH_H + 0.0012 * (2 * (t - 0.5)) ** 2, 0.25 + 0.75 * math.sin(math.pi * t))
            for t in (k / n for k in range(n + 1))]
    lip = [((t - 0.5) * 0.008, CHIN + MOUTH_H - 0.0045, math.sin(math.pi * t)) for t in (k / 6 for k in range(7))]
    return _stroke(head, "Mouth", line, 0.0006), _stroke(head, "LowerLip", lip, 0.00045, 0.0003)


def nose(head):
    """Ref front view shows the nose only as a small soft mark at the tip."""
    pts = [(0.0010 * (t - 0.5), CHIN + NOSE_H + 0.0016 * (0.5 - t), math.sin(math.pi * t)) for t in (k / 4 for k in range(5))]
    return _stroke(head, "Nose", pts, 0.0011, 0.0006)


def build():
    head = head_mesh()
    parts = {"head": head}
    parts["proxy"] = face_normals(head)
    parts["ears"] = ears(head)
    parts["eye_img"] = make_image("T_SeoYeon_Eye", eye_texture(1024))
    parts["eye_img_r"] = make_image("T_SeoYeon_Eye_R", eye_texture(1024, flip_hl=True))
    parts["blush_img"] = make_image("T_SeoYeon_Blush", blush_texture())
    ez = CHIN + EYE_H
    d = EYE_W * TEX_SCALE
    parts["eyes"], parts["lashes"], parts["brows"], parts["blush"] = [], [], [], []
    for sx, tag in ((1, "L"), (-1, "R")):
        ex = sx * EYE_X
        parts["eyes"].append(_decal(f"Eye_{tag}", (ex, ez + (TEX_VC - EYE_VC) * EYE_W * EYE_VSTRETCH),
                                    (d, d * EYE_VSTRETCH), head, 24, 24, mirror_u=sx < 0, yaw=sx * EYE_YAW))
        parts["brows"].append(brow(head, sx))
        parts["blush"].append(_decal(f"Blush_{tag}", (sx * 0.051, CHIN + 0.066), (0.034, 0.017), head, 8, 4, offset=0.0003,
                                     yaw=sx * 0.45))
    parts["mouth"], parts["lip"] = mouth(head)
    parts["nose"] = nose(head)
    return parts
