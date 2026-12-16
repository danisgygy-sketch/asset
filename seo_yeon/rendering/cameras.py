"""Orthographic turnaround cameras, studio light for toon shading, rendering + sheet assembly."""
import math
import os

import bpy
from mathutils import Vector

from .. import common as C

VIEWS = {  # name: (azimuth deg around Z, 0 = looking at the character's front; elevation deg)
    "front": (0, 0), "back": (180, 0), "right": (-90, 0), "left": (90, 0), "top": (0, 90), "three_quarter": (35, 8),
}


def setup(res=(1024, 1536)):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_EEVEE"
    sc.render.resolution_x, sc.render.resolution_y = res
    sc.render.film_transparent = True
    sc.view_settings.view_transform = "Standard"      # NPR: keep authored toon colours exact
    sc.view_settings.look = "None"
    w = bpy.data.worlds.get("W_Studio") or bpy.data.worlds.new("W_Studio")
    sc.world = w
    w.use_nodes = True
    bg = w.node_tree.nodes["Background"]
    bg.inputs[0].default_value = (1, 1, 1, 1)
    bg.inputs[1].default_value = 0.0                  # no ambient: toon threshold driven by the key light only
    if "Key" not in bpy.data.objects:
        l = bpy.data.lights.new("Key", "SUN")
        l.energy = 3.2
        l.angle = math.radians(2)
        o = bpy.data.objects.new("Key", l)
        C.col("LIGHTING").objects.link(o)
        o.rotation_euler = (math.radians(60), 0, math.radians(-18))
    return sc


def camera(name, az, el, target, ortho_scale, dist=6.0, lens=None):
    cam = bpy.data.objects.get(name)
    if cam is None:
        cam = bpy.data.objects.new(name, bpy.data.cameras.new(name))
        C.col("CAMERAS").objects.link(cam)
    a, e = math.radians(az), math.radians(el)
    t = Vector(target)
    d = Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e)))
    cam.location = t + d * dist
    up = "Y" if el < 89 else "Y"
    cam.rotation_euler = (t - cam.location).to_track_quat("-Z", up).to_euler()
    if el >= 89:
        cam.rotation_euler = (0, 0, 0)
    if lens:
        cam.data.type = "PERSP"; cam.data.lens = lens
    else:
        cam.data.type = "ORTHO"; cam.data.ortho_scale = ortho_scale
    cam.data.clip_end = 50
    return cam


def render(cam, path, bg=(0.93, 0.92, 0.95)):
    sc = bpy.context.scene
    sc.camera = cam
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sc.render.image_settings.file_format = "PNG"
    sc.render.image_settings.color_mode = "RGBA"
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)
    _flatten(path, bg)
    return path


def _flatten(path, bg):
    from PIL import Image
    im = Image.open(path).convert("RGBA")
    base = Image.new("RGBA", im.size, tuple(int(c * 255) for c in bg) + (255,))
    base.alpha_composite(im)
    base.convert("RGB").save(path)


def sheet(paths, out, labels=None, title=None):
    from PIL import Image, ImageDraw
    ims = [Image.open(p).convert("RGB") for p in paths]
    w, h = ims[0].size
    top = 60 if title else 0
    s = Image.new("RGB", (w * len(ims), h + top + 40), (240, 238, 244))
    d = ImageDraw.Draw(s)
    if title:
        d.text((20, 20), title, fill=(60, 30, 90))
    for i, im in enumerate(ims):
        s.paste(im, (i * w, top))
        if labels:
            d.text((i * w + w // 2 - 20, top + h + 12), labels[i], fill=(60, 30, 90))
    s.save(out)
    return out
