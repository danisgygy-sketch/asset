package app.muse.app.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.muse.app.DrawingCache
import app.muse.app.Renderer
import app.muse.app.museApp
import app.muse.core.DrawingProject
import app.muse.core.colorToArgb
import app.muse.core.smooth
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.min
import kotlin.math.roundToInt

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
    var showLayers by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val cache = remember(id) { DrawingCache(app.renderer, 2048) }
    val bitmap = remember(project, layerId) { cache.render(project, layerId).asImageBitmap() }
    // in Move mode the active layer is drawn separately so it can follow the finger before the change is committed
    val split = remember(project, layerId, moving) { if (moving) splitAt(app.renderer, project, layerId) else null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(back) },
                actions = {
                    TextButton(onClick = { ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Text("Undo") }
                    TextButton(onClick = { ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Text("Redo") }
                    TextButton(onClick = { showLayers = true }) { Text("Layers") }
                    Box {
                        TextButton(onClick = { menu = true }) { Text("⋮") }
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
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!erase && !moving, { erase = false; moving = false }, label = { Text("Brush") })
                        FilterChip(erase && !moving, { erase = true; moving = false }, label = { Text("Eraser") })
                        FilterChip(moving, { moving = true }, label = { Text("Move") })
                        Spacer(Modifier.weight(1f))
                        Text(project.layers.first { it.id == layerId }.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    if (moving) {
                        Text("Drag to move this layer. Two fingers still pan and zoom.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "scale" to 1 / 1.1f) }, { Text("Smaller") })
                            AssistChip({ ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "scale" to 1.1f) }, { Text("Bigger") })
                        }
                    } else {
                        if (!erase) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("round" to "Round", "pencil" to "Pencil", "marker" to "Marker", "airbrush" to "Airbrush").forEach { (b, label) ->
                                FilterChip(brush == b, { brush = b }, label = { Text(label) })
                            }
                            // steadies shaky lines by averaging neighbouring points
                            AssistChip({ steady = STEADY.next(steady) }, { Text(if (steady == 0) "Steady: off" else "Steady: $steady") })
                        }
                        ColorRow(color, { color = it; erase = false })
                        LabeledSlider("Size ${size.roundToInt()} px", size, 1f..200f) { size = it }
                        LabeledSlider("Opacity ${(opacity * 100).roundToInt()}%", opacity, 0.05f..1f) { opacity = it }
                    }
                }
            }
        },
    ) { pad ->
        DrawingCanvas(project, bitmap, split, Modifier.padding(pad).fillMaxSize(), color, size, opacity, erase, steady,
            onMoved = { d -> ctx.run("drawing_transform_layer", "projectId" to id, "layerId" to layerId, "dx" to d.x, "dy" to d.y) }) { pts ->
            val points = JsonArray(smooth(pts, 3, steady).chunked(3).map { JsonArray(it.map(::JsonPrimitive)) })
            ctx.run("drawing_draw_stroke", "projectId" to id, "layerId" to layerId, "points" to points,
                "color" to color, "size" to size, "opacity" to opacity, "erase" to erase, "brush" to brush)
        }
    }

    if (showLayers) LayersSheet(project, layerId, { layerId = it }, onDismiss = { showLayers = false })
}

private val STEADY = listOf(0, 2, 4, 8)
private fun <T> List<T>.next(v: T) = this[(indexOf(v) + 1) % size]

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

/**
 * One finger or stylus paints (or, with [split], drags the active layer); two fingers pan and zoom.
 * Strokes and moves are committed when the finger lifts.
 */
