"""Shared toon (cel) material builder for EEVEE.

Light -> Diffuse BSDF -> Shader to RGB -> luminance -> smoothstep threshold (2 tones) plus a thin darker band at the
terminator, shadow colour = base * shade tint, rim light from Layer Weight (lit side only), Emission output.
A Principled BSDF named EXPORT_BSDF carries the same base colour/texture for GLB/FBX export (see export_mode()).
"""
import bpy

NODE = {}


def _n(nt, kind, loc, **inputs):
    n = nt.nodes.new(kind)
    n.location = loc
    for k, v in inputs.items():
        n.inputs[k].default_value = v
    return n


def _smooth(nt, src, lo, hi, loc):
    m = _n(nt, "ShaderNodeMapRange", loc)
    m.interpolation_type = "SMOOTHSTEP"
    m.inputs["From Min"].default_value = lo
    m.inputs["From Max"].default_value = hi
    nt.links.new(src, m.inputs["Value"])
    return m.outputs["Result"]


def _mix(nt, fac, a, b, loc, blend="MIX"):
    m = nt.nodes.new("ShaderNodeMix")
    m.data_type = "RGBA"
    m.blend_type = blend
    m.location = loc
    if isinstance(fac, float):
        m.inputs["Factor"].default_value = fac
    else:
        nt.links.new(fac, m.inputs["Factor"])
    for sock, val in ((m.inputs[6], a), (m.inputs[7], b)):
        if isinstance(val, tuple):
            sock.default_value = val + (1.0,) if len(val) == 3 else val
        else:
            nt.links.new(val, sock)
    return m.outputs[2]


