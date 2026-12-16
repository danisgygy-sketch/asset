"""Re-import an exported GLB into a clean scene, check it, and render reference + animation sheets from the import.

blender -b --factory-startup --python infantry/src/validate.py -- --glb infantry/build/SK_Infantry.glb --out infantry/renders [--no-render]
Exit code 1 if any check fails.
"""
import json
import math
import os
import struct
import sys

import bpy
from mathutils import Vector

argv = sys.argv[sys.argv.index("--") + 1:]
GLB = os.path.abspath(argv[argv.index("--glb") + 1])
OUT = os.path.abspath(argv[argv.index("--out") + 1])
RENDER = "--no-render" not in argv
EXPECT_ANIMS = {"Idle", "Walk", "March", "Turn_L90", "Turn_R90"}
os.makedirs(OUT, exist_ok=True)
fails, report = [], {"glb": GLB, "bytes": os.path.getsize(GLB)}


def check(ok, msg):
    print(("PASS " if ok else "FAIL ") + msg)
    if not ok:
        fails.append(msg)


# ---- 1. raw container: magic, JSON chunk, texture sizes
with open(GLB, "rb") as f:
    data = f.read()
magic, ver, length = struct.unpack_from("<4sII", data, 0)
check(magic == b"glTF" and ver == 2 and length == len(data), f"GLB header ({magic}, v{ver}, {length} bytes)")
jlen, jtype = struct.unpack_from("<II", data, 12)
gj = json.loads(data[20:20 + jlen])
report["gltf"] = {k: len(gj.get(k, [])) for k in ("meshes", "materials", "textures", "images", "skins", "animations", "nodes")}
check(len(gj.get("materials", [])) == 1, f"one material ({len(gj.get('materials', []))})")
check(len(gj.get("skins", [])) == 1, "one skin")

# ---- 2. clean scene import
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=GLB)
meshes = [o for o in bpy.data.objects if o.type == "MESH" and any(m.type == "ARMATURE" for m in o.modifiers)]  # skip importer bone-shape helper
rigs = [o for o in bpy.data.objects if o.type == "ARMATURE"]
check(len(meshes) == 1 and len(rigs) == 1, f"import: {len(meshes)} mesh, {len(rigs)} armature")
me, rig = meshes[0], rigs[0]
me.data.calc_loop_triangles()
tris = len(me.data.loop_triangles)
dg = bpy.context.evaluated_depsgraph_get()
bb = [me.matrix_world @ Vector(c) for c in me.bound_box]
zs, xs, ys = [v.z for v in bb], [v.x for v in bb], [v.y for v in bb]
report.update(tris=tris, verts=len(me.data.vertices), bones=len(rig.data.bones),
              height=round(max(zs) - min(zs), 3), base_z=round(min(zs), 4), center_x=round((max(xs) + min(xs)) / 2, 4))
check(abs(min(zs)) < 0.005, f"feet on ground (min z {min(zs):.4f})")
check(abs((max(xs) + min(xs)) / 2) < 0.01, "centred on X")
check(1.7 < max(zs) - min(zs) < 1.9, f"height {max(zs) - min(zs):.3f} m")
check(me.data.uv_layers.active is not None, "UVs present")
check(len(me.data.materials) == 1, "single material slot")
imgs = [i for i in bpy.data.images if i.size[0] > 0]
report["images"] = {i.name: list(i.size) for i in imgs}
check(all(tuple(i.size) == (512, 512) for i in imgs) and len(imgs) >= 1, f"textures 512x512: {report['images']}")
# weights
ng = [len([g for g in v.groups if g.weight > 1e-4]) for v in me.data.vertices]
check(min(ng) >= 1 and max(ng) <= 4, f"every vertex 1..4 influences (min {min(ng)}, max {max(ng)})")
# geometry health
import bmesh
bm = bmesh.new(); bm.from_mesh(me.data)
degenerate = sum(1 for f in bm.faces if f.calc_area() < 1e-9)
loose = sum(1 for v in bm.verts if not v.link_edges)
bm.free()
check(degenerate == 0 and loose == 0, f"no degenerate faces ({degenerate}) / loose verts ({loose})")
# animations
acts = {a.name.split("_SK_")[0].split("|")[-1]: a for a in bpy.data.actions}
report["animations"] = {n: [round(x) for x in a.frame_range] for n, a in acts.items()}
names = {g["name"] for g in gj.get("animations", [])}
check(EXPECT_ANIMS <= names, f"animations in file: {sorted(names)}")


