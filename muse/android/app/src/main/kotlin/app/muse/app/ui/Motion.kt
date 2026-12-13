package app.muse.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.muse.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal fun label(id: String) = id.replace('_', ' ').replaceFirstChar { it.uppercase() }

/** The effect stack as tool arguments. */
internal fun fxJson(fx: List<Fx>) = JsonArray(fx.map { f -> buildJsonObject { put("type", f.type); put("amount", f.amount); put("enabled", f.enabled) } })

/** An effect stack: switch each on or off, set its strength, reorder, remove, add from the library. Each change is one undo step. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EffectsSheet(effects: List<Fx>, onDismiss: () -> Unit, types: List<String> = FX_TYPES, onApply: (List<Fx>) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Effects", style = MaterialTheme.typography.titleMedium)
            Text(if (effects.isEmpty()) "Add an effect below. Effects apply top to bottom." else "Applied top to bottom.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            effects.forEachIndexed { i, f ->
                fun set(n: Fx) = onApply(effects.toMutableList().apply { this[i] = n })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(f.enabled, { set(f.copy(enabled = it)) }, Modifier.semantics { contentDescription = "${label(f.type)} on" })
                    Spacer(Modifier.width(8.dp))
                    Text(label(f.type), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton({ onApply(effects.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Icon(MuseIcons.ExpandLess, "Move ${label(f.type)} up") }
                    IconButton({ onApply(effects.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < effects.size - 1) { Icon(MuseIcons.ExpandMore, "Move ${label(f.type)} down") }
                    IconButton({ onApply(effects.filterIndexed { k, _ -> k != i }) }) { Icon(MuseIcons.Delete, "Remove ${label(f.type)}") }
                }
                FilterSlider("Strength", f.amount, 0f..1f, "${(f.amount * 100).roundToInt()}%") { set(f.copy(amount = it)) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                types.forEach { t -> AssistChip({ onApply(effects + Fx(t)) }, { Text(label(t)) }, enabled = effects.size < MAX_FX, leadingIcon = { Icon(MuseIcons.Add, null, Modifier.size(18.dp)) }) }
            }
        }
    }
}

/** How clip [index] of [p] begins: the kind of transition and, for overlapping ones, how long it lasts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransitionSheet(p: VideoProject, c: VideoClip, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_clip_look", "projectId" to p.id, "clipId" to c.id, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Transition from the previous clip", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TRANSITIONS.forEach { t -> FilterChip(c.transition == t, { set("transition" to t) }, { Text(if (t == "fade") "Fade to black" else label(t)) }) }
            }
            if (c.transition in OVERLAP_TRANSITIONS) {
                val i = p.clips.indexOf(c)
                val max = (minOf(p.clips[i - 1].lengthMs, c.lengthMs) / 2).coerceAtLeast(MIN_TRANSITION_MS)
                FilterSlider("Length", p.overlapMs(i).toFloat(), MIN_TRANSITION_MS.toFloat()..max.toFloat().coerceAtMost(5000f), formatMs(p.overlapMs(i))) {
                    set("transitionMs" to it.roundToLong())
                }
                Text("The two clips overlap for this long, so the video gets that much shorter.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A starting curve for the editor: close to the preset, so dragging from it feels continuous. */
private val PRESET_CURVES = mapOf(
    "linear" to listOf(0.33f, 0.33f, 0.67f, 0.67f), "ease_in" to listOf(0.42f, 0f, 1f, 1f), "ease_out" to listOf(0f, 0f, 0.58f, 1f),
    "ease_in_out" to listOf(0.42f, 0f, 0.58f, 1f), "ease_in_cubic" to listOf(0.55f, 0.06f, 0.68f, 0.19f), "ease_out_cubic" to listOf(0.22f, 0.61f, 0.36f, 1f),
    "ease_in_out_cubic" to listOf(0.65f, 0f, 0.35f, 1f), "back_in" to listOf(0.36f, 0f, 0.66f, -0.56f), "back_out" to listOf(0.34f, 1.56f, 0.64f, 1f),
)

