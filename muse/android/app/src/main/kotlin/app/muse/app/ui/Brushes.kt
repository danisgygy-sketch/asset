package app.muse.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.app.builtinMask
import app.muse.core.*
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt
import kotlin.math.sin

/** The tool arguments of a custom brush (empty for a plain one). */
internal fun specArgs(s: BrushSpec?): Array<Pair<String, Any?>> = if (s == null) emptyArray() else arrayOf(
    "tip" to s.tip, "spacing" to s.spacing, "angle" to s.angle, "followStroke" to s.followStroke, "roundness" to s.roundness,
    "taperStart" to s.taperStart, "taperEnd" to s.taperEnd, "pressureSize" to s.pressureSize, "pressureOpacity" to s.pressureOpacity,
    "flow" to s.flow, "scatter" to s.scatter, "sizeJitter" to s.sizeJitter, "angleJitter" to s.angleJitter,
    "texture" to (s.texture ?: ""), "textureScale" to s.textureScale, "taperOpacity" to s.taperOpacity,
    "hueJitter" to s.hueJitter, "satJitter" to s.satJitter, "valueJitter" to s.valueJitter,
)

/** A sample S-stroke painted with the brush by the real renderer, pressure rising then falling. */
@Composable
internal fun BrushPreview(brush: String, spec: BrushSpec?, size: Float, color: String, modifier: Modifier = Modifier) {
    val app = LocalContext.current.museApp
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bmp = remember(brush, spec, size, color, dark) {
        val (w, h) = 600 to 120
        val pts = (0..60).flatMap { i -> val t = i / 60f; listOf(30 + t * 540, 60 + 30 * sin(t * 2 * Math.PI).toFloat(), sin(t * Math.PI).toFloat().coerceAtLeast(0.15f)) }
        android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            val c = android.graphics.Canvas(b)
            if (brush in PIXEL_BRUSHES) {
                // smudge, mixer and liquify move paint already there: show them pulling through two bands of colour
                val px = IntArray(w * h) { i -> if ((i % w) / 100 % 2 == 0) 0xFFE53935.toInt() else 0xFF1E88E5.toInt() }
                if (brush in LIQUIFY) liquify(px, w, h, pts, size.coerceIn(8f, 48f) / 2, 0.8f, brush)
                else smudge(px, w, h, pts, size.coerceIn(2f, 48f) / 2, 0.8f, if (brush == "mixer") colorToArgb(color) else null)
                b.setPixels(px, 0, w, 0, 0, w, h)
                return@also
            }
            val s = Stroke("preview", pts, color, size.coerceIn(2f, 48f), brush = brush, spec = spec)
            c.saveLayer(null, null); app.renderer.drawStroke(c, s); c.restore()
        }.asImageBitmap()
    }
    Box(modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp)).background(if (dark) androidx.compose.ui.graphics.Color(0xFFF4F4F4) else MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Image(bmp, "Brush preview", Modifier.fillMaxSize())
    }
}

private fun androidx.compose.ui.graphics.Color.luminance() = 0.299f * red + 0.587f * green + 0.114f * blue

/** A material's mask, tinted in the text colour. */
@Composable
internal fun MaterialSwatch(id: String, stamp: Boolean, modifier: Modifier = Modifier) {
    val app = LocalContext.current.museApp
    val img = remember(id) { (if (id.startsWith("tip:")) builtinMask(id) else app.renderer.material(id, stamp))?.asImageBitmap() }
    Box(modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        img?.let { Image(it, null, Modifier.size(36.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)) }
    }
}

