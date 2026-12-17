"""Anime eye production system (Method C hybrid): real geometry for structure, small textures for colour.

Layers, front to back (depth = distance behind the skin plane of the eye):
  skin with a real eye OPENING cut along the lid contour, lid margin walls folding back into the socket
  3D lash band + curved spikes + wing + blade lash under the wing, outer-corner wedge, lower lash, lid crease
  highlight discs       (on the eyeball sphere, r + HL_LIFT; follow the iris)
  lid shadow plane      (static, multiplies sclera + iris under the upper lid; r + SHADOW_LIFT)
  iris mesh             (oval, concave centre, chamfered rim; r + IRIS_LIFT; rotates about the eyeball pivot)
  sclera cap            (sphere r fitted to the socket skin, D_SCLERA behind it; its centre is the gaze pivot)

Everything is authored in EYE UNITS on a per-eye frame: u = 0 inner corner .. 1 outer corner, v up, same unit
(the frame stretches v by `vs` on the face). A spec dict holds the curves; seo_yeon_spec() is reference-traced
(Mode A), design_spec(cfg) is parametric (Mode B). Blink/expression shape keys use ONE deformation field for skin,
lashes and crease, so all lid parts stay attached.
"""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Vector

from .. import common as C

COLL = "CHARACTER_FACE"
D_SCLERA = 0.0025      # sclera front behind the skin at the iris centre
IRIS_LIFT = ((0.0, 0.0003), (0.85, 0.0006), (1.0, 0.0001))   # (r, height above sclera): concave centre, chamfered rim
SHADOW_LIFT, HL_LIFT = 0.0011, 0.0015
RIM1, LID_IN = 0.0006, 0.0      # lid margin folds straight back: no pale margin strip inside the opening (front view)
FLARE_U, FLARE_SLOPE = 0.85, 0.45   # past FLARE_U lashes leave the skin and sweep straight out (the head turns away)
LASH_LIFT = 0.00025


