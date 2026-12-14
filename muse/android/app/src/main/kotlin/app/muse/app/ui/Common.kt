package app.muse.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.muse.app.museApp
import app.muse.core.Project
import app.muse.core.USER
import app.muse.core.colorToArgb
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** A 48dp arrow instead of a "← Back" text button, so titles keep their room at large font sizes. */
@Composable
fun BackButton(back: () -> Unit) = IconButton(onClick = back, modifier = Modifier.semantics { contentDescription = "Back" }) {
    Icon(MuseIcons.ArrowBack, null)
}

fun jsonArgs(vararg p: Pair<String, Any?>) = buildJsonObject {
    p.forEach { (k, v) ->
        when (v) {
            null -> {}
            is String -> put(k, v)
            is Number -> put(k, v)
            is Boolean -> put(k, v)
            is JsonElement -> put(k, v)
            else -> error("unsupported argument $k")
        }
    }
}

/** Every blend mode as a chip, the current one picked. */
@Composable
fun BlendRow(current: String, pick: (String) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    app.muse.core.BLENDS.forEach { b -> Pill(b == current, label(b)) { if (b != current) pick(b) } }
}

/** [run] off the main thread, for tools that can take seconds (a big export): [done] gets the result on the main thread. */
fun Context.runSlow(tool: String, vararg args: Pair<String, Any?>, done: (JsonElement) -> Unit) {
    val a = jsonArgs(*args)
    val app = museApp
    app.scope.launch {
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.muse.call(tool, a, USER) }
        if (r["ok"]?.jsonPrimitive?.boolean == true) done(r["result"]!!) else Toast.makeText(app, r["error"]?.jsonPrimitive?.content ?: "Failed", Toast.LENGTH_LONG).show()
    }
}

/** Queued changes and canvas pictures not finished yet; tests wait for 0. */
internal val backgroundWork = java.util.concurrent.atomic.AtomicInteger()

/** One thread for the user's canvas changes, so they land in the order they were made. */
private val userQueue = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "muse-user-queue").apply { isDaemon = true } }
private val mainThread = android.os.Handler(android.os.Looper.getMainLooper())

/**
 * Runs a Muse tool as the user off the main thread, after the ones queued before it: a stroke waits its turn behind the
 * AI instead of freezing the screen. Shows the error; [done] gets the result on the main thread (null when it failed).
 */
fun Context.runQueued(tool: String, vararg args: Pair<String, Any?>, done: (JsonElement?) -> Unit = {}) {
    val a = jsonArgs(*args)
    val app = museApp
    backgroundWork.incrementAndGet()
    userQueue.execute {
        val r = try { app.muse.call(tool, a, USER, patient = true) } catch (e: Throwable) { buildJsonObject { put("ok", false); put("error", e.message ?: "Failed") } }
        mainThread.post {
            try {
                if (r["ok"]?.jsonPrimitive?.boolean == true) done(r["result"]) else {
                    Toast.makeText(app, r["error"]?.jsonPrimitive?.content ?: "Failed", Toast.LENGTH_LONG).show(); done(null)
                }
            } finally { backgroundWork.decrementAndGet() }
        }
    }
}

/** Runs a Muse tool as the user. Shows the error and returns null when it fails. */
fun Context.run(tool: String, vararg args: Pair<String, Any?>): JsonElement? {
    val r = museApp.muse.call(tool, jsonArgs(*args), USER)
    if (r["ok"]?.jsonPrimitive?.boolean == true) return r["result"]
    Toast.makeText(this, r["error"]?.jsonPrimitive?.content ?: "Failed", Toast.LENGTH_LONG).show()
    return null
}

/** Runs a Muse tool as the user without showing an error: whether it worked (for batches that report a count). */
fun Context.runQuiet(tool: String, vararg args: Pair<String, Any?>): Boolean = museApp.muse.call(tool, jsonArgs(*args), USER)["ok"]?.jsonPrimitive?.boolean == true

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun JsonElement.str(k: String) = jsonObject[k]!!.jsonPrimitive.content

/** Re-reads a project whenever anything changes (user or agent). */
@Composable
inline fun <reified T : Project> rememberProject(id: String): T? {
    val app = LocalContext.current.museApp
    val tick by app.changes.collectAsState()
    return remember(tick, id) { app.muse.project(id) as? T }
}

/** Keys the caller can use to recompute derived state (undo availability, lists) after any change. */
@Composable
fun rememberTick(): Long = LocalContext.current.museApp.changes.collectAsState().value

