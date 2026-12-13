package app.muse.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import app.muse.core.BLENDS
import app.muse.core.DrawingProject
import app.muse.core.Ruler
import app.muse.core.Stroke as MuseStroke
import app.muse.core.colorToArgb
import app.muse.core.smooth
import app.muse.core.snap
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
    var color by remember { mutableStateOf("#FF111111") }
    var size by remember { mutableFloatStateOf(12f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var erase by remember { mutableStateOf(false) }
    var brush by remember { mutableStateOf("round") }
    var steady by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf(false) }
    var ruler by remember { mutableStateOf<Ruler?>(null) }
    var mirror by remember { mutableStateOf(false) }
    var special by remember { mutableStateOf<String?>(null) } // "fill" or "pick": a tap, not a stroke
    var panel by remember { mutableStateOf<String?>(null) } // "brush" while its options are open
    var showLayers by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val cache = remember(id) { DrawingCache(app.renderer, 2048) }
    val rendered = remember(project, layerId) { cache.render(project, layerId) }
    val bitmap = remember(rendered) { rendered.asImageBitmap() }
    // in Move mode the active layer is drawn separately so it can follow the finger before the change is committed
    val split = remember(project, layerId, moving) { if (moving) splitAt(app.renderer, project, layerId) else null }
    fun shape(pts: List<Float>) = smooth(pts, 3, steady).let { s -> ruler?.let { snap(s, 3, it) } ?: s }
    fun tool(e: Boolean, m: Boolean, opens: String?) {
        panel = if (erase == e && moving == m && special == null && panel == null) opens else null
        erase = e; moving = m; special = null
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
                    Box {
                        IconButton({ menu = true }) { Icon(MuseIcons.MoreVert, "More") }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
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
                    when {
                        moving -> Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Drag to move the layer", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            AssistChip({ ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "scale" to 1 / 1.1f) }, { Text("Smaller") })
                            AssistChip({ ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "scale" to 1.1f) }, { Text("Bigger") })
                        }
                        panel == "brush" -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("round" to "Round", "pencil" to "Pencil", "marker" to "Marker", "airbrush" to "Airbrush").forEach { (b, label) ->
                                FilterChip(brush == b, { brush = b }, label = { Text(label) })
                            }
                            // steadies shaky lines by averaging neighbouring points
                            AssistChip({ steady = STEADY.next(steady) }, { Text(if (steady == 0) "Steady: off" else "Steady: $steady") })
                        }
                    }
                    // the strip an artist reaches for most: colours, and which layer they paint on
                    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorRow(color, { color = it; erase = false }, Modifier.weight(1f))
                        val layer = project.layers.first { it.id == layerId }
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
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToolButton(MuseIcons.Brush, "Brush", !erase && !moving && special == null) { tool(false, false, "brush") }
                    ToolButton(MuseIcons.Eraser, "Eraser", erase && !moving && special == null) { tool(true, false, null) }
                    ToolButton(MuseIcons.PaintBucket, "Fill", special == "fill") { tool(false, false, null); special = "fill" }
                    ToolButton(MuseIcons.Eyedropper, "Eyedropper", special == "pick") { tool(false, false, null); special = "pick" }
                    ToolButton(MuseIcons.OpenWith, "Move layer", moving) { tool(erase, true, null) }
                    ToolButton(when { mirror -> MuseIcons.FlipHorizontal; ruler?.circle == true -> MuseIcons.RadioButtonUnchecked; else -> MuseIcons.Straighten },
                        when { mirror -> "Ruler: mirror"; ruler == null -> "Ruler: off"; ruler!!.circle -> "Ruler: circle"; else -> "Ruler: straight" }, ruler != null || mirror) {
                        val (w, h) = project.width.toFloat() to project.height.toFloat()
                        // off → straight → circle → mirror (symmetry) → off
                        if (mirror) mirror = false
                        else ruler = when {
                            ruler == null -> Ruler(false, w * 0.2f, h / 2, w * 0.8f, h / 2)
                            !ruler!!.circle -> Ruler(true, w / 2, h / 2, w / 2 + min(w, h) * 0.3f, h / 2)
                            else -> null.also { mirror = true }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                DrawingCanvas(project, bitmap, split, cache, ruler, mirror, { ruler = it }, Modifier.fillMaxSize(),
                    liveStroke = { pts -> MuseStroke("live", shape(pts), color, size, opacity, erase, special ?: brush) },
                    onMoved = { d -> ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "dx" to d.x, "dy" to d.y) }) { pts ->
                    val (x, y) = pts[0].coerceIn(0f, project.width.toFloat()) to pts[1].coerceIn(0f, project.height.toFloat())
                    when (special) {
                        "fill" -> ctx.run("drawing_fill", "projectId" to id, "layerId" to layerId, "x" to x, "y" to y, "color" to color, "opacity" to opacity)
                        "pick" -> {
                            val px = rendered.getPixel((x / project.width * rendered.width).toInt().coerceIn(0, rendered.width - 1), (y / project.height * rendered.height).toInt().coerceIn(0, rendered.height - 1))
                            color = "#%08X".format(px); special = null
                        }
                        else -> {
                            val points = JsonArray(shape(pts).chunked(3).map { JsonArray(it.map(::JsonPrimitive)) })
                            ctx.run("drawing_draw_stroke", "projectId" to id, "layerId" to layerId, "points" to points,
                                "color" to color, "size" to size, "opacity" to opacity, "erase" to erase, "brush" to brush, "mirror" to mirror)
                        }
                    }
                }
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

    if (showLayers) LayersSheet(project, layerId, { layerId = it }, onDismiss = { showLayers = false })
}

