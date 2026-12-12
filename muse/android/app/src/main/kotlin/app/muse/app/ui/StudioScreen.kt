package app.muse.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.core.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import app.muse.app.importAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val project = rememberProject<DesignProject>(id)
    if (project == null) { LaunchedEffect(Unit) { back() }; return }
    val tick = rememberTick()
    val canUndo = remember(tick) { app.muse.canUndo(id) }
    val canRedo = remember(tick) { app.muse.canRedo(id) }

    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = project.layers.firstOrNull { it.id == selectedId }
    var drag by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    /** Two-finger edit in progress: layer id, scale factor, added degrees. */
    var pinch by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var editText by remember { mutableStateOf<TextLayer?>(null) }
    var addingText by remember { mutableStateOf(false) }
    var showImages by remember { mutableStateOf(false) }
    var showBackground by remember { mutableStateOf(false) }
    var showCrop by remember { mutableStateOf(false) }
    var showAdjust by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }

    // while dragging, render the layer at its moved (and snapped) position; commit once on release
    val snapped = drag?.let { (lid, d) -> project.layers.firstOrNull { it.id == lid }?.let { snap(project, it, d) } }
    val display = when {
        drag != null && snapped != null -> project.copy(layers = project.layers.map { if (it.id == drag!!.first) it.withCommon(x = it.x + snapped.offset.x, y = it.y + snapped.offset.y) else it })
        pinch != null -> pinch!!.let { (lid, f, r) -> project.copy(layers = project.layers.map { if (it.id == lid) pinched(it, f, r) else it }) }
        else -> project
    }
    val currentSnap by rememberUpdatedState(snapped)
    val bitmap = remember(display) { app.renderer.bitmap(display, 1600).asImageBitmap() }

    fun update(vararg p: Pair<String, Any?>) = selected?.let { ctx.run("studio_update_layer", "projectId" to id, "layerId" to it.id, *p) }

    val wide = isWide()
    val tools: @Composable ColumnScope.() -> Unit = {
                    if (selected == null) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceBetween) {
                            ToolItem(MuseIcons.TextFields, "Text") { addingText = true }
                            ToolItem(MuseIcons.CropSquare, "Rectangle") { ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to "rect")?.let { selectedId = it.str("layerId") } }
                            ToolItem(MuseIcons.RadioButtonUnchecked, "Ellipse") { ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to "ellipse")?.let { selectedId = it.str("layerId") } }
                            ToolItem(MuseIcons.Image, "Image") { showImages = true }
                            ToolItem(MuseIcons.FormatColorFill, "Background") { showBackground = true }
                        }
                        Text("Tap a layer to select it, drag to move it, pinch to resize and turn it.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(selected.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedId = null }) { Text("Done") }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            if (selected is TextLayer) ToolItem(MuseIcons.Edit, "Edit text") { editText = selected }
                            ToolItem(MuseIcons.ZoomOut, "Smaller") { grow(selected, 1 / 1.1f).let { update(*it) } }
                            ToolItem(MuseIcons.ZoomIn, "Bigger") { grow(selected, 1.1f).let { update(*it) } }
                            ToolItem(MuseIcons.RotateLeft, "−15°") { update("rotation" to selected.rotation - 15) }
                            ToolItem(MuseIcons.RotateRight, "+15°") { update("rotation" to selected.rotation + 15) }
                            val index = project.layers.indexOf(selected)
                            ToolItem(MuseIcons.FlipToFront, "Forward", index < project.layers.size - 1) { ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index + 1) }
                            ToolItem(MuseIcons.FlipToBack, "Backward", index > 0) { ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index - 1) }
                            ToolItem(MuseIcons.Contrast, "Blend: ${selected.blend}") { update("blend" to BLENDS.next(selected.blend)) }
                            ToolItem(MuseIcons.ContentCopy, "Duplicate") { ctx.run("studio_duplicate_layer", "projectId" to id, "layerId" to selected.id)?.let { selectedId = it.str("layerId") } }
                            ToolItem(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_layer", "projectId" to id, "layerId" to selected.id); selectedId = null }
                        }
                        when (selected) {
                            is TextLayer -> {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AssistChip({ update("font" to FONTS.next(selected.font)) }, { Text("Font: ${selected.font}") })
                                    FilterChip(selected.bold, { update("bold" to !selected.bold) }, { Text("Bold") })
                                    FilterChip(selected.shadow, { update("shadow" to !selected.shadow) }, { Text("Shadow") })
                                    AssistChip({ update("align" to ALIGNS.next(selected.align)) }, { Text("Align: ${selected.align}") })
                                    AssistChip({ update("lineSpacing" to SPACINGS.next(selected.lineSpacing)) }, { Text("Line spacing ${selected.lineSpacing}×") })
                                }
                                ColorRow(selected.color, { update("color" to it) })
                            }
                            is ShapeLayer -> {
                                ColorRow(selected.fill, { update("fill" to it) })
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(selected.gradient != null, {
                                        if (selected.gradient != null) update("removeGradient" to true) else update("gradient" to "#FF111111")
                                    }, { Text("Gradient") })
                                    if (selected.gradient != null) AssistChip({ update("gradientAngle" to (selected.gradientAngle + 45) % 360) }, { Text("Direction ${selected.gradientAngle.roundToInt()}°") })
                                }
                                selected.gradient?.let { g -> ColorRow(g, { update("gradient" to it) }) }
                            }
                            is ImageLayer -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ToolItem(MuseIcons.Crop, if (selected.crop == null) "Crop" else "Crop (on)") { showCrop = true }
                                ToolItem(MuseIcons.Tune, if (selected.adjust == null) "Adjust" else "Adjust (on)") { showAdjust = true }
                            }
                        }
                        var op by remember(selected.id, selected.opacity) { mutableFloatStateOf(selected.opacity) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Opacity ${(op * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
                            Slider(op, { op = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f), onValueChangeFinished = { update("opacity" to op) })
                        }
                    }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(back) },
                actions = {
                    IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo") }
                    IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo") }
                    Box {
                        Button(onClick = { exportMenu = true }, modifier = Modifier.padding(end = 8.dp)) { Text("Export") }
                        DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                            listOf("png" to "PNG (keeps transparency)", "jpeg" to "JPEG (smaller file)").forEach { (f, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    exportMenu = false
                                    ctx.run("projects_export", "projectId" to id, "format" to f)?.let { ctx.toast("Saved to ${it.str("savedTo")}") }
                                })
                            }
                        }
                    }
                },
            )
        },
        bottomBar = { if (!wide) BottomTools(6.dp, tools) },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
        var box by remember { mutableStateOf(IntSize.Zero) }
        val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.94f
        val origin = Offset((box.width - project.width * fit) / 2, (box.height - project.height * fit) / 2)
        val toDoc by rememberUpdatedState { p: Offset -> (p - origin) / fit }
        val current by rememberUpdatedState(project)
        val currentSelected by rememberUpdatedState(selectedId)
        val currentPinch by rememberUpdatedState(pinch)

        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceDim).clipToBounds().onSizeChanged { box = it }
                .pointerInput(id) { detectTapGestures { selectedId = hitTest(current, toDoc(it))?.id } }
                .pointerInput(id) {
                    // one finger drags a layer (with snapping); two fingers scale and rotate the selected one
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        var pinching = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val sel = currentSelected
                            if (pressed.size > 1 && sel != null) {
                                if (!pinching) { pinching = true; drag = null; pinch = Triple(sel, 1f, 0f) }
                                pinch = pinch?.let { (lid, f, r) -> Triple(lid, f * ev.calculateZoom(), r + ev.calculateRotation()) }
                                ev.changes.forEach { it.consume() }
                            } else if (!pinching) {
                                val c = pressed[0]
                                if (!dragging && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    dragging = true
                                    val hit = hitTest(current, toDoc(down.position))
                                    if (hit != null) selectedId = hit.id
                                    drag = (hit?.id ?: sel)?.let { it to Offset.Zero }
                                }
                                if (dragging) { drag = drag?.let { (lid, d) -> lid to d + (c.position - c.previousPosition) / fit }; c.consume() }
                            }
                        }
                        val d = currentSnap?.offset
                        drag?.let { (lid, _) ->
                            current.layers.firstOrNull { it.id == lid }?.let { l ->
                                if (d != null && d != Offset.Zero) ctx.run("studio_update_layer", "projectId" to id, "layerId" to lid, "x" to l.x + d.x, "y" to l.y + d.y)
                            }
                        }
                        currentPinch?.let { (lid, f, r) ->
                            current.layers.firstOrNull { it.id == lid }?.let { l ->
                                if (f != 1f || r != 0f) ctx.run("studio_update_layer", "projectId" to id, "layerId" to lid, *layerArgs(pinched(l, f, r)))
                            }
                        }
                        drag = null
                        pinch = null
                    }
                }
        ) {
                withTransform({ translate(origin.x, origin.y); scale(fit, fit, pivot = Offset.Zero) }) {
                drawImage(bitmap, dstSize = IntSize(project.width, project.height), filterQuality = FilterQuality.Medium)
                display.layers.firstOrNull { it.id == selectedId }?.let { l ->
                    rotate(l.rotation, Offset(l.x + l.width / 2, l.y + l.height / 2)) {
                        drawRect(Color(0xFF2B7CFF), Offset(l.x, l.y), Size(l.width, l.height), style = Stroke(width = 3f / fit))
                    }
                }
                snapped?.let { s ->
                    val guide = Color(0xFFFF3EA5)
                    s.guidesX.forEach { x -> drawLine(guide, Offset(x, 0f), Offset(x, project.height.toFloat()), strokeWidth = 2f / fit) }
                    s.guidesY.forEach { y -> drawLine(guide, Offset(0f, y), Offset(project.width.toFloat(), y), strokeWidth = 2f / fit) }
                }
            }
        }
        if (wide) SidePanel(6.dp, tools)
        }
    }

    if (addingText) TextDialog("Add text", "Your title", singleLine = false, onDismiss = { addingText = false }) {
        ctx.run("studio_add_text_layer", "projectId" to id, "text" to it, "fontSize" to (project.width / 12f).roundToInt(), "align" to "center")?.let { r -> selectedId = r.str("layerId") }
        addingText = false
    }
    editText?.let { t ->
        TextDialog("Edit text", t.text, singleLine = false, onDismiss = { editText = null }) {
            ctx.run("studio_update_layer", "projectId" to id, "layerId" to t.id, "text" to it); editText = null
        }
    }
    if (showBackground) AlertDialog(
        onDismissRequest = { showBackground = false },
        title = { Text("Background") },
        text = { ColorRow(project.background, { ctx.run("studio_set_background", "projectId" to id, "background" to it) }) },
        confirmButton = { TextButton(onClick = { showBackground = false }) { Text("Done") } },
    )
    if (showAdjust && selected is ImageLayer) AdjustSheet(selected.adjust, onDismiss = { showAdjust = false }) { update(*it) }
    if (showCrop && selected is ImageLayer) CropSheet(selected, onDismiss = { showCrop = false }) { c -> update("crop" to JsonArray(c.map(::JsonPrimitive))) }
    if (showImages) AssetPickerSheet(onDismiss = { showImages = false }) { assetId ->
        ctx.run("studio_add_image_layer", "projectId" to id, "assetId" to assetId)?.let { selectedId = it.str("layerId") }
        showImages = false
    }
}