val PALETTE = listOf(
    "#FF111111" to "Black", "#FFFFFFFF" to "White", "#FF9E9E9E" to "Grey", "#FFE53935" to "Red", "#FFFB8C00" to "Orange",
    "#FFFDD835" to "Yellow", "#FF43A047" to "Green", "#FF00ACC1" to "Cyan", "#FF1E88E5" to "Blue", "#FF8E24AA" to "Purple",
    "#FFF06292" to "Pink", "#FF6D4C41" to "Brown",
)

@Composable
fun ColorRow(selected: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val lib = LocalContext.current.museApp.palettes
    val v = paletteVersion
    // the active palette's swatches, else the basic colours; every pick goes into the colour history
    val swatches = remember(v) { lib.active()?.colors?.takeIf { it.isNotEmpty() }?.map { it to "Colour ${it.drop(3)}" } ?: PALETTE }
    val recent = remember(v) { lib.history().take(6).filter { h -> swatches.none { it.first.equals(h, ignoreCase = true) } } }
    val pick = { c: String -> lib.used(c); paletteVersion++; onPick(c) }
    var managing by remember { mutableStateOf(false) }
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
        item { CustomColor(selected, pick) } // first, so it is never scrolled out of sight
        item {
            Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { managing = true }
                .semantics { contentDescription = "Palettes" }, contentAlignment = Alignment.Center) { Icon(MuseIcons.Palette, null, Modifier.size(20.dp)) }
        }
        items(recent) { hex ->
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(colorToArgb(hex))).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { pick(hex) }.semantics { contentDescription = "Recent colour ${hex.drop(3)}" })
        }
        items(swatches) { (hex, name) ->
            val isSel = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(colorToArgb(hex)))
                    .border(if (isSel) 3.dp else 1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { pick(hex) }
                    .semantics { contentDescription = name; this.selected = isSel }
            )
        }
    }
    if (managing) PaletteSheet(selected, { pick(it) }, onDismiss = { managing = false })
}

/** The first swatch in a [ColorRow]: shows a picked custom color and opens the HSV picker. */
@Composable
private fun CustomColor(selected: String?, onPick: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val custom = selected?.takeIf { s -> PALETTE.none { it.first.equals(s, ignoreCase = true) } }
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(custom?.let { Color(colorToArgb(it)) } ?: MaterialTheme.colorScheme.surfaceVariant)
            .border(if (custom != null) 3.dp else 1.dp, if (custom != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable { picking = true }
            .semantics { contentDescription = "Custom color" },
        contentAlignment = Alignment.Center,
    ) { if (custom == null) Text("+", style = MaterialTheme.typography.titleMedium) }
    if (picking) ColorPickerSheet(selected, onDismiss = { picking = false }, onPick = onPick)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerSheet(initial: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(colorToArgb(initial ?: "#FF000000"), it) }.toList().toMutableStateList() }
    val hex = "#%08X".format(android.graphics.Color.HSVToColor(hsv.toFloatArray()))
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color(colorToArgb(hex))).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                Text(hex.drop(3), style = MaterialTheme.typography.titleMedium) // RRGGBB; alpha is always opaque here
            }
            LabeledSlider("Hue ${hsv[0].roundToInt()}°", hsv[0], 0f..360f) { hsv[0] = it }
            LabeledSlider("Saturation ${(hsv[1] * 100).roundToInt()}%", hsv[1], 0f..1f) { hsv[1] = it }
            LabeledSlider("Brightness ${(hsv[2] * 100).roundToInt()}%", hsv[2], 0f..1f) { hsv[2] = it }
            Row { Spacer(Modifier.weight(1f)); Button(onClick = { onPick(hex); onDismiss() }) { Text("Use color") } }
        }
    }
}

/** Tablet or unfolded phone: tools go beside the canvas instead of under it. */
@Composable
fun isWide() = LocalConfiguration.current.screenWidthDp >= 840

@Composable
fun BottomTools(spacing: Dp, tools: @Composable ColumnScope.() -> Unit) = Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp) {
    Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(spacing), content = tools)
}

@Composable
fun SidePanel(spacing: Dp, tools: @Composable ColumnScope.() -> Unit) = Surface(Modifier.width(360.dp).fillMaxHeight(), tonalElevation = 3.dp) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(spacing), content = tools)
}

/** Where thumbnails render; tests swap in Unconfined so screenshots do not race the render. */
internal var thumbDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default
private val THUMBS = android.util.LruCache<String, Pair<Project, androidx.compose.ui.graphics.ImageBitmap>>(120)