/** Every setting of a custom brush, with a live preview; [onChange] gets the new spec, [onSave] saves it as a preset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrushEditorSheet(brush: String, spec: BrushSpec?, size: Float, color: String, onDismiss: () -> Unit, onChange: (BrushSpec?) -> Unit, onSave: (String) -> Unit) {
    val app = LocalContext.current.museApp
    val s = spec ?: BrushSpec(spacing = 0.05f)
    var naming by remember { mutableStateOf(false) }
    val mats = remember { app.muse.library.materials() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Brush settings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (spec != null) TextButton({ onChange(null) }) { Text("Simple brush") }
                Button({ naming = true }) { Text("Save preset") }
            }
            BrushPreview(brush, spec, size, color)
            Text("Tip", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (BUILTIN_TIPS.map { "tip:$it" to it } + mats.filter { it.kind == "stamp" }.map { it.id to it.id }).forEach { (mask, tip) ->
                    val on = spec != null && s.tip == tip
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).then(if (on) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier).padding(3.dp)
                        .clickable { onChange(s.copy(tip = tip)) }) { MaterialSwatch(mask, true) }
                }
            }
            FilterSlider("Spacing", s.spacing, 0.01f..2f, "${(s.spacing * 100).roundToInt()}%") { onChange(s.copy(spacing = it)) }
            FilterSlider("Angle", s.angle, -180f..180f, "${s.angle.roundToInt()}°") { onChange(s.copy(angle = it)) }
            FilterSlider("Roundness", s.roundness, 0.05f..1f, "${(s.roundness * 100).roundToInt()}%") { onChange(s.copy(roundness = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Turn with the stroke", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Switch(s.followStroke, { onChange(s.copy(followStroke = it)) })
            }
            Text("Taper and pressure", style = MaterialTheme.typography.titleSmall)
            FilterSlider("Taper start", s.taperStart, 0f..1f, "${(s.taperStart * 100).roundToInt()}%") { onChange(s.copy(taperStart = it)) }
            FilterSlider("Taper end", s.taperEnd, 0f..1f, "${(s.taperEnd * 100).roundToInt()}%") { onChange(s.copy(taperEnd = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Taper fades the paint too", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Switch(s.taperOpacity, { onChange(s.copy(taperOpacity = it)) })
            }
            FilterSlider("Pressure → size", s.pressureSize, 0f..1f, "${(s.pressureSize * 100).roundToInt()}%") { onChange(s.copy(pressureSize = it)) }
            FilterSlider("Pressure → opacity", s.pressureOpacity, 0f..1f, "${(s.pressureOpacity * 100).roundToInt()}%") { onChange(s.copy(pressureOpacity = it)) }
            FilterSlider("Flow", s.flow, 0.01f..1f, "${(s.flow * 100).roundToInt()}%") { onChange(s.copy(flow = it)) }
            Text("Scatter", style = MaterialTheme.typography.titleSmall)
            FilterSlider("Scatter", s.scatter, 0f..3f, "${(s.scatter * 100).roundToInt()}%") { onChange(s.copy(scatter = it)) }
            FilterSlider("Size jitter", s.sizeJitter, 0f..1f, "${(s.sizeJitter * 100).roundToInt()}%") { onChange(s.copy(sizeJitter = it)) }
            FilterSlider("Angle jitter", s.angleJitter, 0f..360f, "${s.angleJitter.roundToInt()}°") { onChange(s.copy(angleJitter = it)) }
            Text("Colour jitter", style = MaterialTheme.typography.titleSmall)
            FilterSlider("Hue", s.hueJitter, 0f..1f, "±${(s.hueJitter * 60).roundToInt()}°") { onChange(s.copy(hueJitter = it)) }
            FilterSlider("Saturation", s.satJitter, 0f..1f, "±${(s.satJitter * 50).roundToInt()}%") { onChange(s.copy(satJitter = it)) }
            FilterSlider("Brightness", s.valueJitter, 0f..1f, "±${(s.valueJitter * 50).roundToInt()}%") { onChange(s.copy(valueJitter = it)) }
            Text("Texture", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(s.texture == null, { onChange(s.copy(texture = null)) }, { Text("None") })
                mats.filter { it.kind == "texture" || it.kind == "pattern" }.forEach { m ->
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).then(if (s.texture == m.id) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier).padding(3.dp)
                        .clickable { onChange(s.copy(texture = m.id)) }) { MaterialSwatch(m.id, false) }
                }
            }
            if (s.texture != null) FilterSlider("Texture scale", s.textureScale, 0.2f..5f, "%.1f×".format(s.textureScale)) { onChange(s.copy(textureScale = it)) }
        }
    }
    if (naming) TextDialog("Save brush preset", "My brush", onDismiss = { naming = false }) { onSave(it); naming = false }
}

private const val FAVORITES = "Favourites"

private fun BrushPreset.inGroup(g: String, favs: Set<String>) = when (g) {
    FAVORITES -> id in favs
    MY_BRUSHES -> !builtin
    else -> category == g
}

/** Presets (favourites, import/export) and materials (stamps, textures, patterns); [onUse] picks a preset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrushLibrarySheet(onDismiss: () -> Unit, onUse: (BrushPreset) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    var version by remember { mutableIntStateOf(0) }
    val lib = app.muse.library
    val presets = remember(version) { lib.presets() }
    val favs = remember(version) { lib.favorites() }
    val mats = remember(version) { lib.materials() }
    var tab by remember { mutableIntStateOf(0) }
    var addingMaterial by remember { mutableStateOf(false) }
    var pendingAsset by remember { mutableStateOf<String?>(null) }
    var exportData by remember { mutableStateOf<String?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val data = exportData
        if (uri != null && data != null) runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(data.toByteArray()) } }
            .onSuccess { ctx.toast("Brushes exported") }.onFailure { ctx.toast("Export failed: ${it.message}") }
        exportData = null
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val len = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1
            if (len > 64L * 1024 * 1024) error("That file is larger than 64 MB.")
            ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        }.onSuccess { text -> ctx.run("brushes_import", "data" to text)?.let { r -> version++; ctx.toast("Imported ${r.jsonObject["presetIds"]!!.jsonArray.size} brushes") } }
            .onFailure { ctx.toast("Import failed: ${it.message}") }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Brush library", style = MaterialTheme.typography.titleMedium)
            PrimaryTabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Brushes") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Materials") })
            }
            if (tab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ opener.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }) { Icon(MuseIcons.Download, null); Spacer(Modifier.width(6.dp)); Text("Import") }
                    OutlinedButton({
                        ctx.run("brushes_export")?.let { r -> exportData = r.str("data"); saver.launch("muse-brushes.musebrush") }
                    }, enabled = presets.any { !it.builtin }) { Icon(MuseIcons.Upload, null); Spacer(Modifier.width(6.dp)); Text("Export saved") }
                }
                // favourites, saved ones, then one chip per purpose: ~230 brushes stay one tap away without a long scroll
                var group by rememberSaveable { mutableStateOf(if (favs.isNotEmpty()) FAVORITES else BRUSH_CATEGORIES.first()) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(FAVORITES, MY_BRUSHES) + BRUSH_CATEGORIES).forEach { g ->
                        if (g == group || presets.any { it.inGroup(g, favs) }) FilterChip(group == g, { group = g }, { Text(g) })
                    }
                }
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    presets.filter { it.inGroup(group, favs) }.forEach { p ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { onUse(p) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BrushPreview(p.brush, p.spec, p.size, "#FF222222", Modifier.height(40.dp))
                            }
                            IconButton({ ctx.run("brushes_set_favorite", "id" to p.id, "favorite" to (p.id !in favs)); version++ }) {
                                Icon(MuseIcons.Star, if (p.id in favs) "Remove from favourites" else "Add to favourites",
                                    tint = if (p.id in favs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                            }
                            if (!p.builtin) IconButton({ ctx.run("brushes_delete_preset", "id" to p.id); version++ }) { Icon(MuseIcons.Delete, "Delete ${p.name}") }
                        }
                    }
                }
            } else {
                Button({ addingMaterial = true }) { Icon(MuseIcons.Image, null); Spacer(Modifier.width(6.dp)); Text("Add from image") }
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("stamp" to "Stamps (brush tips)", "texture" to "Textures", "pattern" to "Patterns (fill)").forEach { (kind, title) ->
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            mats.filter { it.kind == kind }.forEach { m ->
                                Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    MaterialSwatch(m.id, kind == "stamp")
                                    Text(m.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!m.builtin) TextButton({ ctx.run("materials_remove", "id" to m.id); version++ }, contentPadding = PaddingValues(0.dp)) { Text("Remove", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (addingMaterial) AssetPickerSheet(onDismiss = { addingMaterial = false }) { pendingAsset = it; addingMaterial = false }
    pendingAsset?.let { asset ->
        AlertDialog(
            onDismissRequest = { pendingAsset = null },
            title = { Text("Use this image as") },
            text = {
                Column {
                    listOf("stamp" to "Stamp: a brush tip in the brush colour", "texture" to "Texture: grain inside brush strokes", "pattern" to "Pattern: for the fill bucket").forEach { (k, label) ->
                        TextButton({ ctx.run("materials_add", "assetId" to asset, "kind" to k); version++; pendingAsset = null }) { Text(label) }
                    }
                }
            },
            confirmButton = { TextButton({ pendingAsset = null }) { Text("Cancel") } },
        )
    }
}
