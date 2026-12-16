"""Generic infantry character - procedural low-poly build (Blender 5.3, headless).

Run:  blender -b --factory-startup --python infantry/src/infantry.py -- --out infantry/build [--stage mesh|full]

Units metres, Z up, character faces -Y (glTF export turns that into +Z forward), feet on z = 0.
Everything is generated from this one file: edit parameters here, never hand-edit the .blend.
"""
import math
import os
import sys

import bmesh
import bpy
from mathutils import Matrix, Vector

LPM = "/root/.claude/plugins/synced/458a6950-9b5b-4f78-9a6f-fc3548e54dca_828449e1-c41d-4e65-b037-c1d1be9a7609/blender-lpm-skill-main/skills/blender-lpm-skill/scripts"
sys.path.insert(0, os.environ.get("LPM_SCRIPTS", LPM))
import lpm  # noqa: E402  (palette + primitive builders from blender-lpm-skill)

# --------------------------------------------------------------------------- palette (8x8 cells x 64 px = 512x512)
# (name, hex, metallic, roughness). Variants re-colour by editing cells, never the mesh UVs.
CELLS = [
    ("tunic", "#5d6038", 0, .85), ("tunic_dark", "#464a2a", 0, .85), ("trousers", "#53553a", 0, .9), ("skin", "#c99a74", 0, .6),
    ("skin_dark", "#a87a58", 0, .65), ("hair", "#3b2b1e", 0, .8), ("helmet", "#4d5537", .25, .55), ("webbing", "#8b7f58", 0, .85),
    ("leather", "#4a3222", 0, .6), ("boot", "#2b211a", 0, .55), ("brass", "#a8853c", 1, .4), ("pack", "#6c6748", 0, .85),
    ("blanket", "#5f4f3b", 0, .95), ("eye_white", "#e4ddd0", 0, .4), ("eye_dark", "#1d1712", 0, .3), ("lips", "#9a6550", 0, .6),
    ("steel", "#6e7175", 1, .45), ("gaiter", "#6a6346", 0, .9), ("canteen", "#5a5739", 0, .85), ("brow", "#2e2218", 0, .8),
]
CELLS += [(f"spare_{i:02d}", "#ff00ff", 0, .8) for i in range(64 - len(CELLS))]   # free cells for variant accents
P = lpm.Palette(CELLS, cell=64)
C = P  # shorthand: C["tunic"] -> cell index

LOD = 0   # set by build(); 0 = full, 1 = distant


def seg(hi, lo):
    """Pick a facet count for the current LOD."""
    return hi if LOD == 0 else lo


# --------------------------------------------------------------------------- body (Skin modifier -> continuous mesh)
BODY_NODES = {  # name: (x, y, z, radius_a, radius_b)
    "pelvis": (0, 0.0, 0.97, 0.150, 0.105),
    "spine": (0, 0.0, 1.12, 0.140, 0.098),
    "chest": (0, -0.005, 1.28, 0.165, 0.110),
    "chest_top": (0, 0.0, 1.405, 0.120, 0.085),
    "neck": (0, 0.005, 1.53, 0.050, 0.050),
    "shoulder_L": (0.192, 0.0, 1.405, 0.058, 0.058),
    "elbow_L": (0.255, 0.012, 1.115, 0.044, 0.044),
    "wrist_L": (0.31, -0.005, 0.86, 0.032, 0.026),
    "hand_L": (0.335, -0.01, 0.70, 0.040, 0.016),
    "hip_L": (0.095, 0.0, 0.90, 0.085, 0.085),
    "knee_L": (0.10, -0.005, 0.50, 0.056, 0.056),
    "ankle_L": (0.10, 0.015, 0.10, 0.042, 0.042),
}
BODY_EDGES = [("pelvis", "spine"), ("spine", "chest"), ("chest", "chest_top"), ("chest_top", "neck"),
              ("chest_top", "shoulder_L"), ("shoulder_L", "elbow_L"), ("elbow_L", "wrist_L"), ("wrist_L", "hand_L"),
              ("pelvis", "hip_L"), ("hip_L", "knee_L"), ("knee_L", "ankle_L")]


def _mirror_nodes():
    nodes = dict(BODY_NODES)
    for k, v in BODY_NODES.items():
        if k.endswith("_L"):
            nodes[k[:-2] + "_R"] = (-v[0],) + v[1:]
    edges = list(BODY_EDGES) + [(a.replace("_L", "_R"), b.replace("_L", "_R")) for a, b in BODY_EDGES if b.endswith("_L")]
    return nodes, edges