# --------------------------------------------------------------------------- curve helpers
def ss(e0, e1, x):
    t = np.clip((np.asarray(x, dtype=float) - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def cv(table, u):
    """Smooth curve through traced points (Hanning-smoothed linear interp: no facets on the lids)."""
    xs = np.linspace(table[0][0], table[-1][0], 400)
    ys = np.interp(xs, *zip(*table))
    k = np.hanning(41); k /= k.sum()
    ys = np.convolve(np.pad(ys, 20, mode="edge"), k, mode="valid")
    return np.interp(u, xs, ys)


def bez(p0, p1, bend, t):
    """Quadratic bezier from p0 to p1, control pushed sideways by bend * length (curved, not ruler-straight)."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    d = p1 - p0
    c = (p0 + p1) / 2 + np.array([-d[1], d[0]]) * bend
    return (1 - t) ** 2 * p0 + 2 * (1 - t) * t * c + t ** 2 * p1


# --------------------------------------------------------------------------- specs
def _oval_lower(inner, outer, u_end, bottom, u_mid, n=40):
    """Lower lid as a half-ellipse below the corner line (user: round oval, NOT a flat-bottomed box)."""
    out = []
    for u in np.linspace(0, u_end, n):
        base = inner + (outer - inner) * u / u_end
        x = (u - u_mid) / (u_mid if u < u_mid else u_end - u_mid)   # both corners land exactly on the line
        depth = (inner + (outer - inner) * u_mid / u_end - bottom) * math.sqrt(max(0.0, 1 - x * x))
        out.append((float(u), float(base - depth)))
    return out


def seo_yeon_spec():
    """Mode A: traced from the reference eye-detail panel + portrait (see RESEARCH.md) and the user's corrections."""
    up = [(0.0, 0.36), (0.03, 0.44), (0.10, 0.50), (0.22, 0.54), (0.40, 0.555), (0.60, 0.55), (0.75, 0.52),
          (0.86, 0.465), (0.93, 0.425)]   # outer third drops like the studied lid (measured -0.08..-0.14 W)
    corner = 0.93
    lo = _oval_lower(0.345, 0.425, corner, 0.05, 0.46)
    # band thickness: grows from the inner corner, then a BIG wing base at the outer corner (user), tapering to the tip
    # study model: one clean crescent, thickness rising evenly toward the wing (no bump -> no wave)
    # thickness profile measured on the study lash (front ID render, in opening widths) and converted to our units:
    # thin even crescent, thickening into the wing base just before the outer corner
    BW = [(-0.01, 0.020), (0.065, 0.042), (0.25, 0.049), (0.47, 0.050), (0.66, 0.052), (0.72, 0.075), (0.80, 0.100)]
    def bw(u):
        return float(np.interp(u, *zip(*BW)))
    # ref wing: a long tapered triangle -- big base at the corner, STRAIGHT edges to a sharp tip (no hook, no club)
    tip, base_u = (0.98, 0.385), 0.80   # measured: the band ends just past the corner (no long wing)
    base_top = float(cv(up, base_u)) + bw(base_u)
    band_top = [(0.0, 0.36)] + [(float(u), float(cv(up, u)) + bw(u)) for u in np.arange(0.03, base_u - 0.01, 0.03)] + \
        [(u, base_top + (tip[1] - base_top) * (u - base_u) / (tip[0] - base_u)) for u in np.linspace(base_u, tip[0], 6)]
    band_bot = up + [(u, up[-1][1] + (tip[1] - up[-1][1]) * (u - corner) / (tip[0] - corner)) for u in np.linspace(corner + 0.01, tip[0], 5)]
    return dict(
        name="seo_yeon", UP=up, LO=lo, CORNER=corner, BAND_TOP=band_top, BAND_BOT=band_bot, BAND_END=tip[0],
        IRIS=(0.459, 0.332, 0.29, 0.281),          # cx, cy, rx, ry (ry already / vs): ref tall:wide 1.21
        PUPIL=(0.456, 0.332, 0.095, 0.108),        # ref 1.42
        # (p0, p1, root width, bend): curved spikes; top, outer flicks, inner-corner sweep
        # Upper lash built like the studied game lash (research/EYE_SYSTEM.md): band + three wide-rooted curved spike
        # cards on the outer half (the last one is the flat wing flick) + a split inner tail.
        SPIKES=[((0.592, 0.577), (0.642, 0.707), 0.080, -0.06),  # S1 (measured tip, nearly upright)
                ((0.792, 0.56), (0.884, 0.65), 0.070, -0.08),    # S2
                ((0.90, 0.465), (1.017, 0.462), 0.050, -0.05),   # S3 flick = outermost point
                ((0.14, 0.57), (0.0, 0.48), 0.045, 0.03)],    # upper prong of the inner tail
        FEATHER=None,
        # the knife: a straight blade card hanging from under the wing, down the outer edge of the white
        BLADES=[((0.87, 0.46), (0.76, 0.22), 0.16, 0.0)],   # root spans to the band end (measured ~0.18 W): band + knife read as one
        WEDGE=None,
        LOWLASH=dict(u0=0.15, u1=0.86, w0=0.0, w1=0.0, strip=False, spikes=(0.60, 0.70, 0.79), spike_w=0.026),
        CREASE=dict(lift=0.07, u0=-0.10, u1=0.97),
        HIGHLIGHTS=[(0.335, 0.435, 0.058, 0.058), (0.459, 0.505, 0.016, 0.016), (0.456, 0.42, 0.012, 0.012),
                    (0.185, 0.24, 0.036, 0.016), (0.733, 0.24, 0.036, 0.016)],
        COL=dict(lash=(0.025, 0.008, 0.014), lash_in=(0.20, 0.07, 0.08), lash_tip=(0.32, 0.07, 0.06),   # ramp: dark core, brown edge, warm wing
                 sheen=(0.66, 0.42, 0.62), iris_top=(0.33, 0.16, 0.12), iris_mid=(0.90, 0.62, 0.30),
                 iris_low=(1.0, 0.86, 0.55), pupil=(0.25, 0.11, 0.11), rim=(0.30, 0.13, 0.11),
                 sclera=(0.99, 0.98, 0.98), sclera_sh=(0.88, 0.83, 0.92), lowlash=(0.24, 0.11, 0.14),
                 crease=(0.888, 0.632, 0.604)),
    )


ANIME_EYE_CONFIG = {           # Mode B defaults (metres for the frame; ratios elsewhere). Example values, not canon.
    "eye_width": 0.050, "eye_height": 0.036, "iris_scale": 0.62, "iris_ratio": 1.15, "pupil_scale": 0.34,
    "upper_lid_thickness": 0.10, "lower_lid_thickness": 0.012, "outer_corner_angle": 0.12, "inner_corner_drop": -0.03,
    "wing": 0.10, "blade": True, "lash_count": 3, "lash_len": 0.11, "highlight_strength": 1.0,
    "iris_colors": ((0.10, 0.18, 0.40), (0.30, 0.55, 0.90), (0.70, 0.88, 1.0)),
}


def design_spec(cfg):
    """Mode B: reference-free eye from parameters (corner angles, open height, iris scale, wing, lashes)."""
    c = dict(ANIME_EYE_CONFIG, **cfg)
    h = c["eye_height"] / c["eye_width"]                    # open height in eye units (frame vs = 1 for designs)
    v_in, v_out = 0.30 + c["inner_corner_drop"], 0.30 + math.tan(c["outer_corner_angle"])
    p = math.log(0.5) / math.log(0.42)                       # upper apex a little toward the inner side
    up = [(float(u), v_in + (v_out - v_in) * u + 0.62 * h * math.sin(math.pi * u ** p) ** 0.6)
          for u in np.linspace(0, 1, 30)]
    lo = _oval_lower(v_in, v_out, 1.0, min(v_in, v_out) - 0.38 * h, 0.5)
    t = c["upper_lid_thickness"]
    wing = c["wing"]
    tip = (1 + wing, v_out + wing * math.tan(c["outer_corner_angle"] + 0.25))
    band_top = [(u, v + t * min(1.0, u / 0.2) * (0.5 + 0.7 * u)) for u, v in up[:-1]] + [
        (1.0, v_out + t * 1.1), (1 + wing * 0.5, (v_out + t * 0.8 + tip[1]) / 2), tip]
    band_bot = up + [(1 + wing * 0.5, (v_out + tip[1]) / 2 - 0.01), tip]
    rx = c["iris_scale"] / 2
    ry = rx * c["iris_ratio"]
    cx = 0.49
    cy = float(cv(lo, cx)) + ry * 0.92
    n = c["lash_count"]
    spikes = [((0.62 + 0.3 * k / max(1, n - 1), float(cv(band_top, 0.62 + 0.3 * k / max(1, n - 1))) - 0.015),
               (0.66 + 0.3 * k / max(1, n - 1) + c["lash_len"] * 0.6,
                float(cv(band_top, 0.62 + 0.3 * k / max(1, n - 1))) + c["lash_len"]), 0.016, -0.15) for k in range(n)]
    blades = [((0.97, v_out - 0.01), (1.0 + wing * 0.7, v_out - 0.10), 0.045, -0.15)] if c["blade"] else []
    hs = c["highlight_strength"]
    a, b, d = c["iris_colors"]
    return dict(
        name="design", UP=up, LO=lo, CORNER=1.0, BAND_TOP=band_top, BAND_BOT=band_bot, BAND_END=tip[0],
        IRIS=(cx, cy, rx, ry), PUPIL=(cx, cy, rx * c["pupil_scale"], rx * c["pupil_scale"] * 1.3),
        SPIKES=spikes, BLADES=blades, WEDGE=None,
        LOWLASH=dict(u0=0.25, u1=0.9, w0=c["lower_lid_thickness"] * 0.5, w1=c["lower_lid_thickness"], spikes=()),
        CREASE=dict(lift=0.08, u0=0.0, u1=0.95),
        HIGHLIGHTS=[(cx - 0.4 * rx, cy + 0.45 * ry, 0.22 * rx * hs, 0.22 * rx * hs),
                    (cx + 0.35 * rx, cy - 0.45 * ry, 0.07 * rx * hs, 0.07 * rx * hs)],
        COL=dict(seo_yeon_spec()["COL"], iris_top=a, iris_mid=b, iris_low=d, rim=tuple(x * 0.5 for x in a),
                 pupil=tuple(x * 0.4 for x in a)),
    )


def opening(spec, n=256):
    """Closed eye-opening contour (CCW in u,v): lower lid inner->outer corner, upper lid back."""
    uc = spec["CORNER"]
    lo = [(u, float(cv(spec["LO"], u))) for u in np.linspace(0, uc, 120)]
    up = [(u, float(cv(spec["UP"], u))) for u in np.linspace(uc, 0, 120)]
    return lo + up[1:-1]


def resample(pts, n, vs):
    """Closed polyline -> n points evenly spaced along its on-face length (v scaled by vs)."""
    p = np.array(pts + [pts[0]], float)
    seg = np.hypot(np.diff(p[:, 0]), np.diff(p[:, 1]) * vs)
    s = np.r_[0, np.cumsum(seg)]
    t = np.linspace(0, s[-1], n, endpoint=False)
    return np.c_[np.interp(t, s, p[:, 0]), np.interp(t, s, p[:, 1])]


# --------------------------------------------------------------------------- frame
class Frame:
    """Per-eye coordinates: plane turned `yaw` outward, pivot on the skin at (ex, ez); n points into the head."""

    def __init__(self, tree, sx, ex, ez, w, yaw, vs, vc):
        self.tree, self.sx, self.w, self.vs, self.vc = tree, sx, w, vs, vc
        self.R = Matrix.Rotation(sx * yaw, 3, "Z")
        self.n = self.R @ Vector((0, 1, 0))
        hit = tree.ray_cast(Vector((ex, -0.3, ez)), Vector((0, 1, 0)))
        self.O = Vector((ex, hit[0].y if hit[0] else -0.08, ez))

    def local(self, u, v, d=0.0):
        return self.O + self.R @ Vector((self.sx * (u - 0.5) * self.w, d, (v - self.vc) * self.w * self.vs))

    def uvd(self, p):
        l = self.R.transposed() @ (Vector(p) - self.O)
        return self.sx * l.x / self.w + 0.5, l.z / (self.w * self.vs) + self.vc, l.y

    def depth(self, u, v):
        hit = self.tree.ray_cast(self.local(u, v, -0.1), self.n)
        return (hit[0] - self.O).dot(self.n) if hit[0] is not None else None

    def surf(self, u, v, lift=0.0):
        d = self.depth(u, v)
        return self.local(u, v, (0.0 if d is None else d) - lift)

    def lash(self, u, v, lift=0.0):
        """Seat lash geometry: on the skin, except past the outer corner, where the head curves away fast; there the
        lash continues on a gently receding sheet (anime wing flares out instead of wrapping round the head)."""
        d = self.depth(u, v)
        d = 0.0 if d is None else d
        if u > FLARE_U:
            dc = self.depth(FLARE_U, v)
            if dc is not None:
                d = min(d, dc + (u - FLARE_U) * self.w * FLARE_SLOPE)
        return self.local(u, v, d - lift)


class Eyeball:
    """Eyeball sphere fitted (least squares) to the skin over the socket, then pulled back so its front sits
    D_SCLERA behind the skin: the eye follows the head's real curvature (a fixed big radius poked out at the
    outer corner, where the head turns away) and the iris can still rotate on it without clipping."""

    def __init__(self, fr, spec):
        cx, cy = spec["IRIS"][:2]
        self.fr, self.d0 = fr, fr.depth(cx, cy) or 0.0
        pts = [fr.surf(u, v) for u in np.linspace(-0.05, spec["CORNER"] + 0.1, 14)
               for v in np.linspace(0.0, 0.62, 9)]
        A = np.array([[2 * p.x, 2 * p.y, 2 * p.z, 1.0] for p in pts])
        b = np.array([p.length_squared for p in pts])
        x = np.linalg.lstsq(A, b, rcond=None)[0]
        self.center = Vector(x[:3])
        rf = math.sqrt(x[3] + self.center.length_squared)
        self.r = rf - D_SCLERA
        # measured: push further back until the top eye layer is behind the skin over the whole socket area
        worst = min(self._gap(u, v) for u in np.linspace(-0.2, spec["CORNER"] + 0.2, 24)
                    for v in np.linspace(-0.1, 0.72, 16))
        if worst < 0.0004:
            self.r -= 0.0004 - worst

    def _gap(self, u, v):
        sd, bd = self.fr.depth(u, v), self.ray_depth(u, v, self.r + HL_LIFT)
        return 1.0 if sd is None or bd is None else bd - sd

    def at(self, u, v, r):
        q = self.fr.local(u, v, self.d0) - self.center
        return self.center + q.normalized() * r

    def ray_depth(self, u, v, r):
        """Depth where the line of sight through (u, v) meets the sphere of radius r (front hit)."""
        p = self.fr.local(u, v, -0.1)
        q = p - self.center
        b = q.dot(self.fr.n)
        disc = b * b - q.length_squared + r * r
        if disc < 0:
            return None
        return -0.1 + (-b - math.sqrt(disc))


# --------------------------------------------------------------------------- mesh helpers
def _obj(name, verts, faces, uvs=None, cols=None, smooth=True):
    ob = C.mesh_obj(C.PREFIX + name, verts, faces, COLL, smooth=smooth)
    me = ob.data
    if uvs is not None:
        lay = me.uv_layers.new(name="UVMap")
        for poly in me.polygons:
            for li in poly.loop_indices:
                lay.data[li].uv = uvs[me.loops[li].vertex_index]
    if cols is not None:
        ca = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
        for i, c in enumerate(cols):
            ca.data[i].color = tuple(c) + (1.0,)
    return ob


def _face_toward(ob, direction):
    """Flip the whole mesh if most faces point away from `direction` (consistent winding assumed)."""
    me = ob.data
    s = sum(p.normal.dot(direction) * p.area for p in me.polygons)
    if s < 0:
        me.flip_normals()


def _grid(cols, rows, closed=False):
    faces = []
    for j in range(rows - 1):
        for i in range(cols - (0 if closed else 1)):
            a, b = j * cols + i, j * cols + (i + 1) % cols
            faces.append((a, b, b + cols, a + cols))
    return faces


LASH_DOM = (-0.2, -0.1, 1.4, 1.0)      # lash colour texture domain: u0, v0, du, dv


def _lash_uv(u, v):
    return ((u - LASH_DOM[0]) / LASH_DOM[2], (v - LASH_DOM[1]) / LASH_DOM[3])


def _strip(fr, name, cols_uv, lift, uvf=_lash_uv, back=None):
    """cols_uv: list of columns, each a list of (u, v) rows (bottom->top). Optional `back`: extra row behind row 0
    pushed `back` metres into the socket (lash ledge covering the lid margin in 3/4 view)."""
    rows = len(cols_uv[0])
    verts, uvs = [], []
    for r in range(rows):
        for col in cols_uv:
            u, v = col[r]
            verts.append(fr.lash(u, v, lift(u, v, r) if callable(lift) else lift)); uvs.append(uvf(u, v))
    faces = _grid(len(cols_uv), rows)
    if back:
        base = len(verts)
        for i, col in enumerate(cols_uv):
            verts.append(verts[i] + fr.n * back); uvs.append(uvf(*col[0]))
        k = len(cols_uv)
        faces += [(base + i, base + i + 1, i + 1, i) for i in range(k - 1)]
    ob = _obj(name, verts, faces, uvs)
    _face_toward(ob, -fr.n)
    return ob


def _curve_strip(fr, pts_w, lift_tip=0.0008, k=10, name=None):
    """Tapered curved strip(s): list of (p0, p1, w0, bend, power[, swell]). swell > 0: the root starts thin and
    widens over that fraction of the length (no blunt cut end). Returns verts, faces, uvs (merged)."""
    verts, faces, uvs = [], [], []
    for p0, p1, w0, bend, pw, *rest in pts_w:
        swell = rest[0] if rest else 0.0
        base = len(verts)
        ts = np.linspace(0, 1, k + 1)
        ps = [bez(p0, p1, bend, t) for t in ts]
        for i, t in enumerate(ts):
            a = ps[max(0, i - 1)]; b = ps[min(k, i + 1)]
            d = np.array([b[0] - a[0], (b[1] - a[1]) * fr.vs]); d /= np.linalg.norm(d) + 1e-9
            nrm = np.array([-d[1], d[0] / fr.vs])
            w = w0 * 0.5 * (1 - t) ** pw * (math.sin(0.5 * math.pi * min(1.0, t / swell)) ** 0.7 if swell else 1.0)
            for s in (-1, 1):
                u, v = ps[i] + nrm * w * s
                verts.append(fr.lash(u, v, LASH_LIFT * 1.2 + lift_tip * t)); uvs.append(_lash_uv(u, v))
        for i in range(k):
            a = base + 2 * i
            faces.append((a, a + 2, a + 3, a + 1))
    return verts, faces, uvs


# --------------------------------------------------------------------------- textures (numpy, RGBA float)
def iris_texture(spec, size=512):
    """Iris in normalised iris coords (-1..1): dark top -> amber -> pale gold, faceted light cells in the lower half,
    dark limbal rim, soft ring around the pupil, oval pupil. Highlights are geometry (not painted)."""
    col = spec["COL"]
    y, x = (np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)) * 2 - 1
    r = np.hypot(x, y)
    ang = np.arctan2(y, x)
    t = (y + 1) / 2
    lo, mid, top = (np.array(col[k]) for k in ("iris_low", "iris_mid", "iris_top"))
    ic = np.where((t < 0.42)[..., None], lo + (mid - lo) * ss(0.05, 0.42, t)[..., None],
                  mid + (top - mid) * ss(0.42, 0.62, t)[..., None])
    # faceted cells (ref: lighter polygon cells in the lower half), soft, not noisy
    cell = 0.5 + 0.5 * np.cos(ang * 9)
    cells = ss(0.35, 0.95, cell) * ss(0.38, 0.55, r) * ss(0.90, 0.75, r) * ss(0.15, -0.35, y)
    ic = ic + (np.array([1.0, 0.93, 0.72]) - ic) * (cells * 0.35)[..., None]
    streak = 0.04 * np.cos(ang * 23) * ss(0.45, 0.85, r)
    ic = ic * (1 + streak)[..., None]
    cres = ss(0.07, 0.0, np.abs(r - 0.66)) * ss(0.05, -0.25, y)
    ic = ic + (np.array([1.0, 0.92, 0.70]) - ic) * (cres * 0.3)[..., None]
    pcx, pcy, prx, pry = spec["PUPIL"]
    cx, cy, rx, ry = spec["IRIS"]
    pr = np.hypot((x - (pcx - cx) / rx) / (prx / rx), (y - (pcy - cy) / ry) / (pry / ry))
    ic = ic * (1 - 0.22 * ss(1.55, 1.05, pr))[..., None]                       # darker ring round the pupil
    ic = ic + (np.array(col["rim"]) - ic) * ss(0.80, 0.94, r)[..., None]        # limbal rim
    ic = ic + (np.array(col["pupil"]) - ic) * ss(1.04, 0.96, pr)[..., None]
    return np.concatenate([np.clip(ic, 0, 1), np.ones_like(r)[..., None]], -1)


SCLERA_DOM = (-0.35, -0.25, 1.7, 1.2)


def sclera_texture(spec, size=256):
    col = spec["COL"]
    v, u = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)
    u = SCLERA_DOM[0] + u * SCLERA_DOM[2]
    v = SCLERA_DOM[1] + v * SCLERA_DOM[3]
    rgb = np.ones((size, size, 3), np.float32) * np.array(col["sclera"])
    k = np.clip(ss(0.25, 0.0, u) * 0.35 + ss(0.75, 1.0, u) * 0.12, 0, 1)        # cool shade toward the corners
    rgb = rgb + (np.array(col["sclera_sh"]) - rgb) * k[..., None]
    return np.concatenate([rgb, np.ones((size, size, 1), np.float32)], -1)


