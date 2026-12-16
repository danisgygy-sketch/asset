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

CHIN = 1.40          # chin z (character height 1.62 to crown)
HEAD_H = 0.22
EYE_H = 0.100        # eye centre height above chin
EYE_X = 0.0345
COLL = "CHARACTER_FACE"

# profiles over h (metres above chin): half-width, front depth (-Y), back depth (+Y)
W = [(0.0, 0.013), (0.012, 0.030), (0.03, 0.046), (0.05, 0.057), (0.075, 0.064), (0.10, 0.070), (0.13, 0.074),
     (0.16, 0.075), (0.185, 0.069), (0.20, 0.058), (0.212, 0.040), (0.2185, 0.018), (0.22, 0.0)]
F = [(0.0, 0.050), (0.015, 0.062), (0.035, 0.071), (0.06, 0.076), (0.09, 0.079), (0.12, 0.080), (0.15, 0.078),
     (0.175, 0.071), (0.195, 0.058), (0.21, 0.040), (0.2185, 0.018), (0.22, 0.0)]
B = [(0.0, -0.036), (0.015, 0.000), (0.03, 0.040), (0.05, 0.068), (0.08, 0.087), (0.11, 0.095), (0.14, 0.097),
     (0.17, 0.091), (0.195, 0.073), (0.21, 0.048), (0.2185, 0.022), (0.22, 0.0)]
HS = [0.0, 0.006, 0.014, 0.024, 0.036, 0.048, 0.060, 0.072, 0.084, 0.094, 0.104, 0.114, 0.126, 0.14, 0.155, 0.17,
      0.183, 0.195, 0.204, 0.211, 0.2165, 0.22]
SEG = 32


def _section(h):
    w, f, b = C.interp(W, h), C.interp(F, h), C.interp(B, h)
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
        dn = ((p.x / 0.005) ** 2 + ((h - 0.064) / 0.007) ** 2)
        p.y -= 0.0026 * math.exp(-dn)
        dr = ((p.x / 0.005) ** 2 + ((h - 0.082) / 0.018) ** 2)
        p.y -= 0.0008 * math.exp(-dr)
        # cheeks: soft fullness below the eyes
        for sx in (1, -1):
            dc = (((p.x - sx * 0.040) / 0.022) ** 2 + ((h - 0.062) / 0.025) ** 2)
            p.y -= 0.0025 * math.exp(-dc)
            # eye area very slightly recessed so the decal sits in a shallow socket
            de = (((p.x - sx * EYE_X) / 0.020) ** 2 + ((h - EYE_H) / 0.016) ** 2)
            p.y += 0.0022 * math.exp(-de)
    ob.data.update()


def face_normals(head):
    """Transfer custom normals from a smooth ellipsoid proxy (community method; Genshin itself uses a face SDF map)."""
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=48, v_segments=32, radius=1.0)
    bmesh.ops.scale(bm, vec=Vector((0.070, 0.082, 0.118)), verts=bm.verts)
    bmesh.ops.translate(bm, vec=Vector((0, 0.010, CHIN + 0.105)), verts=bm.verts)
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
            v.co = Vector((sx * (0.004 + 0.003 * x * sx), 0.012 * y, 0.018 * z))
        ob = bpy.data.objects.new(C.PREFIX + "Ear_" + tag, bpy.data.meshes.new(C.PREFIX + "Ear_" + tag))
        bm.to_mesh(ob.data); bm.free()
        C.col(COLL).objects.link(ob)
        for p in ob.data.polygons:
            p.use_smooth = True
        ob.data.transform(__import__("mathutils").Matrix.Rotation(sx * 0.25, 4, "Z"))
        hit = C.bvh([head]).ray_cast(Vector((sx * 0.2, 0.010, CHIN + 0.088)), Vector((-sx, 0, 0)))
        ob.location = hit[0] + Vector((-sx * 0.001, 0.0, 0.0))
        out.append(ob)
    return out


