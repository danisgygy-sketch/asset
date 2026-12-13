package app.muse.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.PathEffect
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.zIndex
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.muse.app.DrawingCache
import app.muse.app.Renderer
import app.muse.app.museApp
import app.muse.core.Adjust
import app.muse.core.BLENDS
import app.muse.core.lassoSplit
import app.muse.core.Symmetry
import app.muse.core.copies
import app.muse.core.spokes
import app.muse.core.DrawingProject
import app.muse.core.LayerFolder
import app.muse.core.Ruler
import app.muse.core.Stroke as MuseStroke
import app.muse.core.BrushSpec
import app.muse.core.BrushPreset
import app.muse.core.colorToArgb
import app.muse.core.smooth
import app.muse.core.snap
import app.muse.core.DASHES
import app.muse.core.NODE
import app.muse.core.sampleNodes
import app.muse.core.PIXEL_BRUSHES
import app.muse.core.StylusConfig
import app.muse.core.Tone
import app.muse.core.Levels
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Painting first: a slim top bar, one row of tool icons, size and opacity as sliders on the canvas edge.
 * Tapping the active brush, or the colour, opens its options above the tool row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingScreen(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val project = rememberProject<DrawingProject>(id)
    if (project == null) { LaunchedEffect(Unit) { back() }; return }
    val tick = rememberTick()
    val canUndo = remember(tick) { app.muse.canUndo(id) }
    val canRedo = remember(tick) { app.muse.canRedo(id) }

    var layerId by remember { mutableStateOf(project.layers.last().id) }
    if (project.layers.none { it.id == layerId }) layerId = project.layers.last().id
    var maskEdit by remember { mutableStateOf(false) } // painting goes on the current layer's mask
    var alsoMove by remember(id) { mutableStateOf(emptySet<String>()) } // move mode: other layers that move with this one
    val target: Array<Pair<String, Any?>> = if (maskEdit) arrayOf("target" to "mask") else emptyArray()
    var color by remember { mutableStateOf("#FF111111") }
    var size by remember { mutableFloatStateOf(12f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var erase by remember { mutableStateOf(false) }
    var brush by remember { mutableStateOf("round") }
    var spec by remember { mutableStateOf<BrushSpec?>(null) } // a custom brush (tip, taper, texture…), else null
    var presetName by remember { mutableStateOf("Pen") }
    var pattern by remember { mutableStateOf<String?>(null) } // fill bucket pattern material
    var showBrushEditor by remember { mutableStateOf(false) }
    var showBrushLibrary by remember { mutableStateOf(false) }
    var libraryVersion by remember { mutableIntStateOf(0) }
    fun usePreset(p: BrushPreset) { brush = p.brush; spec = p.spec; size = p.size; opacity = p.opacity; presetName = p.name }
    var steady by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf(false) }
    var wholeFolder by remember { mutableStateOf(false) } // move mode: the current layer's whole folder (group transform)
    fun transform(vararg a: Pair<String, Any?>) = project.layers.firstOrNull { it.id == layerId }?.folder?.takeIf { wholeFolder }
        ?.let { f -> ctx.run("drawing_transform_folder", "projectId" to id, "folderId" to f, *a) }
        ?: if (alsoMove.isNotEmpty()) ctx.run("drawing_transform_layers", "projectId" to id, "layerIds" to JsonArray((alsoMove + layerId).map(::JsonPrimitive)), *a)
        else ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, *a)
    // the ruler and symmetry live on the drawing: they load with it, follow undo, and are saved a moment after they change
    var ruler by remember(id) { mutableStateOf(project.guides?.ruler) }
    var symmetry by remember(id) { mutableStateOf(project.guides?.symmetry) }
    LaunchedEffect(project.guides) { ruler = project.guides?.ruler; symmetry = project.guides?.symmetry }
    LaunchedEffect(ruler, symmetry) {
        if (ruler == project.guides?.ruler && symmetry == project.guides?.symmetry) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        ctx.run("drawing_set_guides", "projectId" to id, "ruler" to (ruler?.let(::rulerJson) ?: kotlinx.serialization.json.JsonNull),
            "symmetry" to (symmetryArgs(symmetry).firstOrNull()?.second ?: kotlinx.serialization.json.JsonNull))
    }
    // a pixel selection (magic wand, colour range, or a lasso made pixel): painting stays inside it
    var pixelSel by remember(id) { mutableStateOf<String?>(null) }
    if (pixelSel != null && app.muse.assets.get(pixelSel!!) == null) pixelSel = null
    val within: Array<Pair<String, Any?>> = pixelSel?.let { arrayOf("within" to it) } ?: emptyArray()
    var colorRange by remember { mutableStateOf(false) }
    var selMode by remember { mutableStateOf("replace") }
    var selTolerance by remember { mutableIntStateOf(32) }
    var showRefs by remember(id) { mutableStateOf(project.references.isNotEmpty()) }
    fun selectPixels(vararg a: Pair<String, Any?>) = ctx.run("drawing_select", "projectId" to id, *a)?.let { pixelSel = it.str("selectionId") }
    fun refine(vararg a: Pair<String, Any?>) = pixelSel?.let { selectPixels("from" to it, *a) }
    fun pixelAction(action: String) = pixelSel?.let { m ->
        ctx.run("drawing_selection", "projectId" to id, "layerId" to layerId, "selection" to m, "action" to action, "color" to color, "opacity" to opacity,
            *(if (action == "fill" || action == "delete") target else emptyArray()))
            ?.also { r -> r.jsonObject["layerId"]?.let { layerId = it.jsonPrimitive.content } }
    }
    var rulerMenu by remember { mutableStateOf(false) }
    var special by remember { mutableStateOf<String?>(null) } // "fill", "pick", "gradient", "lasso" or "wand": not a brush stroke
    var radial by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<List<Float>?>(null) } // the lasso outline, x, y pairs in document units
    var view by remember(id) { mutableStateOf(View()) }
    var panel by remember { mutableStateOf<String?>(null) } // "brush" while its options are open
    var showLayers by remember { mutableStateOf(false) }
    var showExports by remember { mutableStateOf(false) }
    var showStylus by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var dash by remember { mutableStateOf("solid") }
    var fillRef by remember { mutableStateOf<String?>(null) } // which lines a bucket fill reads: null = this layer, "all", or a layer id
    var fillGap by remember { mutableIntStateOf(0) }
    var fillTolerance by remember { mutableIntStateOf(32) }
    var fillExpand by remember { mutableIntStateOf(1) }
    var wholeErase by remember { mutableStateOf(false) } // vector eraser: remove every line it touches, not just the touched parts
    var pathStroke by remember { mutableStateOf<String?>(null) } // the line being reshaped with the path tool
    var pathPoint by remember { mutableStateOf<Int?>(null) }

    val export by app.exporter.status.collectAsState()
    LaunchedEffect(export.state) {
        if (export.projectId != id) return@LaunchedEffect
        if (export.state == "done") ctx.toast("Time-lapse saved to ${export.savedTo}")
        if (export.state == "failed") ctx.toast("Time-lapse failed: ${export.error}")
    }
    val cache = remember(id) { DrawingCache(app.renderer, 2048) }
    val rendered = remember(project, layerId) { cache.render(project, layerId) }
    val bitmap = remember(rendered) { rendered.asImageBitmap() }
    if (selection != null && special != "lasso") selection = null
    val layer = project.layers.first { it.id == layerId }
    if (maskEdit && layer.mask == null) maskEdit = false
    alsoMove = alsoMove.filter { o -> o != layerId && project.layers.any { it.id == o } }.toSet()
    fun mask(vararg a: Pair<String, Any?>) = ctx.run("drawing_set_layer_mask", "projectId" to id, "layerId" to layerId, *a)
    if (special == "path" && !layer.vector) special = null
    val editing = layer.strokes.firstOrNull { it.id == pathStroke && special == "path" }
    fun editPath(vararg a: Pair<String, Any?>) = editing?.let { ctx.run("drawing_edit_path", "projectId" to id, "layerId" to layerId, "strokeId" to it.id, *a) }
    fun restyle(vararg a: Pair<String, Any?>) = editing?.let { ctx.run("drawing_update_strokes", "projectId" to id, "layerId" to layerId, "strokeIds" to JsonArray(listOf(JsonPrimitive(it.id))), *a) }
    // a tap picks the nearest line (or one of its points); a drag from a point or handle reshapes it
    fun pathDone(from: Offset, to: Offset, reach: Float) {
        val hit = editing?.nodes?.let { hitPath(it, from, reach) }
        val moved = (to - from).getDistance() > reach / 4
        when {
            hit != null && moved -> editPath(*if (hit.kind == "node") arrayOf("action" to "move_node", "index" to hit.index, "dx" to to.x - from.x, "dy" to to.y - from.y)
                else arrayOf("action" to "move_handle", "index" to hit.index, "handle" to hit.kind, "x" to to.x, "y" to to.y))?.let { pathPoint = hit.index }
            hit != null -> pathPoint = hit.index
            !moved -> { pathStroke = nearestStroke(layer.strokes, to, reach)?.id; pathPoint = null }
        }
    }
    // in Move mode the active layer (or the selection) is drawn separately so it can follow the finger before the change is committed
    val split = remember(project, layerId, moving, selection, alsoMove) {
        selection?.let { splitAt(app.renderer, project, layerId, it) } ?: if (!moving) null
        else if (alsoMove.isEmpty()) splitAt(app.renderer, project, layerId) else splitAt(app.renderer, project, alsoMove + layerId)
    }
    fun select(action: String, vararg extra: Pair<String, Any?>) = selection?.let { poly ->
        val lasso = JsonArray(poly.chunked(2).map { JsonArray(it.map(::JsonPrimitive)) })
        val b = poly.chunked(2).let { pts -> floatArrayOf(pts.minOf { it[0] }, pts.minOf { it[1] }, pts.maxOf { it[0] }, pts.maxOf { it[1] }) }
        val (px, py) = (b[0] + b[2]) / 2 to (b[1] + b[3]) / 2
        ctx.run("drawing_selection", "projectId" to id, "layerId" to layerId, "lasso" to lasso, "action" to action, "pivotX" to px, "pivotY" to py, *extra)
            ?.also { r -> r.jsonObject["layerId"]?.let { layerId = it.jsonPrimitive.content } }
    }
    fun shape(pts: List<Float>) = smooth(pts, 3, steady).let { s -> ruler?.let { snap(s, 3, it) } ?: s }
    fun tool(e: Boolean, m: Boolean, opens: String?) {
        panel = if (erase == e && moving == m && special == null && panel == null) opens else null
        erase = e; moving = m; special = null; selection = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { BackButton(back) },
                expandedHeight = 48.dp,
                actions = {
                    IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo") }
                    IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo") }
                    if (pixelSel != null) IconButton({ pixelSel = null }) { Icon(MuseIcons.SelectionSlash, "Deselect") }
                    IconButton({ showRefs = !showRefs }) { Icon(MuseIcons.Images, if (showRefs) "Hide references" else "Reference pictures") }
                    IconButton({ view = view.copy(flipped = !view.flipped) }) { Icon(MuseIcons.FlipHorizontal, if (view.flipped) "Unflip view" else "Flip view") }
                    if (view != View()) IconButton({ view = View() }) { Icon(MuseIcons.ResetView, "Reset view") }
                    Box {
                        IconButton({ menu = true }) { Icon(MuseIcons.MoreVert, "More") }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Export time-lapse video") }, onClick = {
                                menu = false
                                ctx.run("projects_export", "projectId" to id, "format" to "mp4")?.let { ctx.toast("Time-lapse queued… it goes to Movies/Muse") }
                            })
                            DropdownMenuItem(text = { Text("Exports…") }, onClick = { menu = false; showExports = true })
                            DropdownMenuItem(text = { Text("Pen & touch settings…") }, onClick = { menu = false; showStylus = true })
                            DropdownMenuItem(text = { Text("Send artwork to Asset Library") }, onClick = {
                                menu = false
                                ctx.run("drawing_publish_to_library", "projectId" to id)?.let { ctx.toast("Added to the Asset Library") }
                            })
                            DropdownMenuItem(text = { Text("Send this layer (transparent)") }, onClick = {
                                menu = false
                                val name = project.layers.first { it.id == layerId }.name
                                ctx.run("drawing_publish_to_library", "projectId" to id, "layerId" to layerId, "name" to "${project.name} – $name")?.let { ctx.toast("Layer added to the Asset Library") }
                            })
                            listOf(
                                "Export PNG" to arrayOf<Pair<String, Any?>>("format" to "png"),
                                "Export JPEG" to arrayOf<Pair<String, Any?>>("format" to "jpeg"),
                                "Export this layer (PNG)" to arrayOf<Pair<String, Any?>>("layerId" to layerId),
                            ).forEach { (label, extra) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    menu = false
                                    ctx.run("projects_export", "projectId" to id, *extra)?.let { ctx.toast("Saved to ${it.str("savedTo")}") }
                                })
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.navigationBarsPadding()) {
                    if (maskEdit && !moving) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val m = layer.mask!!
                        Icon(MuseIcons.Mask, null, Modifier.size(18.dp))
                        Text("Mask: paint hides, eraser shows", style = MaterialTheme.typography.labelMedium)
                        FilterChip(!m.enabled, { mask("enabled" to !m.enabled) }, { Text("Turn off") })
                        FilterChip(m.invert, { mask("invert" to !m.invert) }, { Text("Invert") })
                        AssistChip({ mask("action" to "apply")?.let { maskEdit = false } }, { Text("Apply") })
                        AssistChip({ mask("action" to "remove")?.let { maskEdit = false } }, { Text("Delete mask") })
                        TextButton({ maskEdit = false }) { Text("Done") }
                    }
                    when {
                        moving -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val folder = project.layers.firstOrNull { it.id == layerId }?.folder
                            Text(if (wholeFolder && folder != null) "Drag to move the folder" else "Drag to move the layer", style = MaterialTheme.typography.labelMedium)
                            if (folder != null) FilterChip(wholeFolder, { wholeFolder = !wholeFolder }, { Text("Whole folder") }, leadingIcon = { Icon(MuseIcons.Folder, null, Modifier.size(18.dp)) })
                            AssistChip({ transform("scale" to 1 / 1.1f) }, { Text("Smaller") })
                            AssistChip({ transform("scale" to 1.1f) }, { Text("Bigger") })
                            AssistChip({ transform("flipX" to true) }, { Text("Flip") })
                            AssistChip({ transform("rotation" to 90) }, { Text("Turn 90°") })
                            // multi-layer transform: tick the other layers that move along
                            if (!wholeFolder) project.layers.asReversed().filter { it.id != layerId && !project.isLocked(it) }.forEach { o ->
                                FilterChip(o.id in alsoMove, { alsoMove = if (o.id in alsoMove) alsoMove - o.id else alsoMove + o.id }, { Text("+ ${o.name}") })
                            }
                        }
                        selection != null -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Drag to move", style = MaterialTheme.typography.labelMedium)
                            AssistChip({ select("move", "flipX" to true)?.let { selection = selection!!.flippedX() } }, { Text("Flip") })
                            AssistChip({ select("move", "rotation" to 90)?.let { selection = selection!!.turned90() } }, { Text("Turn 90°") })
                            AssistChip({ select("move", "scale" to 1.1f)?.let { selection = selection!!.scaled(1.1f) } }, { Text("Bigger") })
                            AssistChip({ select("move", "scale" to 1 / 1.1f)?.let { selection = selection!!.scaled(1 / 1.1f) } }, { Text("Smaller") })
                            // copy, then drag and flip the copy: one eye drawn, the other one copied
                            AssistChip({ select("copy")?.let { selection = null; special = null; moving = true; ctx.toast("Copied to a new layer: drag it into place, tap Flip to mirror") } },
                                { Text("Copy") }, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
                            AssistChip({ select("new_layer")?.let { selection = null } }, { Text("To new layer") })
                            AssistChip({ select("delete")?.let { selection = null } }, { Text("Delete") })
                            // the outline becomes a pixel selection: refine it (feather, grow) and paint inside it
                            AssistChip({ selectPixels("lasso" to JsonArray(selection!!.chunked(2).map { JsonArray(it.map(::JsonPrimitive)) }), *pixelSel.combine(selMode))
                                ?.let { selection = null; special = "wand" } }, { Text("Refine") }, leadingIcon = { Icon(MuseIcons.Selection, null, Modifier.size(18.dp)) })
                            TextButton({ selection = null }) { Text("Done") }
                        }
                        special == "path" -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (editing == null) Text("Tap a line to edit its points", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 8.dp))
                            else {
                                val count = editing.nodes!!.size / NODE
                                AssistChip({ restyle("color" to color, "size" to size, "opacity" to opacity) }, { Text("Use colour & size") }, leadingIcon = { Icon(MuseIcons.Brush, null, Modifier.size(18.dp)) })
                                DASHES.forEach { d -> FilterChip(editing.dash == d, { restyle("dash" to d) }, { Text(label(d)) }) }
                                AssistChip({ editPath("action" to "add_node", "index" to (pathPoint ?: 0).coerceAtMost(count - 2))?.let { pathPoint = (pathPoint ?: 0) + 1 } }, { Text("Add point") }, enabled = count >= 2)
                                AssistChip({ editPath("action" to "delete_node", "index" to pathPoint)?.let { pathPoint = null } }, { Text("Delete point") }, enabled = pathPoint != null && count > 2)
                                TextButton({ pathStroke = null; pathPoint = null }) { Text("Done") }
                            }
                        }
                        erase && !moving && special == null && layer.vector -> Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Vector eraser", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            FilterChip(!wholeErase, { wholeErase = false }, { Text("Touched parts") })
                            FilterChip(wholeErase, { wholeErase = true }, { Text("Whole lines") })
                        }
                        special == "wand" -> Column {
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(!colorRange, { colorRange = false }, { Text("Magic wand") })
                                FilterChip(colorRange, { colorRange = true }, { Text("Colour range") })
                                listOf("replace" to "New", "add" to "Add", "subtract" to "Subtract").forEach { (k, n) -> FilterChip(selMode == k, { selMode = k }, { Text(n) }) }
                                AssistChip({ selTolerance = FILL_TOLERANCES.next(selTolerance) }, { Text("Tolerance: $selTolerance") })
                            }
                            if (pixelSel == null) Text(if (colorRange) "Tap a colour: every pixel like it is selected" else "Tap an area to select it",
                                style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                            else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AssistChip({ refine("invert" to true) }, { Text("Invert") }, leadingIcon = { Icon(MuseIcons.SelectionInverse, null, Modifier.size(18.dp)) })
                                AssistChip({ refine("grow" to 4) }, { Text("Grow") })
                                AssistChip({ refine("grow" to -4) }, { Text("Shrink") })
                                AssistChip({ refine("feather" to 6) }, { Text("Feather") })
                                AssistChip({ pixelAction("fill") }, { Text("Fill") }, enabled = !layer.vector, leadingIcon = { Icon(MuseIcons.PaintBucket, null, Modifier.size(18.dp)) })
                                AssistChip({ pixelAction("delete") }, { Text("Clear") }, enabled = !layer.vector)
                                AssistChip({ pixelAction("copy")?.let { pixelSel = null; special = null; moving = true; ctx.toast("Copied to a new layer: drag it into place") } }, { Text("Copy") },
                                    enabled = !layer.vector, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
                                AssistChip({ pixelAction("new_layer")?.let { pixelSel = null } }, { Text("Cut to layer") }, enabled = !layer.vector)
                                TextButton({ pixelSel = null }) { Text("Deselect") }
                            }
                        }
                        special == "lasso" -> Text("Draw around what you want to select", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                        special == "gradient" -> Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Drag from the colour to clear", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            FilterChip(!radial, { radial = false }, { Text("Linear") })
                            FilterChip(radial, { radial = true }, { Text("Radial") })
                        }
                        special == "fill" -> Column {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (layer.vector) "Draw around to fill" else "Tap to fill · draw around to lasso-fill", style = MaterialTheme.typography.labelMedium)
                            if (!layer.vector) {
                                Box {
                                    var open by remember { mutableStateOf(false) }
                                    val refName = when (fillRef) { null -> "this layer"; "all" -> "all layers"; else -> project.layers.firstOrNull { it.id == fillRef }?.name ?: "this layer" }
                                    AssistChip({ open = true }, { Text("Lines: $refName") }, leadingIcon = { Icon(MuseIcons.Layers, null, Modifier.size(18.dp)) })
                                    DropdownMenu(open, { open = false }) {
                                        DropdownMenuItem(text = { Text("This layer") }, onClick = { fillRef = null; open = false })
                                        DropdownMenuItem(text = { Text("All layers") }, onClick = { fillRef = "all"; open = false })
                                        project.layers.filter { it.id != layerId }.reversed().forEach { o -> DropdownMenuItem(text = { Text(o.name) }, onClick = { fillRef = o.id; open = false }) }
                                    }
                                }
                                AssistChip({ fillGap = FILL_GAPS.next(fillGap) }, { Text(if (fillGap == 0) "Close gaps: off" else "Close gaps: $fillGap px") })
                                AssistChip({ fillTolerance = FILL_TOLERANCES.next(fillTolerance) }, { Text("Tolerance: $fillTolerance") })
                                AssistChip({ fillExpand = FILL_EXPANDS.next(fillExpand) }, { Text("Expand: $fillExpand px") })
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(pattern == null, { pattern = null }, { Text("Solid") })
                            remember(libraryVersion) { app.muse.library.materials().filter { it.kind == "pattern" || it.kind == "texture" } }.forEach { m ->
                                Box(Modifier.clip(RoundedCornerShape(10.dp)).then(if (pattern == m.id) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier).padding(3.dp)
                                    .clickable { pattern = m.id }.semantics { contentDescription = "Pattern ${m.name}" }) { MaterialSwatch(m.id, false) }
                            }
                        }
                        }
                        panel == "brush" -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip({ showBrushLibrary = true }, { Text("Library") }, leadingIcon = { Icon(MuseIcons.Swatches, null, Modifier.size(18.dp)) })
                            AssistChip({ showBrushEditor = true }, { Text("Edit brush") }, leadingIcon = { Icon(MuseIcons.Sliders, null, Modifier.size(18.dp)) })
                            val lib = remember(libraryVersion) { app.muse.library.let { l -> l.presets().sortedBy { it.id !in l.favorites() } } }
                            lib.forEach { p -> FilterChip(presetName == p.name && brush == p.brush && spec == p.spec, { usePreset(p) }, label = { Text(p.name) }) }
                            DASHES.forEach { d -> FilterChip(dash == d, { dash = d }, { Text(label(d)) }) }
                            // steadies shaky lines by averaging neighbouring points
                            AssistChip({ steady = STEADY.next(steady) }, { Text(if (steady == 0) "Steady: off" else "Steady: $steady") })
                        }
                    }
                    // the strip an artist reaches for most: colours, and which layer they paint on
                    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorRow(color, { color = it; erase = false }, Modifier.weight(1f))
                        Row(
                            Modifier.padding(start = 8.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { showLayers = true }.semantics(mergeDescendants = true) { contentDescription = "Layers" }.padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Thumb(project, layerId, 32.dp)
                            Spacer(Modifier.width(6.dp))
                            Icon(MuseIcons.Layers, null, Modifier.size(20.dp))
                            Text(" ${project.layers.indexOf(layer) + 1}/${project.layers.size}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            // the tool rail, Ibis Paint style: one tap picks a tool, tapping the active brush opens its options
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight().width(56.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToolButton(MuseIcons.Brush, "Brush", !erase && !moving && special == null) { tool(false, false, "brush") }
                    ToolButton(MuseIcons.Eraser, "Eraser", erase && !moving && special == null) { tool(true, false, null) }
                    if (layer.vector) ToolButton(MuseIcons.PenNib, "Edit path", special == "path") { tool(false, false, null); special = "path" }
                    ToolButton(MuseIcons.PaintBucket, "Fill", special == "fill") { tool(false, false, null); special = "fill" }
                    ToolButton(MuseIcons.Gradient, "Gradient", special == "gradient") { tool(false, false, null); special = "gradient" }
                    ToolButton(MuseIcons.Eyedropper, "Eyedropper", special == "pick") { tool(false, false, null); special = "pick" }
                    ToolButton(MuseIcons.Lasso, "Lasso", special == "lasso") { tool(false, false, null); special = "lasso" }
                    ToolButton(MuseIcons.MagicWand, "Select", special == "wand") { tool(false, false, null); special = "wand" }
                    ToolButton(MuseIcons.OpenWith, "Move layer", moving) { tool(erase, true, null) }
                    if (layer.mask != null) ToolButton(MuseIcons.Mask, if (maskEdit) "Stop editing the mask" else "Edit mask", maskEdit) { maskEdit = !maskEdit; if (special == "fill") special = null }
                    Box {
                        ToolButton(when { ruler?.perspective == true -> MuseIcons.Perspective; symmetry != null -> MuseIcons.Symmetry; ruler?.circle == true -> MuseIcons.RadioButtonUnchecked; else -> MuseIcons.Straighten },
                            "Rulers and symmetry", ruler != null || symmetry != null) { rulerMenu = true }
                        val (w, h) = project.width.toFloat() to project.height.toFloat()
                        DropdownMenu(rulerMenu, { rulerMenu = false }) {
                            @Composable fun item(text: String, on: Boolean, pick: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = { pick(); rulerMenu = false },
                                trailingIcon = { if (on) Icon(MuseIcons.Check, null) })
                            Text("Ruler", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                            item("No ruler", ruler == null) { ruler = null }
                            item("Straight", ruler?.let { !it.circle && !it.perspective } == true) { ruler = Ruler(false, w * 0.2f, h / 2, w * 0.8f, h / 2) }
                            item("Circle", ruler?.circle == true) { ruler = Ruler(true, w / 2, h / 2, w / 2 + min(w, h) * 0.3f, h / 2) }
                            // vanishing points start on a horizon at 40% height, the third below the picture
                            item("Perspective: 1 point", ruler?.vanish?.size == 2) { ruler = Ruler(false, 0f, 0f, 0f, 0f, listOf(w / 2, h * 0.4f)) }
                            item("Perspective: 2 points", ruler?.vanish?.size == 4) { ruler = Ruler(false, 0f, 0f, 0f, 0f, listOf(w * 0.05f, h * 0.4f, w * 0.95f, h * 0.4f)) }
                            item("Perspective: 3 points", ruler?.vanish?.size == 6) { ruler = Ruler(false, 0f, 0f, 0f, 0f, listOf(w * 0.05f, h * 0.35f, w * 0.95f, h * 0.35f, w / 2, h * 1.3f)) }
                            HorizontalDivider()
                            Text("Symmetry", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                            item("No symmetry", symmetry == null) { symmetry = null }
                            listOf("vertical" to "Mirror left-right", "horizontal" to "Mirror top-bottom", "quad" to "Four ways").forEach { (t, name) ->
                                item(name, symmetry?.type == t) { symmetry = Symmetry(t, symmetry?.cx ?: (w / 2), symmetry?.cy ?: (h / 2)) }
                            }
                            listOf(4, 6, 8, 12, 16).forEach { n -> item("Radial ×$n", symmetry?.let { it.type == "radial" && it.count == n && !it.mirror } == true) { symmetry = Symmetry("radial", symmetry?.cx ?: (w / 2), symmetry?.cy ?: (h / 2), n) } }
                            listOf(6, 8, 12).forEach { n -> item("Kaleidoscope ×$n", symmetry?.let { it.type == "radial" && it.count == n && it.mirror } == true) { symmetry = Symmetry("radial", symmetry?.cx ?: (w / 2), symmetry?.cy ?: (h / 2), n, mirror = true) } }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                DrawingCanvas(project, bitmap, split, cache, ruler, symmetry, { ruler = it }, { symmetry = it }, view, { view = it }, Modifier.fillMaxSize(),
                    outline = if (special == "lasso") selection ?: emptyList() else null,
                    mask = remember(pixelSel) { pixelSel?.let { app.renderer.image(it)?.asImageBitmap() } },
                    path = if (special == "path") PathTool(editing?.nodes, ::pathDone) else null,
                    liveStrokes = { pts ->
                        when (special) {
                            "lasso", "pick", "path", "wand" -> emptyList()
                            // a drag with the fill tool is a lasso fill: show the shape filling in
                            "fill" -> if (pts.size >= 9) listOf(MuseStroke("live", pts, color, 1f, opacity, brush = "lasso")) else emptyList()
                            "gradient" -> listOf(MuseStroke("live", pts.take(3) + pts.takeLast(3), color, 1f, opacity, brush = if (radial) "radial" else "gradient"))
                            // on the mask the paint shows as a red tint (hide) or green (show again) until it lands
                            else -> (if (maskEdit) MuseStroke("live", shape(pts), if (erase) "#8834C759" else "#88FF3B30", size, 1f, brush = brush, within = pixelSel)
                                // smudge and mixer work on pixels once the stroke lands: meanwhile a faint trail shows where
                                else if (brush in PIXEL_BRUSHES && !erase) MuseStroke("live", shape(pts), if (brush == "mixer") color else "#FF888888", size, 0.3f, within = pixelSel)
                                else MuseStroke("live", shape(pts), color, size, opacity, erase, brush, spec = if (erase) null else spec, dash = if (erase) "solid" else dash, within = pixelSel)).let { s ->
                                symmetry?.copies(s.points)?.map { s.copy(points = it) } ?: listOf(s)
                            }
                        }
                    },
                    onMoved = { d ->
                        if (selection != null) select("move", "dx" to d.x, "dy" to d.y)?.let { selection = selection!!.mapIndexed { i, v -> v + if (i % 2 == 0) d.x else d.y } }
                        else transform("dx" to d.x, "dy" to d.y)
                    }) { pts ->
                    val (x, y) = pts[0].coerceIn(0f, project.width.toFloat()) to pts[1].coerceIn(0f, project.height.toFloat())
                    when (special) {
                        "lasso" -> if (pts.size >= 9) selection = pts.chunked(3).flatMap { it.take(2) }
                        "wand" -> if (colorRange) {
                            val px = rendered.getPixel((x / project.width * rendered.width).toInt().coerceIn(0, rendered.width - 1), (y / project.height * rendered.height).toInt().coerceIn(0, rendered.height - 1))
                            selectPixels("color" to "#%08X".format(px), "tolerance" to selTolerance, *pixelSel.combine(selMode))
                        } else selectPixels("wand" to JsonArray(listOf(JsonArray(listOf(JsonPrimitive(x), JsonPrimitive(y))))), "tolerance" to selTolerance, *pixelSel.combine(selMode))
                        "gradient" -> ctx.run("drawing_gradient", "projectId" to id, "layerId" to layerId, "x1" to pts[0], "y1" to pts[1],
                            "x2" to pts[pts.size - 3], "y2" to pts[pts.size - 2], "color" to color, "opacity" to opacity, "shape" to if (radial) "radial" else "linear", *within, *target)
                        "fill" -> {
                            val pat = pattern?.let { arrayOf<Pair<String, Any?>>("pattern" to it) } ?: emptyArray()
                            val far = pts.chunked(3).any { hypot(it[0] - pts[0], it[1] - pts[1]) > 12f * project.width / 1000f }
                            if (pts.size >= 9 && far) ctx.run("drawing_fill", "projectId" to id, "layerId" to layerId, "color" to color, "opacity" to opacity, *pat, *within, *target,
                                "lasso" to JsonArray(pts.chunked(3).map { JsonArray(it.take(2).map(::JsonPrimitive)) }))
                            else if (layer.vector || maskEdit) ctx.toast(if (maskEdit) "Draw around the area: masks fill by lasso" else "Draw around the area: vector layers fill by lasso")
                            else ctx.run("drawing_fill", "projectId" to id, "layerId" to layerId, "x" to x, "y" to y, "color" to color, "opacity" to opacity, *pat, *within,
                                "reference" to (fillRef?.takeIf { r -> r == "all" || project.layers.any { it.id == r } } ?: "layer"), "gap" to fillGap, "tolerance" to fillTolerance, "expand" to fillExpand)
                        }
                        "pick" -> {
                            val px = rendered.getPixel((x / project.width * rendered.width).toInt().coerceIn(0, rendered.width - 1), (y / project.height * rendered.height).toInt().coerceIn(0, rendered.height - 1))
                            color = "#%08X".format(px); special = null
                        }
                        "path" -> Unit
                        else -> {
                            val points = JsonArray(shape(pts).chunked(3).map { JsonArray(it.map(::JsonPrimitive)) })
                            // on a vector layer the eraser cuts lines (drawing_draw_stroke does that for touched parts); whole-line erasing has its own tool
                            if (erase && layer.vector && wholeErase && !maskEdit) ctx.run("drawing_vector_erase", "projectId" to id, "layerId" to layerId, "points" to points, "size" to size, "mode" to "whole", *symmetryArgs(symmetry))
                            else ctx.run("drawing_draw_stroke", "projectId" to id, "layerId" to layerId, "points" to points,
                                "color" to color, "size" to size, "opacity" to opacity, "erase" to erase, "brush" to if (erase && brush in PIXEL_BRUSHES) "round" else brush, "dash" to dash, *symmetryArgs(symmetry), *specArgs(if (erase) null else spec), *within, *target)
                        }
                    }
                }
                if (showRefs) ReferenceWindow(project, onPick = { color = it; erase = false }, onClose = { showRefs = false }, Modifier.align(Alignment.TopStart).padding(8.dp))
                if (!moving) Surface(
                    Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        VerticalSlider("${size.roundToInt()}", "Size", size, 1f..200f) { size = it }
                        Spacer(Modifier.height(12.dp))
                        VerticalSlider("${(opacity * 100).roundToInt()}%", "Opacity", opacity, 0.05f..1f) { opacity = it }
                    }
                }
            }
        }
    }

    if (showExports) ExportsSheet { showExports = false }
    if (showStylus) StylusSheet { showStylus = false }
    if (showLayers) LayersSheet(project, layerId, { layerId = it }, onEditMask = { maskEdit = true; showLayers = false }, onDismiss = { showLayers = false })
    if (showBrushEditor) BrushEditorSheet(brush, spec, size, color, onDismiss = { showBrushEditor = false }, onChange = { spec = it; presetName = "Custom" }) { name ->
        ctx.run("brushes_save_preset", "name" to name, "brush" to brush, "size" to size, "opacity" to opacity, *specArgs(spec ?: BrushSpec(spacing = 0.05f)))
            ?.let { presetName = name; spec = spec ?: BrushSpec(spacing = 0.05f); libraryVersion++; ctx.toast("Saved “$name” to your brushes") }
    }
    if (showBrushLibrary) BrushLibrarySheet(onDismiss = { showBrushLibrary = false; libraryVersion++ }) { usePreset(it); showBrushLibrary = false; libraryVersion++ }
}

private val STEADY = listOf(0, 2, 4, 8)
private val FILL_GAPS = listOf(0, 4, 8, 16, 32)
private val FILL_TOLERANCES = listOf(32, 64, 128, 8, 16)
private val FILL_EXPANDS = listOf(1, 2, 4, 0)
private fun <T> List<T>.next(v: T) = this[(indexOf(v) + 1) % size]

@Composable
private fun ToolButton(icon: ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) =
    IconToggleButton(selected, { onClick() }, colors = IconButtonDefaults.iconToggleButtonColors(
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )) { Icon(icon, label) }

/** A 140dp upright slider (low end at the bottom), with its value above it. */
@Composable
private fun VerticalSlider(value: String, name: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(value, style = MaterialTheme.typography.labelSmall)
    Slider(
        v, onChange, valueRange = range,
        modifier = Modifier
            .semantics { contentDescription = name }
            .width(40.dp).height(140.dp) // the slot it fills, upright
            .graphicsLayer { rotationZ = 270f; transformOrigin = TransformOrigin(0f, 0f) }
            .layout { m, c ->
                val p = m.measure(Constraints(minWidth = c.minHeight, maxWidth = c.maxHeight, minHeight = c.minWidth, maxHeight = c.maxWidth))
                layout(p.height, p.width) { p.place(-p.width, 0) }
            },
    )
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
        Slider(value, onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

/** The layers below [layerId] (with the background), the layer alone, and the layers above it. */
class Split(val below: ImageBitmap, val layer: ImageBitmap, val above: ImageBitmap)

private fun splitAt(r: Renderer, p: DrawingProject, layerId: String): Split {
    val i = p.layers.indexOfFirst { it.id == layerId }
    return Split(
        r.bitmap(p.copy(layers = p.layers.take(i)), 2048).asImageBitmap(),
        r.bitmap(p, 2048, layerId).asImageBitmap(),
        r.bitmap(p.copy(background = "#00000000", layers = p.layers.drop(i + 1)), 2048).asImageBitmap(),
    )
}

/** Several layers lifted out together. shortcut: while dragging they show above the layers between them; fine for a preview. */
private fun splitAt(r: Renderer, p: DrawingProject, ids: Set<String>): Split = Split(
    r.bitmap(p.copy(layers = p.layers.filter { it.id !in ids }), 2048).asImageBitmap(),
    r.bitmap(p.copy(background = "#00000000", layers = p.layers.filter { it.id in ids }), 2048).asImageBitmap(),
    r.bitmap(p.copy(background = "#00000000", layers = emptyList()), 2048).asImageBitmap(),
)

/** Like [splitAt], with only what is inside [lasso] on the active layer lifted out. */
private fun splitAt(r: Renderer, p: DrawingProject, layerId: String, lasso: List<Float>): Split {
    val i = p.layers.indexOfFirst { it.id == layerId }
    val l = p.layers[i]
    val pieces = lassoSplit(l.strokes, lasso) { "" }
    val lifted = l.copy(strokes = pieces.filter { it.second }.map { it.first }, image = null, visible = true)
    return Split(
        r.bitmap(p.copy(layers = p.layers.take(i) + l.copy(strokes = pieces.filter { !it.second }.map { it.first })), 2048).asImageBitmap(),
        r.bitmap(p.copy(layers = listOf(lifted)), 2048, lifted.id).asImageBitmap(),
        r.bitmap(p.copy(background = "#00000000", layers = p.layers.drop(i + 1)), 2048).asImageBitmap(),
    )
}

/** How the canvas is shown: zoom, pan in screen px, turn in degrees and a left-right mirror. Painting is unaffected. */
data class View(val zoom: Float = 1f, val pan: Offset = Offset.Zero, val angle: Float = 0f, val flipped: Boolean = false)

// the lasso outline follows the selection; the pivot is its box centre, as in select()
private fun List<Float>.pivot() = chunked(2).let { p -> ((p.minOf { it[0] } + p.maxOf { it[0] }) / 2) to ((p.minOf { it[1] } + p.maxOf { it[1] }) / 2) }
private fun List<Float>.flippedX() = pivot().let { (px, _) -> mapIndexed { i, v -> if (i % 2 == 0) 2 * px - v else v } }
private fun List<Float>.scaled(f: Float) = pivot().let { (px, py) -> mapIndexed { i, v -> if (i % 2 == 0) px + (v - px) * f else py + (v - py) * f } }
private fun List<Float>.turned90() = pivot().let { (px, py) -> chunked(2).flatMap { (x, y) -> listOf(px - (y - py), py + (x - px)) } }

private val RULER_COLOR = Color(0xFF00B0FF)

/**
 * One finger or stylus paints (or, with [split], drags the active layer or selection); two fingers pan, zoom and turn the view.
 * A touch that starts on a ruler handle moves the ruler instead. Strokes and moves are committed when the finger lifts.
 * With [outline] set (the lasso tool), the finger draws a selection outline instead of paint.
 */
@Composable
private fun DrawingCanvas(
    project: DrawingProject, bitmap: ImageBitmap, split: Split?, cache: DrawingCache, ruler: Ruler?, symmetry: Symmetry?, onRuler: (Ruler) -> Unit, onSymmetry: (Symmetry) -> Unit,
    view: View, onView: (View) -> Unit, modifier: Modifier, outline: List<Float>?, mask: ImageBitmap? = null, path: PathTool? = null,
    liveStrokes: (List<Float>) -> List<MuseStroke>, onMoved: (Offset) -> Unit, onStroke: (List<Float>) -> Unit,
) {
    var moveBy by remember { mutableStateOf(Offset.Zero) }
    val currentSplit by rememberUpdatedState(split)
    val currentRuler by rememberUpdatedState(ruler)
    val rulerMoved by rememberUpdatedState(onRuler)
    val currentSymmetry by rememberUpdatedState(symmetry)
    val symmetryMoved by rememberUpdatedState(onSymmetry)
    val moveDone by rememberUpdatedState(onMoved)
    val currentView by rememberUpdatedState(view)
    val viewChanged by rememberUpdatedState(onView)
    val live = remember { mutableStateListOf<Float>() } // x, y, pressure in document units
    var box by remember { mutableStateOf(IntSize.Zero) }

    val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.92f
    val scale = fit * view.zoom
    val centre = Offset(box.width / 2f, box.height / 2f) + view.pan
    val docCentre = Offset(project.width / 2f, project.height / 2f)
    // screen = centre + turn(mirror(doc - docCentre) * scale), so a screen step maps back by undoing each part in reverse
    val toDocStep by rememberUpdatedState { d: Offset ->
        val r = Math.toRadians(-view.angle.toDouble())
        val (c, sn) = kotlin.math.cos(r).toFloat() to kotlin.math.sin(r).toFloat()
        val u = Offset(d.x * c - d.y * sn, d.x * sn + d.y * c) / scale
        if (view.flipped) Offset(-u.x, u.y) else u
    }
    val toDoc by rememberUpdatedState { p: Offset -> docCentre + toDocStep(p - centre) }
    val docScale by rememberUpdatedState(scale)
    val strokeDone by rememberUpdatedState(onStroke)
    val lassoing by rememberUpdatedState(outline != null && currentSplit == null)
    val currentPath by rememberUpdatedState(path)
    val stylus by LocalContext.current.museApp.stylus.collectAsState()
    val pen by rememberUpdatedState(stylus)
    var penSeen by remember { mutableStateOf(false) } // palm rejection starts once a pen has touched the canvas
    var pathDrag by remember { mutableStateOf<Triple<PathHit, Offset, Offset>?>(null) } // what is dragged, from, to

    Canvas(
        modifier
            .background(MaterialTheme.colorScheme.surfaceDim)
            .clipToBounds()
            .onSizeChanged { box = it }
            .semantics { contentDescription = "Drawing canvas" }
            .pointerInput(project.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = toDoc(down.position)
                    val reach = 32.dp.toPx() / docScale
                    // the ruler's handles (ends, centre and edge, or vanishing points), then the symmetry centre
                    val handles = currentRuler?.handles.orEmpty() + listOfNotNull(currentSymmetry?.let { it.cx to it.cy })
                    val grab = if (lassoing) null else handles.indexOfFirst { (x, y) -> hypot(start.x - x, start.y - y) <= reach }.takeIf { it >= 0 }
                    val pts = ArrayList<Float>()
                    val cfg = pen
                    val offset = Offset(cfg.offsetX.dp.toPx(), cfg.offsetY.dp.toPx())
                    fun add(position: Offset, pressure: Float, type: PointerType, tilt: Float = 0f) {
                        // fingers draw a little away from the finger (touch offset); the pen through its pressure curve
                        val d = toDoc(if (type == PointerType.Stylus) position else position + offset)
                        val p = if (type == PointerType.Stylus) cfg.pressure(pressure, tilt) else 1f
                        pts += d.x; pts += d.y; pts += p
                        live += d.x; live += d.y; live += p
                    }
                    if (down.type == PointerType.Stylus) penSeen = true
                    if (cfg.palmRejection && penSeen && down.type != PointerType.Stylus && !lassoing) {
                        // shortcut: a gesture that starts with a finger only moves the view, even if the pen joins; split pointers per tool if that bites
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) break
                            val v = currentView
                            viewChanged(v.copy(zoom = (v.zoom * ev.calculateZoom()).coerceIn(0.2f, 20f), pan = v.pan + ev.calculatePan(), angle = (v.angle + ev.calculateRotation()) % 360f))
                            ev.changes.forEach { it.consume() }
                        }
                        return@awaitEachGesture
                    }
                    val pathMode = currentPath
                    if (pathMode != null) {
                        val hit = pathMode.nodes?.let { hitPath(it, start, reach) }
                        var end = start
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (ev.changes.count { it.pressed } > 1) { pathDrag = null; return@awaitEachGesture }
                            end = toDoc(c.position); c.consume()
                            if (hit != null) pathDrag = Triple(hit, start, end)
                            if (!c.pressed) break
                        }
                        pathDrag = null
                        pathMode.done(start, end, reach)
                        return@awaitEachGesture
                    }
                    val moveMode = currentSplit != null
                    var last = down.position
                    if (!moveMode && grab == null) add(down.position, down.pressure, down.type)
                    down.consume()
                    var transforming = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        // with palm rejection a resting hand does not turn a pen stroke into a pinch
                        val pressed = ev.changes.filter { it.pressed && !(cfg.palmRejection && down.type == PointerType.Stylus && it.type != PointerType.Stylus) }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1) {
                            if (!transforming) { transforming = true; live.clear() }
                            val v = currentView
                            viewChanged(v.copy(zoom = (v.zoom * ev.calculateZoom()).coerceIn(0.2f, 20f), pan = v.pan + ev.calculatePan(), angle = (v.angle + ev.calculateRotation()) % 360f))
                            ev.changes.forEach { it.consume() }
                        } else if (!transforming) {
                            val c = pressed[0]
                            val r = currentRuler
                            val rh = r?.handles?.size ?: 0
                            if (grab != null && grab >= rh) {
                                val d = toDocStep(c.position - last); last = c.position
                                currentSymmetry?.let { symmetryMoved(it.copy(cx = it.cx + d.x, cy = it.cy + d.y)) }
                            } else if (grab != null && r != null && r.perspective) {
                                val d = toDocStep(c.position - last); last = c.position
                                rulerMoved(r.copy(vanish = r.vanish.mapIndexed { k, v -> if (k / 2 == grab) v + if (k % 2 == 0) d.x else d.y else v }))
                            } else if (grab != null && r != null) {
                                val d = toDocStep(c.position - last); last = c.position
                                rulerMoved(when {
                                    grab == 1 -> r.copy(x2 = r.x2 + d.x, y2 = r.y2 + d.y)
                                    r.circle -> r.copy(x1 = r.x1 + d.x, y1 = r.y1 + d.y, x2 = r.x2 + d.x, y2 = r.y2 + d.y)
                                    else -> r.copy(x1 = r.x1 + d.x, y1 = r.y1 + d.y)
                                })
                            } else if (moveMode) { moveBy += toDocStep(c.position - last); last = c.position }
                            else if (c.positionChanged()) add(c.position, c.pressure, c.type, ev.motionEvent?.let { m ->
                                (0 until m.pointerCount).firstOrNull { m.getPointerId(it).toLong() == c.id.value }?.let { m.getAxisValue(android.view.MotionEvent.AXIS_TILT, it) }
                            } ?: 0f)
                            c.consume()
                        }
                    }
                    if (grab != null) Unit
                    else if (moveMode) { if (!transforming && moveBy != Offset.Zero) moveDone(moveBy) }
                    else if (!transforming && pts.isNotEmpty()) strokeDone(pts)
                    moveBy = Offset.Zero
                    live.clear()
                }
            }
    ) {
        withTransform({
            translate(centre.x, centre.y)
            rotate(view.angle, pivot = Offset.Zero)
            scale(if (view.flipped) -scale else scale, scale, pivot = Offset.Zero)
            translate(-docCentre.x, -docCentre.y)
        }) {
            val dst = IntSize(project.width, project.height)
            val line = 2.dp.toPx() / scale
            when {
                split != null -> {
                    drawImage(split.below, dstSize = dst, filterQuality = FilterQuality.Medium)
                    drawImage(split.layer, dstOffset = IntOffset(moveBy.x.roundToInt(), moveBy.y.roundToInt()), dstSize = dst, filterQuality = FilterQuality.Medium)
                    drawImage(split.above, dstSize = dst, filterQuality = FilterQuality.Medium)
                }
                // the stroke in progress is painted by the real renderer, so the brush and the eraser look as they will
                live.isNotEmpty() && !lassoing -> drawIntoCanvas { cache.drawLive(it.nativeCanvas, project.width, project.height, liveStrokes(live.toList())) }
                else -> drawImage(bitmap, dstSize = dst, filterQuality = FilterQuality.Medium)
            }
            // a pixel selection: the selected part tinted
            mask?.let { drawImage(it, dstSize = dst, alpha = 0.35f, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(RULER_COLOR, androidx.compose.ui.graphics.BlendMode.SrcIn)) }
            // the lasso being drawn, or the selection (following a drag)
            val path = if (lassoing && live.isNotEmpty()) live.chunked(3).map { Offset(it[0], it[1]) }
                else outline.orEmpty().chunked(2).map { Offset(it[0], it[1]) + moveBy }
            if (path.size > 1) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(line * 4, line * 3))
                (path + path.first()).zipWithNext { a, b ->
                    drawLine(Color.White, a, b, line * 1.5f)
                    drawLine(Color.Black, a, b, line, pathEffect = dash)
                }
            }
            currentPath?.nodes?.let { n0 ->
                // the line's Bézier points: squares on the line, round handles on thin arms
                val n = pathDrag?.let { (h, a, b) -> dragged(n0, h, a, b) } ?: n0
                val pts = sampleNodes(n, step = 4f).chunked(3).map { Offset(it[0], it[1]) }
                pts.zipWithNext { a, b -> drawLine(RULER_COLOR, a, b, line) }
                val r = 6.dp.toPx() / scale
                n.chunked(NODE).forEach { v ->
                    val p = Offset(v[0], v[1])
                    listOf(Offset(v[2], v[3]), Offset(v[4], v[5])).filter { (it - p).getDistance() > r }.forEach { h ->
                        drawLine(RULER_COLOR, p, h, line / 2)
                        drawCircle(Color.White, r * 0.8f, h); drawCircle(RULER_COLOR, r * 0.8f, h, style = Stroke(line))
                    }
                    drawRect(Color.White, p - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2))
                    drawRect(RULER_COLOR, p - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(line))
                }
            }
            val handle = 10.dp.toPx() / scale
            val far = (project.width + project.height).toFloat() * 4f
            fun knob(h: Offset) { drawCircle(Color.White, handle, h, alpha = 0.9f); drawCircle(RULER_COLOR, handle, h, style = Stroke(line)) }
            symmetry?.let { sy ->
                val c = Offset(sy.cx, sy.cy)
                sy.spokes().forEach { a -> val r = Math.toRadians(a); drawLine(RULER_COLOR, c, c + Offset(kotlin.math.cos(r).toFloat(), kotlin.math.sin(r).toFloat()) * far, line, alpha = 0.8f) }
                knob(c)
            }
            ruler?.takeIf { it.perspective }?.let { r ->
                val vps = r.handles.map { (x, y) -> Offset(x, y) }
                // the horizon through the first two points (level through a single one), then lines fanning out from each point
                val dir = if (vps.size >= 2) (vps[1] - vps[0]).let { it / it.getDistance().coerceAtLeast(0.001f) } else Offset(1f, 0f)
                drawLine(RULER_COLOR, vps[0] - dir * far, vps[0] + dir * far, line * 1.5f, alpha = 0.9f)
                vps.forEach { v ->
                    for (k in 0 until 24) { val a = Math.PI * 2 * k / 24; drawLine(RULER_COLOR, v, v + Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * far, line / 2, alpha = 0.35f) }
                    knob(v)
                }
            }
            ruler?.takeIf { !it.perspective }?.let { r ->
                val a = Offset(r.x1, r.y1); val b = Offset(r.x2, r.y2)
                if (r.circle) drawCircle(RULER_COLOR, (b - a).getDistance(), a, alpha = 0.8f, style = Stroke(line))
                else {
                    val dir = (b - a) / (b - a).getDistance().coerceAtLeast(0.001f) * (project.width + project.height).toFloat() * 4f
                    drawLine(RULER_COLOR, a - dir, b + dir, line, alpha = 0.8f)
                }
                listOf(a, b).forEach { knob(it) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayersSheet(project: DrawingProject, selected: String, onSelect: (String) -> Unit, onEditMask: () -> Unit = {}, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val id = project.id
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(1) }
    var folderSel by remember { mutableStateOf<String?>(null) } // a folder picked in the list instead of a layer
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            val current = project.layers.firstOrNull { it.id == selected }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Layers (top first)", style = MaterialTheme.typography.titleMedium)
                    Text("Long-press a layer and drag to reorder", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ ctx.run("drawing_create_folder", "projectId" to id, "layerIds" to JsonArray(listOf(JsonPrimitive(selected))))?.let { folderSel = it.str("folderId") } }) { Icon(MuseIcons.FolderPlus, "Put this layer in a new folder") }
                // a new layer goes into the folder being worked in
                Box {
                    var adding by remember { mutableStateOf(false) }
                    IconButton({ adding = true }) { Icon(MuseIcons.Add, "Add layer") }
                    DropdownMenu(adding, { adding = false }) {
                        listOf("Layer" to false, "Vector layer (lines stay editable)" to true).forEach { (text, vector) ->
                            DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(if (vector) MuseIcons.VectorPath else MuseIcons.Layers, null) }, onClick = {
                                adding = false
                                ctx.run("drawing_add_layer", "projectId" to id, "vector" to vector, *(current?.folder?.let { arrayOf<Pair<String, Any?>>("folderId" to it) } ?: emptyArray()))?.let { onSelect(it.str("layerId")) }
                            })
                        }
                    }
                }
            }
            val n = project.layers.size
            project.layers.withIndex().reversed().forEach { (index, l) ->
                val folder = project.folderOf(l)
                // a folder's row goes above its topmost layer; a shut folder hides its layers
                if (folder != null && project.layers.getOrNull(index + 1)?.folder != folder.id) FolderRow(project, folder, folderSel == folder.id) { folderSel = folder.id }
                if (folder?.collapsed == true) return@forEach
                val isSel = l.id == selected && folderSel == null
                val dragging = dragId == l.id
                Row(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { rowHeight = it.height }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragY else 0f; shadowElevation = if (dragging) 8f else 0f }
                        .pointerInput(l.id, index, n) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragId = l.id; dragY = 0f },
                                onDragEnd = {
                                    // the list shows the top layer first, so dragging down lowers the index
                                    val target = (index - (dragY / rowHeight).roundToInt()).coerceIn(0, n - 1)
                                    if (target != index) ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to target)
                                    dragId = null
                                },
                                onDragCancel = { dragId = null },
                                onDrag = { change, d -> change.consume(); dragY += d.y },
                            )
                        }
                        .clickable { folderSel = null; onSelect(l.id) }
                        .background(if (isSel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(start = if (folder != null) 20.dp else 0.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton({ ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "visible" to !l.visible) }) {
                        Icon(if (l.visible) MuseIcons.Visibility else MuseIcons.VisibilityOff, if (l.visible) "Hide ${l.name}" else "Show ${l.name}")
                    }
                    Thumb(project, l.id, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Text((if (l.clip) "↳ " else "") + l.name + (if (l.image != null) " · image" else "") + if (l.vector) " · vector" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    l.mask?.let { m -> Icon(MuseIcons.Mask, if (m.enabled) "Masked" else "Mask off", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (m.enabled) 1f else 0.4f)) }
                    if (l.alphaLock) Icon(MuseIcons.AlphaLock, "Alpha locked", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (project.isLocked(l)) Icon(MuseIcons.Lock, "Locked", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton({ ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index + 1) }, enabled = index < project.layers.size - 1) { Icon(MuseIcons.ExpandLess, "Move ${l.name} up") }
                    IconButton({ ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index - 1) }, enabled = index > 0) { Icon(MuseIcons.ExpandMore, "Move ${l.name} down") }
                    IconButton({ ctx.run("drawing_delete_layer", "projectId" to id, "layerId" to l.id) }, enabled = project.layers.size > 1 && !project.isLocked(l)) { Icon(MuseIcons.Delete, "Delete ${l.name}") }
                }
            }
            val f = project.folders.firstOrNull { it.id == folderSel }
            if (f != null) FolderControls(project, f) { folderSel = null }
            else current?.let { l ->
                var op by remember(l.id, l.opacity) { mutableFloatStateOf(l.opacity) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Layer opacity ${(op * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(148.dp))
                    Slider(op, { op = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f),
                        onValueChangeFinished = { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "opacity" to op) })
                }
                val below = project.layers.indexOf(l) > 0
                var filters by remember { mutableStateOf(false) }
                var toning by remember { mutableStateOf(false) }
                if (toning) ToneSheet(project, l.id) { toning = false }
                var into by remember { mutableStateOf(false) }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(l.locked, { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "locked" to !l.locked) }, { Text("Lock") },
                        leadingIcon = { Icon(if (l.locked) MuseIcons.Lock else MuseIcons.LockOpen, null, Modifier.size(18.dp)) })
                    FilterChip(l.alphaLock, { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "alphaLock" to !l.alphaLock) }, { Text("Alpha lock") },
                        leadingIcon = { Icon(MuseIcons.AlphaLock, null, Modifier.size(18.dp)) })
                    AssistChip({ ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "blend" to BLENDS.next(l.blend)) },
                        { Text("Blend: ${l.blend.replaceFirstChar { it.uppercase() }}") })
                    FilterChip(l.clip, { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "clip" to !l.clip) }, { Text("Clip to layer below") }, enabled = below)
                    if (l.folder != null) AssistChip({ ctx.run("drawing_move_to_folder", "projectId" to id, "layerId" to l.id, "folderId" to null) }, { Text("Out of folder") })
                    else if (project.folders.isNotEmpty()) Box {
                        AssistChip({ into = true }, { Text("Into folder") }, leadingIcon = { Icon(MuseIcons.Folder, null, Modifier.size(18.dp)) })
                        DropdownMenu(into, { into = false }) {
                            project.folders.forEach { fo -> DropdownMenuItem({ Text(fo.name) }, { into = false; ctx.run("drawing_move_to_folder", "projectId" to id, "layerId" to l.id, "folderId" to fo.id) }) }
                        }
                    }
                    AssistChip({ ctx.run("drawing_duplicate_layer", "projectId" to id, "layerId" to l.id)?.let { onSelect(it.str("layerId")) } },
                        { Text("Duplicate") }, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
                    AssistChip({ ctx.run("drawing_merge_down", "projectId" to id, "layerId" to l.id)?.let { onSelect(it.str("layerId")) } },
                        { Text("Merge down") }, enabled = below, leadingIcon = { Icon(MuseIcons.Merge, null, Modifier.size(18.dp)) })
                    FilterChip(filters, { filters = !filters }, { Text("Filters") }, leadingIcon = { Icon(MuseIcons.Tune, null, Modifier.size(18.dp)) })
                    FilterChip(l.tone != null, { toning = true }, { Text("Curves & levels") }, enabled = !project.isLocked(l))
                    // a mask hides parts without erasing them; "Hide all" starts hidden, then paint shows what you want
                    fun mask(vararg a: Pair<String, Any?>) = ctx.run("drawing_set_layer_mask", "projectId" to id, "layerId" to l.id, *a)
                    if (l.mask == null) {
                        AssistChip({ mask("action" to "add")?.let { onEditMask() } }, { Text("Add mask") }, enabled = !project.isLocked(l), leadingIcon = { Icon(MuseIcons.Mask, null, Modifier.size(18.dp)) })
                        AssistChip({ mask("action" to "add", "fill" to "hide")?.let { onEditMask() } }, { Text("Mask: hide all") }, enabled = !project.isLocked(l))
                    } else {
                        AssistChip({ onEditMask() }, { Text("Edit mask") }, enabled = !project.isLocked(l), leadingIcon = { Icon(MuseIcons.Mask, null, Modifier.size(18.dp)) })
                        l.mask?.let { m -> FilterChip(m.enabled, { mask("enabled" to !m.enabled) }, { Text("Mask on") }) }
                    }
                    TextButton(onClick = { ctx.run("drawing_clear_layer", "projectId" to id, "layerId" to l.id) }) { Text("Clear this layer") }
                }
                if (filters) {
                    val a = l.adjust ?: Adjust()
                    fun set(k: String, v: Float) { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, k to v) }
                    FilterSlider("Hue", a.hue, -180f..180f, "${a.hue.roundToInt()}°") { set("hue", it) }
                    FilterSlider("Saturation", a.saturation, -1f..1f, "${(a.saturation * 100).roundToInt()}") { set("saturation", it) }
                    FilterSlider("Brightness", a.brightness, -1f..1f, "${(a.brightness * 100).roundToInt()}") { set("brightness", it) }
                    FilterSlider("Contrast", a.contrast, -1f..1f, "${(a.contrast * 100).roundToInt()}") { set("contrast", it) }
                    FilterSlider("Blur", l.blur, 0f..50f, "${l.blur.roundToInt()} px") { set("blur", it) }
                }
            }
        }
    }
}

