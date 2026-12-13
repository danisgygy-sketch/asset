package app.muse.core

/**
 * The built-in brushes, grouped by what they are for. Every one is made from Muse's own brush engine (a base brush or a
 * [BrushSpec] with built-in tips and textures). Photographed textures are CC0 (docs/assets.md); no third-party brush files.
 * Ids are stable: favourites and agents refer to them.
 */
val BRUSH_CATEGORIES = listOf(
    "Sketch", "Ink", "Marker", "Paint", "Watercolor", "Airbrush", "Dry media", "Lettering",
    "Texture", "Nature", "Effects", "Deco", "Blend", "Liquify",
)

/** The category custom (saved and imported) presets show under. */
const val MY_BRUSHES = "Mine"

private fun p(cat: String, id: String, name: String, size: Float, opacity: Float = 1f, brush: String = "round", spec: BrushSpec? = null) =
    BrushPreset(id, name, brush, size, opacity, spec?.clamped(), builtin = true, category = cat)

private const val PAPER = "builtin:paper"
private const val ROUGH = "builtin:rough"
private const val CANVAS = "builtin:canvas"
private const val LINEN = "builtin:linen"
private const val NOISE = "builtin:noise"

private val sketch = buildList {
    add(p("Sketch", "pencil", "Pencil", 4f, brush = "pencil"))
    // graphite grades: harder is thinner and lighter
    listOf("2H" to (2f to 0.4f), "H" to (2.5f to 0.5f), "HB" to (3f to 0.65f), "2B" to (4f to 0.8f), "4B" to (5f to 0.9f), "6B" to (7f to 1f), "8B" to (9f to 1f))
        .forEach { (g, v) -> add(p("Sketch", "pencil-${g.lowercase()}", "Pencil $g", v.first, v.second, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.7f, taperEnd = 0.1f, texture = PAPER, textureScale = 0.8f))) }
    add(p("Sketch", "mechanical", "Mechanical pencil", 2f, 0.85f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0.2f, pressureOpacity = 0.6f, texture = PAPER, textureScale = 0.5f)))
    add(p("Sketch", "blue-pencil", "Non-photo blue", 4f, 0.5f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.8f, texture = PAPER)))
    add(p("Sketch", "colored-pencil", "Coloured pencil", 5f, 0.9f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.8f, texture = ROUGH, textureScale = 0.7f)))
    add(p("Sketch", "wax-pencil", "Wax pencil", 7f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.5f, texture = ROUGH, textureScale = 1.2f)))
    add(p("Sketch", "sketch-loose", "Loose sketch", 5f, 0.6f, spec = BrushSpec(spacing = 0.05f, scatter = 0.08f, pressureOpacity = 0.8f, taperStart = 0.2f, taperEnd = 0.3f, texture = PAPER)))
    add(p("Sketch", "sketch-soft", "Soft sketch", 10f, 0.5f, spec = BrushSpec("soft", 0.06f, pressureOpacity = 0.9f, texture = PAPER, textureScale = 1.2f)))
    add(p("Sketch", "sketch-flat", "Flat graphite", 14f, 0.7f, spec = BrushSpec("square", 0.04f, angle = 30f, roundness = 0.3f, pressureOpacity = 0.7f, texture = PAPER)))
    add(p("Sketch", "graphite-stick", "Graphite stick", 20f, 0.8f, spec = BrushSpec("square", 0.05f, followStroke = true, roundness = 0.35f, texture = ROUGH)))
    add(p("Sketch", "gesture", "Gesture", 6f, 0.8f, spec = BrushSpec(spacing = 0.04f, taperStart = 0.4f, taperEnd = 0.4f, pressureSize = 1f)))
    add(p("Sketch", "construction", "Construction line", 2f, 0.35f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0f)))
    add(p("Sketch", "sketch-hatch", "Hatch pencil", 16f, 0.7f, spec = BrushSpec("builtin:hatch", 0.35f, angleJitter = 6f, pressureSize = 0.4f, texture = PAPER)))
}

private val ink = buildList {
    add(p("Ink", "pen", "Pen", 6f))
    add(p("Ink", "ink", "Ink (tapered)", 10f, spec = BrushSpec(spacing = 0.05f, taperStart = 0.2f, taperEnd = 0.3f)))
    listOf(0.1f, 0.3f, 0.5f, 0.8f, 1.2f, 2f).forEach { mm ->
        add(p("Ink", "fineliner-${(mm * 10).toInt()}", "Fineliner ${"%.1f".format(java.util.Locale.ROOT, mm)}", 2f + mm * 6f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0f)))
    }
    add(p("Ink", "g-pen", "G-pen", 8f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.15f, taperEnd = 0.25f, pressureSize = 1f)))
    add(p("Ink", "maru-pen", "Maru pen", 4f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.1f, taperEnd = 0.2f, pressureSize = 0.8f)))
    add(p("Ink", "turnip-pen", "Turnip pen", 6f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.1f, taperEnd = 0.15f, pressureSize = 0.6f)))
    add(p("Ink", "comic-inker", "Comic inker", 12f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.3f, taperEnd = 0.4f, pressureSize = 1f)))
    add(p("Ink", "brush-pen", "Brush pen", 16f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.25f, taperEnd = 0.5f, roundness = 0.8f, followStroke = true)))
    add(p("Ink", "sumi", "Sumi brush", 26f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, taperEnd = 0.5f, flow = 0.9f)))
    add(p("Ink", "dry-ink", "Dry ink", 18f, spec = BrushSpec(spacing = 0.04f, taperEnd = 0.4f, texture = ROUGH, textureScale = 1.4f)))
    add(p("Ink", "ballpoint", "Ballpoint", 3f, 0.9f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0.3f, pressureOpacity = 0.4f)))
    add(p("Ink", "gel-pen", "Gel pen", 4f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0.15f)))
    add(p("Ink", "technical", "Technical pen", 3f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0f)))
    add(p("Ink", "monoline", "Monoline", 8f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0f)))
    add(p("Ink", "lineart-clean", "Clean lineart", 5f, spec = BrushSpec(spacing = 0.02f, taperStart = 0.15f, taperEnd = 0.15f, pressureSize = 0.9f)))
    add(p("Ink", "lineart-bold", "Bold lineart", 12f, spec = BrushSpec(spacing = 0.02f, taperStart = 0.1f, taperEnd = 0.1f, pressureSize = 0.7f)))
    add(p("Ink", "feather-ink", "Feather ink", 6f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.5f, taperEnd = 0.5f, pressureSize = 1f)))
    add(p("Ink", "dip-pen", "Dip pen", 7f, spec = BrushSpec("square", 0.03f, angle = 45f, roundness = 0.45f, taperEnd = 0.3f)))
    add(p("Ink", "ink-splat", "Ink spatter", 40f, spec = BrushSpec("builtin:splatter", 1.1f, scatter = 0.6f, sizeJitter = 0.6f, angleJitter = 180f, pressureSize = 0.5f)))
    add(p("Ink", "outline", "Outline marker", 10f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0f, roundness = 1f)))
}

