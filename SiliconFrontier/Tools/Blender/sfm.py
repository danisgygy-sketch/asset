"""sfm.py - Silicon Frontier modelling kit (Blender, headless). Low-poly with bevels, one shared palette atlas,
named sub-objects for animation (fan_/belt_/screen_/led_/arm_/leg_ ...).  Z up, -Y front, metres."""
import math, os, sys
import bpy, bmesh
from mathutils import Matrix, Vector
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import palette as P

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)

def _M(x=0, y=0, z=0, rx=0, ry=0, rz=0):
    return Matrix.Translation((x, y, z)) @ Matrix.Rotation(math.radians(rz), 4, 'Z') @ Matrix.Rotation(math.radians(ry), 4, 'Y') @ Matrix.Rotation(math.radians(rx), 4, 'X')

class G:
    """A mesh group (one Blender object). uv=None -> flat palette cell; uv='cube' keeps default 0..1 UVs (belts, screens)."""
    def __init__(s):
        s.bm = bmesh.new(); s.uvl = s.bm.loops.layers.uv.new("UVMap")

    def _faces(s, verts):
        return list({f for v in verts for f in v.link_faces})

    def _paint(s, faces, mat):
        u, v = P.uv(mat)
        for f in faces:
            if f.is_valid:
                for l in f.loops: l[s.uvl].uv = (u, v)

    def _finish(s, verts, mat, bevel, uvmode):
        faces = s._faces(verts)
        if uvmode is None: s._paint(faces, mat)
        if bevel > 0:
            edges = list({e for f in faces for e in f.edges})
            r = bmesh.ops.bevel(s.bm, geom=edges, offset=bevel, segments=1, affect='EDGES', clamp_overlap=True)
            if uvmode is None: s._paint(r['faces'], mat); s._paint([f for f in faces if f.is_valid], mat)

    def box(s, x, y, z, sx, sy, sz, mat="warm_white", bevel=0.03, rz=0, rx=0, ry=0, anchor="b", uv=None):
        r = bmesh.ops.create_cube(s.bm, size=1.0, calc_uvs=(uv == "cube")); vs = r['verts']
        bmesh.ops.scale(s.bm, verts=vs, vec=(sx, sy, sz))
        if anchor == "b": bmesh.ops.translate(s.bm, verts=vs, vec=(0, 0, sz / 2))
        bmesh.ops.transform(s.bm, matrix=_M(x, y, z, rx, ry, rz), verts=vs)
        s._finish(vs, mat, 0 if uv == "cube" else min(bevel, min(sx, sy, sz) * .45), uv); return s

    def cyl(s, x, y, z, r, h, mat="steel_gray", seg=10, r2=None, bevel=0.0, rx=0, ry=0, rz=0, anchor="b"):
        res = bmesh.ops.create_cone(s.bm, cap_ends=True, cap_tris=False, segments=seg, radius1=r, radius2=(r if r2 is None else r2), depth=h); vs = res['verts']
        if anchor == "b": bmesh.ops.translate(s.bm, verts=vs, vec=(0, 0, h / 2))
        bmesh.ops.transform(s.bm, matrix=_M(x, y, z, rx, ry, rz), verts=vs)
        s._finish(vs, mat, min(bevel, r * .4, h * .4) if bevel else 0, None); return s

    def ball(s, x, y, z, r, mat="skin1", sx=1, sy=1, sz=1, seg=8):
        res = bmesh.ops.create_uvsphere(s.bm, u_segments=seg, v_segments=max(4, seg // 2 + 1), radius=r); vs = res['verts']
        bmesh.ops.scale(s.bm, verts=vs, vec=(sx, sy, sz)); bmesh.ops.transform(s.bm, matrix=_M(x, y, z), verts=vs)
        s._paint(s._faces(vs), mat); return s

    def poly(s, pts, h, x=0, y=0, z=0, mat="warm_white", rz=0, bevel=0.0):
        """Extrude a convex 2D outline (list of (px,py)) upward by h."""
        vs = [s.bm.verts.new((px, py, 0)) for px, py in pts]; f = s.bm.faces.new(vs)
        ex = bmesh.ops.extrude_face_region(s.bm, geom=[f]); nv = [e for e in ex['geom'] if isinstance(e, bmesh.types.BMVert)]
        bmesh.ops.translate(s.bm, verts=nv, vec=(0, 0, h)); allv = vs + nv
        bmesh.ops.transform(s.bm, matrix=_M(x, y, z, 0, 0, rz), verts=allv)
        bmesh.ops.recalc_face_normals(s.bm, faces=s._faces(allv)); s._finish(allv, mat, bevel, None); return s

    def text(s, string, x, y, z, size=1.0, depth=0.1, mat="logo_cyan", rx=90, rz=0, bold=True):
        cu = bpy.data.curves.new("t", 'FONT'); cu.body = string; cu.size = size; cu.extrude = depth / 2; cu.align_x = 'CENTER'; cu.align_y = 'CENTER'
        ob = bpy.data.objects.new("t", cu); bpy.context.scene.collection.objects.link(ob)
        dg = bpy.context.evaluated_depsgraph_get(); me = bpy.data.meshes.new_from_object(ob.evaluated_get(dg))
        b2 = bmesh.new(); b2.from_mesh(me); vm = {}
        nv = []
        for v in b2.verts: nv.append(s.bm.verts.new(v.co)); vm[v] = nv[-1]
        for f in b2.faces:
            try: s.bm.faces.new([vm[v] for v in f.verts])
            except ValueError: pass
        bmesh.ops.transform(s.bm, matrix=_M(x, y, z, rx, 0, rz), verts=nv); s._paint(s._faces(nv), mat)
        b2.free(); bpy.data.objects.remove(ob); bpy.data.curves.remove(cu); return s

    def quad(s, cx, cy, cz, w, h, facing="-Y", urep=1.0, vrep=1.0, rot=0):
        """Flat rectangle with 0..urep x 0..vrep UVs (animated surfaces: belts, screens)."""
        a, b = w / 2, h / 2
        pts = {"-Y": [(-a, 0, -b), (a, 0, -b), (a, 0, b), (-a, 0, b)], "+Y": [(a, 0, -b), (-a, 0, -b), (-a, 0, b), (a, 0, b)],
               "+X": [(0, -a, -b), (0, a, -b), (0, a, b), (0, -a, b)], "-X": [(0, a, -b), (0, -a, -b), (0, -a, b), (0, a, b)],
               "+Z": [(-a, -b, 0), (a, -b, 0), (a, b, 0), (-a, b, 0)]}[facing]
        vs = [s.bm.verts.new((cx + p[0], cy + p[1], cz + p[2])) for p in pts]; f = s.bm.faces.new(vs)
        for l, uv in zip(f.loops, [(0, 0), (urep, 0), (urep, vrep), (0, vrep)]): l[s.uvl].uv = uv
        return s

    def to_object(s, name, pivot=(0, 0, 0), parent=None, mat_name="SF_Atlas"):
        bmesh.ops.remove_doubles(s.bm, verts=s.bm.verts, dist=1e-5)
        me = bpy.data.meshes.new(name); s.bm.to_mesh(me); s.bm.free()
        me.transform(Matrix.Translation(Vector(pivot) * -1))
        for p in me.polygons: p.use_smooth = False
        m = bpy.data.materials.get(mat_name) or bpy.data.materials.new(mat_name); me.materials.append(m)
        ob = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(ob); ob.location = pivot
        if parent: ob.parent = parent
        return ob

class Model:
    def __init__(s, name):
        s.name = name; s.root = bpy.data.objects.new(name, None); bpy.context.scene.collection.objects.link(s.root); s.parts = {}

    def g(s, key="body"):
        if key not in s.parts: s.parts[key] = (G(), (0, 0, 0))
        return s.parts[key][0]

    def anim(s, key, pivot):
        """A separate named group (animated part) whose origin sits at `pivot`."""
        if key not in s.parts: s.parts[key] = (G(), pivot)
        return s.parts[key][0]

    def empty(s, name, pos):
        e = bpy.data.objects.new(name, None); bpy.context.scene.collection.objects.link(e); e.parent = s.root; e.location = pos; return e

    def tris(s):
        n = 0
        for k, (g, pv) in s.parts.items(): n += sum(len(f.verts) - 2 for f in g.bm.faces)
        return n

    def export(s, path):
        n = s.tris()
        for k, (g, pv) in list(s.parts.items()): s.to = g.to_object(k, pv, s.root)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        bpy.ops.object.select_all(action='DESELECT'); s.root.select_set(True)
        for c in s.root.children_recursive: c.select_set(True)
        bpy.context.view_layer.objects.active = s.root
        bpy.ops.export_scene.fbx(filepath=path, use_selection=True, apply_scale_options='FBX_SCALE_NONE', axis_forward='-Z', axis_up='Y',
                                 use_mesh_modifiers=True, mesh_smooth_type='FACE', object_types={'MESH', 'EMPTY'}, bake_anim=False, path_mode='STRIP')
        print("[sfm] %-28s %5d tris  -> %s" % (s.name, n, os.path.relpath(path)))
        return n