def body():
    nodes, edges = _mirror_nodes()
    names = list(nodes)
    me = bpy.data.meshes.new("Body")
    me.from_pydata([nodes[n][:3] for n in names], [(names.index(a), names.index(b)) for a, b in edges], [])
    ob = bpy.data.objects.new("Body", me)
    lpm._col("COL_LowPoly").objects.link(ob)
    mod = ob.modifiers.new("Skin", "SKIN")
    mod.branch_smoothing = 0.6
    mod.use_smooth_shade = True
    sv = me.skin_vertices[0].data
    k = 1.3 if LOD == 0 else 0.95          # subsurf shrinks the skin cage ~25%
    for i, n in enumerate(names):
        sv[i].radius = (nodes[n][3] * k, nodes[n][4] * k)
        sv[i].use_root = n == "pelvis"
    if LOD == 0:
        ob.modifiers.new("Sub", "SUBSURF").levels = 1
    bpy.context.view_layer.objects.active = ob
    for m in list(ob.modifiers):
        bpy.ops.object.modifier_apply(modifier=m.name)
    attr = me.attributes.new("lpm_color", "INT", "FACE")
    for p in me.polygons:
        c = p.center
        cell = C["tunic"]
        if c.z < 0.92 and abs(c.x) < 0.2:
            cell = C["trousers"]
        if abs(c.x) > 0.29 and c.z < 0.86:
            cell = C["skin"]
        if c.z > 1.45 and abs(c.x) < 0.07:
            cell = C["skin"]                     # neck
        attr.data[p.index].value = cell
    return ob


# --------------------------------------------------------------------------- helpers
def ext(ob, z0, z1, xmax=0.24):
    """Half-width, half-depth and centre-y of `ob` between heights z0..z1 (|x| < xmax): used to fit gear to the body."""
    vs = [v.co for v in ob.data.vertices if z0 <= v.co.z <= z1 and abs(v.co.x) < xmax]
    xs, ys = [v.x for v in vs], [v.y for v in vs]
    return max(abs(x) for x in xs), (max(ys) - min(ys)) / 2, (max(ys) + min(ys)) / 2, min(ys), max(ys)


_BVH = {}


def surf(ob, x, z, back=False):
    """Y of the body surface at (x, z), probing from the front (or back) with a ray."""
    from mathutils.bvhtree import BVHTree
    if ob.name not in _BVH:
        me = ob.data
        _BVH[ob.name] = BVHTree.FromPolygons([v.co.copy() for v in me.vertices], [tuple(p.vertices) for p in me.polygons])
    o = Vector((x, 1.0 if back else -1.0, z))
    hit = _BVH[ob.name].ray_cast(o, Vector((0, -1 if back else 1, 0)))
    if hit[0] is None:
        raise ValueError(f"no body surface at x={x} z={z}")
    return hit[0].y


def ring(name, ob, z, h, cell, sides, pad=0.01, xmax=0.24, cap=False, taper=1.0):
    """Elliptical band hugging the body at height z (belts, collars, cuffs, skirts)."""
    hx, hy, cy, _, _ = ext(ob, z, z + h, xmax)
    r = prism_e(name, sides, hx + pad, hy + pad, h, (0, cy, z), cell, cap=cap, taper=taper)
    return r


def prism_e(name, sides, rx, ry, h, at, cell, cap=True, taper=1.0, rotate=0.0):
    p = lpm.prism(name, sides, 1.0, h, (0, 0, 0), cell, radius_top=taper, cap=cap, rotate=rotate)
    lpm.scale(p, rx, ry, 1)
    return lpm.move(p, *at)


def side_profile(name, pts_yz, width, x, cell):
    """Extrude a side-view (y, z) outline across X by `width`, centred on x."""
    p = lpm.sweep(name, pts_yz, width, (0, 0, 0), cell, axis="y")     # outline in (x,z), extruded along y
    lpm.rotate(p, 90, "Z")                                              # (x, y) -> (-y, x): outline x becomes y
    return lpm.move(p, x, 0, 0)


def strap(name, pts, w, t, cell):
    """Flat strap of width w (along X) and thickness t following a polyline."""
    pts = [Vector(p) for p in pts]
    X = Vector((1, 0, 0))
    verts, faces = [], []
    for i, p in enumerate(pts):
        tan = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized()
        n = X.cross(tan).normalized()
        s = tan.cross(n).normalized()
        for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            verts.append(tuple(p + s * (a * w / 2) + n * (b * t / 2)))
    for i in range(len(pts) - 1):
        o = i * 4
        for k in range(4):
            faces.append((o + k, o + (k + 1) % 4, o + 4 + (k + 1) % 4, o + 4 + k))
    faces += [(3, 2, 1, 0), tuple(len(verts) - 4 + k for k in range(4))]
    return lpm._object(name, lpm._bm_from(verts, faces), cell)