def lash_texture(spec, size=512):
    """Colour ramp for all lash geometry (shape comes from the mesh), built like the studied game lash: near-black
    core, brown along the lower edge and the inner tail, warm red-brown toward the wing tip. Clean, no streaks."""
    col = spec["COL"]
    v, u = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)
    u = LASH_DOM[0] + u * LASH_DOM[2]
    v = LASH_DOM[1] + v * LASH_DOM[3]
    core, edge, warm = (np.array(col[k], dtype=np.float32) for k in ("lash", "lash_in", "lash_tip"))
    bt, bb = cv(spec["BAND_TOP"], u), cv(spec["BAND_BOT"], u)
    across = np.clip((v - bb) / np.maximum(bt - bb, 1e-3), 0, 1)
    e = np.maximum(ss(0.35, 0.0, across), ss(0.30, 0.0, u))          # lower edge + inner tail -> brown
    lc = core + (edge - core) * (0.85 * e)[..., None]
    lc = lc + (warm - lc) * (0.9 * ss(0.80, 0.97, u))[..., None]      # wing end glows warm
    knife = ss(bb - 0.005, bb - 0.06, v) * ss(0.68, 0.76, u)            # knife below the wing: red-brown, like the study
    lc = lc + (warm - lc) * (0.95 * knife)[..., None]
    return np.concatenate([np.clip(lc, 0, 1), np.ones_like(u)[..., None]], -1)