private val FONTS = listOf("sans", "serif", "mono", "condensed")
private val ALIGNS = listOf("start", "center", "end")
private val SPACINGS = listOf(1f, 1.3f, 1.6f, 0.8f)
private fun <T> List<T>.next(v: T) = this[(indexOf(v) + 1) % size]

class Snap(val offset: Offset, val guidesX: List<Float>, val guidesY: List<Float>)

/**
 * Snaps a dragged layer's left/centre/right (top/middle/bottom) to the canvas edges and centre
 * when within 1.5% of the canvas. Uses the unrotated box.
 */
internal fun snap(p: DesignProject, l: DesignLayer, d: Offset): Snap {
    val tol = maxOf(p.width, p.height) * 0.015f
    fun axis(start: Float, size: Float, canvas: Float): Pair<Float, Float?> {
        for (target in listOf(0f, canvas / 2, canvas)) for (edge in listOf(0f, size / 2, size)) {
            val delta = target - (start + edge)
            if (kotlin.math.abs(delta) <= tol) return delta to target
        }
        return 0f to null
    }
    val (sx, gx) = axis(l.x + d.x, l.width, p.width.toFloat())
    val (sy, gy) = axis(l.y + d.y, l.height, p.height.toFloat())
    return Snap(Offset(d.x + sx, d.y + sy), listOfNotNull(gx), listOfNotNull(gy))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CropSheet(l: ImageLayer, onDismiss: () -> Unit, onApply: (List<Float>) -> Unit) {
    val c = remember(l.id) { (l.crop ?: listOf(0f, 0f, 0f, 0f)).toMutableStateList() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Crop", style = MaterialTheme.typography.titleMedium)
            listOf("Left", "Top", "Right", "Bottom").forEachIndexed { i, side ->
                // opposite sides together must leave at least 10% of the picture
                val max = (0.9f - c[(i + 2) % 4]).coerceAtLeast(0f)
                LabeledSlider("$side ${(c[i] * 100).roundToInt()}%", c[i].coerceAtMost(max), 0f..max.coerceAtLeast(0.001f)) { c[i] = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onApply(listOf(0f, 0f, 0f, 0f)); onDismiss() }) { Text("Reset") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onApply(c.toList()); onDismiss() }) { Text("Apply") }
            }
        }
    }
}