/** A folder's row in the layers list: open/shut, show/hide, its name, lock. */
@Composable
private fun FolderRow(p: DrawingProject, f: LayerFolder, selected: Boolean, onSelect: () -> Unit) {
    val ctx = LocalContext.current
    fun update(vararg a: Pair<String, Any?>) = ctx.run("drawing_update_folder", "projectId" to p.id, "folderId" to f.id, *a)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onSelect).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton({ update("visible" to !f.visible) }) { Icon(if (f.visible) MuseIcons.Visibility else MuseIcons.VisibilityOff, if (f.visible) "Hide folder ${f.name}" else "Show folder ${f.name}") }
        IconButton({ update("collapsed" to !f.collapsed) }) { Icon(if (f.collapsed) MuseIcons.Folder else MuseIcons.FolderOpen, if (f.collapsed) "Open folder ${f.name}" else "Close folder ${f.name}") }
        Text("${f.name} · ${p.layers.count { it.folder == f.id }}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (f.opacity < 1f) Text("${(f.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton({ update("locked" to !f.locked) }) { Icon(if (f.locked) MuseIcons.Lock else MuseIcons.LockOpen, if (f.locked) "Unlock folder ${f.name}" else "Lock folder ${f.name}") }
    }
}

/** What a selected folder can do: fade, move in the stack, copy, flatten, ungroup, delete. */
@Composable
private fun FolderControls(p: DrawingProject, f: LayerFolder, onGone: () -> Unit) {
    val ctx = LocalContext.current
    fun run(tool: String, vararg a: Pair<String, Any?>) = ctx.run(tool, "projectId" to p.id, "folderId" to f.id, *a)
    val members = p.layers.filter { it.folder == f.id }
    val bottom = p.layers.indexOf(members.first())
    Spacer(Modifier.height(8.dp))
    FilterSlider("Folder opacity", f.opacity, 0f..1f, "${(f.opacity * 100).roundToInt()}%") { run("drawing_update_folder", "opacity" to it) }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip({ run("drawing_reorder_folder", "index" to bottom + 1) }, { Text("Up") }, enabled = bottom + members.size < p.layers.size, leadingIcon = { Icon(MuseIcons.ExpandLess, null, Modifier.size(18.dp)) })
        AssistChip({ run("drawing_reorder_folder", "index" to bottom - 1) }, { Text("Down") }, enabled = bottom > 0, leadingIcon = { Icon(MuseIcons.ExpandMore, null, Modifier.size(18.dp)) })
        AssistChip({ run("drawing_transform_folder", "flipX" to true) }, { Text("Flip all") }, enabled = !f.locked)
        AssistChip({ run("drawing_duplicate_folder") }, { Text("Duplicate") }, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
        AssistChip({ run("drawing_merge_folder")?.let { onGone() } }, { Text("Merge") }, enabled = !f.locked, leadingIcon = { Icon(MuseIcons.Merge, null, Modifier.size(18.dp)) })
        AssistChip({ run("drawing_ungroup_folder")?.let { onGone() } }, { Text("Ungroup") }, leadingIcon = { Icon(MuseIcons.Ungroup, null, Modifier.size(18.dp)) })
        AssistChip({ run("drawing_delete_folder")?.let { onGone() } }, { Text("Delete") }, enabled = !f.locked && members.size < p.layers.size, leadingIcon = { Icon(MuseIcons.Delete, null, Modifier.size(18.dp)) })
    }
}

/** A filter slider that commits once the finger lifts, so one drag is one undo step. */
@Composable
internal fun FilterSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onDone: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label $shown", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(148.dp))
        Slider(v, { v = it }, valueRange = range, modifier = Modifier.weight(1f).semantics { contentDescription = label }, onValueChangeFinished = { onDone(v) })
    }
}

