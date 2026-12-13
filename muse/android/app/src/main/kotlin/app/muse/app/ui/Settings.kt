package app.muse.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A curve from x, y pairs in 0..1 ([pts]; empty = straight). Tap to add a point, drag one to move it, drag it off the
 * square to remove it. [onDone] gets the new points when a finger lifts.
 */
@Composable
fun CurveEditor(pts: List<Float>, tint: Color, modifier: Modifier = Modifier, onDone: (List<Float>) -> Unit) {
    var work by remember(pts) { mutableStateOf(pts.ifEmpty { listOf(0f, 0f, 1f, 1f) }.chunked(2).map { Offset(it[0], it[1]) }) }
    val done by rememberUpdatedState(onDone)
    val line = MaterialTheme.colorScheme.outlineVariant
    fun commit(list: List<Offset>) = done(list.sortedBy { it.x }.distinctBy { it.x }.flatMap { listOf(it.x, it.y) }.let { if (it == listOf(0f, 0f, 1f, 1f)) emptyList() else it })
    Canvas(modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .semantics { contentDescription = "Curve" }
        .pointerInput(Unit) {
            detectTapGestures { o ->
                val p = Offset((o.x / size.width).coerceIn(0f, 1f), (1 - o.y / size.height).coerceIn(0f, 1f))
                if (work.size < 16) { work = (work + p).sortedBy { it.x }; commit(work) }
            }
        }
        .pointerInput(Unit) {
            var idx = -1
            detectDragGestures(
                onDragStart = { o -> idx = work.indexOfFirst { hypot(it.x * size.width - o.x, (1 - it.y) * size.height - o.y) < 28.dp.toPx() } },
                onDragEnd = {
                    // dragged out of the square: the point goes (the ends always stay)
                    if (idx > 0 && idx < work.lastIndex && work[idx].let { it.x !in 0.001f..0.999f || it.y !in 0f..1f }) work = work.filterIndexed { i, _ -> i != idx }
                    work = work.map { Offset(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
                    if (idx >= 0) commit(work); idx = -1
                },
            ) { c, d ->
                if (idx < 0) return@detectDragGestures
                c.consume()
                work = work.mapIndexed { i, p -> if (i == idx) Offset(p.x + d.x / size.width, p.y - d.y / size.height) else p }
            }
        }) {
        for (k in 1..3) {
            drawLine(line, Offset(size.width * k / 4, 0f), Offset(size.width * k / 4, size.height))
            drawLine(line, Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4))
        }
        val table = curveTable(work.sortedBy { it.x }.distinctBy { it.x }.map { Offset(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }.flatMap { listOf(it.x, it.y) })
        val path = Path().apply { for (v in 0..255) (Offset(v / 255f * size.width, (1 - table[v] / 255f) * size.height)).let { if (v == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        drawPath(path, tint, style = Stroke(2.dp.toPx()))
        work.forEach { drawCircle(tint, 6.dp.toPx(), Offset(it.x * size.width, (1 - it.y) * size.height)) }
    }
}

private val GRADIENT_MAPS = listOf(
    "Noir" to listOf("#FF000000", "#FFFFFFFF"),
    "Sepia" to listOf("#FF2B1B0E", "#FFA8784A", "#FFF6E7C8"),
    "Sunset" to listOf("#FF2B1055", "#FFD53369", "#FFFFD26F"),
    "Ocean" to listOf("#FF03045E", "#FF0096C7", "#FFCAF0F8"),
    "Neon" to listOf("#FF0B0033", "#FFB5179E", "#FF00F5D4"),
)

/** Tone curves, levels and gradient map for one drawing layer; each change is one undo step. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToneSheet(p: DrawingProject, layerId: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val l = p.layers.firstOrNull { it.id == layerId } ?: return onDismiss()
    val t = l.tone ?: Tone()
    var channel by remember { mutableStateOf("curve") }
    fun set(vararg a: Pair<String, Any?>) = ctx.run("drawing_set_layer_tone", "projectId" to p.id, "layerId" to l.id, *a)
    fun pairs(v: List<Float>) = JsonArray(v.chunked(2).map { JsonArray(it.map(::JsonPrimitive)) })
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tone · ${l.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton({ set("reset" to true) }, enabled = l.tone != null) { Text("Reset") }
            }
            Text("Curves", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("curve" to "RGB", "red" to "Red", "green" to "Green", "blue" to "Blue").forEach { (k, label) -> FilterChip(channel == k, { channel = k }, { Text(label) }) }
            }
            val (pts, tint) = when (channel) {
                "red" -> t.red to Color(0xFFE53935); "green" -> t.green to Color(0xFF43A047); "blue" -> t.blue to Color(0xFF1E88E5)
                else -> t.curve to MaterialTheme.colorScheme.onSurface
            }
            CurveEditor(pts, tint, Modifier.fillMaxWidth(0.8f).align(Alignment.CenterHorizontally)) { set(channel to pairs(it)) }
            Text("Tap to add a point, drag to shape, drag a point off the square to remove it.", style = MaterialTheme.typography.bodySmall)
            Text("Levels", style = MaterialTheme.typography.labelLarge)
            val lv = t.levels
            FilterSlider("Input black", lv.inBlack, 0f..0.95f, "${(lv.inBlack * 255).roundToInt()}") { set("inBlack" to minOf(it, lv.inWhite - 0.02f)) }
            FilterSlider("Input white", lv.inWhite, 0.05f..1f, "${(lv.inWhite * 255).roundToInt()}") { set("inWhite" to maxOf(it, lv.inBlack + 0.02f)) }
            FilterSlider("Mid-tones", lv.gamma, 0.2f..5f, "%.2f".format(lv.gamma)) { set("gamma" to it) }
            FilterSlider("Output black", lv.outBlack, 0f..1f, "${(lv.outBlack * 255).roundToInt()}") { set("outBlack" to it) }
            FilterSlider("Output white", lv.outWhite, 0f..1f, "${(lv.outWhite * 255).roundToInt()}") { set("outWhite" to it) }
            Text("Gradient map", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(t.gradient.isEmpty(), { set("gradientMap" to JsonArray(emptyList())) }, { Text("None") })
                GRADIENT_MAPS.forEach { (name, stops) ->
                    FilterChip(t.gradient == stops, { set("gradientMap" to JsonArray(stops.map(::JsonPrimitive))) }, { Text(name) }, leadingIcon = {
                        Box(Modifier.size(width = 28.dp, height = 14.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.horizontalGradient(stops.map { Color(colorToArgb(it)) })))
                    })
                }
            }
            if (t.gradient.isNotEmpty()) FilterSlider("Amount", t.gradientAmount, 0f..1f, "${(t.gradientAmount * 100).roundToInt()}%") { set("gradientAmount" to it) }
        }
    }
}

/** Pen and touch settings for drawing: pressure curve, tilt, palm rejection, touch offset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylusSheet(onDismiss: () -> Unit) {
    val app = LocalContext.current.museApp
    val c by app.stylus.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pen & touch", style = MaterialTheme.typography.titleMedium)
            Text("Pressure curve", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Linear" to emptyList(), "Soft" to StylusConfig.SOFT, "Firm" to StylusConfig.FIRM).forEach { (name, curve) ->
                    FilterChip(c.curve == curve, { app.setStylus(c.copy(curve = curve)) }, { Text(name) })
                }
            }
            CurveEditor(c.curve, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth(0.7f).align(Alignment.CenterHorizontally)) { app.setStylus(c.copy(curve = it)) }
            Text("Left: how hard you press. Up: how strong the line gets.", style = MaterialTheme.typography.bodySmall)
            FilterSlider("Lightest touch", c.minPressure, 0.05f..0.8f, "${(c.minPressure * 100).roundToInt()}%") { app.setStylus(c.copy(minPressure = it)) }
            FilterSlider("Tilt widens", c.tilt, 0f..1f, "${(c.tilt * 100).roundToInt()}%") { app.setStylus(c.copy(tilt = it)) }
            Text("Tilt only works with pens that report it.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Palm rejection", style = MaterialTheme.typography.bodyLarge)
                    Text("After you use a pen, fingers only move and zoom the canvas.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(c.palmRejection, { app.setStylus(c.copy(palmRejection = it)) })
            }
            Text("Finger drawing offset", style = MaterialTheme.typography.labelLarge)
            FilterSlider("Sideways", c.offsetX, -48f..48f, "${c.offsetX.roundToInt()} dp") { app.setStylus(c.copy(offsetX = it)) }
            FilterSlider("Up / down", c.offsetY, -48f..48f, "${c.offsetY.roundToInt()} dp") { app.setStylus(c.copy(offsetY = it)) }
            TextButton({ app.setStylus(StylusConfig()) }) { Text("Reset to defaults") }
        }
    }
}

/** Bumped when palettes or the colour history change, so colour rows redraw. */
internal var paletteVersion by mutableIntStateOf(0)

/**
 * Palettes: "Mine" (My Palette first, always there) and the built-in categories, each palette a 6 × 5 grid of colour
 * slots. In your own palettes the next empty slot adds the current colour and a long press removes one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaletteSheet(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val lib = ctx.museApp.palettes
    val v = paletteVersion
    val palettes = remember(v) { lib.palettes() }
    val shown = remember(v) { lib.active() ?: palettes.first() }
    val history = remember(v) { lib.history() }
    var naming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    fun changed() { paletteVersion++ }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.reader().readText().take(2_000_000) }
            val p = parsePalette(text, "", uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.take(36) ?: "Imported")
            // a palette holds 30 slots: a longer file becomes several palettes, so no colour is lost
            val parts = p.colors.chunked(PALETTE_SLOTS).mapIndexed { i, c -> Palette(UUID.randomUUID().toString(), if (i == 0) p.name else "${p.name} ${i + 1}", c) }
            parts.forEach(lib::save); lib.setActive(parts.first().id); changed()
            ctx.toast(if (parts.size == 1) "Imported ${p.colors.size} colours" else "Imported ${p.colors.size} colours as ${parts.size} palettes")
        } catch (e: Exception) { ctx.toast(e.message ?: "That palette could not be read.") }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(shown.toGpl().toByteArray()) } }
            .onSuccess { ctx.toast("Palette saved") }.onFailure { ctx.toast("Saving failed: ${it.message}") }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Palettes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Box {
                    IconButton({ menu = true }) { Icon(MuseIcons.MoreVert, "Palette options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Import .gpl") }, { menu = false; import.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) })
                        DropdownMenuItem({ Text("Export .gpl") }, { menu = false; export.launch("${shown.name}.gpl") }, enabled = shown.colors.isNotEmpty())
                        if (!shown.builtin) DropdownMenuItem({ Text(if (shown.id == MY_PALETTE) "Clear" else "Delete") }, { menu = false; lib.delete(shown.id); changed() })
                    }
                }
            }
            if (history.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                history.forEach { hex -> Swatch(hex, hex.equals(current, true), Modifier.size(32.dp), "Recent colour ${hex.drop(3)}") { onPick(hex) } }
            }
            // tabs (Mine first), the tab's categories when it has several, then their palettes
            var tab by remember { mutableStateOf(PALETTE_TABS.firstOrNull { t -> t.categories.any { c -> c.palettes.any { it.id == shown.id } } }?.name ?: MINE) }
            val cats = PALETTE_TABS.firstOrNull { it.name == tab }?.categories.orEmpty()
            var cat by remember(tab) { mutableStateOf(cats.firstOrNull { c -> c.palettes.any { it.id == shown.id } }?.id ?: cats.firstOrNull()?.id) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf(MINE) + PALETTE_TABS.map { it.name }).forEach { g -> FilterChip(tab == g, { tab = g }, { Text(g) }) }
            }
            if (cats.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cats.forEach { c -> FilterChip(cat == c.id, { cat = c.id }, { Text(c.name) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer)) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (tab == MINE) palettes else cats.firstOrNull { it.id == cat }?.palettes.orEmpty()).forEach { p ->
                    FilterChip(shown.id == p.id, { lib.setActive(p.id); changed() }, { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
                if (tab == MINE) AssistChip({ naming = true }, { Text("New") }, leadingIcon = { Icon(MuseIcons.Add, null, Modifier.size(18.dp)) })
            }
            SlotGrid(shown.colors, current, editable = !shown.builtin, onPick = onPick,
                onAdd = { c -> lib.save(shown.copy(colors = shown.colors + c.uppercase())); lib.setActive(shown.id); changed() },
                onRemove = { i -> lib.save(shown.copy(colors = shown.colors.filterIndexed { k, _ -> k != i })); changed() })
            if (shown.builtin) AssistChip({
                val p = shown.copy(id = UUID.randomUUID().toString())
                lib.save(p); lib.setActive(p.id); tab = MINE; changed()
            }, { Text("Copy to Mine") }, leadingIcon = { Icon(MuseIcons.ContentCopy, null, Modifier.size(18.dp)) })
        }
    }
    if (naming) TextDialog("Palette name", "My palette", onDismiss = { naming = false }) { name ->
        val p = Palette(UUID.randomUUID().toString(), name.take(40))
        lib.save(p); lib.setActive(p.id); changed(); naming = false
    }
}

private const val MINE = "Mine"

/** One round colour chip. */
@Composable
private fun Swatch(hex: String, selected: Boolean, modifier: Modifier, description: String, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    Box(modifier.clip(CircleShape).background(Color(colorToArgb(hex)))
        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = onLongClick?.let { "Remove" })
        .semantics { contentDescription = description })
}

/**
 * [colors] in a 6-column grid of at least [PALETTE_SLOTS] slots. When [editable], the first empty slot adds the
 * current colour and a long press on a colour removes it.
 */
@Composable
private fun SlotGrid(colors: List<String>, current: String?, editable: Boolean, onPick: (String) -> Unit, onAdd: (String) -> Unit, onRemove: (Int) -> Unit) {
    val slots = maxOf(PALETTE_SLOTS, (colors.size + 5) / 6 * 6)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until slots / 6) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (col in 0 until 6) {
                val i = row * 6 + col
                val cell = Modifier.weight(1f).aspectRatio(1f).widthIn(max = 56.dp)
                val hex = colors.getOrNull(i)
                when {
                    hex != null -> Swatch(hex, hex.equals(current, true), cell, "Colour ${hex.drop(3)}", if (editable) ({ onRemove(i) }) else null) { onPick(hex) }
                    editable && i == colors.size && current != null -> Box(cell.clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable { onAdd(current) }.semantics { contentDescription = "Add current colour" }, contentAlignment = Alignment.Center) {
                        Icon(MuseIcons.Add, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    else -> Box(cell.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                }
            }
        }
    }
}

/**
 * Tells the user when an export of [projectId] finishes. Read from the job list, not the status: when the next job in
 * line starts at once, the status skips straight from one running job to the next and a "done" would be missed.
 */
@Composable
fun ExportToasts(projectId: String, what: String) {
    val ctx = LocalContext.current
    val jobs by ctx.museApp.exporter.jobs.collectAsState()
    val told = remember { jobs.filter { it.finished }.map { it.id }.toMutableSet() } // older ones were told before
    LaunchedEffect(jobs) {
        jobs.filter { !it.finished }.forEach { told.remove(it.id) } // a retried job may finish again
        jobs.filter { it.projectId == projectId && it.finished && told.add(it.id) }.forEach { j ->
            when (j.state) { "done" -> ctx.toast("$what saved to ${j.savedTo}"); "failed" -> ctx.toast("$what export failed: ${j.error}") }
        }
    }
}

/** The export queue and history: progress, cancel, retry, error details, and the saved files (open, share, delete). */
internal fun ExportJob.mime() = when (format) { "mp4" -> "video/mp4"; "jpeg" -> "image/jpeg"; else -> "image/png" }

/** Opens (or shares) a saved export in another app. */
internal fun android.content.Context.openExport(j: ExportJob, share: Boolean) = runCatching {
    val uri = Uri.parse(j.uri)
    val i = if (share) Intent.createChooser(Intent(Intent.ACTION_SEND).setType(j.mime()).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")
        else Intent(Intent.ACTION_VIEW).setDataAndType(uri, j.mime()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.onFailure { toast("No app can open it here.") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportsSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val ex = ctx.museApp.exporter
    val jobs by ex.jobs.collectAsState()
    var details by remember { mutableStateOf<ExportJob?>(null) }
    var deleting by remember { mutableStateOf<ExportJob?>(null) }
    fun open(j: ExportJob, share: Boolean) = ctx.openExport(j, share)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Exports", style = MaterialTheme.typography.titleMedium)
            if (jobs.isEmpty()) Text("Nothing exported yet. Videos you export wait here in line and run one at a time.", style = MaterialTheme.typography.bodyMedium)
            jobs.asReversed().forEach { j ->
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(j.fileName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val state = when (j.state) {
                                "queued" -> "Waiting"; "running" -> "Exporting ${(j.progress * 100).roundToInt()}%"; "done" -> "Saved to ${j.savedTo}"
                                "failed" -> "Failed"; "cancelled" -> "Cancelled"; else -> "Stopped when Muse closed"
                            }
                            Text("$state · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(j.createdAt))}", style = MaterialTheme.typography.bodySmall,
                                color = if (j.state == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (j.state == "running") LinearProgressIndicator({ j.progress }, Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!j.finished) AssistChip({ ex.cancel(j.id) }, { Text("Cancel") })
                        if (j.canRetry) AssistChip({ ex.retry(j.id) }, { Text("Retry") })
                        if (j.error != null) AssistChip({ details = j }, { Text("Details") })
                        if (j.state == "done" && j.uri != null) {
                            // Android 7+ refuses to hand file:// links (saved on Android 8/9) to other apps
                            if (j.uri?.startsWith("file:") != true) {
                                AssistChip({ open(j, false) }, { Text("Open") })
                                AssistChip({ open(j, true) }, { Text("Share") })
                            }
                            AssistChip({ deleting = j }, { Text("Delete file") })
                        }
                        if (j.finished) AssistChip({ ex.remove(j.id, false) }, { Text("Remove from list") })
                    }
                }
            }
        }
    }
    details?.let { j ->
        AlertDialog(onDismissRequest = { details = null }, title = { Text("Why it failed") }, text = { Text(j.error ?: "") },
            confirmButton = { TextButton({ details = null }) { Text("OK") } })
    }
    deleting?.let { j ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${j.fileName}?") }, text = { Text("The saved file is removed from your phone.") },
            confirmButton = { TextButton({ ex.remove(j.id, true); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
    }
}