# --------------------------------------------------------------------------- head
HEAD_C = (0.0, -0.004, 1.64)
HEAD_R = (0.083, 0.098, 0.112)


def head():
    parts = []
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=seg(12, 8), v_segments=seg(9, 6), radius=1.0)
    for v in bm.verts:
        x, y, z = v.co
        if z < -0.2:                       # narrower jaw, chin a touch forward
            x *= 1 + 0.25 * (z + 0.2)
            y -= 0.04 * (-z - 0.2) if y < 0 else 0
        if y > 0.3 and z < 0:              # back of the skull flows into the neck
            y *= 0.9
        v.co = Vector((x * HEAD_R[0], y * HEAD_R[1], z * HEAD_R[2])) + Vector(HEAD_C)
    h = lpm._object("Head", bm, C["skin"])
    lpm.paint(h, C["hair"], lambda c, n, i: (c.z > 1.66 and n.y > -0.2) or (c.y > 0.03 and c.z > 1.585))
    parts.append(h)
    hz = HEAD_C[2]
    # nose (side profile), ears
    parts.append(side_profile("Nose", [(-0.077, hz + 0.02), (-0.107, hz - 0.028), (-0.08, hz - 0.04)], 0.026, 0, C["skin"]))
    for sx in (1, -1):
        e = lpm.box("Ear", (0.016, 0.028, 0.045), (sx * 0.08, 0.008, hz - 0.03), C["skin_dark"])
        parts.append(e)
        if LOD == 0:
            parts.append(lpm.box("Eye", (0.024, 0.012, 0.012), (sx * 0.032, -0.083, hz - 0.003), C["eye_white"]))
            parts.append(lpm.box("Pupil", (0.010, 0.012, 0.011), (sx * 0.031, -0.0855, hz - 0.0025), C["eye_dark"]))
            parts.append(lpm.box("Brow", (0.032, 0.012, 0.008), (sx * 0.033, -0.08, hz + 0.019), C["brow"]))
        else:
            parts.append(lpm.box("Eye", (0.02, 0.012, 0.01), (sx * 0.032, -0.083, hz - 0.003), C["eye_dark"]))
    if LOD == 0:
        parts.append(lpm.box("Mouth", (0.032, 0.012, 0.006), (0, -0.086, hz - 0.058), C["lips"]))
    return parts


def helmet():
    prof = [(0.098, 0.006), (0.128, -0.004), (0.130, 0.006), (0.113, 0.02), (0.108, 0.045),
            (0.096, 0.077), (0.074, 0.103), (0.040, 0.118), (0.0, 0.123)]
    if LOD:
        prof = [prof[i] for i in (0, 1, 2, 3, 5, 7, 8)]
    hm = lpm.lathe("Helmet", prof, segments=seg(14, 8), at=(0, 0, 0), color=C["helmet"])
    lpm.scale(hm, 1.0, 1.1, 1.0)
    lpm.rotate(hm, -7, "X")
    lpm.move(hm, 0, 0.0, HEAD_C[2] + 0.04)
    parts = [hm]
    if LOD == 0:   # chin strap: thin band from rim, under the jaw
        hz = HEAD_C[2]
        parts.append(strap("ChinStrap", [(0.088, -0.005, hz + 0.035), (0.075, -0.03, hz - 0.06), (0.0, -0.065, hz - 0.115),
                                          (-0.075, -0.03, hz - 0.06), (-0.088, -0.005, hz + 0.035)], 0.012, 0.004, C["leather"]))
    return parts


