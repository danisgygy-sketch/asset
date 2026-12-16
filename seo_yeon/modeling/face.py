"""Seo-yeon head and face.

Head = lofted horizontal sections (half-width / front / back profiles over height above the chin), subdivided,
then small sculpt-like displacements (nose, cheeks). Facial features follow the game-industry approach:
eyes are real geometry (eye_geometry.py: socket cut into the head, eyeball/iris/highlight meshes, 3D lashes);
brows/mouth are thin conformed strips, blush a projected decal.
"""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Vector

from .. import common as C
from . import eye_geometry as EG

CHIN = 1.415         # chin z: crown stays at 1.62 m with HEAD_H 0.205
HEAD_H = 0.205       # user: cranium was rising too high vs the ref; dome lowered + widened
# Landmarks measured on the reference front portrait (sheet crop 28,300; 1 px = 0.00257 m from eye-to-chin 37 px):
EYE_H = 0.095        # eye-opening centre above chin (ref y87 vs chin y124)
EYE_X = 0.0545       # eye centre from midline; inner-corner gap = 1.3 eye widths (ref 24 px / 18.5 px)
EYE_W = 0.054        # eye opening width, inner to outer corner (lash wing extends beyond)
EYE_YAW = 0.30       # eye plane turned outward (rad)
EYE_VC = 0.29        # eye v at the eye-centre height
EYE_VSTRETCH = 1.25  # portrait eyes are rounder than the detail panel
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
_ss = EG.ss


def blush_texture(size=128):
    v, u = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)
    r = np.sqrt(((u - 0.5) / 0.5) ** 2 + ((v - 0.5) / 0.5) ** 2)
    a = _ss(1.0, 0.2, r) * 0.45
    rgb = np.ones((size, size, 3), np.float32) * np.array([1.0, 0.55, 0.55])
    return np.concatenate([rgb, a[..., None]], -1)


make_image = EG.make_image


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


def eye_frames(tree, w=EYE_W, vs=EYE_VSTRETCH):
    return {sx: EG.Frame(tree, sx, sx * EYE_X, CHIN + EYE_H, w, EYE_YAW, vs, EYE_VC) for sx in (1, -1)}


def build(spec=None, tex_dir=None, eye_w=EYE_W, eye_vs=EYE_VSTRETCH):
    head = head_mesh()
    parts = {"head": head}
    tree = C.bvh([head])                      # ORIGINAL skin: everything is seated on it, before the sockets are cut
    parts["proxy"] = face_normals(head)
    parts["ears"] = ears(head)
    parts["blush_img"] = make_image("T_SeoYeon_Blush", blush_texture())
    parts["brows"], parts["blush"] = [], []
    for sx, tag in ((1, "L"), (-1, "R")):
        parts["brows"].append(brow(head, sx))
        parts["blush"].append(_decal(f"Blush_{tag}", (sx * 0.051, CHIN + 0.066), (0.034, 0.017), head, 8, 4, offset=0.0003,
                                     yaw=sx * 0.45))
    parts["mouth"], parts["lip"] = mouth(head)
    parts["nose"] = nose(head)
    parts["frames"] = eye_frames(tree, eye_w, eye_vs)
    parts["eye"] = EG.build(head, tree, parts["frames"], spec or EG.seo_yeon_spec(), tex_dir)
    return parts
