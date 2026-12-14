package app.muse.core

import kotlinx.serialization.json.*
import java.util.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object Limits {
    const val MIN_CANVAS = 16
    const val MAX_CANVAS = 8192
    const val MAX_CAPTIONS = 2000
    const val MAX_LAYERS = 100
    const val MAX_POINTS = 10_000
    const val MAX_BATCH = 300
    const val MAX_STROKES_PER_LAYER = 20_000
    const val MAX_TEXT = 2_000
    const val MAX_COORD = 100_000f
    const val MAX_PREVIEW = 2048
    const val MAX_EXPORT = 8192
    /** Pictures Muse makes for its own use (merged layers, library art): the renderer reads images back at most this big anyway. */
    const val MAX_PICTURE = 4096
    const val MAX_CLIPS = 100
    const val MAX_MARKERS = 1000
    /** Picture-in-picture tracks: each is decoded alongside the main track, so phones run out of decoders past a few. */
    const val MAX_VIDEO_TRACKS = 4
    const val MAX_AUDIO = 20
    const val MAX_AUDIO_TRACKS = 8
    const val MAX_KEYFRAMES = 400
    const val MAX_VIDEO_MS = 10 * 60 * 1000L
    const val MIN_CLIP_MS = 100L
    val FPS = listOf(24, 25, 30, 60)
}

/** Size presets shared by Drawing and Studio. */
val PRESETS = linkedMapOf("1:1" to (1080 to 1080), "4:5" to (1080 to 1350), "9:16" to (1080 to 1920), "16:9" to (1920 to 1080))

private val projectId = "projectId" to sStr("Project id from projects_list or a create tool.")
private val layerId = "layerId" to sStr("Layer id from projects_get_state or an add tool.")
private val coord = { d: String -> sNum(d, -Limits.MAX_COORD, Limits.MAX_COORD) }
private val size = { d: String -> sNum(d, 1, Limits.MAX_COORD) }
private val opacity = "opacity" to sNum("0 = invisible, 1 = opaque.", 0, 1)
private fun curveProp(what: String) = buildJsonObject {
    put("type", "array"); put("description", "$what: [[x, y], ...] in 0..1, 2-16 points, joined smoothly; [] removes it.")
    putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } }
}
private val PRESET_IDS = PRESETS.keys.toList() + CANVAS_PRESETS.map { it.id }
private val presetOrSize = arrayOf(
    "preset" to sEnum("Size preset: an aspect ratio, or a named size (canvas_presets_list: social posts, thumbnails, covers, print with bleed). Give either this or width and height.", *PRESET_IDS.toTypedArray()),
    "width" to sInt("Canvas width in px.", Limits.MIN_CANVAS, Limits.MAX_CANVAS),
    "height" to sInt("Canvas height in px.", Limits.MIN_CANVAS, Limits.MAX_CANVAS),
    "background" to sColor("Background color, default white."),
)

private fun Args.canvasSize(): Pair<Int, Int> = when {
    has("preset") -> choice("preset", PRESET_IDS).let { k -> PRESETS[k] ?: canvasPreset(k)!!.let { it.width to it.height } }
    has("width") && has("height") -> int("width", Limits.MIN_CANVAS, Limits.MAX_CANVAS) to int("height", Limits.MIN_CANVAS, Limits.MAX_CANVAS)
    else -> fail("Give 'preset' or both 'width' and 'height'.")
}

/** The bleed and safe-area guides of the named preset in this call, if any. */
private fun Args.presetGuides(): LayoutGuides? = opt("preset") { canvasPreset(str(it))?.guides }

private fun encode(p: Project) = museJson.encodeToJsonElement(Project.serializer(), p)

private fun summary(p: Project) = buildJsonObject {
    put("id", p.id); put("name", p.name); put("kind", p.kind)
    put("width", p.width); put("height", p.height); put("background", p.background)
    put("layerCount", when (p) { is DrawingProject -> p.layers.size; is LayeredProject -> p.layers.size })
    if (p is VideoProject) { put("durationMs", p.durationMs); put("clipCount", p.clips.size); put("audioCount", p.audio.size) }
}

/** A drawing project for inspection: strokes are summarized unless asked for. */
private val NEW_LAYER = museJson.encodeToJsonElement(DrawingLayer.serializer(), DrawingLayer("", "")).jsonObject
private val LAYER_LISTED = setOf("id", "name", "visible", "opacity", "blend", "strokes", "mask", "balloons")

private fun drawingState(p: DrawingProject, includeStrokes: Boolean) = buildJsonObject {
    summary(p).forEach { (k, v) -> put(k, v) }
    putJsonArray("layers") {
        p.layers.forEach { l ->
            addJsonObject {
                put("id", l.id); put("name", l.name); put("visible", l.visible); put("opacity", l.opacity); put("blend", l.blend)
                // every other property that differs from a new layer (clip, alphaLock, adjust, effects, …), so nothing set is hidden
                val all = museJson.encodeToJsonElement(DrawingLayer.serializer(), l).jsonObject
                all.forEach { (k, v) -> if (k !in LAYER_LISTED && v != NEW_LAYER[k]) put(k, v) }
                put("strokeCount", l.strokes.size)
                l.mask?.let { m -> putJsonObject("mask") { put("strokeCount", m.strokes.size); put("enabled", m.enabled); put("invert", m.invert) } }
                if (l.balloons.isNotEmpty()) put("balloonCount", l.balloons.size)
                if (includeStrokes) put("strokes", museJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Stroke.serializer()), l.strokes))
            }
        }
    }
    if (p.folders.isNotEmpty()) put("folders", museJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(LayerFolder.serializer()), p.folders))
    if (p.references.isNotEmpty()) putJsonArray("references") { p.references.forEach { add(it) } }
    p.guides?.let { put("guides", museJson.encodeToJsonElement(DrawingGuides.serializer(), it)) }
    if (p.landmarks.isNotEmpty()) putJsonObject("landmarks") { p.landmarks.forEach { (k, v) -> putJsonArray(k) { add(v[0].roundToInt()); add(v[1].roundToInt()) } } }
    put("note", "Layers are listed bottom to top; a folder's layers sit together.")
}

// ---------------------------------------------------------------- lookups

private fun Muse.Ctx.anyProject(a: Args): Project = muse.get(a.str("projectId")).also { projectId = it.id }

private fun Muse.Ctx.drawing(a: Args): DrawingProject =
    anyProject(a) as? DrawingProject ?: fail("Project '${projectId}' is a design project; this tool needs a drawing project.")

private fun Muse.Ctx.layered(a: Args): LayeredProject =
    anyProject(a) as? LayeredProject ?: fail("Project '${projectId}' is a drawing project; this tool needs a design or video project.")

private fun Muse.Ctx.video(a: Args): VideoProject =
    anyProject(a) as? VideoProject ?: fail("Project '${projectId}' is not a video project.")

private fun DrawingProject.layer(id: String) =
    layers.firstOrNull { it.id == id } ?: fail("No layer '$id' in '${this.id}'. Layers: ${layers.joinToString { it.id }}.")

private fun LayeredProject.layer(id: String) =
    layers.firstOrNull { it.id == id } ?: fail("No layer '$id' in '${this.id}'. Layers: ${layers.joinToString { it.id }}.")

private fun DrawingProject.withLayer(l: DrawingLayer) = copy(layers = layers.map { if (it.id == l.id) l else it })

/** The layer, if neither it nor its folder is locked. */
private fun DrawingProject.editable(id: String) = layer(id).also {
    if (isLocked(it)) fail("Layer '${it.name}' is locked${if (it.locked) "" else " by its folder"}; unlock it first (drawing_update_layer or drawing_update_folder with locked=false).")
}

private fun DrawingProject.folder(id: String) =
    folders.firstOrNull { it.id == id } ?: fail("No folder '$id' in '${this.id}'. Folders: ${folders.joinToString { it.id }.ifEmpty { "none" }}.")

private fun DrawingProject.members(f: LayerFolder) = layers.filter { it.folder == f.id }

/** Folders that lost their last layer go away. */
private fun DrawingProject.tidy() = copy(folders = folders.filter { f -> layers.any { it.folder == f.id } })

/** A vector layer holds only lines; [what] (a fill, a gradient) belongs on a normal layer. */
private fun DrawingLayer.notVector(what: String) = also { if (vector) fail("'$name' is a vector layer: it holds lines only. Put $what on a normal layer.") }

/** The vector layer [id], for path editing tools. */
private fun DrawingProject.vectorLayer(id: String) = editable(id).also { if (!it.vector) fail("'${it.name}' is not a vector layer; add one with drawing_add_layer vector=true.") }

/** A fresh stroke on [l] keeps the layer's alpha lock, except erasing, which an alpha lock does not stop. */
private fun Stroke.on(l: DrawingLayer) = if (l.alphaLock && !erase) copy(alphaLock = true) else this

private val targetProp = "target" to sEnum("layer (default), or mask: paint the layer's mask instead (paint hides, erasing shows again). Add a mask first with drawing_set_layer_mask.", "layer", "mask")

/** True when the paint goes on the layer's mask ('target' mask). */
private fun Args.onMask(l: DrawingLayer) = (opt("target") { choice(it, listOf("layer", "mask")) } == "mask").also {
    if (it && l.mask == null) fail("Layer '${l.name}' has no mask; add one with drawing_set_layer_mask.")
}

/** [l] with [add] painted on its mask: no alpha lock there, and the mask has the same room as a layer. */
private fun DrawingLayer.maskedWith(add: List<Stroke>): DrawingLayer {
    val m = mask!!
    if (m.strokes.size + add.size > Limits.MAX_STROKES_PER_LAYER) fail("The mask of '$name' is full (${Limits.MAX_STROKES_PER_LAYER} strokes).")
    return copy(mask = m.copy(strokes = m.strokes + add.map { it.copy(alphaLock = false) }))
}

/**
 * The stack with [block] (in its order, given [folder]) taken out and put back with [below] other layers under it,
 * pushed up past any folder it would otherwise split.
 */
private fun DrawingProject.placed(block: List<DrawingLayer>, folder: String?, below: Int): List<DrawingLayer> {
    val ids = block.map { it.id }.toSet()
    val rest = layers.filter { it.id !in ids }
    var k = below.coerceIn(0, rest.size)
    while (k in 1 until rest.size && rest[k - 1].folder != null && rest[k - 1].folder == rest[k].folder) k++
    return rest.take(k) + block.map { it.copy(folder = folder) } + rest.drop(k)
}

/** How many other layers sit under the topmost of [ids]: where a gathered block goes. */
private fun DrawingProject.underTop(ids: Set<String>) = layers.take(layers.indexOfLast { it.id in ids }).count { it.id !in ids }
private fun LayeredProject.withLayer(l: DesignLayer) = withLayers(layers.map { if (it.id == l.id) l else it })

/** Custom-brush arguments: any of them turns a stroke into a stamped brush (see [BrushSpec]). */
private val specProps = arrayOf(
    "tip" to sStr("Custom brush tip: round, soft, square, or a stamp material id (materials_list)."),
    "spacing" to sNum("Gap between stamps as a fraction of size: 0.05 smooth, 1.5 dotted.", 0.01, 5),
    "angle" to sNum("Tip angle in degrees.", -360, 360), "followStroke" to sBool("Turn the tip with the stroke's direction."),
    "roundness" to sNum("Tip height / width: 1 round, 0.2 flat (calligraphy).", 0.05, 1),
    "taperStart" to sNum("Share of the stroke that thins in at the start.", 0, 1), "taperEnd" to sNum("Share of the stroke that thins out at the end.", 0, 1),
    "pressureSize" to sNum("How much pressure changes size, 0..1 (default 1).", 0, 1), "pressureOpacity" to sNum("How much pressure changes opacity, 0..1.", 0, 1),
    "flow" to sNum("Paint per stamp, 0..1; low builds up softly.", 0.01, 1), "scatter" to sNum("Random offset per stamp, as a fraction of size.", 0, 5),
    "sizeJitter" to sNum("Random size change per stamp, 0..1.", 0, 1), "angleJitter" to sNum("Random turn per stamp, degrees.", 0, 360),
    "texture" to sStr("Texture or pattern material id masking the paint (materials_list)."), "textureScale" to sNum("Texture scale.", 0.1, 10),
    "taperOpacity" to sBool("The taper fades the paint as well as thinning it."),
    "hueJitter" to sNum("Random hue change per stamp, 0..1 (1 = up to ±60°).", 0, 1),
    "satJitter" to sNum("Random saturation change per stamp, 0..1.", 0, 1), "valueJitter" to sNum("Random brightness change per stamp, 0..1.", 0, 1),
)
private val SPEC_KEYS = specProps.map { it.first }

/** The custom brush these arguments describe, on top of [base]; null when none is given and [base] is null. */
private fun Muse.Ctx.spec(a: Args, base: BrushSpec?): BrushSpec? {
    if (SPEC_KEYS.none { a.has(it) }) return base
    val b = base ?: BrushSpec()
    return BrushSpec(
        tip = a.opt("tip") { str(it, 80) } ?: b.tip, spacing = a.opt("spacing") { float(it, 0.01f, 5f) } ?: b.spacing,
        angle = a.opt("angle") { float(it, -360f, 360f) } ?: b.angle, followStroke = a.opt("followStroke") { bool(it) } ?: b.followStroke,
        roundness = a.opt("roundness") { float(it, 0.05f, 1f) } ?: b.roundness,
        taperStart = a.opt("taperStart") { float(it, 0f, 1f) } ?: b.taperStart, taperEnd = a.opt("taperEnd") { float(it, 0f, 1f) } ?: b.taperEnd,
        pressureSize = a.opt("pressureSize") { float(it, 0f, 1f) } ?: b.pressureSize, pressureOpacity = a.opt("pressureOpacity") { float(it, 0f, 1f) } ?: b.pressureOpacity,
        flow = a.opt("flow") { float(it, 0.01f, 1f) } ?: b.flow, scatter = a.opt("scatter") { float(it, 0f, 5f) } ?: b.scatter,
        sizeJitter = a.opt("sizeJitter") { float(it, 0f, 1f) } ?: b.sizeJitter, angleJitter = a.opt("angleJitter") { float(it, 0f, 360f) } ?: b.angleJitter,
        texture = a.opt("texture") { str(it, 80).ifEmpty { null } } ?: b.texture, textureScale = a.opt("textureScale") { float(it, 0.1f, 10f) } ?: b.textureScale,
        taperOpacity = a.opt("taperOpacity") { bool(it) } ?: b.taperOpacity,
        hueJitter = a.opt("hueJitter") { float(it, 0f, 1f) } ?: b.hueJitter, satJitter = a.opt("satJitter") { float(it, 0f, 1f) } ?: b.satJitter,
        valueJitter = a.opt("valueJitter") { float(it, 0f, 1f) } ?: b.valueJitter,
    ).also { muse.checkSpec(it) }
}

private fun presetJson(p: BrushPreset, fav: Set<String>) = buildJsonObject {
    put("id", p.id); put("name", p.name); put("brush", p.brush); put("size", p.size); put("opacity", p.opacity)
    put("builtin", p.builtin); put("favorite", p.id in fav); put("category", p.category.ifEmpty { MY_BRUSHES })
    p.spec?.let { put("spec", museJson.encodeToJsonElement(BrushSpec.serializer(), it)) }
}

private val layerIds = "layerIds" to buildJsonObject {
    put("type", "array"); put("description", "Layer ids (from projects_get_state).")
    putJsonObject("items") { put("type", "string") }
}

/** The layers named in 'layerIds', in stack order (bottom first); every id must exist. */
private fun LayeredProject.layersOf(a: Args): List<DesignLayer> {
    val ids = a.array("layerIds").map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: fail("'layerIds' must be strings.") }.toSet()
    if (ids.isEmpty()) fail("'layerIds' must not be empty.")
    ids.forEach { layer(it) }
    return layers.filter { it.id in ids }
}

/** [l] with the typography arguments of this call applied. */
private fun Muse.Ctx.textStyled(l: TextLayer, a: Args): TextLayer {
    val font = a.opt("fontAsset") { str(it) }?.also { id -> muse.assets.get(id)?.takeIf { it.type == "font" } ?: fail("No font asset '$id'. Import a .ttf or .otf font first.") }
    return l.copy(
        italic = a.opt("italic") { bool(it) } ?: l.italic, underline = a.opt("underline") { bool(it) } ?: l.underline, caps = a.opt("caps") { bool(it) } ?: l.caps,
        letterSpacing = a.opt("letterSpacing") { float(it, -0.5f, 2f) } ?: l.letterSpacing,
        outlineColor = a.opt("outlineColor") { color(it) } ?: l.outlineColor, outlineWidth = a.opt("outlineWidth") { float(it, 0f, 200f) } ?: l.outlineWidth,
        background = if (a.opt("removeBackground") { bool(it) } == true) null else a.opt("background") { color(it) } ?: l.background,
        backgroundRadius = a.opt("backgroundRadius") { float(it, 0f, 1000f) } ?: l.backgroundRadius,
        fontAsset = if (a.opt("removeFontAsset") { bool(it) } == true) null else font ?: l.fontAsset,
        arc = a.opt("arc") { float(it, -360f, 360f) } ?: l.arc,
        gradient = if (a.opt("removeTextGradient") { bool(it) } == true) null else a.opt("textGradient") { color(it) } ?: l.gradient,
        gradientAngle = a.opt("textGradientAngle") { float(it, -360f, 360f) } ?: l.gradientAngle,
        reveal = a.opt("reveal") { choice(it, REVEALS) } ?: l.reveal, revealMs = a.opt("revealMs") { int(it, 100, 60000).toLong() } ?: l.revealMs,
    )
}

private fun <T> List<T>.moved(item: T, index: Int): List<T> =
    toMutableList().apply { remove(item); add(index.coerceIn(0, size), item) }

private fun checkLayerRoom(count: Int) { if (count >= Limits.MAX_LAYERS) fail("A project can have at most ${Limits.MAX_LAYERS} layers.") }

// ---------------------------------------------------------------- geometry for drawing shapes

private fun shapePoints(shape: String, x: Float, y: Float, w: Float, h: Float): List<Float> {
    val pts = when (shape) {
        "line" -> listOf(x to y, x + w to y + h)
        "rect" -> listOf(x to y, x + w to y, x + w to y + h, x to y + h, x to y)
        else -> (0..72).map { i -> val t = 2 * PI * i / 72; (x + w / 2 + w / 2 * cos(t)).toFloat() to (y + h / 2 + h / 2 * sin(t)).toFloat() }
    }
    return pts.flatMap { (px, py) -> listOf(px, py, 1f) }
}

/** The selection mask named by [k] (from drawing_select on [p]), checked. */
private fun Muse.Ctx.selectionOf(a: Args, k: String, p: DrawingProject): String = a.str(k, 80).also { id ->
    muse.assets.get(id)?.takeIf { it.type == "image" && it.hidden && it.sourceProjectId == p.id } ?: fail("No selection '$id' in this drawing; make one with drawing_select.")
}

/** The 'within' selection of this call, or null. */
private fun Muse.Ctx.within(a: Args, p: DrawingProject): String? = if (a.has("within")) selectionOf(a, "within", p) else null

/** A selection mask's pixels (0..255), at [w]×[h]. */
private fun Muse.Ctx.maskPixels(id: String, w: Int, h: Int): IntArray {
    val m = muse.platform.decode(muse.assets.file(muse.assets.get(id)!!).readBytes())
    if (m.width != w || m.height != h) fail("Selection '$id' was made at another size; make it again.")
    return IntArray(m.px.size) { m.px[it] ushr 24 }
}

/** Longest side of selection masks and of the pixels they read. */
/** Light directions for drawing_shade: a step toward the light. */
/** Named points a drawing keeps (drawing_construct, drawing_landmarks). */
private const val MAX_LANDMARKS = 400

private val LIGHTS = mapOf("top_left" to (-1f to -1f), "top" to (0f to -1f), "top_right" to (1f to -1f), "left" to (-1f to 0f), "right" to (1f to 0f),
    "bottom_left" to (-1f to 1f), "bottom" to (0f to 1f), "bottom_right" to (1f to 1f))

private fun DrawingProject.maskSize() = minOf(2048, max(width, height))

/** Points that may also be names: [[x, y], "chin", "40%,30%", ["eye_left@0,-10", 0.6], ...]. */
private fun namedPointsSchema(d: String) = buildJsonObject {
    put("type", "array"); put("description", "$d A point is [x, y] or [x, y, pressure] in canvas px, or a name: a landmark from drawing_construct / drawing_landmarks (\"chin\"), a share of the canvas (\"40%,30%\"), a canvas anchor (center, top_left, ...), halfway between two (\"eye_left~eye_right\", \"a~b:0.25\"), moved by px (\"chin@0,20\") or by heads (\"waist@-0.4h,0\", sizes that stay right at any scale), or [name, pressure].")
    putJsonObject("items") { putJsonArray("anyOf") { addJsonObject { put("type", "array") }; addJsonObject { put("type", "string") } } }
}
private fun pointsSchema(d: String) = buildJsonObject { put("type", "array"); put("description", d); putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } } }
private val withinProp = "within" to sStr("Paint only inside this selection (a selectionId from drawing_select).")
private val symmetryProp = "symmetry" to buildJsonObject {
    put("type", "object"); put("description", "Symmetry (instead of mirror): type vertical | horizontal | quad | radial, centre cx, cy (default the canvas centre), count (radial copies, 2-$MAX_SYMMETRY), mirror (radial: also mirror each copy, a kaleidoscope).")
}

/** The stroke's symmetry: the 'symmetry' object, or 'mirror' (left-right about the centre); null for none. */
private fun Args.symmetry(p: DrawingProject): Symmetry? {
    if (has("symmetry") && has("mirror")) fail("Give 'symmetry' or 'mirror', not both.")
    if (!has("symmetry")) return if (opt("mirror") { bool(it) } == true) Symmetry("vertical", p.width / 2f, p.height / 2f) else null
    val o = Args(obj("symmetry"))
    val m = Limits.MAX_COORD
    return Symmetry(o.opt("type") { choice(it, SYMMETRIES) } ?: "vertical", o.opt("cx") { float(it, -m, m) } ?: (p.width / 2f), o.opt("cy") { float(it, -m, m) } ?: (p.height / 2f),
        o.opt("count") { int(it, 2, MAX_SYMMETRY) } ?: 6, o.opt("mirror") { bool(it) } ?: false)
}

private val smoothProp = "smooth" to sBool("Run a smooth curve (Catmull-Rom) through the points, so a few points make a clean line or outline. Default false.")
private val autoWeightProp = "autoWeight" to sBool("Inked line weight: taper both ends and thin tight curves (multiplies the pressures). Default false.")

/** [k]'s points, smoothed into a curve with smooth: true ([closed] for outlines) and given line weight with autoWeight: true. */
private fun Args.curve(k: String, closed: Boolean, p: DrawingProject? = null): List<Float> {
    var pts = points(k, p)
    if (opt("smooth") { bool(it) } == true) pts = catmullRom(pts, closed, maxPoints = Limits.MAX_POINTS)
    if (opt("autoWeight") { bool(it) } == true) pts = autoWeight(pts)
    return pts
}

