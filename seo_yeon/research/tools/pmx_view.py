# Minimal PMX 2.0 reader -> Blender, renders head study views. Study only, nothing saved to repo.
# usage: blender -b --python pmx_view.py -- model.pmx outdir
import bpy, struct, sys, os, math
from mathutils import Vector

a = sys.argv[sys.argv.index("--") + 1:]
path, out = a[0], a[1]
d = open(path, "rb").read(); o = 0
def rd(fmt):
    global o; v = struct.unpack_from("<" + fmt, d, o); o += struct.calcsize("<" + fmt); return v
assert d[:4] == b"PMX "; o = 8
n = rd("B")[0]; g = rd("%dB" % n)
enc = "utf-16-le" if g[0] == 0 else "utf-8"; addl = g[1]; vis, tis, mis, bis = g[2], g[3], g[4], g[5]
def txt():
    l = rd("i")[0]; global o; s = d[o:o + l].decode(enc, "replace"); o += l; return s
def idx(size, signed=True):
    return rd({1: "b", 2: "h", 4: "i"}[size] if signed else {1: "B", 2: "H", 4: "i"}[size])[0]
for _ in range(4): txt()
V, UV = [], []
for _ in range(rd("i")[0]):
    p = rd("3f"); rd("3f"); uv = rd("2f"); rd("%df" % (4 * addl))
    t = rd("B")[0]
    if t == 0: idx(bis)
    elif t == 1: idx(bis); idx(bis); rd("f")
    elif t in (2, 4): [idx(bis) for _ in range(4)]; rd("4f")
    elif t == 3: idx(bis); idx(bis); rd("f"); rd("9f")
    rd("f")
    V.append((p[0], p[2], p[1])); UV.append((uv[0], 1 - uv[1]))   # PMX is Y-up, LH -> Blender Z-up
F = [idx(vis, False) for _ in range(rd("i")[0])]
T = [txt() for _ in range(rd("i")[0])]
mats = []
for _ in range(rd("i")[0]):
    name = txt(); txt(); diff = rd("4f"); rd("3f"); rd("f"); rd("3f"); rd("B"); rd("4f"); rd("f")
    ti = idx(tis); idx(tis); rd("B"); sh = rd("B")[0]
    rd("B") if sh else idx(tis)
    txt(); fc = rd("i")[0]
    mats.append((name, diff, ti, fc))

bpy.ops.wm.read_factory_settings(use_empty=True)
base = os.path.dirname(path); fo = 0
for name, diff, ti, fc in mats:
    tris = [tuple(F[fo + i:fo + i + 3])[::-1] for i in range(0, fc, 3)]; fo += fc
    used = sorted({v for t in tris for v in t}); rm = {v: i for i, v in enumerate(used)}
    me = bpy.data.meshes.new(name); me.from_pydata([V[v] for v in used], [], [tuple(rm[v] for v in t) for t in tris])
    uvl = me.uv_layers.new()
    for poly in me.polygons:
        for li in poly.loop_indices: uvl.data[li].uv = UV[used[me.loops[li].vertex_index]]
    mat = bpy.data.materials.new(name); mat.use_nodes = True; nt = mat.node_tree
    for nd in list(nt.nodes): nt.nodes.remove(nd)
    em = nt.nodes.new("ShaderNodeEmission"); outn = nt.nodes.new("ShaderNodeOutputMaterial")
    mix = nt.nodes.new("ShaderNodeMixShader"); tr = nt.nodes.new("ShaderNodeBsdfTransparent")
    em.inputs[0].default_value = (*diff[:3], 1)
    if ti >= 0:
        img = bpy.data.images.load(os.path.join(base, T[ti].replace("\\", "/")), check_existing=True)
        tx = nt.nodes.new("ShaderNodeTexImage"); tx.image = img
        nt.links.new(tx.outputs[0], em.inputs[0]); nt.links.new(tx.outputs[1], mix.inputs[0])
    else:
        mix.inputs[0].default_value = 1
    nt.links.new(tr.outputs[0], mix.inputs[1]); nt.links.new(em.outputs[0], mix.inputs[2]); nt.links.new(mix.outputs[0], outn.inputs[0])
    mat.surface_render_method = "DITHERED"
    me.materials.append(mat); ob = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(ob)
    print("MAT", name, fc // 3, T[ti] if ti >= 0 else "-")

# frame the head: top ~12% of model height
zs = [v[2] for v in V]; top = max(zs); h = top - min(zs)
hc = Vector((0, 0, top - 0.075 * h))
sc = bpy.context.scene; sc.render.engine = "BLENDER_EEVEE"; sc.view_settings.view_transform = "Standard"
sc.render.resolution_x = sc.render.resolution_y = 900
w = bpy.data.worlds.new("w"); w.color = (0.5, 0.5, 0.5); sc.world = w
cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam
cam.data.type = "ORTHO"
def shot(fn, az, el, scale, target):
    r = 30; a_, e = math.radians(az), math.radians(el)
    cam.location = target + Vector((math.sin(a_) * math.cos(e) * -r, -math.cos(a_) * math.cos(e) * r, math.sin(e) * r))
    cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
    cam.data.ortho_scale = scale; cam.data.clip_end = 100
    sc.render.filepath = os.path.join(out, fn); bpy.ops.render.render(write_still=True)
hs = 0.17 * h
shot("head_front_hair.png", 0, 0, hs, hc)
shot("head_34.png", 35, 0, hs, hc)
shot("head_side.png", 90, 0, hs, hc)
for ob in sc.objects:
    if ob.name in ("发","角"): ob.hide_render = True
shot("head_front.png", 0, 0, hs, hc); shot("head_34.png", 35, 0, hs, hc); shot("head_side.png", 90, 0, hs, hc)
# eye close-up: find eye-ish mesh centre via materials named with 目/眼/睫
eyes = [ob for ob in sc.objects if ob.type == "MESH" and any(k in ob.name for k in ("目", "眼", "睫", "瞳", "眉"))]
print("EYEOBJ", [o_.name for o_ in eyes])
if eyes:
    pts = [ob.matrix_world @ Vector(v.co) for ob in eyes for v in ob.data.vertices if v.co.x < 0]
    if pts:
        c = sum(pts, Vector()) / len(pts)
        shot("eye_front.png", 0, 0, 0.035 * h, c); shot("eye_34.png", -35, 0, 0.035 * h, c); shot("eye_side.png", -80, 0, 0.035 * h, c)
