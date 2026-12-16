"""Eye diagnostics: render-based checks of the eye system (a script that runs is not proof the eye looks right).

blender -b --factory-startup --python seo_yeon/tests/eye_diagnostics.py -- [--blend output/seo_yeon_witch/checkpoint_face.blend]
                                                                         [--only closeup]
Writes to seo_yeon/renders/:
  eye_diagnostics.png   A base (no lashes) | B + upper lash | C lashes only | D complete | E 3/4 | F side
  eye_gaze.png          centre / left / right / up / down
  eye_expressions.png   neutral, Blink_L, Blink_Both 0.5, Blink_Both, Squint, Wide, Happy, Sad, Surprised
  eye_lighting.png      key light from front / side / three-quarter
  reference_front.png   front close-up | reference eye panel | 50% overlay (same eye-unit framing)
  reference_three_quarter.png, reference_side.png, eye_views.png (front ortho/persp, 3/4 L/R, side, close-up)
"""
import math
import os
import sys

import bpy
from mathutils import Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, ROOT)

from seo_yeon.modeling import face  # noqa: E402
from seo_yeon.rendering import cameras  # noqa: E402
from seo_yeon.rigging import eye_controls  # noqa: E402

OUT = os.path.join(ROOT, "seo_yeon", "renders")
REF = "/root/.claude/uploads/11d87a52-3f2d-584a-b649-cb65e20d51ac/59813d6e-image.png"
REF_EYE_PANEL = (1345, 60, 1515, 200)
TMP = os.path.join(OUT, "_tmp")
EZ = face.CHIN + face.EYE_H


def objs(*keys):
    return [o for o in bpy.data.objects if o.type == "MESH" and any(k in o.name for k in keys)]


def show(obs, on):
    for o in obs:
        o.hide_render = not on


def cam(name, loc, target, ortho=None, lens=None):
    c = bpy.data.objects.get(name) or bpy.data.objects.new(name, bpy.data.cameras.new(name))
    if c.name not in bpy.context.scene.collection.all_objects:
        bpy.context.scene.collection.objects.link(c)
    c.location = loc
    c.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    if lens:
        c.data.type, c.data.lens = "PERSP", lens
    else:
        c.data.type, c.data.ortho_scale = "ORTHO", ortho
    c.data.clip_start, c.data.clip_end = 0.01, 50
    return c


def orbit(name, az, el, target, ortho, dist=2.0):
    a, e = math.radians(az), math.radians(el)
    d = Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e)))
    return cam(name, Vector(target) + d * dist, target, ortho)


def shot(c, name, res=(900, 600)):
    sc = bpy.context.scene
    sc.render.resolution_x, sc.render.resolution_y = res
    return cameras.render(c, os.path.join(TMP, name + ".png"))


def sheet(paths, out, labels):
    return cameras.sheet(paths, os.path.join(OUT, out), labels)


def eye_l_center():
    return Vector((face.EYE_X + 0.002, -0.07, EZ + 0.004))


def keys(**vals):
    head = bpy.data.objects["SeoYeon_Head"]
    for kb in head.data.shape_keys.key_blocks[1:]:
        kb.value = vals.get(kb.name, 0.0)
    bpy.context.view_layer.update()


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    blend = argv[argv.index("--blend") + 1] if "--blend" in argv else os.path.join(ROOT, "output", "seo_yeon_witch",
                                                                                   "checkpoint_face.blend")
    only = argv[argv.index("--only") + 1] if "--only" in argv else None
    bpy.ops.wm.open_mainfile(filepath=blend)
    cameras.setup((900, 600))
    sc = bpy.context.scene
    sc.eevee.taa_render_samples = 32
    os.makedirs(TMP, exist_ok=True)
    arm = bpy.data.objects.get("SeoYeon_FaceRig")
    le = eye_l_center()
    both = Vector((0, -0.07, EZ + 0.004))
    lashes = objs("Lash_", "Crease_")
    upper = objs("Lash_Upper")

    run = (lambda part: only in (None, part))   # one section per process: lavapipe crashes in long sessions
    if run("closeup"):                          # both eyes: the main visual check
        p = shot(cam("CAM_EyeClose", both + Vector((0, -1, 0)), both, 0.20), "closeup", (1600, 640))
        os.replace(p, os.path.join(OUT, "eye_closeup.png"))

    if run("af"):
        diag_af(le, lashes, upper)
    if run("gaze") and arm:
        diag_gaze(arm, both)
    if run("expr"):
        diag_expr(both)
    if run("light"):
        diag_light(both)
    if run("views"):
        diag_views(both, le)
    if run("ref"):
        reference_compare()


def diag_af(le, lashes, upper):
    eye_cam = cam("CAM_EyeL", le + Vector((0, -1, 0)), le, 0.075)
    paths = []
    show(lashes, False); paths.append(shot(eye_cam, "A"))
    show(upper, True); paths.append(shot(eye_cam, "B"))
    show(lashes, True)
    rest = [o for o in bpy.data.objects if o.type == "MESH" and o not in lashes and not o.hide_render]
    show(rest, False); paths.append(shot(eye_cam, "C")); show(rest, True)   # only re-show what was visible
    paths.append(shot(eye_cam, "D"))
    paths.append(shot(orbit("CAM_E", 35, 5, le, 0.085), "E"))
    paths.append(shot(orbit("CAM_F", 90, 0, le + Vector((0.01, 0, 0)), 0.085), "F"))
    sheet(paths, "eye_diagnostics.png", ["A base, no lashes", "B + upper lash", "C lashes only", "D complete",
                                         "E three-quarter", "F side"])