private val marker = buildList {
    add(p("Marker", "marker", "Marker", 18f, brush = "marker"))
    listOf(8f to "S", 16f to "M", 28f to "L").forEach { (s, n) -> add(p("Marker", "alcohol-${n.lowercase()}", "Alcohol marker $n", s, 0.55f, spec = BrushSpec("square", 0.03f, angle = 30f, roundness = 0.4f, flow = 0.7f, pressureSize = 0.2f))) }
    add(p("Marker", "alcohol-brush", "Alcohol brush tip", 20f, 0.55f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.2f, taperEnd = 0.3f, flow = 0.7f)))
    add(p("Marker", "highlighter", "Highlighter", 26f, 0.4f, brush = "marker"))
    add(p("Marker", "felt-tip", "Felt tip", 6f, 0.9f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0.2f, flow = 0.85f)))
    add(p("Marker", "chisel-marker", "Chisel marker", 22f, 0.8f, spec = BrushSpec("square", 0.03f, angle = 45f, roundness = 0.3f, pressureSize = 0f)))
    add(p("Marker", "permanent", "Permanent marker", 12f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0f)))
    add(p("Marker", "dry-marker", "Dry marker", 18f, 0.8f, spec = BrushSpec("square", 0.04f, roundness = 0.4f, angle = 30f, texture = ROUGH, textureScale = 0.8f)))
    add(p("Marker", "paint-marker", "Paint marker", 10f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0.1f)))
    add(p("Marker", "fat-marker", "Fat marker", 44f, 0.6f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0f, flow = 0.8f)))
    add(p("Marker", "pastel-marker", "Pastel marker", 18f, 0.35f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0.2f, flow = 0.6f)))
    add(p("Marker", "blender-marker", "Colourless blender", 22f, 0.3f, brush = "mixer"))
    add(p("Marker", "shade-marker", "Shading marker", 20f, 0.25f, spec = BrushSpec("square", 0.03f, angle = 30f, roundness = 0.4f, flow = 0.5f)))
    add(p("Marker", "neon-marker", "Neon marker", 14f, 0.8f, spec = BrushSpec("soft", 0.03f, pressureSize = 0f, flow = 0.9f)))
}

private val paint = buildList {
    add(p("Paint", "oil-round", "Oil round", 24f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, pressureOpacity = 0.3f)))
    add(p("Paint", "oil-flat", "Oil flat", 34f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, roundness = 0.6f)))
    add(p("Paint", "oil-filbert", "Oil filbert", 28f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, taperEnd = 0.3f)))
    add(p("Paint", "oil-fan", "Fan brush", 40f, 0.7f, spec = BrushSpec("builtin:bristle", 0.08f, followStroke = true, angle = 90f, scatter = 0.1f, flow = 0.6f)))
    add(p("Paint", "oil-dry", "Dry brush", 30f, spec = BrushSpec("builtin:bristle", 0.05f, followStroke = true, angle = 90f, texture = ROUGH, textureScale = 1.6f, flow = 0.8f)))
    add(p("Paint", "impasto", "Impasto", 32f, spec = BrushSpec("builtin:bristle", 0.02f, followStroke = true, angle = 90f, texture = CANVAS, textureScale = 1.8f)))
    add(p("Paint", "palette-knife", "Palette knife", 36f, spec = BrushSpec("square", 0.02f, followStroke = true, roundness = 0.15f, angle = 90f, texture = ROUGH)))
    add(p("Paint", "acrylic", "Acrylic", 26f, spec = BrushSpec(spacing = 0.03f, pressureOpacity = 0.4f, texture = PAPER, textureScale = 2f)))
    add(p("Paint", "acrylic-flat", "Acrylic flat", 30f, spec = BrushSpec("square", 0.03f, followStroke = true, roundness = 0.4f, angle = 90f, pressureOpacity = 0.4f, texture = PAPER, textureScale = 2f)))
    add(p("Paint", "gouache", "Gouache", 24f, spec = BrushSpec(spacing = 0.03f, pressureOpacity = 0.5f, texture = PAPER, textureScale = 1.2f)))
    add(p("Paint", "gouache-flat", "Gouache flat", 30f, spec = BrushSpec("square", 0.03f, followStroke = true, roundness = 0.5f, angle = 90f, texture = PAPER)))
    add(p("Paint", "tempera", "Tempera", 14f, spec = BrushSpec(spacing = 0.04f, pressureOpacity = 0.6f, flow = 0.8f, texture = PAPER)))
    add(p("Paint", "digital-round", "Digital round", 20f, spec = BrushSpec(spacing = 0.04f, pressureOpacity = 0.6f)))
    add(p("Paint", "digital-hard", "Hard round", 20f, spec = BrushSpec(spacing = 0.03f, pressureSize = 0.8f)))
    add(p("Paint", "digital-flat", "Flat paint", 30f, spec = BrushSpec("square", 0.03f, followStroke = true, roundness = 0.3f, angle = 90f, pressureOpacity = 0.5f)))
    add(p("Paint", "painterly", "Painterly", 30f, 0.9f, spec = BrushSpec("builtin:bristle", 0.05f, followStroke = true, angle = 90f, sizeJitter = 0.15f, pressureOpacity = 0.5f)))
    add(p("Paint", "concept-block", "Block-in", 50f, spec = BrushSpec("square", 0.04f, angle = 20f, roundness = 0.6f, pressureOpacity = 0.7f)))
    add(p("Paint", "rake", "Rake", 34f, spec = BrushSpec("builtin:bristle", 0.02f, followStroke = true, angle = 90f, texture = "builtin:stripes", textureScale = 0.2f)))
    add(p("Paint", "sponge", "Sponge", 40f, 0.8f, spec = BrushSpec("builtin:cloud", 0.3f, angleJitter = 180f, sizeJitter = 0.3f, texture = ROUGH, textureScale = 1.5f)))
    add(p("Paint", "stipple-paint", "Stipple brush", 30f, spec = BrushSpec("builtin:splatter", 0.4f, angleJitter = 180f, scatter = 0.2f)))
    add(p("Paint", "glaze", "Glaze", 40f, 0.25f, spec = BrushSpec("soft", 0.05f, flow = 0.5f, pressureOpacity = 0.8f)))
    add(p("Paint", "scumble", "Scumble", 36f, 0.5f, spec = BrushSpec("builtin:chalk", 0.08f, angleJitter = 180f, texture = PAPER, textureScale = 1.5f)))
}