/** One overlay key: its values, its easing (a preset or a curve dragged by its two handles), or deleting it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyframeSheet(p: VideoProject, l: DesignLayer, k: Keyframe, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_keyframe", "projectId" to p.id, "layerId" to l.id, "atMs" to k.atMs, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Key at ${formatMs(k.atMs)}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton({ ctx.run("studio_delete_keyframe", "projectId" to p.id, "layerId" to l.id, "atMs" to k.atMs); onDismiss() }) { Text("Delete key") }
            }
            FilterSlider("Move X", k.dx, -p.width.toFloat()..p.width.toFloat(), "${k.dx.roundToInt()} px") { set("dx" to it) }
            FilterSlider("Move Y", k.dy, -p.height.toFloat()..p.height.toFloat(), "${k.dy.roundToInt()} px") { set("dy" to it) }
            FilterSlider("Scale", k.scale, 0.1f..4f, "%.2f×".format(k.scale)) { set("scale" to it) }
            FilterSlider("Rotation", k.rotation, -360f..360f, "${k.rotation.roundToInt()}°") { set("rotation" to it) }
            FilterSlider("Opacity", k.opacity, 0f..1f, "${(k.opacity * 100).roundToInt()}%") { set("opacity" to it) }
            Text("Easing into this key", style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EASINGS.filter { it != "bezier" }.forEach { e -> FilterChip(k.easing == e, { set("easing" to e) }, { Text(label(e)) }) }
                FilterChip(k.easing == "bezier", { set("curve" to JsonArray((k.curve ?: PRESET_CURVES[k.easing] ?: PRESET_CURVES.getValue("ease_in_out")).map(::JsonPrimitive))) }, { Text("Custom curve") })
            }
            CurveEditor(k.easing, k.curve) { c -> set("easing" to "bezier", "curve" to JsonArray(c.map { JsonPrimitive((it * 100).roundToInt() / 100f) })) }
        }
    }
}

/**
 * The easing as a graph (time across, progress up; overshoot shows above and below the box). Dragging either handle
 * turns it into a custom Bézier curve; the curve is sent when the finger lifts.
 */
@Composable
private fun CurveEditor(easing: String, curve: List<Float>?, onCurve: (List<Float>) -> Unit) {
    val start = curve ?: PRESET_CURVES[easing] ?: PRESET_CURVES.getValue("ease_in_out")
    var c by remember(easing, curve) { mutableStateOf(start) }
    var editing by remember(easing, curve) { mutableStateOf(easing == "bezier") }
    val line = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Canvas(Modifier.fillMaxSize().padding(16.dp).semantics { contentDescription = "Easing curve editor" }.pointerInput(easing, curve) {
            var which = -1
            // y runs from -0.5 (bottom) to 1.5 (top), so a back or elastic overshoot stays in view
            fun toPx(x: Float, y: Float) = Offset(x * size.width, (1.5f - y) / 2f * size.height)
            fun fromPx(o: Offset) = (o.x / size.width).coerceIn(0f, 1f) to (1.5f - o.y / size.height * 2f).coerceIn(-1f, 2f)
            detectDragGestures(
                onDragStart = { o ->
                    val h = listOf(toPx(c[0], c[1]), toPx(c[2], c[3]))
                    which = h.indices.minByOrNull { (h[it] - o).getDistance() }!!
                    editing = true
                },
                onDrag = { ch, _ ->
                    ch.consume()
                    val (x, y) = fromPx(ch.position)
                    c = c.toMutableList().apply { this[which * 2] = x; this[which * 2 + 1] = y }
                },
                onDragEnd = { onCurve(c) },
            )
        }) {
            fun toPx(x: Float, y: Float) = Offset(x * size.width, (1.5f - y) / 2f * size.height)
            drawLine(grid, toPx(0f, 0f), toPx(1f, 0f), 2f); drawLine(grid, toPx(0f, 1f), toPx(1f, 1f), 2f)
            val path = Path()
            for (i in 0..64) {
                val t = i / 64f
                val y = if (editing) cubicBezier(c[0], c[1], c[2], c[3], t) else ease(easing, t)
                toPx(t, y).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
            }
            drawPath(path, line, style = Stroke(4f))
            if (editing) listOf(toPx(0f, 0f) to toPx(c[0], c[1]), toPx(1f, 1f) to toPx(c[2], c[3])).forEach { (a, h) ->
                drawLine(accent, a, h, 3f)
                drawCircle(accent, 14f, h)
            }
        }
    }
    if (!editing) Text("Drag on the graph to shape your own curve.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A clip's or layer's mask: none, a rectangle or ellipse placed with sliders, or (layers only) another layer as a luma or
 * alpha track matte; feather and invert for all. [target] names the clip or layer in the tool's terms ("clipId" to id).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaskSheet(projectId: String, target: Pair<String, String>, mask: Mask?, mattes: List<DesignLayer>?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_mask", "projectId" to projectId, target, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Mask", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(mask == null, { set("remove" to true) }, { Text("None") })
                FilterChip(mask?.shape == "rect", { set("shape" to "rect") }, { Text("Rectangle") })
                FilterChip(mask?.shape == "ellipse", { set("shape" to "ellipse") }, { Text("Ellipse") })
                // a matte needs another layer to read; picking the kind picks the nearest layer, changed below
                if (!mattes.isNullOrEmpty()) listOf("luma" to "Luma matte", "alpha" to "Alpha matte").forEach { (k, name) ->
                    FilterChip(mask?.shape == k, { set("shape" to k, "source" to (mask?.source ?: mattes.first().id)) }, { Text(name) })
                }
            }
            if (mask == null) {
                Text(if (mattes.isNullOrEmpty()) "Show only part of it, with a soft edge if you like." else "A shape shows part of it; a matte shows it through another layer's text or picture.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            if (mask.source != null) {
                Text("Matte layer (hidden, it shapes this one)", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    mattes.orEmpty().forEach { l -> FilterChip(mask.source == l.id, { set("source" to l.id) }, { Text(l.name) }) }
                }
            } else {
                FilterSlider("Left", mask.x, 0f..1f, "${(mask.x * 100).roundToInt()}%") { set("x" to it) }
                FilterSlider("Top", mask.y, 0f..1f, "${(mask.y * 100).roundToInt()}%") { set("y" to it) }
                FilterSlider("Width", mask.width, 0.01f..1f, "${(mask.width * 100).roundToInt()}%") { set("width" to it) }
                FilterSlider("Height", mask.height, 0.01f..1f, "${(mask.height * 100).roundToInt()}%") { set("height" to it) }
            }
            FilterSlider("Feather", mask.feather, 0f..0.5f, "${(mask.feather * 200).roundToInt()}%") { set("feather" to it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Invert (show the outside)", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Switch(mask.invert, { set("invert" to it) })
            }
        }
    }
}