def diag_gaze(arm, both):
    if True:
        paths = []
        for n, (s, u) in (("centre", (0, 0)), ("left", (10, 0)), ("right", (-10, 0)), ("up", (0, 5)),
                          ("down", (0, -5))):
            eye_controls.look(arm, s, u)
            paths.append(shot(cam("CAM_EyeClose", both + Vector((0, -1, 0)), both, 0.20), "gaze_" + n, (900, 420)))
        eye_controls.look(arm, 0, 0)
        sheet(paths, "eye_gaze.png", ["centre", "look left (+X)", "look right (-X)", "look up", "look down"])



def diag_expr(both):
    paths = []
    exprs = (("neutral", {}), ("Blink_L", {"Blink_L": 1}), ("blink 50%", {"Blink_Both": 0.5}),
             ("Blink_Both", {"Blink_Both": 1}), ("Squint", {"Squint_L": 1, "Squint_R": 1}),
             ("Wide", {"Wide_L": 1, "Wide_R": 1}), ("Happy_Eyes", {"Happy_Eyes": 1}), ("Sad_Eyes", {"Sad_Eyes": 1}),
             ("Surprised_Eyes", {"Surprised_Eyes": 1}))
    for n, kv in exprs:
        keys(**kv)
        paths.append(shot(cam("CAM_EyeClose", both + Vector((0, -1, 0)), both, 0.20), "x_" + n, (700, 330)))
    keys()
    sheet(paths[:5], "eye_expressions_1.png", [n for n, _ in exprs[:5]])
    sheet(paths[5:], "eye_expressions_2.png", [n for n, _ in exprs[5:]])



def diag_light(both):
    key = bpy.data.objects["Key"]
    rot0 = tuple(key.rotation_euler)
    paths = []
    for n, r in (("front", (90, 0, 0)), ("side", (90, 0, 90)), ("three-quarter", (65, 0, 45))):
        key.rotation_euler = [math.radians(a) for a in r]
        paths.append(shot(orbit("CAM_L", 20, 3, both, 0.16), "light_" + n, (800, 450)))
    key.rotation_euler = rot0
    sheet(paths, "eye_lighting.png", ["key front", "key side", "key three-quarter"])



def diag_views(both, le):
    paths = [shot(cam("CAM_V0", both + Vector((0, -1, 0)), both, 0.16), "v_front_ortho", (700, 420)),
             shot(cam("CAM_V1", both + Vector((0, -0.55, 0.0)), both, lens=85), "v_front_persp", (700, 420)),
             shot(orbit("CAM_V2", 35, 4, both, 0.17), "v_34_left", (700, 420)),
             shot(orbit("CAM_V3", -35, 4, both, 0.17), "v_34_right", (700, 420)),
             shot(orbit("CAM_V4", 90, 0, both, 0.17), "v_side", (700, 420)),
             shot(cam("CAM_EyeL", le + Vector((0, -1, 0)), le, 0.06), "v_close", (700, 420))]
    sheet(paths, "eye_views.png", ["front ortho", "front 85mm", "3/4 left", "3/4 right", "side", "close-up"])
    for n, az in (("reference_three_quarter.png", 35), ("reference_side.png", 90)):
        p = shot(orbit("CAM_R", az, 3, Vector((0, 0, face.CHIN + 0.105)), 0.27), "r_" + n, (900, 900))
        os.replace(p, os.path.join(OUT, n))


def reference_compare():
    """Left eye framed in eye units like the reference panel (u -0.148..1.111), v un-stretched for comparison."""
    from PIL import Image
    # front ortho: the eye plane is yawed, so its width on screen is foreshortened by cos(yaw)
    w = (1.111 + 0.148) * face.EYE_W * math.cos(face.EYE_YAW)
    h = (0.889 + 0.148) * face.EYE_W * face.EYE_VSTRETCH
    cxw = face.EYE_X + ((1.111 - 0.148) / 2 - 0.5) * face.EYE_W * math.cos(face.EYE_YAW)
    czw = EZ + ((0.889 - 0.148) / 2 - face.EYE_VC) * face.EYE_W * face.EYE_VSTRETCH
    c = cam("CAM_Ref", (cxw, -1, czw), (cxw, 0, czw), max(w, h))
    res = (int(1000 * w / max(w, h)), int(1000 * h / max(w, h)))
    p = shot(c, "ref_eye", res)
    ours = Image.open(p).convert("RGB").resize((680, 560))
    ref = Image.open(REF).convert("RGB").crop(REF_EYE_PANEL).resize((680, 560), Image.LANCZOS)
    out = Image.new("RGB", (680 * 3, 560))
    out.paste(ours, (0, 0)); out.paste(ref, (680, 0)); out.paste(Image.blend(ours, ref, 0.5), (1360, 0))
    out.save(os.path.join(OUT, "reference_front.png"))


if __name__ == "__main__":
    main()