private val watercolor = buildList {
    add(p("Watercolor", "watercolor", "Watercolor", 48f, 0.6f, spec = BrushSpec("soft", 0.06f, flow = 0.25f, sizeJitter = 0.15f, texture = PAPER, textureScale = 2f, taperEnd = 0.2f)))
    add(p("Watercolor", "wc-round", "Round wash", 30f, 0.5f, spec = BrushSpec("builtin:blot", 0.06f, angleJitter = 180f, flow = 0.3f, texture = PAPER, textureScale = 1.6f)))
    add(p("Watercolor", "wc-flat", "Flat wash", 60f, 0.4f, spec = BrushSpec("square", 0.04f, followStroke = true, roundness = 0.3f, angle = 90f, flow = 0.25f, texture = PAPER, textureScale = 2f)))
    add(p("Watercolor", "wc-wet", "Wet on wet", 70f, 0.35f, spec = BrushSpec("builtin:blot", 0.08f, angleJitter = 180f, sizeJitter = 0.3f, flow = 0.15f)))
    add(p("Watercolor", "wc-dry", "Dry wash", 28f, 0.7f, spec = BrushSpec("builtin:bristle", 0.05f, followStroke = true, angle = 90f, flow = 0.4f, texture = ROUGH, textureScale = 1.8f)))
    add(p("Watercolor", "wc-bloom", "Bloom", 80f, 0.3f, spec = BrushSpec("builtin:blot", 0.6f, angleJitter = 180f, sizeJitter = 0.5f, scatter = 0.3f, flow = 0.3f, pressureSize = 0f)))
    add(p("Watercolor", "wc-edge", "Hard edge wash", 50f, 0.4f, spec = BrushSpec("builtin:ring", 0.05f, flow = 0.2f, texture = PAPER)))
    add(p("Watercolor", "wc-granulate", "Granulating", 50f, 0.5f, spec = BrushSpec("soft", 0.06f, flow = 0.3f, texture = NOISE, textureScale = 0.7f)))
    add(p("Watercolor", "wc-detail", "Detail round", 8f, 0.7f, spec = BrushSpec(spacing = 0.04f, taperStart = 0.2f, taperEnd = 0.4f, flow = 0.5f, texture = PAPER)))
    add(p("Watercolor", "wc-liner", "Rigger liner", 5f, 0.8f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.3f, taperEnd = 0.6f, flow = 0.6f)))
    add(p("Watercolor", "wc-splash", "Splash", 60f, 0.6f, spec = BrushSpec("builtin:splatter", 1f, scatter = 0.8f, sizeJitter = 0.6f, angleJitter = 180f, flow = 0.6f, pressureSize = 0.3f)))
    add(p("Watercolor", "wc-salt", "Salt texture", 50f, 0.5f, spec = BrushSpec("builtin:snow", 0.7f, scatter = 0.9f, sizeJitter = 0.7f, angleJitter = 180f, flow = 0.5f)))
    add(p("Watercolor", "wc-glaze", "Glazing layer", 80f, 0.2f, spec = BrushSpec("soft", 0.05f, flow = 0.2f, pressureOpacity = 0.6f)))
    add(p("Watercolor", "wc-sky", "Sky wash", 120f, 0.25f, spec = BrushSpec("builtin:cloud", 0.1f, angleJitter = 180f, flow = 0.2f, texture = PAPER, textureScale = 2.5f)))
    add(p("Watercolor", "ink-wash", "Ink wash", 40f, 0.35f, spec = BrushSpec("soft", 0.05f, flow = 0.35f, taperEnd = 0.3f, texture = PAPER)))
    add(p("Watercolor", "wc-pencil", "Watercolor pencil", 8f, 0.7f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.6f, flow = 0.6f, texture = PAPER, textureScale = 0.9f)))
    add(p("Watercolor", "wc-texture", "Paper wash", 90f, 0.3f, spec = BrushSpec("soft", 0.06f, flow = 0.2f, texture = LINEN, textureScale = 1.5f)))
    add(p("Watercolor", "wc-drip", "Drip", 14f, 0.6f, spec = BrushSpec("builtin:blot", 0.15f, sizeJitter = 0.4f, flow = 0.6f)))
}