private val KEY_COLORS = listOf("#FF00FF00" to "Green", "#FF0000FF" to "Blue", "#FFFFFFFF" to "White", "#FF000000" to "Black")

/** Background removal for a clip, image or video layer: off, a chroma key (screen colour + similarity, softness, spill) or a luma key. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeySheet(projectId: String, target: Pair<String, String>, key: Key?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_key", "projectId" to projectId, target, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Remove background", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(key == null, { set("remove" to true) }, { Text("Off") })
                FilterChip(key?.type == "chroma", { set("type" to "chroma") }, { Text("Chroma key") })
                FilterChip(key?.type == "luma", { set("type" to "luma") }, { Text("Luma key") })
            }
            when (key?.type) {
                "chroma" -> {
                    Text("Screen colour", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KEY_COLORS.forEach { (c, name) -> FilterChip(key.color.equals(c, true), { set("color" to c) }, { Text(name) }) }
                    }
                    ColorRow(key.color, { set("color" to it) })
                    FilterSlider("Similarity", key.similarity, 0f..1f, "${(key.similarity * 100).roundToInt()}%") { set("similarity" to it) }
                    FilterSlider("Softness", key.softness, 0f..1f, "${(key.softness * 100).roundToInt()}%") { set("softness" to it) }
                    FilterSlider("Spill", key.spill, 0f..1f, "${(key.spill * 100).roundToInt()}%") { set("spill" to it) }
                }
                "luma" -> {
                    FilterSlider("Threshold", key.threshold, 0f..1f, "${(key.threshold * 100).roundToInt()}%") { set("threshold" to it) }
                    FilterSlider("Softness", key.softness, 0f..1f, "${(key.softness * 100).roundToInt()}%") { set("softness" to it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Remove bright parts instead", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Switch(key.invert, { set("invert" to it) })
                    }
                }
                else -> Text("Chroma key takes out a screen colour (green screen); luma key takes out dark or bright parts.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Layers that can be [l]'s track matte: text, shape and image layers other than itself without a matte of their own. */
internal fun mattesFor(layers: List<DesignLayer>, l: DesignLayer?) = layers.filter { it.id != l?.id && it !is VideoLayer && it.mask?.source == null }.reversed()