/** Brightness, contrast and saturation sliders; [onApply] gets the tool arguments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdjustSheet(adjust: Adjust?, onDismiss: () -> Unit, onApply: (Array<Pair<String, Any?>>) -> Unit) {
    val a = adjust ?: Adjust()
    val v = remember { mutableStateListOf(a.brightness, a.contrast, a.saturation) }
    val keys = listOf("brightness", "contrast", "saturation")
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Adjust", style = MaterialTheme.typography.titleMedium)
            listOf("Brightness", "Contrast", "Saturation").forEachIndexed { i, label ->
                LabeledSlider("$label ${(v[i] * 100).roundToInt()}", v[i], -1f..1f) { v[i] = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onApply(keys.map { it to 0f }.toTypedArray()); onDismiss() }) { Text("Reset") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onApply(keys.zip(v.toList()).toTypedArray()); onDismiss() }) { Text("Apply") }
            }
        }
    }
}

/** Topmost visible layer under [p], taking rotation into account. */
private fun hitTest(p: DesignProject, pt: Offset): DesignLayer? = p.layers.lastOrNull { l ->
    if (!l.visible) return@lastOrNull false
    val cx = l.x + l.width / 2
    val cy = l.y + l.height / 2
    val a = Math.toRadians(-l.rotation.toDouble())
    val dx = pt.x - cx
    val dy = pt.y - cy
    val lx = (dx * cos(a) - dy * sin(a)).toFloat()
    val ly = (dx * sin(a) + dy * cos(a)).toFloat()
    kotlin.math.abs(lx) <= l.width / 2 && kotlin.math.abs(ly) <= l.height / 2
}