def make_image(name, rgba, path=None):
    h, w = rgba.shape[:2]
    img = bpy.data.images.new(name, w, h, alpha=True)
    img.pixels.foreach_set(np.clip(rgba, 0, 1).astype(np.float32).ravel())
    if path:
        import os
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.filepath_raw = path
        img.file_format = "PNG"
        img.save()
    img.pack()
    return img


# --------------------------------------------------------------------------- socket (cut the head)
def cut_socket(head, fr, spec):
    """Delete head faces around the eye and rebuild the area as rings from the hole boundary to the exact eye
    opening, then fold the lid margin back into the socket (behind the sclera, so there is never a gap)."""
    ball = Eyeball(fr, spec)
    cont = np.array(opening(spec))
    umin, vmin = cont.min(0); umax, vmax = cont.max(0)
    uc, vc = (umin + umax) / 2, (vmin + vmax) / 2
    au = (umax - umin) / 2 + 0.011 / fr.w
    av = (vmax - vmin) / 2 + 0.008 / (fr.w * fr.vs)

    def ell(u, v):
        return ((u - uc) / au) ** 2 + ((v - vc) / av) ** 2

    bm = bmesh.new(); bm.from_mesh(head.data)
    rim = bm.verts.layers.int.get("eye_rim") or bm.verts.layers.int.new("eye_rim")
    bm.verts.ensure_lookup_table()
    uvd = {}
    for vt in bm.verts:
        if vt.co.x * fr.sx > 0.002:
            u, v, d = fr.uvd(vt.co)
            if abs(d) < 0.02:
                uvd[vt.index] = (u, v)
    kill = [f for f in bm.faces if all(v.index in uvd and ell(*uvd[v.index]) < 1 for v in f.verts)]
    bmesh.ops.delete(bm, geom=kill, context="FACES")
    bm.verts.ensure_lookup_table(); bm.verts.index_update()
    near = lambda vt: vt.co.x * fr.sx > 0.002 and abs(fr.uvd(vt.co)[2]) < 0.02 and ell(*fr.uvd(vt.co)[:2]) < 1.8
    adj = {}
    for e in bm.edges:
        if e.is_boundary and all(near(v) for v in e.verts):
            a, b = (v.index for v in e.verts)
            adj.setdefault(a, []).append(b); adj.setdefault(b, []).append(a)
    if not adj or any(len(x) != 2 for x in adj.values()):
        raise RuntimeError(f"eye socket boundary is not a single loop ({len(adj)} verts)")
    loop, prev, cur = [next(iter(adj))], None, None
    cur = loop[0]
    while True:
        nxt = adj[cur][0] if adj[cur][0] != prev else adj[cur][1]
        if nxt == loop[0]:
            break
        loop.append(nxt); prev, cur = cur, nxt
    if len(loop) != len(adj):
        raise RuntimeError("eye socket boundary has several loops")
    buv = np.array([fr.uvd(bm.verts[i].co)[:2] for i in loop])
    area = np.sum(buv[:, 0] * np.roll(buv[:, 1], -1) - np.roll(buv[:, 0], -1) * buv[:, 1])
    if area < 0:
        loop, buv = loop[::-1], buv[::-1]
    m = len(loop)
    # contour start aligned with boundary vert 0 by angle around the centre
    a0 = math.atan2((buv[0, 1] - vc) * fr.vs, buv[0, 0] - uc)
    ang = np.arctan2((cont[:, 1] - vc) * fr.vs, cont[:, 0] - uc)
    k0 = int(np.argmin(np.abs(np.angle(np.exp(1j * (ang - a0))))))
    inner = resample(list(map(tuple, np.roll(cont, -k0, 0))), 2 * m, fr.vs)
    bres = np.empty((2 * m, 2)); bres[0::2] = buv; bres[1::2] = (buv + np.roll(buv, -1, 0)) / 2
    ctr = inner.mean(0)

    B = [bm.verts[i] for i in loop]          # grab before new verts invalidate the lookup table

    def ring(pts, depth_fn):
        return [bm.verts.new(depth_fn(u, v)) for u, v in pts]

    rings = []
    for t in (0.5, 0.28, 0.12, 0.0):
        rings.append(ring(bres * t + inner * (1 - t), lambda u, v: fr.surf(u, v)))
    tin = inner - (inner - ctr) / np.linalg.norm((inner - ctr) * [1, fr.vs], axis=1)[:, None] * (LID_IN / fr.w)
    back = Vector((0, 1, 0))
    rings.append(ring(tin, lambda u, v: fr.surf(u, v) + back * RIM1))

    def deep(u, v):
        p = fr.surf(u, v)
        q = p - ball.center
        rr = ball.r - 0.0008
        b = q.dot(back)
        disc = b * b - q.length_squared + rr * rr
        return p + back * ((-b - math.sqrt(disc)) if disc > 0 else 0.006)
    rings.append(ring(inner, deep))
    for vt in rings[3] + rings[4] + rings[5]:
        vt[rim] = 1
    for vt in rings[0] + rings[1] + rings[2]:   # no outline shell over the rebuilt socket skin: it finned out at the corner
        vt[rim] = 2
    for vt in B:                                # hole boundary: half, so the outline fades in
        vt[rim] = 3
    new = []
    P = rings[0]
    for i in range(m):
        a, b, c = P[2 * i], P[2 * i + 1], P[(2 * i + 2) % (2 * m)]
        new.append(bm.faces.new((B[i], B[(i + 1) % m], c, b)))
        new.append(bm.faces.new((B[i], b, a)))
    for A, Bn in zip(rings, rings[1:]):
        n2 = len(A)
        for i in range(n2):
            j = (i + 1) % n2
            new.append(bm.faces.new((A[i], A[j], Bn[j], Bn[i])))
    for f in new:
        f.smooth = True
        f.normal_update()
    outward = sum(f.normal.dot(-fr.n) * f.calc_area() for f in new[:2 * m])
    if outward < 0:
        bmesh.ops.reverse_faces(bm, faces=new)
    bm.to_mesh(head.data); bm.free()
    head.data.update()
    return ball