/** [k]'s points; on a drawing, a point may be a name ("chin", "40%,30%", "eye_left@0,-20", "a~b") or [name, pressure]. */
private fun Args.points(k: String = "points", p: DrawingProject? = null): List<Float> {
    val arr = array(k)
    if (arr.isEmpty()) fail("'$k' must not be empty.")
    if (arr.size > Limits.MAX_POINTS) fail("A stroke can have at most ${Limits.MAX_POINTS} points; split it into several strokes.")
    val out = ArrayList<Float>(arr.size * 3)
    arr.forEachIndexed { i, el ->
        val name = (el as? JsonPrimitive)?.takeIf { it.isString } ?: ((el as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.takeIf { it.isString }
        if (name != null) {
            if (p == null) fail("$k[$i] must be [x, y]; named points work on drawings.")
            val (x, y) = p.point(name.content, "$k[$i]")
            val pr = (el as? JsonArray)?.getOrNull(1)?.let { (it as? JsonPrimitive)?.floatOrNull ?: fail("$k[$i] must be [name, pressure].") } ?: 1f
            out += x; out += y; out += pr.coerceIn(0.05f, 1f)
            return@forEachIndexed
        }
        val q = (el as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull } ?: fail("$k[$i] must be [x, y], [x, y, pressure] or a point name.")
        if (q.size !in 2..3 || q.any { it == null || !it.isFinite() }) fail("$k[$i] must be [x, y] or [x, y, pressure] with numbers.")
        val (x, y) = q[0]!! to q[1]!!
        if (kotlin.math.abs(x) > Limits.MAX_COORD || kotlin.math.abs(y) > Limits.MAX_COORD) fail("$k[$i] is out of range.")
        out += x; out += y; out += (q.getOrNull(2) ?: 1f).coerceIn(0.05f, 1f)
    }
    return out
}

private val penSchema = buildJsonObject {
    put("type", "object")
    put("description", "Draw like a hand, with no coordinates: {from, moves}. from is where the pen goes down (a named point such as \"ear_left\", \"40%,30%\", or [x, y]). " +
        "Each move is {to: a named point} or {dir: right|down_right|down|down_left|left|up_left|up|up_right or degrees (0 right, 90 down), len} or {turn: degrees from the way the pen was going (+ clockwise), len}; " +
        "len is px, \"0.3h\" (heads, from drawing_construct) or \"5%\" of the canvas width; bend bows the move into an arc (0.2 = bulge a fifth of its length to the right of the way it goes, -0.2 to the left); pressure 0-1 at its end. " +
        "Example, a cheek to the chin: {\"from\": \"ear_left\", \"moves\": [{\"dir\": \"down\", \"len\": \"0.25h\", \"bend\": -0.1}, {\"to\": \"chin\", \"bend\": -0.15, \"pressure\": 0.6}]}.")
}

/** The pen line of [p]'s 'pen' argument (see [penPath]). */
private fun Args.pen(p: DrawingProject): List<Float> {
    val o = Args(obj("pen"))
    val start = o.penPoint("from", p)
    val moves = o.array("moves").also { if (it.isEmpty() || it.size > 200) fail("'pen.moves' takes 1 to 200 moves.") }.mapIndexed { i, el ->
        val m = Args(el as? JsonObject ?: fail("pen.moves[$i] must be an object."))
        val k = "pen.moves[$i]"
        val to = if (m.has("to")) m.penPoint("to", p) else null
        val dir = m.opt("dir") { d -> (raw(d) as? JsonPrimitive)?.let { j -> j.floatOrNull ?: PEN_DIRECTIONS[j.content] } ?: fail("$k.dir must be ${PEN_DIRECTIONS.keys.joinToString()} or degrees.") }
        val turn = m.opt("turn") { float(it, -360f, 360f) }
        if ((to != null) == (dir != null || turn != null)) fail("$k: give 'to', or 'dir' / 'turn' with 'len'.")
        val len = if (to == null) m.opt("len") { p.length(raw(it), "$k.len") } ?: fail("$k needs 'len'.") else 0f
        PenMove(to, dir, turn, len, m.opt("bend") { float(it, -2f, 2f) } ?: 0f, m.opt("pressure") { float(it, 0.05f, 1f) })
    }
    return penPath(start, moves, pressure = o.opt("pressure") { float(it, 0.05f, 1f) } ?: 1f).also { if (it.size / 3 > Limits.MAX_POINTS) fail("The pen line is too long; split it into several strokes.") }
}

private fun Args.penPoint(k: String, p: DrawingProject): Pair<Float, Float> = when (val v = raw(k)) {
    is JsonPrimitive -> if (v.isString) p.point(v.content, "pen.$k") else fail("pen.$k must be a point name or [x, y].")
    is JsonArray -> v.map { (it as? JsonPrimitive)?.floatOrNull }.takeIf { it.size == 2 && it.all { f -> f != null && f.isFinite() } }?.let { it[0]!! to it[1]!! } ?: fail("pen.$k must be [x, y].")
    else -> fail("pen.$k must be a point name or [x, y].")
}

/** A length: px, "0.3h" in heads (the drawing's construction) or "5%" of the canvas width. */
private fun DrawingProject.length(v: JsonElement?, what: String): Float {
    val prim = v as? JsonPrimitive ?: fail("$what must be a number or text like \"0.3h\" or \"5%\".")
    prim.floatOrNull?.let { return it.also { if (!it.isFinite() || abs(it) > Limits.MAX_COORD) fail("$what is out of range.") } }
    val t = prim.content.trim()
    t.removeSuffix("%").takeIf { it != t }?.toFloatOrNull()?.let { return it / 100 * width }
    t.removeSuffix("h").takeIf { it != t }?.toFloatOrNull()?.let { n ->
        val head = (heads[""] ?: heads.values.firstOrNull())?.let { it[2] * 2.42f } ?: fail("$what: heads need a construction; call drawing_construct, or give px.")
        return n * head
    }
    fail("$what must be a number or text like \"0.3h\" or \"5%\".")
}

/** A named point on this drawing (see [namedPoint]), or a failure that lists the names there are. */
private fun DrawingProject.point(name: String, what: String): Pair<Float, Float> =
    namedPoint(name.take(120), width, height, landmarks) { pre -> heads[pre]?.let { it[2] * HEAD_RADII } } ?: fail("$what: no point '$name'. Use \"x%,y%\", a canvas anchor (${canvasAnchors(1, 1).keys.joinToString()})" +
        (if (landmarks.isEmpty()) ", or make landmarks with drawing_construct." else ", or a landmark: ${landmarks.keys.take(60).joinToString()}."))

/** An optional named point argument [k] on [p]. */
private fun Args.at(k: String, p: DrawingProject): Pair<Float, Float>? = opt(k) { p.point(str(it, 120), "'$it'") }

internal fun textHeight(text: String, fontSize: Float, lineSpacing: Float = 1f) = max(1, text.lines().size) * fontSize * 1.3f * lineSpacing

/** Built-in typefaces; an imported font (fontAsset) replaces them. */
/** Fonts shipped with the app: files at app assets fonts/<id>.ttf, licences in docs/assets.md. Comic lettering first, then display, then Korean. */
val BUNDLED_FONTS = listOf("bangers", "comic-neue", "patrick-hand", "permanent-marker", "luckiest-guy", "gochi-hand", "caveat", "bubblegum",
    "architects-daughter", "bebas-neue", "anton", "oswald", "montserrat", "poppins", "playfair", "lobster", "pacifico", "dancing-script",
    "righteous", "bungee", "abril-fatface", "creepster", "press-start", "special-elite", "lora", "archivo-black", "fredoka", "do-hyeon", "black-han-sans", "jua", "nanum-pen")
val FONTS = listOf("sans", "serif", "mono", "condensed", "light", "medium", "black", "cursive", "casual", "smallcaps") + BUNDLED_FONTS

/** A font id as people read it: "bebas-neue" → "Bebas Neue". */
fun fontName(id: String) = id.split('-').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
private val TEXT_KEYS = listOf("text", "fontSize", "color", "bold", "align", "font", "lineSpacing", "shadow", "italic", "underline", "caps", "letterSpacing",
    "outlineColor", "outlineWidth", "background", "removeBackground", "backgroundRadius", "fontAsset", "removeFontAsset",
    "arc", "textGradient", "textGradientAngle", "removeTextGradient", "reveal", "revealMs")
private val textStyle = arrayOf(
    "font" to sEnum("Typeface.", *FONTS.toTypedArray()),
    "lineSpacing" to sNum("Line height multiplier, default 1.", 0.5, 3),
    "shadow" to sBool("Soft drop shadow for legibility on photos."),
    "italic" to sBool("Italic (slanted when the font has no italic)."), "underline" to sBool("Underline."),
    "caps" to sBool("Show in capitals; the text is kept as typed."),
    "letterSpacing" to sNum("Extra space between letters in ems, e.g. 0.1; negative tightens.", -0.5, 2),
    "outlineColor" to sColor("Letter outline color."), "outlineWidth" to sNum("Letter outline width in px, 0 = none.", 0, 200),
    "background" to sColor("A box behind the text in this color."), "removeBackground" to sBool("Remove the box behind the text."),
    "backgroundRadius" to sNum("Rounded corners of the box behind the text, px.", 0, 1000),
    "fontAsset" to sStr("An imported font: its asset id (assets_search with type font). Replaces 'font'."), "removeFontAsset" to sBool("Go back to the built-in 'font'."),
    "arc" to sNum("Curved text: bend it along an arc of this many degrees (shown as one line); negative bends down; 0 = straight.", -360, 360),
    "textGradient" to sColor("Gradient letters: fade from 'color' to this colour."), "removeTextGradient" to sBool("Plain-coloured letters again."),
    "textGradientAngle" to sNum("Gradient direction in degrees, 0 = left to right.", -360, 360),
    "reveal" to sEnum("Video: how the text appears when its overlay starts: typewriter (letter by letter), words (word by word) or none.", *REVEALS.toTypedArray()),
    "revealMs" to sInt("How long the reveal takes, default 1000.", 100, 60000),
)
private val gradientProps = arrayOf(
    "gradient" to sColor("Turns the fill into a linear gradient from 'fill' to this color."),
    "gradientAngle" to sNum("Gradient direction in degrees: 0 = left to right, 90 = top to bottom.", -360, 360),
)
private val cropProp = "crop" to buildJsonObject {
    put("type", "array"); put("description", "[left, top, right, bottom]: fraction of the image cut from each side, 0 to 0.9. [0,0,0,0] removes the crop.")
    putJsonObject("items") { put("type", "number"); put("minimum", 0); put("maximum", 0.9) }
    put("minItems", 4); put("maxItems", 4)
}

private fun Args.crop(): List<Float>? {
    val c = array("crop").map { it.jsonPrimitive.floatOrNull ?: fail("'crop' must hold 4 numbers.") }
    if (c.size != 4 || c.any { !it.isFinite() || it < 0f || it > 0.9f }) fail("'crop' must be 4 numbers from 0 to 0.9.")
    if (c[0] + c[2] > 0.9001f || c[1] + c[3] > 0.9001f) fail("'crop' would leave less than 10% of the image.")
    return c.takeIf { it.any { v -> v > 0f } }
}

/** Moves and scales every stroke and the image of a drawing layer: p' = pivot + (p - pivot) * scale + (dx, dy). */
/** Mirror ([flipX] left-right, [flipY] top-bottom), scale, then turn [rotation]° clockwise around ([px], [py]), then move. */
private class Affine(val dx: Float, val dy: Float, val scale: Float, val rotation: Float, val flipX: Boolean, val flipY: Boolean, val px: Float, val py: Float) {
    private val cos = kotlin.math.cos(Math.toRadians(rotation.toDouble())).toFloat()
    private val sin = kotlin.math.sin(Math.toRadians(rotation.toDouble())).toFloat()
    fun map(x: Float, y: Float): Pair<Float, Float> {
        val u = (x - px) * scale * (if (flipX) -1 else 1)
        val v = (y - py) * scale * (if (flipY) -1 else 1)
        return px + u * cos - v * sin + dx to py + u * sin + v * cos + dy
    }
    fun stroke(s: Stroke) = s.copy(
        size = (s.size * scale).coerceIn(0.5f, 1000f),
        points = s.points.chunked(3).flatMap { (x, y, p) -> map(x, y).let { (a, b) -> listOf(a, b, p) } },
        nodes = s.nodes?.chunked(NODE)?.flatMap { n -> listOf(0, 2, 4).flatMap { k -> map(n[k], n[k + 1]).toList() }.let { m -> listOf(m[0], m[1], m[2], m[3], m[4], m[5], n[6]) } },
    )
    /** Balloons move and grow with the art but stay upright and readable: no turn, no mirrored letters. */
    fun balloon(o: Balloon): Balloon {
        val (x, y) = map(o.x, o.y)
        val tail = if (o.tailX != null && o.tailY != null) map(o.tailX, o.tailY) else null
        return o.copy(x = x, y = y, width = o.width * scale, height = o.height * scale, fontSize = (o.fontSize * scale).coerceIn(6f, 400f),
            strokeWidth = (o.strokeWidth * scale).coerceIn(0f, 40f), tailX = tail?.first, tailY = tail?.second)
    }
    fun image(im: PlacedImage): PlacedImage {
        val (cx, cy) = map(im.x + im.width / 2, im.y + im.height / 2)
        val (w, h) = im.width * scale to im.height * scale
        // a mirror reverses the turn already on the image; top-bottom = left-right plus a half turn
        val turned = if (flipX != flipY) -im.rotation else im.rotation
        return im.copy(x = cx - w / 2, y = cy - h / 2, width = w, height = h, flip = im.flip != (flipX != flipY),
            rotation = ((turned + rotation + if (flipY) 180f else 0f) % 360f + 360f) % 360f)
    }
}

private fun DrawingLayer.transformed(t: Affine) = copy(strokes = strokes.map(t::stroke), image = image?.let(t::image), balloons = balloons.map(t::balloon), panels = panels.map { pn -> pn.copy(points = pn.points.chunked(2).flatMap { (x, y) -> t.map(x, y).toList() }, border = pn.border * t.scale) }, mask = mask?.let { m -> m.copy(strokes = m.strokes.map(t::stroke)) })

private val transformProps = arrayOf(
    "dx" to coord("Move right by this many px."), "dy" to coord("Move down by this many px."),
    "scale" to sNum("Size factor, e.g. 0.5 or 2. Default 1.", 0.05, 20), "rotation" to sNum("Turn clockwise by this many degrees.", -360, 360),
    "flipX" to sBool("Mirror left-right."), "flipY" to sBool("Mirror top-bottom."),
    "pivotX" to coord("Origin x for scale, turn and mirror."), "pivotY" to coord("Origin y for scale, turn and mirror."),
)

/** The transform asked for in this call, around the centre of [b] unless pivotX/pivotY are given. */
private fun Args.affine(b: FloatArray): Affine {
    val m = Limits.MAX_COORD
    return Affine(opt("dx") { float(it, -m, m) } ?: 0f, opt("dy") { float(it, -m, m) } ?: 0f, opt("scale") { float(it, 0.05f, 20f) } ?: 1f,
        opt("rotation") { float(it, -360f, 360f) } ?: 0f, opt("flipX") { bool(it) } ?: false, opt("flipY") { bool(it) } ?: false,
        opt("pivotX") { float(it, -m, m) } ?: (b[0] + b[2]) / 2, opt("pivotY") { float(it, -m, m) } ?: (b[1] + b[3]) / 2)
}

/** [members] moved, scaled, turned or mirrored as one, around the box of all their content (transformProps in [a]). */
private fun DrawingProject.transformedTogether(members: List<DrawingLayer>, a: Args, empty: () -> String): DrawingProject {
    val all = members.mapNotNull { it.bounds() }.ifEmpty { fail(empty()) }
    val t = a.affine(floatArrayOf(all.minOf { it[0] }, all.minOf { it[1] }, all.maxOf { it[2] }, all.maxOf { it[3] }))
    val moved = members.associate { it.id to it.transformed(t).also { n -> n.checkInRange() } }
    return copy(layers = layers.map { moved[it.id] ?: it })
}

private fun DrawingLayer.checkInRange() { if (strokes.any { s -> s.points.any { kotlin.math.abs(it) > Limits.MAX_COORD } }) fail("The result would be out of range.") }

/**
 * drawing_selection on a pixel selection [sel] of layer [l]: fill it, delete what is in it, or lift what is in it onto a new
 * picture layer (copy keeps the original; new_layer and move cut it; move and copy then apply the transform to the new layer).
 */
private fun Muse.Ctx.pixelSelection(a: Args, p: DrawingProject, l: DrawingLayer, sel: String): JsonObject {
    val action = a.opt("action") { choice(it, listOf("move", "delete", "new_layer", "copy", "fill")) } ?: "move"
    fun area(erase: Boolean) = Stroke(muse.newId(), listOf(0f, 0f, 1f), a.opt("color") { color(it) } ?: "#FF000000", 1f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f,
        erase = erase, brush = "selection", at = muse.clock(), within = sel).on(l)
    fun room() { if (l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.") }
    if ((action == "fill" || action == "delete") && a.onMask(l)) {
        // on the mask: fill hides the selected part, delete shows it again
        val s = area(action == "delete")
        muse.commit(this, "drawing_selection", p, p.withLayer(l.maskedWith(listOf(s))))
        return buildJsonObject { put("strokeId", s.id); put("target", "mask") }
    }
    if (action == "fill" || action == "delete") {
        l.notVector(if (action == "fill") "a selection fill" else "erasing a pixel selection (use the lasso or the vector eraser)")
        room()
        val s = area(action == "delete")
        muse.commit(this, "drawing_selection", p, p.withLayer(l.copy(strokes = l.strokes + s)))
        return buildJsonObject { put("strokeId", s.id) }
    }
    checkLayerRoom(p.layers.size)
    if (action != "copy") { l.notVector("cutting a pixel selection (copy it instead)"); room() }
    val pix = muse.platform.pixels(p, l.id, p.maskSize())
    val (w, h) = pix.width to pix.height
    val mask = maskPixels(sel, w, h)
    val cut = IntArray(w * h) { i -> val c = pix.px[i]; ((((c ushr 24) * mask[i] + 127) / 255) shl 24) or (c and 0xFFFFFF) }
    val b = maskBounds(IntArray(cut.size) { cut[it] ushr 24 }, w, 0) ?: fail("Nothing on this layer is inside the selection.")
    val (bw, bh) = b[2] - b[0] to b[3] - b[1]
    val piece = Platform.Pixels(IntArray(bw * bh) { k -> cut[(b[1] + k / bw) * w + b[0] + k % bw] }, bw, bh)
    val asset = muse.assets.add(muse.newId(), "${l.name} selection".take(100), muse.platform.png(piece), "image/png", bw, bh, p.id, muse.clock(), hidden = true)
    val k = p.width.toFloat() / w
    var img = PlacedImage(asset.id, b[0] * k, b[1] * k, bw * k, bh * k)
    if (action != "new_layer") img = a.affine(floatArrayOf(img.x, img.y, img.x + img.width, img.y + img.height)).image(img)
    val n = DrawingLayer(muse.newId(), "${l.name} ${if (action == "copy") "copy" else "selection"}".take(100), folder = l.folder, image = img)
    val i = p.layers.indexOf(l)
    val rest = if (action == "copy") l else l.copy(strokes = l.strokes + area(true))
    muse.commit(this, "drawing_selection", p, p.copy(layers = p.layers.take(i) + rest + n + p.layers.drop(i + 1)))
    return buildJsonObject { put("layerId", n.id) }
}

// ---------------------------------------------------------------- the catalog

internal fun Muse.buildTools(): List<Tool> = listOf(

    // ------------------------------------------------ discovery
    Tool("app_get_capabilities", "List every Muse tool with its JSON schema, plus limits and presets. The MCP bridge calls this to build its tool list.", true,
        objectSchema()) {
        buildJsonObject {
            put("app", "muse"); put("version", APP_VERSION); put("formatVersion", FORMAT_VERSION)
            putJsonObject("limits") {
                put("canvas", "${Limits.MIN_CANVAS}..${Limits.MAX_CANVAS} px"); put("layersPerProject", Limits.MAX_LAYERS)
                put("pointsPerStroke", Limits.MAX_POINTS); put("previewMaxSize", Limits.MAX_PREVIEW)
            }
            putJsonObject("presets") { PRESETS.forEach { (k, v) -> put(k, "${v.first}x${v.second}") } }
            putJsonArray("tools") {
                muse.tools.forEach { t ->
                    addJsonObject { put("name", t.name); put("description", t.description); put("readOnly", t.readOnly); put("inputSchema", t.inputSchema) }
                }
            }
        }
    },
    Tool("projects_list", "List all projects (drawing and design), newest last.", true, objectSchema()) {
        buildJsonArray { muse.projectList().forEach { add(summary(it)) } }
    },
    Tool("projects_get_state", "Read a project: size, background and every layer (bottom to top) with its properties. Drawing strokes are counted, not listed, unless includeStrokes is true.", true,
        objectSchema(projectId, "includeStrokes" to sBool("Include every stroke's points (can be large). Default false."), required = listOf("projectId"))) { a ->
        when (val p = anyProject(a)) {
            is DrawingProject -> drawingState(p, a.opt("includeStrokes") { bool(it) } ?: false)
            is DesignProject -> encode(p)
            is VideoProject -> buildJsonObject {
                encode(p).jsonObject.forEach { (k, v) -> put(k, v) }
                put("durationMs", p.durationMs)
                putJsonArray("clipStartsMs") { p.clipStarts().forEach { add(it) } }
                put("note", "clips play in order; layers are overlays shown during timing[layerId]; audio clips start at startMs.")
            }
        }
    },
    Tool("projects_render_preview", "Render a project to a PNG image so you can check your work visually. For a video, renders the frame at timeMs.", true,
        objectSchema(projectId, "maxSize" to sInt("Longest side in px, default 1024.", 64, Limits.MAX_PREVIEW),
            "timeMs" to sInt("Video only: the moment to show, default 0.", 0, Limits.MAX_VIDEO_MS.toInt()),
            "region" to buildJsonObject { put("type", "array"); put("description", "Zoom in: only this box of the canvas, [x, y, width, height] in canvas px, drawn up to maxSize (check eyes, hands, line quality)."); putJsonObject("items") { put("type", "number") } },
            "grid" to sNum("Draw a labelled coordinate grid every this many canvas px over the image, to read positions off it (e.g. 100).", 8, 10_000),
            required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val t = a.opt("timeMs") { ms(it) } ?: 0L
        if (a.has("timeMs") && p !is VideoProject) fail("'timeMs' only applies to video projects.")
        val size = a.opt("maxSize") { int(it, 64, Limits.MAX_PREVIEW) } ?: 1024
        if (a.has("region") || a.has("grid")) {
            val r = a.opt("region") { k -> array(k).map { (it as? JsonPrimitive)?.floatOrNull ?: fail("'region' must be 4 numbers.") }.also { if (it.size != 4) fail("'region' must be [x, y, width, height].") } }
                ?.let { (x, y, w, h) -> listOf(x.coerceIn(0f, p.width.toFloat()), y.coerceIn(0f, p.height.toFloat())).let { (cx, cy) -> listOf(cx, cy, minOf(w, p.width - cx), minOf(h, p.height - cy)) } }
                ?: listOf(0f, 0f, p.width.toFloat(), p.height.toFloat())
            if (r[2] < 1f || r[3] < 1f) fail("'region' must lie on the canvas and be at least 1 px.")
            // render the whole canvas big enough that the box comes out at maxSize (or the canvas's own size), then cut it out
            // shortcut: the whole canvas is rendered (capped at 4096 px), so a tiny box on a huge canvas is not sharper than 1:1; render the box alone if that matters
            val full = minOf(4096f, size * maxOf(p.width, p.height) / maxOf(r[2], r[3]), maxOf(p.width, p.height).toFloat()).roundToInt().coerceAtLeast(64)
            val pix = if (p is DrawingProject) muse.platform.pixels(p, null, full).let { px ->
                // pixels() is the paint on transparency: put it on the background as the picture shows it
                val bg = colorToArgb(p.background)
                Platform.Pixels(IntArray(px.px.size) { i -> over(px.px[i], bg) }, px.width, px.height)
            } else muse.platform.decode(muse.platform.render(p, full, timeMs = t).bytes)
            val k = pix.width.toFloat() / p.width
            val (l, tp) = (r[0] * k).toInt().coerceIn(0, pix.width - 1) to (r[1] * k).toInt().coerceIn(0, pix.height - 1)
            val (rw, rh) = (r[2] * k).roundToInt().coerceIn(1, pix.width - l) to (r[3] * k).roundToInt().coerceIn(1, pix.height - tp)
            val out = crop(pix.px, pix.width, l, tp, rw, rh)
            a.opt("grid") { float(it, 8f, 10_000f) }?.let { drawGrid(out, rw, rh, l / k, tp / k, k, it) }
            return@Tool buildJsonObject {
                put("mimeType", "image/png"); put("width", rw); put("height", rh)
                putJsonArray("region") { add(l / k); add(tp / k); add(rw / k); add(rh / k) }
                put("scale", k); put("note", "canvas x = region[0] + image x / scale; canvas y = region[1] + image y / scale.")
                put("imageBase64", Base64.getEncoder().encodeToString(muse.platform.png(Platform.Pixels(out, rw, rh))))
            }
        }
        val png = muse.platform.render(p, size, timeMs = t)
        buildJsonObject {
            put("mimeType", "image/png"); put("width", png.width); put("height", png.height)
            put("imageBase64", Base64.getEncoder().encodeToString(png.bytes))
        }
    },
    Tool("projects_get_operation_log", "Recent edits by the user and agents, oldest first, including failed calls.", true,
        objectSchema("limit" to sInt("How many entries, default 30.", 1, Muse.MAX_LOG))) { a ->
        val n = a.opt("limit") { int(it, 1, Muse.MAX_LOG) } ?: 30
        museJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(LogEntry.serializer()), muse.operationLog().takeLast(n))
    },

    // ------------------------------------------------ project management
    Tool("projects_rename", "Rename a project.", false, objectSchema(projectId, "name" to sStr("New name."), required = listOf("projectId", "name"))) { a ->
        val p = anyProject(a)
        val name = a.name()
        val after = when (p) { is DrawingProject -> p.copy(name = name); is DesignProject -> p.copy(name = name); is VideoProject -> p.copy(name = name) }
        muse.commit(this, "projects_rename", p, after)
        summary(after)
    },
    Tool("projects_duplicate", "Copy a project into a new one.", false, objectSchema(projectId, "name" to sStr("Name of the copy, default '<name> copy'."), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val name = a.opt("name") { name(it) } ?: "${p.name} copy".take(100)
        val id = muse.newId()
        val copy = when (p) { is DrawingProject -> p.copy(id = id, name = name); is DesignProject -> p.copy(id = id, name = name); is VideoProject -> p.copy(id = id, name = name) }
        muse.commit(this, "projects_duplicate", null, copy)
        summary(copy)
    },
    Tool("projects_undo", "Undo the newest change to a project, whoever made it. Also restores a project deleted in this session.", false, objectSchema(projectId, required = listOf("projectId"))) { a ->
        muse.undo(this, a.str("projectId")); buildJsonObject { put("undone", true) }
    },
    Tool("projects_redo", "Redo the newest undone change to a project.", false, objectSchema(projectId, required = listOf("projectId"))) { a ->
        muse.redo(this, a.str("projectId")); buildJsonObject { put("redone", true) }
    },
    Tool("projects_begin_agent_transaction", "Group your next changes so the user can undo the whole task in one step. Call before a multi-step task (e.g. building a poster); end it with projects_end_agent_transaction.", false,
        objectSchema("label" to sStr("Short description the user will see, e.g. 'Night show poster'."), required = listOf("label"))) { a ->
        muse.beginTransaction(actor, a.name("label")); buildJsonObject { put("open", true) }
    },
    Tool("projects_end_agent_transaction", "Close the transaction opened with projects_begin_agent_transaction.", false, objectSchema()) {
        if (!muse.endTransaction(actor)) fail("No transaction is open.")
        buildJsonObject { put("open", false) }
    },
    Tool("projects_undo_last_agent_transaction", "Undo the newest AI agent change: its whole transaction if it was made inside one, otherwise that one tool call. Refused if the user edited a touched project afterwards.", false,
        objectSchema()) {
        val undone = muse.undoAgent(this)
        buildJsonObject { put("undone", undone) }
    },
    Tool("projects_delete", "Delete a project. Only the user can do this, from the app; agents are refused.", false, objectSchema(projectId, required = listOf("projectId"))) { a ->
        if (actor.isAgent) fail("Agents cannot delete projects. Ask the user to delete it in Muse.")
        val p = anyProject(a)
        muse.commit(this, "projects_delete", p, null)
        buildJsonObject { put("deleted", p.id) }
    },
    Tool("projects_export", "Export into the phone's Pictures/Muse (images) or Movies/Muse (video) folder. png/jpeg export a still (a video's first frame); mp4 encodes a video project in the background: poll projects_get_export_status. For a drawing, layerId exports one layer on transparency.", false,
        objectSchema(projectId, "format" to sEnum("png (default, keeps transparency), jpeg, psd (a drawing as a layered Photoshop file: names, opacity, blend modes, hidden layers), or mp4 (a video project, or a drawing's time-lapse).", "png", "jpeg", "psd", "mp4"),
            "dpi" to sInt("png / jpeg / psd: the print resolution written into the file. Default 300 for a canvas made from a print preset, else none (screens ignore it).", 72, 1200),
            "maxSize" to sInt("Images: longest side in px, default the canvas size.", 16, Limits.MAX_EXPORT),
            "layerId" to sStr("Drawing only: export just this layer."),
            "timeMs" to sInt("Video still: which moment, default 0.", 0, Limits.MAX_VIDEO_MS.toInt()),
            "resolution" to sEnum("mp4: the video's shorter side: 720, 1080 or 2160 (4K). Default the project's own size.", "720", "1080", "2160"),
            "quality" to sEnum("mp4: standard (smaller file) or high (more detail, about twice the bitrate). Default standard.", "standard", "high"),
            "sliceHeight" to sInt("Drawing only (webtoon): cut the picture top to bottom into parts this many px tall, saved as <name>-01, -02, … Webtoon platforms take 1280; png or jpeg.", 100, Limits.MAX_CANVAS), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val format = a.opt("format") { choice(it, listOf("png", "jpeg", "psd", "pdf", "srt", "mp4")) } ?: "png"
        val dpi = a.opt("dpi") { int(it, 72, 1200) } ?: printDpi(p.width, p.height)
        if (format == "mp4" && a.has("dpi")) fail("'dpi' applies to pictures, not mp4.")
        val t = a.opt("timeMs") { ms(it) } ?: 0L
        if (a.has("timeMs") && (p !is VideoProject || format == "mp4")) fail("'timeMs' only applies to a still (png/jpeg) of a video project.")
        val base = p.name.replace(Regex("[^A-Za-z0-9 _-]"), "_")
        if (format == "mp4") {
            when (p) {
                is VideoProject -> if (p.clips.isEmpty()) fail("The video has no clips yet.")
                is DrawingProject -> if (p.layers.all { it.strokes.isEmpty() }) fail("The drawing has no strokes to replay yet.")
                else -> fail("mp4 export needs a video project, or a drawing (its time-lapse).")
            }
            if (a.has("layerId") || a.has("maxSize")) fail("mp4 export takes no 'layerId' or 'maxSize'; use 'resolution'.")
            val res = a.opt("resolution") { choice(it, listOf("720", "1080", "2160")).toInt() }
            // exports queue up and run one at a time
            muse.platform.startVideoExport(p, if (p is DrawingProject) "$base-timelapse.mp4" else "$base.mp4", res, a.opt("quality") { choice(it, listOf("standard", "high")) } ?: "standard")
            return@Tool buildJsonObject {
                put("started", true); put("durationMs", (p as? VideoProject)?.durationMs ?: timelapseMs(p as DrawingProject))
                put("note", "Queued behind any running export. Poll projects_get_export_status until state is done, failed or cancelled.")
            }
        }
        if (a.has("resolution") || a.has("quality")) fail("'resolution' and 'quality' are for mp4 export.")
        if (format == "srt") {
            val v = p as? VideoProject ?: fail("Only a video has captions to save as .srt.")
            if (v.captions.isEmpty()) fail("The video has no captions yet; add them with studio_set_captions.")
            val where = muse.platform.export("$base.srt", Platform.Image(toSrt(v.captions).toByteArray(), 0, 0, "application/x-subrip"))
            return@Tool buildJsonObject { put("savedTo", where); put("captions", v.captions.size) }
        }
        if (format == "pdf") {
            if (p is VideoProject) fail("PDF is for pictures: designs and drawings.")
            if (a.has("layerId") || a.has("maxSize") || a.has("sliceHeight")) fail("A PDF is the whole page at its full size; leave out 'layerId', 'maxSize' and 'sliceHeight'.")
            val d = dpi ?: 300
            val where = muse.platform.export("$base.pdf", Platform.Image(muse.platform.pdf(p, d), p.width, p.height, "application/pdf"))
            return@Tool buildJsonObject { put("savedTo", where); put("dpi", d); put("widthMm", Math.round(p.width * 25.4 / d)); put("heightMm", Math.round(p.height * 25.4 / d)) }
        }
        if (format == "psd") {
            val d = p as? DrawingProject ?: fail("PSD export is for drawings; export a design as png or jpeg.")
            if (a.has("layerId") || a.has("maxSize") || a.has("sliceHeight")) fail("A PSD keeps every layer at the canvas size; leave out 'layerId', 'maxSize' and 'sliceHeight'.")
            val size = max(d.width, d.height)
            val e = d.effective()
            val bg = colorToArgb(d.background).takeIf { it ushr 24 != 0 }
            val layers = listOfNotNull(bg?.let { c -> PsdLayer("Background", 1f, "normal", true) { IntArray(d.width * d.height) { c } } }) +
                e.layers.map { l -> PsdLayer(l.name, l.opacity, l.blend, l.visible) { muse.platform.pixels(d, l.id, size).px } }
            val flat = muse.platform.decode(muse.platform.render(d, size, null, "png").bytes)
            val bytes = psd(flat.width, flat.height, layers, flat.px, dpi ?: 72)
            val where = muse.platform.export("$base.psd", Platform.Image(bytes, flat.width, flat.height, "image/vnd.adobe.photoshop"))
            return@Tool buildJsonObject { put("savedTo", where); put("width", flat.width); put("height", flat.height); put("layers", layers.size) }
        }
        val lid = a.opt("layerId") { str(it) }?.also { (p as? DrawingProject ?: fail("'layerId' only applies to drawings.")).layer(it) }
        a.opt("sliceHeight") { int(it, 100, Limits.MAX_CANVAS) }?.let { sh ->
            val d = p as? DrawingProject ?: fail("'sliceHeight' only applies to drawings.")
            if (a.has("maxSize")) fail("A sliced export keeps the canvas size; leave out 'maxSize'.")
            if (format != "png" && format != "jpeg") fail("Webtoon parts are saved as PNG or JPEG.")
            val px = muse.platform.pixels(d, lid, max(d.width, d.height))
            val parts = (0 until px.height step sh).mapIndexed { i, top ->
                val h = min(sh, px.height - top)
                val part = Platform.Pixels(px.px.copyOfRange(top * px.width, (top + h) * px.width), px.width, h)
                val bytes = if (format == "jpeg") muse.platform.jpeg(part) else muse.platform.png(part)
                muse.platform.export("$base-%02d.${if (format == "jpeg") "jpg" else "png"}".format(i + 1), Platform.Image(dpi?.let { withDpi(bytes, it) } ?: bytes, px.width, h, if (format == "jpeg") "image/jpeg" else "image/png"))
            }
            return@Tool buildJsonObject { put("parts", parts.size); putJsonArray("savedTo") { parts.forEach { add(it) } }; put("width", px.width) }
        }
        if (lid != null && format == "jpeg") fail("A single layer is exported as PNG to keep its transparency.")
        val img = muse.platform.render(p, a.opt("maxSize") { int(it, 16, Limits.MAX_EXPORT) } ?: max(p.width, p.height), lid, format, t)
            .let { i -> dpi?.let { Platform.Image(withDpi(i.bytes, it), i.width, i.height, i.mimeType) } ?: i }
        val where = muse.platform.export(base + (lid?.let { "-layer" } ?: "") + (if (p is VideoProject) "-${t}ms" else "") + if (format == "jpeg") ".jpg" else ".png", img)
        buildJsonObject { put("savedTo", where); put("width", img.width); put("height", img.height) }
    },
    Tool("projects_get_export_status", "Progress of the running video export, else the last one (state queued, running, done, failed, cancelled or interrupted).", true, objectSchema()) {
        museJson.encodeToJsonElement(ExportStatus.serializer(), muse.platform.videoExportStatus())
    },

    // ------------------------------------------------ assets
    Tool("assets_search", "Find assets (imported images, published artwork, and the app's sticker, comic and background packs) by name and type. Pack files appear once the app has opened them (the AI server opens them when it starts).", true,
        objectSchema("query" to sStr("Text to match in the name; empty lists all."), "type" to sEnum("Asset type.", "image", "video", "audio", "font"),
            "pack" to sEnum("Only this pack: stickers (emoji), comic (speed lines, bursts, screentones, panel frames), backgrounds (paper, marble, wood...), doodles (hand-drawn people), or mine (the user's own files).", "stickers", "comic", "backgrounds", "doodles", "mine"))) { a ->
        val q = a.opt("query") { str(it) }?.lowercase().orEmpty()
        val type = a.opt("type") { choice(it, listOf("image", "video", "audio", "font")) }
        val pack = a.opt("pack") { choice(it, listOf("stickers", "comic", "backgrounds", "doodles", "mine")) }
        buildJsonArray {
            muse.assets.list().filter { q in it.name.lowercase() && (type == null || it.type == type) && (pack == null || it.pack == pack.takeIf { p -> p != "mine" }) }
                .forEach { add(museJson.encodeToJsonElement(Asset.serializer(), it)) }
        }
    },
    Tool("assets_get_metadata", "Read one asset's metadata: name, type, size in px, source project.", true,
        objectSchema("assetId" to sStr("Asset id."), required = listOf("assetId"))) { a ->
        museJson.encodeToJsonElement(Asset.serializer(), muse.assets.get(a.str("assetId")) ?: fail("No asset '${a.str("assetId")}'."))
    },

    // ------------------------------------------------ Drawing Studio
    Tool("drawing_create_document", "Create a drawing project with one empty layer.", false,
        objectSchema("name" to sStr("Project name."), *presetOrSize, required = listOf("name"))) { a ->
        val (w, h) = a.canvasSize()
        val p = DrawingProject(muse.newId(), a.name(), w, h, a.opt("background") { color(it) } ?: "#FFFFFFFF",
            listOf(DrawingLayer(muse.newId(), "Layer 1")))
        muse.commit(this, "drawing_create_document", null, p)
        buildJsonObject { put("projectId", p.id); put("layerId", p.layers[0].id); put("width", w); put("height", h) }
    },
    Tool("drawing_add_layer", "Add an empty layer on top of a drawing.", false,
        objectSchema(projectId, "name" to sStr("Layer name."), "folderId" to sStr("Put it at the top of this folder."),
            "vector" to sBool("A vector layer: its lines stay editable paths (recolour, resize, change line type, move points, erase parts)."), required = listOf("projectId"))) { a ->
        val p = drawing(a)
        checkLayerRoom(p.layers.size)
        val f = a.opt("folderId") { p.folder(str(it)) }
        val vector = a.opt("vector") { bool(it) } ?: false
        val l = DrawingLayer(muse.newId(), a.opt("name") { name(it) } ?: if (vector) "Vector ${p.layers.size + 1}" else "Layer ${p.layers.size + 1}", folder = f?.id, vector = vector)
        muse.commit(this, "drawing_add_layer", p, p.copy(layers = if (f == null) p.layers + l else p.copy(layers = p.layers + l).placed(listOf(l), f.id, p.layers.indexOfLast { it.folder == f.id } + 1)))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("drawing_update_layer", "Change a drawing layer's name, visibility, opacity, blend mode, clipping, filters (brightness, contrast, saturation, hue, blur), lock or alpha lock.", false,
        objectSchema(projectId, layerId, "name" to sStr("New name."), "visible" to sBool("Show or hide."), opacity,
            "blend" to sEnum("How the layer mixes with the layers under it.", *BLENDS.toTypedArray()),
            "clip" to sBool("Clipping mask: paint only where the nearest non-clipped layer below has paint."),
            *adjustProps, "blur" to sNum("Blur the layer by this radius in px, 0 = sharp.", 0, 200),
            "locked" to sBool("Lock: no painting, erasing, moving or deleting until unlocked."),
            "alphaLock" to sBool("Alpha lock: new paint only lands where the layer already has paint (recolour without going outside the lines)."),
            "inPanel" to sStr("Comics: show this layer's paint only inside this panel (id from drawing_panels); \"\" = everywhere again."),
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val inPanel = a.opt("inPanel") { str(it).ifEmpty { null }?.also { id -> p.panel(id) } }
        val n = l.copy(
            name = a.opt("name") { name(it) } ?: l.name,
            visible = a.opt("visible") { bool(it) } ?: l.visible,
            opacity = a.opt("opacity") { float(it, 0f, 1f) } ?: l.opacity,
            blend = a.opt("blend") { choice(it, BLENDS) } ?: l.blend,
            clip = a.opt("clip") { bool(it) } ?: l.clip,
            adjust = if (ADJUST_KEYS.any { a.has(it) }) a.adjust(l.adjust) else l.adjust,
            blur = a.opt("blur") { float(it, 0f, 200f) } ?: l.blur,
            locked = a.opt("locked") { bool(it) } ?: l.locked,
            alphaLock = a.opt("alphaLock") { bool(it) } ?: l.alphaLock,
            inPanel = if (a.has("inPanel")) inPanel else l.inPanel,
        )
        muse.commit(this, "drawing_update_layer", p, p.withLayer(n))
        buildJsonObject { put("layerId", n.id) }
    },
    Tool("drawing_reorder_layer", "Move a drawing layer in the stack. index 0 = bottom. Moved between two layers of a folder it joins that folder; moved away from its folder's layers it leaves it.", false,
        objectSchema(projectId, layerId, "index" to sInt("New position, 0 = bottom.", 0, Limits.MAX_LAYERS), required = listOf("projectId", "layerId", "index"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val moved = p.layers.moved(l, a.int("index", 0, Limits.MAX_LAYERS))
        val i = moved.indexOf(l)
        val (under, over) = moved.getOrNull(i - 1)?.folder to moved.getOrNull(i + 1)?.folder
        // a layer belongs to a folder only while it sits with the folder's other layers, so folders stay in one piece
        val f = when { under != null && under == over -> under; l.folder != null && (under == l.folder || over == l.folder) -> l.folder; else -> null }
        muse.commit(this, "drawing_reorder_layer", p, p.copy(layers = moved.map { if (it.id == l.id) it.copy(folder = f) else it }).tidy())
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("drawing_delete_layer", "Delete a drawing layer (undoable). A drawing keeps at least one layer.", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        if (p.layers.size == 1) fail("A drawing must keep at least one layer.")
        muse.commit(this, "drawing_delete_layer", p, p.copy(layers = p.layers - l).tidy())
        buildJsonObject { put("deleted", l.id) }
    },
    Tool("drawing_duplicate_layer", "Copy a drawing layer; the copy goes right above it.", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        checkLayerRoom(p.layers.size)
        val c = l.copy(id = muse.newId(), name = "${l.name} copy".take(100), strokes = l.strokes.map { it.copy(id = muse.newId()) }, balloons = l.balloons.map { it.copy(id = muse.newId()) }, panels = l.panels.map { it.copy(id = muse.newId()) })
        val i = p.layers.indexOf(l)
        muse.commit(this, "drawing_duplicate_layer", p, p.copy(layers = p.layers.take(i + 1) + c + p.layers.drop(i + 1)))
        buildJsonObject { put("layerId", c.id) }
    },
    Tool("drawing_merge_down", "Merge a drawing layer into the layer below it. The result is one flat picture layer (strokes can no longer be changed one by one).", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val top = p.editable(a.str("layerId"))
        val i = p.layers.indexOf(top)
        if (i == 0) fail("There is no layer below '${top.id}' to merge into.")
        val low = p.editable(p.layers[i - 1].id)
        val both = p.copy(background = "#00000000", layers = listOf(low.copy(visible = true, blend = "normal", clip = false), top.copy(visible = true)))
        val png = muse.platform.render(both, min(max(p.width, p.height), Limits.MAX_PICTURE))
        val asset = muse.assets.add(muse.newId(), "${p.name} – ${low.name} (merged)".take(100), png.bytes, "image/png", png.width, png.height, p.id, muse.clock(), hidden = true)
        val merged = low.copy(opacity = 1f, strokes = emptyList(), balloons = emptyList(), panels = emptyList(), vector = false, mask = null, adjust = null, blur = 0f, tone = null, image = PlacedImage(asset.id, 0f, 0f, p.width.toFloat(), p.height.toFloat()))
        muse.commit(this, "drawing_merge_down", p, p.copy(layers = p.layers.take(i - 1) + merged + p.layers.drop(i + 1)).tidy())
        buildJsonObject { put("layerId", merged.id) }
    },
    Tool("drawing_gradient", "Gradient tool: fade a colour to transparent across a whole drawing layer, from (x1, y1) to (x2, y2). Clip the layer to limit where it shows.", false,
        objectSchema(projectId, layerId, "x1" to coord("Start x (full colour)."), "y1" to coord("Start y."), "x2" to coord("End x (transparent)."), "y2" to coord("End y."),
            "color" to sColor("Colour, default black."), opacity, "shape" to sEnum("linear (default) or radial (start = centre, end = edge).", "linear", "radial"),
            withinProp, targetProp, required = listOf("projectId", "layerId", "x1", "y1", "x2", "y2"))) { a ->
        val p = drawing(a)
        val l0 = p.editable(a.str("layerId"))
        val mask = a.onMask(l0)
        val l = if (mask) l0 else l0.notVector("a gradient")
        if (!mask && l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        val m = Limits.MAX_COORD
        val pts = listOf(a.float("x1", -m, m), a.float("y1", -m, m), 1f, a.float("x2", -m, m), a.float("y2", -m, m), 1f)
        val shape = a.opt("shape") { choice(it, listOf("linear", "radial")) } ?: "linear"
        val s = Stroke(muse.newId(), pts, a.opt("color") { color(it) } ?: "#FF000000", 1f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f,
            brush = if (shape == "radial") "radial" else "gradient", at = muse.clock(), within = within(a, p)).on(l)
        muse.commit(this, "drawing_gradient", p, p.withLayer(if (mask) l.maskedWith(listOf(s)) else l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id) }
    },
    Tool("drawing_selection", "Act on a selection of a drawing layer. With lasso: the strokes inside it (cut at its edge) are moved/scaled/turned/mirrored, deleted, cut to a new layer, or copied to a new layer (e.g. draw one eye, copy it, then move and mirror the copy); a picture on the layer is not cut. With selection (a pixel selection from drawing_select, soft edges included): fill it with color, delete what is in it, or cut / copy it to a new picture layer (move = cut, then dx/dy/scale/rotation/flip on the new layer).", false,
        objectSchema(projectId, layerId,
            "lasso" to namedPointsSchema("The lasso outline, at least 3 points."),
            "selection" to sStr("A pixel selection (selectionId from drawing_select) instead of a lasso."),
            "action" to sEnum("move (default: apply dx/dy/scale/rotation/flip around the selection's centre), delete, new_layer (cut), copy (to a new layer right above; dx/dy/scale/rotation/flip apply to the copy), or fill (pixel selections: paint it with color).", "move", "delete", "new_layer", "copy", "fill"),
            "color" to sColor("fill: the colour, default black."), opacity,
            *transformProps, targetProp, "smooth" to sBool("lasso: run a smooth closed curve through its points. Default false."), required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        if (a.has("selection")) {
            if (a.has("lasso")) fail("Give 'lasso' or 'selection', not both.")
            return@Tool pixelSelection(a, p, l, selectionOf(a, "selection", p))
        }
        if (!a.has("lasso")) fail("Give 'lasso' or 'selection'.")
        if (a.has("action") && a.str("action") == "fill") fail("Fill works on pixel selections; to fill a lasso use drawing_fill with lasso.")
        if (a.array("lasso").size < 3) fail("The lasso needs at least 3 points.")
        val poly = a.curve("lasso", true, p).chunked(3).flatMap { it.take(2) }
        val pieces = lassoSplit(l.strokes, poly, muse.newId).map { (st, inside) -> (if (l.vector && st.nodes == null) st.asVector() else st) to inside }
        val picked = pieces.filter { it.second }.map { it.first }
        if (picked.isEmpty()) fail("Nothing on this layer is inside the lasso.")
        val rest = pieces.filter { !it.second }.map { it.first }
        val action = a.opt("action") { choice(it, listOf("move", "delete", "new_layer", "copy")) } ?: "move"
        val next = when (action) {
            "delete" -> p.withLayer(l.copy(strokes = rest))
            "new_layer", "copy" -> {
                checkLayerRoom(p.layers.size)
                val i = p.layers.indexOf(l)
                val copy = action == "copy"
                val t = a.affine(DrawingLayer("", "", strokes = picked).bounds()!!)
                val n = DrawingLayer(muse.newId(), "${l.name} ${if (copy) "copy" else "selection"}".take(100), folder = l.folder, vector = l.vector,
                    strokes = picked.map { if (copy) t.stroke(it.copy(id = muse.newId())) else it }).also { it.checkInRange() }
                // a copy leaves the original strokes whole; a cut keeps what was outside the lasso
                p.copy(layers = p.layers.take(i) + (if (copy) l else l.copy(strokes = rest)) + n + p.layers.drop(i + 1))
            }
            else -> {
                val t = a.affine(DrawingLayer("", "", strokes = picked).bounds()!!)
                p.withLayer(l.copy(strokes = pieces.map { (s, inside) -> if (inside) t.stroke(s) else s }).also { it.checkInRange() })
            }
        }
        if (pieces.size > Limits.MAX_STROKES_PER_LAYER) fail("Cutting here would make too many strokes; add a new layer.")
        muse.commit(this, "drawing_selection", p, next)
        buildJsonObject { put("selected", picked.size); if (action == "new_layer" || action == "copy") put("layerId", next.layers[p.layers.indexOf(l) + 1].id) }
    },
    Tool("drawing_fill", "Fill an area of a drawing layer with a colour. Bucket: give x, y; the area is bounded by lines on this layer, on every visible layer (reference all) or on a reference layer (lines on one layer, colour on another). Lasso: give lasso, a polygon, to fill exactly that shape (works on vector layers too).", false,
        objectSchema(projectId, layerId, "x" to coord("Seed x."), "y" to coord("Seed y."), "color" to sColor("Fill colour, default black."), opacity,
            "pattern" to sStr("Fill with a pattern or texture material (materials_list) in the colour instead of a flat colour."), "patternScale" to sNum("Pattern scale.", 0.1, 10),
            "reference" to sStr("Which lines bound a bucket fill: layer (default, this layer), all (every visible layer), or a layer id."),
            "gap" to sNum("Close openings in the lines up to this many px wide, default 0.", 0, 64),
            "tolerance" to sInt("How different a colour may be from the tapped one and still fill (0-255), default 32.", 0, 255),
            "expand" to sNum("How far (px) the fill reaches under the lines' soft edges, default 1.", 0, 16),
            "lasso" to namedPointsSchema("Fill this polygon instead, at least 3 points."), "at" to sStr("Bucket seed by name instead of x, y: a landmark (\"cheek_left\"), \"x%,y%\" or an anchor, as in drawing_draw_stroke's points."),
            withinProp, targetProp, "smooth" to sBool("lasso: run a smooth closed curve through its points (a few points make a round shape). Default false."),
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        if (l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        val color = a.opt("color") { color(it) } ?: "#FF000000"
        val op = a.opt("opacity") { float(it, 0f, 1f) } ?: 1f
        val pattern = a.opt("pattern") { str(it, 80) }?.let { BrushSpec(texture = it, textureScale = a.opt("patternScale") { float(it, 0.1f, 10f) } ?: 1f).also { s -> muse.checkSpec(s) } }
        val s = if (a.has("lasso")) {
            if (a.has("x") || a.has("y") || a.has("at")) fail("Give either x, y / at (bucket) or lasso, not both.")
            if (a.array("lasso").size < 3) fail("'lasso' needs at least 3 points.")
            val pts = a.curve("lasso", true, p)
            Stroke(muse.newId(), pts, color, 1f, op, brush = "lasso", at = muse.clock(), spec = pattern).on(l)
        } else {
            l.notVector("a bucket fill (use lasso on vector layers)")
            val seed = a.at("at", p)?.also { if (a.has("x") || a.has("y")) fail("Give 'at' or x, y, not both.") }
            if (seed == null && (!a.has("x") || !a.has("y"))) fail("Give x and y (or at: where to fill), or lasso.")
            val ref = a.opt("reference") { str(it, 80) }?.let { r -> if (r == "layer") null else r.also { if (r != "all") p.layer(r) } }
            val opts = FillOpts(ref, a.opt("gap") { float(it, 0f, 64f) } ?: 0f, a.opt("tolerance") { int(it, 0, 255) } ?: 32, a.opt("expand") { float(it, 0f, 16f) } ?: 1f)
            Stroke(muse.newId(), listOf(seed?.first?.coerceIn(0f, p.width.toFloat()) ?: a.float("x", 0f, p.width.toFloat()), seed?.second?.coerceIn(0f, p.height.toFloat()) ?: a.float("y", 0f, p.height.toFloat()), 1f), color, 1f, op, brush = "fill", at = muse.clock(), spec = pattern,
                fill = opts.takeIf { it != FillOpts() }).on(l)
        }.copy(within = within(a, p))
        val mask = a.onMask(l)
        if (mask && s.brush == "fill") fail("A mask takes lasso fills, not bucket fills: give lasso.")
        muse.commit(this, "drawing_fill", p, p.withLayer(if (mask) l.maskedWith(listOf(s)) else l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id) }
    },
    Tool("drawing_action_lines", "Draw manga focus lines (spokes closing in on a point) or speed lines (parallel streaks) on a drawing layer as ordinary tapered strokes, so they can be undone, erased or edited like any line.", false,
        objectSchema(projectId, layerId,
            "kind" to sEnum("focus (default) or speed.", *ACTION_LINES.toTypedArray()),
            "x" to sNum("Focus point x in canvas px, default the centre.", -100000, 100000),
            "y" to sNum("Focus point y in canvas px, default the centre.", -100000, 100000),
            "angle" to sNum("Speed lines' direction in degrees, 0 = to the right, default 0.", -360, 360),
            "count" to sInt("How many lines, 4-400, default 60.", 4, 400),
            "inner" to sNum("How much is left clear: focus, the share of the way in the lines stop short; speed, the share of the canvas they leave. 0-0.95, default 0.4.", 0, 0.95),
            "jitter" to sNum("Scatter of spacing and length, 0-1, default 0.5.", 0, 1),
            "color" to sColor("Line colour, default black."),
            "size" to sNum("Line width at its thick end in px, default 6.", 0.5, 200),
            "seed" to sInt("Same seed, same lines; default 1.", 0, 1000000),
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        val kind = a.opt("kind") { choice(it, ACTION_LINES) } ?: "focus"
        val lines = actionLines(p.width, p.height, kind, a.opt("x") { float(it, -100000f, 100000f) } ?: (p.width / 2f), a.opt("y") { float(it, -100000f, 100000f) } ?: (p.height / 2f),
            a.opt("angle") { float(it, -360f, 360f) } ?: 0f, a.opt("count") { int(it, 4, 400) } ?: 60, a.opt("inner") { float(it, 0f, 0.95f) } ?: 0.4f,
            a.opt("jitter") { float(it, 0f, 1f) } ?: 0.5f, a.opt("seed") { int(it, 0, 1000000) } ?: 1)
        if (l.strokes.size + lines.size > Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' has no room for ${lines.size} more strokes; add a new layer.")
        val color = a.opt("color") { color(it) } ?: "#FF000000"
        val size = a.opt("size") { float(it, 0.5f, 200f) } ?: 6f
        val added = lines.map { Stroke(muse.newId(), it, color, size, at = muse.clock()).on(l).let { s -> if (l.vector) s.asVector() else s } }
        muse.commit(this, "drawing_action_lines", p, p.withLayer(l.copy(strokes = l.strokes + added)))
        buildJsonObject { put("strokes", added.size) }
    },
    Tool("drawing_draw_stroke", "Paint one brush stroke through the given points on a drawing layer. The brush is set per call. Coordinates are canvas pixels, origin top-left.", false,
        objectSchema(projectId, layerId,
            "points" to namedPointsSchema("The stroke's path, at most ${Limits.MAX_POINTS} points (pressure 0-1). Or give pen instead."),
            "pen" to penSchema,
            "color" to sColor("Brush color, default black."),
            "size" to sNum("Brush diameter in px, default 8.", 0.5, 1000),
            opacity,
            "erase" to sBool("Erase instead of paint. Default false."),
            "brush" to sEnum("Brush type, default round: pencil is grainy, marker flat and translucent, airbrush soft. smudge drags the paint already on the layer along the stroke (opacity = strength); mixer blends color into it like a wet brush; liquify_push / _pinch / _bloat / _twirl warp what is painted (opacity = strength).", *(BRUSHES + PIXEL_BRUSHES).toTypedArray()),
            "mirror" to sBool("Symmetry: also paint the stroke mirrored left-right about the canvas centre. Default false."),
            symmetryProp, withinProp,
            "perspective" to buildJsonObject { put("type", "array"); put("description", "Perspective ruler: 1-3 vanishing points [[x, y], ...]; the stroke snaps to the guide (toward a point, or vertical / horizontal) nearest the way it runs."); putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } } },
            "preset" to sStr("A brush preset id from brushes_list; the other brush arguments override it."),
            "dash" to sEnum("Line type, default solid.", *DASHES.toTypedArray()),
            *specProps, targetProp, smoothProp, autoWeightProp,
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        if (l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        if (a.has("points") == a.has("pen")) fail("Give 'points' or 'pen' (one of them).")
        val preset = a.opt("preset") { muse.library.preset(str(it)) ?: fail("No brush preset '${str(it)}'. See brushes_list.") }
        val s0 = Stroke(muse.newId(), (if (a.has("pen")) a.pen(p).let { if (a.opt("autoWeight") { bool(it) } == true) autoWeight(it) else it } else a.curve("points", false, p)), a.opt("color") { color(it) } ?: "#FF000000",
            a.opt("size") { float(it, 0.5f, 1000f) } ?: preset?.size ?: 8f, a.opt("opacity") { float(it, 0f, 1f) } ?: preset?.opacity ?: 1f, a.opt("erase") { bool(it) } ?: false,
            a.opt("brush") { choice(it, BRUSHES + PIXEL_BRUSHES) } ?: preset?.brush ?: "round", muse.clock(), spec(a, preset?.spec), dash = a.opt("dash") { choice(it, DASHES) } ?: "solid", within = within(a, p)).on(l)
        if (s0.brush in PIXEL_BRUSHES) {
            if (l.vector || a.onMask(l)) fail("${s0.brush} works on paint layers, not on a vector layer or a mask.")
            if (s0.erase || s0.spec != null) fail("${s0.brush} takes no 'erase' or custom tip.")
        }
        val sym = a.symmetry(p)
        val s = a.opt("perspective") { k ->
            val vp = points(k).chunked(3).flatMap { it.take(2) }
            if (vp.size !in 2..6) fail("'perspective' takes 1 to 3 vanishing points.")
            s0.copy(points = snapPerspective(s0.points, 3, vp))
        } ?: s0
        if (a.onMask(l)) {
            // a mask is plain paint, even on a vector layer
            val added = listOf(s) + (sym?.copies(s.points)?.drop(1)?.map { s.copy(id = muse.newId(), points = it) } ?: emptyList())
            muse.commit(this, "drawing_draw_stroke", p, p.withLayer(l.maskedWith(added)))
            return@Tool buildJsonObject { put("strokeId", s.id); put("target", "mask") }
        }
        if (l.vector && s.erase) {
            // on a vector layer the eraser cuts lines instead of painting transparency
            val cuts = sym?.copies(s.points) ?: listOf(s.points)
            val kept = cuts.fold(l.strokes) { st, c -> vectorErase(st, c.chunked(3).flatMap { it.take(2) }, s.size / 2, false, muse.newId) }
            muse.commit(this, "drawing_draw_stroke", p, p.withLayer(l.copy(strokes = kept)))
            return@Tool buildJsonObject { put("erased", l.strokes.size - kept.count { k -> l.strokes.any { it.id == k.id } }); put("strokes", kept.size) }
        }
        val drawn = if (l.vector) s.asVector() else s
        val added = listOf(drawn) + (sym?.copies(drawn.points)?.drop(1)?.map { pts -> drawn.copy(id = muse.newId(), points = pts, nodes = null).let { if (l.vector) it.asVector() else it } } ?: emptyList())
        if (l.strokes.size + added.size > Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        // a pen stroke leaves the pen where it stopped, so the next one can start "from": "pen"
        val end = if (a.has("pen")) s.points.takeLast(3).let { listOf(it[0], it[1]) } else null
        val q = p.withLayer(l.copy(strokes = l.strokes + added))
        muse.commit(this, "drawing_draw_stroke", p, if (end != null) q.copy(landmarks = q.landmarks + ("pen" to end)) else q)
        buildJsonObject {
            put("strokeId", s.id); put("points", drawn.points.size / 3); drawn.nodes?.let { put("nodes", it.size / NODE) }
            end?.let { e -> putJsonArray("end") { add(e[0].roundToInt()); add(e[1].roundToInt()) } }
        }
    },
    Tool("drawing_create_shape", "Draw the outline of a rectangle, ellipse or line as a stroke on a drawing layer. For a line, width and height are the offset to its end point.", false,
        objectSchema(projectId, layerId, "shape" to sEnum("Shape.", "rect", "ellipse", "line"),
            "x" to coord("Left (or line start x)."), "y" to coord("Top (or line start y)."),
            "width" to coord("Width (or line dx)."), "height" to coord("Height (or line dy)."),
            "color" to sColor("Outline color, default black."), "size" to sNum("Line thickness in px, default 8.", 0.5, 1000), opacity,
            "fill" to sBool("Fill the rect or ellipse with color instead of outlining it (pupils, irises, highlights). Default false."), withinProp,
            "at" to sStr("Instead of x, y: a named point (landmark like \"eye_left\", \"x%,y%\", anchor) for the shape's centre, or a line's start."),
            "to" to sStr("Line only, instead of width, height: the named point it ends at."),
            required = listOf("projectId", "layerId", "shape"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        val shape = a.choice("shape", listOf("rect", "ellipse", "line"))
        val m = Limits.MAX_COORD
        val at = a.at("at", p)
        if (at != null && (a.has("x") || a.has("y"))) fail("Give 'at' or x, y, not both.")
        if (at == null && (!a.has("x") || !a.has("y"))) fail("Give x and y, or at.")
        val to = a.at("to", p)?.also { if (shape != "line") fail("'to' is for lines; give width and height.") }
        if (to == null && (!a.has("width") || !a.has("height"))) fail("Give width and height" + (if (shape == "line") ", or to." else "."))
        val start = at ?: (a.float("x", -m, m) to a.float("y", -m, m))
        val (w, h) = to?.let { (tx, ty) -> tx - start.first to ty - start.second } ?: (a.float("width", -m, m) to a.float("height", -m, m))
        // at is a shape's centre but a line's start
        val (x, y) = if (at != null && shape != "line") at.first - w / 2 to at.second - h / 2 else start
        val pts = shapePoints(shape, x, y, w, h)
        val fill = a.opt("fill") { bool(it) } ?: false
        if (fill && shape == "line") fail("A line has no inside to fill.")
        val s = Stroke(muse.newId(), pts, a.opt("color") { color(it) } ?: "#FF000000", a.opt("size") { float(it, 0.5f, 1000f) } ?: 8f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f,
            brush = if (fill) "lasso" else "round", at = muse.clock(), within = within(a, p)).on(l).let { if (l.vector && !fill) it.asVector() else it }
        muse.commit(this, "drawing_create_shape", p, p.withLayer(l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id) }
    },
    Tool("drawing_transform_layer", "Move, scale, turn and/or mirror everything on a drawing layer (strokes and image). Scale, turn and mirror go around the layer's content centre unless pivotX/pivotY are given.", false,
        objectSchema(projectId, layerId, *transformProps, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        val b = l.bounds() ?: fail("Layer '${l.id}' is empty; nothing to transform.")
        val n = l.transformed(a.affine(b)).also { it.checkInRange() }
        muse.commit(this, "drawing_transform_layer", p, p.withLayer(n))
        val nb = n.bounds()!!
        buildJsonObject { put("layerId", n.id); putJsonArray("bounds") { nb.forEach { add(it) } } }
    },
    Tool("drawing_clear_layer", "Remove every stroke, image and balloon from a drawing layer (undoable).", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        muse.commit(this, "drawing_clear_layer", p, p.withLayer(l.copy(strokes = emptyList(), image = null, balloons = emptyList(), panels = emptyList())))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("drawing_update_strokes", "Vector layers: change lines after drawing them — colour, size, opacity, brush or line type (solid, dashed, dotted). Without strokeIds, every line on the layer changes.", false,
        objectSchema(projectId, layerId, "strokeIds" to buildJsonObject { put("type", "array"); put("description", "The lines to change; default all."); putJsonObject("items") { put("type", "string") } },
            "color" to sColor("New colour."), "size" to sNum("New width in px.", 0.5, 1000), opacity,
            "brush" to sEnum("New brush.", *BRUSHES.toTypedArray()), "dash" to sEnum("New line type.", *DASHES.toTypedArray()), required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.vectorLayer(a.str("layerId"))
        val ids = a.opt("strokeIds") { k -> array(k).map { (it as? JsonPrimitive)?.contentOrNull ?: fail("'strokeIds' holds stroke ids.") }.toSet() }
        ids?.forEach { id -> if (l.strokes.none { it.id == id }) fail("No line '$id' on '${l.name}'.") }
        val color = a.opt("color") { color(it) }; val size = a.opt("size") { float(it, 0.5f, 1000f) }; val op = a.opt("opacity") { float(it, 0f, 1f) }
        val brush = a.opt("brush") { choice(it, BRUSHES) }; val dash = a.opt("dash") { choice(it, DASHES) }
        var changed = 0
        val next = l.strokes.map { st ->
            if (ids != null && st.id !in ids || st.erase) st
            else st.copy(color = color ?: st.color, size = size ?: st.size, opacity = op ?: st.opacity, brush = brush ?: st.brush, dash = dash ?: st.dash).also { changed++ }
        }
        muse.commit(this, "drawing_update_strokes", p, p.withLayer(l.copy(strokes = next)))
        buildJsonObject { put("changed", changed) }
    },
    Tool("drawing_edit_path", "Vector layers: reshape a line's Bézier path. move_node moves a point (with its handles) by dx/dy; move_handle moves its in or out handle to x/y (the other handle mirrors unless mirror=false); add_node splits the segment after index in two; delete_node removes a point; set_nodes replaces the path. projects_get_state with includeStrokes shows the nodes: x, y, in x, in y, out x, out y, pressure per point.", false,
        objectSchema(projectId, layerId, "strokeId" to sStr("The line."), "action" to sEnum("What to do.", "move_node", "move_handle", "add_node", "delete_node", "set_nodes"),
            "index" to sInt("Point index, from 0.", 0, Limits.MAX_POINTS), "dx" to coord("Move right by px."), "dy" to coord("Move down by px."),
            "x" to coord("Handle x."), "y" to coord("Handle y."), "handle" to sEnum("Which handle.", "in", "out"), "mirror" to sBool("Keep the point smooth by mirroring the other handle (default true)."),
            "nodes" to buildJsonObject { put("type", "array"); put("description", "For set_nodes: [[x, y, inX, inY, outX, outY, pressure?], ...], at least 2."); putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } } },
            required = listOf("projectId", "layerId", "strokeId", "action"))) { a ->
        val p = drawing(a)
        val l = p.vectorLayer(a.str("layerId"))
        val st = l.strokes.firstOrNull { it.id == a.str("strokeId") }?.asVector() ?: fail("No line '${a.str("strokeId")}' on '${l.name}'.")
        val nodes = st.nodes ?: fail("Line '${st.id}' is a fill, not a path.")
        val count = nodes.size / NODE
        val m = Limits.MAX_COORD
        fun index(max: Int = count - 1) = a.int("index", 0, Limits.MAX_POINTS).also { if (it > max) fail("'index' is past the last point (${max}).") }
        val next: List<Float> = when (a.choice("action", listOf("move_node", "move_handle", "add_node", "delete_node", "set_nodes"))) {
            "move_node" -> {
                val i = index(); val dx = a.opt("dx") { float(it, -m, m) } ?: 0f; val dy = a.opt("dy") { float(it, -m, m) } ?: 0f
                moveNode(nodes, i, dx, dy)
            }
            "move_handle" -> {
                val i = index(); val out = (a.opt("handle") { choice(it, listOf("in", "out")) } ?: "out") == "out"
                val (x, y) = a.float("x", -m, m) to a.float("y", -m, m)
                moveHandle(nodes, i, out, x, y, a.opt("mirror") { bool(it) } != false)
            }
            "add_node" -> { if (count < 2) fail("A one-point line has no segment to split."); insertNode(nodes, index(count - 2)) }
            "delete_node" -> { if (count <= 2) fail("A line keeps at least 2 points; erase or delete it instead."); val i = index(); nodes.subList(0, i * NODE) + nodes.subList((i + 1) * NODE, nodes.size) }
            else -> a.array("nodes").map { e -> (e as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull ?: fail("Each node is numbers.") } ?: fail("Each node is an array.") }
                .also { if (it.size < 2) fail("A path needs at least 2 points.") }
                .flatMap { v -> if (v.size !in 6..7 || v.any { abs(it) > m }) fail("Each node is [x, y, inX, inY, outX, outY, pressure?] within range."); v.take(6) + (v.getOrNull(6)?.coerceIn(0.05f, 1f) ?: 1f) }
        }
        if (next.size / NODE > Limits.MAX_POINTS / 4) fail("Too many points on one line.")
        val n = st.copy(nodes = next).resampled()
        muse.commit(this, "drawing_edit_path", p, p.withLayer(l.copy(strokes = l.strokes.map { if (it.id == st.id) n else it })))
        buildJsonObject { put("strokeId", n.id); put("nodes", next.size / NODE) }
    },
    Tool("drawing_vector_erase", "Vector eraser on a vector layer: erase along the eraser line. mode part (default) cuts away only the touched parts, leaving the rest of each line as its own editable line; whole removes every line it touches.", false,
        objectSchema(projectId, layerId,
            "points" to buildJsonObject { put("type", "array"); put("description", "The eraser's path, [[x, y], ...]."); putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } } },
            "size" to sNum("Eraser width in px, default 20.", 1, 1000), "mode" to sEnum("part, or whole (also removes lasso fills it touches).", "part", "whole"),
            "mirror" to sBool("Also erase mirrored left-right about the centre."), symmetryProp, required = listOf("projectId", "layerId", "points"))) { a ->
        val p = drawing(a)
        val l = p.vectorLayer(a.str("layerId"))
        val pts = a.points()
        val paths = (a.symmetry(p)?.copies(pts) ?: listOf(pts)).map { c -> c.chunked(3).flatMap { it.take(2) } }
        val r = (a.opt("size") { float(it, 1f, 1000f) } ?: 20f) / 2
        val whole = a.opt("mode") { choice(it, listOf("part", "whole")) } == "whole"
        val kept = paths.fold(l.strokes) { st, path -> vectorErase(st, path, r, whole, muse.newId) }
        if (kept.size > Limits.MAX_STROKES_PER_LAYER) fail("Erasing here would cut the layer into too many lines.")
        muse.commit(this, "drawing_vector_erase", p, p.withLayer(l.copy(strokes = kept)))
        buildJsonObject { put("lines", kept.size); put("before", l.strokes.size) }
    },
    Tool("drawing_select", "Make a pixel selection on a drawing (ibisPaint style): magic wand (wand: tap points; the touching area of similar colour), colour range (color: every pixel near it), and/or a lasso polygon; combine with an earlier selection (from + mode add / subtract / intersect); then invert, grow (negative shrinks) and feather the edge. Returns a selectionId: pass it as 'within' to drawing_draw_stroke, drawing_fill or drawing_gradient to paint only inside it, or as 'selection' to drawing_selection to fill, delete, cut or copy it.", false,
        objectSchema(projectId, "layerId" to sStr("With reference layer: the layer whose colours the wand and colour range read."),
            "reference" to sEnum("What the wand and colour range read: all (every visible layer, default) or layer (layerId alone).", "all", "layer"),
            "lasso" to namedPointsSchema("A lasso polygon, at least 3 points."), "wand" to namedPointsSchema("Magic wand taps."),
            "color" to sColor("Colour range: select every pixel near this colour."), "tolerance" to sInt("How different a colour may be and still count (0-255), default 32.", 0, 255),
            "from" to sStr("An earlier selectionId to combine with, or to invert / grow / feather alone."), "mode" to sEnum("How it combines with 'from', default add.", *SELECT_MODES.toTypedArray()),
            "smooth" to sBool("lasso: run a smooth closed curve through its points. Default false."),
            "invert" to sBool("Select everything else."), "grow" to sNum("Expand by this many px; negative shrinks.", -200, 200), "feather" to sNum("Soft edge, px.", 0, 200),
            required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val ref = a.opt("reference") { choice(it, listOf("all", "layer")) } ?: "all"
        val layer = if (ref == "layer") p.layer(if (a.has("layerId")) a.str("layerId") else fail("Give layerId with reference layer.")) else a.opt("layerId") { p.layer(str(it)) }
        val spec = SelectionSpec(
            lasso = a.opt("lasso") { k -> curve(k, true, p).chunked(3).flatMap { it.take(2) }.also { if (it.size < 6) fail("'lasso' needs at least 3 points.") } },
            wand = a.opt("wand") { k -> points(k, p).chunked(3).flatMap { it.take(2) } } ?: emptyList(),
            color = a.opt("color") { colorToArgb(color(it)) }, tolerance = a.opt("tolerance") { int(it, 0, 255) } ?: 32,
            invert = a.opt("invert") { bool(it) } ?: false, grow = a.opt("grow") { float(it, -200f, 200f) } ?: 0f, feather = a.opt("feather") { float(it, 0f, 200f) } ?: 0f)
        val from = if (a.has("from")) selectionOf(a, "from", p) else null
        if (spec.lasso == null && !spec.needsPixels && from == null) fail("Give lasso, wand or color, or 'from' to invert, grow or feather a selection.")
        val size = p.maskSize()
        val pix = if (spec.needsPixels) muse.platform.pixels(p, if (ref == "layer") layer!!.id else null, size) else null
        val s = size.toFloat() / max(p.width, p.height)
        val (w, h) = pix?.let { it.width to it.height } ?: (max(1, Math.round(p.width * s)) to max(1, Math.round(p.height * s)))
        // with only 'from', the new spec selects nothing; "add" keeps the old selection as it is before invert / grow / feather
        val mode = a.opt("mode") { choice(it, SELECT_MODES) } ?: if (from != null) "add" else "replace"
        val mask = selectionMask(spec, pix?.px, w, h, w.toFloat() / p.width, from?.let { maskPixels(it, w, h) }, mode)
        val b = maskBounds(mask, w, 8) ?: fail("The selection is empty: nothing matched.")
        val png = muse.platform.png(Platform.Pixels(IntArray(mask.size) { (mask[it] shl 24) or 0xFFFFFF }, w, h))
        val asset = muse.assets.add(muse.newId(), "Selection", png, "image/png", w, h, p.id, muse.clock(), hidden = true)
        val k = p.width.toFloat() / w
        buildJsonObject {
            put("selectionId", asset.id)
            putJsonArray("bounds") { b.forEach { add(it * k) } }
            put("coverage", mask.sumOf { it.toLong() }.toFloat() / (255f * mask.size))
        }
    },
    Tool("drawing_inspect", "Read exact facts off a drawing instead of guessing from a preview: the colour at points (as shown, or on one layer) and the bounding box of a layer's paint.", true,
        objectSchema(projectId, "layerId" to sStr("Read this layer alone (its paint at full strength); default the whole picture as shown."),
            "points" to pointsSchema("Where to pick colours, [[x, y], ...] in canvas px, at most 64."), required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val layer = a.opt("layerId") { p.layer(str(it)) }
        val pix = muse.platform.pixels(p, layer?.id, p.maskSize())
        val k = pix.width.toFloat() / p.width
        val bg = colorToArgb(p.background)
        buildJsonObject {
            a.opt("points") { points(it) }?.chunked(3)?.let { pts ->
                if (pts.size > 64) fail("'points' takes at most 64 points.")
                putJsonArray("colors") {
                    pts.forEach { (x, y) ->
                        val (px, py) = (x * k).toInt() to (y * k).toInt()
                        if (px !in 0 until pix.width || py !in 0 until pix.height) { add(JsonNull); return@forEach }
                        val c = pix.px[py * pix.width + px].let { if (layer == null) over(it, bg) else it }
                        add("#%08X".format(c))
                    }
                }
            }
            val b = maskBounds(IntArray(pix.px.size) { pix.px[it] ushr 24 }, pix.width, 8)
            if (b == null) put("bounds", JsonNull) else putJsonArray("bounds") { add(b[0] / k); add(b[1] / k); add((b[2] - b[0]) / k); add((b[3] - b[1]) / k) }
            put("note", "bounds is [x, y, width, height] of the ${if (layer == null) "visible paint" else "layer's paint"} in canvas px; colours are #AARRGGBB.")
        }
    },
    Tool("drawing_auto_flat", "Colour flats from line art in one call (like Clip Studio's colorize): every area closed by the lines on lineLayerId gets its own flat colour on a new layer under the lines. Returns each area's strokeId, seed point, size and box, so you can recolour areas with drawing_update_strokes or select one with drawing_select wand.", false,
        objectSchema(projectId, "lineLayerId" to sStr("The line art layer."), "gap" to sNum("Close openings in the lines up to this many px, default 2.", 0, 64),
            "minArea" to sNum("Skip areas smaller than this many px², default 16.", 0, 1_000_000),
            "colors" to buildJsonObject { put("type", "array"); put("description", "Colours to use, biggest area first (repeats when short); default distinct soft colours."); putJsonObject("items") { put("type", "string") } },
            "name" to sStr("Name of the new layer, default Flats."), required = listOf("projectId", "lineLayerId"))) { a ->
        val p = drawing(a)
        val lines = p.layer(a.str("lineLayerId"))
        checkLayerRoom(p.layers.size)
        val gap = a.opt("gap") { float(it, 0f, 64f) } ?: 2f
        val pix = muse.platform.pixels(p, lines.id, p.maskSize())
        val k = pix.width.toFloat() / p.width
        val regions = lineRegions(IntArray(pix.px.size) { pix.px[it] ushr 24 }, pix.width, pix.height, k, gap = gap,
            minArea = a.opt("minArea") { float(it, 0f, 1_000_000f) } ?: 16f, max = minOf(300, Limits.MAX_STROKES_PER_LAYER))
        if (regions.isEmpty()) fail("No closed areas in '${lines.name}': close the outlines (or raise gap) and try again.")
        val palette = a.opt("colors") { k2 -> array(k2).mapIndexed { i, c -> normalizeColor((c as? JsonPrimitive)?.contentOrNull ?: "") ?: fail("colors[$i] must be a colour like #RRGGBB.") } }
            ?.ifEmpty { null } ?: flatColors(regions.size)
        val opts = FillOpts(ref = lines.id, gap = gap)
        val fills = regions.mapIndexed { i, r -> Stroke(muse.newId(), listOf(r.seedX, r.seedY, 1f), palette[i % palette.size], 1f, brush = "fill", at = muse.clock(), fill = opts) }
        val n = DrawingLayer(muse.newId(), a.opt("name") { name(it) } ?: "Flats", folder = lines.folder, strokes = fills)
        val i = p.layers.indexOf(lines)
        muse.commit(this, "drawing_auto_flat", p, p.copy(layers = p.layers.take(i) + n + p.layers.drop(i)))
        buildJsonObject {
            put("layerId", n.id)
            putJsonArray("areas") {
                regions.forEachIndexed { j, r ->
                    addJsonObject {
                        put("strokeId", fills[j].id); put("color", fills[j].color); putJsonArray("seed") { add(r.seedX); add(r.seedY) }; put("area", r.area.roundToInt())
                        putJsonArray("box") { r.box.forEach { add(it) } }
                    }
                }
            }
        }
    },
    Tool("drawing_shade", "Shade a form inside a selection the way an illustrator does: the side away from the light gets a band that follows the outline (a crescent on round shapes, an edge on hair strands and folds); highlight: true lights the near rim instead. Use on a multiply (shadow) or add/screen (light) layer clipped to the flats.", false,
        objectSchema(projectId, layerId, "selection" to sStr("The form to shade: a selectionId from drawing_select (e.g. a wand tap on the flats layer)."),
            "light" to sEnum("Where the light comes from, default top_left.", *LIGHTS.keys.toTypedArray()),
            "depth" to sNum("How deep the band reaches into the form, px; default 15% of the form's smaller side.", 1, 2000),
            "soft" to sNum("Soft inner edge, px; 0 (default) is a hard cel shadow.", 0, 400),
            "highlight" to sBool("Light the rim facing the light instead of shading the far side. Default false."),
            "color" to sColor("Paint colour, default a cool shadow #FF7A6A9A (use white or a warm tint for light)."), opacity,
            required = listOf("projectId", "layerId", "selection"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId")).notVector("shading")
        if (l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        val sel = selectionOf(a, "selection", p)
        val asset = muse.assets.get(sel)!!
        val (w, h) = asset.width to asset.height
        val m = maskPixels(sel, w, h)
        val k = w.toFloat() / p.width
        val box = maskBounds(m, w, 127) ?: fail("The selection is empty.")
        val depth = (a.opt("depth") { float(it, 1f, 2000f) } ?: (minOf(box[2] - box[0], box[3] - box[1]) * 0.15f / k)) * k
        val (lx, ly) = LIGHTS[a.opt("light") { choice(it, LIGHTS.keys.toList()) } ?: "top_left"]!!
        val shade = shadeMask(m, w, h, lx, ly, depth, (a.opt("soft") { float(it, 0f, 400f) } ?: 0f) * k, a.opt("highlight") { bool(it) } ?: false)
        if (shade.none { it > 0 }) fail("Nothing to shade: the form is thinner than one step of depth, or the light falls straight on it. Lower depth.")
        val png = muse.platform.png(Platform.Pixels(IntArray(shade.size) { (shade[it] shl 24) or 0xFFFFFF }, w, h))
        val area = muse.assets.add(muse.newId(), "Shade", png, "image/png", w, h, p.id, muse.clock(), hidden = true)
        val s = Stroke(muse.newId(), listOf(0f, 0f, 1f), a.opt("color") { color(it) } ?: "#FF7A6A9A", 1f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f,
            brush = "selection", at = muse.clock(), within = area.id).on(l)
        muse.commit(this, "drawing_shade", p, p.withLayer(l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id); put("selectionId", area.id) }
    },
    Tool("drawing_construct", "Lay down a construction drawing to draw over, sized and placed for you (no coordinates needed): a mannequin in a pose (head with jaw plane and neck, spine, rib cage and pelvis as turnable boxes, limbs as tubes with cross-contours, joints, hands as palm, knuckles, fingers and thumb, wedge feet on one ground line) or, with framing head, a Loomis head with centre, brow and eye lines turned to the view. It goes on its own faint layer (hide or delete it after inking) and names its points as landmarks (crown, eye_left, nose, mouth, chin, ear_right, jaw_left, neck, shoulder_left, elbow_right, wrist_left, hand_right, knuckles_left, fingertips_right, thumb_left, chest, waist, pelvis, hip_left, knee_right, ankle_left, toe_right, ground, ...; left = the viewer's left). Then draw by name: points [\"jaw_left\", \"chin\", \"jaw_right\"], at \"eye_left\", \"eye_left~eye_right\", \"chin@0,30\".", false,
        objectSchema(projectId,
            "framing" to sEnum("How much of the figure fills the box: full (default), knees, waist, bust, or head (a big head only).", *FRAMINGS.toTypedArray()),
            "pose" to sEnum("Body pose, default stand.", *POSES.keys.toTypedArray()),
            "view" to sEnum("Which way the face turns, default front (left/right = toward the viewer's left/right).", *HEAD_VIEWS.keys.toTypedArray()),
            "yaw" to sNum("Exact head turn in degrees instead of view (+ right).", -90, 90), "pitch" to sNum("Head tip, degrees (+ looks up), default 0.", -60, 60),
            "roll" to sNum("Head tilt, degrees (+ clockwise), default 0.", -60, 60),
            "heads" to sNum("Figure height in heads: 7.5 (default) adult manhwa, 8 tall/heroic, 6 teen, 3-4 chibi.", 2, 9),
            "place" to sEnum("Where across the box it stands, default center.", *PLACES.keys.toTypedArray()),
            "box" to buildJsonObject { put("type", "array"); put("description", "Fit inside this box [x, y, width, height] (e.g. a panel) instead of the whole canvas."); putJsonObject("items") { put("type", "number") } },
            "flip" to sBool("Mirror the pose left-right. Default false."),
            "build" to sEnum("Body build, default male: female has narrower shoulders and wider hips.", "male", "female"),
            "shoulderTilt" to sNum("Tilt the shoulder line, degrees (+ clockwise: the viewer's left shoulder goes up). In contrapposto it tilts against hipTilt: the hip over the weight-bearing leg goes up, the shoulder above it down.", -45, 45),
            "hipTilt" to sNum("Tilt the hip line, degrees (+ clockwise).", -45, 45),
            "chestTurn" to sNum("Turn the rib cage box toward the viewer's right (+) or left, degrees; the shoulders narrow with it. Turn it against hipTurn for a twist.", -80, 80),
            "hipTurn" to sNum("Turn the pelvis box, degrees (+ toward the viewer's right); the legs narrow with it.", -80, 80),
            "lineOfAction" to buildJsonObject { put("type", "object"); put("description", "Draw the line of action first, like an artist: one long C or S curve from the top of the head to the feet, as a pen {from, moves} (see drawing_draw_stroke). The figure is as tall as the line and its spine, hips and legs bend along it, the head tilting with it; framing, box and place are ignored. A straight line gives a stiff figure: curve it.") },
            "prefix" to sStr("Name the landmarks prefix.name (e.g. \"b\" gives b.chin) for a second character; default none. Landmarks with the same prefix are replaced."),
            "layerId" to sStr("Draw on this layer instead of a new Construction layer."),
            "color" to sColor("Guide colour, default blue."), required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val framing = a.opt("framing") { choice(it, FRAMINGS) } ?: "full"
        val box = a.opt("box") { k -> array(k).map { (it as? JsonPrimitive)?.floatOrNull ?: fail("'box' must be 4 numbers.") }.also { if (it.size != 4 || it[2] < 16 || it[3] < 16) fail("'box' must be [x, y, width, height], at least 16 px.") } }
            ?: listOf(0f, 0f, p.width.toFloat(), p.height.toFloat())
        val action = if (a.has("lineOfAction")) Args(buildJsonObject { put("pen", a.obj("lineOfAction")) }).pen(p).also { pts ->
            val n = pts.size / 3
            if (n < 2 || hypot(pts[pts.size - 3] - pts[0], pts[pts.size - 2] - pts[1]) < 64) fail("'lineOfAction' must run at least 64 px from the head to the feet.")
        } else null
        val yaw = a.opt("yaw") { float(it, -90f, 90f) } ?: HEAD_VIEWS[a.opt("view") { choice(it, HEAD_VIEWS.keys.toList()) } ?: "front"]!!
        val c = figureGuide(a.opt("pose") { choice(it, POSES.keys.toList()) } ?: "stand", framing, box[0], box[1], box[2], box[3],
            PLACES[a.opt("place") { choice(it, PLACES.keys.toList()) } ?: "center"]!!, a.opt("heads") { float(it, 2f, 9f) } ?: 7.5f,
            yaw, a.opt("pitch") { float(it, -60f, 60f) } ?: 0f, a.opt("roll") { float(it, -60f, 60f) } ?: 0f, a.opt("flip") { bool(it) } ?: false,
            a.opt("build") { choice(it, listOf("male", "female")) } ?: "male", action?.chunked(3)?.flatMap { it.take(2) },
            a.opt("shoulderTilt") { float(it, -45f, 45f) } ?: 0f, a.opt("hipTilt") { float(it, -45f, 45f) } ?: 0f,
            a.opt("chestTurn") { float(it, -80f, 80f) } ?: 0f, a.opt("hipTurn") { float(it, -80f, 80f) } ?: 0f)
        val prefix = a.opt("prefix") { str(it, 20).trim().also { x -> if (!Regex("[a-z0-9_]+").matches(x)) fail("'prefix' takes a-z, 0-9 and _.") } }?.let { "$it." } ?: ""
        val head = c.marks["head"]!!; val chin = c.marks["chin"]!!
        val weight = maxOf(2f, hypot(chin.first - head.first, chin.second - head.second) / 40)
        val color = a.opt("color") { color(it) } ?: "#FF3D7EFF"
        val strokes = c.lines.map { ln -> Stroke(muse.newId(), ln.chunked(2).flatMap { listOf(it[0], it[1], 1f) }, color, weight, at = muse.clock()) } +
            (action?.let { listOf(Stroke(muse.newId(), it, "#FFE0475B", weight * 2, at = muse.clock())) } ?: emptyList()) // the line of action, in red like an artist's
        val kept = p.landmarks - CONSTRUCTION_NAMES.map { prefix + it }.toSet() // a new construction replaces its own points, not names set by hand
        val marks = kept + c.marks.map { (k, v) -> prefix + k to listOf(v.first, v.second) }
        if (marks.size > MAX_LANDMARKS) fail("A drawing keeps at most $MAX_LANDMARKS landmarks; remove some with drawing_landmarks.")
        val next = a.opt("layerId") { k ->
            val l = p.editable(str(k))
            if (l.strokes.size + strokes.size > Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full; leave out layerId for a new layer.")
            p.withLayer(l.copy(strokes = l.strokes + strokes.map { it.on(l) }))
        } ?: run {
            checkLayerRoom(p.layers.size)
            p.copy(layers = p.layers + DrawingLayer(muse.newId(), if (prefix.isEmpty()) "Construction" else "Construction ${prefix.dropLast(1)}", opacity = 0.5f, strokes = strokes))
        }
        muse.commit(this, "drawing_construct", p, next.copy(landmarks = marks, heads = p.heads + (prefix.dropLast(1) to c.head.toList())))
        buildJsonObject {
            put("layerId", if (a.has("layerId")) a.str("layerId") else next.layers.last().id)
            putJsonObject("landmarks") { c.marks.forEach { (k, v) -> putJsonArray(prefix + k) { add(v.first.roundToInt()); add(v.second.roundToInt()) } } }
            if (c.hidden.isNotEmpty()) putJsonArray("turnedAway") { c.hidden.forEach { add(prefix + it) } }
            val hp = c.head.r * HEAD_RADII
            fun d(a1: String, b1: String) = c.marks[a1]?.let { x -> c.marks[b1]?.let { y -> (hypot(x.first - y.first, x.second - y.second) / hp * 100).roundToInt() / 100f } }
            putJsonObject("proportions") {
                put("headPx", hp.roundToInt())
                d("crown", "ground")?.let { put("heightInHeads", it) }
                d("shoulder_left", "shoulder_right")?.let { put("shouldersInHeads", it) }
                d("hip_left", "hip_right")?.let { put("hipsInHeads", it) }
                d("hip_left", "ankle_left")?.let { put("legInHeads", it) }
                put("check", "Measure your drawing against these with drawing_measure (e.g. shoulder to shoulder, chin to navel) and fix lengths that drift.")
            }
            put("next", "Draw over it on a new layer using the names (e.g. a jaw: points [\"${prefix}ear_left\", \"${prefix}jaw_left\", \"${prefix}chin\", \"${prefix}jaw_right\", \"${prefix}ear_right\"] with smooth), then hide this layer.")
        }
    },
    Tool("drawing_measure", "Measure like an artist holding up a pencil: the distance between two points (named or [x, y]) in px and in heads (the construction's head height), and the angle of the line between them (0 = right, 90 = down). Use it to check proportions (shoulders about 2 heads wide on a man, 1.5 on a woman; arm from shoulder to wrist about 3 heads; leg from hip to ankle about 3.5 heads, longer on stylised manhwa figures) and tilts (shoulders against hips).", true,
        objectSchema(projectId, "from" to sStr("First point (a name such as \"shoulder_left\", \"40%,30%\")."), "to" to sStr("Second point."), required = listOf("projectId", "from", "to"))) { a ->
        val p = drawing(a)
        val (x1, y1) = p.point(a.str("from", 120), "'from'"); val (x2, y2) = p.point(a.str("to", 120), "'to'")
        val px = hypot(x2 - x1, y2 - y1)
        // heads of the character the point belongs to ("b.knee_left" is b's)
        val pre = a.str("from", 120).substringBefore('.', "")
        val head = (p.heads[pre] ?: p.heads[""] ?: p.heads.values.firstOrNull())?.let { it[2] * HEAD_RADII }
        buildJsonObject {
            put("px", (px * 10).roundToInt() / 10f)
            head?.let { put("heads", (px / it * 100).roundToInt() / 100f) }
            put("angle", (Math.toDegrees(kotlin.math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())) * 10).roundToInt() / 10.0)
        }
    },
    Tool("drawing_landmarks", "Name points on a drawing to draw by later (\"hand_hold\": [x, y] or any named point like \"wrist_right@20,0\"), remove names, or list them. Points named here work wherever points are taken: drawing_draw_stroke, lasso, wand, at, to.", false,
        objectSchema(projectId, "set" to buildJsonObject { put("type", "object"); put("description", "name -> point ([x, y] in canvas px, or a named point). Names: a-z, 0-9, _ and . (up to 40).") },
            "remove" to buildJsonObject { put("type", "array"); put("description", "Names to remove; [\"*\"] removes all."); putJsonObject("items") { put("type", "string") } },
            required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val gone = a.opt("remove") { k -> array(k).map { (it as? JsonPrimitive)?.contentOrNull ?: fail("'remove' takes names.") } } ?: emptyList()
        var marks = if ("*" in gone) emptyMap() else p.landmarks - gone.toSet()
        a.opt("set") { k ->
            obj(k).forEach { (name, v) ->
                if (!Regex("[a-z0-9_.]{1,40}").matches(name)) fail("Landmark name '$name' takes a-z, 0-9, _ and . (up to 40).")
                val pt = ((v as? JsonPrimitive)?.takeIf { it.isString }?.let { p.copy(landmarks = marks).point(it.content, "set.$name") }
                    ?: (v as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull }?.takeIf { it.size == 2 && it.all { f -> f != null && f.isFinite() && abs(f) <= Limits.MAX_COORD } }?.let { it[0]!! to it[1]!! })
                    ?: fail("set.$name must be [x, y] or a named point.")
                marks = marks + (name to listOf(pt.first, pt.second))
            }
        }
        if (marks.size > MAX_LANDMARKS) fail("A drawing keeps at most $MAX_LANDMARKS landmarks.")
        if (marks != p.landmarks) muse.commit(this, "drawing_landmarks", p, p.copy(landmarks = marks))
        buildJsonObject {
            putJsonObject("landmarks") { marks.forEach { (k, v) -> putJsonArray(k) { add(v[0].roundToInt()); add(v[1].roundToInt()) } } }
            putJsonArray("anchors") { canvasAnchors(1, 1).keys.forEach { add(it) } }
        }
    },
    Tool("projects_watch", "Watch a project: from now on every change you make to it returns a small picture of the result (as if returnPreview were true), so you see each step without asking. on: false stops. returnPreview: false on a call skips that one picture.", true,
        objectSchema(projectId, "on" to sBool("true (default) to watch, false to stop."), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val on = a.opt("on") { bool(it) } ?: true
        if (on) muse.watching += p.id else muse.watching -= p.id
        buildJsonObject { put("watching", on); put("projectId", p.id) }
    },
    Tool("projects_batch", "Run many changes in one call: each op is {tool, args}, run in order (projectId is filled in when an op leaves it out). On an agent's call the whole batch is one undoable step. Stops at the first error unless stopOnError is false. Use it to lay down many strokes, fills or shapes at once.", false,
        objectSchema(projectId, "ops" to buildJsonObject {
            put("type", "array"); put("description", "The changes, at most ${Limits.MAX_BATCH}: [{\"tool\": \"drawing_draw_stroke\", \"args\": {...}}, ...].")
            putJsonObject("items") { put("type", "object"); putJsonObject("properties") { put("tool", sStr("Tool name.")); putJsonObject("args") { put("type", "object") } }; putJsonArray("required") { add("tool") } }
        }, "stopOnError" to sBool("Stop at the first failing op (default true)."), required = listOf("projectId", "ops"))) { a ->
        val pid = anyProject(a).id
        val ops = a.array("ops")
        if (ops.isEmpty() || ops.size > Limits.MAX_BATCH) fail("'ops' takes 1 to ${Limits.MAX_BATCH} changes.")
        val stop = a.opt("stopOnError") { bool(it) } ?: true
        val own = actor.isAgent && runCatching { muse.beginTransaction(actor, "batch of ${ops.size}") }.isSuccess
        var done = 0
        val results = try {
            buildJsonArray {
                for ((i, op) in ops.withIndex()) {
                    val o = op as? JsonObject ?: fail("ops[$i] must be {tool, args}.")
                    val name = (o["tool"] as? JsonPrimitive)?.contentOrNull ?: fail("ops[$i].tool must be a tool name.")
                    if (name == "projects_batch") fail("ops[$i]: a batch cannot hold another batch.")
                    val args0 = (o["args"] ?: JsonObject(emptyMap())) as? JsonObject ?: fail("ops[$i].args must be an object.")
                    val allowed = muse.tools.firstOrNull { it.name == name }?.allowedKeys.orEmpty()
                    val args = if ("projectId" in allowed && "projectId" !in args0) JsonObject(args0 + ("projectId" to JsonPrimitive(pid))) else args0
                    val r = muse.call(name, JsonObject(args - "returnPreview"), actor)
                    r["changed"]?.jsonArray?.forEach { changed += it.jsonPrimitive.content }
                    val ok = r["ok"]?.jsonPrimitive?.boolean == true
                    addJsonObject { put("tool", name); put("ok", ok); if (ok) put("result", r["result"]!!) else put("error", r["error"]!!) }
                    if (ok) done++ else if (stop) break
                }
            }
        } finally { if (own) muse.endTransaction(actor) }
        projectId = pid
        buildJsonObject { put("done", done); put("of", ops.size); put("results", results) }
    },
    Tool("drawing_set_references", "Set the reference pictures a drawing shows beside its canvas (image asset ids, at most 8; [] removes them). They help while drawing and are never part of the artwork or its exports.", false,
        objectSchema(projectId, "assetIds" to buildJsonObject { put("type", "array"); put("description", "Image asset ids (assets_search), in tab order."); putJsonObject("items") { put("type", "string") } },
            required = listOf("projectId", "assetIds"))) { a ->
        val p = drawing(a)
        val ids = a.array("assetIds").map { e -> ((e as? JsonPrimitive)?.contentOrNull ?: fail("'assetIds' holds asset ids.")).also { id -> muse.assets.get(id)?.takeIf { it.type == "image" } ?: fail("No image asset '$id'.") } }.distinct()
        if (ids.size > 8) fail("At most 8 reference pictures.")
        muse.commit(this, "drawing_set_references", p, p.copy(references = ids))
        buildJsonObject { put("references", ids.size) }
    },
    Tool("drawing_set_guides", "Keep a ruler and/or symmetry on a drawing (the app snaps and mirrors strokes with them; they never print). ruler: {type straight (parallel lines) | circle (concentric) | ellipse | radial (focus lines) | perspective, x1, y1, x2, y2 (straight: two points on the line; circle: centre and a point on the edge; ellipse: centre and the end of the long axis, plus squash 0.05-1, the short axis's share; radial: x1, y1 the centre), vanish: [[x, y], ...] 1-3 vanishing points for perspective}; symmetry as in drawing_draw_stroke. null removes one; leave it out to keep it.", false,
        objectSchema(projectId, "ruler" to buildJsonObject { put("type", listOf("object", "null").let { t -> JsonArray(t.map(::JsonPrimitive)) }); put("description", "The ruler, or null.") },
            "symmetry" to buildJsonObject { put("type", listOf("object", "null").let { t -> JsonArray(t.map(::JsonPrimitive)) }); put("description", "The symmetry, or null.") },
            required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val g = p.guides ?: DrawingGuides()
        val m = Limits.MAX_COORD
        val ruler = if (!a.given("ruler")) g.ruler else if (!a.has("ruler")) null else Args(a.obj("ruler")).let { r ->
            val type = r.opt("type") { choice(it, listOf("straight", "circle", "ellipse", "radial", "perspective")) } ?: "straight"
            val vanish = if (type == "perspective") r.points("vanish").chunked(3).flatMap { it.take(2) }.also { if (it.size !in 2..6) fail("'vanish' takes 1 to 3 points.") } else emptyList()
            fun c(k: String) = r.opt(k) { float(it, -m, m) } ?: if (type == "perspective" || (type == "radial" && k.endsWith("2"))) 0f else fail("The ruler needs $k.")
            val squash = if (type == "ellipse") r.opt("squash") { float(it, 0.05f, 1f) } ?: 0.5f else 1f
            Ruler(type == "circle" || type == "ellipse", c("x1"), c("y1"), c("x2"), c("y2"), vanish, radial = type == "radial", squash = squash)
        }
        val sym = if (!a.given("symmetry")) g.symmetry else if (!a.has("symmetry")) null else a.symmetry(p)
        val n = DrawingGuides(ruler, sym).takeIf { it.ruler != null || it.symmetry != null }
        muse.commit(this, "drawing_set_guides", p, p.copy(guides = n))
        buildJsonObject { put("ruler", ruler != null); put("symmetry", sym != null) }
    },
    Tool("drawing_create_folder", "Put drawing layers in a new folder. They are gathered where the topmost of them is, keeping their order.", false,
        objectSchema(projectId, "layerIds" to buildJsonObject { put("type", "array"); put("description", "The layers to put in it."); putJsonObject("items") { put("type", "string") } },
            "name" to sStr("Folder name."), required = listOf("projectId", "layerIds"))) { a ->
        val p = drawing(a)
        val ids = a.array("layerIds").map { (it as? JsonPrimitive)?.contentOrNull ?: fail("'layerIds' holds layer ids.") }.toSet()
        if (ids.isEmpty()) fail("Give at least one layer.")
        ids.forEach { p.layer(it) }
        if (p.folders.size >= Limits.MAX_LAYERS) fail("Too many folders.")
        val f = LayerFolder(muse.newId(), a.opt("name") { name(it) } ?: "Folder ${p.folders.size + 1}")
        val block = p.layers.filter { it.id in ids }
        val after = p.copy(folders = p.folders + f).let { q -> q.copy(layers = q.placed(block, f.id, q.underTop(ids))) }.tidy()
        muse.commit(this, "drawing_create_folder", p, after)
        buildJsonObject { put("folderId", f.id) }
    },
    Tool("drawing_update_folder", "Change a drawing layer folder: name, visibility, opacity (multiplies its layers'), lock (locks all its layers) or collapsed (in the layers panel).", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), "name" to sStr("New name."), "visible" to sBool("Show or hide all its layers."), opacity,
            "locked" to sBool("Lock all its layers."), "collapsed" to sBool("Fold it shut in the layers panel."), required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        val n = f.copy(name = a.opt("name") { name(it) } ?: f.name, visible = a.opt("visible") { bool(it) } ?: f.visible, opacity = a.opt("opacity") { float(it, 0f, 1f) } ?: f.opacity,
            locked = a.opt("locked") { bool(it) } ?: f.locked, collapsed = a.opt("collapsed") { bool(it) } ?: f.collapsed)
        muse.commit(this, "drawing_update_folder", p, p.copy(folders = p.folders.map { if (it.id == f.id) n else it }))
        buildJsonObject { put("folderId", f.id) }
    },
    Tool("drawing_move_to_folder", "Move a drawing layer into a folder (to its top), or out of its folder (to just above it) with folderId null.", false,
        objectSchema(projectId, layerId, "folderId" to buildJsonObject { put("type", listOf("string", "null").let { t -> JsonArray(t.map(::JsonPrimitive)) }); put("description", "Target folder, or null to take it out.") },
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val target = a.opt("folderId") { p.folder(str(it)) }
        val from = target ?: p.folderOf(l) ?: fail("Layer '${l.id}' is not in a folder.")
        // into a folder: on top of its layers; out of one: right above it (or where it is, if it was alone)
        val rest = p.layers - l
        val under = rest.indexOfLast { it.folder == from.id }.let { if (it < 0) p.layers.indexOf(l) else it + 1 }
        val after = p.copy(layers = p.placed(listOf(l), target?.id, under)).tidy()
        muse.commit(this, "drawing_move_to_folder", p, after)
        buildJsonObject { put("layerId", l.id); target?.let { put("folderId", it.id) } }
    },
    Tool("drawing_reorder_folder", "Move a whole drawing layer folder in the stack: index = how many other layers end up below it.", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), "index" to sInt("Layers below it, 0 = bottom.", 0, Limits.MAX_LAYERS), required = listOf("projectId", "folderId", "index"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        muse.commit(this, "drawing_reorder_folder", p, p.copy(layers = p.placed(p.members(f), f.id, a.int("index", 0, Limits.MAX_LAYERS))))
        buildJsonObject { put("folderId", f.id) }
    },
    Tool("drawing_ungroup_folder", "Remove a drawing layer folder but keep its layers where they are.", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        // the folder's look is kept by folding it into its layers
        val after = p.copy(layers = p.layers.map { if (it.folder == f.id) it.copy(folder = null, visible = p.shown(it), opacity = p.opacityOf(it), locked = it.locked || f.locked) else it }).tidy()
        muse.commit(this, "drawing_ungroup_folder", p, after)
        buildJsonObject { put("ungrouped", f.id) }
    },
    Tool("drawing_delete_folder", "Delete a drawing layer folder and all its layers (undoable). A drawing keeps at least one layer.", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        val gone = p.members(f)
        gone.forEach { p.editable(it.id) }
        if (gone.size == p.layers.size) fail("A drawing must keep at least one layer; add one outside the folder first.")
        muse.commit(this, "drawing_delete_folder", p, p.copy(layers = p.layers - gone.toSet()).tidy())
        buildJsonObject { put("deleted", f.id); put("layers", gone.size) }
    },
    Tool("drawing_duplicate_folder", "Copy a drawing layer folder with all its layers; the copy goes right above it.", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        val src = p.members(f)
        checkLayerRoom(p.layers.size + src.size - 1)
        val c = f.copy(id = muse.newId(), name = "${f.name} copy".take(100))
        val copies = src.map { l -> l.copy(id = muse.newId(), folder = c.id, strokes = l.strokes.map { it.copy(id = muse.newId()) }, balloons = l.balloons.map { it.copy(id = muse.newId()) }, panels = l.panels.map { it.copy(id = muse.newId()) }) }
        val top = p.layers.indexOf(src.last())
        muse.commit(this, "drawing_duplicate_folder", p, p.copy(layers = p.layers.take(top + 1) + copies + p.layers.drop(top + 1), folders = p.folders + c))
        buildJsonObject { put("folderId", c.id); putJsonArray("layerIds") { copies.forEach { add(it.id) } } }
    },
    Tool("drawing_transform_folder", "Group transform: move, scale, turn and/or mirror every layer in a drawing folder together, around the centre of all their content unless pivotX/pivotY are given.", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), *transformProps, required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        val members = p.members(f).onEach { p.editable(it.id) }
        muse.commit(this, "drawing_transform_folder", p, p.transformedTogether(members, a) { "Folder '${f.name}' is empty; nothing to transform." })
        buildJsonObject { put("folderId", f.id); put("layers", members.size) }
    },
    Tool("drawing_transform_layers", "Multi-layer transform: move, scale, turn and/or mirror several drawing layers together, around the centre of all their content unless pivotX/pivotY are given. One undo step.", false,
        objectSchema(projectId, "layerIds" to buildJsonObject { put("type", "array"); put("description", "The layers, at least one."); putJsonObject("items") { put("type", "string") } },
            *transformProps, required = listOf("projectId", "layerIds"))) { a ->
        val p = drawing(a)
        val ids = a.array("layerIds").map { (it as? JsonPrimitive)?.contentOrNull ?: fail("'layerIds' holds layer ids.") }.distinct().ifEmpty { fail("Give at least one layer.") }
        val members = ids.map { p.editable(it) }
        muse.commit(this, "drawing_transform_layers", p, p.transformedTogether(members, a) { "Those layers are empty; nothing to transform." })
        buildJsonObject { put("layers", members.size) }
    },
    Tool("drawing_set_layer_tone", "Tone adjustment on a drawing layer's pixels, non-destructive: levels, curves (master and per channel), and a gradient map (recolour by brightness). Give only what changes; reset removes it all.", false,
        objectSchema(projectId, layerId,
            "curve" to curveProp("Master curve on R, G and B"), "red" to curveProp("Red curve"), "green" to curveProp("Green curve"), "blue" to curveProp("Blue curve"),
            "inBlack" to sNum("Levels: input black point 0-1.", 0, 1), "inWhite" to sNum("Levels: input white point 0-1.", 0, 1), "gamma" to sNum("Levels: mid-tones, 0.1-10 (>1 brighter).", 0.1, 10),
            "outBlack" to sNum("Levels: output black 0-1.", 0, 1), "outWhite" to sNum("Levels: output white 0-1.", 0, 1),
            "gradientMap" to buildJsonObject { put("type", "array"); put("description", "Colours from dark to light (2-8); [] removes the map."); putJsonObject("items") { put("type", "string") } },
            "gradientAmount" to sNum("How much of the gradient map shows, 0-1.", 0, 1),
            "reset" to sBool("Remove the whole tone adjustment."), required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        val t0 = if (a.opt("reset") { bool(it) } == true) Tone() else l.tone ?: Tone()
        fun curve(k: String, old: List<Float>) = a.opt(k) { v ->
            val pts = array(v).flatMap { e -> (e as? JsonArray)?.takeIf { it.size == 2 }?.map { (it as? JsonPrimitive)?.floatOrNull ?: fail("'$k' takes [x, y] points.") } ?: fail("'$k' takes [x, y] points.") }
            if (pts.isNotEmpty() && (pts.size !in 4..32 || pts.any { it !in 0f..1f })) fail("'$k' takes 2 to 16 points [x, y] in 0..1.")
            pts.chunked(2).sortedBy { it[0] }.distinctBy { it[0] }.flatten().also { if (it.size < pts.size) fail("'$k' has two points at the same x.") }
        } ?: old
        val lv = t0.levels.let { o -> Levels(a.opt("inBlack") { float(it, 0f, 1f) } ?: o.inBlack, a.opt("inWhite") { float(it, 0f, 1f) } ?: o.inWhite,
            a.opt("gamma") { float(it, 0.1f, 10f) } ?: o.gamma, a.opt("outBlack") { float(it, 0f, 1f) } ?: o.outBlack, a.opt("outWhite") { float(it, 0f, 1f) } ?: o.outWhite) }
        if (lv.inWhite <= lv.inBlack) fail("The input white point must be above the black point.")
        val map = a.opt("gradientMap") { v -> array(v).map { e -> (e as? JsonPrimitive)?.contentOrNull?.let(::normalizeColor) ?: fail("'gradientMap' takes colours like #RRGGBB.") }.also { if (it.isNotEmpty() && it.size !in 2..8) fail("'gradientMap' takes 2 to 8 colours.") } } ?: t0.gradient
        val t = Tone(curve("curve", t0.curve), curve("red", t0.red), curve("green", t0.green), curve("blue", t0.blue), lv, map, a.opt("gradientAmount") { float(it, 0f, 1f) } ?: t0.gradientAmount)
        muse.commit(this, "drawing_set_layer_tone", p, p.withLayer(l.copy(tone = t.takeUnless { it.identity })))
        buildJsonObject { put("layerId", l.id); put("tone", !t.identity) }
    },
    Tool("drawing_set_layer_mask", "Non-destructive layer mask: hide parts of a drawing layer without erasing them. action add (fill reveal: all shows; hide: nothing shows until painted back), remove (the layer shows whole again), apply (bake it in: hidden parts are really removed and the layer becomes a picture). Without action: turn it off/on (enabled) or swap what shows (invert). Paint the mask with target mask on drawing_draw_stroke, drawing_gradient, drawing_fill (lasso) and drawing_selection (fill / delete).", false,
        objectSchema(projectId, layerId, "action" to sEnum("What to do; leave out to only change enabled / invert.", "add", "remove", "apply"),
            "fill" to sEnum("With add: reveal (default) or hide.", "reveal", "hide"), "enabled" to sBool("Use the mask (true) or show the layer whole for now."),
            "invert" to sBool("The mask's paint shows the layer instead of hiding it."), required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.editable(a.str("layerId"))
        val n = when (a.opt("action") { choice(it, listOf("add", "remove", "apply")) }) {
            "add" -> {
                if (l.mask != null) fail("Layer '${l.name}' already has a mask.")
                val hide = (a.opt("fill") { choice(it, listOf("reveal", "hide")) } ?: "reveal") == "hide"
                l.copy(mask = LayerMask(if (hide) listOf(Stroke(muse.newId(), listOf(0f, 0f, 1f), "#FF000000", 1f, brush = "selection", at = muse.clock())) else emptyList()))
            }
            "remove" -> l.copy(mask = null).also { if (l.mask == null) fail("Layer '${l.name}' has no mask.") }
            "apply" -> {
                if (l.mask == null) fail("Layer '${l.name}' has no mask.")
                val alone = p.copy(background = "#00000000", layers = listOf(l.copy(visible = true, opacity = 1f, blend = "normal", clip = false, folder = null)), folders = emptyList())
                val png = muse.platform.render(alone, min(max(p.width, p.height), Limits.MAX_PICTURE))
                val asset = muse.assets.add(muse.newId(), "${p.name} – ${l.name} (masked)".take(100), png.bytes, "image/png", png.width, png.height, p.id, muse.clock(), hidden = true)
                l.copy(strokes = emptyList(), balloons = emptyList(), panels = emptyList(), vector = false, mask = null, adjust = null, blur = 0f, tone = null, image = PlacedImage(asset.id, 0f, 0f, p.width.toFloat(), p.height.toFloat()))
            }
            else -> {
                val m = l.mask ?: fail("Layer '${l.name}' has no mask; add one with action add.")
                if (!a.has("enabled") && !a.has("invert")) fail("Give action, enabled or invert.")
                l.copy(mask = m.copy(enabled = a.opt("enabled") { bool(it) } ?: m.enabled, invert = a.opt("invert") { bool(it) } ?: m.invert))
            }
        }
        muse.commit(this, "drawing_set_layer_mask", p, p.withLayer(n))
        buildJsonObject { put("layerId", l.id); put("mask", n.mask != null) }
    },
    Tool("drawing_merge_folder", "Flatten a drawing folder into one picture layer, with the folder's name, visibility and opacity (strokes can no longer be changed one by one).", false,
        objectSchema(projectId, "folderId" to sStr("Folder id."), required = listOf("projectId", "folderId"))) { a ->
        val p = drawing(a)
        val f = p.folder(a.str("folderId"))
        val members = p.members(f).onEach { p.editable(it.id) }
        val flat = p.copy(background = "#00000000", layers = members.map { it.copy(folder = null) }, folders = emptyList())
        val png = muse.platform.render(flat, min(max(p.width, p.height), Limits.MAX_PICTURE))
        val asset = muse.assets.add(muse.newId(), "${p.name} – ${f.name} (merged)".take(100), png.bytes, "image/png", png.width, png.height, p.id, muse.clock(), hidden = true)
        val merged = DrawingLayer(muse.newId(), f.name, visible = f.visible, opacity = f.opacity, image = PlacedImage(asset.id, 0f, 0f, p.width.toFloat(), p.height.toFloat()))
        val at = p.layers.indexOf(members.first())
        val rest = p.layers - members.toSet()
        muse.commit(this, "drawing_merge_folder", p, p.copy(layers = rest.take(at) + merged + rest.drop(at)).tidy())
        buildJsonObject { put("layerId", merged.id) }
    },
    Tool("drawing_import_asset", "Place an image asset on a new drawing layer (for tracing or painting over). Default: fitted and centred.", false,
        objectSchema(projectId, "assetId" to sStr("Image asset id from assets_search."), "x" to coord("Left."), "y" to coord("Top."),
            "width" to size("Width in px."), "height" to size("Height in px."), "name" to sStr("Layer name."), required = listOf("projectId", "assetId"))) { a ->
        val p = drawing(a)
        checkLayerRoom(p.layers.size)
        val asset = muse.assets.get(a.str("assetId"))?.takeIf { it.type == "image" } ?: fail("No image asset '${a.str("assetId")}'.")
        val box = placeImage(a, asset, p.width, p.height, 1f)
        val l = DrawingLayer(muse.newId(), a.opt("name") { name(it) } ?: asset.name.take(100), image = PlacedImage(asset.id, box[0], box[1], box[2], box[3]))
        muse.commit(this, "drawing_import_asset", p, p.copy(layers = p.layers + l))
        buildJsonObject { put("layerId", l.id) }
    },
    // ------------------------------------------------ Comics: speech balloons and captions

    Tool("drawing_add_balloon", "Comics (manhwa/webtoon/manga): add a speech balloon, thought bubble, shout, whisper, caption box or bare text (SFX) with its text. The balloon fits its text unless a height is given. Point the tail at the speaker's mouth with tailX/tailY. Without layerId it goes on the drawing's top balloon layer (made when missing), above the art.", false,
        objectSchema(projectId, "text" to sStr("The words. New lines with \\n."), "x" to coord("Centre x."), "y" to coord("Centre y."), *balloonProps,
            "layerId" to sStr("Put it on this layer instead."), required = listOf("projectId", "text", "x", "y"))) { a ->
        val p0 = drawing(a)
        var p = p0
        // balloons sit above the art: the top layer when it already holds balloons, else a new "Balloons" layer on top
        val target = a.opt("layerId") { p.editable(str(it)) }
            ?: p.layers.last().takeIf { it.balloons.isNotEmpty() && !p.isLocked(it) }
            ?: DrawingLayer(muse.newId(), "Balloons").also { checkLayerRoom(p.layers.size); p = p.copy(layers = p.layers + it) }
        val b = balloon(a, Balloon(muse.newId(), "", 0f, 0f, (p.width * 0.4f).coerceIn(120f, 600f)), p)
        if (b.text.isBlank()) fail("'text' must not be empty.")
        muse.commit(this, "drawing_add_balloon", p0, p.withLayer(target.copy(balloons = target.balloons + b)))
        buildJsonObject { put("balloonId", b.id); put("layerId", target.id) }
    },
    Tool("drawing_update_balloon", "Change a comic balloon: its text, place, size, shape, tail, lettering or colours. tail=false removes the tail.", false,
        objectSchema(projectId, "balloonId" to sStr("From drawing_add_balloon or projects_get."), "text" to sStr("New words."), "x" to coord("Centre x."), "y" to coord("Centre y."),
            *balloonProps, "tail" to sBool("false removes the tail (set tailX/tailY to add one)."), required = listOf("projectId", "balloonId"))) { a ->
        val p = drawing(a)
        val (l, old) = p.balloon(a.str("balloonId"))
        p.editable(l.id)
        var b = balloon(a, old, p)
        if (a.opt("tail") { bool(it) } == false) b = b.copy(tailX = null, tailY = null)
        muse.commit(this, "drawing_update_balloon", p, p.withLayer(l.copy(balloons = l.balloons.map { if (it.id == b.id) b else it })))
        buildJsonObject { put("balloonId", b.id) }
    },
    Tool("drawing_delete_balloon", "Delete a comic balloon (undoable).", false,
        objectSchema(projectId, "balloonId" to sStr("Balloon id."), required = listOf("projectId", "balloonId"))) { a ->
        val p = drawing(a)
        val (l, b) = p.balloon(a.str("balloonId"))
        p.editable(l.id)
        muse.commit(this, "drawing_delete_balloon", p, p.withLayer(l.copy(balloons = l.balloons - b)))
        buildJsonObject { put("deleted", b.id) }
    },
    Tool("drawing_panels", "Comics: panel borders (frames). layout lays out rows × cols panels on a layer, replacing that layer's panels (webtoon: cols 1 and a big gutter); divide cuts a panel in two along a line, leaving a gutter; update changes a panel's border; delete removes one. Without layerId, layout makes a new \"Panels\" layer on top. Clip art to a panel with drawing_update_layer inPanel.", false,
        objectSchema(projectId, "action" to sEnum("layout, divide, update or delete.", "layout", "divide", "update", "delete"),
            "layerId" to sStr("layout: the layer to hold the panels."), "panelId" to sStr("divide / update / delete: which panel."),
            "rows" to sInt("layout: rows, default 3.", 1, 12), "cols" to sInt("layout: columns, default 2.", 1, 6),
            "margin" to sNum("layout: space round the edge in px, default 4% of the narrow side.", 0, Limits.MAX_CANVAS),
            "gutter" to sNum("layout / divide: gap between panels in px, default 2% of the narrow side.", 0, Limits.MAX_CANVAS),
            "x1" to coord("divide: a point on the cut line."), "y1" to coord("divide."), "x2" to coord("divide: another point on it."), "y2" to coord("divide."),
            "border" to sNum("Border width in px, 0 = none; default 6.", 0, 60), "color" to sColor("Border colour."),
            required = listOf("projectId", "action"))) { a ->
        val p0 = drawing(a)
        var p = p0
        val short = min(p.width, p.height).toFloat()
        val border = a.opt("border") { float(it, 0f, 60f) }
        val color = a.opt("color") { color(it) }
        when (val action = a.choice("action", listOf("layout", "divide", "update", "delete"))) {
            "layout" -> {
                val target = a.opt("layerId") { p.editable(str(it)) } ?: DrawingLayer(muse.newId(), "Panels").also { checkLayerRoom(p.layers.size); p = p.copy(layers = p.layers + it) }
                val shapes = panelGrid(p.width, p.height, a.opt("rows") { int(it, 1, 12) } ?: 3, a.opt("cols") { int(it, 1, 6) } ?: 2,
                    a.opt("margin") { float(it, 0f, short / 3) } ?: (short * 0.04f), a.opt("gutter") { float(it, 0f, short / 3) } ?: (short * 0.02f))
                val panels = shapes.map { Panel(muse.newId(), it, border ?: 6f, color ?: "#FF111111") }
                muse.commit(this, "drawing_panels", p0, p.withLayer(target.copy(panels = panels)))
                buildJsonObject { put("layerId", target.id); putJsonArray("panelIds") { panels.forEach { add(it.id) } } }
            }
            else -> {
                val (l, old) = p.panel(a.str("panelId"))
                p.editable(l.id)
                val now = when (action) {
                    "delete" -> l.panels - old
                    "update" -> l.panels.map { if (it.id == old.id) it.copy(border = border ?: it.border, color = color ?: it.color) else it }
                    else -> {
                        val (first, second) = dividePanel(old.points, a.float("x1", -Limits.MAX_COORD, Limits.MAX_COORD), a.float("y1", -Limits.MAX_COORD, Limits.MAX_COORD),
                            a.float("x2", -Limits.MAX_COORD, Limits.MAX_COORD), a.float("y2", -Limits.MAX_COORD, Limits.MAX_COORD), a.opt("gutter") { float(it, 0f, short / 3) } ?: (short * 0.02f))
                            ?: fail("That line does not cut panel '${old.id}' in two (or the gutter is wider than one side).")
                        l.panels.flatMap { if (it.id == old.id) listOf(it.copy(points = first), it.copy(id = muse.newId(), points = second)) else listOf(it) }
                    }
                }
                // layers clipped to a deleted panel show everywhere again
                val layers = p.layers.map { if (it.id == l.id) it.copy(panels = now) else it }.map { if (action == "delete" && it.inPanel == old.id) it.copy(inPanel = null) else it }
                muse.commit(this, "drawing_panels", p0, p.copy(layers = layers))
                buildJsonObject { put("layerId", l.id); putJsonArray("panelIds") { now.forEach { add(it.id) } } }
            }
        }
    },
    Tool("drawing_set_series", "Comics: name the series this drawing belongs to and its episode (or page) number, so Home groups the episodes. series \"\" takes it out.", false,
        objectSchema(projectId, "series" to sStr("Series name."), "episode" to sInt("Episode or page number.", 0, 100000), required = listOf("projectId", "series"))) { a ->
        val p = drawing(a)
        val series = a.str("series", 100).trim().ifEmpty { null }
        val n = p.copy(series = series, episode = if (series == null) null else a.opt("episode") { int(it, 0, 100000) } ?: p.episode)
        muse.commit(this, "drawing_set_series", p, n)
        buildJsonObject { put("series", series ?: ""); n.episode?.let { put("episode", it) } }
    },
    Tool("drawing_publish_to_library", "Render a drawing (or one of its layers, transparent) to PNG and add it to the Asset Library so Creative Studio can use it.", false,
        objectSchema(projectId, "layerId" to sStr("Only this layer, on a transparent background. Omit for the whole artwork."), "name" to sStr("Asset name."),
            required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val lid = a.opt("layerId") { str(it) }?.also { p.layer(it) }
        val png = muse.platform.render(p, min(max(p.width, p.height), Limits.MAX_PICTURE), lid)
        val asset = muse.assets.add(muse.newId(), a.opt("name") { name(it) } ?: p.name, png.bytes, "image/png", png.width, png.height, p.id, muse.clock())
        museJson.encodeToJsonElement(Asset.serializer(), asset)
    },

    // ------------------------------------------------ Creative Studio (design)
    Tool("canvas_presets_list", "List the named canvas sizes for studio_create_design_project, studio_create_video_project and studio_resize_canvas: social posts and stories, thumbnails, covers, and print sizes at 300 dpi with bleed. Each comes with its bleed and safe-area guides.", true,
        objectSchema()) {
        buildJsonObject {
            putJsonArray("presets") {
                CANVAS_PRESETS.forEach { c -> addJsonObject {
                    put("id", c.id); put("name", c.name); put("group", c.group); put("width", c.width); put("height", c.height)
                    c.guides?.let { put("guides", museJson.encodeToJsonElement(LayoutGuides.serializer(), it)) }
                } }
            }
        }
    },
    Tool("studio_create_design_project", "Create a design (poster, thumbnail) project.", false,
        objectSchema("name" to sStr("Project name."), *presetOrSize, required = listOf("name"))) { a ->
        val (w, h) = a.canvasSize()
        val p = DesignProject(muse.newId(), a.name(), w, h, a.opt("background") { color(it) } ?: "#FFFFFFFF", guides = a.presetGuides())
        muse.commit(this, "studio_create_design_project", null, p)
        buildJsonObject { put("projectId", p.id); put("width", w); put("height", h) }
    },
    Tool("studio_add_text_layer", "Add a text layer on top. Text wraps inside 'width'. Defaults: x/y at 10%, width 80% of the canvas.", false,
        objectSchema(projectId, "text" to sStr("The text; \\n starts a new line."), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Wrap width."),
            "fontSize" to sNum("Font size in px, default 64.", 1, 1000), "color" to sColor("Text color, default near-black."), "bold" to sBool("Bold."),
            "align" to sEnum("Alignment inside the width.", "start", "center", "end"), *textStyle, *timingProps, "name" to sStr("Layer name."),
            required = listOf("projectId", "text"))) { a ->
        val p = layered(a)
        checkLayerRoom(p.layers.size)
        val text = a.str("text", Limits.MAX_TEXT)
        val fs = a.opt("fontSize") { float(it, 1f, 1000f) } ?: 64f
        val ls = a.opt("lineSpacing") { float(it, 0.5f, 3f) } ?: 1f
        val l = TextLayer(muse.newId(), a.opt("name") { name(it) } ?: text.lineSequence().first().take(30).ifBlank { "Text" },
            a.opt("x") { float(it, -Limits.MAX_COORD, Limits.MAX_COORD) } ?: p.width * 0.1f,
            a.opt("y") { float(it, -Limits.MAX_COORD, Limits.MAX_COORD) } ?: p.height * 0.1f,
            a.opt("width") { float(it, 1f, Limits.MAX_COORD) } ?: p.width * 0.8f,
            textHeight(text, fs, ls), text, fs, a.opt("color") { color(it) } ?: "#FF111111", a.opt("bold") { bool(it) } ?: false,
            a.opt("align") { choice(it, listOf("start", "center", "end")) } ?: "start",
            a.opt("font") { choice(it, FONTS) } ?: "sans", ls, a.opt("shadow") { bool(it) } ?: false).let { textStyled(it, a) }
        muse.commit(this, "studio_add_text_layer", p, p.added(l, a))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_add_shape_layer", "Add a shape layer on top: rect, ellipse, triangle, diamond, polygon (sides), star (sides = points, inner = inner radius), arrow and cross (inner = thickness), heart, or path (your own outline through 'points', smoothed into curves unless smooth=false). Defaults: centred, 40% of the canvas; a path keeps where its points are.", false,
        objectSchema(projectId, "shape" to sEnum("Shape.", *SHAPES.toTypedArray()), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Width."), "height" to size("Height."),
            "sides" to sInt("polygon: corners; star: points. Default 5.", 3, MAX_SIDES), "inner" to sNum("star: inner radius share; arrow / cross: thickness share. Default 0.45.", 0.1, 0.9),
            "points" to pointsSchema("path: the outline, [[x, y], ...] in canvas px, at least 3 points (closed automatically)."), "smooth" to sBool("path: fit smooth curves through the points (default true)."),
            "fill" to sColor("Fill color; use #00000000 for none."), "cornerRadius" to sNum("Rounded corners (rect).", 0, Limits.MAX_COORD),
            "strokeColor" to sColor("Outline color."), "strokeWidth" to sNum("Outline width, 0 = none.", 0, 1000), *gradientProps, *timingProps, "name" to sStr("Layer name."),
            required = listOf("projectId", "shape"))) { a ->
        val p = layered(a)
        checkLayerRoom(p.layers.size)
        val m = Limits.MAX_COORD
        val shape = a.choice("shape", SHAPES)
        if (a.has("points") != (shape == "path")) fail(if (shape == "path") "A path shape needs 'points', its outline." else "'points' is for shape path.")
        val traced = if (shape == "path") a.points().also { if (it.size < 9) fail("'points' needs at least 3 points.") }.let { pathShape(it, a.opt("smooth") { bool(it) } ?: true) } else null
        val w = a.opt("width") { float(it, 1f, m) } ?: traced?.first?.get(2) ?: (p.width * 0.4f)
        val h = a.opt("height") { float(it, 1f, m) } ?: traced?.first?.get(3) ?: (p.height * 0.4f)
        val l = ShapeLayer(muse.newId(), a.opt("name") { name(it) } ?: shape,
            a.opt("x") { float(it, -m, m) } ?: traced?.first?.get(0) ?: ((p.width - w) / 2), a.opt("y") { float(it, -m, m) } ?: traced?.first?.get(1) ?: ((p.height - h) / 2), w, h, shape,
            a.opt("fill") { color(it) } ?: "#FF4F8CFF", a.opt("cornerRadius") { float(it, 0f, m) } ?: 0f,
            a.opt("strokeColor") { color(it) } ?: "#FF000000", a.opt("strokeWidth") { float(it, 0f, 1000f) } ?: 0f,
            a.opt("gradient") { color(it) }, a.opt("gradientAngle") { float(it, -360f, 360f) } ?: 90f,
            sides = a.opt("sides") { int(it, 3, MAX_SIDES) } ?: 5, inner = a.opt("inner") { float(it, 0.1f, 0.9f) } ?: 0.45f, path = traced?.second)
        muse.commit(this, "studio_add_shape_layer", p, p.added(l, a))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_add_image_layer", "Add an image asset (imported photo or published drawing) as a layer on top. Default: fitted in 60% of the canvas, centred, aspect kept.", false,
        objectSchema(projectId, "assetId" to sStr("Image asset id from assets_search."), "x" to coord("Left."), "y" to coord("Top."),
            "width" to size("Width."), "height" to size("Height."), cropProp, *timingProps, "name" to sStr("Layer name."), required = listOf("projectId", "assetId"))) { a ->
        val p = layered(a)
        checkLayerRoom(p.layers.size)
        val asset = muse.assets.get(a.str("assetId"))?.takeIf { it.type == "image" } ?: fail("No image asset '${a.str("assetId")}'.")
        val crop = if (a.has("crop")) a.crop() else null
        val b = placeImage(a, asset.croppedSize(crop), p.width, p.height, 0.6f)
        val l = ImageLayer(muse.newId(), a.opt("name") { name(it) } ?: asset.name.take(100), b[0], b[1], b[2], b[3], asset.id, crop)
        muse.commit(this, "studio_add_image_layer", p, p.added(l, a))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_update_layer", "Move, resize, rotate or restyle a design layer. Give only what changes. text, fontSize, color, bold, align, font, lineSpacing, shadow apply to text layers; fill, cornerRadius, strokeColor, strokeWidth, gradient, gradientAngle, removeGradient to shapes; crop, brightness, contrast, saturation to images; blend to any layer of a design project.", false,
        objectSchema(projectId, layerId, "name" to sStr("Name."), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Width."), "height" to size("Height."),
            "rotation" to sNum("Degrees clockwise around the centre.", -3600, 3600), opacity, "visible" to sBool("Show or hide."),
            "text" to sStr("Text."), "fontSize" to sNum("Font size in px.", 1, 1000), "color" to sColor("Text color."), "bold" to sBool("Bold."),
            "align" to sEnum("Alignment.", "start", "center", "end"),
            "fill" to sColor("Shape fill."), "cornerRadius" to sNum("Rounded corners.", 0, Limits.MAX_COORD),
            "shape" to sEnum("Shapes: change the kind (path only for a layer that has one).", *SHAPES.toTypedArray()),
            "sides" to sInt("Shapes: polygon corners / star points.", 3, MAX_SIDES), "inner" to sNum("Shapes: star inner radius, arrow / cross thickness.", 0.1, 0.9),
            "strokeColor" to sColor("Shape outline color."), "strokeWidth" to sNum("Shape outline width.", 0, 1000),
            *textStyle, *gradientProps, "removeGradient" to sBool("Make the fill flat again."), cropProp, *adjustProps,
            "blend" to sEnum("How the layer mixes with what is under it (design projects only).", *BLENDS.toTypedArray()), *timingProps,
            "fit" to sEnum("Video layers: fill the box (cut the overflow) or fit inside it.", *FITS.toTypedArray()),
            "volume" to sNum("Video layers: 0 = silent, 1 = original.", 0, 2),
            "trimStartMs" to ms("Video layers: where in the source to start."), "trimEndMs" to ms("Video layers: where in the source to stop."),
            required = listOf("projectId", "layerId"))) { a ->
        val p = layered(a)
        val l = p.layer(a.str("layerId"))
        val m = Limits.MAX_COORD
        val textKeys = TEXT_KEYS
        val shapeKeys = listOf("fill", "cornerRadius", "strokeColor", "strokeWidth", "gradient", "gradientAngle", "removeGradient", "shape", "sides", "inner")
        if (l !is ImageLayer && l !is VideoLayer && a.has("crop")) fail("'crop' only applies to image and video layers.")
        if (l !is ImageLayer) ADJUST_KEYS.firstOrNull { a.has(it) }?.let { fail("'$it' only applies to image layers.") }
        if (l !is VideoLayer) listOf("fit", "volume", "trimStartMs", "trimEndMs").firstOrNull { a.has(it) }?.let { fail("'$it' only applies to video layers.") }
        if (l is VideoLayer && a.has("endMs")) fail("A video layer ends when its video does: trim it or change its speed instead of 'endMs'.")
        if (a.has("blend") && p is VideoProject) fail("Blend modes work in design projects only; video overlays always draw normally.")
        if (l !is TextLayer) textKeys.firstOrNull { a.has(it) }?.let { fail("'$it' only applies to text layers; '${l.id}' is ${l.javaClass.simpleName}.") }
        if (l !is ShapeLayer) shapeKeys.firstOrNull { a.has(it) }?.let { fail("'$it' only applies to shape layers; '${l.id}' is ${l.javaClass.simpleName}.") }
        var n = l.withCommon(
            name = a.opt("name") { name(it) } ?: l.name,
            x = a.opt("x") { float(it, -m, m) } ?: l.x, y = a.opt("y") { float(it, -m, m) } ?: l.y,
            width = a.opt("width") { float(it, 1f, m) } ?: l.width, height = a.opt("height") { float(it, 1f, m) } ?: l.height,
            rotation = a.opt("rotation") { float(it, -3600f, 3600f) } ?: l.rotation,
            visible = a.opt("visible") { bool(it) } ?: l.visible, opacity = a.opt("opacity") { float(it, 0f, 1f) } ?: l.opacity,
        )
        if (n is TextLayer) {
            val text = a.opt("text") { str(it, Limits.MAX_TEXT) } ?: n.text
            val fs = a.opt("fontSize") { float(it, 1f, 1000f) } ?: n.fontSize
            val ls = a.opt("lineSpacing") { float(it, 0.5f, 3f) } ?: n.lineSpacing
            n = n.copy(text = text, fontSize = fs, color = a.opt("color") { color(it) } ?: n.color, bold = a.opt("bold") { bool(it) } ?: n.bold,
                align = a.opt("align") { choice(it, listOf("start", "center", "end")) } ?: n.align,
                font = a.opt("font") { choice(it, FONTS) } ?: n.font, lineSpacing = ls, shadow = a.opt("shadow") { bool(it) } ?: n.shadow,
                height = if (a.has("height")) n.height else if (a.has("text") || a.has("fontSize") || a.has("lineSpacing")) textHeight(text, fs, ls) else n.height)
                .let { textStyled(it, a) }
        }
        if (n is ShapeLayer) n = n.copy(fill = a.opt("fill") { color(it) } ?: n.fill, cornerRadius = a.opt("cornerRadius") { float(it, 0f, m) } ?: n.cornerRadius,
            strokeColor = a.opt("strokeColor") { color(it) } ?: n.strokeColor, strokeWidth = a.opt("strokeWidth") { float(it, 0f, 1000f) } ?: n.strokeWidth,
            gradient = if (a.opt("removeGradient") { bool(it) } == true) null else a.opt("gradient") { color(it) } ?: n.gradient,
            gradientAngle = a.opt("gradientAngle") { float(it, -360f, 360f) } ?: n.gradientAngle,
            shape = a.opt("shape") { choice(it, SHAPES) }?.also { if (it == "path" && n.path == null) fail("This shape has no path; add a path shape with studio_add_shape_layer.") } ?: n.shape,
            sides = a.opt("sides") { int(it, 3, MAX_SIDES) } ?: n.sides, inner = a.opt("inner") { float(it, 0.1f, 0.9f) } ?: n.inner)
        if (n is ImageLayer && a.has("crop")) {
            val c = a.crop()
            n = n.copy(crop = c)
            // keep the picture undistorted: same width, height from the new visible aspect
            if (!a.has("height")) muse.assets.get(n.assetId)?.croppedSize(c)?.let { s -> n = n.withCommon(height = n.width * s.height / s.width) }
        }
        if (n is ImageLayer && ADJUST_KEYS.any { a.has(it) }) n = n.copy(adjust = a.adjust(n.adjust))
        if (n is VideoLayer) {
            val v = n
            val (ts, te) = if (a.has("trimStartMs") || a.has("trimEndMs")) a.trim(media(v.assetId, "video"), v.trimStartMs, v.trimEndMs) else v.trimStartMs to v.trimEndMs
            n = v.copy(crop = if (a.has("crop")) a.crop() else v.crop, fit = a.opt("fit") { choice(it, FITS) } ?: v.fit,
                volume = a.opt("volume") { float(it, 0f, 2f) } ?: v.volume, trimStartMs = ts, trimEndMs = te)
        }
        a.opt("blend") { choice(it, BLENDS) }?.let { b ->
            n = when (val x = n) { is TextLayer -> x.copy(blend = b); is ShapeLayer -> x.copy(blend = b); is ImageLayer -> x.copy(blend = b); is VideoLayer -> x.copy(blend = b) }
        }
        n = n.withCommon(group = n.group)
        var after = p.withLayer(n)
        if (a.has("startMs") || a.has("endMs")) {
            val v = after as? VideoProject ?: fail("'startMs'/'endMs' only apply to video projects.")
            val old = v.timing[n.id] ?: TimeRange(0, v.durationMs)
            after = v.copy(timing = v.timing + (n.id to a.timeRange(old)))
        }
        (n as? VideoLayer)?.let { after = (after as VideoProject).retimed(it) }
        muse.commit(this, "studio_update_layer", p, after)
        buildJsonObject { put("layerId", n.id) }
    },
    Tool("studio_set_layer_order", "Move a design layer in the stack. index 0 = bottom.", false,
        objectSchema(projectId, layerId, "index" to sInt("New position, 0 = bottom.", 0, Limits.MAX_LAYERS), required = listOf("projectId", "layerId", "index"))) { a ->
        val p = layered(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "studio_set_layer_order", p, p.withLayers(p.layers.moved(l, a.int("index", 0, Limits.MAX_LAYERS))))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_duplicate_layer", "Copy a design layer, placed just above it and offset by 24 px.", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = layered(a)
        checkLayerRoom(p.layers.size)
        val l = p.layer(a.str("layerId"))
        val c = l.withCommon(id = muse.newId(), name = "${l.name} copy".take(100), x = l.x + 24, y = l.y + 24)
        var after = p.withLayers(p.layers.toMutableList().apply { add(indexOf(l) + 1, c) })
        if (after is VideoProject) after = (after as VideoProject).let { v ->
            v.copy(timing = v.timing + listOfNotNull(v.timing[l.id]?.let { c.id to it }), keyframes = v.keyframes + listOfNotNull(v.keyframes[l.id]?.let { c.id to it }))
        }
        muse.commit(this, "studio_duplicate_layer", p, after)
        buildJsonObject { put("layerId", c.id) }
    },
    Tool("studio_delete_layer", "Delete a design layer (undoable).", false, objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = layered(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "studio_delete_layer", p, p.withLayers(p.layers - l))
        buildJsonObject { put("deleted", l.id) }
    },
    Tool("studio_group_layers", "Group design layers: they then select, move, resize, align and duplicate as one, and stay editable one by one. The members are gathered in the stack at the topmost one's place.", false,
        objectSchema(projectId, layerIds, "name" to sStr("Group name (shown in the layer list)."), required = listOf("projectId", "layerIds"))) { a ->
        val p = layered(a)
        val ls = p.layersOf(a)
        if (ls.size < 2) fail("A group needs at least 2 layers.")
        val g = muse.newId()
        val ids = ls.map { it.id }.toSet()
        val top = p.layers.indexOfLast { it.id in ids }
        val kept = p.layers.filterIndexed { i, l -> l.id !in ids && i < top }
        val above = p.layers.filterIndexed { i, l -> l.id !in ids && i > top }
        val members = p.layers.filter { it.id in ids }.map { it.withCommon(group = g) }
        muse.commit(this, "studio_group_layers", p, p.withLayers(kept + members + above))
        buildJsonObject { put("groupId", g); putJsonArray("layerIds") { members.forEach { add(it.id) } } }
    },
    Tool("studio_ungroup", "Ungroup: the layers of a group become separate again. Give groupId, or any member as layerId.", false,
        objectSchema(projectId, "groupId" to sStr("The group's id."), "layerId" to sStr("Any layer of the group."), required = listOf("projectId"))) { a ->
        val p = layered(a)
        val g = a.opt("groupId") { str(it) } ?: a.opt("layerId") { p.layer(str(it)).group } ?: fail("Give 'groupId', or a 'layerId' that is in a group.")
        if (p.layers.none { it.group == g }) fail("No group '$g' in this project.")
        muse.commit(this, "studio_ungroup", p, p.withLayers(p.layers.map { if (it.group == g) it.withCommon(group = null) else it }))
        buildJsonObject { put("ungrouped", g) }
    },
    Tool("studio_transform_layers", "Move, scale and/or turn several design layers together as one selection, around the centre of their combined box unless pivotX/pivotY are given. Text sizes scale with them.", false,
        objectSchema(projectId, layerIds, "dx" to coord("Move right by this many px."), "dy" to coord("Move down by this many px."),
            "scale" to sNum("Size factor, e.g. 0.5 or 2. Default 1.", 0.05, 20), "rotation" to sNum("Turn clockwise by this many degrees.", -360, 360),
            "pivotX" to coord("Origin x for scale and turn."), "pivotY" to coord("Origin y for scale and turn."), required = listOf("projectId", "layerIds"))) { a ->
        val p = layered(a)
        val ls = p.layersOf(a)
        val m = Limits.MAX_COORD
        val (dx, dy) = (a.opt("dx") { float(it, -m, m) } ?: 0f) to (a.opt("dy") { float(it, -m, m) } ?: 0f)
        val b = union(ls.map { it.box() })
        val px = (a.opt("pivotX") { float(it, -m, m) } ?: (b[0] + b[2]) / 2) + dx
        val py = (a.opt("pivotY") { float(it, -m, m) } ?: (b[1] + b[3]) / 2) + dy
        val moved = ls.associate { it.id to it.transformedAbout(dx, dy, a.opt("scale") { float(it, 0.05f, 20f) } ?: 1f, a.opt("rotation") { float(it, -360f, 360f) } ?: 0f, px, py) }
        if (moved.values.any { abs(it.x) > m || abs(it.y) > m }) fail("The result would be out of range.")
        muse.commit(this, "studio_transform_layers", p, p.withLayers(p.layers.map { moved[it.id] ?: it }))
        buildJsonObject { val nb = union(moved.values.map { it.box() }); putJsonArray("bounds") { nb.forEach { add(it) } } }
    },
    Tool("studio_align_layers", "Align design layers: left, center, right, top, middle or bottom. Several layers line up with each other (to: selection, the default) or with the canvas (to: canvas); one layer always aligns to the canvas. A group moves as one.", false,
        objectSchema(projectId, layerIds, "edge" to sEnum("Which edge or centre line to line up.", *ALIGN_EDGES.toTypedArray()),
            "to" to sEnum("selection (default for several layers) or canvas.", "selection", "canvas"), required = listOf("projectId", "layerIds", "edge"))) { a ->
        val p = layered(a)
        val units = arrangeUnits(p.layersOf(a))
        val toCanvas = units.size == 1 || a.opt("to") { choice(it, listOf("selection", "canvas")) } == "canvas"
        val target = if (toCanvas) floatArrayOf(0f, 0f, p.width.toFloat(), p.height.toFloat()) else union(units.flatten().map { it.box() })
        val moves = alignMoves(units, a.choice("edge", ALIGN_EDGES), target)
        muse.commit(this, "studio_align_layers", p, p.withLayers(p.layers.map { l -> moves[l.id]?.let { (dx, dy) -> l.withCommon(x = l.x + dx, y = l.y + dy) } ?: l }))
        buildJsonObject { put("moved", moves.count { it.value != 0f to 0f }) }
    },
    Tool("studio_distribute_layers", "Space 3 or more design layers (or groups) evenly, horizontally or vertically: the outermost stay, the gaps between neighbours become equal.", false,
        objectSchema(projectId, layerIds, "axis" to sEnum("horizontal or vertical.", "horizontal", "vertical"), required = listOf("projectId", "layerIds", "axis"))) { a ->
        val p = layered(a)
        val units = arrangeUnits(p.layersOf(a))
        if (units.size < 3) fail("Distributing needs at least 3 layers or groups.")
        val moves = distributeMoves(units, a.choice("axis", listOf("horizontal", "vertical")) == "horizontal")
        muse.commit(this, "studio_distribute_layers", p, p.withLayers(p.layers.map { l -> moves[l.id]?.let { (dx, dy) -> l.withCommon(x = l.x + dx, y = l.y + dy) } ?: l }))
        buildJsonObject { put("moved", moves.size) }
    },
    Tool("studio_duplicate_layers", "Copy several design layers at once (groups stay groups, as new groups), placed above the topmost and offset by 24 px.", false,
        objectSchema(projectId, layerIds, required = listOf("projectId", "layerIds"))) { a ->
        val p = layered(a)
        val ls = p.layersOf(a)
        if (p.layers.size + ls.size > Limits.MAX_LAYERS) fail("A project can have at most ${Limits.MAX_LAYERS} layers.")
        val groups = ls.mapNotNull { it.group }.distinct().associateWith { muse.newId() }
        val copies = ls.map { it to it.withCommon(id = muse.newId(), name = "${it.name} copy".take(100), x = it.x + 24, y = it.y + 24, group = it.group?.let(groups::get)) }
        val top = p.layers.indexOfLast { l -> ls.any { it.id == l.id } }
        var after = p.withLayers(p.layers.take(top + 1) + copies.map { it.second } + p.layers.drop(top + 1))
        if (after is VideoProject) after = (after as VideoProject).let { v ->
            v.copy(timing = v.timing + copies.mapNotNull { (o, c) -> v.timing[o.id]?.let { c.id to it } }, keyframes = v.keyframes + copies.mapNotNull { (o, c) -> v.keyframes[o.id]?.let { c.id to it } })
        }
        muse.commit(this, "studio_duplicate_layers", p, after)
        buildJsonObject { putJsonArray("layerIds") { copies.forEach { add(it.second.id) } } }
    },
    Tool("studio_delete_layers", "Delete several design layers at once (one undo step).", false,
        objectSchema(projectId, layerIds, required = listOf("projectId", "layerIds"))) { a ->
        val p = layered(a)
        val ids = p.layersOf(a).map { it.id }.toSet()
        var after = p.withLayers(p.layers.filter { it.id !in ids })
        if (after is VideoProject) after = (after as VideoProject).let { v -> v.copy(timing = v.timing - ids, keyframes = v.keyframes - ids) }
        muse.commit(this, "studio_delete_layers", p, after)
        buildJsonObject { putJsonArray("deleted") { ids.forEach { add(it) } } }
    },
    // ------------------------------------------------ Brush & material library

    Tool("brushes_list", "List brush presets (built-in and saved), favourites first. Paint with one by passing its id as 'preset' to drawing_draw_stroke. There are about 230 built-in brushes: pass a category to keep the list short.", true,
        objectSchema("favoritesOnly" to sBool("Only favourites."), "category" to sEnum("Only this category ($MY_BRUSHES = saved ones).", *(BRUSH_CATEGORIES + MY_BRUSHES).toTypedArray()))) { a ->
        val fav = muse.library.favorites()
        val cat = a.opt("category") { choice(it, BRUSH_CATEGORIES + MY_BRUSHES) }
        val ps = muse.library.presets().filter { (a.opt("favoritesOnly") { bool(it) } != true || it.id in fav) && (cat == null || it.category.ifEmpty { MY_BRUSHES } == cat) }.sortedBy { it.id !in fav }
        buildJsonArray { ps.forEach { add(presetJson(it, fav)) } }
    },
    Tool("brushes_save_preset", "Save a custom brush preset (or overwrite a saved one by id). Built-in presets cannot be changed; start from one with 'from'.", false,
        objectSchema("name" to sStr("Preset name."), "id" to sStr("A saved preset to overwrite."), "from" to sStr("A preset to start from."),
            "brush" to sEnum("Base brush when no custom tip is set.", *BRUSHES.toTypedArray()), "size" to sNum("Default size px.", 0.5, 1000), opacity,
            *specProps, required = listOf("name"))) { a ->
        val lib = muse.library
        val old = a.opt("id") { lib.preset(str(it)) ?: fail("No brush preset '${str(it)}'.") }
        if (old?.builtin == true) fail("Built-in presets cannot be changed; save a copy with 'from' instead.")
        val base = old ?: a.opt("from") { lib.preset(str(it)) ?: fail("No brush preset '${str(it)}'.") }
        if (old == null && lib.presets().count { !it.builtin } >= 500) fail("The library can hold at most 500 saved brushes.")
        val p = BrushPreset(old?.id ?: muse.newId(), a.name(), a.opt("brush") { choice(it, BRUSHES) } ?: base?.brush ?: "round",
            a.opt("size") { float(it, 0.5f, 1000f) } ?: base?.size ?: 8f, a.opt("opacity") { float(it, 0f, 1f) } ?: base?.opacity ?: 1f, spec(a, base?.spec))
        lib.savePreset(p)
        presetJson(p, lib.favorites())
    },
    Tool("brushes_delete_preset", "Delete a saved brush preset.", false, objectSchema("id" to sStr("Preset id."), required = listOf("id"))) { a ->
        val p = muse.library.preset(a.str("id")) ?: fail("No brush preset '${a.str("id")}'.")
        if (p.builtin) fail("Built-in presets cannot be deleted.")
        muse.library.deletePreset(p.id)
        buildJsonObject { put("deleted", p.id) }
    },
    Tool("brushes_set_favorite", "Mark or unmark a brush preset as a favourite; favourites are listed first.", false,
        objectSchema("id" to sStr("Preset id."), "favorite" to sBool("true to mark, false to unmark."), required = listOf("id", "favorite"))) { a ->
        val p = muse.library.preset(a.str("id")) ?: fail("No brush preset '${a.str("id")}'.")
        muse.library.setFavorite(p.id, a.bool("favorite"))
        buildJsonObject { put("id", p.id); put("favorite", a.bool("favorite")) }
    },
    Tool("brushes_export", "Export brush presets as a .musebrush document (JSON text, with the images of the materials they use) to share or keep.", true,
        objectSchema("ids" to buildJsonObject { put("type", "array"); put("description", "Preset ids; default all saved presets."); putJsonObject("items") { put("type", "string") } })) { a ->
        val ps = a.opt("ids") { array(it).map { e -> muse.library.preset((e as? JsonPrimitive)?.content ?: fail("'ids' must be strings.")) ?: fail("No brush preset '$e'.") } }
            ?: muse.library.presets().filter { !it.builtin }
        if (ps.isEmpty()) fail("There are no saved brushes to export.")
        buildJsonObject { put("fileName", "muse-brushes.musebrush"); put("count", ps.size); put("data", muse.exportPresets(ps)) }
    },
    Tool("brushes_import", "Import the presets of a .musebrush document (from brushes_export) as new saved presets, with their materials.", false,
        objectSchema("data" to sStr("The .musebrush JSON text."), required = listOf("data"))) { a ->
        val ids = muse.importPresets(a.str("data", 64 * 1024 * 1024))
        buildJsonObject { putJsonArray("presetIds") { ids.forEach { add(it) } } }
    },
    Tool("materials_list", "List materials: stamps (brush tips), textures (grain in brush paint) and patterns (bucket fills), built-in and imported.", true,
        objectSchema("kind" to sEnum("Only this kind.", *MATERIAL_KINDS.toTypedArray()))) { a ->
        val kind = a.opt("kind") { choice(it, MATERIAL_KINDS) }
        buildJsonArray { muse.library.materials().filter { kind == null || it.kind == kind }.forEach { m -> addJsonObject { put("id", m.id); put("name", m.name); put("kind", m.kind); put("builtin", m.builtin) } } }
    },
    Tool("materials_add", "Make an image asset a material: a stamp (its shape tints with the brush colour), a texture or a pattern (its light parts take paint).", false,
        objectSchema("assetId" to sStr("Image asset id."), "kind" to sEnum("What it is for.", *MATERIAL_KINDS.toTypedArray()), "name" to sStr("Name."),
            required = listOf("assetId", "kind"))) { a ->
        val asset = muse.assets.get(a.str("assetId"))?.takeIf { it.type == "image" } ?: fail("No image asset '${a.str("assetId")}'.")
        if (muse.library.materials().count { !it.builtin } >= 500) fail("The library can hold at most 500 materials.")
        val m = Material(asset.id, a.opt("name") { name(it) } ?: asset.name, a.choice("kind", MATERIAL_KINDS))
        muse.library.addMaterial(m)
        buildJsonObject { put("id", m.id); put("kind", m.kind) }
    },
    Tool("materials_remove", "Remove an imported material from the library (the image stays in the Asset Library; strokes already painted keep it).", false,
        objectSchema("id" to sStr("Material id."), required = listOf("id"))) { a ->
        val m = muse.library.material(a.str("id")) ?: fail("No material '${a.str("id")}'.")
        if (m.builtin) fail("Built-in materials cannot be removed.")
        muse.library.removeMaterial(m.id)
        buildJsonObject { put("removed", m.id) }
    },

    // ------------------------------------------------ Creative Studio (video)
    Tool("studio_create_video_project", "Create a short-video project. Add clips with studio_add_video_clip, overlays with the studio_add_*_layer tools (with startMs/endMs) and music with studio_add_audio_track.", false,
        objectSchema("name" to sStr("Project name."), *presetOrSize, "fps" to sInt("Frames per second: 24, 25, 30 (default) or 60.", 24, 60), required = listOf("name"))) { a ->
        val (w, h) = a.canvasSize()
        if (w % 2 != 0 || h % 2 != 0) fail("Video width and height must be even numbers.")
        val fps = a.opt("fps") { int(it, 24, 60) } ?: 30
        if (fps !in Limits.FPS) fail("'fps' must be one of ${Limits.FPS.joinToString()}.")
        val p = VideoProject(muse.newId(), a.name(), w, h, a.opt("background") { color(it) } ?: "#FF000000", fps, guides = a.presetGuides())
        muse.commit(this, "studio_create_video_project", null, p)
        buildJsonObject { put("projectId", p.id); put("width", w); put("height", h); put("fps", fps) }
    },
    Tool("studio_set_clip_look", "Color-adjust a clip on the main track and choose how it starts: cut, fade (dip through black from the previous clip), or an overlapping transition (dissolve, wipe_*, push_*, slide_*, zoom) where the two clips overlap for transitionMs, shortening the video by that much.", false,
        objectSchema(projectId, "clipId" to sStr("Clip id from projects_get_state."), *adjustProps,
            "transition" to sEnum("How this clip follows the previous one.", *TRANSITIONS.toTypedArray()),
            "transitionMs" to sInt("How long an overlapping transition lasts, default 500; at most half of either clip.", MIN_TRANSITION_MS.toInt(), 5000), required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val c = p.clips.firstOrNull { it.id == a.str("clipId") } ?: fail("No clip '${a.str("clipId")}'.")
        val n = c.copy(adjust = if (ADJUST_KEYS.any { a.has(it) }) a.adjust(c.adjust) else c.adjust, transition = a.opt("transition") { choice(it, TRANSITIONS) } ?: c.transition,
            transitionMs = a.opt("transitionMs") { int(it, MIN_TRANSITION_MS.toInt(), 5000).toLong() } ?: c.transitionMs)
        val after = p.copy(clips = p.clips.map { if (it.id == c.id) n else it })
        muse.commit(this, "studio_set_clip_look", p, after)
        val i = p.clips.indexOf(c)
        buildJsonObject { put("clipId", c.id); put("transitionMs", after.overlapMs(i)); put("videoDurationMs", after.durationMs) }
    },
    Tool("studio_set_captions", "Video subtitles: replace the captions (a list of {startMs, endMs, text}, or SubRip .srt text) and/or change how they all look. Captions are drawn over everything and burned into the exported MP4; projects_export format srt saves them as a file.", false,
        objectSchema(projectId,
            "captions" to buildJsonObject {
                put("type", "array"); put("description", "Every caption, in any order; overlaps are trimmed. [] removes them all.")
                putJsonObject("items") { put("type", "object"); putJsonObject("properties") { put("startMs", ms("Start.")); put("endMs", ms("End.")); put("text", sStr("Words; \\n for a new line.")) } }
            },
            "srt" to sStr("SubRip (.srt) or WebVTT text to import instead of 'captions'."),
            "font" to sEnum("Typeface.", *FONTS.toTypedArray()), "fontSize" to sNum("Letter size as a share of the frame height, default 0.045.", 0.015, 0.2),
            "color" to sColor("Letter colour."), "bold" to sBool("Bold letters."), "box" to sColor("Box behind the words."), "removeBox" to sBool("No box."),
            "outline" to sColor("Outline round the letters."), "removeOutline" to sBool("No outline."),
            "y" to sNum("Where the middle of the caption sits, as a share of the height from the top; default 0.82.", 0.05, 0.95),
            required = listOf("projectId"))) { a ->
        val p = video(a)
        if (a.has("captions") && a.has("srt")) fail("Give 'captions' or 'srt', not both.")
        val caps = when {
            a.has("srt") -> parseSrt(a.str("srt", 500_000))
            a.has("captions") -> tidyCaptions(a.array("captions").map { e ->
                val o = e as? JsonObject ?: fail("Each caption is an object {startMs, endMs, text}.")
                val c = Args(o)
                Caption(c.ms("startMs"), c.ms("endMs"), c.str("text", 500).trim().ifEmpty { fail("A caption's text must not be empty.") })
                    .also { if (it.endMs <= it.startMs) fail("A caption must end after it starts (${it.startMs}-${it.endMs}).") }
            })
            else -> p.captions
        }
        val s = p.captionStyle
        val style = s.copy(font = a.opt("font") { choice(it, FONTS) } ?: s.font, fontSize = a.opt("fontSize") { float(it, 0.015f, 0.2f) } ?: s.fontSize,
            color = a.opt("color") { color(it) } ?: s.color, bold = a.opt("bold") { bool(it) } ?: s.bold,
            box = if (a.opt("removeBox") { bool(it) } == true) null else a.opt("box") { color(it) } ?: s.box,
            outline = if (a.opt("removeOutline") { bool(it) } == true) null else a.opt("outline") { color(it) } ?: s.outline,
            y = a.opt("y") { float(it, 0.05f, 0.95f) } ?: s.y)
        muse.commit(this, "studio_set_captions", p, p.copy(captions = caps, captionStyle = style))
        buildJsonObject { put("captions", caps.size); caps.lastOrNull()?.let { put("lastEndsMs", it.endMs) } }
    },
    Tool("studio_set_keyframe", "Animate a video overlay (layerId: relative to when it appears) or a main-track clip's camera (clipId: relative to the clip's start; zoom, pan, turn, dim and flash the clip's picture). Between keys it changes smoothly; before the first and after the last it holds. Values are relative, so moving it keeps the animation. A key at the same atMs is updated (values not given keep theirs).", false,
        objectSchema(projectId, layerId, keyClip, "atMs" to ms("Milliseconds after the overlay appears, or after the clip starts."),
            "dx" to coord("Horizontal offset in px, default 0."), "dy" to coord("Vertical offset in px, default 0."),
            "scale" to sNum("Size multiplier around the centre, default 1.", 0.01, 20), "rotation" to sNum("Added degrees, default 0.", -3600, 3600),
            "opacity" to sNum("Opacity multiplier, default 1.", 0, 1), "flash" to sNum("Clips: mix toward white, 0-1, default 0.", 0, 1),
            "easing" to sEnum("How it changes from the previous key, default linear; bezier uses curve.", *EASINGS.toTypedArray()),
            "curve" to buildJsonObject { put("type", "array"); put("description", "For easing bezier: [x1, y1, x2, y2] as CSS cubic-bezier; x1, x2 in 0..1, y1, y2 in -1..2."); putJsonObject("items") { put("type", "number") } },
            required = listOf("projectId", "atMs"))) { a ->
        val p = video(a)
        val t = p.keyTarget(a)
        val at = a.ms("atMs")
        // a key already at that moment keeps what this call does not change
        val old = t.keys.firstOrNull { it.atMs == at } ?: Keyframe(at)
        val curve = a.opt("curve") { k -> array(k).map { (it as? JsonPrimitive)?.floatOrNull ?: fail("'curve' is 4 numbers.") } }
            ?.also { c -> if (c.size != 4 || c[0] !in 0f..1f || c[2] !in 0f..1f || c[1] !in -1f..2f || c[3] !in -1f..2f) fail("'curve' is [x1 0-1, y1 -1..2, x2 0-1, y2 -1..2].") }
        val easing = a.opt("easing") { choice(it, EASINGS) } ?: if (curve != null) "bezier" else old.easing
        if (easing == "bezier" && (curve ?: old.curve) == null) fail("Easing 'bezier' needs a 'curve'.")
        val k = Keyframe(at, a.opt("dx") { float(it, -Limits.MAX_COORD, Limits.MAX_COORD) } ?: old.dx, a.opt("dy") { float(it, -Limits.MAX_COORD, Limits.MAX_COORD) } ?: old.dy,
            a.opt("scale") { float(it, 0.01f, 20f) } ?: old.scale, a.opt("rotation") { float(it, -3600f, 3600f) } ?: old.rotation, a.opt("opacity") { float(it, 0f, 1f) } ?: old.opacity,
            easing, if (easing == "bezier") curve ?: old.curve else null, a.opt("flash") { float(it, 0f, 1f) } ?: old.flash)
        val next = (t.keys.filter { it.atMs != k.atMs } + k).sortedBy { it.atMs }
        muse.commit(this, "studio_set_keyframe", p, t.with(next))
        t.result(next)
    },
    Tool("studio_apply_animation", "Add a ready-made animation to a video overlay (layerId) or a main-track clip's camera (clipId). Entrances/exits: fade_in, fade_out, slide_up, pop, spin_in. Moves across the whole clip/overlay: zoom_in, zoom_out, pan_left, pan_right. Hits (for beat edits): pulse (zoom punch), shake, flash (white) at atMs, or with atMarkers on every timeline marker inside it (detect beats with studio_add_marker beatsFrom). Presets combine (e.g. zoom_in plus a pulse on every beat).", false,
        objectSchema(projectId, layerId, keyClip, "animation" to sEnum("Preset.", *ANIMATIONS.toTypedArray()), "durationMs" to ms("How long it takes, default 500 (hits 300)."),
            "atMs" to ms("Hits: when, after the overlay appears / the clip starts; default 0."), "atMarkers" to sBool("Hits: stamp it at every marker inside the overlay or clip."),
            required = listOf("projectId", "animation"))) { a ->
        val p = video(a)
        val t = p.keyTarget(a)
        val anim = a.choice("animation", ANIMATIONS)
        val hit = anim in HITS
        if (!hit && (a.has("atMs") || a.has("atMarkers"))) fail("'atMs' and 'atMarkers' are for the hits: ${HITS.joinToString()}.")
        val d = a.opt("durationMs") { ms(it) } ?: if (hit) 300 else 500
        val times = if (a.opt("atMarkers") { bool(it) } == true) p.markers.map { it.atMs - t.startMs }.filter { it in 0 until t.windowMs }
            .ifEmpty { fail("No markers inside it. Add some (studio_add_marker, or beatsFrom to find the beats).") }
            else listOf(a.opt("atMs") { ms(it) } ?: 0L)
        val next = times.fold(t.keys) { ks, at -> animationKeys(anim, ks, t.windowMs, d, p.height, p.width, at) }
        muse.commit(this, "studio_apply_animation", p, t.with(next))
        t.result(next).let { r -> buildJsonObject { r.forEach { (k, v) -> put(k, v) }; put("applied", times.size) } }
    },
    Tool("studio_clear_keyframes", "Remove all animation from a video overlay (layerId) or a clip's camera (clipId).", false, objectSchema(projectId, layerId, keyClip, required = listOf("projectId"))) { a ->
        val p = video(a)
        val t = p.keyTarget(a)
        muse.commit(this, "studio_clear_keyframes", p, t.with(emptyList()))
        t.result(emptyList())
    },
    Tool("studio_delete_keyframe", "Remove one animation key of a video overlay (layerId) or a clip's camera (clipId).", false,
        objectSchema(projectId, layerId, keyClip, "atMs" to ms("The key's time, after the overlay appears / the clip starts."), required = listOf("projectId", "atMs"))) { a ->
        val p = video(a)
        val t = p.keyTarget(a)
        val at = a.ms("atMs")
        if (t.keys.none { it.atMs == at }) fail("No key at $at ms. Keys: ${t.keys.joinToString { it.atMs.toString() }.ifEmpty { "none" }}.")
        val next = t.keys.filter { it.atMs != at }
        muse.commit(this, "studio_delete_keyframe", p, t.with(next))
        t.result(next)
    },
    Tool("studio_set_mask", "Mask a clip or layer. rect / ellipse: show only that shape (x, y, width, height as fractions of the layer's box; for a main-track clip, of the clip's picture, so it moves with the clip). luma / alpha: track matte — layer 'source' (a text, shape or image layer in the same project, then hidden) shows this clip or layer where it is bright / opaque, where the matte sits on screen. feather softens the edge, invert shows the outside. remove=true takes the mask off.", false,
        objectSchema(projectId, "clipId" to sStr("A main-track clip (video projects)."), layerId, "shape" to sEnum("Mask kind.", *MASK_SHAPES.toTypedArray()),
            "x" to sNum("Left, fraction of the box.", -1, 2), "y" to sNum("Top, fraction of the box.", -1, 2), "width" to sNum("Width, fraction of the box.", 0.01, 3), "height" to sNum("Height, fraction of the box.", 0.01, 3),
            "feather" to sNum("Soft edge, fraction of the box's shorter side (0-0.5).", 0, 0.5), "invert" to sBool("Show the outside instead."),
            "source" to sStr("luma / alpha: the matte layer's id."), "remove" to sBool("Take the mask off."), required = listOf("projectId"))) { a ->
        val p = layered(a)
        if (a.has("clipId") == a.has("layerId")) fail("Give either 'clipId' or 'layerId'.")
        val clip = a.opt("clipId") { k -> (p as? VideoProject ?: fail("'clipId' is for video projects.")).clip(str(k)) ?: fail("No video clip '${str(k)}'.") }
        val layer = if (clip == null) p.layer(a.str("layerId")) else null
        val old = clip?.mask ?: layer?.mask
        val m = if (a.opt("remove") { bool(it) } == true) null else {
            val base = old ?: Mask()
            val shape = a.opt("shape") { choice(it, MASK_SHAPES) } ?: base.shape
            val n = base.copy(shape = shape, x = a.opt("x") { float(it, -1f, 2f) } ?: base.x, y = a.opt("y") { float(it, -1f, 2f) } ?: base.y,
                width = a.opt("width") { float(it, 0.01f, 3f) } ?: base.width, height = a.opt("height") { float(it, 0.01f, 3f) } ?: base.height,
                feather = a.opt("feather") { float(it, 0f, 0.5f) } ?: base.feather, invert = a.opt("invert") { bool(it) } ?: base.invert,
                source = if (shape == "rect" || shape == "ellipse") null else a.opt("source") { str(it, 80) } ?: base.source)
            if (n.source != null || shape == "luma" || shape == "alpha") {
                val src = p.layer(n.source ?: fail("A luma or alpha mask needs 'source', the matte layer."))
                if (src.id == layer?.id) fail("A layer cannot be its own matte.")
                if (src is VideoLayer) fail("A video layer cannot be a matte; use a text, shape or image layer.")
                if (src.mask?.source != null) fail("'${src.name}' already uses a matte of its own.")
            }
            n
        }
        val after: LayeredProject = if (clip != null) (p as VideoProject).let { v -> v.copy(clips = v.clips.map { if (it.id == clip.id) clip.copy(mask = m) else it }) }
            else p.withLayer(layer!!.withCommon(mask = m))
        muse.commit(this, "studio_set_mask", p, after)
        buildJsonObject { put("masked", m != null); m?.let { put("shape", it.shape) } }
    },
    Tool("studio_set_appearance", "Dress a text, shape or image layer, or a drawing layer (outline, shadow and glow around its paint): an outline around what it shows (letters, a cut-out's edge), a drop shadow, an outer glow, and a border frame around its box with rounded corners (which round the layer too, e.g. a photo). Sizes in px, 0 = off. Give only what changes; remove=true clears it all.", false,
        objectSchema(projectId, layerId, "outlineColor" to sColor("Outline colour."), "outlineWidth" to sNum("Outline width, px.", 0, 200),
            "shadowColor" to sColor("Shadow colour (its alpha is the shadow's strength)."), "shadowBlur" to sNum("Shadow softness, px.", 0, 200),
            "shadowX" to sNum("Shadow offset right, px.", -500, 500), "shadowY" to sNum("Shadow offset down, px.", -500, 500),
            "glowColor" to sColor("Glow colour."), "glowSize" to sNum("Glow spread, px.", 0, 200),
            "borderColor" to sColor("Border colour."), "borderWidth" to sNum("Border width, px.", 0, 200), "cornerRadius" to sNum("Rounded corners of the box, px.", 0, Limits.MAX_COORD),
            "remove" to sBool("Clear the appearance."), required = listOf("projectId", "layerId"))) { a ->
        val d = anyProject(a) as? DrawingProject
        val p = if (d == null) layered(a) else null
        val l = p?.layer(a.str("layerId"))
        if (l is VideoLayer) fail("Appearance works on text, shape and image layers.")
        val dl = d?.layer(a.str("layerId"))
        if (dl != null && listOf("borderColor", "borderWidth", "cornerRadius").any { a.has(it) }) fail("A drawing layer has no box: border and corners are for design layers.")
        val b = (l?.appearance ?: dl?.appearance) ?: Appearance()
        val n = if (a.opt("remove") { bool(it) } == true) null else b.copy(
            outlineColor = a.opt("outlineColor") { color(it) } ?: b.outlineColor, outlineWidth = a.opt("outlineWidth") { float(it, 0f, 200f) } ?: b.outlineWidth,
            shadowColor = a.opt("shadowColor") { color(it) } ?: b.shadowColor, shadowBlur = a.opt("shadowBlur") { float(it, 0f, 200f) } ?: b.shadowBlur,
            shadowX = a.opt("shadowX") { float(it, -500f, 500f) } ?: b.shadowX, shadowY = a.opt("shadowY") { float(it, -500f, 500f) } ?: b.shadowY,
            glowColor = a.opt("glowColor") { color(it) } ?: b.glowColor, glowSize = a.opt("glowSize") { float(it, 0f, 200f) } ?: b.glowSize,
            borderColor = a.opt("borderColor") { color(it) } ?: b.borderColor, borderWidth = a.opt("borderWidth") { float(it, 0f, 200f) } ?: b.borderWidth,
            cornerRadius = a.opt("cornerRadius") { float(it, 0f, Limits.MAX_COORD) } ?: b.cornerRadius,
        ).takeIf { it != Appearance() }
        if (d != null) muse.commit(this, "studio_set_appearance", d, d.withLayer(dl!!.copy(appearance = n)))
        else muse.commit(this, "studio_set_appearance", p, p!!.withLayer(l!!.withCommon(appearance = n)))
        buildJsonObject { put("layerId", a.str("layerId")); put("styled", n != null) }
    },
    Tool("studio_resize_canvas", "Resize a design's or video's canvas (artboard) to a preset or a size. mode scale (default) fits the content into the new size, scaled together and centred; keep leaves sizes alone and keeps the content centred. A named preset also brings its bleed and safe-area guides.", false,
        objectSchema(projectId, *presetOrSize.filter { it.first != "background" }.toTypedArray(), "mode" to sEnum("scale (default) or keep.", "scale", "keep"), required = listOf("projectId"))) { a ->
        val p = layered(a)
        var (w, h) = a.canvasSize()
        if (p is VideoProject) { w = w / 2 * 2; h = h / 2 * 2 } // encoders want even sizes
        val scale = (a.opt("mode") { choice(it, listOf("scale", "keep")) } ?: "scale") == "scale"
        val layers = resizeLayers(p.layers, p.width, p.height, w, h, scale)
        val guides = if (a.has("preset")) a.presetGuides() else p.guides
        val k = if (scale) minOf(w.toFloat() / p.width, h.toFloat() / p.height) else 1f
        val after: LayeredProject = when (p) {
            is DesignProject -> p.copy(width = w, height = h, layers = layers, guides = guides)
            is VideoProject -> p.copy(width = w, height = h, layers = layers, guides = guides,
                keyframes = p.keyframes.mapValues { (_, ks) -> ks.map { it.copy(dx = it.dx * k, dy = it.dy * k) } },
                clips = p.clips.map { it.copy(x = it.x * k, y = it.y * k) })
        }
        muse.commit(this, "studio_resize_canvas", p, after)
        buildJsonObject { put("width", w); put("height", h) }
    },
    Tool("studio_set_guides", "Show print bleed and a safe area on a design or video canvas while editing (never exported): bleed in px all round (the part cut off in print), safe as [left, top, right, bottom] px from the canvas edge (keep text inside), or safeMargin for the same on all sides. remove=true hides them.", false,
        objectSchema(projectId, "bleed" to sNum("Bleed, px.", 0, 1000), "safe" to buildJsonObject { put("type", "array"); put("description", "[left, top, right, bottom] px."); putJsonObject("items") { put("type", "number") } },
            "safeMargin" to sNum("Safe margin on all sides, px.", 0, Limits.MAX_COORD), "remove" to sBool("Hide the guides."), required = listOf("projectId"))) { a ->
        val p = layered(a)
        val b = p.guides ?: LayoutGuides()
        if (a.has("safe") && a.has("safeMargin")) fail("Give 'safe' or 'safeMargin', not both.")
        val safe = when {
            a.has("safe") -> a.array("safe").map { (it as? JsonPrimitive)?.floatOrNull?.takeIf { v -> v in 0f..Limits.MAX_COORD } ?: fail("'safe' holds 4 margins in px.") }.also { if (it.size != 4) fail("'safe' holds 4 margins: left, top, right, bottom.") }
            a.has("safeMargin") -> List(4) { a.float("safeMargin", 0f, Limits.MAX_COORD) }
            else -> b.safe
        }
        if (safe.size == 4 && (safe[0] + safe[2] >= p.width || safe[1] + safe[3] >= p.height)) fail("The safe area would leave nothing inside.")
        val n = if (a.opt("remove") { bool(it) } == true) null else LayoutGuides(a.opt("bleed") { float(it, 0f, 1000f) } ?: b.bleed, safe).takeIf { it != LayoutGuides() }
        val after: LayeredProject = when (p) { is DesignProject -> p.copy(guides = n); is VideoProject -> p.copy(guides = n) }
        muse.commit(this, "studio_set_guides", p, after)
        buildJsonObject { put("shown", n != null) }
    },
    Tool("studio_set_key", "Remove a background from a clip, image layer or video layer. chroma: take out a colour (green screen: color #00FF00) — similarity 0-1 is how close a colour must be, softness the fade at the edge, spill 0-1 removes the colour's cast from the subject. luma: take out what is darker than threshold (invert: brighter). remove=true turns it off.", false,
        objectSchema(projectId, "clipId" to sStr("A main-track clip (video projects)."), layerId, "type" to sEnum("Key kind.", *KEY_TYPES.toTypedArray()),
            "color" to sColor("chroma: the background colour, default green."), "similarity" to sNum("chroma: how close to the colour, 0-1.", 0, 1),
            "softness" to sNum("Edge fade, 0-1.", 0, 1), "spill" to sNum("chroma: colour cast removal, 0-1.", 0, 1),
            "threshold" to sNum("luma: brightness cut, 0-1.", 0, 1), "invert" to sBool("luma: take out the bright part instead."), "remove" to sBool("Turn the key off."), required = listOf("projectId"))) { a ->
        val p = layered(a)
        if (a.has("clipId") == a.has("layerId")) fail("Give either 'clipId' or 'layerId'.")
        val clip = a.opt("clipId") { k -> (p as? VideoProject ?: fail("'clipId' is for video projects.")).clip(str(k)) ?: fail("No video clip '${str(k)}'.") }
        val layer = if (clip == null) p.layer(a.str("layerId")).also { if (it !is ImageLayer && it !is VideoLayer) fail("Keys work on clips, image layers and video layers.") } else null
        val k = if (a.opt("remove") { bool(it) } == true) null else (clip?.key ?: layer?.key ?: Key()).let { b ->
            b.copy(type = a.opt("type") { choice(it, KEY_TYPES) } ?: b.type, color = a.opt("color") { color(it) } ?: b.color,
                similarity = a.opt("similarity") { float(it, 0f, 1f) } ?: b.similarity, softness = a.opt("softness") { float(it, 0f, 1f) } ?: b.softness,
                spill = a.opt("spill") { float(it, 0f, 1f) } ?: b.spill, threshold = a.opt("threshold") { float(it, 0f, 1f) } ?: b.threshold, invert = a.opt("invert") { bool(it) } ?: b.invert)
        }
        val after: LayeredProject = if (clip != null) (p as VideoProject).let { v -> v.copy(clips = v.clips.map { if (it.id == clip.id) clip.copy(key = k) else it }) }
            else p.withLayer(layer!!.withCommon(key = k))
        muse.commit(this, "studio_set_key", p, after)
        buildJsonObject { put("keyed", k != null) }
    },
    Tool("studio_set_effects", "Set the effect stack of a video clip (clipId: blur, glow, sharpen, glitch, vignette) or a layer (layerId, in a drawing, design or video project: those plus noise, pixelate, posterize, invert, chromatic, motion_blur), applied top to bottom. The list replaces the stack, so its order is the order they apply; [] removes all.", false,
        objectSchema(projectId, "clipId" to sStr("Main-track clip id (video projects)."), "layerId" to sStr("Layer id."),
            "effects" to buildJsonObject {
                put("type", "array"); put("description", "Up to $MAX_FX effects in order.")
                putJsonObject("items") {
                    put("type", "object")
                    putJsonObject("properties") { put("type", sEnum("Effect (clips take only the first five).", *LAYER_FX.toTypedArray())); put("amount", sNum("Strength 0-1, default 0.5.", 0, 1)); put("enabled", sBool("Off keeps it in the stack without applying it.")) }
                    putJsonArray("required") { add("type") }
                }
            }, required = listOf("projectId", "effects"))) { a ->
        if (a.has("clipId") == a.has("layerId")) fail("Give either 'clipId' or 'layerId'.")
        // video clips are drawn by the export's GL shaders, which know only the first five
        val allowed = if (a.has("clipId")) FX_TYPES else LAYER_FX
        val fx = a.array("effects").mapIndexed { i, e ->
            val o = e as? JsonObject ?: fail("effects[$i] must be an object.")
            val type = (o["type"] as? JsonPrimitive)?.contentOrNull?.takeIf { it in allowed } ?: fail("effects[$i].type must be one of ${allowed.joinToString()}.")
            val amount = o["amount"]?.let { (it as? JsonPrimitive)?.floatOrNull?.takeIf { v -> v in 0f..1f } ?: fail("effects[$i].amount must be 0-1.") } ?: 0.5f
            val on = o["enabled"]?.let { (it as? JsonPrimitive)?.booleanOrNull ?: fail("effects[$i].enabled must be true or false.") } ?: true
            Fx(type, amount, on)
        }
        if (fx.size > MAX_FX) fail("At most $MAX_FX effects.")
        (anyProject(a) as? DrawingProject)?.let { d ->
            val l = d.layer(a.str("layerId"))
            muse.commit(this, "studio_set_effects", d, d.withLayer(l.copy(effects = fx)))
            return@Tool buildJsonObject { put("effects", fx.size) }
        }
        val p = layered(a)
        val after: LayeredProject = a.opt("clipId") { id ->
            val v = p as? VideoProject ?: fail("'clipId' is for video projects.")
            val c = v.clip(str(id)) ?: fail("No video clip '${str(id)}'.")
            v.copy(clips = v.clips.map { if (it.id == c.id) c.copy(effects = fx) else it })
        } ?: p.layer(a.str("layerId")).let { l -> p.withLayer(l.withCommon(effects = fx)) }
        muse.commit(this, "studio_set_effects", p, after)
        buildJsonObject { put("effects", fx.size) }
    },
    Tool("templates_list", "List bundled templates (posters, thumbnails, video titles) to start a project from.", true, objectSchema()) {
        buildJsonObject {
            put("templates", buildJsonArray {
                TEMPLATES.forEach { t -> add(buildJsonObject { put("id", t.id); put("title", t.title); put("kind", t.kind); put("width", t.width); put("height", t.height) }) }
            })
        }
    },
    Tool("studio_create_from_template", "Create a design or video project from a template; then edit its text and shapes like any project.", false,
        objectSchema("templateId" to sEnum("Template id from templates_list.", *TEMPLATES.map { it.id }.toTypedArray()), "name" to sStr("Project name, default the template's title."),
            required = listOf("templateId"))) { a ->
        val t = TEMPLATES.first { it.id == a.choice("templateId", TEMPLATES.map { it.id }) }
        val p = t.build(muse.newId(), a.opt("name") { name(it) } ?: t.title) { muse.newId() }
        muse.commit(this, "studio_create_from_template", null, p)
        buildJsonObject { put("projectId", p.id); put("kind", t.kind) }
    },
    Tool("studio_add_video_clip", "Add a video (or a still image) to the main track. Clips play one after another, each fitted into the frame.", false,
        objectSchema(projectId, "assetId" to sStr("Video or image asset id from assets_search."),
            "index" to sInt("Position on the track, default the end.", 0, Limits.MAX_CLIPS),
            "trimStartMs" to ms("Video: where in the source to start. Default 0."), "trimEndMs" to ms("Video: where in the source to stop. Default its end."),
            "durationMs" to ms("Image: how long to show it. Default 3000."), "ripple" to sBool("Ripple: overlays, audio and markers after the change move with it, so no gap or overlap opens. Default false."),
            required = listOf("projectId", "assetId"))) { a ->
        val p = video(a)
        if (p.clips.size >= Limits.MAX_CLIPS) fail("A video can have at most ${Limits.MAX_CLIPS} clips.")
        val asset = media(a.str("assetId"), "video", "image")
        val (s, e) = if (asset.type == "image") {
            if (a.has("trimStartMs") || a.has("trimEndMs")) fail("Images take 'durationMs', not trims.")
            0L to (a.opt("durationMs") { ms(it) } ?: 3000L).also { if (it < Limits.MIN_CLIP_MS) fail("'durationMs' must be at least ${Limits.MIN_CLIP_MS}.") }
        } else {
            if (a.has("durationMs")) fail("For a video clip use trimStartMs/trimEndMs instead of durationMs.")
            a.trim(asset, null, null)
        }
        val c = VideoClip(muse.newId(), asset.id, s, e)
        val i = a.opt("index") { int(it, 0, Limits.MAX_CLIPS) }?.coerceAtMost(p.clips.size) ?: p.clips.size
        val after = p.copy(clips = p.clips.toMutableList().apply { add(i, c) }).checkLength().let { n ->
            // ripple insert: what was at the insert point and after it moves along by the new clip's length
            if (a.opt("ripple") { bool(it) } == true) n.rippled(if (i < p.clips.size) p.clipStarts()[i] else p.durationMs, n.durationMs - p.durationMs) else n
        }
        muse.commit(this, "studio_add_video_clip", p, after)
        buildJsonObject { put("clipId", c.id); put("startsAtMs", after.clipStarts()[i]); put("lengthMs", c.lengthMs); put("videoDurationMs", after.durationMs) }
    },
    Tool("studio_add_video_layer", "Picture-in-picture: play a video on its own track above the main clips, in a box you place. It starts at startMs and lasts as long as its (trimmed, sped-up) video. Default: 40% wide, top-right corner.", false,
        objectSchema(projectId, "assetId" to sStr("Video asset id from assets_search."), "startMs" to ms("When it appears on the timeline. Default 0."),
            "trimStartMs" to ms("Where in the source to start. Default 0."), "trimEndMs" to ms("Where in the source to stop. Default its end."),
            "x" to coord("Left."), "y" to coord("Top."), "width" to size("Width; height follows the video's shape unless given."), "height" to size("Height."),
            "fit" to sEnum("fill (default) or fit.", *FITS.toTypedArray()), "volume" to sNum("0 = silent, 1 = original.", 0, 2), "name" to sStr("Layer name."),
            required = listOf("projectId", "assetId"))) { a ->
        val p = video(a)
        if (p.layers.size >= Limits.MAX_LAYERS) fail("A project can have at most ${Limits.MAX_LAYERS} layers.")
        if (p.layers.count { it is VideoLayer } >= Limits.MAX_VIDEO_TRACKS) fail("A video can have at most ${Limits.MAX_VIDEO_TRACKS} picture-in-picture tracks.")
        val asset = media(a.str("assetId"), "video")
        val (s, e) = a.trim(asset, null, null)
        val m = Limits.MAX_COORD
        val w = a.opt("width") { float(it, 1f, m) } ?: p.width * 0.4f
        val h = a.opt("height") { float(it, 1f, m) } ?: (w * asset.height / asset.width.coerceAtLeast(1)).takeIf { it > 0 } ?: w * 9 / 16
        val l = VideoLayer(muse.newId(), a.opt("name") { name(it) } ?: asset.name.take(100), a.opt("x") { float(it, -m, m) } ?: (p.width - w - p.width * 0.04f),
            a.opt("y") { float(it, -m, m) } ?: p.height * 0.04f, w, h, asset.id, s, e, a.opt("volume") { float(it, 0f, 2f) } ?: 1f,
            fit = a.opt("fit") { choice(it, FITS) } ?: "fill")
        val start = a.opt("startMs") { ms(it) } ?: 0L
        if (start >= p.durationMs) fail(if (p.clips.isEmpty()) "Add a main clip first (studio_add_video_clip): picture-in-picture plays over it." else "startMs is past the end of the video (${p.durationMs} ms).")
        val after = p.copy(layers = p.layers + l, timing = p.timing + (l.id to TimeRange(start, start + l.lengthMs)))
        muse.commit(this, "studio_add_video_layer", p, after)
        buildJsonObject { put("layerId", l.id); put("startMs", start); put("endMs", start + l.lengthMs) }
    },
    Tool("studio_set_clip_transform", "Place a main-track clip in the frame: crop it, fit (whole picture, bars) or fill (cover, cut overflow), then move, scale and turn it. Give only what changes; reset puts it back.", false,
        objectSchema(projectId, "clipId" to sStr("Main-track clip id."), "x" to sNum("Move the centre right by px.", -20000, 20000), "y" to sNum("Move the centre down by px.", -20000, 20000),
            "scale" to sNum("Size factor, 1 = fitted.", 0.1, 10), "rotation" to sNum("Degrees clockwise.", -360, 360), cropProp,
            "fit" to sEnum("fit (default) or fill.", *FITS.toTypedArray()), "reset" to sBool("Back to centred, fitted, uncropped."),
            required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val c = p.clip(a.str("clipId")) ?: fail("No video clip '${a.str("clipId")}'.")
        val b = if (a.opt("reset") { bool(it) } == true) c.copy(x = 0f, y = 0f, scale = 1f, rotation = 0f, crop = null, fit = "fit") else c
        val n = b.copy(x = a.opt("x") { float(it, -20000f, 20000f) } ?: b.x, y = a.opt("y") { float(it, -20000f, 20000f) } ?: b.y,
            scale = a.opt("scale") { float(it, 0.1f, 10f) } ?: b.scale, rotation = a.opt("rotation") { float(it, -360f, 360f) } ?: b.rotation,
            crop = if (a.has("crop")) a.crop() else b.crop, fit = a.opt("fit") { choice(it, FITS) } ?: b.fit)
        muse.commit(this, "studio_set_clip_transform", p, p.copy(clips = p.clips.map { if (it.id == c.id) n else it }))
        buildJsonObject { put("clipId", c.id) }
    },
    Tool("studio_set_speed", "Change how fast a video plays: a main-track clip (clipId) or a picture-in-picture layer (layerId). Give a constant speed, a ready-made curve (montage, hero, bullet, jump_cut, flash_in, flash_out), or your own ramp; 'none' goes back to constant speed. The clip's length on the timeline changes with it.", false,
        objectSchema(projectId, "clipId" to sStr("Main-track video clip id."), "layerId" to sStr("Video layer id."),
            "speed" to sNum("Constant speed: 0.5 = half, 2 = double.", MIN_SPEED, MAX_SPEED),
            "curve" to sEnum("Ready-made speed curve, or none.", "none", *SPEED_CURVES.keys.toTypedArray()),
            "ramp" to buildJsonObject {
                put("type", "array"); put("description", "Own curve: [[at 0-1, speed], ...], at least 2 points from 0 to 1, speeds $MIN_SPEED-$MAX_SPEED.")
                putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } }
            },
            "keepPitch" to sBool("Keep the voice's pitch at other speeds (default true)."), required = listOf("projectId"))) { a ->
        val p = video(a)
        if (a.has("clipId") == a.has("layerId")) fail("Give either 'clipId' or 'layerId'.")
        val given = listOf("speed", "curve", "ramp").count { a.has(it) }
        if (given > 1) fail("Give one of 'speed', 'curve' or 'ramp'.")
        fun ramp(): List<SpeedKey>? = when {
            a.has("ramp") -> a.array("ramp").map { e ->
                val v = (e as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull ?: fail("'ramp' points are [at, speed] numbers.") } ?: fail("'ramp' points are [at, speed] numbers.")
                if (v.size != 2 || v[0] !in 0f..1f || v[1] !in MIN_SPEED..MAX_SPEED) fail("Each 'ramp' point is [at 0-1, speed $MIN_SPEED-$MAX_SPEED].")
                SpeedKey(v[0], v[1])
            }.sortedBy { it.at }.also { r -> if (r.size < 2 || r.first().at != 0f || r.last().at != 1f || r.size > 20) fail("A 'ramp' needs 2 to 20 points, the first at 0 and the last at 1.") }
            else -> a.opt("curve") { choice(it, listOf("none") + SPEED_CURVES.keys) }?.let { SPEED_CURVES[it] }
        }
        val after = a.opt("clipId") { id ->
            val c = p.clip(str(id)) ?: fail("No video clip '${str(id)}'.")
            if (muse.assets.get(c.assetId)?.type == "image") fail("Still images have no speed; change how long they show with studio_trim_clip.")
            val n = c.copy(speed = a.opt("speed") { float(it, MIN_SPEED, MAX_SPEED) } ?: if (a.has("curve") || a.has("ramp")) 1f else c.speed,
                ramp = if (given == 0) c.ramp else if (a.has("speed")) null else ramp(), keepPitch = a.opt("keepPitch") { bool(it) } ?: c.keepPitch)
            p.copy(clips = p.clips.map { if (it.id == n.id) n else it }).checkLength()
        } ?: run {
            val l = p.layer(a.str("layerId")) as? VideoLayer ?: fail("Layer '${a.str("layerId")}' is not a video layer.")
            val n = l.copy(speed = a.opt("speed") { float(it, MIN_SPEED, MAX_SPEED) } ?: if (a.has("curve") || a.has("ramp")) 1f else l.speed,
                ramp = if (given == 0) l.ramp else if (a.has("speed")) null else ramp(), keepPitch = a.opt("keepPitch") { bool(it) } ?: l.keepPitch)
            p.copy(layers = p.layers.map { if (it.id == n.id) n else it }).retimed(n)
        }
        muse.commit(this, "studio_set_speed", p, after)
        buildJsonObject { put("videoDurationMs", after.durationMs); (a.opt("clipId") { str(it) } ?: a.str("layerId")).let { put("id", it) } }
    },
    Tool("studio_add_audio_track", "Add music or a voice-over from an audio asset, starting at startMs on the timeline.", false,
        objectSchema(projectId, "assetId" to sStr("Audio asset id from assets_search."), "startMs" to ms("Where on the timeline it starts. Default 0."),
            "trimStartMs" to ms("Where in the source to start. Default 0."), "trimEndMs" to ms("Where in the source to stop. Default its end, or the end of the video."),
            "volume" to sNum("0 = silent, 1 = original.", 0, 2), "track" to sInt("Audio lane 0-${Limits.MAX_AUDIO_TRACKS - 1}, see studio_set_audio_track. Default 0.", 0, Limits.MAX_AUDIO_TRACKS - 1),
            required = listOf("projectId", "assetId"))) { a ->
        val p = video(a)
        if (p.audio.size >= Limits.MAX_AUDIO) fail("A video can have at most ${Limits.MAX_AUDIO} audio clips.")
        val asset = media(a.str("assetId"), "audio")
        val start = a.opt("startMs") { ms(it) } ?: 0L
        val trimStart = a.opt("trimStartMs") { ms(it) } ?: 0L
        // by default stop where the video ends, so music does not run on in silence
        val fitEnd = if (p.durationMs > start) min(asset.durationMs ?: Long.MAX_VALUE, trimStart + p.durationMs - start) else null
        val (s, e) = a.trim(asset, trimStart, fitEnd)
        val c = AudioClip(muse.newId(), asset.id, start, s, e, a.opt("volume") { float(it, 0f, 2f) } ?: 1f, track = a.opt("track") { int(it, 0, Limits.MAX_AUDIO_TRACKS - 1) } ?: 0)
        muse.commit(this, "studio_add_audio_track", p, p.copy(audio = p.audio + c))
        buildJsonObject { put("clipId", c.id); put("startMs", start); put("lengthMs", c.lengthMs) }
    },
    Tool("studio_set_audio", "Shape the loudness of an audio clip, or of a main-track video clip's sound, over time: fade in and out (ms), and/or volume keys — [[ms into the clip, volume 0-2], ...] with straight lines between (they replace the flat volume; [] removes them).", false,
        objectSchema(projectId, "clipId" to sStr("The audio clip or video clip."), "fadeInMs" to ms("Fade in from silence, ms."), "fadeOutMs" to ms("Fade out to silence, ms."),
            "volumeKeys" to buildJsonObject { put("type", "array"); put("description", "[[atMs, volume], ...], at most 32."); putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } } },
            required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val c: Loudness = p.audioClip(a.str("clipId")) ?: p.clip(a.str("clipId")) ?: fail("No audio or video clip '${a.str("clipId")}'.")
        val fin = a.opt("fadeInMs") { ms(it) } ?: c.fadeInMs
        val fout = a.opt("fadeOutMs") { ms(it) } ?: c.fadeOutMs
        if (fin + fout > c.lengthMs) fail("The fades (${fin + fout} ms) are longer than the clip (${c.lengthMs} ms).")
        val keys = a.opt("volumeKeys") { k -> array(k).map { e ->
            val v = (e as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull ?: fail("Each volume key is [atMs, volume].") } ?: fail("Each volume key is [atMs, volume].")
            if (v.size != 2 || v[0] !in 0f..c.lengthMs.toFloat() || v[1] !in 0f..2f) fail("Each volume key is [atMs within the clip, volume 0-2].")
            VolumeKey(v[0].toLong(), v[1])
        }.sortedBy { it.atMs }.distinctBy { it.atMs }.also { if (it.size > 32) fail("At most 32 volume keys.") } } ?: c.volumeKeys
        val after = when (c) {
            is AudioClip -> c.copy(fadeInMs = fin, fadeOutMs = fout, volumeKeys = keys).let { n -> p.copy(audio = p.audio.map { if (it.id == n.id) n else it }) }
            else -> (c as VideoClip).copy(fadeInMs = fin, fadeOutMs = fout, volumeKeys = keys).let { n -> p.copy(clips = p.clips.map { if (it.id == n.id) n else it }) }
        }
        muse.commit(this, "studio_set_audio", p, after)
        buildJsonObject { put("fadeInMs", fin); put("fadeOutMs", fout); put("volumeKeys", keys.size) }
    },
    Tool("studio_set_audio_track", "Set an audio lane's own controls: name, volume, mute, solo, and ducking. Mark the narration lane voice=true and give music lanes duck (0-1): they get that much quieter while a voice clip plays.", false,
        objectSchema(projectId, "track" to sInt("Lane 0-${Limits.MAX_AUDIO_TRACKS - 1}.", 0, Limits.MAX_AUDIO_TRACKS - 1), "name" to sStr("Lane name."), "volume" to sNum("Lane volume, 0-2.", 0, 2),
            "muted" to sBool("Silence the lane."), "solo" to sBool("Play only solo lanes."), "voice" to sBool("This lane is narration: it ducks the others."),
            "duck" to sNum("How much quieter this lane gets under a voice lane, 0 (not at all) to 1 (silent).", 0, 1), required = listOf("projectId", "track"))) { a ->
        val p = video(a)
        val i = a.int("track", 0, Limits.MAX_AUDIO_TRACKS - 1)
        val t = p.audioTrack(i)
        val n = t.copy(name = a.opt("name") { str(it).take(40) } ?: t.name, volume = a.opt("volume") { float(it, 0f, 2f) } ?: t.volume,
            muted = a.opt("muted") { bool(it) } ?: t.muted, solo = a.opt("solo") { bool(it) } ?: t.solo, voice = a.opt("voice") { bool(it) } ?: t.voice,
            duck = a.opt("duck") { float(it, 0f, 1f) } ?: t.duck)
        val lanes = (0..maxOf(i, p.audioTracks.lastIndex)).map { if (it == i) n else p.audioTrack(it) }
        muse.commit(this, "studio_set_audio_track", p, p.copy(audioTracks = lanes))
        buildJsonObject { put("track", i) }
    },
    Tool("studio_crossfade_audio", "Crossfade two audio clips: the second moves to start durationMs before the first ends, the first fades out and the second fades in over that time.", false,
        objectSchema(projectId, "fromClipId" to sStr("The audio clip that ends."), "toClipId" to sStr("The audio clip that follows."), "durationMs" to ms("Crossfade length, default 1000."),
            required = listOf("projectId", "fromClipId", "toClipId"))) { a ->
        val p = video(a)
        val from = p.audioClip(a.str("fromClipId")) ?: fail("No audio clip '${a.str("fromClipId")}'.")
        val to = p.audioClip(a.str("toClipId")) ?: fail("No audio clip '${a.str("toClipId")}'.")
        if (from.id == to.id) fail("Crossfade two different clips.")
        val d = a.opt("durationMs") { ms(it) } ?: 1000L
        if (d < 1 || d > minOf(from.lengthMs, to.lengthMs) / 2) fail("'durationMs' must be 1 to ${minOf(from.lengthMs, to.lengthMs) / 2} ms (half the shorter clip).")
        val start = from.startMs + from.lengthMs - d
        val next = p.audio.map { when (it.id) { from.id -> it.copy(fadeOutMs = d); to.id -> it.copy(startMs = start, fadeInMs = d); else -> it } }
        muse.commit(this, "studio_crossfade_audio", p, p.copy(audio = next))
        buildJsonObject { put("toStartMs", start) }
    },
    Tool("studio_trim_clip", "Trim a video or audio clip, change its volume, or (audio) move it on the timeline. Give only what changes.", false,
        objectSchema(projectId, "clipId" to sStr("Clip id from projects_get_state."), "trimStartMs" to ms("New start in the source."), "trimEndMs" to ms("New end in the source."),
            "durationMs" to ms("Image clips: new duration."), "volume" to sNum("0 = silent, 1 = original.", 0, 2), "startMs" to ms("Audio only: new position on the timeline."),
            "track" to sInt("Audio only: move to this lane.", 0, Limits.MAX_AUDIO_TRACKS - 1),
            "ripple" to sBool("Ripple: overlays, audio and markers after the change move with it, so no gap or overlap opens. Default false."),
            "toNextMarker" to sBool("Main-track clips: make the clip end on the first marker after its start (a beat); later clips follow, while music, overlays and markers stay put. Do it clip after clip to cut a slideshow to the beat."),
            required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val id = a.str("clipId")
        if (a.opt("toNextMarker") { bool(it) } == true) {
            val c = p.clip(id) ?: fail("'toNextMarker' is for main-track clips.")
            if (listOf("trimStartMs", "trimEndMs", "durationMs").any(a::has)) fail("Give 'toNextMarker' or a trim, not both.")
            if (c.ramp != null) fail("The clip has a speed curve; set a plain speed first.")
            val i = p.clips.indexOf(c)
            val start = p.clipStarts()[i]
            val target = p.markers.firstOrNull { it.atMs >= start + Limits.MIN_CLIP_MS }?.atMs ?: fail("No marker after the clip's start.")
            val asset = muse.assets.get(c.assetId) ?: fail("The asset of clip '$id' is missing.")
            // the length on the timeline is target - start, plus what the next clip's transition overlaps
            val played = target - start + p.overlapMs(i + 1)
            val end = c.trimStartMs + (played * c.speed).toLong()
            if (asset.type != "image" && end > (asset.durationMs ?: c.trimEndMs)) fail("The clip's video is too short to reach the marker at $target ms.")
            muse.commit(this, "studio_trim_clip", p, p.copy(clips = p.clips.map { if (it.id == id) it.copy(trimEndMs = end) else it }).checkLength())
            return@Tool buildJsonObject { put("clipId", id); put("endsAtMs", target) }
        }
        val after = p.clip(id)?.let { c ->
            if (a.has("track")) fail("'track' only applies to audio clips.")
            if (a.has("startMs")) fail("'startMs' only applies to audio clips; reorder video clips with studio_move_clip.")
            val asset = muse.assets.get(c.assetId) ?: fail("The asset of clip '$id' is missing.")
            val n = if (asset.type == "image") {
                if (a.has("trimStartMs") || a.has("trimEndMs")) fail("Image clips take 'durationMs', not trims.")
                c.copy(trimEndMs = a.opt("durationMs") { ms(it) }?.also { if (it < Limits.MIN_CLIP_MS) fail("'durationMs' must be at least ${Limits.MIN_CLIP_MS}.") } ?: c.trimEndMs)
            } else {
                if (a.has("durationMs")) fail("Video clips take trimStartMs/trimEndMs.")
                val (s, e) = a.trim(asset, c.trimStartMs, c.trimEndMs); c.copy(trimStartMs = s, trimEndMs = e)
            }
            val i = p.clips.indexOf(c)
            p.copy(clips = p.clips.map { if (it.id == id) n.copy(volume = a.opt("volume") { float(it, 0f, 2f) } ?: n.volume) else it }).checkLength().let { t ->
                if (a.opt("ripple") { bool(it) } == true) t.rippled(p.clipStarts()[i] + c.lengthMs, t.durationMs - p.durationMs) else t
            }
        } ?: p.audioClip(id)?.let { c ->
            if (a.has("durationMs")) fail("Audio clips take trimStartMs/trimEndMs.")
            val asset = muse.assets.get(c.assetId) ?: fail("The asset of clip '$id' is missing.")
            val (s, e) = a.trim(asset, c.trimStartMs, c.trimEndMs)
            val n = c.copy(trimStartMs = s, trimEndMs = e, volume = a.opt("volume") { float(it, 0f, 2f) } ?: c.volume, startMs = a.opt("startMs") { ms(it) } ?: c.startMs,
                track = a.opt("track") { int(it, 0, Limits.MAX_AUDIO_TRACKS - 1) } ?: c.track)
            p.copy(audio = p.audio.map { if (it.id == id) n else it })
        } ?: fail("No clip '$id'. Clips: ${(p.clips.map { it.id } + p.audio.map { it.id }).joinToString()}.")
        muse.commit(this, "studio_trim_clip", p, after)
        buildJsonObject { put("clipId", id); put("videoDurationMs", after.durationMs) }
    },
    Tool("studio_freeze_frame", "Hold a video clip's picture still: at atMs (on the timeline, inside the clip) the clip pauses on that frame for durationMs, then plays on. What comes later moves along unless ripple is false.", false,
        objectSchema(projectId, "clipId" to sStr("Video clip id."), "atMs" to ms("Timeline moment inside the clip to freeze."),
            "durationMs" to sInt("How long to hold, default 2000.", Limits.MIN_CLIP_MS.toInt(), 60000),
            "ripple" to sBool("Move overlays, audio and markers after the freeze along with it. Default true."), required = listOf("projectId", "clipId", "atMs"))) { a ->
        val p = video(a)
        if (p.clips.size + 2 > Limits.MAX_CLIPS) fail("A video can have at most ${Limits.MAX_CLIPS} clips.")
        val c = p.clip(a.str("clipId")) ?: fail("No video clip '${a.str("clipId")}'.")
        if (muse.assets.get(c.assetId)?.type != "video") fail("'${c.id}' is a still already.")
        val i = p.clips.indexOf(c)
        val start = p.clipStarts()[i]
        val played = a.ms("atMs") - start
        if (played !in 0..c.lengthMs) fail("'atMs' must be inside the clip (it runs from $start to ${start + c.lengthMs} ms).")
        val src = (c.trimStartMs + c.sourceAt(played)).coerceIn(c.trimStartMs, c.trimEndMs - 1)
        val px = muse.platform.videoFrame(c.assetId, src)
        val png = muse.platform.png(px)
        val asset = muse.assets.add(muse.newId(), "Freeze ${p.name} ${src} ms".take(100), png, "image/png", px.width, px.height, p.id, muse.clock(), hidden = true)
        val hold = a.opt("durationMs") { int(it, Limits.MIN_CLIP_MS.toInt(), 60000).toLong() } ?: 2000L
        // the still wears the clip's look and placement, so the pause does not jump
        val still = VideoClip(muse.newId(), asset.id, 0, hold, volume = 0f, adjust = c.adjust, effects = c.effects, mask = c.mask, key = c.key,
            x = c.x, y = c.y, scale = c.scale, rotation = c.rotation, crop = c.crop, fit = c.fit)
        val cut = src - c.trimStartMs
        val parts = when {
            cut < Limits.MIN_CLIP_MS -> listOf(still, c)
            c.trimEndMs - src < Limits.MIN_CLIP_MS -> listOf(c, still)
            else -> { val f = cut.toFloat() / c.spanMs; listOf(c.copy(trimEndMs = src, ramp = subRamp(c, 0f, f)), still, c.copy(id = muse.newId(), trimStartMs = src, ramp = subRamp(c, f, 1f), transition = "cut")) }
        }
        val n = p.copy(clips = p.clips.take(i) + parts + p.clips.drop(i + 1)).checkLength()
        val after = if (a.opt("ripple") { bool(it) } != false) n.rippled(start + played, n.durationMs - p.durationMs) else n
        muse.commit(this, "studio_freeze_frame", p, after)
        buildJsonObject { put("stillClipId", still.id); put("videoDurationMs", after.durationMs) }
    },
    Tool("studio_split_clip", "Cut a video clip in two at a moment on the timeline (atMs), or with atMarkers at every marker inside it (beat cuts). All pieces stay on the track; camera keys go with the piece they fall in.", false,
        objectSchema(projectId, "clipId" to sStr("Video clip id."), "atMs" to ms("Timeline position inside that clip."), "atMarkers" to sBool("Cut at every marker inside the clip instead."),
            required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val c0 = p.clip(a.str("clipId")) ?: fail("No video clip '${a.str("clipId")}'.")
        val start = p.clipStarts()[p.clips.indexOf(c0)]
        val atMarkers = a.opt("atMarkers") { bool(it) } == true
        if (atMarkers == a.has("atMs")) fail("Give 'atMs' or 'atMarkers'.")
        // cut points as time into the clip; marker cuts too close to an edge or each other are skipped
        val cuts = if (atMarkers) p.markers.map { it.atMs - start }.filter { it in 1 until c0.lengthMs }
            .ifEmpty { fail("No markers inside the clip.") } else listOf(a.ms("atMs") - start)
        var clips = p.clips
        var c = c0
        var offset = 0L // timeline time of the current piece's start, into the original clip
        val ids = mutableListOf(c0.id)
        for (cut in cuts.sorted()) {
            val played = cut - offset
            if (!atMarkers && played !in 1 until c.lengthMs) fail("'atMs' must be inside the clip (it runs from $start to ${start + c0.lengthMs} ms).")
            val src = c.trimStartMs + c.sourceAt(played) // speed changes turn timeline time into source time
            if (src - c.trimStartMs < Limits.MIN_CLIP_MS || c.trimEndMs - src < Limits.MIN_CLIP_MS) {
                if (atMarkers) continue
                fail("'atMs' must be at least ${Limits.MIN_CLIP_MS} ms of source inside the clip (it runs from $start to ${start + c0.lengthMs} ms).")
            }
            if (clips.size >= Limits.MAX_CLIPS) fail("A video can have at most ${Limits.MAX_CLIPS} clips.")
            val f = (src - c.trimStartMs).toFloat() / c.spanMs
            val second = c.copy(id = muse.newId(), trimStartMs = src, ramp = subRamp(c, f, 1f), transition = "cut",
                keys = c.keys.filter { it.atMs >= played }.map { it.copy(atMs = it.atMs - played) })
            val i = clips.indexOfFirst { it.id == c.id }
            clips = clips.toMutableList().apply { set(i, c.copy(trimEndMs = src, ramp = subRamp(c, 0f, f), keys = c.keys.filter { it.atMs < played })); add(i + 1, second) }
            ids += second.id; c = second; offset = cut
        }
        if (ids.size == 1) fail("Every marker is within ${Limits.MIN_CLIP_MS} ms of the clip's edges; nothing to cut.")
        muse.commit(this, "studio_split_clip", p, p.copy(clips = clips))
        buildJsonObject { put("firstClipId", c0.id); put("secondClipId", ids[1]); put("clipIds", JsonArray(ids.map(::JsonPrimitive))) }
    },
    Tool("studio_move_clip", "Move a video clip to another position on the main track. index 0 = first.", false,
        objectSchema(projectId, "clipId" to sStr("Video clip id."), "index" to sInt("New position.", 0, Limits.MAX_CLIPS), required = listOf("projectId", "clipId", "index"))) { a ->
        val p = video(a)
        val c = p.clip(a.str("clipId")) ?: fail("No video clip '${a.str("clipId")}'.")
        muse.commit(this, "studio_move_clip", p, p.copy(clips = p.clips.moved(c, a.int("index", 0, Limits.MAX_CLIPS))))
        buildJsonObject { put("clipId", c.id) }
    },
    Tool("studio_delete_clip", "Remove a video or audio clip (undoable). Overlays are removed with studio_delete_layer. Ripple delete: what came after closes up the gap (for an audio clip, the later audio clips).", false,
        objectSchema(projectId, "clipId" to sStr("Clip id."), "ripple" to sBool("Ripple: overlays, audio and markers after the change move with it, so no gap or overlap opens. Default false."), required = listOf("projectId", "clipId"))) { a ->
        val p = video(a)
        val id = a.str("clipId")
        val ripple = a.opt("ripple") { bool(it) } ?: false
        val after = when {
            p.clip(id) != null -> p.copy(clips = p.clips.filter { it.id != id }).let { n ->
                val i = p.clips.indexOfFirst { it.id == id }
                if (ripple) n.rippled(p.clipStarts()[i] + p.clips[i].lengthMs, n.durationMs - p.durationMs) else n
            }
            p.audioClip(id) != null -> p.audioClip(id)!!.let { c ->
                p.copy(audio = p.audio.filter { it.id != id }.map { o -> if (ripple && o.startMs >= c.startMs + c.lengthMs) o.copy(startMs = o.startMs - c.lengthMs) else o })
            }
            else -> fail("No clip '$id'.")
        }
        muse.commit(this, "studio_delete_clip", p, after)
        buildJsonObject { put("deleted", id) }
    },
    Tool("studio_close_gaps", "Close the gaps on the audio track: each audio clip (or just clipId) moves back to where the one before it ends (or to 0). Overlaps, such as crossfades, stay.", false,
        objectSchema(projectId, "clipId" to sStr("One audio clip; default all."), required = listOf("projectId"))) { a ->
        val p = video(a)
        val only = a.opt("clipId") { str(it).also { id -> p.audioClip(id) ?: fail("No audio clip '$id'.") } }
        val after = p.audioGapsClosed(only)
        muse.commit(this, "studio_close_gaps", p, after)
        buildJsonObject { put("moved", after.audio.zip(p.audio).count { (x, y) -> x.startMs != y.startMs }) }
    },
    Tool("studio_add_marker", "Bookmark a moment on a video's timeline, with an optional name and colour. Or, with beatsFrom, find the beats of a song (an audio clip, or a video clip's own sound) and put a 'Beat' marker on each, replacing earlier 'Beat' markers: then cut on them (studio_split_clip atMarkers, studio_trim_clip toNextMarker) and hit them (studio_apply_animation pulse/shake/flash atMarkers).", false,
        objectSchema(projectId, "atMs" to ms("When."), "name" to sStr("Label, e.g. 'Chorus'."), "color" to sColor("Flag colour."),
            "beatsFrom" to sStr("An audio or video clip id: mark its beats instead of one moment."), "sensitivity" to sNum("With beatsFrom: 0-1, higher finds softer beats; default 0.5.", 0, 1),
            "every" to sInt("With beatsFrom: keep every Nth beat, default 1 (2 = half as many cuts).", 1, 16), required = listOf("projectId"))) { a ->
        val p = video(a)
        val from = a.opt("beatsFrom") { str(it) }
        if (from == null) {
            if (p.markers.size >= Limits.MAX_MARKERS) fail("A video can have at most ${Limits.MAX_MARKERS} markers.")
            val m = Marker(muse.newId(), a.ms("atMs"), a.opt("name") { str(it, 60) } ?: "", a.opt("color") { color(it) } ?: "#FFFFC107")
            muse.commit(this, "studio_add_marker", p, p.copy(markers = (p.markers + m).sortedBy { it.atMs }))
            return@Tool buildJsonObject { put("markerId", m.id) }
        }
        if (a.has("atMs")) fail("Give 'atMs' or 'beatsFrom', not both.")
        // where the source plays on the timeline, and how its source time maps to it
        val (assetId, map) = p.audioClip(from)?.let { c -> c.assetId to { s: Long -> if (s in c.trimStartMs until c.trimEndMs) c.startMs + s - c.trimStartMs else null } }
            ?: p.clip(from)?.let { c ->
                val start = p.clipStarts()[p.clips.indexOf(c)]
                // shortcut: a speed curve is read as its average speed; beats drift on ramped clips, re-detect after ramping if that matters
                val speed = c.spanMs.toFloat() / c.lengthMs
                c.assetId to { s: Long -> if (s in c.trimStartMs until c.trimEndMs) start + ((s - c.trimStartMs) / speed).toLong() else null }
            } ?: fail("No clip '$from'.")
        val peaks = muse.platform.audioPeaks(assetId) ?: fail("That clip has no sound Muse can read.")
        val every = a.opt("every") { int(it, 1, 16) } ?: 1
        val beats = detectBeats(peaks, a.opt("sensitivity") { float(it, 0f, 1f) } ?: 0.5f).mapNotNull(map).filterIndexed { i, _ -> i % every == 0 }
        if (beats.isEmpty()) fail("No beats found; try a higher 'sensitivity'.")
        val kept = p.markers.filter { it.name != "Beat" }
        if (kept.size + beats.size > Limits.MAX_MARKERS) fail("${beats.size} beats is too many (at most ${Limits.MAX_MARKERS} markers); use 'every' 2 or more.")
        val color = a.opt("color") { color(it) } ?: "#FF4FC3F7"
        muse.commit(this, "studio_add_marker", p, p.copy(markers = (kept + beats.map { Marker(muse.newId(), it, "Beat", color) }).sortedBy { it.atMs }))
        buildJsonObject { put("beats", beats.size) }
    },
    Tool("studio_update_marker", "Rename, recolour or move a timeline marker, or delete it.", false,
        objectSchema(projectId, "markerId" to sStr("Marker id."), "atMs" to ms("New time."), "name" to sStr("New label."), "color" to sColor("New colour."),
            "delete" to sBool("Remove the marker."), required = listOf("projectId", "markerId"))) { a ->
        val p = video(a)
        val m = p.markers.firstOrNull { it.id == a.str("markerId") } ?: fail("No marker '${a.str("markerId")}'.")
        val rest = p.markers - m
        val n = m.copy(atMs = a.opt("atMs") { ms(it) } ?: m.atMs, name = a.opt("name") { str(it, 60) } ?: m.name, color = a.opt("color") { color(it) } ?: m.color)
        val delete = a.opt("delete") { bool(it) } == true
        muse.commit(this, "studio_update_marker", p, p.copy(markers = (if (delete) rest else rest + n).sortedBy { it.atMs }))
        buildJsonObject { put("markerId", m.id); put("deleted", delete) }
    },
    Tool("studio_set_background", "Change a project's background color (behind a video's clips, it shows where a clip does not fill the frame).", false,
        objectSchema(projectId, "background" to sColor("Background color."), required = listOf("projectId", "background"))) { a ->
        val p = anyProject(a)
        val c = a.color("background")
        muse.commit(this, "studio_set_background", p, when (p) { is DrawingProject -> p.copy(background = c); is DesignProject -> p.copy(background = c); is VideoProject -> p.copy(background = c) })
        buildJsonObject { put("background", c) }
    },
)

// ---------------------------------------------------------------- video helpers

private val ADJUST_KEYS = listOf("brightness", "contrast", "saturation", "hue", "look", "lookAmount")
private val adjustProps = arrayOf(
    "brightness" to sNum("-1..1, 0 = unchanged.", -1, 1), "contrast" to sNum("-1..1, 0 = unchanged.", -1, 1),
    "saturation" to sNum("-1..1, 0 = unchanged, -1 = black and white.", -1, 1),
    "hue" to sNum("Turn every colour around the colour wheel by this many degrees, 0 = unchanged.", -180, 180),
    "look" to sEnum("A film look over the colours; none removes it.", *(LOOKS + "none").toTypedArray()),
    "lookAmount" to sNum("How strongly the look shows, 0-1, default 1.", 0, 1),
)
/** [old] with the adjust values given in this call; null when everything is back to 0. */
private fun Args.adjust(old: Adjust?): Adjust? {
    val o = old ?: Adjust()
    val n = Adjust(opt("brightness") { float(it, -1f, 1f) } ?: o.brightness, opt("contrast") { float(it, -1f, 1f) } ?: o.contrast,
        opt("saturation") { float(it, -1f, 1f) } ?: o.saturation, opt("hue") { float(it, -180f, 180f) } ?: o.hue,
        opt("look") { choice(it, LOOKS + "none") }.let { if (it == null) o.look else it.takeIf { l -> l != "none" } }, opt("lookAmount") { float(it, 0f, 1f) } ?: o.lookAmount)
    return n.takeIf { it != Adjust() }
}
private fun Args.ms(k: String): Long = int(k, 0, Limits.MAX_VIDEO_MS.toInt()).toLong()
private val ms = { d: String -> sInt("$d In milliseconds.", 0, Limits.MAX_VIDEO_MS.toInt()) }
private val timingProps = arrayOf(
    "startMs" to ms("Video only: when the overlay appears. Default 0."),
    "endMs" to ms("Video only: when it disappears. Default the end of the video."),
)

private fun Args.timeRange(default: TimeRange): TimeRange {
    val r = TimeRange(opt("startMs") { ms(it) } ?: default.startMs, opt("endMs") { ms(it) } ?: default.endMs)
    if (r.endMs - r.startMs < Limits.MIN_CLIP_MS) fail("'endMs' must be at least ${Limits.MIN_CLIP_MS} ms after 'startMs'.")
    return r
}

/** Adds [l] on top; on a video it also gets its time window (default: the whole video, at least 3 s). */
private fun LayeredProject.added(l: DesignLayer, a: Args): LayeredProject {
    val after = withLayers(layers + l)
    if (after !is VideoProject) {
        if (a.has("startMs") || a.has("endMs")) fail("'startMs'/'endMs' only apply to video projects.")
        return after
    }
    return after.copy(timing = after.timing + (l.id to a.timeRange(TimeRange(0, max(after.durationMs, 3000)))))
}

private fun Muse.Ctx.media(id: String, vararg types: String): Asset =
    muse.assets.get(id)?.takeIf { it.type in types } ?: fail("No ${types.joinToString(" or ")} asset '$id'. Use assets_search.")

/** Validates a source window [trimStartMs, trimEndMs) against the asset's length. */
private fun Args.trim(asset: Asset, start: Long?, end: Long?): Pair<Long, Long> {
    val len = asset.durationMs ?: Limits.MAX_VIDEO_MS
    val s = opt("trimStartMs") { ms(it) } ?: start ?: 0L
    val e = opt("trimEndMs") { ms(it) } ?: end ?: len
    if (e > len) fail("'trimEndMs' is past the end of '${asset.name}' (${len} ms).")
    if (e - s < Limits.MIN_CLIP_MS) fail("A clip must be at least ${Limits.MIN_CLIP_MS} ms long.")
    return s to e
}

private fun VideoProject.checkLength(): VideoProject = also { if (durationMs > Limits.MAX_VIDEO_MS) fail("A video can be at most ${Limits.MAX_VIDEO_MS / 60000} minutes long.") }

private fun VideoProject.clip(id: String) = clips.firstOrNull { it.id == id }

private val keyClip = "clipId" to sStr("A main-track clip, instead of layerId: animates the clip's picture (its camera).")

/** The keys a keyframe tool works on: an overlay's (layerId) or a main-track clip's (clipId), with its window. */
private class KeyTarget(val p: VideoProject, val layerId: String?, val clipId: String?, val keys: List<Keyframe>, val startMs: Long, val windowMs: Long) {
    fun with(next: List<Keyframe>): VideoProject {
        if (next.size > Limits.MAX_KEYFRAMES) fail("At most ${Limits.MAX_KEYFRAMES} keyframes on one overlay or clip.")
        return if (clipId != null) p.copy(clips = p.clips.map { if (it.id == clipId) it.copy(keys = next) else it })
        else p.copy(keyframes = if (next.isEmpty()) p.keyframes - layerId!! else p.keyframes + (layerId!! to next))
    }
    fun result(next: List<Keyframe>) = buildJsonObject { layerId?.let { put("layerId", it) }; clipId?.let { put("clipId", it) }; put("keyframes", next.size) }
}

private fun VideoProject.keyTarget(a: Args): KeyTarget {
    if (a.has("clipId") == a.has("layerId")) fail("Give either 'layerId' (an overlay) or 'clipId' (a main-track clip).")
    a.opt("clipId") { str(it) }?.let { id ->
        val c = clip(id) ?: fail("No video clip '$id'.")
        return KeyTarget(this, null, c.id, c.keys, clipStarts()[clips.indexOf(c)], c.lengthMs)
    }
    val l = layer(a.str("layerId"))
    val w = window(l.id)
    return KeyTarget(this, l.id, null, keyframes[l.id].orEmpty(), w.startMs, w.endMs - w.startMs)
}

val FITS = listOf("fit", "fill")

/** [l] put in and its window made as long as its video plays. */
private fun VideoProject.retimed(l: VideoLayer): VideoProject {
    val start = timing[l.id]?.startMs ?: 0L
    return copy(layers = layers.map { if (it.id == l.id) l else it }, timing = timing + (l.id to TimeRange(start, start + l.lengthMs)))
}
private fun VideoProject.audioClip(id: String) = audio.firstOrNull { it.id == id }

/** The visible size of an asset after [crop], for keeping its aspect ratio. */
private fun Asset.croppedSize(crop: List<Float>?) = if (crop == null) this else
    copy(width = max(1, (width * (1 - crop[0] - crop[2])).toInt()), height = max(1, (height * (1 - crop[1] - crop[3])).toInt()))

/** [left, top, right, bottom] of everything on a drawing layer, ignoring brush width; null when empty. */
internal fun DrawingLayer.bounds(): FloatArray? {
    var (l, t, r, b) = listOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    strokes.forEach { s -> for (i in s.points.indices step 3) { l = min(l, s.points[i]); r = max(r, s.points[i]); t = min(t, s.points[i + 1]); b = max(b, s.points[i + 1]) } }
    image?.let { l = min(l, it.x); t = min(t, it.y); r = max(r, it.x + it.width); b = max(b, it.y + it.height) }
    // a fitted balloon's height is only known to the renderer: half its width is near enough for a pivot
    panels.forEach { pn -> pn.points.chunked(2).forEach { (x, y) -> l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y) } }
    balloons.forEach { o -> val hh = (if (o.height > 0f) o.height else o.width / 2) / 2; l = min(l, o.x - o.width / 2); r = max(r, o.x + o.width / 2); t = min(t, o.y - hh); b = max(b, o.y + hh) }
    return if (l > r) null else floatArrayOf(l, t, r, b)
}

/** Box [x, y, w, h] for an image: explicit values win, otherwise fitted into [fill] of the canvas and centred. */
private fun placeImage(a: Args, asset: Asset, cw: Int, ch: Int, fill: Float): FloatArray {
    val m = Limits.MAX_COORD
    val s = min(cw * fill / asset.width, ch * fill / asset.height)
    var w = a.opt("width") { float(it, 1f, m) }
    var h = a.opt("height") { float(it, 1f, m) }
    if (w == null && h == null) { w = asset.width * s; h = asset.height * s }
    else if (w == null) w = h!! * asset.width / asset.height
    else if (h == null) h = w * asset.height / asset.width
    return floatArrayOf(a.opt("x") { float(it, -m, m) } ?: (cw - w) / 2, a.opt("y") { float(it, -m, m) } ?: (ch - h!!) / 2, w, h!!)
}

// ---------------------------------------------------------------- comic balloons

private val balloonProps = arrayOf(
    "width" to sNum("Balloon width in px.", 20, Limits.MAX_CANVAS), "height" to sNum("Height in px; 0 = just tall enough for the text (default).", 0, Limits.MAX_CANVAS),
    "shape" to sEnum("oval = speech (default); box; round = rounded box; shout = spiky, for yelling; thought = cloud with trailing bubbles; whisper = dashed outline; wavy = wobbly outline, for a shaky or weak voice; narration = caption box; none = bare text, e.g. sound effects (outlined letters).", *BALLOON_SHAPES.toTypedArray()),
    "tailX" to coord("Tail tip x: point it at the speaker's mouth."), "tailY" to coord("Tail tip y."),
    "fontSize" to sNum("Letter size in px.", 6, 400), "font" to sEnum("Typeface.", *FONTS.toTypedArray()),
    "bold" to sBool("Bold letters."), "italic" to sBool("Italic letters."),
    "color" to sColor("Text colour."), "fill" to sColor("Balloon colour."), "stroke" to sColor("Outline colour."),
    "strokeWidth" to sNum("Outline width in px, 0 = none.", 0, 40),
    "rotation" to sNum("Turn in degrees, e.g. a slanted sound effect.", -360, 360),
)

/** [b] with the balloon arguments in [a] applied; the centre and tail stay on the canvas. */
private fun balloon(a: Args, b: Balloon, p: DrawingProject): Balloon {
    val (w, h) = p.width.toFloat() to p.height.toFloat()
    val tail = a.has("tailX") || a.has("tailY")
    if (tail && !(a.has("tailX") && a.has("tailY"))) fail("Give both tailX and tailY.")
    return b.copy(
        text = a.opt("text") { str(it, 2000) } ?: b.text,
        x = a.opt("x") { float(it, 0f, w) } ?: b.x, y = a.opt("y") { float(it, 0f, h) } ?: b.y,
        width = a.opt("width") { float(it, 20f, Limits.MAX_CANVAS.toFloat()) } ?: b.width,
        height = a.opt("height") { float(it, 0f, Limits.MAX_CANVAS.toFloat()) } ?: b.height,
        shape = a.opt("shape") { choice(it, BALLOON_SHAPES) } ?: b.shape,
        tailX = if (tail) a.float("tailX", 0f, w) else b.tailX, tailY = if (tail) a.float("tailY", 0f, h) else b.tailY,
        fontSize = a.opt("fontSize") { float(it, 6f, 400f) } ?: b.fontSize, font = a.opt("font") { choice(it, FONTS) } ?: b.font,
        bold = a.opt("bold") { bool(it) } ?: b.bold, italic = a.opt("italic") { bool(it) } ?: b.italic,
        color = a.opt("color") { color(it) } ?: b.color, fill = a.opt("fill") { color(it) } ?: b.fill, stroke = a.opt("stroke") { color(it) } ?: b.stroke,
        strokeWidth = a.opt("strokeWidth") { float(it, 0f, 40f) } ?: b.strokeWidth,
        rotation = a.opt("rotation") { float(it, -360f, 360f) } ?: b.rotation,
    )
}

/** The layer holding panel [id], and the panel. */
private fun DrawingProject.panel(id: String): Pair<DrawingLayer, Panel> =
    layers.firstNotNullOfOrNull { l -> l.panels.firstOrNull { it.id == id }?.let { l to it } }
        ?: fail("No panel '$id' in '${this.id}'. Panels: ${layers.flatMap { l -> l.panels.map { it.id } }.joinToString().ifEmpty { "none" }}.")

/** The layer holding balloon [id], and the balloon. */
private fun DrawingProject.balloon(id: String): Pair<DrawingLayer, Balloon> =
    layers.firstNotNullOfOrNull { l -> l.balloons.firstOrNull { it.id == id }?.let { l to it } }
        ?: fail("No balloon '$id' in '${this.id}'. Balloons: ${layers.flatMap { l -> l.balloons.map { it.id } }.joinToString().ifEmpty { "none" }}.")
