package app.muse.core

import kotlinx.serialization.json.*
import java.util.Base64
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object Limits {
    const val MIN_CANVAS = 16
    const val MAX_CANVAS = 8192
    const val MAX_LAYERS = 100
    const val MAX_POINTS = 10_000
    const val MAX_STROKES_PER_LAYER = 20_000
    const val MAX_TEXT = 2_000
    const val MAX_COORD = 100_000f
    const val MAX_PREVIEW = 2048
    const val MAX_EXPORT = 8192
}

/** Size presets shared by Drawing and Studio. */
val PRESETS = linkedMapOf("1:1" to (1080 to 1080), "4:5" to (1080 to 1350), "9:16" to (1080 to 1920), "16:9" to (1920 to 1080))

private val projectId = "projectId" to sStr("Project id from projects_list or a create tool.")
private val layerId = "layerId" to sStr("Layer id from projects_get_state or an add tool.")
private val coord = { d: String -> sNum(d, -Limits.MAX_COORD, Limits.MAX_COORD) }
private val size = { d: String -> sNum(d, 1, Limits.MAX_COORD) }
private val opacity = "opacity" to sNum("0 = invisible, 1 = opaque.", 0, 1)
private val presetOrSize = arrayOf(
    "preset" to sEnum("Aspect-ratio preset. Give either this or width and height.", *PRESETS.keys.toTypedArray()),
    "width" to sInt("Canvas width in px.", Limits.MIN_CANVAS, Limits.MAX_CANVAS),
    "height" to sInt("Canvas height in px.", Limits.MIN_CANVAS, Limits.MAX_CANVAS),
    "background" to sColor("Background color, default white."),
)

private fun Args.canvasSize(): Pair<Int, Int> = when {
    has("preset") -> PRESETS.getValue(choice("preset", PRESETS.keys.toList()))
    has("width") && has("height") -> int("width", Limits.MIN_CANVAS, Limits.MAX_CANVAS) to int("height", Limits.MIN_CANVAS, Limits.MAX_CANVAS)
    else -> fail("Give 'preset' or both 'width' and 'height'.")
}

private fun encode(p: Project) = museJson.encodeToJsonElement(Project.serializer(), p)

private fun summary(p: Project) = buildJsonObject {
    put("id", p.id); put("name", p.name); put("kind", p.kind)
    put("width", p.width); put("height", p.height); put("background", p.background)
    put("layerCount", when (p) { is DrawingProject -> p.layers.size; is DesignProject -> p.layers.size })
}

/** A drawing project for inspection: strokes are summarized unless asked for. */
private fun drawingState(p: DrawingProject, includeStrokes: Boolean) = buildJsonObject {
    summary(p).forEach { (k, v) -> put(k, v) }
    putJsonArray("layers") {
        p.layers.forEach { l ->
            addJsonObject {
                put("id", l.id); put("name", l.name); put("visible", l.visible); put("opacity", l.opacity)
                put("strokeCount", l.strokes.size)
                l.image?.let { put("image", museJson.encodeToJsonElement(PlacedImage.serializer(), it)) }
                if (includeStrokes) put("strokes", museJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Stroke.serializer()), l.strokes))
            }
        }
    }
    put("note", "Layers are listed bottom to top.")
}

// ---------------------------------------------------------------- lookups

private fun Muse.Ctx.anyProject(a: Args): Project = muse.get(a.str("projectId")).also { projectId = it.id }

private fun Muse.Ctx.drawing(a: Args): DrawingProject =
    anyProject(a) as? DrawingProject ?: fail("Project '${projectId}' is a design project; this tool needs a drawing project.")

private fun Muse.Ctx.design(a: Args): DesignProject =
    anyProject(a) as? DesignProject ?: fail("Project '${projectId}' is a drawing project; this tool needs a design project.")

private fun DrawingProject.layer(id: String) =
    layers.firstOrNull { it.id == id } ?: fail("No layer '$id' in '${this.id}'. Layers: ${layers.joinToString { it.id }}.")