def outline_weights(head):
    vg = head.vertex_groups.get("OutlineW") or head.vertex_groups.new(name="OutlineW")
    at = head.data.attributes.get("eye_rim")
    vals = [0] * len(head.data.vertices)
    if at:
        at.data.foreach_get("value", vals)
    for i, r in enumerate(vals):
        vg.add([i], {0: 1.0, 1: 0.0, 2: 0.0, 3: 0.5}[r], "REPLACE")
    return vg


# --------------------------------------------------------------------------- eye parts
def sclera(fr, ball, spec, tag):
    u0, v0, du, dv = SCLERA_DOM
    cont = np.array(opening(spec))
    (umin, vmin), (umax, vmax) = cont.min(0) - [0.18, 0.15], cont.max(0) + [0.25, 0.15]
    nu, nv = 48, 32
    verts, uvs = [], []
    for j in range(nv + 1):
        for i in range(nu + 1):
            u = umin + (umax - umin) * i / nu; v = vmin + (vmax - vmin) * j / nv
            verts.append(ball.at(u, v, ball.r)); uvs.append(((u - u0) / du, (v - v0) / dv))
    ob = _obj(f"Sclera_{tag}", verts, _grid(nu + 1, nv + 1), uvs)
    _face_toward(ob, -fr.n)
    return ob