/** A small preview of [p] (or of one of its layers) for lists. */
@Composable
fun Thumb(p: Project, layerId: String? = null, size: Dp = 56.dp) {
    val r = LocalContext.current.museApp.renderer
    val key = p.id + "/" + layerId
    // rendered off the main thread (a layer with fills or a video's frame can take a while); the last one shows meanwhile
    val img by produceState(THUMBS[key]?.second, p, layerId) {
        THUMBS[key]?.takeIf { it.first === p }?.let { value = it.second; return@produceState } // projects are immutable: same instance, same picture
        value = kotlinx.coroutines.withContext(thumbDispatcher) { runCatching { r.bitmap(p, 160, layerId).asImageBitmap() }.getOrNull() }?.also { THUMBS.put(key, p to it) }
    }
    val box = Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
    img?.let { androidx.compose.foundation.Image(it, null, box) } ?: Box(box)
}

/** An icon with a short label under it, for editing toolbars. */
@Composable
fun ToolItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Column(
        Modifier.widthIn(min = 64.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * One button of an editor's bottom bar. A tool either acts ([onClick]), opens its [children] in the bar (a group, with a
 * back arrow), or shows a small control strip above the bar ([panel], tap again to hide it).
 */
class BarTool(
    val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val enabled: Boolean = true, val active: Boolean = false,
    val children: List<BarTool>? = null, val panel: (@Composable ColumnScope.() -> Unit)? = null,
    val swatch: androidx.compose.ui.graphics.Color? = null, val description: String = label, val onClick: () -> Unit = {},
)

/**
 * The editors' single bottom bar: only the top-level tools show; groups open in place and controls appear only while used,
 * so the canvas keeps the screen. [key] resets it (a new selection starts at the top); [open] starts inside that group.
 */
@Composable
fun EditorBar(tools: List<BarTool>, key: Any?, onClose: (() -> Unit)? = null, open: String? = null, pinned: List<BarTool> = emptyList()) {
    var path by remember(key) { mutableStateOf(listOfNotNull(open)) } // labels of the opened groups
    var shown by remember(key) { mutableStateOf<String?>(null) } // label of the tool whose panel is up
    var level = tools
    path.forEach { l -> level = level.firstOrNull { it.label == l }?.children ?: level }
    val panel = (level + pinned).firstOrNull { it.label == shown }?.panel
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow).navigationBarsPadding()) {
        if (panel != null) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = panel)
        Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
            val back = if (path.isNotEmpty()) ({ path = path.dropLast(1); shown = null }) else onClose
            if (back != null) {
                IconButton(back, Modifier.padding(start = 4.dp)) { Icon(if (path.isNotEmpty()) MuseIcons.ChevronLeft else MuseIcons.Close, if (path.isNotEmpty()) "Back" else "Close") }
                Box(Modifier.width(1.dp).height(32.dp).background(colors.outlineVariant))
            }
            @Composable fun button(t: BarTool) {
                    val on = t.active || shown == t.label
                    val tint = when { !t.enabled -> colors.onSurface.copy(alpha = 0.38f); on -> colors.primary; else -> colors.onSurface }
                    Column(
                        Modifier.widthIn(min = 60.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .clickable(enabled = t.enabled) {
                                when {
                                    t.children != null -> { path = path + t.label; shown = null }
                                    // a tool with options is also a mode (fill, wand): picking it shows them, tapping again hides them
                                    t.panel != null -> { shown = if (shown == t.label) null else t.label; t.onClick() }
                                    else -> t.onClick()
                                }
                            }.semantics(mergeDescendants = true) { contentDescription = t.description; selected = on }.padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            if (t.swatch != null) Box(Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(t.swatch)
                                .border(2.dp, if (on) colors.primary else colors.outline, androidx.compose.foundation.shape.CircleShape))
                            else Icon(t.icon, null, Modifier.size(24.dp), tint = tint)
                            // a dot marks a group, so it reads as "more inside"
                            if (t.children != null) Box(Modifier.align(Alignment.BottomEnd).offset(4.dp, 2.dp).size(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint))
                        }
                        Text(t.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    }
            }
            Row(Modifier.weight(1f).then(Modifier.horizontalScroll(rememberScrollState())).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                level.forEach { button(it) }
            }
            // always in reach, whatever group is open (colour and layers while drawing)
            if (pinned.isNotEmpty()) {
                Box(Modifier.width(1.dp).height(32.dp).background(colors.outlineVariant))
                pinned.forEach { button(it) }
            }
        }
    }
}