private fun DesignProject.layer(id: String) =
    layers.firstOrNull { it.id == id } ?: fail("No layer '$id' in '${this.id}'. Layers: ${layers.joinToString { it.id }}.")

private fun DrawingProject.withLayer(l: DrawingLayer) = copy(layers = layers.map { if (it.id == l.id) l else it })
private fun DesignProject.withLayer(l: DesignLayer) = copy(layers = layers.map { if (it.id == l.id) l else it })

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

private fun Args.points(): List<Float> {
    val arr = array("points")
    if (arr.isEmpty()) fail("'points' must not be empty.")
    if (arr.size > Limits.MAX_POINTS) fail("A stroke can have at most ${Limits.MAX_POINTS} points; split it into several strokes.")
    val out = ArrayList<Float>(arr.size * 3)
    arr.forEachIndexed { i, el ->
        val p = (el as? JsonArray)?.map { it.jsonPrimitive.floatOrNull } ?: fail("points[$i] must be [x, y] or [x, y, pressure].")
        if (p.size !in 2..3 || p.any { it == null || !it.isFinite() }) fail("points[$i] must be [x, y] or [x, y, pressure] with numbers.")
        val (x, y) = p[0]!! to p[1]!!
        if (kotlin.math.abs(x) > Limits.MAX_COORD || kotlin.math.abs(y) > Limits.MAX_COORD) fail("points[$i] is out of range.")
        out += x; out += y; out += (p.getOrNull(2) ?: 1f).coerceIn(0.05f, 1f)
    }
    return out
}

private fun textHeight(text: String, fontSize: Float, lineSpacing: Float = 1f) = max(1, text.lines().size) * fontSize * 1.3f * lineSpacing