def iris(fr, ball, spec, tag):
    cx, cy, rx, ry = spec["IRIS"]
    rs = (0.0, 0.2, 0.4, 0.6, 0.75, 0.85, 0.93, 1.0)
    na = 64
    verts, uvs = [], []
    for r in rs:
        for k in range(na if r > 0 else 1):
            a = 2 * math.pi * k / na
            x, y = r * math.cos(a), r * math.sin(a)
            lift = float(np.interp(r, *zip(*IRIS_LIFT)))
            verts.append(ball.at(cx + x * rx, cy + y * ry, ball.r + lift))
            uvs.append((0.5 + 0.5 * x * fr.sx, 0.5 + 0.5 * y))   # sx: texture stays left/right correct per eye
    faces = [(0, 1 + (k + 1) % na, 1 + k) for k in range(na)]
    for j in range(1, len(rs) - 1):
        a, b = 1 + (j - 1) * na, 1 + j * na
        faces += [(a + k, a + (k + 1) % na, b + (k + 1) % na, b + k) for k in range(na)]
    ob = _obj(f"Iris_{tag}", verts, faces, uvs)
    _face_toward(ob, -fr.n)
    return ob


def highlights(fr, ball, spec, tag):
    """Separate highlight discs; mirrored about the iris centre on the right eye so both eyes show them on the same
    screen side (ref). Not painted into the iris texture (no duplicate highlights)."""
    cx = spec["IRIS"][0]
    verts, faces = [], []
    for hx, hy, hrx, hry in spec["HIGHLIGHTS"]:
        hx = hx if fr.sx > 0 else 2 * cx - hx
        base = len(verts)
        verts.append(ball.at(hx, hy, ball.r + HL_LIFT))
        for k in range(20):
            a = 2 * math.pi * k / 20
            verts.append(ball.at(hx + hrx * math.cos(a), hy + hry * math.sin(a), ball.r + HL_LIFT))
        faces += [(base, base + 1 + k, base + 1 + (k + 1) % 20) for k in range(20)]
    ob = _obj(f"EyeHighlight_{tag}", verts, faces)
    _face_toward(ob, -fr.n)
    return ob


def lid_shadow(fr, ball, spec, tag):
    """Static shadow under the upper lid (multiply): darker strip at the lash line, hard-edged lavender block over
    the top of sclera + iris (ref cel shade). Static, so it stays under the lid when the iris moves."""
    col = spec["COL"]
    lav = tuple(a / b for a, b in zip(col["sclera_sh"], col["sclera"]))
    dark = (0.76, 0.69, 0.83)
    rows = ((-0.12, dark), (0.05, dark), (0.09, lav), (0.215, lav))
    us = np.linspace(-0.1, spec["CORNER"] + 0.12, 60)
    verts, cols = [], []
    for off, c in rows:
        for u in us:
            v = float(cv(spec["UP"], np.clip(u, 0, spec["CORNER"]))) - off
            verts.append(ball.at(u, v, ball.r + SHADOW_LIFT)); cols.append(c)
    ob = _obj(f"EyeShadow_{tag}", verts, _grid(len(us), len(rows)), cols=cols)
    _face_toward(ob, -fr.n)
    return ob


def upper_lash(fr, spec, tag):
    """Lash band (lid line -> band top; wide wing base, sharp wing tip, tapered inner end) + ledge, curved spikes and
    the knife-shaped lash under the wing, merged into one mesh."""
    end = spec["BAND_END"]
    us = np.r_[np.linspace(-0.01, 0.9, 70), np.linspace(0.9, end, 30)[1:]]
    cols = []
    for u in us:
        tip = float(np.clip((end - u) / 0.14, 0, 1)) * float(ss(-0.01, 0.10, u))
        bot = float(cv(spec["BAND_BOT"], u)) - 0.012 * tip
        top = float(cv(spec["BAND_TOP"], u)) + 0.022 * tip
        cols.append([(u, bot + (top - bot) * f) for f in (0.0, 0.35, 0.7, 1.0)])
    band = _strip(fr, f"Lash_Upper_{tag}", cols, LASH_LIFT, back=0.0011)
    fe = spec.get("FEATHER")
    feather = []
    if fe:
        # irregular, like drawn lashes: uneven spacing (small clumps), length, lean, curl and width; fixed seed
        rng = np.random.default_rng(11)
        us = np.sort(fe["u0"] + (fe["u1"] - fe["u0"]) * rng.random(fe["n"]))
        for u in us:
            top = float(cv(spec["BAND_TOP"], u))
            ln = rng.uniform(*fe["len"]) * rng.choice((0.6, 1.0, 1.0, 1.4))
            lean = -0.3 + 0.9 * (u - fe["u0"]) / (fe["u1"] - fe["u0"]) + rng.normal(0, 0.18)
            feather.append(((u, top - 0.01), (u + lean * ln, top + ln), fe["w"] * rng.uniform(0.6, 1.4),
                            rng.uniform(-0.22, 0.05), rng.uniform(0.8, 1.3)))
    # power 1.0 = straight taper: crisp, not wilting tips
    strokes = feather + [(p0, p1, w, b, 1.0) for p0, p1, w, b in spec["SPIKES"]] + \
              [(p0, p1, w, b, 1.0) for p0, p1, w, b in spec["BLADES"]]
    v2, f2, uv2 = _curve_strip(fr, strokes)
    me = band.data
    bm = bmesh.new(); bm.from_mesh(me)
    uvl = bm.loops.layers.uv.active
    vs = [bm.verts.new(p) for p in v2]
    for f in f2:
        face = bm.faces.new([vs[i] for i in f])
        face.smooth = True
        for lp, i in zip(face.loops, f):
            lp[uvl].uv = uv2[i]
        face.normal_update()
        if face.normal.dot(-fr.n) < 0:
            face.normal_flip()
    bm.to_mesh(me); bm.free()
    return band