private val airbrush = buildList {
    add(p("Airbrush", "airbrush", "Airbrush", 40f, 0.6f, brush = "airbrush"))
    add(p("Airbrush", "soft", "Soft round", 36f, spec = BrushSpec("soft", 0.08f, flow = 0.35f, pressureOpacity = 0.6f)))
    listOf(20f to "S", 60f to "M", 140f to "L", 300f to "XL").forEach { (s, n) -> add(p("Airbrush", "air-soft-${n.lowercase()}", "Soft $n", s, 0.5f, spec = BrushSpec("soft", 0.06f, flow = 0.2f, pressureOpacity = 0.8f, pressureSize = 0.3f))) }
    add(p("Airbrush", "air-hard", "Hard airbrush", 30f, 0.7f, spec = BrushSpec(spacing = 0.05f, flow = 0.3f, pressureOpacity = 0.8f, pressureSize = 0.2f)))
    add(p("Airbrush", "air-spray", "Spray", 50f, spec = BrushSpec("builtin:grain", 0.15f, scatter = 0.4f, angleJitter = 180f, flow = 0.4f, pressureSize = 0.2f)))
    add(p("Airbrush", "spray-can", "Spray can", 70f, spec = BrushSpec("builtin:splatter", 0.3f, scatter = 0.5f, angleJitter = 180f, flow = 0.5f, pressureSize = 0.2f)))
    add(p("Airbrush", "air-blush", "Blush", 60f, 0.3f, spec = BrushSpec("soft", 0.06f, flow = 0.15f, pressureOpacity = 1f)))
    add(p("Airbrush", "air-shadow", "Soft shadow", 90f, 0.25f, spec = BrushSpec("soft", 0.06f, flow = 0.2f, pressureOpacity = 1f, pressureSize = 0.4f)))
    add(p("Airbrush", "air-light", "Soft light", 90f, 0.3f, spec = BrushSpec("soft", 0.06f, flow = 0.2f, pressureOpacity = 1f)))
    add(p("Airbrush", "air-gradient", "Gradient brush", 200f, 0.2f, spec = BrushSpec("soft", 0.08f, flow = 0.12f, pressureOpacity = 1f, pressureSize = 0f)))
    add(p("Airbrush", "air-noise", "Noisy air", 60f, 0.5f, spec = BrushSpec("soft", 0.08f, flow = 0.3f, texture = NOISE, textureScale = 0.6f)))
    add(p("Airbrush", "air-fine", "Fine airbrush", 8f, 0.6f, spec = BrushSpec("soft", 0.06f, flow = 0.35f, pressureOpacity = 0.8f)))
    add(p("Airbrush", "mist", "Mist", 120f, 0.2f, spec = BrushSpec("builtin:cloud", 0.15f, angleJitter = 180f, sizeJitter = 0.3f, flow = 0.15f)))
}

private val dry = buildList {
    add(p("Dry media", "charcoal", "Charcoal", 20f, spec = BrushSpec("builtin:grain", 0.12f, angleJitter = 180f, texture = PAPER, textureScale = 1.5f, flow = 0.8f)))
    add(p("Dry media", "charcoal-vine", "Vine charcoal", 14f, 0.7f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.8f, texture = ROUGH, textureScale = 1.2f)))
    add(p("Dry media", "charcoal-compressed", "Compressed charcoal", 24f, spec = BrushSpec("square", 0.05f, followStroke = true, roundness = 0.5f, texture = ROUGH, textureScale = 1.4f)))
    add(p("Dry media", "charcoal-pencil", "Charcoal pencil", 6f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.6f, texture = ROUGH)))
    add(p("Dry media", "charcoal-side", "Charcoal side", 50f, 0.6f, spec = BrushSpec("square", 0.05f, followStroke = true, angle = 90f, roundness = 0.25f, texture = ROUGH, textureScale = 1.8f)))
    add(p("Dry media", "soft-pastel", "Soft pastel", 26f, spec = BrushSpec("builtin:chalk", 0.06f, angleJitter = 180f, texture = ROUGH, textureScale = 1.6f)))
    add(p("Dry media", "oil-pastel", "Oil pastel", 22f, spec = BrushSpec("builtin:chalk", 0.04f, angleJitter = 90f, texture = CANVAS, textureScale = 0.9f)))
    add(p("Dry media", "pastel-pencil", "Pastel pencil", 8f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.6f, texture = ROUGH, textureScale = 0.9f)))
    add(p("Dry media", "chalk", "Chalk", 18f, spec = BrushSpec("builtin:chalk", 0.06f, angleJitter = 180f, texture = ROUGH, textureScale = 2f)))
    add(p("Dry media", "chalk-side", "Chalk side", 44f, 0.8f, spec = BrushSpec("square", 0.05f, followStroke = true, angle = 90f, roundness = 0.3f, texture = ROUGH, textureScale = 2f)))
    add(p("Dry media", "sidewalk-chalk", "Sidewalk chalk", 34f, spec = BrushSpec("builtin:chalk", 0.08f, angleJitter = 180f, sizeJitter = 0.1f, texture = NOISE, textureScale = 1.2f)))
    add(p("Dry media", "crayon", "Crayon", 14f, spec = BrushSpec(spacing = 0.04f, pressureOpacity = 0.5f, texture = ROUGH, textureScale = 0.8f)))
    add(p("Dry media", "crayon-kids", "Wax crayon", 20f, spec = BrushSpec("builtin:chalk", 0.04f, angleJitter = 45f, texture = PAPER, textureScale = 0.7f)))
    add(p("Dry media", "conte", "Conté", 16f, spec = BrushSpec("square", 0.05f, followStroke = true, roundness = 0.5f, texture = PAPER)))
    add(p("Dry media", "sanguine", "Sanguine", 14f, 0.8f, spec = BrushSpec("square", 0.05f, angle = 30f, roundness = 0.5f, texture = PAPER, textureScale = 1.2f)))
    add(p("Dry media", "graphite-powder", "Graphite powder", 60f, 0.3f, spec = BrushSpec("soft", 0.08f, flow = 0.25f, texture = PAPER, textureScale = 1.5f)))
    add(p("Dry media", "blending-stump", "Blending stump", 20f, 0.5f, brush = "smudge"))
    add(p("Dry media", "kneaded", "Kneaded lift", 26f, 0.4f, spec = BrushSpec("soft", 0.08f, flow = 0.3f, texture = PAPER)))
    add(p("Dry media", "pastel-dust", "Pastel dust", 40f, 0.6f, spec = BrushSpec("builtin:grain", 0.2f, scatter = 0.4f, angleJitter = 180f, flow = 0.5f)))
    add(p("Dry media", "rough-chalk", "Rough chalk", 28f, spec = BrushSpec("builtin:chalk", 0.08f, angleJitter = 180f, scatter = 0.1f, texture = ROUGH, textureScale = 2.4f)))
    add(p("Dry media", "dry-pastel-edge", "Pastel edge", 18f, spec = BrushSpec("builtin:chalk", 0.05f, taperEnd = 0.3f, texture = ROUGH)))
    add(p("Dry media", "colored-chalk", "Board chalk", 12f, 0.9f, spec = BrushSpec(spacing = 0.05f, texture = NOISE, textureScale = 0.8f)))
}

