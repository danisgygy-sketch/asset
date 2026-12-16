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
from seo_yeon.rigging import eye_controls  # noqa: E402
from seo_yeon.shaders import anime_eye_base, anime_eye_highlight, anime_iris, outline, toon_skin  # noqa: E402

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
    e = parts["eye"]
    im = e["images"]
    groups = (("sclera", anime_eye_base.sclera(im["sclera"])), ("iris", anime_iris.iris(im["iris"])),
              ("highlight", anime_eye_highlight.highlight()), ("shadow", anime_eye_base.lid_shadow()),
              ("lash", anime_eye_base.lash(im["lash"])), ("wedge", anime_eye_base.wedge()),
              ("lowlash", anime_eye_base.flat_line("M_SeoYeon_LowerLash", (0.24, 0.11, 0.14))),   # ref: dark lower lash
              ("crease", anime_eye_base.flat_line("M_SeoYeon_Crease", (0.888, 0.632, 0.604))))
    for key, mat in groups:
        for ob in e[key]:
            ob.data.materials.append(mat)
            ob.visible_shadow = False
    blush = toon_skin.face_decal("M_SeoYeon_Blush", parts["blush_img"])
    for ob in parts["blush"]:
        ob.data.materials.append(blush)
    brow = toon_skin.flat("M_SeoYeon_Brow", (0.03, 0.008, 0.013))   # ref plum-brown, linear
    for ob in parts["brows"]:
        ob.data.materials.append(brow)
    parts["mouth"].data.materials.append(toon_skin.flat("M_SeoYeon_Mouth", (0.38, 0.13, 0.12)))
    soft = toon_skin.flat("M_SeoYeon_SoftMark", (0.80, 0.42, 0.38))      # nose tip + lower-lip hint
    for ob in (parts["nose"], parts["lip"]):
        ob.data.materials.append(soft)
    for ob in parts["blush"] + parts["brows"] + [parts["mouth"], parts["lip"], parts["nose"]]:
        ob.visible_shadow = False               # face decals must not cast shadows onto the face
    parts["head"].visible_shadow = False        # self-shadow on the head shows as blotches with edited normals
    # lid-margin walls inside the sockets: darker warm skin so they read as lid thickness, not a pale block
    margin = toon_skin.flat("M_SeoYeon_LidMargin", (0.78, 0.52, 0.50))
    head = parts["head"]
    head.data.materials.append(margin)
    rim = [0] * len(head.data.vertices)
    head.data.attributes["eye_rim"].data.foreach_get("value", rim)
    for poly in head.data.polygons:
        if all(rim[i] == 1 for i in poly.vertices):
            poly.material_index = len(head.data.materials) - 1
    outline.add(parts["head"], 0.0010, vgroup="OutlineW")   # no outline shell inside the eye sockets
    for ob in parts["ears"]:
        outline.add(ob, 0.0008)


def rig_eyes(parts):
    e = parts["eye"]
    arm = eye_controls.build(e["balls"], (0, 0.01, face.CHIN + 0.10))
    for ob in e["iris"] + e["highlight"]:
        eye_controls.bone_parent(ob, arm, "Eye_L" if ob.name.endswith("_L") else "Eye_R")
    parts["rig"] = arm
    return arm


def stage_face(out):
    reset()
    parts = face.build(tex_dir=os.path.join(HERE, "textures", "eyes"))
    materials_face(parts)
    rig_eyes(parts)
    log("eye socket check (min skin->eyeball gap, mm):", parts["eye"]["check"], "keys:", parts["eye"]["keys"])
    log("face built:", ", ".join(o.name for o in bpy.data.objects if o.type == "MESH"))
    cameras.setup((700, 700))
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(out, "checkpoint_face.blend"))   # save before renders (lavapipe can crash)
    log("saved")
    r = os.path.join(out, "renders", "checkpoint_face")
    paths = []
    for v, (az, el) in (("front", (0, 0)), ("three_quarter", (35, 5)), ("right", (-90, 0))):
        cam = cameras.camera("CAM_Face_" + v, az, el, (0, 0, face.CHIN + 0.11), 0.30)
        paths.append(cameras.render(cam, os.path.join(r, f"face_{v}.png")))
    cameras.sheet(paths, os.path.join(r, "face_sheet.png"), ["front", "3/4", "side"])


DESIGNS = {   # Mode B: reference-free variants from parameters only (same head, separate build, never mixed with Mode A)
    "soft_moe": dict(eye_width=0.050, eye_height=0.040, iris_scale=0.66, iris_ratio=1.12, outer_corner_angle=0.05,
                     wing=0.04, blade=False, lash_count=2,
                     iris_colors=((0.10, 0.18, 0.40), (0.30, 0.55, 0.90), (0.70, 0.88, 1.0))),
    "elegant": dict(eye_width=0.054, eye_height=0.031, iris_scale=0.56, iris_ratio=1.18, outer_corner_angle=0.14,
                    wing=0.12, blade=True, lash_count=3,
                    iris_colors=((0.20, 0.08, 0.30), (0.55, 0.30, 0.80), (0.85, 0.70, 1.0))),
    "sharp_rpg": dict(eye_width=0.052, eye_height=0.026, iris_scale=0.50, iris_ratio=1.25, outer_corner_angle=0.22,
                      wing=0.16, blade=True, lash_count=4, upper_lid_thickness=0.12,
                      iris_colors=((0.30, 0.03, 0.05), (0.80, 0.15, 0.12), (1.0, 0.55, 0.35))),
}


def stage_eye_design(out):
    from seo_yeon.modeling import eye_geometry as EG
    r = os.path.join(HERE, "renders")
    fronts, quarters = [], []
    for name, cfg in DESIGNS.items():
        reset()
        parts = face.build(spec=EG.design_spec(cfg), eye_w=cfg["eye_width"], eye_vs=1.0)
        materials_face(parts)
        rig_eyes(parts)
        log(name, "socket check:", parts["eye"]["check"])
        cameras.setup((800, 420))
        t = (0, -0.07, face.CHIN + face.EYE_H + 0.004)
        fronts.append(cameras.render(cameras.camera("CAM_D_front", 0, 0, t, 0.20), os.path.join(r, "_tmp", f"d_{name}_f.png")))
        quarters.append(cameras.render(cameras.camera("CAM_D_34", 35, 4, t, 0.20), os.path.join(r, "_tmp", f"d_{name}_q.png")))
    cameras.sheet(fronts, os.path.join(r, "design_front.png"), list(DESIGNS))
    cameras.sheet(quarters, os.path.join(r, "design_three_quarter.png"), list(DESIGNS))


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    out = os.path.abspath(argv[argv.index("--out") + 1] if "--out" in argv else "output/seo_yeon_witch")
    stage = argv[argv.index("--stage") + 1] if "--stage" in argv else "full"
    os.makedirs(out, exist_ok=True)
    if stage == "face":
        stage_face(out)
    elif stage == "eye_design":
        stage_eye_design(out)