/** Scales a layer about its centre; text also scales its font. */
private fun grow(l: DesignLayer, f: Float) = layerArgs(pinched(l, f, 0f))

/** [l] scaled by [f] around its centre and turned by [degrees]; text also scales its font. */
internal fun pinched(l: DesignLayer, f: Float, degrees: Float): DesignLayer {
    val w = (l.width * f).coerceIn(1f, Limits.MAX_COORD)
    val h = (l.height * f).coerceIn(1f, Limits.MAX_COORD)
    val n = l.withCommon(x = l.x - (w - l.width) / 2, y = l.y - (h - l.height) / 2, width = w, height = h, rotation = (l.rotation + degrees) % 360)
    return if (n is TextLayer) n.copy(fontSize = (n.fontSize * f).coerceIn(1f, 1000f)) else n
}

private fun layerArgs(l: DesignLayer): Array<Pair<String, Any?>> {
    val base = arrayOf<Pair<String, Any?>>("x" to l.x, "y" to l.y, "width" to l.width, "height" to l.height, "rotation" to l.rotation)
    return if (l is TextLayer) base + ("fontSize" to l.fontSize) else base
}

/** Which files an [AssetPickerSheet] offers: images, images and videos (clips), or audio. */
enum class AssetKind(val types: Set<String>, val title: String) {
    IMAGE(setOf("image"), "Images"), CLIP(setOf("image", "video"), "Videos and images"), AUDIO(setOf("audio"), "Audio")
}