private val lettering = buildList {
    add(p("Lettering", "chisel", "Calligraphy", 22f, spec = BrushSpec("square", 0.04f, angle = 40f, roundness = 0.2f, taperEnd = 0.15f)))
    listOf(30f, 45f, 60f).forEach { a -> add(p("Lettering", "broad-nib-${a.toInt()}", "Broad nib ${a.toInt()}°", 20f, spec = BrushSpec("square", 0.03f, angle = a, roundness = 0.12f, pressureSize = 0.2f))) }
    add(p("Lettering", "pointed-pen", "Pointed pen", 8f, spec = BrushSpec(spacing = 0.02f, pressureSize = 1f, taperStart = 0.1f, taperEnd = 0.2f)))
    add(p("Lettering", "copperplate", "Copperplate", 6f, spec = BrushSpec(spacing = 0.02f, pressureSize = 1f, taperStart = 0.3f, taperEnd = 0.3f)))
    add(p("Lettering", "brush-letter", "Brush lettering", 18f, spec = BrushSpec(spacing = 0.02f, pressureSize = 1f, taperStart = 0.2f, taperEnd = 0.2f)))
    add(p("Lettering", "brush-letter-dry", "Dry brush lettering", 22f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, pressureSize = 1f, texture = ROUGH)))
    add(p("Lettering", "monoline-script", "Monoline script", 6f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0f)))
    add(p("Lettering", "parallel-pen", "Parallel pen", 24f, spec = BrushSpec("square", 0.02f, angle = 35f, roundness = 0.08f, pressureSize = 0f)))
    add(p("Lettering", "gothic", "Blackletter", 26f, spec = BrushSpec("square", 0.02f, angle = 40f, roundness = 0.1f, pressureSize = 0f)))
    add(p("Lettering", "signature", "Signature", 4f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0.8f, taperEnd = 0.4f)))
    add(p("Lettering", "chalk-letter", "Chalk lettering", 16f, spec = BrushSpec("square", 0.04f, angle = 35f, roundness = 0.3f, texture = ROUGH, textureScale = 1.5f)))
    add(p("Lettering", "graffiti", "Graffiti", 30f, spec = BrushSpec(spacing = 0.02f, pressureSize = 0.3f, taperEnd = 0.1f)))
    add(p("Lettering", "drip-letter", "Drip lettering", 20f, spec = BrushSpec(spacing = 0.03f, taperEnd = 0.05f, sizeJitter = 0.1f)))
    add(p("Lettering", "neon-letter", "Neon tube", 10f, spec = BrushSpec("soft", 0.02f, pressureSize = 0f)))
}

private val texture = buildList {
    add(p("Texture", "stipple", "Stipple", 24f, spec = BrushSpec("builtin:grain", 0.5f, scatter = 0.3f, angleJitter = 180f, pressureSize = 0.3f)))
    add(p("Texture", "stipple-fine", "Fine stipple", 12f, spec = BrushSpec("builtin:grain", 0.4f, scatter = 0.3f, angleJitter = 180f)))
    add(p("Texture", "dotted", "Dotted", 10f, spec = BrushSpec(spacing = 1.6f, pressureSize = 0f)))
    add(p("Texture", "dot-dense", "Dense dots", 8f, spec = BrushSpec(spacing = 0.9f, pressureSize = 0f, scatter = 0.6f, sizeJitter = 0.5f)))
    add(p("Texture", "hatch", "Hatching", 24f, spec = BrushSpec("builtin:hatch", 0.4f, pressureSize = 0.2f)))
    add(p("Texture", "crosshatch", "Cross-hatching", 24f, spec = BrushSpec("builtin:hatch", 0.35f, angleJitter = 90f, pressureSize = 0.2f)))
    add(p("Texture", "screentone", "Screentone", 40f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0f, texture = "builtin:tone", textureScale = 0.4f)))
    add(p("Texture", "screentone-coarse", "Coarse tone", 40f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0f, texture = "builtin:dots", textureScale = 0.5f)))
    add(p("Texture", "line-tone", "Line tone", 40f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0f, texture = "builtin:stripes", textureScale = 0.3f)))
    add(p("Texture", "noise-brush", "Noise", 40f, spec = BrushSpec(spacing = 0.05f, texture = NOISE, textureScale = 0.5f)))
    add(p("Texture", "grunge", "Grunge", 60f, 0.8f, spec = BrushSpec("builtin:splatter", 0.3f, angleJitter = 180f, sizeJitter = 0.4f, texture = ROUGH, textureScale = 2f)))
    add(p("Texture", "rust", "Rust", 50f, 0.7f, spec = BrushSpec("builtin:cloud", 0.25f, angleJitter = 180f, texture = ROUGH, textureScale = 1.2f)))
    add(p("Texture", "concrete", "Concrete", 70f, 0.5f, spec = BrushSpec("soft", 0.1f, flow = 0.5f, texture = NOISE, textureScale = 1.5f)))
    add(p("Texture", "fabric", "Fabric", 50f, 0.6f, spec = BrushSpec(spacing = 0.05f, texture = LINEN, textureScale = 0.8f)))
    add(p("Texture", "canvas-tex", "Canvas grain", 60f, 0.6f, spec = BrushSpec(spacing = 0.05f, texture = CANVAS, textureScale = 0.8f)))
    add(p("Texture", "wood-grain", "Wood grain", 30f, 0.8f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, sizeJitter = 0.1f, flow = 0.6f)))
    add(p("Texture", "fur", "Fur", 24f, spec = BrushSpec("builtin:hatch", 0.3f, followStroke = true, angle = 90f, angleJitter = 20f, sizeJitter = 0.3f)))
    add(p("Texture", "hair-strand", "Hair strands", 30f, 0.8f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, taperStart = 0.2f, taperEnd = 0.5f, flow = 0.7f)))
    add(p("Texture", "scales", "Scales", 20f, spec = BrushSpec("builtin:ring", 0.6f, pressureSize = 0.2f)))
    add(p("Texture", "checker-brush", "Checker", 40f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0f, texture = "builtin:checker", textureScale = 0.5f)))
}

