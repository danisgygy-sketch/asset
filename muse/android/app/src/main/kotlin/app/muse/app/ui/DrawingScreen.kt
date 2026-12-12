package app.muse.app.ui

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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.core.DrawingProject
import app.muse.core.colorToArgb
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
    var showLayers by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    // shortcut: re-renders every stroke after each change; add per-layer raster caches when big paintings feel slow
    val bitmap = remember(project) { app.renderer.bitmap(project, 2048).asImageBitmap() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { TextButton(onClick = back) { Text("← Back") } },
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
                            DropdownMenuItem(text = { Text("Export PNG") }, onClick = {
                                menu = false
                                ctx.run("projects_export_png", "projectId" to id)?.let { ctx.toast("Saved to ${it.str("savedTo")}") }
                            })
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!erase, { erase = false }, label = { Text("Brush") })
                        FilterChip(erase, { erase = true }, label = { Text("Eraser") })
                        Spacer(Modifier.weight(1f))
                        Text(project.layers.first { it.id == layerId }.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    ColorRow(color, { color = it; erase = false })
                    LabeledSlider("Size ${size.roundToInt()} px", size, 1f..200f) { size = it }
                    LabeledSlider("Opacity ${(opacity * 100).roundToInt()}%", opacity, 0.05f..1f) { opacity = it }
                }
            }
        },
    ) { pad ->
        DrawingCanvas(project, bitmap, Modifier.padding(pad).fillMaxSize(), color, size, opacity, erase) { pts ->
            val points = JsonArray(pts.chunked(3).map { JsonArray(it.map(::JsonPrimitive)) })
            ctx.run("drawing_draw_stroke", "projectId" to id, "layerId" to layerId, "points" to points,
                "color" to color, "size" to size, "opacity" to opacity, "erase" to erase)
        }
    }

    if (showLayers) LayersSheet(project, layerId, { layerId = it }, onDismiss = { showLayers = false })
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
        Slider(value, onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

/** One finger or stylus paints; two fingers pan and zoom. Strokes are committed when the finger lifts. */
@Composable
private fun DrawingCanvas(
    project: DrawingProject, bitmap: ImageBitmap, modifier: Modifier,
    color: String, brush: Float, opacity: Float, erase: Boolean, onStroke: (List<Float>) -> Unit,
) {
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
                    add(down.position, down.pressure, down.type)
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
                            if (c.positionChanged()) add(c.position, c.pressure, c.type)
                            c.consume()
                        }
                    }
                    if (!transforming && pts.isNotEmpty()) strokeDone(pts)
                    live.clear()
                }
            }
    ) {
        withTransform({ translate(origin.x, origin.y); scale(scale, scale, pivot = Offset.Zero) }) {
            drawImage(bitmap, dstSize = IntSize(project.width, project.height), filterQuality = FilterQuality.Medium)
            if (live.isNotEmpty()) {
                val path = Path().apply { moveTo(live[0].x, live[0].y); live.drop(1).forEach { lineTo(it.x, it.y) }; if (live.size == 1) lineTo(live[0].x + 0.01f, live[0].y) }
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