/** Import from the phone: returns whether an import is running and a launcher for [AssetKind]. */
@Composable
fun rememberImporter(onImported: (Asset) -> Unit): Pair<Boolean, (AssetKind) -> Unit> {
    val ctx = LocalContext.current
    val app = ctx.museApp
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onImported)
    val onUri: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                // videos can be large: copy off the main thread
                val r = withContext(Dispatchers.IO) { runCatching { importAsset(ctx, uri) } }
                importing = false
                r.onSuccess { a -> app.changes.update { it + 1 }; done(a) }.onFailure { ctx.toast("Import failed: ${it.message}") }
            }
        }
    }
    val visual = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), onUri)
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), onUri)
    return importing to { kind ->
        when (kind) {
            AssetKind.IMAGE -> visual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            AssetKind.CLIP -> visual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            AssetKind.AUDIO -> audio.launch("audio/*")
        }
    }
}

/** One asset as a square preview with its name below. */
@Composable
fun AssetTile(a: Asset, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val app = LocalContext.current.museApp
    Column(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        val bmp = remember(a.id) { if (a.type == "audio") null else app.renderer.frame(a.id, 0)?.asImageBitmap() }
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (bmp != null) Image(bmp, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(MuseIcons.MusicNote, a.name, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(a.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        val sub = a.durationMs?.let { formatMs(it) } ?: if (a.sourceProjectId != null) "from Drawing" else a.type
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetPickerSheet(kind: AssetKind = AssetKind.IMAGE, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val tick = rememberTick()
    val assets = remember(tick, kind) { app.muse.assets.list().filter { it.type in kind.types }.reversed() }
    val (importing, import) = rememberImporter { a -> if (a.type in kind.types) onPick(a.id) else ctx.toast("That is ${a.type}; pick ${kind.title.lowercase()}.") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Asset Library · ${kind.title}", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !importing, onClick = { import(kind) }) { Text("Import from phone") }
                if (importing) CircularProgressIndicator(Modifier.size(24.dp))
            }
            if (assets.isEmpty()) Text(
                if (kind == AssetKind.AUDIO) "No audio yet. Import a song or voice recording." else "Nothing here yet. Import from your phone, or send artwork from Drawing (⋮ → Send artwork to Asset Library).",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(assets, key = { it.id }) { a -> AssetTile(a, Modifier.width(104.dp)) { onPick(a.id) } }
            }
        }
    }
}

/** 83500 → "1:23.5" */
fun formatMs(ms: Long) = "%d:%02d.%d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)