private val nature = buildList {
    add(p("Nature", "grass", "Grass", 40f, spec = BrushSpec("builtin:grass", 0.3f, scatter = 0.2f, sizeJitter = 0.3f, angleJitter = 15f)))
    add(p("Nature", "grass-tall", "Tall grass", 70f, spec = BrushSpec("builtin:grass", 0.25f, scatter = 0.15f, sizeJitter = 0.4f, angleJitter = 25f)))
    add(p("Nature", "leaf", "Leaves", 30f, spec = BrushSpec("builtin:leaf", 0.6f, scatter = 0.5f, sizeJitter = 0.4f, angleJitter = 180f, pressureSize = 0.3f)))
    add(p("Nature", "foliage", "Foliage", 50f, spec = BrushSpec("builtin:leaf", 0.3f, scatter = 0.8f, sizeJitter = 0.5f, angleJitter = 180f, pressureSize = 0.3f)))
    add(p("Nature", "tree-canopy", "Tree canopy", 80f, spec = BrushSpec("builtin:cloud", 0.25f, scatter = 0.4f, sizeJitter = 0.4f, angleJitter = 180f, texture = NOISE)))
    add(p("Nature", "bush", "Bush", 50f, spec = BrushSpec("builtin:splatter", 0.3f, scatter = 0.3f, sizeJitter = 0.3f, angleJitter = 180f)))
    add(p("Nature", "cloud", "Cloud", 120f, 0.7f, spec = BrushSpec("builtin:cloud", 0.2f, scatter = 0.3f, sizeJitter = 0.4f, angleJitter = 180f, flow = 0.4f, pressureSize = 0.3f)))
    add(p("Nature", "cloud-soft", "Soft cloud", 160f, 0.4f, spec = BrushSpec("builtin:cloud", 0.15f, sizeJitter = 0.3f, angleJitter = 180f, flow = 0.25f)))
    add(p("Nature", "fog", "Fog", 240f, 0.2f, spec = BrushSpec("builtin:cloud", 0.15f, sizeJitter = 0.3f, angleJitter = 180f, flow = 0.12f, pressureSize = 0f)))
    add(p("Nature", "rain", "Rain", 60f, 0.7f, spec = BrushSpec("builtin:hatch", 1.2f, scatter = 1.5f, sizeJitter = 0.5f, pressureSize = 0f)))
    add(p("Nature", "snow", "Snow", 30f, spec = BrushSpec("builtin:snow", 1.4f, scatter = 2f, sizeJitter = 0.7f, angleJitter = 180f, pressureSize = 0f)))
    add(p("Nature", "snow-dots", "Snowfall", 10f, spec = BrushSpec(spacing = 2f, scatter = 3f, sizeJitter = 0.8f, pressureSize = 0f)))
    add(p("Nature", "stars", "Starfield", 6f, spec = BrushSpec(spacing = 2.5f, scatter = 4f, sizeJitter = 0.9f, pressureSize = 0f)))
    add(p("Nature", "flowers", "Flowers", 30f, spec = BrushSpec("builtin:flower", 1.1f, scatter = 0.7f, sizeJitter = 0.5f, angleJitter = 180f, pressureSize = 0.3f)))
    add(p("Nature", "rock", "Rock", 50f, spec = BrushSpec("builtin:chalk", 0.2f, angleJitter = 180f, sizeJitter = 0.3f, texture = ROUGH, textureScale = 1.5f)))
    add(p("Nature", "sand", "Sand", 50f, 0.7f, spec = BrushSpec("builtin:grain", 0.25f, scatter = 0.5f, angleJitter = 180f, sizeJitter = 0.3f)))
    add(p("Nature", "water-ripple", "Ripples", 40f, 0.7f, spec = BrushSpec("builtin:ring", 0.8f, scatter = 0.6f, sizeJitter = 0.6f, roundness = 0.4f, pressureSize = 0.3f)))
    add(p("Nature", "bark", "Bark", 30f, spec = BrushSpec("builtin:bristle", 0.04f, followStroke = true, angle = 90f, texture = ROUGH, textureScale = 0.8f)))
}

private val effects = buildList {
    add(p("Effects", "sparkle", "Sparkle stamps", 28f, spec = BrushSpec("builtin:sparkle", 1.2f, scatter = 0.8f, sizeJitter = 0.5f, angleJitter = 180f, pressureSize = 0f)))
    add(p("Effects", "glow", "Glow", 40f, 0.6f, spec = BrushSpec("soft", 0.05f, flow = 0.4f, pressureSize = 0.3f)))
    add(p("Effects", "glow-line", "Glow line", 14f, spec = BrushSpec("soft", 0.02f, pressureSize = 0.2f)))
    add(p("Effects", "light-beam", "Light beam", 80f, 0.25f, spec = BrushSpec("soft", 0.05f, flow = 0.2f, pressureSize = 0f, taperStart = 0.5f, taperEnd = 0.5f)))
    add(p("Effects", "bokeh", "Bokeh", 50f, 0.5f, spec = BrushSpec("soft", 1.4f, scatter = 1.5f, sizeJitter = 0.7f, flow = 0.5f, pressureSize = 0f)))
    add(p("Effects", "bokeh-ring", "Bokeh rings", 40f, 0.6f, spec = BrushSpec("builtin:ring", 1.4f, scatter = 1.5f, sizeJitter = 0.7f, pressureSize = 0f)))
    add(p("Effects", "glitter", "Glitter", 10f, spec = BrushSpec("builtin:sparkle", 0.8f, scatter = 2f, sizeJitter = 0.8f, angleJitter = 180f, pressureSize = 0f)))
    add(p("Effects", "stars-stamp", "Stars", 24f, spec = BrushSpec("builtin:star", 1.3f, scatter = 0.8f, sizeJitter = 0.5f, angleJitter = 180f, pressureSize = 0f)))
    add(p("Effects", "speed-lines", "Speed lines", 60f, spec = BrushSpec("builtin:hatch", 0.5f, followStroke = true, scatter = 0.6f, sizeJitter = 0.4f, pressureSize = 0f)))
    add(p("Effects", "smoke", "Smoke", 90f, 0.35f, spec = BrushSpec("builtin:cloud", 0.15f, followStroke = true, sizeJitter = 0.4f, angleJitter = 60f, flow = 0.25f)))
    add(p("Effects", "fire", "Fire", 40f, 0.8f, spec = BrushSpec("builtin:leaf", 0.25f, followStroke = true, sizeJitter = 0.5f, scatter = 0.2f, angleJitter = 20f, taperEnd = 0.6f)))
    add(p("Effects", "electric", "Electric", 6f, spec = BrushSpec(spacing = 0.2f, scatter = 0.5f, pressureSize = 0f)))
    add(p("Effects", "bubbles", "Bubbles", 30f, spec = BrushSpec("builtin:ring", 1.5f, scatter = 1.2f, sizeJitter = 0.7f, pressureSize = 0f)))
    add(p("Effects", "dust", "Dust particles", 8f, 0.7f, spec = BrushSpec("soft", 2f, scatter = 3f, sizeJitter = 0.9f, pressureSize = 0f)))
    add(p("Effects", "halo", "Halo", 60f, 0.5f, spec = BrushSpec("builtin:ring", 0.05f, flow = 0.4f, pressureSize = 0f)))
    add(p("Effects", "flare", "Lens flare", 70f, 0.6f, spec = BrushSpec("builtin:sparkle", 2f, sizeJitter = 0.5f, flow = 0.8f, pressureSize = 0f)))
}