/** The path tool's state for the canvas: the chosen line's points, and what to do when a touch ends (from, to, reach in document units). */
class PathTool(val nodes: List<Float>?, val done: (Offset, Offset, Float) -> Unit)

/** The stroke tool's symmetry argument, or nothing. */
/** With a selection already made, a new one adds to it, subtracts from it, or replaces it. */
private fun String?.combine(mode: String): Array<Pair<String, Any?>> = if (this == null || mode == "replace") emptyArray() else arrayOf("from" to this, "mode" to mode)

private fun rulerJson(r: Ruler) = kotlinx.serialization.json.buildJsonObject {
    put("type", JsonPrimitive(if (r.perspective) "perspective" else if (r.circle) "circle" else "straight"))
    put("x1", JsonPrimitive(r.x1)); put("y1", JsonPrimitive(r.y1)); put("x2", JsonPrimitive(r.x2)); put("y2", JsonPrimitive(r.y2))
    if (r.perspective) put("vanish", JsonArray(r.vanish.chunked(2).map { JsonArray(it.map(::JsonPrimitive)) }))
}

private fun symmetryArgs(s: Symmetry?): Array<Pair<String, Any?>> = if (s == null) emptyArray() else arrayOf("symmetry" to kotlinx.serialization.json.buildJsonObject {
    put("type", JsonPrimitive(s.type)); put("cx", JsonPrimitive(s.cx)); put("cy", JsonPrimitive(s.cy)); put("count", JsonPrimitive(s.count)); put("mirror", JsonPrimitive(s.mirror))
})