private val STEADY = listOf(0, 2, 4, 8)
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

private val RULER_COLOR = Color(0xFF00B0FF)

/**
 * One finger or stylus paints (or, with [split], drags the active layer); two fingers pan and zoom.
 * A touch that starts on a ruler handle moves the ruler instead. Strokes and moves are committed when the finger lifts.
 */
@Composable
private fun DrawingCanvas(
    project: DrawingProject, bitmap: ImageBitmap, split: Split?, cache: DrawingCache, ruler: Ruler?, mirror: Boolean, onRuler: (Ruler) -> Unit, modifier: Modifier,
    liveStroke: (List<Float>) -> MuseStroke, onMoved: (Offset) -> Unit, onStroke: (List<Float>) -> Unit,
) {
    var moveBy by remember { mutableStateOf(Offset.Zero) }
    val currentSplit by rememberUpdatedState(split)
    val currentRuler by rememberUpdatedState(ruler)
    val rulerMoved by rememberUpdatedState(onRuler)
    val moveDone by rememberUpdatedState(onMoved)
    var zoom by remember(project.id) { mutableFloatStateOf(1f) }
    var pan by remember(project.id) { mutableStateOf(Offset.Zero) }
    val live = remember { mutableStateListOf<Float>() } // x, y, pressure in document units
    var box by remember { mutableStateOf(IntSize.Zero) }

    val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.92f
    val scale = fit * zoom
    val origin = Offset((box.width - project.width * scale) / 2, (box.height - project.height * scale) / 2) + pan
    val toDoc by rememberUpdatedState { p: Offset -> (p - origin) / scale }
    val docScale by rememberUpdatedState(scale)
    val strokeDone by rememberUpdatedState(onStroke)

    Canvas(
        modifier
            .background(MaterialTheme.colorScheme.surfaceDim)
            .clipToBounds()
            .onSizeChanged { box = it }
            .pointerInput(project.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = toDoc(down.position)
                    val reach = 32.dp.toPx() / docScale
                    // 0: first handle (a straight ruler's end, a round ruler's centre), 1: second handle
                    val grab = currentRuler?.let { r ->
                        listOf(r.x1 to r.y1, r.x2 to r.y2).indexOfFirst { (x, y) -> hypot(start.x - x, start.y - y) <= reach }.takeIf { it >= 0 }
                    }
                    val pts = ArrayList<Float>()
                    fun add(position: Offset, pressure: Float, type: PointerType) {
                        val d = toDoc(position)
                        val p = if (type == PointerType.Stylus) pressure.coerceIn(0.05f, 1f) else 1f
                        pts += d.x; pts += d.y; pts += p
                        live += d.x; live += d.y; live += p
                    }
                    val moveMode = currentSplit != null
                    var last = down.position
                    if (!moveMode && grab == null) add(down.position, down.pressure, down.type)
                    down.consume()
                    var transforming = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1) {
                            if (!transforming) { transforming = true; live.clear() }
                            zoom = (zoom * ev.calculateZoom()).coerceIn(0.2f, 20f)
                            pan += ev.calculatePan()
                            ev.changes.forEach { it.consume() }
                        } else if (!transforming) {
                            val c = pressed[0]
                            val r = currentRuler
                            if (grab != null && r != null) {
                                val d = (c.position - last) / docScale; last = c.position
                                rulerMoved(when {
                                    grab == 1 -> r.copy(x2 = r.x2 + d.x, y2 = r.y2 + d.y)
                                    r.circle -> r.copy(x1 = r.x1 + d.x, y1 = r.y1 + d.y, x2 = r.x2 + d.x, y2 = r.y2 + d.y)
                                    else -> r.copy(x1 = r.x1 + d.x, y1 = r.y1 + d.y)
                                })
                            } else if (moveMode) { moveBy += (c.position - last) / docScale; last = c.position }
                            else if (c.positionChanged()) add(c.position, c.pressure, c.type)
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
        withTransform({ translate(origin.x, origin.y); scale(scale, scale, pivot = Offset.Zero) }) {
            val dst = IntSize(project.width, project.height)
            when {
                split != null -> {
                    drawImage(split.below, dstSize = dst, filterQuality = FilterQuality.Medium)
                    drawImage(split.layer, dstOffset = IntOffset(moveBy.x.roundToInt(), moveBy.y.roundToInt()), dstSize = dst, filterQuality = FilterQuality.Medium)
                    drawImage(split.above, dstSize = dst, filterQuality = FilterQuality.Medium)
                }
                // the stroke in progress is painted by the real renderer, so the brush and the eraser look as they will
                live.isNotEmpty() -> drawIntoCanvas { cache.drawLive(it.nativeCanvas, project.width, project.height, liveStroke(live.toList())) }
                else -> drawImage(bitmap, dstSize = dst, filterQuality = FilterQuality.Medium)
            }
            // shortcut: the mirrored half appears when the finger lifts, not while painting
            if (mirror) drawLine(RULER_COLOR, Offset(project.width / 2f, 0f), Offset(project.width / 2f, project.height.toFloat()), 2.dp.toPx() / scale, alpha = 0.8f)
            ruler?.let { r ->
                val line = 2.dp.toPx() / scale
                val handle = 10.dp.toPx() / scale
                val a = Offset(r.x1, r.y1); val b = Offset(r.x2, r.y2)
                if (r.circle) drawCircle(RULER_COLOR, (b - a).getDistance(), a, alpha = 0.8f, style = Stroke(line))
                else {
                    val dir = (b - a) / (b - a).getDistance().coerceAtLeast(0.001f) * (project.width + project.height).toFloat() * 4f
                    drawLine(RULER_COLOR, a - dir, b + dir, line, alpha = 0.8f)
                }
                listOf(a, b).forEach { h ->
                    drawCircle(Color.White, handle, h, alpha = 0.9f)
                    drawCircle(RULER_COLOR, handle, h, style = Stroke(line))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayersSheet(project: DrawingProject, selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val id = project.id
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(1) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Layers (top first)", style = MaterialTheme.typography.titleMedium)
                    Text("Long-press a layer and drag to reorder", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ ctx.run("drawing_add_layer", "projectId" to id)?.let { onSelect(it.str("layerId")) } }) { Icon(MuseIcons.Add, "Add layer") }
            }
            val n = project.layers.size
            project.layers.withIndex().reversed().forEach { (index, l) ->
                val isSel = l.id == selected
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
                        .clickable { onSelect(l.id) }
                        .background(if (isSel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton({ ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "visible" to !l.visible) }) {
                        Icon(if (l.visible) MuseIcons.Visibility else MuseIcons.VisibilityOff, if (l.visible) "Hide ${l.name}" else "Show ${l.name}")
                    }
                    Thumb(project, l.id, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Text((if (l.clip) "↳ " else "") + l.name + if (l.image != null) " · image" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton({ ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index + 1) }, enabled = index < project.layers.size - 1) { Icon(MuseIcons.ExpandLess, "Move ${l.name} up") }
                    IconButton({ ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index - 1) }, enabled = index > 0) { Icon(MuseIcons.ExpandMore, "Move ${l.name} down") }
                    IconButton({ ctx.run("drawing_delete_layer", "projectId" to id, "layerId" to l.id) }, enabled = project.layers.size > 1) { Icon(MuseIcons.Delete, "Delete ${l.name}") }
                }
            }
            project.layers.firstOrNull { it.id == selected }?.let { l ->
                var op by remember(l.id, l.opacity) { mutableFloatStateOf(l.opacity) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Layer opacity ${(op * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(148.dp))
                    Slider(op, { op = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f),
                        onValueChangeFinished = { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "opacity" to op) })
                }
                val below = project.layers.indexOf(l) > 0
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip({ ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "blend" to BLENDS.next(l.blend)) },
                        { Text("Blend: ${l.blend.replaceFirstChar { it.uppercase() }}") })
                    FilterChip(l.clip, { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "clip" to !l.clip) }, { Text("Clip to layer below") }, enabled = below)
                    AssistChip({ ctx.run("drawing_duplicate_layer", "projectId" to id, "layerId" to l.id)?.let { onSelect(it.str("layerId")) } },
                        { Text("Duplicate") }, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
                    AssistChip({ ctx.run("drawing_merge_down", "projectId" to id, "layerId" to l.id)?.let { onSelect(it.str("layerId")) } },
                        { Text("Merge down") }, enabled = below, leadingIcon = { Icon(MuseIcons.Merge, null, Modifier.size(18.dp)) })
                    TextButton(onClick = { ctx.run("drawing_clear_layer", "projectId" to id, "layerId" to l.id) }) { Text("Clear this layer") }
                }
            }
        }
    }
}
