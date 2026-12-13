package app.muse.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.muse.app.shapePath
import app.muse.core.*
import kotlin.math.roundToInt

private val SHAPE_NAMES = mapOf("rect" to "Rectangle", "ellipse" to "Ellipse", "triangle" to "Triangle", "diamond" to "Diamond", "polygon" to "Hexagon",
    "star" to "Star", "arrow" to "Arrow", "cross" to "Cross", "heart" to "Heart")

/** The shape library: every built-in shape as a picture, plus "Draw your own" (a path traced with a finger). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShapePickerSheet(onDismiss: () -> Unit, onDraw: () -> Unit, onPick: (String, Int) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Shapes", style = MaterialTheme.typography.titleMedium)
            val all = SHAPE_NAMES.map { (k, n) -> Triple(k, if (k == "polygon") 6 else 5, n) } + Triple("polygon", 5, "Pentagon") + Triple("star", 8, "Burst")
            all.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (k, sides, name) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onPick(k, sides) }.padding(6.dp).semantics(mergeDescendants = true) { contentDescription = name },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Canvas(Modifier.size(48.dp)) { drawShape(ShapeLayer("", "", 0f, 0f, size.width, size.height, k, sides = sides, inner = if (k == "star" && sides > 5) 0.7f else 0.45f), ink) }
                            Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            OutlinedButton(onDraw, Modifier.fillMaxWidth()) { Icon(MuseIcons.PenNib, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Draw your own shape") }
        }
    }
}

private fun DrawScope.drawShape(l: ShapeLayer, c: Color) {
    val o = l.outline()
    when {
        o.isNotEmpty() -> drawPath(shapePath(o, 0f, 0f).asComposePath(), c)
        l.shape == "ellipse" -> drawOval(c)
        else -> drawRect(c)
    }
}

/**
 * Outline, shadow, glow, border and corners of a text, shape or image layer (Canva's "effects" for elements). Each slider
 * is one undo step; colours apply at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSheet(projectId: String, l: DesignLayer, onDismiss: () -> Unit) = AppearanceSheet(projectId, l.id, l.appearance, l.width, l.height, true, onDismiss)

/** The same for a drawing layer ([box] false): no border or corners, since its paint has no box. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSheet(projectId: String, layerId: String, appearance: Appearance?, width: Float, height: Float, box: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val a = appearance ?: Appearance()
    fun set(vararg x: Pair<String, Any?>) = ctx.run("studio_set_appearance", "projectId" to projectId, "layerId" to layerId, *x)
    var tab by remember { mutableStateOf("outline") }
    val big = maxOf(width, height)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Style", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton({ set("remove" to true) }, enabled = appearance != null) { Text("Clear all") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOfNotNull("outline" to "Outline", "shadow" to "Shadow", "glow" to "Glow", ("border" to "Border & corners").takeIf { box }).forEach { (k, n) -> FilterChip(tab == k, { tab = k }, { Text(n) }) }
            }
            // presets first: one tap gives a usable look, the sliders fine-tune it
            when (tab) {
                "outline" -> {
                    FilterSlider("Width", a.outlineWidth, 0f..40f, "${a.outlineWidth.roundToInt()} px") { set("outlineWidth" to it) }
                    ColorRow(a.outlineColor, { set("outlineColor" to it, "outlineWidth" to (a.outlineWidth.takeIf { w -> w > 0f } ?: 6f)) })
                }
                "shadow" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip({ set("shadowColor" to "#73000000", "shadowBlur" to big * 0.04f, "shadowX" to 0, "shadowY" to big * 0.03f) }, { Text("Soft") })
                        AssistChip({ set("shadowColor" to "#FF000000", "shadowBlur" to 0, "shadowX" to big * 0.03f, "shadowY" to big * 0.03f) }, { Text("Hard") })
                        AssistChip({ set("shadowBlur" to 0, "shadowX" to 0, "shadowY" to 0) }, { Text("None") })
                    }
                    FilterSlider("Blur", a.shadowBlur, 0f..100f, "${a.shadowBlur.roundToInt()} px") { set("shadowBlur" to it) }
                    FilterSlider("Right", a.shadowX, -100f..100f, "${a.shadowX.roundToInt()} px") { set("shadowX" to it) }
                    FilterSlider("Down", a.shadowY, -100f..100f, "${a.shadowY.roundToInt()} px") { set("shadowY" to it) }
                    ColorRow(a.shadowColor, { set("shadowColor" to it) })
                }
                "glow" -> {
                    FilterSlider("Size", a.glowSize, 0f..80f, "${a.glowSize.roundToInt()} px") { set("glowSize" to it) }
                    ColorRow(a.glowColor, { set("glowColor" to it, "glowSize" to (a.glowSize.takeIf { s -> s > 0f } ?: 16f)) })
                }
                else -> {
                    FilterSlider("Border", a.borderWidth, 0f..60f, "${a.borderWidth.roundToInt()} px") { set("borderWidth" to it) }
                    FilterSlider("Corners", a.cornerRadius, 0f..minOf(width, height) / 2, "${a.cornerRadius.roundToInt()} px") { set("cornerRadius" to it) }
                    ColorRow(a.borderColor, { set("borderColor" to it, "borderWidth" to (a.borderWidth.takeIf { w -> w > 0f } ?: 8f)) })
                }
            }
        }
    }
}

/**
 * Canvas size: named presets (social, thumbnails, covers, print with bleed) or the classic ratios, resized by scaling the
 * content or keeping it; and the bleed and safe-area guides.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CanvasSheet(p: LayeredProject, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableStateOf(true) }
    val video = p is VideoProject
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Canvas size · ${p.width} × ${p.height}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(scale, { scale = true }, { Text("Scale content to fit") })
                FilterChip(!scale, { scale = false }, { Text("Keep sizes") })
            }
            fun resize(preset: String) = ctx.run("studio_resize_canvas", "projectId" to p.id, "preset" to preset, "mode" to if (scale) "scale" else "keep")
            CANVAS_PRESETS.filter { !video || it.group != "Print" }.groupBy { it.group }.forEach { (group, list) ->
                Text(group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { c -> FilterChip(c.width == p.width && c.height == p.height, { resize(c.id) }, { Text("${c.name} ${c.width}×${c.height}") }) }
                }
            }
            Text("Ratio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PRESETS.forEach { (k, wh) -> FilterChip(wh.first == p.width && wh.second == p.height, { resize(k) }, { Text(k) }) }
            }
            HorizontalDivider()
            Text("Guides (shown while editing, never exported)", style = MaterialTheme.typography.labelMedium)
            val g = p.guides ?: LayoutGuides()
            fun guides(vararg a: Pair<String, Any?>) = ctx.run("studio_set_guides", "projectId" to p.id, *a)
            val short = minOf(p.width, p.height).toFloat()
            if (!video) FilterSlider("Bleed", g.bleed, 0f..short * 0.1f, "${g.bleed.roundToInt()} px") { guides("bleed" to it) }
            val margin = g.safe.minOrNull() ?: 0f
            FilterSlider("Safe margin", margin, 0f..short * 0.3f, "${margin.roundToInt()} px") { guides("safeMargin" to it) }
            TextButton({ guides("remove" to true) }, enabled = p.guides != null) { Text("Hide guides") }
        }
    }
}

/** The bleed line (where print is cut) in red and the safe area in blue, dashed, over a [w]×[h] canvas drawn [k] screen px per canvas px. */
internal fun DrawScope.layoutGuides(g: LayoutGuides?, w: Float, h: Float, k: Float) {
    if (g == null) return
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f / k, 6f / k))
    if (g.bleed > 0f) drawRect(Color(0xFFE53935), Offset(g.bleed, g.bleed), Size(w - 2 * g.bleed, h - 2 * g.bleed), style = Stroke(1.5f / k, pathEffect = dash))
    if (g.safe.size == 4) g.safe.let { (l, t, r, b) -> drawRect(Color(0xFF1E88E5), Offset(l, t), Size(w - l - r, h - t - b), style = Stroke(1.5f / k, pathEffect = dash)) }
}