# --------------------------------------------------------------------------- uniform + field gear
def gear(b):
    parts = []
    hd = LOD == 0
    # collar, jacket skirt, cuffs
    parts.append(ring("Collar", b, 1.43, 0.06, C["tunic_dark"], seg(10, 6), pad=0.008, xmax=0.09, taper=1.08))
    sk = ring("Skirt", b, 0.80, 0.17, C["tunic"], seg(12, 8), pad=0.014, xmax=0.2, taper=0.95)
    parts.append(sk)
    if hd:
        for sx in (1, -1):
            n = BODY_NODES["wrist_L"]
            cuff = prism_e("Cuff", 8, 0.04, 0.036, 0.05, (0, 0, -0.025), C["tunic_dark"], cap=False)
            lpm.rotate(cuff, sx * 12, "Y")
            parts.append(lpm.move(cuff, sx * (n[0] - 0.012), n[1], n[2] + 0.06))
    # belt + buckle + pouches + canteen
    bx, by, bcy, bmin, bmax = ext(b, 0.93, 0.99, 0.2)
    parts.append(prism_e("Belt", seg(12, 8), bx + 0.018, by + 0.018, 0.055, (0, bcy, 0.93), C["webbing"]))
    front = bmin - 0.018
    parts.append(lpm.box("Buckle", (0.05, 0.012, 0.042), (0, front - 0.002, 0.936), C["brass"]))
    for sx in (1, -1):
        for k, px in enumerate((0.075, 0.135) if hd else (0.10,)):
            ww = 0.055 if hd else 0.11
            pz = 0.895
            yy = front + 0.006 + (0.02 if px > 0.12 else 0)
            parts.append(lpm.box("Pouch", (ww, 0.045, 0.075), (sx * px, yy - 0.018, pz), C["webbing"]))
            if hd:
                parts.append(lpm.box("Flap", (ww + 0.006, 0.05, 0.012), (sx * px, yy - 0.019, pz + 0.068), C["leather"]))
    can = prism_e("Canteen", seg(8, 6), 0.055, 0.032, 0.14, (0, 0, 0), C["canteen"], taper=0.92)
    lpm.rotate(can, 30, "Z"); lpm.move(can, -0.175, 0.06, 0.80)
    parts.append(can)
    if hd:
        parts.append(lpm.prism("CanteenCap", 6, 0.014, 0.03, (-0.175, 0.06, 0.94), C["steel"]))
    # chest pockets + buttons
    if hd:
        for sx in (1, -1):
            py = min(surf(b, sx * 0.075, z) for z in (1.23, 1.27, 1.31))
            parts.append(lpm.box("Pocket", (0.075, 0.016, 0.075), (sx * 0.06, py + 0.003, 1.225), C["tunic"]))
            parts.append(lpm.box("PocketFlap", (0.08, 0.02, 0.026), (sx * 0.06, py + 0.001, 1.30), C["tunic_dark"]))
        for z in (1.36, 1.27, 1.18, 1.09):
            parts.append(lpm.box("Button", (0.014, 0.01, 0.014), (0, surf(b, 0, z) + 0.001, z - 0.007), C["brass"]))
    # Y-straps: belt front -> over shoulder -> back, both sides
    T = 0.009   # strap stand-off from the cloth
    cb = max(surf(b, x, 1.26, back=True) for x in (-0.1, 0, 0.1))
    for sx in (1, -1):
        top = max(v.co.z for v in b.data.vertices if abs(v.co.x - sx * 0.112) < 0.03 and abs(v.co.y) < 0.03 and v.co.z < 1.5)
        pts = [(sx * 0.10, front + 0.006, 0.975), (sx * 0.112, surf(b, sx * 0.112, 1.15) - T, 1.15),
               (sx * 0.112, surf(b, sx * 0.112, 1.30) - T, 1.30), (sx * 0.112, surf(b, sx * 0.112, 1.40) - T, 1.40),
               (sx * 0.112, 0.0, top + T), (sx * 0.112, surf(b, sx * 0.112, 1.40, True) + T, 1.40),
               (sx * 0.10, surf(b, sx * 0.10, 1.25, True) + T, 1.25), (sx * 0.075, by + bcy + 0.024, 0.975)]
        parts.append(strap("YStrap", pts if hd else pts[1:7], 0.038, 0.008, C["webbing"]))
    # backpack + flap + blanket roll
    back = cb + 0.006
    pk = lpm.box("Pack", (0.30, 0.13, 0.30), (0, back + 0.065, 1.10), C["pack"], taper=(0.94, 0.9))
    parts.append(pk)
    if hd:
        parts.append(lpm.box("PackFlap", (0.29, 0.137, 0.13), (0, back + 0.066, 1.29), C["tunic_dark"], taper=(0.97, 0.94)))
        for sx in (1, -1):
            parts.append(lpm.box("PackStrap", (0.03, 0.14, 0.22), (sx * 0.085, back + 0.065, 1.11), C["leather"]))
    roll = lpm.prism("Blanket", seg(8, 6), 0.055, 0.40, (0, 0, -0.20), C["blanket"])
    lpm.rotate(roll, 90, "Y"); lpm.move(roll, 0, back + 0.065, 1.465)
    parts.append(roll)
    # gaiters + boots
    for sx in (1, -1):
        lx = [v.co for v in b.data.vertices if 0.14 < v.co.z < 0.32 and v.co.x * sx > 0]
        hx = (max(v.x for v in lx) - min(v.x for v in lx)) / 2
        hy = (max(v.y for v in lx) - min(v.y for v in lx)) / 2
        cx = (max(v.x for v in lx) + min(v.x for v in lx)) / 2
        cy = (max(v.y for v in lx) + min(v.y for v in lx)) / 2
        parts.append(prism_e("Gaiter", seg(10, 6), hx + 0.014, hy + 0.014, 0.20, (cx, cy, 0.12), C["gaiter"], taper=1.0 / 1.12))
        boot = side_profile("Boot", [(0.07, 0.015), (-0.17, 0.015), (-0.185, 0.035), (-0.17, 0.07), (-0.08, 0.10),
                                     (-0.045, 0.155), (0.05, 0.155), (0.075, 0.09)], 0.108, 0, C["boot"])
        lpm.move(boot, cx, cy, 0)
        parts.append(boot)
        parts.append(lpm.box("Sole", (0.114, 0.27, 0.018), (cx, cy - 0.052, 0.0), C["leather"]))
    return parts


