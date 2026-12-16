"""Gaze rig: one Eye_Ctrl bone drives both eye bones (Copy Rotation, local space), so the eyes always move in
parallel (no crossed eyes) and the yawed rest pose of each eye is kept. Limits keep the iris inside the opening.
Eye bones pivot at the eyeball sphere centre; iris + highlight meshes are bone-parented to them.

Eye_Ctrl rotation (degrees, XYZ euler): Z + = look to the character's left (+X), X + = look up.
"""
import math

import bpy
from mathutils import Matrix, Vector

from .. import common as C

LIMIT_SIDE, LIMIT_UP = 10.0, 5.0


def build(balls, head_center, name="SeoYeon_FaceRig"):
    arm = bpy.data.objects.new(name, bpy.data.armatures.new(name))
    C.col("CHARACTER_RIG").objects.link(arm)
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.mode_set(mode="EDIT")
    eb = arm.data.edit_bones
    hd = eb.new("Head")
    hd.head = head_center; hd.tail = Vector(head_center) + Vector((0, 0, 0.12))
    ctrl = eb.new("Eye_Ctrl")
    ez = sum(b.center.z for b in balls.values()) / len(balls)
    ctrl.head = (0, -0.25, ez); ctrl.tail = (0, -0.27, ez); ctrl.parent = hd
    ctrl.align_roll(Vector((0, 0, 1)))
    for sx, ball in balls.items():
        b = eb.new("Eye_L" if sx > 0 else "Eye_R")
        b.head = ball.center; b.tail = ball.center - ball.fr.n * 0.02
        b.align_roll(Vector((0, 0, 1)))
        b.parent = hd
    bpy.ops.object.mode_set(mode="OBJECT")
    pc = arm.pose.bones["Eye_Ctrl"]
    pc.rotation_mode = "XYZ"
    lim = pc.constraints.new("LIMIT_ROTATION")
    lim.owner_space = "LOCAL"
    lim.use_limit_x = lim.use_limit_z = True
    lim.min_x, lim.max_x = math.radians(-LIMIT_UP), math.radians(LIMIT_UP)
    lim.min_z, lim.max_z = math.radians(-LIMIT_SIDE), math.radians(LIMIT_SIDE)
    for tag in ("L", "R"):
        if "Eye_" + tag not in arm.pose.bones:
            continue
        cr = arm.pose.bones["Eye_" + tag].constraints.new("COPY_ROTATION")
        cr.target, cr.subtarget = arm, "Eye_Ctrl"
        cr.owner_space = cr.target_space = "LOCAL"
    return arm


def bone_parent(ob, arm, bone):
    b = arm.data.bones[bone]
    ob.parent = arm
    ob.parent_type = "BONE"
    ob.parent_bone = bone
    ob.matrix_parent_inverse = (arm.matrix_world @ b.matrix_local @ Matrix.Translation((0, b.length, 0))).inverted()


def look(arm, side_deg=0.0, up_deg=0.0):
    pc = arm.pose.bones["Eye_Ctrl"]
    pc.rotation_euler = (math.radians(up_deg), 0.0, math.radians(side_deg))
    bpy.context.view_layer.update()
