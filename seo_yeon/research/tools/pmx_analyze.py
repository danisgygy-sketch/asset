# Numeric study of a PMX head: per-part topology, layer offsets from the face skin, UV regions, head ratios,
# plus wireframe renders of the eye parts. Study only (prints numbers / pngs to scratch).
# usage: blender -b --python pmx_analyze.py -- model.pmx outdir
import bpy, bmesh, sys, os, json, math, runpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

a = sys.argv[sys.argv.index("--") + 1:]
out = a[1]
# reuse the importer (it also renders; cheap enough) -> objects are in the scene afterwards
sys.argv = [sys.argv[0], "--", a[0], os.path.join(out, "_v")]
os.makedirs(os.path.join(out, "_v"), exist_ok=True)
runpy.run_path(os.path.join(os.path.dirname(__file__), "pmx_view.py"))
sc = bpy.context.scene
for ob in sc.objects: ob.hide_render = False
ob = {o.name: o for o in sc.objects if o.type == "MESH"}
face = ob["面1"]
bvh = BVHTree.FromObject(face, bpy.context.evaluated_depsgraph_get())

def verts(o): return [o.matrix_world @ v.co for v in o.data.vertices]
fz = [v.z for v in verts(face)]; fx = [v.x for v in verts(face)]; fy = [v.y for v in verts(face)]
head = dict(face_h=max(fz) - min(fz), face_w=max(fx) - min(fx), face_d=max(fy) - min(fy))
H = head["face_h"]
rep = {"head": head, "parts": {}}
for name in ("睫", "二重", "眉", "目", "目星", "白目", "面2"):
    o = ob.get(name)
    if not o: continue
    vs = [v for v in verts(o) if v.x < 0]          # one side (character's right = -x)
    if not vs: vs = verts(o)
    off = []
    for v in vs:
        loc, nrm, _, dist = bvh.find_nearest(v)
        if loc is None: continue
        s = 1 if (v - loc).dot(Vector((0, -1, 0))) > 0 else -1     # + = in front of skin (face looks -y)
        off.append(s * dist)
    bm = bmesh.new(); bm.from_mesh(o.data)
    bound = sum(1 for e in bm.edges if e.is_boundary)
    islands = 0; seen = set()
    for f in bm.faces:
        if f.index in seen: continue
        islands += 1; st = [f]
        while st:
            g = st.pop()
            if g.index in seen: continue
            seen.add(g.index)
            st += [h for e in g.edges for h in e.link_faces if h.index not in seen]
    quads_like = sum(1 for f in bm.faces if len(f.verts) == 4)
    uv = o.data.uv_layers[0].data
    us = [l.uv[0] for l in uv]; vv = [l.uv[1] for l in uv]
    xs = [v.x for v in vs]; zs = [v.z for v in vs]; ys = [v.y for v in vs]
    rep["parts"][name] = dict(
        verts=len(o.data.vertices), tris=len(o.data.polygons), islands_both_sides=islands, boundary_edges=bound,
        bbox_w_over_H=round((max(xs) - min(xs)) / H, 4), bbox_h_over_H=round((max(zs) - min(zs)) / H, 4),
        centre_x_over_H=round(sum(xs) / len(xs) / H, 4), centre_z_from_top_over_H=round((max(fz) - sum(zs) / len(zs)) / H, 4),
        depth_span_over_H=round((max(ys) - min(ys)) / H, 4),
        skin_offset_mm=dict(min=round(min(off) * 1000 * 1.62 / 1.62, 3), med=round(sorted(off)[len(off) // 2] * 1000, 3), max=round(max(off) * 1000, 3)) if off else None,
        skin_offset_over_H=dict(min=round(min(off) / H, 5), med=round(sorted(off)[len(off) // 2] / H, 5), max=round(max(off) / H, 5)) if off else None,
        uv_box=[round(min(us), 3), round(min(vv), 3), round(max(us), 3), round(max(vv), 3)])
    bm.free()
json.dump(rep, open(os.path.join(out, "analysis.json"), "w"), ensure_ascii=False, indent=1)
print(json.dumps(rep, ensure_ascii=False, indent=1))

# wireframe overlays of the eye parts, one colour per part, front + side
cols = {"睫": (1, 0.1, 0.1), "二重": (1, 0.6, 0), "眉": (0, 0.6, 1), "目": (0.6, 0, 1), "白目": (0, 0.8, 0.3), "目星": (1, 1, 0)}
for n, o in ob.items():
    o.hide_render = n not in cols and n != "面1"
for n, c in cols.items():
    if n not in ob: continue
    o = ob[n]; w = o.modifiers.new("w", "WIREFRAME"); w.thickness = 0.0004 * H / 0.25; w.use_replace = False
    m = bpy.data.materials.new("wf" + n); m.use_nodes = True
    em = m.node_tree.nodes.new("ShaderNodeEmission"); em.inputs[0].default_value = (*c, 1)
    m.node_tree.links.new(em.outputs[0], m.node_tree.nodes["Material Output"].inputs[0])
    o.data.materials.append(m); w.material_offset = len(o.data.materials) - 1
cam = sc.camera
pts = [v for n in ("白目", "睫") if n in ob for v in verts(ob[n]) if v.x < 0]
c = sum(pts, Vector()) / len(pts)
for fn, az in (("wire_front.png", 0), ("wire_34.png", -35), ("wire_side.png", -90)):
    r = 30; a_ = math.radians(az)
    cam.location = c + Vector((math.sin(a_) * -r, -math.cos(a_) * r, 0))
    cam.rotation_euler = (c - cam.location).to_track_quat("-Z", "Y").to_euler()
    cam.data.ortho_scale = 0.16 * H
    sc.render.filepath = os.path.join(out, fn); bpy.ops.render.render(write_still=True)