# --------------------------------------------------------------------------- assemble mesh (no rig yet)
def build_mesh(lod=0):
    global LOD
    LOD = lod
    b = body()
    hparts = head() + helmet()
    gparts = gear(b)
    return b, hparts, gparts


def stage_mesh(out):
    lpm.reset()
    b, h, g = build_mesh(0)
    ob = lpm.finish("SK_Infantry", [b] + h + g, P, budget=4000, ground=False, center=False)
    print("DIMS", tuple(round(x, 3) for x in ob.dimensions), "zmin", round(min(v.co.z for v in ob.data.vertices), 4))
    lpm.save(os.path.join(out, "stage.blend"))


# --------------------------------------------------------------------------- material (glTF-friendly: BaseColor + ORM, both 512x512)
def material(name="M_Infantry_Palette"):
    base, _mask = P.images("T_Infantry")
    base.name = "T_Infantry_BaseColor"
    w, h = base.size
    orm = bpy.data.images.new("T_Infantry_ORM", w, h, alpha=False)
    orm.colorspace_settings.name = "Non-Color"
    px = [0.0] * (w * h * 4)
    for i, (_n, _hx, metal, rough, _e) in enumerate(P.entries):
        r, c = divmod(i, P.cols)
        for y in range(r * P.cell, (r + 1) * P.cell):
            yy = h - 1 - y
            for x in range(c * P.cell, (c + 1) * P.cell):
                o = (yy * w + x) * 4
                px[o:o + 4] = [1.0, rough, metal, 1.0]          # glTF ORM: R occlusion, G roughness, B metallic
    orm.pixels = px
    orm.pack()
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    tb = nt.nodes.new("ShaderNodeTexImage"); tb.image = base; tb.interpolation = "Closest"
    to = nt.nodes.new("ShaderNodeTexImage"); to.image = orm; to.interpolation = "Closest"
    sep = nt.nodes.new("ShaderNodeSeparateColor")
    nt.links.new(tb.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(to.outputs["Color"], sep.inputs["Color"])
    nt.links.new(sep.outputs["Green"], bsdf.inputs["Roughness"])
    nt.links.new(sep.outputs["Blue"], bsdf.inputs["Metallic"])
    return m, base, orm


# --------------------------------------------------------------------------- skeleton (shared by every variant)
def bone_table():
    n, _ = _mirror_nodes()
    t = {"Root": ((0, 0, 0), (0, 0, 0.18), None),
         "Hips": ((0, 0, 0.92), (0, 0, 1.06), "Root"),
         "Spine": ((0, 0, 1.06), (0, 0, 1.22), "Hips"),
         "Chest": ((0, 0, 1.22), (0, 0, 1.40), "Spine"),
         "Neck": ((0, 0, 1.40), (0, 0.0, 1.53), "Chest"),
         "Head": ((0, 0.0, 1.53), (0, 0.0, 1.76), "Neck")}
    for s, sx in (("L", 1), ("R", -1)):
        def p(k):
            return tuple(n[f"{k}_{s}"][:3])
        t[f"Shoulder.{s}"] = ((sx * 0.03, 0, 1.40), p("shoulder"), "Chest")
        t[f"UpperArm.{s}"] = (p("shoulder"), p("elbow"), f"Shoulder.{s}")
        t[f"LowerArm.{s}"] = (p("elbow"), p("wrist"), f"UpperArm.{s}")
        t[f"Hand.{s}"] = (p("wrist"), p("hand"), f"LowerArm.{s}")
        t[f"UpperLeg.{s}"] = ((sx * 0.095, 0, 0.92), p("knee"), "Hips")
        t[f"LowerLeg.{s}"] = (p("knee"), (sx * 0.10, 0.015, 0.09), f"UpperLeg.{s}")
        t[f"Foot.{s}"] = ((sx * 0.10, 0.015, 0.09), (sx * 0.10, -0.10, 0.03), f"LowerLeg.{s}")
        t[f"Toes.{s}"] = ((sx * 0.10, -0.10, 0.03), (sx * 0.10, -0.185, 0.03), f"Foot.{s}")
    return t


def armature():
    a = bpy.data.armatures.new("Rig_Humanoid")
    ob = bpy.data.objects.new("Rig_Humanoid", a)
    lpm._col("COL_LowPoly").objects.link(ob)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.mode_set(mode="EDIT")
    for name, (h, t, parent) in bone_table().items():
        e = a.edit_bones.new(name)
        e.head, e.tail = h, t
        e.roll = 0
        if parent:
            e.parent = a.edit_bones[parent]
            e.use_connect = False
    bpy.ops.object.mode_set(mode="OBJECT")
    a.display_type = "STICK"
    return ob


# --------------------------------------------------------------------------- skinning
RIGID = {  # part name prefix -> bone (side resolved from x)
    "Head": "Head", "Nose": "Head", "Ear": "Head", "Eye": "Head", "Pupil": "Head", "Brow": "Head", "Mouth": "Head",
    "Helmet": "Head", "ChinStrap": "Head", "Pack": "Chest", "PackFlap": "Chest", "PackStrap": "Chest", "Blanket": "Chest",
    "Boot": "Foot.{s}", "Sole": "Foot.{s}", "Gaiter": "LowerLeg.{s}", "Canteen": "Hips", "CanteenCap": "Hips",
}
SMOOTH = ("Body", "Head", "Helmet", "Skirt", "Collar", "Cuff", "Gaiter", "Blanket", "Canteen", "Belt")


def skin(rig, body_ob, parts):
    # body: bone-heat weights
    bpy.ops.object.select_all(action="DESELECT")
    body_ob.select_set(True); rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.parent_set(type="ARMATURE_AUTO")
    missing = [g.name for g in body_ob.vertex_groups if not any(g.index in [x.group for x in v.groups] for v in body_ob.data.vertices)]
    for m in list(body_ob.modifiers):
        body_ob.modifiers.remove(m)
    body_ob.parent = None
    for p in parts:
        base = p.name.split(".")[0].removesuffix("_R")
        side = "L" if sum(v.co.x for v in p.data.vertices) / len(p.data.vertices) > 0 else "R"
        if base in RIGID:
            g = p.vertex_groups.new(name=RIGID[base].format(s=side))
            g.add(range(len(p.data.vertices)), 1.0, "REPLACE")
            continue
        dt = p.modifiers.new("DT", "DATA_TRANSFER")
        dt.object = body_ob
        dt.use_vert_data = True
        dt.data_types_verts = {"VGROUP_WEIGHTS"}
        dt.vert_mapping = "POLYINTERP_NEAREST"
        bpy.context.view_layer.objects.active = p
        bpy.ops.object.datalayout_transfer(modifier="DT")
        bpy.ops.object.modifier_apply(modifier="DT")
    return missing


def tag_smooth(parts):
    for p in parts:
        a = p.data.attributes.new("inf_smooth", "INT", "FACE")
        flag = 1 if p.name.split(".")[0].removesuffix("_R") in SMOOTH else 0
        for i in range(len(p.data.polygons)):
            a.data[i].value = flag


def apply_shading(ob, angle=55):
    me = ob.data
    a = me.attributes["inf_smooth"]
    for p in me.polygons:
        p.use_smooth = bool(a.data[p.index].value)
    bm = bmesh.new(); bm.from_mesh(me)
    for e in bm.edges:
        if len(e.link_faces) == 2 and e.calc_face_angle(0) > math.radians(angle):
            e.smooth = False
    bm.to_mesh(me); bm.free()
    me.attributes.remove(me.attributes["inf_smooth"])


def build_character(rig, lod, mat):
    b, h, g = build_mesh(lod)
    parts = [b] + h + g
    tag_smooth(parts)
    missing = skin(rig, b, h + g)
    ob = lpm.finish(f"SK_Infantry_LOD{lod}", parts, P, budget=4000 if lod == 0 else 1500, ground=False, center=False)
    ob.data.materials.clear(); ob.data.materials.append(mat)
    apply_shading(ob)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.select_all(action="DESELECT"); ob.select_set(True)
    bpy.ops.object.vertex_group_limit_total(group_select_mode="ALL", limit=4)
    bpy.ops.object.vertex_group_normalize_all(lock_active=False)
    ob.parent = rig
    mod = ob.modifiers.new("Armature", "ARMATURE"); mod.object = rig
    if "lpm_color" in ob.data.attributes:
        ob.data.attributes.remove(ob.data.attributes["lpm_color"])
    unweighted = sum(1 for v in ob.data.vertices if not v.groups)
    print(f"SKIN LOD{lod}: bones without body weights={missing} unweighted_verts={unweighted}")
    return ob


# --------------------------------------------------------------------------- animation (procedural keys on the shared rig)
FPS = 30
X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)


