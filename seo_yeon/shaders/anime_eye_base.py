"""Eye-specific materials (not the skin material): sclera, lid shadow, lashes/crease.

Eyes stay readable under any light: high shade value (shadow barely darkens), no rim, no terminator band, and every
eye part has visible_shadow off (anime eyes do not receive cast shadows from hair/lids; the lid shadow is the
dedicated EyeShadow mesh). The lid shadow multiplies what is behind it (Transparent BSDF tinted by vertex colour).
"""
import bpy

from .toon_core import toon

EYE_SHADE = (0.90, 0.88, 0.94)


def sclera(image):
    return toon("M_SeoYeon_Sclera", (1, 1, 1), shade=EYE_SHADE, image=image, threshold=0.15, band=(1, 1, 1),
                rim_strength=0.0)


def lid_shadow(name="M_SeoYeon_EyeShadow"):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    vc = nt.nodes.new("ShaderNodeVertexColor"); vc.layer_name = "Col"
    tr = nt.nodes.new("ShaderNodeBsdfTransparent")
    nt.links.new(vc.outputs["Color"], tr.inputs["Color"])
    nt.links.new(tr.outputs[0], out.inputs["Surface"])
    m.surface_render_method = "BLENDED"
    m.use_backface_culling = True
    return m


def lash(image):
    return toon("M_SeoYeon_Lash3D", (0.15, 0.06, 0.11), shade=(0.85, 0.8, 0.9), image=image, threshold=0.15,
                band=(1, 1, 1), rim_strength=0.0)


def wedge():
    return toon("M_SeoYeon_LashWedge", (0.37, 0.16, 0.2), shade=(0.88, 0.82, 0.9), vcol="Col", threshold=0.15,
                band=(1, 1, 1), rim_strength=0.0)


def flat_line(name, color):
    return toon(name, color, shade=(0.88, 0.82, 0.9), threshold=0.15, band=(1, 1, 1), rim_strength=0.0)
