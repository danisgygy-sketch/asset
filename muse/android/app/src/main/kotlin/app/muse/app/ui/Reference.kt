package app.muse.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import app.muse.core.DrawingProject
import app.muse.app.museApp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/**
 * The reference window (ibisPaint style): pictures floating over the canvas while drawing, never layers.
 * Drag the bar to move it, pinch the picture to zoom, tap it to pick a colour.
 */
@Composable
internal fun ReferenceWindow(project: DrawingProject, onPick: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    var at by remember { mutableStateOf(Offset.Zero) }
    var tab by remember(project.id) { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    val refs = project.references
    if (tab >= refs.size) tab = (refs.size - 1).coerceAtLeast(0)
    fun set(ids: List<String>) = ctx.run("drawing_set_references", "projectId" to project.id, "assetIds" to JsonArray(ids.map(::JsonPrimitive)))
    Surface(
        modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.width(200.dp),
        shape = RoundedCornerShape(12.dp), tonalElevation = 3.dp, shadowElevation = 6.dp,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); at += d } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MuseIcons.Images, null, Modifier.padding(start = 8.dp).size(18.dp))
                Text("Reference", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp).weight(1f))
                IconButton({ adding = true }, enabled = refs.size < 8) { Icon(MuseIcons.Add, "Add a reference picture") }
                IconButton(onClose) { Icon(MuseIcons.Close, "Hide references") }
            }
            if (refs.isEmpty()) {
                Text("Add a picture to look at while you draw. It is never part of the artwork.", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
            } else {
                if (refs.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    refs.forEachIndexed { i, _ -> FilterChip(tab == i, { tab = i }, { Text("${i + 1}") }) }
                }
                val id = refs[tab]
                val bmp = remember(id) { app.renderer.image(id) }
                var zoom by remember(id) { mutableFloatStateOf(1f) }
                var pan by remember(id) { mutableStateOf(Offset.Zero) }
                var box by remember { mutableStateOf(IntSize.Zero) }
                Box(Modifier.fillMaxWidth().height(200.dp).clipToBounds().background(MaterialTheme.colorScheme.surfaceDim).onSizeChanged { box = it }
                    .pointerInput(id) { detectTransformGestures { _, p, z, _ -> zoom = (zoom * z).coerceIn(1f, 8f); pan = if (zoom == 1f) Offset.Zero else pan + p } }
                    .pointerInput(id, bmp) {
                        detectTapGestures { t ->
                            val b = bmp ?: return@detectTapGestures
                            // undo the zoom about the centre, then the fit
                            val c = Offset(box.width / 2f, box.height / 2f)
                            val q = (t - c - pan) / zoom + c
                            val fit = minOf(box.width.toFloat() / b.width, box.height.toFloat() / b.height)
                            val x = ((q.x - (box.width - b.width * fit) / 2) / fit).toInt()
                            val y = ((q.y - (box.height - b.height * fit) / 2) / fit).toInt()
                            if (x in 0 until b.width && y in 0 until b.height) onPick("#%08X".format(b.getPixel(x, y) or (0xFF shl 24)))
                        }
                    }) {
                    bmp?.let { Image(it.asImageBitmap(), "Reference picture ${tab + 1}, tap to pick a colour", Modifier.fillMaxSize()
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }, contentScale = ContentScale.Fit) }
                }
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tap to pick a colour", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    TextButton({ set(refs - id) }) { Text("Remove") }
                }
            }
        }
    }
    if (adding) AssetPickerSheet(AssetKind.IMAGE, onDismiss = { adding = false }) { picked ->
        adding = false
        set((refs + picked).distinct())?.let { tab = (refs + picked).distinct().indexOf(picked) }
    }
}