def _rest_q(pb):
    return pb.bone.matrix_local.to_quaternion()


def pose(rig, rots, locs=None):
    """rots: {bone: [(axis, deg), ...]} in rest-armature axes; locs: {bone: (x, y, z)} armature-space offsets."""
    from mathutils import Quaternion
    for pb in rig.pose.bones:
        pb.rotation_mode = "QUATERNION"
        q = Quaternion()
        for axis, deg in rots.get(pb.name, []):
            q = Quaternion(Vector(axis), math.radians(deg)) @ q
        r = _rest_q(pb)
        pb.rotation_quaternion = r.inverted() @ q @ r
        off = Vector((locs or {}).get(pb.name, (0, 0, 0)))
        pb.location = r.inverted() @ off


def key_all(rig, frame):
    for pb in rig.pose.bones:
        pb.keyframe_insert("rotation_quaternion", frame=frame)
        pb.keyframe_insert("location", frame=frame)


ARM_IN = 5   # arms relaxed toward the body from the modelled 15 deg A-pose


def anim_idle(t):
    s, c = math.sin(2 * math.pi * t), math.cos(2 * math.pi * t)
    s2 = math.sin(4 * math.pi * t)
    r = {"Spine": [(X, 0.6 * s)], "Chest": [(X, 1.2 * s)], "Neck": [(X, -0.6 * s)],
         "Head": [(Z, 4 * math.sin(2 * math.pi * t + 0.8)), (X, -1.0 * c)],
         "Hips": [(Y, 0.8 * s2)]}
    for side, sx in (("L", 1), ("R", -1)):
        r[f"Shoulder.{side}"] = [(Y, sx * -0.8 * s)]
        r[f"UpperArm.{side}"] = [(Y, sx * (ARM_IN + 0.8 * s)), (X, 1.5 * c)]
        r[f"LowerArm.{side}"] = [(X, -6 - 1.5 * s)]
        r[f"UpperLeg.{side}"] = [(Y, -sx * 0.8 * s2)]
    return r, {"Hips": (0.004 * s2, 0, -0.003 + 0.002 * s)}