# --------------------------------------------------------------------------- painted textures (numpy)
def _ss(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def eye_texture(size=512):
    """RGBA eye for the character's LEFT eye (+X side; outer corner at u = 1). Mirror UVs for the right eye."""
    v, u = np.mgrid[0:size, 0:size].astype(np.float32) / (size - 1)   # v: 0 bottom .. 1 top (Blender pixel order)
    aa = 1.5 / size
    up = 0.30 + 0.48 * np.sin(np.pi * np.clip(u * 0.96 + 0.02, 0, 1)) ** 0.65 * (1 - 0.22 * u)
    lo = 0.30 - 0.16 * np.sin(np.pi * np.clip(u, 0, 1)) ** 1.3
    inside = _ss(-aa, aa, up - v) * _ss(-aa, aa, v - lo) * _ss(0.0, 0.03, u) * _ss(0.0, 0.03, 1 - u)
    rgb = np.zeros((size, size, 3), np.float32)
    # sclera: white with lid shadow at the top
    lidsh = _ss(0.12, 0.0, up - v)
    sclera = np.stack([0.98 - 0.25 * lidsh, 0.97 - 0.23 * lidsh, 1.0 - 0.15 * lidsh], -1)
    rgb[:] = sclera
    # iris: tall ellipse, amber gradient, darker rim, soft radial streaks
    cx, cy, rx, ry = 0.50, 0.46, 0.235, 0.335
    dx, dy = (u - cx) / rx, (v - cy) / ry
    r = np.sqrt(dx * dx + dy * dy)
    iris = _ss(1.0 + aa * 8, 1.0 - aa * 8, r)
    t = np.clip((v - (cy - ry)) / (2 * ry), 0, 1)      # 0 bottom .. 1 top
    top_c, bot_c = np.array([0.30, 0.13, 0.04]), np.array([1.0, 0.72, 0.28])
    ic = bot_c * (1 - t[..., None]) + top_c * t[..., None]
    ang = np.arctan2(dy, dx)
    ic *= (0.9 + 0.1 * np.sin(ang * 22))[..., None]
    ic = ic * (1 - 0.55 * _ss(0.78, 1.0, r))[..., None] + np.array([0.18, 0.08, 0.03]) * 0.55 * _ss(0.78, 1.0, r)[..., None]
    glow = _ss(0.75, 0.1, np.sqrt(((u - cx) / rx) ** 2 + ((v - (cy - 0.13)) / (ry * 0.6)) ** 2))
    ic = ic + np.array([0.35, 0.22, 0.05]) * glow[..., None] * 0.6
    rgb = rgb * (1 - iris[..., None]) + ic * iris[..., None]
    # pupil
    pr = np.sqrt(((u - cx) / 0.075) ** 2 + ((v - (cy + 0.02)) / 0.12) ** 2)
    pupil = _ss(1.0 + aa * 10, 1.0 - aa * 10, pr)
    rgb = rgb * (1 - pupil[..., None]) + np.array([0.10, 0.04, 0.02]) * pupil[..., None]
    # lid shadow over iris top
    rgb *= (1 - 0.45 * _ss(0.10, 0.0, up - v) * iris)[..., None]
    # highlights
    for hx, hy, hrx, hry, a in ((0.40, 0.60, 0.075, 0.085, 1.0), (0.60, 0.33, 0.035, 0.03, 0.9), (0.56, 0.62, 0.018, 0.018, 0.8)):
        hr = np.sqrt(((u - hx) / hrx) ** 2 + ((v - hy) / hry) ** 2)
        hm = _ss(1.0 + aa * 10, 1.0 - aa * 10, hr) * a
        rgb = rgb * (1 - hm[..., None]) + hm[..., None]
    alpha = inside.copy()
    # upper lash line: thick, heavier toward the outer corner, with a wing
    thick = 0.045 + 0.06 * u ** 1.5
    lash = _ss(-aa, aa, v - (up - 0.012)) * _ss(-aa, aa, up + thick - v) * _ss(-0.01, 0.02, u + 0.02) * _ss(-0.02, 0.0, 1.06 - u)
    wing_c = up + thick * 0.5 + (u - 0.88) * 0.9
    wing = _ss(0.86, 0.90, u) * _ss(1.07, 1.0, u) * _ss(-0.035, -0.01, v - wing_c) * _ss(0.035, 0.01, v - wing_c)
    lash = np.maximum(lash, wing)
    lash_c = np.array([0.13, 0.06, 0.05])
    rgb = rgb * (1 - lash[..., None]) + lash_c * lash[..., None]
    alpha = np.maximum(alpha, lash)
    # lower lash: thin, outer two thirds, reddish brown
    llash = _ss(-aa, aa, v - (lo - 0.018)) * _ss(-aa, aa, lo + 0.004 - v) * _ss(0.35, 0.55, u) * _ss(1.0, 0.92, u)
    rgb = rgb * (1 - llash[..., None]) + np.array([0.42, 0.20, 0.16]) * llash[..., None]
    alpha = np.maximum(alpha, llash * 0.9)
    # double-eyelid crease
    cr = up + thick + 0.06 - 0.02 * u
    crease = _ss(-0.008, 0.0, v - cr) * _ss(0.008, 0.0, v - cr) * _ss(0.15, 0.35, u) * _ss(0.98, 0.85, u)
    rgb = rgb * (1 - crease[..., None]) + np.array([0.55, 0.32, 0.28]) * crease[..., None]
    alpha = np.maximum(alpha, crease * 0.8)
    return np.concatenate([rgb, alpha[..., None]], -1), up, lo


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
def _decal(name, center, size, head, nx=16, nz=12, mirror_u=False, offset=0.0006):
    """Grid in the X/Z plane in front of the face, projected onto the head along +Y, with front-projected UVs."""
    cx, cz = center
    w, h = size
    verts, faces, uvs = [], [], []
    for iz in range(nz + 1):
        for ix in range(nx + 1):
            u, v = ix / nx, iz / nz
            verts.append(Vector((cx + (u - 0.5) * w, -0.2, cz + (v - 0.5) * h)))
    for iz in range(nz):
        for ix in range(nx):
            a = iz * (nx + 1) + ix
            faces.append((a, a + 1, a + nx + 2, a + nx + 1))
    ob = C.mesh_obj(C.PREFIX + name, verts, faces, COLL)
    uv = ob.data.uv_layers.new(name="UVMap")
    for p in ob.data.polygons:
        for li in p.loop_indices:
            co = ob.data.vertices[ob.data.loops[li].vertex_index].co
            u = (co.x - cx) / w + 0.5
            uv.data[li].uv = ((1 - u) if mirror_u else u, (co.z - cz) / h + 0.5)
    sw = C.add_mod(ob, "SHRINKWRAP", target=head, wrap_method="PROJECT", use_project_y=True,
                   use_negative_direction=True, use_positive_direction=True, offset=offset)
    C.apply_mods(ob)
    for p in ob.data.polygons:
        p.use_smooth = True
    return ob


def _lid_world(sx, up_curve, ex, ez, w, h, head_bvh, lift=0.0):
    """World points along the painted upper lid line, snapped to the face."""
    pts = []
    for k in range(13):
        u = k / 12
        v = 0.30 + 0.48 * math.sin(math.pi * min(max(u * 0.96 + 0.02, 0), 1)) ** 0.65 * (1 - 0.22 * u) + lift
        x = ex + sx * (u - 0.5) * w
        z = ez + (v - 0.5) * h
        hit = head_bvh.ray_cast(Vector((x, -0.3, z)), Vector((0, 1, 0)))
        pts.append(hit[0] if hit[0] is not None else Vector((x, -0.08, z)))
    return pts


def lashes(head, sx, ex, ez, w, h):
    """3D upper lashes: a thin swept strip along the lid line that flares outward/upward, with spiky outer tips."""
    tree = C.bvh([head])
    pts = _lid_world(sx, None, ex, ez, w, h, tree, lift=0.02)
    verts, faces = [], []
    for k, p in enumerate(pts):
        u = k / (len(pts) - 1)
        out = Vector((sx * 0.15 * u, -1.0, 0.25 + 0.6 * u ** 2)).normalized()
        length = 0.0015 + 0.0035 * u ** 2
        base = p + Vector((0, -0.0004, 0))
        verts += [base, base + out * length]
    for k in range(len(pts) - 1):
        a = 2 * k
        faces.append((a, a + 2, a + 3, a + 1))
    ob = C.mesh_obj(C.PREFIX + ("Lashes_L" if sx > 0 else "Lashes_R"), verts, faces, COLL)
    C.add_mod(ob, "SOLIDIFY", thickness=0.0006, offset=0)
    return ob


def brow(head, sx):
    tree = C.bvh([head])
    verts, faces = [], []
    n = 10
    for k in range(n + 1):
        t = k / n
        x = sx * (0.014 + 0.040 * t)
        z = CHIN + 0.128 + 0.010 * math.sin(math.pi * (0.25 + 0.75 * t)) - 0.004 * t
        hit = tree.ray_cast(Vector((x, -0.3, z)), Vector((0, 1, 0)))
        p = hit[0] + Vector((0, -0.0007, 0))
        th = 0.0008 + 0.0011 * math.sin(math.pi * min(t * 1.2, 1.0))
        verts += [p + Vector((0, 0, th)), p - Vector((0, 0, th))]
    for k in range(n):
        a = 2 * k
        faces.append((a, a + 2, a + 3, a + 1))
    ob = C.mesh_obj(C.PREFIX + ("Brow_L" if sx > 0 else "Brow_R"), verts, faces, COLL)
    C.add_mod(ob, "SOLIDIFY", thickness=0.0005, offset=0)
    return ob


def mouth(head):
    tree = C.bvh([head])
    verts, faces = [], []
    n = 8
    for k in range(n + 1):
        t = k / n
        x = (t - 0.5) * 0.016
        z = CHIN + 0.040 + 0.0018 * (2 * (t - 0.5)) ** 2      # gentle smile
        hit = tree.ray_cast(Vector((x, -0.3, z)), Vector((0, 1, 0)))
        p = hit[0] + Vector((0, -0.0004, 0))
        th = 0.0004 + 0.0006 * math.sin(math.pi * t)
        verts += [p + Vector((0, 0, th)), p - Vector((0, 0, th))]
    for k in range(n):
        a = 2 * k
        faces.append((a, a + 2, a + 3, a + 1))
    return C.mesh_obj(C.PREFIX + "Mouth", verts, faces, COLL)


def build():
    head = head_mesh()
    parts = {"head": head}
    parts["proxy"] = face_normals(head)
    parts["ears"] = ears(head)
    rgba, _, _ = eye_texture()
    parts["eye_img"] = make_image("T_SeoYeon_Eye", rgba)
    parts["blush_img"] = make_image("T_SeoYeon_Blush", blush_texture())
    ez = CHIN + EYE_H
    w, h = 0.048, 0.040
    parts["eyes"], parts["lashes"], parts["brows"], parts["blush"] = [], [], [], []
    for sx, tag in ((1, "L"), (-1, "R")):
        ex = sx * EYE_X
        parts["eyes"].append(_decal(f"Eye_{tag}", (ex, ez), (w, h), head, mirror_u=sx < 0))
        parts["lashes"].append(lashes(head, sx, ex, ez, w, h))
        parts["brows"].append(brow(head, sx))
        parts["blush"].append(_decal(f"Blush_{tag}", (sx * 0.042, CHIN + 0.064), (0.030, 0.016), head, 8, 4, offset=0.0003))
    parts["mouth"] = mouth(head)
    return parts