def toon(name, base, shade=(0.72, 0.62, 0.78), image=None, alpha=False, threshold=0.42, soft=0.025,
         band=(0.80, 0.55, 0.62), rim=(1.0, 0.95, 0.95), rim_strength=0.25, spec=None, metal=False, vcol=None):
    """base/shade/band/rim are linear RGB tuples. image: bpy image for base colour (uses its alpha when alpha=True).
    vcol: colour-attribute name used as base colour instead (painted gradients on small meshes)."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    out = _n(nt, "ShaderNodeOutputMaterial", (1400, 0))
    # base colour
    if image is not None:
        tex = _n(nt, "ShaderNodeTexImage", (-600, 300))
        tex.image = image
        tex.interpolation = "Linear"
        base_s, alpha_s = tex.outputs["Color"], tex.outputs["Alpha"]
    elif vcol:
        vc = _n(nt, "ShaderNodeVertexColor", (-600, 300))
        vc.layer_name = vcol
        base_s, alpha_s = vc.outputs["Color"], None
    else:
        rgb = _n(nt, "ShaderNodeRGB", (-600, 300))
        rgb.outputs[0].default_value = tuple(base) + (1.0,)
        base_s, alpha_s = rgb.outputs[0], None
    # light term
    dif = _n(nt, "ShaderNodeBsdfDiffuse", (-600, -100))
    s2r = _n(nt, "ShaderNodeShaderToRGB", (-400, -100))
    nt.links.new(dif.outputs[0], s2r.inputs[0])
    bw = _n(nt, "ShaderNodeRGBToBW", (-200, -100))
    nt.links.new(s2r.outputs["Color"], bw.inputs[0])
    lit = _smooth(nt, bw.outputs[0], threshold - soft, threshold + soft, (0, -100))
    edge = _smooth(nt, bw.outputs[0], threshold - soft - 0.10, threshold - soft, (0, -300))
    shadow = _mix(nt, 1.0, base_s, tuple(shade), (200, 200), "MULTIPLY")
    col = _mix(nt, lit, shadow, base_s, (400, 100))
    # thin terminator band (darker, warmer) just inside the shadow
    bandm = nt.nodes.new("ShaderNodeMath"); bandm.operation = "SUBTRACT"; bandm.location = (200, -300)
    nt.links.new(edge, bandm.inputs[0]); nt.links.new(lit, bandm.inputs[1])
    bandc = _mix(nt, 1.0, base_s, tuple(band), (400, -100), "MULTIPLY")
    bandf = nt.nodes.new("ShaderNodeMath"); bandf.operation = "MULTIPLY"; bandf.location = (400, -300)
    nt.links.new(bandm.outputs[0], bandf.inputs[0]); bandf.inputs[1].default_value = 0.65
    col = _mix(nt, bandf.outputs[0], col, bandc, (600, 0))
    # stylised specular (hair ring / metal glint): sharp highlight from Glossy -> Shader to RGB
    if spec is not None:
        g = _n(nt, "ShaderNodeBsdfGlossy", (-600, -500))
        g.inputs["Roughness"].default_value = spec.get("roughness", 0.25)
        gs = _n(nt, "ShaderNodeShaderToRGB", (-400, -500))
        nt.links.new(g.outputs[0], gs.inputs[0])
        gbw = _n(nt, "ShaderNodeRGBToBW", (-200, -500))
        nt.links.new(gs.outputs["Color"], gbw.inputs[0])
        sm = _smooth(nt, gbw.outputs[0], spec.get("threshold", 0.5), spec.get("threshold", 0.5) + 0.04, (0, -500))
        sf = nt.nodes.new("ShaderNodeMath"); sf.operation = "MULTIPLY"; sf.location = (200, -500)
        nt.links.new(sm, sf.inputs[0]); sf.inputs[1].default_value = spec.get("strength", 0.5)
        col = _mix(nt, sf.outputs[0], col, tuple(spec.get("color", (1, 1, 1))), (800, -200), "ADD" if not metal else "SCREEN")
    # rim light on the lit side
    lw = _n(nt, "ShaderNodeLayerWeight", (-600, -800))
    lw.inputs["Blend"].default_value = 0.35
    rimm = _smooth(nt, lw.outputs["Facing"], 0.62, 0.70, (0, -800))
    rimf = nt.nodes.new("ShaderNodeMath"); rimf.operation = "MULTIPLY"; rimf.location = (200, -800)
    nt.links.new(rimm, rimf.inputs[0]); nt.links.new(lit, rimf.inputs[1])
    rimf2 = nt.nodes.new("ShaderNodeMath"); rimf2.operation = "MULTIPLY"; rimf2.location = (400, -800)
    nt.links.new(rimf.outputs[0], rimf2.inputs[0]); rimf2.inputs[1].default_value = rim_strength
    col = _mix(nt, rimf2.outputs[0], col, tuple(rim), (1000, -200), "ADD")
    em = _n(nt, "ShaderNodeEmission", (1200, 0))
    nt.links.new(col, em.inputs["Color"])
    surf = em.outputs[0]
    if alpha and alpha_s is not None:
        tr = _n(nt, "ShaderNodeBsdfTransparent", (1200, 200))
        mx = _n(nt, "ShaderNodeMixShader", (1300, 100))
        nt.links.new(alpha_s, mx.inputs[0]); nt.links.new(tr.outputs[0], mx.inputs[1]); nt.links.new(em.outputs[0], mx.inputs[2])
        surf = mx.outputs[0]
        m.surface_render_method = "BLENDED"
    nt.links.new(surf, out.inputs["Surface"])
    # export twin (not connected): Principled with the same base colour
    pb = _n(nt, "ShaderNodeBsdfPrincipled", (1200, -600))
    pb.name = pb.label = "EXPORT_BSDF"
    nt.links.new(base_s, pb.inputs["Base Color"])
    if alpha and alpha_s is not None:
        nt.links.new(alpha_s, pb.inputs["Alpha"])
    pb.inputs["Metallic"].default_value = 1.0 if metal else 0.0
    pb.inputs["Roughness"].default_value = 0.35 if metal else 0.7
    m["toon"] = True
    return m


def export_mode(on=True):
    """Route every toon material's output to EXPORT_BSDF (on) or back to the toon emission (off)."""
    for m in bpy.data.materials:
        if not m.get("toon"):
            continue
        nt = m.node_tree
        out = next(n for n in nt.nodes if n.type == "OUTPUT_MATERIAL")
        if on:
            m["toon_src"] = out.inputs["Surface"].links[0].from_node.name if out.inputs["Surface"].links else ""
            nt.links.new(nt.nodes["EXPORT_BSDF"].outputs[0], out.inputs["Surface"])
        elif m.get("toon_src"):
            src = nt.nodes[m["toon_src"]]
            nt.links.new(src.outputs[0], out.inputs["Surface"])


def assign(ob, mat):
    ob.data.materials.clear()
    ob.data.materials.append(mat)