def _legs(phi, swing, knee_amp, knee_pow, lift=0.0):
    r = {}
    for side, ph in (("L", phi), ("R", phi + math.pi)):
        s, c = math.sin(ph), math.cos(ph)
        thigh = -swing * s - lift * max(0.0, c) ** 2
        knee = 5 + knee_amp * max(0.0, c) ** knee_pow
        r[f"UpperLeg.{side}"] = [(X, thigh)]
        r[f"LowerLeg.{side}"] = [(X, knee)]
        r[f"Foot.{side}"] = [(X, -0.7 * knee + 4 * s)]
        r[f"Toes.{side}"] = [(X, -12 * max(0.0, -s) * max(0.0, -c))]
    return r


def anim_walk(t):
    phi = 2 * math.pi * t
    s, c = math.sin(phi), math.cos(phi)
    r = _legs(phi, 24, 48, 2)
    r.update({"Hips": [(Z, 5 * s)], "Spine": [(Z, -3 * s), (X, 2)], "Chest": [(Z, -3 * s)], "Head": [(Z, 2 * s), (X, -2)]})
    for side, sx, sg in (("L", 1, 1), ("R", -1, -1)):
        r[f"UpperArm.{side}"] = [(Y, sx * ARM_IN), (X, sg * 18 * s)]
        r[f"LowerArm.{side}"] = [(X, -(10 + 12 * max(0.0, -sg * s)))]
    return r, {"Hips": (-0.012 * c, 0, 0.012 * math.cos(2 * phi) - 0.006)}


def anim_march(t):
    phi = 2 * math.pi * t
    s, c = math.sin(phi), math.cos(phi)
    r = _legs(phi, 22, 34, 3, lift=14)
    r.update({"Hips": [(Z, 2 * s)], "Spine": [(X, -1.5)], "Chest": [(X, -2.5)], "Head": [(X, 1)]})
    for side, sx, sg in (("L", 1, 1), ("R", -1, -1)):
        a = sg * s
        r[f"UpperArm.{side}"] = [(Y, sx * (ARM_IN - 1)), (X, 38 * a if a < 0 else 22 * a)]
        r[f"LowerArm.{side}"] = [(X, -4 - 10 * max(0.0, -a))]
        r[f"Hand.{side}"] = [(X, -4)]
    return r, {"Hips": (-0.008 * c, 0, 0.018 * math.cos(2 * phi) - 0.008)}


def _bump(t, a, b):
    if t <= a or t >= b:
        return 0.0
    return math.sin(math.pi * (t - a) / (b - a))


