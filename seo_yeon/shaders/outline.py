"""Inverted-hull outlines (Guilty Gear Xrd method, Ben Ayers' Blender variant):
Solidify shell pushed outward, normals flipped, outline material with backface culling. Thickness in metres;
an optional vertex group scales it per vertex (0 = no line), like the vertex-colour alpha in the GG pipeline."""
import bpy


def material(name="M_SeoYeon_Outline", color=(0.10, 0.05, 0.08)):
    m = bpy.data.materials.get(name)
    if m:
        return m
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    em = nt.nodes.new("ShaderNodeEmission")
    em.inputs["Color"].default_value = tuple(color) + (1,)
    nt.links.new(em.outputs[0], out.inputs["Surface"])
    m.use_backface_culling = True
    m["outline"] = True
    return m


def add(ob, thickness=0.0012, color=None, vgroup=None):
    mat = material() if color is None else material(f"M_SeoYeon_Outline_{len(bpy.data.materials)}", color)
    if mat.name not in ob.data.materials:
        ob.data.materials.append(mat)
    idx = list(ob.data.materials).index(mat)
    s = ob.modifiers.new("Outline", "SOLIDIFY")
    s.thickness = thickness
    s.offset = 1.0
    s.use_flip_normals = True
    s.use_rim = False
    s.material_offset = idx
    s.material_offset_rim = idx
    s.use_quality_normals = True
    if vgroup:
        s.vertex_group = vgroup
    return s
