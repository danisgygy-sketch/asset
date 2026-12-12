package app.muse.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import kotlinx.coroutines.flow.update
import java.util.UUID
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
    var editText by remember { mutableStateOf<TextLayer?>(null) }
    var addingText by remember { mutableStateOf(false) }
    var showImages by remember { mutableStateOf(false) }
    var showBackground by remember { mutableStateOf(false) }

    // while dragging, render the layer at its moved position; commit once on release
    val display = drag?.let { (lid, d) -> project.copy(layers = project.layers.map { if (it.id == lid) it.withCommon(x = it.x + d.x, y = it.y + d.y) else it }) } ?: project
    val bitmap = remember(display) { app.renderer.bitmap(display, 1600).asImageBitmap() }

    fun update(vararg p: Pair<String, Any?>) = selected?.let { ctx.run("studio_update_layer", "projectId" to id, "layerId" to it.id, *p) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { TextButton(onClick = back) { Text("← Back") } },
                actions = {
                    TextButton(onClick = { ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Text("Undo") }
                    TextButton(onClick = { ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Text("Redo") }
                    TextButton(onClick = { ctx.run("projects_export_png", "projectId" to id)?.let { ctx.toast("Saved to ${it.str("savedTo")}") } }) { Text("Export") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (selected == null) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ addingText = true }, { Text("+ Text") })
                            AssistChip({ ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to "rect")?.let { selectedId = it.str("layerId") } }, { Text("+ Rectangle") })
                            AssistChip({ ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to "ellipse")?.let { selectedId = it.str("layerId") } }, { Text("+ Ellipse") })
                            AssistChip({ showImages = true }, { Text("+ Image") })
                            AssistChip({ showBackground = true }, { Text("Background") })
                        }
                        Text("Tap a layer to select it, drag to move it.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(selected.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedId = null }) { Text("Done") }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (selected is TextLayer) AssistChip({ editText = selected }, { Text("Edit text") })
                            AssistChip({ grow(selected, 1 / 1.1f).let { update(*it) } }, { Text("Smaller") })
                            AssistChip({ grow(selected, 1.1f).let { update(*it) } }, { Text("Bigger") })
                            AssistChip({ update("rotation" to selected.rotation - 15) }, { Text("⟲ 15°") })
                            AssistChip({ update("rotation" to selected.rotation + 15) }, { Text("⟳ 15°") })
                            val index = project.layers.indexOf(selected)
                            AssistChip({ ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index + 1) }, { Text("Forward") }, enabled = index < project.layers.size - 1)
                            AssistChip({ ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index - 1) }, { Text("Backward") }, enabled = index > 0)
                            AssistChip({ ctx.run("studio_duplicate_layer", "projectId" to id, "layerId" to selected.id)?.let { selectedId = it.str("layerId") } }, { Text("Duplicate") })
                            AssistChip({ ctx.run("studio_delete_layer", "projectId" to id, "layerId" to selected.id); selectedId = null }, { Text("Delete") })
                        }
                        when (selected) {
                            is TextLayer -> ColorRow(selected.color, { update("color" to it) })
                            is ShapeLayer -> ColorRow(selected.fill, { update("fill" to it) })
                            is ImageLayer -> {}
                        }
                        var op by remember(selected.id, selected.opacity) { mutableFloatStateOf(selected.opacity) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Opacity ${(op * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
                            Slider(op, { op = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f), onValueChangeFinished = { update("opacity" to op) })
                        }
                    }
                }
            }
        },
    ) { pad ->
        var box by remember { mutableStateOf(IntSize.Zero) }
        val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.94f
        val origin = Offset((box.width - project.width * fit) / 2, (box.height - project.height * fit) / 2)
        val toDoc by rememberUpdatedState { p: Offset -> (p - origin) / fit }
        val current by rememberUpdatedState(project)
        val currentSelected by rememberUpdatedState(selectedId)

        Canvas(
            Modifier.padding(pad).fillMaxSize().background(Color(0xFF2A2B2F)).clipToBounds().onSizeChanged { box = it }
                .pointerInput(id) { detectTapGestures { selectedId = hitTest(current, toDoc(it))?.id } }
                .pointerInput(id) {
                    detectDragGestures(
                        onDragStart = { p ->
                            val hit = hitTest(current, toDoc(p))
                            val target = hit?.id ?: currentSelected
                            if (hit != null) selectedId = hit.id
                            drag = target?.let { it to Offset.Zero }
                        },
                        onDrag = { change, amount -> change.consume(); drag = drag?.let { (lid, d) -> lid to d + amount / fit } },
                        onDragEnd = {
                            drag?.let { (lid, d) ->
                                current.layers.firstOrNull { it.id == lid }?.let { l ->
                                    ctx.run("studio_update_layer", "projectId" to id, "layerId" to lid, "x" to l.x + d.x, "y" to l.y + d.y)
                                }
                            }
                            drag = null
                        },
                        onDragCancel = { drag = null },
                    )
                }
        ) {
                withTransform({ translate(origin.x, origin.y); scale(fit, fit, pivot = Offset.Zero) }) {
                drawImage(bitmap, dstSize = IntSize(project.width, project.height), filterQuality = FilterQuality.Medium)
                display.layers.firstOrNull { it.id == selectedId }?.let { l ->
                    rotate(l.rotation, Offset(l.x + l.width / 2, l.y + l.height / 2)) {
                        drawRect(Color(0xFF2B7CFF), Offset(l.x, l.y), Size(l.width, l.height), style = Stroke(width = 3f / fit))
                    }
                }
            }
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
    if (showImages) ImagePickerSheet(onDismiss = { showImages = false }) { assetId ->
        ctx.run("studio_add_image_layer", "projectId" to id, "assetId" to assetId)?.let { selectedId = it.str("layerId") }
        showImages = false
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
private fun grow(l: DesignLayer, f: Float): Array<Pair<String, Any?>> {
    val w = l.width * f
    val h = l.height * f
    val base = arrayOf<Pair<String, Any?>>("x" to l.x - (w - l.width) / 2, "y" to l.y - (h - l.height) / 2, "width" to w, "height" to h)
    return if (l is TextLayer) base + ("fontSize" to (l.fontSize * f).coerceIn(1f, 1000f)) else base
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagePickerSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val tick = rememberTick()
    val assets = remember(tick) { app.muse.assets.list().filter { it.type == "image" }.reversed() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val cr = ctx.contentResolver
            val bytes = cr.openInputStream(uri)!!.use { it.readBytes() }
            if (bytes.size > 30 * 1024 * 1024) { ctx.toast("That image is larger than 30 MB."); return@rememberLauncherForActivityResult }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth <= 0) { ctx.toast("Muse could not read that image."); return@rememberLauncherForActivityResult }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.take(60) ?: "Image"
            val asset = app.muse.assets.add(UUID.randomUUID().toString().take(12), name, bytes, cr.getType(uri) ?: "image/jpeg", o.outWidth, o.outHeight, null, System.currentTimeMillis())
            app.changes.update { it + 1 }
            onPick(asset.id)
        } catch (e: Exception) {
            ctx.toast("Import failed: ${e.message}")
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Asset Library", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Import from phone") }
            if (assets.isEmpty()) Text("Nothing here yet. Import a photo, or send artwork from Drawing (⋮ → Send artwork to Asset Library).", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(assets, key = { it.id }) { a ->
                    Column(Modifier.width(104.dp).clickable { onPick(a.id) }) {
                        val bmp = remember(a.id) { app.renderer.image(a.id)?.asImageBitmap() }
                        Box(Modifier.size(104.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            if (bmp != null) Image(bmp, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        Text(a.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (a.sourceProjectId != null) Text("from Drawing", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