def wedge(fr, spec, tag):
    """Ref + user: the knife is PART OF THE WING -- a reddish-brown triangle filling the space under the wing, from
    the opening's outer edge out to the wing's underside toward its tip, closing to a point on the lower lid.
    Wing + knife read as one shape. A thin dark EYE LINE starts near the wing and runs down the knife's outer
    edge into the lower lash. (Lash hairs stay separate strokes.)"""
    w = spec["WEDGE"]
    if not w:
        return None
    uc = spec["CORNER"]
    top = np.array((w["u_top"], float(cv(spec["BAND_BOT"], w["u_top"])) + 0.006))   # on the wing's underside
    bot = np.array((w["u0"], float(cv(spec["LO"], w["u0"]))))                      # point on the lower lid
    cols = [[(uc - 0.004, float(cv(spec["UP"], uc)) + 0.012), None, (top[0], top[1] + 0.012)]]   # tucked under the band
    for t in np.linspace(0, 1, 26):
        ui = uc - (uc - w["u0"]) * t
        cols.append([(ui - 0.004, float(cv(spec["LO"], ui)) + 0.004), None, tuple(top + (bot - top) * t)])
    for c in cols:
        c[1] = ((c[0][0] + c[2][0]) / 2, (c[0][1] + c[2][1]) / 2)
    verts, colors, faces = [], [], _grid(len(cols), 3)
    for r in range(3):
        for c in cols:
            u, v = c[r]
            verts.append(fr.lash(u, v, LASH_LIFT * 0.8))
            k = float(ss(0.15, 0.40, v))
            colors.append(tuple(a + (b - a) * k for a, b in zip(*w["colors"])))
    # eye line along the knife's outer edge, wing -> lower lash (in front of the knife)
    lv, lf, _ = _curve_strip(fr, [(tuple(top + (bot - top) * 0.02), tuple(bot + (bot - top) * 0.06), w["line"], 0.03, 0.6)],
                             lift_tip=0.0, k=14)
    base = len(verts)
    verts += lv
    faces += [tuple(i + base for i in f) for f in lf]
    colors += [w["line_col"]] * len(lv)
    ob = _obj(f"Lash_Wedge_{tag}", verts, faces, cols=colors)
    _face_toward(ob, -fr.n)
    return ob


def lower_lash(fr, spec, tag):
    L = spec["LOWLASH"]
    us = np.linspace(L["u0"], L["u1"], 50)
    cols = []
    for u in us:
        lo = float(cv(spec["LO"], u))
        ramp = float(ss(L["u0"], L["u0"] + 0.12, u) * ss(L["u1"], L["u1"] - 0.10, u))
        lw = (L["w0"] + (L["w1"] - L["w0"]) * float(ss(0.5, 0.85, u))) * ramp
        cols.append([(u, lo + 0.003 - lw - 0.002 * ramp), (u, lo + 0.003)])
    v2, f2, uv2 = _curve_strip(fr, [((x, float(cv(spec["LO"], x)) - 0.004),
                                     (x - 0.012 + 0.03 * (x - 0.5), float(cv(spec["LO"], x)) - (0.024 + 0.012 * ((i * 5) % 3))),
                                     L.get("spike_w", 0.009), 0.1, 1.0) for i, x in enumerate(L["spikes"])], lift_tip=0.0002, k=4)
    if not L.get("strip", True):          # study lash: lower lashes are only a few separate spike cards
        ob = _obj(f"Lash_Lower_{tag}", v2, f2)
        _face_toward(ob, -fr.n)
        return ob
    ob = _strip(fr, f"Lash_Lower_{tag}", cols, LASH_LIFT * 0.9)
    bm = bmesh.new(); bm.from_mesh(ob.data)
    vs = [bm.verts.new(p) for p in v2]
    for f in f2:
        face = bm.faces.new([vs[i] for i in f]); face.normal_update()
        if face.normal.dot(-fr.n) < 0:
            face.normal_flip()
    bm.to_mesh(ob.data); bm.free()
    return ob


def crease(fr, spec, tag):
    cr = spec["CREASE"]
    us = np.linspace(cr["u0"], cr["u1"], 50)
    cols = []
    for u in us:
        c = float(cv(spec["BAND_TOP"], np.clip(u, 0, 1))) + cr["lift"] - 0.04 * float(np.clip(-u, 0, 1)) / 0.1
        h = 0.010 * float(ss(cr["u0"], cr["u0"] + 0.15, u) * ss(cr["u1"], cr["u1"] - 0.15, u))
        cols.append([(u, c - h), (u, c + h)])
    return _strip(fr, f"Crease_{tag}", cols, LASH_LIFT * 0.6)


# --------------------------------------------------------------------------- lids: one deformation field
KEYS = [("Blink_L", (1,), "blink"), ("Blink_R", (-1,), "blink"), ("Blink_Both", (1, -1), "blink"),
        ("Squint_L", (1,), "squint"), ("Squint_R", (-1,), "squint"), ("Wide_L", (1,), "wide"),
        ("Wide_R", (-1,), "wide"), ("Happy_Eyes", (1, -1), "happy"), ("Sad_Eyes", (1, -1), "sad"),
        ("Surprised_Eyes", (1, -1), "surprised")]
CLOSE = {"blink": 1.0, "happy": 0.9, "squint": 0.25, "sad": 0.1, "wide": 0.0, "surprised": 0.0}