def anim_turn(t, sign=1):
    """In-place 90 deg turn; sign 1 = left (counter-clockwise from above). Rotation lives on Root."""
    e = t * t * (3 - 2 * t)
    lead, trail = ("L", "R") if sign > 0 else ("R", "L")
    r = {"Root": [(Z, sign * 90 * e)], "Head": [(Z, sign * 10 * _bump(t, 0.0, 0.7))], "Chest": [(Z, sign * 5 * _bump(t, 0.0, 0.8))]}
    for side, (a, b) in ((lead, (0.05, 0.5)), (trail, (0.45, 0.9))):
        k = _bump(t, a, b)
        r[f"UpperLeg.{side}"] = [(X, -22 * k)]
        r[f"LowerLeg.{side}"] = [(X, 5 + 40 * k)]
        r[f"Foot.{side}"] = [(X, -18 * k)]
    for side, sx in (("L", 1), ("R", -1)):
        r[f"UpperArm.{side}"] = [(Y, sx * ARM_IN), (X, 6 * _bump(t, 0.1, 0.9) * (1 if side == lead else -1))]
        r[f"LowerArm.{side}"] = [(X, -8)]
    dip = -0.015 * (_bump(t, 0.05, 0.5) + _bump(t, 0.45, 0.9))
    return r, {"Hips": (0, 0, dip)}


ANIMS = [  # name, frames, generator, loops
    ("Idle", 90, anim_idle, True),
    ("Walk", 32, anim_walk, True),
    ("March", 30, anim_march, True),
    ("Turn_L90", 30, lambda t: anim_turn(t, 1), False),
    ("Turn_R90", 30, lambda t: anim_turn(t, -1), False),
]


def get_fcurves(action):
    if hasattr(action, "fcurves"):
        return list(action.fcurves)
    out = []
    for layer in action.layers:
        for strip in layer.strips:
            for cb in getattr(strip, "channelbags", []):
                out.extend(cb.fcurves)
    return out


def bake_anims(rig):
    rig.animation_data_create()
    scene = bpy.context.scene
    scene.render.fps = FPS
    for name, n, gen, loop in ANIMS:
        act = bpy.data.actions.new(name)
        act.use_fake_user = True
        rig.animation_data.action = act
        step = 2
        for f in list(range(0, n, step)) + [n]:
            t = f / n
            if not loop:
                t = min(t, 1.0)
            rots, locs = gen(0.0 if (loop and f == n) else t)
            pose(rig, rots, locs)
            key_all(rig, f + 1)
        for fc in get_fcurves(act):
            for kp in fc.keyframe_points:
                kp.interpolation = "BEZIER"
            if loop:
                fc.modifiers.new("CYCLES")
        act.frame_range = (1, n + 1)
        act["loop"] = loop
        track = rig.animation_data.nla_tracks.new()
        track.name = name
        track.strips.new(name, 1, act)
        track.mute = True
        rig.animation_data.action = None
    pose(rig, {})
    scene.frame_start, scene.frame_end = 1, 91


# --------------------------------------------------------------------------- export
def export_glb(rig, mesh, path):
    bpy.ops.object.select_all(action="DESELECT")
    rig.select_set(True); mesh.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.export_scene.gltf(filepath=path, export_format="GLB", use_selection=True, export_yup=True,
                              export_apply=False, export_skins=True, export_animations=True,
                              export_animation_mode="ACTIONS", export_force_sampling=True, export_frame_step=1,
                              export_def_bones=False, export_reset_pose_bones=True, export_optimize_animation_size=True,
                              export_image_format="AUTO", export_materials="EXPORT", export_normals=True, export_tangents=False)
    return path


def main(out):
    out = os.path.abspath(out)
    os.makedirs(os.path.join(out, "textures"), exist_ok=True)
    lpm.reset()
    bpy.context.scene.render.fps = FPS
    mat, base, orm = material()
    rig = armature()
    lods = [build_character(rig, lod, mat) for lod in (0, 1)]
    lods[1].hide_render = True
    lods[1].hide_set(True)
    bake_anims(rig)
    for img in (base, orm):
        img.filepath_raw = os.path.join(out, "textures", img.name + ".png")
        img.file_format = "PNG"
        img.save()
    blend = lpm.save(os.path.join(out, "SK_Infantry.blend"))
    lods[1].hide_set(False)
    export_glb(rig, lods[0], os.path.join(out, "SK_Infantry.glb"))
    export_glb(rig, lods[1], os.path.join(out, "SK_Infantry_LOD1.glb"))
    for ob in lods:
        print(f"RESULT {ob.name}: tris={lpm.tri_count(ob)} verts={len(ob.data.vertices)} dims={tuple(round(x, 3) for x in ob.dimensions)}")
    print("RESULT blend", blend)


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    out = argv[argv.index("--out") + 1] if "--out" in argv else "infantry/build"
    stage = argv[argv.index("--stage") + 1] if "--stage" in argv else "full"
    if stage == "mesh":
        stage_mesh(out)
    else:
        main(out)