# ---- 3. renders from the imported file
def setup_render(res=(640, 900)):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_EEVEE"
    sc.render.resolution_x, sc.render.resolution_y = res
    sc.render.film_transparent = False
    sc.view_settings.view_transform = "AgX"
    sc.view_settings.look = "AgX - Medium High Contrast"
    w = bpy.data.worlds.new("W"); sc.world = w
    w.use_nodes = True
    w.node_tree.nodes["Background"].inputs[0].default_value = (0.62, 0.64, 0.66, 1)
    w.node_tree.nodes["Background"].inputs[1].default_value = 0.9
    for name, rot, e in (("Key", (50, 0, -35), 4.0), ("Fill", (60, 0, 140), 1.2)):
        l = bpy.data.lights.new(name, "SUN"); l.energy = e; l.angle = math.radians(8)
        o = bpy.data.objects.new(name, l); sc.collection.objects.link(o)
        o.rotation_euler = [math.radians(a) for a in rot]
    bpy.ops.mesh.primitive_plane_add(size=6)
    floor = bpy.context.active_object
    m = bpy.data.materials.new("Floor"); m.use_nodes = True
    m.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.42, 0.42, 0.40, 1)
    floor.data.materials.append(m)
    cam = bpy.data.objects.new("Cam", bpy.data.cameras.new("Cam")); sc.collection.objects.link(cam)
    sc.camera = cam
    return sc, cam


def aim(cam, az_deg, elev_deg, dist, target=(0, 0, 0.9), ortho=None):
    az, el = math.radians(az_deg), math.radians(elev_deg)
    t = Vector(target)
    # az 0 = in front of the character (Blender -Y after import), 90 = character's left side
    cam.location = t + Vector((math.sin(az) * math.cos(el), -math.cos(az) * math.cos(el), math.sin(el))) * dist
    cam.rotation_euler = (t - cam.location).to_track_quat("-Z", "Y").to_euler()
    if ortho:
        cam.data.type = "ORTHO"; cam.data.ortho_scale = ortho
    else:
        cam.data.type = "PERSP"; cam.data.lens = 50


def set_action(name):
    a = acts[name]
    rig.animation_data_create()
    for tr in rig.animation_data.nla_tracks:
        tr.mute = True
    rig.animation_data.action = a
    if hasattr(rig.animation_data, "action_slot") and a.slots:
        rig.animation_data.action_slot = a.slots[0]


def tile(paths, cols, out, labels=None):
    from PIL import Image, ImageDraw
    ims = [Image.open(p).convert("RGB") for p in paths]
    w, h = ims[0].size
    rows = math.ceil(len(ims) / cols)
    sheet = Image.new("RGB", (w * cols, h * rows), (40, 40, 40))
    d = ImageDraw.Draw(sheet)
    for i, im in enumerate(ims):
        x, y = (i % cols) * w, (i // cols) * h
        sheet.paste(im, (x, y))
        if labels:
            d.text((x + 10, y + 8), labels[i], fill=(20, 20, 20))
    sheet.save(out)
    for p in paths:
        os.remove(p)
    return out


if RENDER:
    sc, cam = setup_render()
    stem = os.path.splitext(os.path.basename(GLB))[0]
    # reference views in bind pose (no action)
    if rig.animation_data:
        rig.animation_data.action = None
        for tr in rig.animation_data.nla_tracks:
            tr.mute = True
    for pb in rig.pose.bones:
        pb.matrix_basis.identity()
    paths = []
    for view, az in (("front", 0), ("side", 90), ("back", 180), ("three_quarter", 35)):
        aim(cam, az, 4 if view != "three_quarter" else 15, 8, ortho=2.05 if view != "three_quarter" else None)
        if view == "three_quarter":
            cam.data.lens = 85
        p = os.path.join(OUT, f"{stem}_{view}.png")
        sc.render.filepath = p
        bpy.ops.render.render(write_still=True)
        paths.append(p)
    from PIL import Image
    ims = [Image.open(p).convert("RGB") for p in paths]
    w, h = ims[0].size
    sheet = Image.new("RGB", (w * len(ims), h))
    for i, im in enumerate(ims):
        sheet.paste(im, (i * w, 0))
    sheet.save(os.path.join(OUT, f"{stem}_reference_sheet.png"))
    # animation contact sheet: 6 frames per action, three-quarter view
    sc.render.resolution_x, sc.render.resolution_y = 300, 420
    aim(cam, 35, 12, 8); cam.data.lens = 85
    frames, labels = [], []
    for name in ["Idle", "Walk", "March", "Turn_L90", "Turn_R90"]:
        set_action(name)
        f0, f1 = acts[name].frame_range
        for k in range(6):
            f = int(round(f0 + (f1 - f0) * k / 6)) if name.startswith(("Idle", "Walk", "March")) else int(round(f0 + (f1 - f0) * k / 5))
            sc.frame_set(f)
            p = os.path.join(OUT, f"_tmp_{name}_{k}.png")
            sc.render.filepath = p
            bpy.ops.render.render(write_still=True)
            frames.append(p); labels.append(f"{name} f{f}")
    tile(frames, 6, os.path.join(OUT, f"{stem}_animation_sheet.png"), labels)

report["fails"] = fails
with open(os.path.join(OUT, os.path.splitext(os.path.basename(GLB))[0] + "_validation.json"), "w") as f:
    json.dump(report, f, indent=2)
print("VALIDATION", "OK" if not fails else f"FAILED {fails}")
sys.exit(1 if fails else 0)