private val deco = buildList {
    add(p("Deco", "hearts", "Hearts", 26f, spec = BrushSpec("builtin:heart", 1.4f, sizeJitter = 0.3f, angleJitter = 30f, pressureSize = 0f)))
    add(p("Deco", "heart-trail", "Heart trail", 18f, spec = BrushSpec("builtin:heart", 1.2f, followStroke = true, pressureSize = 0f)))
    add(p("Deco", "star-trail", "Star trail", 20f, spec = BrushSpec("builtin:star", 1.3f, followStroke = true, pressureSize = 0f)))
    add(p("Deco", "flower-chain", "Flower chain", 24f, spec = BrushSpec("builtin:flower", 1.1f, followStroke = true, pressureSize = 0f)))
    add(p("Deco", "leaf-vine", "Leaf vine", 22f, spec = BrushSpec("builtin:leaf", 0.9f, followStroke = true, angle = 60f, pressureSize = 0f)))
    add(p("Deco", "dash-line", "Dashes", 8f, spec = BrushSpec("square", 2f, followStroke = true, roundness = 0.3f, pressureSize = 0f)))
    add(p("Deco", "dot-line", "Dot line", 8f, spec = BrushSpec(spacing = 2.2f, pressureSize = 0f)))
    add(p("Deco", "stitch", "Stitches", 12f, spec = BrushSpec("square", 1.8f, followStroke = true, roundness = 0.2f, pressureSize = 0f)))
    add(p("Deco", "rings-chain", "Chain", 16f, spec = BrushSpec("builtin:ring", 0.7f, followStroke = true, roundness = 0.5f, pressureSize = 0f)))
    add(p("Deco", "confetti", "Confetti", 16f, spec = BrushSpec("square", 1.5f, scatter = 2f, sizeJitter = 0.6f, angleJitter = 180f, roundness = 0.5f, pressureSize = 0f)))
    add(p("Deco", "snowflakes", "Snowflakes", 30f, spec = BrushSpec("builtin:snow", 1.4f, sizeJitter = 0.4f, angleJitter = 180f, pressureSize = 0f)))
    add(p("Deco", "ribbon", "Ribbon", 20f, spec = BrushSpec("square", 0.02f, followStroke = true, roundness = 0.3f, angle = 45f, pressureSize = 0f)))
    add(p("Deco", "lace", "Lace", 20f, spec = BrushSpec("builtin:ring", 0.5f, pressureSize = 0f, texture = "builtin:dots", textureScale = 0.3f)))
    add(p("Deco", "sticker-sparkle", "Twinkles", 22f, spec = BrushSpec("builtin:sparkle", 1.8f, scatter = 0.4f, sizeJitter = 0.6f, pressureSize = 0f)))
    add(p("Deco", "polka", "Polka dots", 14f, spec = BrushSpec(spacing = 1.8f, scatter = 1.2f, pressureSize = 0f)))
    add(p("Deco", "border-scallop", "Scallop border", 18f, spec = BrushSpec("builtin:ring", 0.55f, followStroke = true, pressureSize = 0f)))
}

private val blend = buildList {
    add(p("Blend", "smudge", "Smudge", 30f, 0.8f, brush = "smudge"))
    add(p("Blend", "mixer", "Mixer (wet blend)", 30f, 0.5f, brush = "mixer"))
    add(p("Blend", "smudge-soft", "Soft smudge", 50f, 0.5f, brush = "smudge"))
    add(p("Blend", "smudge-strong", "Strong smudge", 24f, 1f, brush = "smudge"))
    add(p("Blend", "smudge-fine", "Fine smudge", 10f, 0.7f, brush = "smudge"))
    add(p("Blend", "finger", "Finger blend", 36f, 0.6f, brush = "smudge"))
    add(p("Blend", "mixer-light", "Light mix", 40f, 0.25f, brush = "mixer"))
    add(p("Blend", "mixer-heavy", "Heavy mix", 30f, 0.8f, brush = "mixer"))
    add(p("Blend", "wet-paint", "Wet paint", 24f, 0.6f, brush = "mixer"))
    add(p("Blend", "blender-big", "Big blender", 80f, 0.4f, brush = "smudge"))
}

