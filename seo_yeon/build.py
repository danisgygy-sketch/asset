"""Seo-yeon - Witch Edition: full build entry point.

blender --background --factory-startup --python seo_yeon/build.py -- --out output/seo_yeon_witch [--stage face|full]
"""
import os
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))

import bpy  # noqa: E402

import seo_yeon.common as C  # noqa: E402
from seo_yeon.modeling import face  # noqa: E402
from seo_yeon.rendering import cameras  # noqa: E402
from seo_yeon.shaders import outline, toon_skin  # noqa: E402

T0 = time.time()


def log(*a):
    print(f"[{time.time() - T0:6.1f}s]", *a, flush=True)


def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    for name in ("CHARACTER_BODY", "CHARACTER_FACE", "CHARACTER_HAIR", "CHARACTER_OUTFIT", "CHARACTER_HAT",
                 "CHARACTER_ACCESSORIES", "CHARACTER_RIG", "CAMERAS", "LIGHTING"):
        C.col(name)


def materials_face(parts):
    skin = toon_skin.skin()
    for ob in [parts["head"]] + parts["ears"]:
        ob.data.materials.append(skin)
    eye = toon_skin.face_decal("M_SeoYeon_Eye", parts["eye_img"])
    eye_r = toon_skin.face_decal("M_SeoYeon_Eye_R", parts["eye_img_r"])
    blush = toon_skin.face_decal("M_SeoYeon_Blush", parts["blush_img"])
    for ob in parts["eyes"]:
        ob.data.materials.append(eye if ob.name.endswith("_L") else eye_r)
    for ob in parts["blush"]:
        ob.data.materials.append(blush)
    lash = toon_skin.flat("M_SeoYeon_Lash", (0.03, 0.008, 0.013))   # ref plum-brown, linear
    for ob in parts["lashes"] + parts["brows"]:
        ob.data.materials.append(lash)
    parts["mouth"].data.materials.append(toon_skin.flat("M_SeoYeon_Mouth", (0.38, 0.13, 0.12)))
    soft = toon_skin.flat("M_SeoYeon_SoftMark", (0.80, 0.42, 0.38))      # nose tip + lower-lip hint
    for ob in (parts["nose"], parts["lip"]):
        ob.data.materials.append(soft)
    for ob in parts["eyes"] + parts["blush"] + parts["brows"] + [parts["mouth"], parts["lip"], parts["nose"]]:
        ob.visible_shadow = False               # face decals must not cast shadows onto the face
    parts["head"].visible_shadow = False        # self-shadow on the head shows as blotches with edited normals
    outline.add(parts["head"], 0.0010)
    for ob in parts["ears"]:
        outline.add(ob, 0.0008)


def stage_face(out):
    reset()
    parts = face.build()
    materials_face(parts)
    log("face built:", ", ".join(o.name for o in bpy.data.objects if o.type == "MESH"))
    cameras.setup((700, 700))
    r = os.path.join(out, "renders", "checkpoint_face")
    paths = []
    for v, (az, el) in (("front", (0, 0)), ("three_quarter", (35, 5)), ("right", (-90, 0))):
        cam = cameras.camera("CAM_Face_" + v, az, el, (0, 0, face.CHIN + 0.11), 0.30)
        paths.append(cameras.render(cam, os.path.join(r, f"face_{v}.png")))
    cameras.sheet(paths, os.path.join(r, "face_sheet.png"), ["front", "3/4", "side"])
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(out, "checkpoint_face.blend"))
    log("saved")


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    out = os.path.abspath(argv[argv.index("--out") + 1] if "--out" in argv else "output/seo_yeon_witch")
    stage = argv[argv.index("--stage") + 1] if "--stage" in argv else "full"
    os.makedirs(out, exist_ok=True)
    if stage == "face":
        stage_face(out)