private val FONTS = listOf("sans", "serif", "mono", "condensed")
private val textStyle = arrayOf(
    "font" to sEnum("Typeface.", *FONTS.toTypedArray()),
    "lineSpacing" to sNum("Line height multiplier, default 1.", 0.5, 3),
    "shadow" to sBool("Soft drop shadow for legibility on photos."),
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
private fun DrawingLayer.transformed(dx: Float, dy: Float, scale: Float, px: Float, py: Float): DrawingLayer {
    fun x(v: Float) = px + (v - px) * scale + dx
    fun y(v: Float) = py + (v - py) * scale + dy
    return copy(
        strokes = strokes.map { s -> s.copy(size = (s.size * scale).coerceIn(0.5f, 1000f), points = s.points.mapIndexed { i, v -> when (i % 3) { 0 -> x(v); 1 -> y(v); else -> v } }) },
        image = image?.let { it.copy(x = x(it.x), y = y(it.y), width = it.width * scale, height = it.height * scale) },
    )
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
        }
    },
    Tool("projects_render_preview", "Render a project to a PNG image so you can check your work visually.", true,
        objectSchema(projectId, "maxSize" to sInt("Longest side in px, default 1024.", 64, Limits.MAX_PREVIEW), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val png = muse.platform.render(p, a.opt("maxSize") { int(it, 64, Limits.MAX_PREVIEW) } ?: 1024)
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
        val after = when (p) { is DrawingProject -> p.copy(name = name); is DesignProject -> p.copy(name = name) }
        muse.commit(this, "projects_rename", p, after)
        summary(after)
    },
    Tool("projects_duplicate", "Copy a project into a new one.", false, objectSchema(projectId, "name" to sStr("Name of the copy, default '<name> copy'."), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val name = a.opt("name") { name(it) } ?: "${p.name} copy".take(100)
        val id = muse.newId()
        val copy = when (p) { is DrawingProject -> p.copy(id = id, name = name); is DesignProject -> p.copy(id = id, name = name) }
        muse.commit(this, "projects_duplicate", null, copy)
        summary(copy)
    },
    Tool("projects_undo", "Undo the newest change to a project, whoever made it. Also restores a project deleted in this session.", false, objectSchema(projectId, required = listOf("projectId"))) { a ->
        muse.undo(this, a.str("projectId")); buildJsonObject { put("undone", true) }
    },
    Tool("projects_redo", "Redo the newest undone change to a project.", false, objectSchema(projectId, required = listOf("projectId"))) { a ->
        muse.redo(this, a.str("projectId")); buildJsonObject { put("redone", true) }
    },
    Tool("projects_undo_last_agent_transaction", "Undo the newest change made by an AI agent (one tool call). Refused if the user edited that project afterwards.", false,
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
    Tool("projects_export", "Export a project as PNG or JPEG into the phone's Pictures/Muse folder. For a drawing, layerId exports one layer on transparency (PNG).", false,
        objectSchema(projectId, "format" to sEnum("png (default, keeps transparency) or jpeg.", "png", "jpeg"),
            "maxSize" to sInt("Longest side in px, default the canvas size.", 16, Limits.MAX_EXPORT),
            "layerId" to sStr("Drawing only: export just this layer."), required = listOf("projectId"))) { a ->
        val p = anyProject(a)
        val format = a.opt("format") { choice(it, listOf("png", "jpeg")) } ?: "png"
        val lid = a.opt("layerId") { str(it) }?.also { (p as? DrawingProject ?: fail("'layerId' only applies to drawings.")).layer(it) }
        if (lid != null && format == "jpeg") fail("A single layer is exported as PNG to keep its transparency.")
        val img = muse.platform.render(p, a.opt("maxSize") { int(it, 16, Limits.MAX_EXPORT) } ?: max(p.width, p.height), lid, format)
        val base = p.name.replace(Regex("[^A-Za-z0-9 _-]"), "_") + (lid?.let { "-layer" } ?: "")
        val where = muse.platform.export(base + if (format == "jpeg") ".jpg" else ".png", img)
        buildJsonObject { put("savedTo", where); put("width", img.width); put("height", img.height) }
    },

    // ------------------------------------------------ assets
    Tool("assets_search", "Find assets (imported images, published artwork) by name and type.", true,
        objectSchema("query" to sStr("Text to match in the name; empty lists all."), "type" to sEnum("Asset type.", "image"))) { a ->
        val q = a.opt("query") { str(it) }?.lowercase().orEmpty()
        val type = a.opt("type") { choice(it, listOf("image")) }
        buildJsonArray {
            muse.assets.list().filter { q in it.name.lowercase() && (type == null || it.type == type) }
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
        objectSchema(projectId, "name" to sStr("Layer name."), required = listOf("projectId"))) { a ->
        val p = drawing(a)
        checkLayerRoom(p.layers.size)
        val l = DrawingLayer(muse.newId(), a.opt("name") { name(it) } ?: "Layer ${p.layers.size + 1}")
        muse.commit(this, "drawing_add_layer", p, p.copy(layers = p.layers + l))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("drawing_update_layer", "Change a drawing layer's name, visibility or opacity.", false,
        objectSchema(projectId, layerId, "name" to sStr("New name."), "visible" to sBool("Show or hide."), opacity, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val n = l.copy(
            name = a.opt("name") { name(it) } ?: l.name,
            visible = a.opt("visible") { bool(it) } ?: l.visible,
            opacity = a.opt("opacity") { float(it, 0f, 1f) } ?: l.opacity,
        )
        muse.commit(this, "drawing_update_layer", p, p.withLayer(n))
        buildJsonObject { put("layerId", n.id) }
    },
    Tool("drawing_reorder_layer", "Move a drawing layer in the stack. index 0 = bottom.", false,
        objectSchema(projectId, layerId, "index" to sInt("New position, 0 = bottom.", 0, Limits.MAX_LAYERS), required = listOf("projectId", "layerId", "index"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "drawing_reorder_layer", p, p.copy(layers = p.layers.moved(l, a.int("index", 0, Limits.MAX_LAYERS))))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("drawing_delete_layer", "Delete a drawing layer (undoable). A drawing keeps at least one layer.", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        if (p.layers.size == 1) fail("A drawing must keep at least one layer.")
        muse.commit(this, "drawing_delete_layer", p, p.copy(layers = p.layers - l))
        buildJsonObject { put("deleted", l.id) }
    },
    Tool("drawing_draw_stroke", "Paint one brush stroke through the given points on a drawing layer. The brush is set per call. Coordinates are canvas pixels, origin top-left.", false,
        objectSchema(projectId, layerId,
            "points" to buildJsonObject {
                put("type", "array"); put("description", "[[x, y], ...] or [[x, y, pressure 0-1], ...]; at most ${Limits.MAX_POINTS} points.")
                putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "number") } }
            },
            "color" to sColor("Brush color, default black."),
            "size" to sNum("Brush diameter in px, default 8.", 0.5, 1000),
            opacity,
            "erase" to sBool("Erase instead of paint. Default false."),
            required = listOf("projectId", "layerId", "points"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        if (l.strokes.size >= Limits.MAX_STROKES_PER_LAYER) fail("Layer '${l.id}' is full (${Limits.MAX_STROKES_PER_LAYER} strokes); add a new layer.")
        val s = Stroke(muse.newId(), a.points(), a.opt("color") { color(it) } ?: "#FF000000",
            a.opt("size") { float(it, 0.5f, 1000f) } ?: 8f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f, a.opt("erase") { bool(it) } ?: false)
        muse.commit(this, "drawing_draw_stroke", p, p.withLayer(l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id); put("points", s.points.size / 3) }
    },
    Tool("drawing_create_shape", "Draw the outline of a rectangle, ellipse or line as a stroke on a drawing layer. For a line, width and height are the offset to its end point.", false,
        objectSchema(projectId, layerId, "shape" to sEnum("Shape.", "rect", "ellipse", "line"),
            "x" to coord("Left (or line start x)."), "y" to coord("Top (or line start y)."),
            "width" to coord("Width (or line dx)."), "height" to coord("Height (or line dy)."),
            "color" to sColor("Outline color, default black."), "size" to sNum("Line thickness in px, default 8.", 0.5, 1000), opacity,
            required = listOf("projectId", "layerId", "shape", "x", "y", "width", "height"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val shape = a.choice("shape", listOf("rect", "ellipse", "line"))
        val m = Limits.MAX_COORD
        val pts = shapePoints(shape, a.float("x", -m, m), a.float("y", -m, m), a.float("width", -m, m), a.float("height", -m, m))
        val s = Stroke(muse.newId(), pts, a.opt("color") { color(it) } ?: "#FF000000", a.opt("size") { float(it, 0.5f, 1000f) } ?: 8f, a.opt("opacity") { float(it, 0f, 1f) } ?: 1f)
        muse.commit(this, "drawing_create_shape", p, p.withLayer(l.copy(strokes = l.strokes + s)))
        buildJsonObject { put("strokeId", s.id) }
    },
    Tool("drawing_transform_layer", "Move and/or scale everything on a drawing layer (strokes and image). Scaling is around the layer's content centre unless pivotX/pivotY are given.", false,
        objectSchema(projectId, layerId, "dx" to coord("Move right by this many px."), "dy" to coord("Move down by this many px."),
            "scale" to sNum("Size factor, e.g. 0.5 or 2. Default 1.", 0.05, 20), "pivotX" to coord("Scale origin x."), "pivotY" to coord("Scale origin y."),
            required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        val m = Limits.MAX_COORD
        val b = l.bounds() ?: fail("Layer '${l.id}' is empty; nothing to transform.")
        val n = l.transformed(a.opt("dx") { float(it, -m, m) } ?: 0f, a.opt("dy") { float(it, -m, m) } ?: 0f, a.opt("scale") { float(it, 0.05f, 20f) } ?: 1f,
            a.opt("pivotX") { float(it, -m, m) } ?: (b[0] + b[2]) / 2, a.opt("pivotY") { float(it, -m, m) } ?: (b[1] + b[3]) / 2)
        if (n.strokes.any { s -> s.points.any { kotlin.math.abs(it) > m } }) fail("The result would be out of range.")
        muse.commit(this, "drawing_transform_layer", p, p.withLayer(n))
        val nb = n.bounds()!!
        buildJsonObject { put("layerId", n.id); putJsonArray("bounds") { nb.forEach { add(it) } } }
    },
    Tool("drawing_clear_layer", "Remove every stroke and image from a drawing layer (undoable).", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = drawing(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "drawing_clear_layer", p, p.withLayer(l.copy(strokes = emptyList(), image = null)))
        buildJsonObject { put("layerId", l.id) }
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
    Tool("drawing_publish_to_library", "Render a drawing (or one of its layers, transparent) to PNG and add it to the Asset Library so Creative Studio can use it.", false,
        objectSchema(projectId, "layerId" to sStr("Only this layer, on a transparent background. Omit for the whole artwork."), "name" to sStr("Asset name."),
            required = listOf("projectId"))) { a ->
        val p = drawing(a)
        val lid = a.opt("layerId") { str(it) }?.also { p.layer(it) }
        val png = muse.platform.render(p, max(p.width, p.height), lid)
        val asset = muse.assets.add(muse.newId(), a.opt("name") { name(it) } ?: p.name, png.bytes, "image/png", png.width, png.height, p.id, muse.clock())
        museJson.encodeToJsonElement(Asset.serializer(), asset)
    },

    // ------------------------------------------------ Creative Studio (design)
    Tool("studio_create_design_project", "Create a design (poster, thumbnail) project.", false,
        objectSchema("name" to sStr("Project name."), *presetOrSize, required = listOf("name"))) { a ->
        val (w, h) = a.canvasSize()
        val p = DesignProject(muse.newId(), a.name(), w, h, a.opt("background") { color(it) } ?: "#FFFFFFFF")
        muse.commit(this, "studio_create_design_project", null, p)
        buildJsonObject { put("projectId", p.id); put("width", w); put("height", h) }
    },
    Tool("studio_add_text_layer", "Add a text layer on top. Text wraps inside 'width'. Defaults: x/y at 10%, width 80% of the canvas.", false,
        objectSchema(projectId, "text" to sStr("The text; \\n starts a new line."), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Wrap width."),
            "fontSize" to sNum("Font size in px, default 64.", 1, 1000), "color" to sColor("Text color, default near-black."), "bold" to sBool("Bold."),
            "align" to sEnum("Alignment inside the width.", "start", "center", "end"), *textStyle, "name" to sStr("Layer name."),
            required = listOf("projectId", "text"))) { a ->
        val p = design(a)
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
            a.opt("font") { choice(it, FONTS) } ?: "sans", ls, a.opt("shadow") { bool(it) } ?: false)
        muse.commit(this, "studio_add_text_layer", p, p.copy(layers = p.layers + l))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_add_shape_layer", "Add a rectangle or ellipse layer on top. Defaults: centred, 40% of the canvas.", false,
        objectSchema(projectId, "shape" to sEnum("Shape.", "rect", "ellipse"), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Width."), "height" to size("Height."),
            "fill" to sColor("Fill color; use #00000000 for none."), "cornerRadius" to sNum("Rounded corners (rect).", 0, Limits.MAX_COORD),
            "strokeColor" to sColor("Outline color."), "strokeWidth" to sNum("Outline width, 0 = none.", 0, 1000), *gradientProps, "name" to sStr("Layer name."),
            required = listOf("projectId", "shape"))) { a ->
        val p = design(a)
        checkLayerRoom(p.layers.size)
        val m = Limits.MAX_COORD
        val shape = a.choice("shape", listOf("rect", "ellipse"))
        val w = a.opt("width") { float(it, 1f, m) } ?: p.width * 0.4f
        val h = a.opt("height") { float(it, 1f, m) } ?: p.height * 0.4f
        val l = ShapeLayer(muse.newId(), a.opt("name") { name(it) } ?: shape,
            a.opt("x") { float(it, -m, m) } ?: (p.width - w) / 2, a.opt("y") { float(it, -m, m) } ?: (p.height - h) / 2, w, h, shape,
            a.opt("fill") { color(it) } ?: "#FF4F8CFF", a.opt("cornerRadius") { float(it, 0f, m) } ?: 0f,
            a.opt("strokeColor") { color(it) } ?: "#FF000000", a.opt("strokeWidth") { float(it, 0f, 1000f) } ?: 0f,
            a.opt("gradient") { color(it) }, a.opt("gradientAngle") { float(it, -360f, 360f) } ?: 90f)
        muse.commit(this, "studio_add_shape_layer", p, p.copy(layers = p.layers + l))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_add_image_layer", "Add an image asset (imported photo or published drawing) as a layer on top. Default: fitted in 60% of the canvas, centred, aspect kept.", false,
        objectSchema(projectId, "assetId" to sStr("Image asset id from assets_search."), "x" to coord("Left."), "y" to coord("Top."),
            "width" to size("Width."), "height" to size("Height."), cropProp, "name" to sStr("Layer name."), required = listOf("projectId", "assetId"))) { a ->
        val p = design(a)
        checkLayerRoom(p.layers.size)
        val asset = muse.assets.get(a.str("assetId"))?.takeIf { it.type == "image" } ?: fail("No image asset '${a.str("assetId")}'.")
        val crop = if (a.has("crop")) a.crop() else null
        val b = placeImage(a, asset.croppedSize(crop), p.width, p.height, 0.6f)
        val l = ImageLayer(muse.newId(), a.opt("name") { name(it) } ?: asset.name.take(100), b[0], b[1], b[2], b[3], asset.id, crop)
        muse.commit(this, "studio_add_image_layer", p, p.copy(layers = p.layers + l))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_update_layer", "Move, resize, rotate or restyle a design layer. Give only what changes. text, fontSize, color, bold, align, font, lineSpacing, shadow apply to text layers; fill, cornerRadius, strokeColor, strokeWidth, gradient, gradientAngle, removeGradient to shapes; crop to images.", false,
        objectSchema(projectId, layerId, "name" to sStr("Name."), "x" to coord("Left."), "y" to coord("Top."), "width" to size("Width."), "height" to size("Height."),
            "rotation" to sNum("Degrees clockwise around the centre.", -3600, 3600), opacity, "visible" to sBool("Show or hide."),
            "text" to sStr("Text."), "fontSize" to sNum("Font size in px.", 1, 1000), "color" to sColor("Text color."), "bold" to sBool("Bold."),
            "align" to sEnum("Alignment.", "start", "center", "end"),
            "fill" to sColor("Shape fill."), "cornerRadius" to sNum("Rounded corners.", 0, Limits.MAX_COORD),
            "strokeColor" to sColor("Shape outline color."), "strokeWidth" to sNum("Shape outline width.", 0, 1000),
            *textStyle, *gradientProps, "removeGradient" to sBool("Make the fill flat again."), cropProp,
            required = listOf("projectId", "layerId"))) { a ->
        val p = design(a)
        val l = p.layer(a.str("layerId"))
        val m = Limits.MAX_COORD
        val textKeys = listOf("text", "fontSize", "color", "bold", "align", "font", "lineSpacing", "shadow")
        val shapeKeys = listOf("fill", "cornerRadius", "strokeColor", "strokeWidth", "gradient", "gradientAngle", "removeGradient")
        if (l !is ImageLayer && a.has("crop")) fail("'crop' only applies to image layers.")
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
        }
        if (n is ShapeLayer) n = n.copy(fill = a.opt("fill") { color(it) } ?: n.fill, cornerRadius = a.opt("cornerRadius") { float(it, 0f, m) } ?: n.cornerRadius,
            strokeColor = a.opt("strokeColor") { color(it) } ?: n.strokeColor, strokeWidth = a.opt("strokeWidth") { float(it, 0f, 1000f) } ?: n.strokeWidth,
            gradient = if (a.opt("removeGradient") { bool(it) } == true) null else a.opt("gradient") { color(it) } ?: n.gradient,
            gradientAngle = a.opt("gradientAngle") { float(it, -360f, 360f) } ?: n.gradientAngle)
        if (n is ImageLayer && a.has("crop")) {
            val c = a.crop()
            n = n.copy(crop = c)
            // keep the picture undistorted: same width, height from the new visible aspect
            if (!a.has("height")) muse.assets.get(n.assetId)?.croppedSize(c)?.let { s -> n = n.withCommon(height = n.width * s.height / s.width) }
        }
        muse.commit(this, "studio_update_layer", p, p.withLayer(n))
        buildJsonObject { put("layerId", n.id) }
    },
    Tool("studio_set_layer_order", "Move a design layer in the stack. index 0 = bottom.", false,
        objectSchema(projectId, layerId, "index" to sInt("New position, 0 = bottom.", 0, Limits.MAX_LAYERS), required = listOf("projectId", "layerId", "index"))) { a ->
        val p = design(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "studio_set_layer_order", p, p.copy(layers = p.layers.moved(l, a.int("index", 0, Limits.MAX_LAYERS))))
        buildJsonObject { put("layerId", l.id) }
    },
    Tool("studio_duplicate_layer", "Copy a design layer, placed just above it and offset by 24 px.", false,
        objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = design(a)
        checkLayerRoom(p.layers.size)
        val l = p.layer(a.str("layerId"))
        val c = l.withCommon(id = muse.newId(), name = "${l.name} copy".take(100), x = l.x + 24, y = l.y + 24)
        muse.commit(this, "studio_duplicate_layer", p, p.copy(layers = p.layers.toMutableList().apply { add(indexOf(l) + 1, c) }))
        buildJsonObject { put("layerId", c.id) }
    },
    Tool("studio_delete_layer", "Delete a design layer (undoable).", false, objectSchema(projectId, layerId, required = listOf("projectId", "layerId"))) { a ->
        val p = design(a)
        val l = p.layer(a.str("layerId"))
        muse.commit(this, "studio_delete_layer", p, p.copy(layers = p.layers - l))
        buildJsonObject { put("deleted", l.id) }
    },
    Tool("studio_set_background", "Change a design or drawing project's background color.", false,
        objectSchema(projectId, "background" to sColor("Background color."), required = listOf("projectId", "background"))) { a ->
        val p = anyProject(a)
        val c = a.color("background")
        muse.commit(this, "studio_set_background", p, when (p) { is DrawingProject -> p.copy(background = c); is DesignProject -> p.copy(background = c) })
        buildJsonObject { put("background", c) }
    },
)

/** The visible size of an asset after [crop], for keeping its aspect ratio. */
private fun Asset.croppedSize(crop: List<Float>?) = if (crop == null) this else
    copy(width = max(1, (width * (1 - crop[0] - crop[2])).toInt()), height = max(1, (height * (1 - crop[1] - crop[3])).toInt()))

/** [left, top, right, bottom] of everything on a drawing layer, ignoring brush width; null when empty. */
internal fun DrawingLayer.bounds(): FloatArray? {
    var (l, t, r, b) = listOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    strokes.forEach { s -> for (i in s.points.indices step 3) { l = min(l, s.points[i]); r = max(r, s.points[i]); t = min(t, s.points[i + 1]); b = max(b, s.points[i + 1]) } }
    image?.let { l = min(l, it.x); t = min(t, it.y); r = max(r, it.x + it.width); b = max(b, it.y + it.height) }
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