/** Brushes made for the photographed surfaces: real paper, canvas, stone and wood grain. */
private val surfaces = listOf(
    p("Dry media", "charcoal-cold-press", "Charcoal, cold press", 18f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.7f, taperEnd = 0.2f, texture = "builtin:cold-press")),
    p("Dry media", "pastel-kraft", "Pastel on kraft", 24f, 0.9f, spec = BrushSpec("square", 0.05f, followStroke = true, roundness = 0.5f, pressureOpacity = 0.6f, texture = "builtin:kraft")),
    p("Dry media", "chalk-stone", "Chalk on stone", 22f, spec = BrushSpec(spacing = 0.05f, pressureOpacity = 0.5f, texture = "builtin:stone")),
    p("Paint", "oil-canvas", "Oil on canvas", 30f, spec = BrushSpec("builtin:bristle", 0.03f, followStroke = true, angle = 90f, texture = CANVAS)),
    p("Paint", "dry-burlap", "Burlap dry brush", 34f, spec = BrushSpec("builtin:bristle", 0.05f, followStroke = true, angle = 90f, flow = 0.8f, texture = "builtin:burlap")),
    p("Watercolor", "wash-cold-press", "Cold press wash", 50f, 0.4f, spec = BrushSpec("soft", 0.05f, pressureOpacity = 0.8f, flow = 0.5f, texture = "builtin:cold-press")),
    p("Watercolor", "wash-crumpled", "Crumpled wash", 60f, 0.35f, spec = BrushSpec("soft", 0.05f, pressureOpacity = 0.8f, flow = 0.5f, texture = "builtin:crumpled")),
    p("Texture", "paper-grain", "Paper grain", 60f, 0.5f, spec = BrushSpec("soft", 0.05f, pressureSize = 0.2f, texture = PAPER)),
    p("Texture", "wood-grain-photo", "Wood grain (real)", 70f, 0.8f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0.2f, texture = "builtin:wood")),
    p("Texture", "marble-veins", "Marble veins", 70f, 0.7f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0.2f, texture = "builtin:marble")),
    p("Texture", "leather-grain", "Leather", 60f, 0.7f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0.2f, texture = "builtin:leather")),
    p("Texture", "plaster-wall", "Plaster wall", 70f, 0.7f, spec = BrushSpec(spacing = 0.04f, pressureSize = 0.2f, texture = "builtin:plaster")),
    p("Texture", "sponge-mottled", "Mottled sponge", 50f, 0.7f, spec = BrushSpec("soft", 0.08f, scatter = 0.2f, pressureSize = 0.3f, texture = "builtin:mottled")),
)

// B10: brushes that need the colour jitter and fading taper of the engine
private val lively = listOf(
    p("Ink", "ink-fading", "Fading ink", 8f, spec = BrushSpec(spacing = 0.03f, taperStart = 0.15f, taperEnd = 0.35f, taperOpacity = true)),
    p("Paint", "paint-variegated", "Variegated paint", 30f, 0.8f, spec = BrushSpec("builtin:bristle", 0.08f, followStroke = true, hueJitter = 0.15f, valueJitter = 0.25f, texture = CANVAS)),
    p("Watercolor", "wc-variegated", "Variegated wash", 60f, 0.5f, spec = BrushSpec("builtin:blot", 0.08f, angleJitter = 180f, flow = 0.2f, hueJitter = 0.25f, satJitter = 0.3f, texture = PAPER, textureScale = 1.6f)),
    p("Nature", "foliage-jitter", "Leafy foliage", 36f, spec = BrushSpec("builtin:leaf", 0.5f, angleJitter = 180f, scatter = 0.6f, sizeJitter = 0.5f, hueJitter = 0.3f, valueJitter = 0.4f)),
    p("Nature", "grass-jitter", "Meadow grass", 40f, spec = BrushSpec("builtin:grass", 0.4f, angleJitter = 20f, scatter = 0.3f, sizeJitter = 0.4f, hueJitter = 0.2f, valueJitter = 0.35f)),
    p("Nature", "flowers-jitter", "Wild flowers", 30f, spec = BrushSpec("builtin:flower", 1.2f, angleJitter = 180f, scatter = 0.8f, sizeJitter = 0.5f, hueJitter = 1f, satJitter = 0.2f)),
    p("Texture", "fur-jitter", "Shaded fur", 18f, spec = BrushSpec("builtin:hatch", 0.15f, followStroke = true, sizeJitter = 0.3f, angleJitter = 15f, valueJitter = 0.35f, hueJitter = 0.05f, taperEnd = 0.3f, taperOpacity = true)),
    p("Texture", "skin-speckle", "Skin speckle", 40f, 0.4f, spec = BrushSpec("builtin:splatter", 0.6f, scatter = 0.8f, sizeJitter = 0.7f, angleJitter = 180f, satJitter = 0.3f, valueJitter = 0.3f)),
    p("Effects", "confetti-jitter", "Rainbow confetti", 24f, spec = BrushSpec("square", 1.5f, angleJitter = 180f, scatter = 1.5f, sizeJitter = 0.5f, roundness = 0.5f, hueJitter = 1f)),
    p("Liquify", "liquify-push", "Push", 80f, 0.6f, brush = "liquify_push"),
    p("Liquify", "liquify-push-fine", "Push (fine)", 30f, 0.5f, brush = "liquify_push"),
    p("Liquify", "liquify-pinch", "Pinch", 90f, 0.5f, brush = "liquify_pinch"),
    p("Liquify", "liquify-bloat", "Bloat", 90f, 0.5f, brush = "liquify_bloat"),
    p("Liquify", "liquify-twirl", "Twirl", 90f, 0.5f, brush = "liquify_twirl"),
    p("Liquify", "liquify-push-wide", "Push (wide)", 200f, 0.4f, brush = "liquify_push"),
    p("Liquify", "liquify-pinch-fine", "Pinch (fine)", 36f, 0.6f, brush = "liquify_pinch"),
    p("Liquify", "liquify-bloat-fine", "Bloat (fine)", 36f, 0.6f, brush = "liquify_bloat"),
    p("Liquify", "liquify-twirl-strong", "Twirl (strong)", 120f, 1f, brush = "liquify_twirl"),
    p("Effects", "sparkle-jitter", "Rainbow sparkle", 26f, spec = BrushSpec("builtin:sparkle", 1.3f, angleJitter = 45f, scatter = 1f, sizeJitter = 0.6f, hueJitter = 1f, satJitter = 0.3f)),
)

val BUILTIN_PRESETS: List<BrushPreset> = sketch + ink + marker + paint + watercolor + airbrush + dry + lettering + texture + nature + effects + deco + blend + surfaces + lively