def lid_dv(spec, kind, u, v, region="auto"):
    """Vertical lid offset (eye units) for a point at (u, v), its region weight, and how far the lid closes.
    region: "upper"/"lower" forces the lid a part belongs to (upper lashes whose tips dip below the lid midline,
    e.g. inner-corner sweeps, must still ride the upper lid or they fold into zigzags)."""
    uc = min(max(u, 0.0), spec["CORNER"])
    up, lo = float(cv(spec["UP"], uc)), float(cv(spec["LO"], uc))
    gap = up - lo
    edge = float(ss(-0.30, -0.05, u) * ss(spec["CORNER"] + 0.35, spec["CORNER"] + 0.15, u))
    upper = v >= (up + lo) / 2 if region == "auto" else region == "upper"
    if upper:
        w = edge * float(ss(0.45, 0.12, v - up)) if region == "auto" else edge * float(ss(0.45, 0.12, max(0.0, v - up)))
    else:
        w = edge * float(ss(0.28, 0.04, lo - v))
    if w <= 0:
        return 0.0, 0.0, 0.0
    s = math.sin(math.pi * uc / spec["CORNER"])
    lc = lo + 0.22 * gap
    if kind == "blink":
        dv = (lc - up) if upper else (lc - lo)
    elif kind == "squint":
        dv = 0.18 * (lc - up) if upper else 0.35 * gap * s
    elif kind == "wide":
        dv = 0.07 * s if upper else -0.025 * s
    elif kind == "surprised":
        dv = 0.09 * s if upper else -0.035 * s
    elif kind == "sad":
        dv = -0.14 * (1 - uc / spec["CORNER"]) ** 1.2 * gap if upper else 0.0
    elif kind == "happy":                      # upper lid keeps its arch, cheek pushes the lower lid up to meet it
        tgt = up - 0.585 * gap
        dv = (tgt - up) if upper else (tgt - lo)   # lids meet along the upper-lid arch (^ ^ smile eyes)
    else:
        raise ValueError(kind)
    return dv * w, w, CLOSE[kind]


def add_shape_keys(ob, frames, spec, keys=KEYS, region="auto"):
    """Same field for skin, lashes, crease: points slide in the eye plane and are re-seated on the ORIGINAL skin
    surface; parts behind the skin (lid margin, lash ledge) come forward as the lid closes (no clipping)."""
    keys = [k for k in keys if any(s in frames for s in k[1])]
    if not keys:
        return []
    if ob.data.shape_keys is None:
        ob.shape_key_add(name="Basis")
    base = [v.co.copy() for v in ob.data.vertices]
    pre = []
    for p in base:
        sx = 1 if p.x > 0 else -1
        fr = frames.get(sx)
        if fr is None:
            pre.append(None); continue
        u, v, d = fr.uvd(p)
        if not (-0.02 < d < 0.03):
            pre.append(None); continue
        s0 = fr.depth(u, v)
        pre.append((sx, u, v, d - (s0 if s0 is not None else d)))
    made = []
    for name, sides, kind in keys:
        kb = ob.shape_key_add(name=name, from_mix=False)
        kb.value = 0.0          # Blender 5.3 creates new keys at 1.0
        for i, q in enumerate(pre):
            if q is None or q[0] not in sides:
                continue
            sx, u, v, off = q
            dv, w, close = lid_dv(spec, kind, u, v, region)
            if dv == 0.0:
                continue
            fr = frames[sx]
            s1 = fr.depth(u, v + dv)
            if s1 is None:
                continue
            if off > 0:
                off *= 1 - close * w
            kb.data[i].co = fr.local(u, v + dv, s1 + off)
        made.append(name)
    return made


def drive_keys(ob, head):
    """Lash/crease keys follow the head's keys of the same name (animators key only the head)."""
    for kb in ob.data.shape_keys.key_blocks[1:]:
        fc = kb.driver_add("value")
        drv = fc.driver
        drv.type = "AVERAGE"
        var = drv.variables.new()
        var.type = "SINGLE_PROP"
        var.targets[0].id_type = "KEY"
        var.targets[0].id = head.data.shape_keys
        var.targets[0].data_path = f'key_blocks["{kb.name}"].value'


# --------------------------------------------------------------------------- build
def build(head, tree, frames, spec, tex_dir=None):
    """frames: {sx: Frame}. Builds every eye part, cuts the sockets, adds lid shape keys. Returns a parts dict."""
    import os
    path = (lambda n: os.path.join(tex_dir, n)) if tex_dir else (lambda n: None)
    out = {"images": {
        "iris": make_image("T_SeoYeon_Iris", iris_texture(spec), path("iris.png")),
        "sclera": make_image("T_SeoYeon_Sclera", sclera_texture(spec), path("sclera.png")),
        "lash": make_image("T_SeoYeon_Eyelash", lash_texture(spec), path("eyelash.png")),
    }}
    for k in ("sclera", "iris", "highlight", "shadow", "lash", "wedge", "lowlash", "crease"):
        out[k] = []
    out["balls"] = {}
    for sx, fr in frames.items():
        tag = "L" if sx > 0 else "R"
        ball = Eyeball(fr, spec)
        out["balls"][sx] = ball
        out["lash"].append(upper_lash(fr, spec, tag))
        wd = wedge(fr, spec, tag)
        if wd:
            out["wedge"].append(wd)
        out["lowlash"].append(lower_lash(fr, spec, tag))
        out["crease"].append(crease(fr, spec, tag))
    for sx, fr in frames.items():
        tag = "L" if sx > 0 else "R"
        cut_socket(head, fr, spec)
        ball = out["balls"][sx]
        out["sclera"].append(sclera(fr, ball, spec, tag))
        out["iris"].append(iris(fr, ball, spec, tag))
        out["highlight"].append(highlights(fr, ball, spec, tag))
        out["shadow"].append(lid_shadow(fr, ball, spec, tag))
    outline_weights(head)
    out["keys"] = add_shape_keys(head, frames, spec)
    for group, region in (("lash", "upper"), ("crease", "upper"), ("wedge", "auto"), ("lowlash", "lower")):
        for ob in out[group]:
            sx = 1 if sum(v.co.x for v in ob.data.vertices) > 0 else -1
            if add_shape_keys(ob, {sx: frames[sx]}, spec, region=region):
                drive_keys(ob, head)
    out["check"] = socket_check(frames, out["balls"], spec)
    return out


def socket_check(frames, balls, spec):
    """Measured, not assumed: the eyeball (iris top layer + gaze reach) must stay behind the skin wherever it can
    show, i.e. min(skin->sphere gap) over the socket area must be positive."""
    res = {}
    for sx, fr in frames.items():
        ball = balls[sx]
        gaps = []
        for u in np.linspace(-0.25, spec["CORNER"] + 0.25, 30):
            for v in np.linspace(-0.15, 0.75, 20):
                gaps.append(ball._gap(u, v))
        res["L" if sx > 0 else "R"] = dict(gap_mm=round(min(gaps) * 1000, 3), radius_mm=round(ball.r * 1000, 1))
    return res