@Composable
private fun DrawingCanvas(
    project: DrawingProject, bitmap: ImageBitmap, split: Split?, modifier: Modifier,
    color: String, brush: Float, opacity: Float, erase: Boolean, steady: Int, onMoved: (Offset) -> Unit, onStroke: (List<Float>) -> Unit,
) {
    var moveBy by remember { mutableStateOf(Offset.Zero) }
    val currentSplit by rememberUpdatedState(split)
    val moveDone by rememberUpdatedState(onMoved)
    var zoom by remember(project.id) { mutableFloatStateOf(1f) }
    var pan by remember(project.id) { mutableStateOf(Offset.Zero) }
    val live = remember { mutableStateListOf<Offset>() }
    var box by remember { mutableStateOf(IntSize.Zero) }

    val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.92f
    val scale = fit * zoom
    val origin = Offset((box.width - project.width * scale) / 2, (box.height - project.height * scale) / 2) + pan
    val toDoc by rememberUpdatedState { p: Offset -> (p - origin) / scale }
    val strokeDone by rememberUpdatedState(onStroke)

    Canvas(
        modifier
            .background(Color(0xFF2A2B2F))
            .clipToBounds()
            .onSizeChanged { box = it }
            .pointerInput(project.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pts = ArrayList<Float>()
                    fun add(position: Offset, pressure: Float, type: PointerType) {
                        val d = toDoc(position)
                        pts += d.x; pts += d.y; pts += if (type == PointerType.Stylus) pressure.coerceIn(0.05f, 1f) else 1f
                        live += d
                    }
                    val moveMode = currentSplit != null
                    var last = down.position
                    if (!moveMode) add(down.position, down.pressure, down.type)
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
                            if (moveMode) { moveBy += (c.position - last) / scale; last = c.position }
                            else if (c.positionChanged()) add(c.position, c.pressure, c.type)
                            c.consume()
                        }
                    }
                    if (moveMode) { if (!transforming && moveBy != Offset.Zero) moveDone(moveBy) }
                    else if (!transforming && pts.isNotEmpty()) strokeDone(pts)
                    moveBy = Offset.Zero
                    live.clear()
                }
            }
    ) {
        withTransform({ translate(origin.x, origin.y); scale(scale, scale, pivot = Offset.Zero) }) {
            val dst = IntSize(project.width, project.height)
            if (split == null) drawImage(bitmap, dstSize = dst, filterQuality = FilterQuality.Medium)
            else {
                drawImage(split.below, dstSize = dst, filterQuality = FilterQuality.Medium)
                drawImage(split.layer, dstOffset = IntOffset(moveBy.x.roundToInt(), moveBy.y.roundToInt()), dstSize = dst, filterQuality = FilterQuality.Medium)
                drawImage(split.above, dstSize = dst, filterQuality = FilterQuality.Medium)
            }
            if (live.isNotEmpty()) {
                // shortcut: the live line is always round; the committed stroke shows the brush type
                val l = smooth(live.flatMap { listOf(it.x, it.y) }, 2, steady).chunked(2)
                val path = Path().apply { moveTo(l[0][0], l[0][1]); l.drop(1).forEach { lineTo(it[0], it[1]) }; if (l.size == 1) lineTo(l[0][0] + 0.01f, l[0][1]) }
                val c = if (erase) Color(0x88888888) else Color(colorToArgb(color))
                drawPath(path, c, alpha = if (erase) 1f else opacity, style = Stroke(width = brush, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayersSheet(project: DrawingProject, selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val id = project.id
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Layers (top first)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { ctx.run("drawing_add_layer", "projectId" to id)?.let { onSelect(it.str("layerId")) } }) { Text("+ Add layer") }
            }
            project.layers.withIndex().reversed().forEach { (index, l) ->
                val isSel = l.id == selected
                Row(
                    Modifier.fillMaxWidth().clickable { onSelect(l.id) }
                        .background(if (isSel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(l.visible, { ctx.run("drawing_update_layer", "projectId" to id, "layerId" to l.id, "visible" to it) })
                    Text(l.name + if (l.image != null) " · image" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index + 1) }, enabled = index < project.layers.size - 1) { Text("▲") }
                    TextButton(onClick = { ctx.run("drawing_reorder_layer", "projectId" to id, "layerId" to l.id, "index" to index - 1) }, enabled = index > 0) { Text("▼") }
                    TextButton(onClick = { ctx.run("drawing_delete_layer", "projectId" to id, "layerId" to l.id) }, enabled = project.layers.size > 1) { Text("Delete") }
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
                TextButton(onClick = { ctx.run("drawing_clear_layer", "projectId" to id, "layerId" to l.id) }) { Text("Clear this layer") }
            }
        }
    }
}
