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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontFamily
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

/** The editors are dark, like a cutting room: the picture is the brightest thing on screen. */
@Composable
fun StudioScreen(id: String, back: () -> Unit) = app.muse.app.MuseTheme(dark = true) { StudioScreenEditor(id, back) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioScreenEditor(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val project = rememberProject<DesignProject>(id)
    if (project == null) { LaunchedEffect(Unit) { back() }; return }
    val tick = rememberTick()
    val canUndo = remember(tick) { app.muse.canUndo(id) }
    val canRedo = remember(tick) { app.muse.canRedo(id) }

    /** Selected layer ids; a group selects as a whole until one of its members is tapped again. */
    var sel by remember { mutableStateOf(emptySet<String>()) }
    val chosen = project.layers.filter { it.id in sel }
    val selected = chosen.singleOrNull()
    /** One-finger move in progress: the moving layers and how far, in document px. */
    var drag by remember { mutableStateOf<Pair<Set<String>, Offset>?>(null) }
    /** Two-finger edit of the selection in progress: scale factor and added degrees. */
    var pinch by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var editText by remember { mutableStateOf<TextLayer?>(null) }
    var addingText by remember { mutableStateOf(false) }
    var showImages by remember { mutableStateOf(false) }
    var showBackground by remember { mutableStateOf(false) }
    var showCrop by remember { mutableStateOf(false) }
    var showAdjust by remember { mutableStateOf(false) }
    var showFx by remember { mutableStateOf(false) }
    var showMask by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var showFonts by remember { mutableStateOf(false) }
    var showTextStyle by remember { mutableStateOf(false) }
    var showShapes by remember { mutableStateOf(false) }
    var showStyle by remember { mutableStateOf(false) }
    var showCanvas by remember { mutableStateOf(false) }
    /** Drawing your own shape: the finger's path so far (canvas px), or null when not tracing. */
    var trace by remember { mutableStateOf<List<Offset>?>(null) }

    // while dragging, render the layers at their moved (and snapped) place; commit once on release
    val guides = drag?.let { (ids, d) -> project.snapMove(ids, d.x, d.y, maxOf(project.width, project.height) * 0.015f) }
    val display = when {
        drag != null && guides != null -> project.copy(layers = project.layers.map { if (it.id in drag!!.first) it.withCommon(x = it.x + guides.dx, y = it.y + guides.dy) else it })
        pinch != null && chosen.isNotEmpty() -> pinch!!.let { (f, r) -> project.copy(layers = project.layers.map { if (it.id in sel) transformed(chosen, it, f, r) else it }) }
        else -> project
    }
    val currentGuides by rememberUpdatedState(guides)
    val bitmap = remember(display) { app.renderer.bitmap(display, 1600).asImageBitmap() }
    var alignToPage by remember { mutableStateOf(false) }

    fun ids(ls: Collection<String>) = JsonArray(ls.map(::JsonPrimitive))
    fun transform(vararg p: Pair<String, Any?>) { if (sel.isNotEmpty()) ctx.run("studio_transform_layers", "projectId" to id, "layerIds" to ids(sel), *p) }
    fun update(vararg p: Pair<String, Any?>) = selected?.let { ctx.run("studio_update_layer", "projectId" to id, "layerId" to it.id, *p) }

    val bar: @Composable () -> Unit = {
        if (chosen.isEmpty()) EditorBar(listOf(
            BarTool(MuseIcons.TextFields, "Text") { addingText = true },
            BarTool(MuseIcons.Shapes, "Shapes") { showShapes = true },
            BarTool(MuseIcons.Image, "Image") { showImages = true },
            BarTool(MuseIcons.FormatColorFill, "Background") { showBackground = true },
            BarTool(MuseIcons.SelectAll, "Select all", project.layers.size > 1) { sel = project.layers.filter { it.visible }.map { it.id }.toSet() },
            BarTool(MuseIcons.FrameCorners, "Canvas") { showCanvas = true },
        ), key = "root") else {
            val groups = chosen.mapNotNull { it.group }.toSet()
            val oneGroup = groups.size == 1 && chosen.all { it.group != null } && project.layers.count { it.group in groups } == chosen.size
            val units = arrangeUnits(chosen).size
            val toPage = units == 1 || alignToPage
            val index = selected?.let { project.layers.indexOf(it) } ?: -1
            val kind: List<BarTool> = when (selected) {
                is TextLayer -> listOf(
                    BarTool(MuseIcons.Edit, "Edit") { editText = selected },
                    BarTool(MuseIcons.TextAa, "Font") { showFonts = true },
                    BarTool(MuseIcons.Palette, "Color", panel = { ColorRow(selected.color, { update("color" to it) }) }),
                    BarTool(MuseIcons.TextStyle, "Style", children = listOf(
                        BarTool(MuseIcons.Sliders, "More") { showTextStyle = true },
                        BarTool(MuseIcons.TextFields, "Bold", active = selected.bold) { update("bold" to !selected.bold) },
                        BarTool(MuseIcons.TextFields, "Italic", active = selected.italic) { update("italic" to !selected.italic) },
                        BarTool(MuseIcons.TextFields, "Underline", active = selected.underline) { update("underline" to !selected.underline) },
                        BarTool(MuseIcons.TextAa, "Caps", active = selected.caps) { update("caps" to !selected.caps) },
                        BarTool(MuseIcons.Drop, "Shadow", active = selected.shadow) { update("shadow" to !selected.shadow) },
                        BarTool(when (selected.align) { "left" -> MuseIcons.AlignLeft; "right" -> MuseIcons.AlignRight; else -> MuseIcons.AlignCenterH }, "Align") { update("align" to ALIGNS.next(selected.align)) },
                        BarTool(MuseIcons.DistributeV, "${selected.lineSpacing}×") { update("lineSpacing" to SPACINGS.next(selected.lineSpacing)) },
                    )),
                )
                is ShapeLayer -> listOfNotNull(
                    BarTool(MuseIcons.FormatColorFill, "Fill", panel = { ColorRow(selected.fill, { update("fill" to it) }) }),
                    BarTool(MuseIcons.Gradient, "Gradient", active = selected.gradient != null, children = listOfNotNull(
                        BarTool(MuseIcons.Gradient, if (selected.gradient != null) "Off" else "On") { if (selected.gradient != null) update("removeGradient" to true) else update("gradient" to "#FF111111") },
                        selected.gradient?.let { g -> BarTool(MuseIcons.Palette, "Color", panel = { ColorRow(g, { update("gradient" to it) }) }) },
                        if (selected.gradient != null) BarTool(MuseIcons.RotateRight, "${selected.gradientAngle.roundToInt()}°") { update("gradientAngle" to (selected.gradientAngle + 45) % 360) } else null,
                    )),
                    BarTool(MuseIcons.RadioButtonUnchecked, "Outline", active = selected.strokeWidth > 0f, children = listOfNotNull(
                        BarTool(MuseIcons.Sliders, if (selected.strokeWidth == 0f) "Off" else "${selected.strokeWidth.roundToInt()} px") { update("strokeWidth" to OUTLINES.next(OUTLINES.minByOrNull { kotlin.math.abs(it - selected.strokeWidth) }!!)) },
                        if (selected.strokeWidth > 0f) BarTool(MuseIcons.Palette, "Color", panel = { ColorRow(selected.strokeColor, { update("strokeColor" to it) }) }) else null,
                    )),
                    if (selected.shape == "polygon" || selected.shape == "star") BarTool(MuseIcons.Star, "${selected.sides}", panel = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ update("sides" to selected.sides - 1) }, enabled = selected.sides > 3) { Icon(MuseIcons.ZoomOut, "Fewer") }
                            Text(if (selected.shape == "star") "${selected.sides} points" else "${selected.sides} sides", style = MaterialTheme.typography.labelLarge)
                            IconButton({ update("sides" to selected.sides + 1) }, enabled = selected.sides < MAX_SIDES) { Icon(MuseIcons.ZoomIn, "More") }
                        }
                    }) else null,
                    if (selected.shape in listOf("star", "arrow", "cross")) BarTool(MuseIcons.Diamond, if (selected.shape == "star") "Inner" else "Thickness", panel = {
                        FilterSlider("", selected.inner, 0.1f..0.9f, "${(selected.inner * 100).roundToInt()}%") { update("inner" to it) }
                    }) else null,
                )
                is ImageLayer -> listOf(
                    BarTool(MuseIcons.Crop, "Crop", active = selected.crop != null) { showCrop = true },
                    BarTool(MuseIcons.Tune, "Filter", active = selected.adjust != null) { showAdjust = true },
                )
                else -> emptyList()
            }
            EditorBar(kind + listOfNotNull(
                BarTool(MuseIcons.Move, "Arrange", children = listOfNotNull(
                    BarTool(MuseIcons.ZoomIn, "Bigger") { transform("scale" to 1.1f) },
                    BarTool(MuseIcons.ZoomOut, "Smaller") { transform("scale" to 1 / 1.1f) },
                    BarTool(MuseIcons.RotateLeft, "−15°") { transform("rotation" to -15) },
                    BarTool(MuseIcons.RotateRight, "+15°") { transform("rotation" to 15) },
                    if (selected != null) BarTool(MuseIcons.FlipToFront, "Forward", index < project.layers.size - 1) { ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index + 1) } else null,
                    if (selected != null) BarTool(MuseIcons.FlipToBack, "Backward", index > 0) { ctx.run("studio_set_layer_order", "projectId" to id, "layerId" to selected.id, "index" to index - 1) } else null,
                    if (chosen.size > 1 && !oneGroup) BarTool(MuseIcons.Group, "Group") { ctx.run("studio_group_layers", "projectId" to id, "layerIds" to ids(sel)) } else null,
                    if (groups.isNotEmpty()) BarTool(MuseIcons.Ungroup, "Ungroup") { groups.forEach { g -> ctx.run("studio_ungroup", "projectId" to id, "groupId" to g) } } else null,
                )),
                BarTool(MuseIcons.AlignCenterH, "Align", children = ALIGN_EDGES.zip(listOf(MuseIcons.AlignLeft, MuseIcons.AlignCenterH, MuseIcons.AlignRight, MuseIcons.AlignTop, MuseIcons.AlignMiddle, MuseIcons.AlignBottom)).map { (edge, icon) ->
                    BarTool(icon, edge.replaceFirstChar { it.uppercase() }) { ctx.run("studio_align_layers", "projectId" to id, "layerIds" to ids(sel), "edge" to edge, "to" to if (toPage) "canvas" else "selection") }
                } + listOfNotNull(
                    if (units > 1) BarTool(MuseIcons.FrameCorners, "To page", active = alignToPage) { alignToPage = !alignToPage } else null,
                    if (units > 2) BarTool(MuseIcons.DistributeH, "Space across") { ctx.run("studio_distribute_layers", "projectId" to id, "layerIds" to ids(sel), "axis" to "horizontal") } else null,
                    if (units > 2) BarTool(MuseIcons.DistributeV, "Space down") { ctx.run("studio_distribute_layers", "projectId" to id, "layerIds" to ids(sel), "axis" to "vertical") } else null,
                )),
                if (selected != null) BarTool(MuseIcons.Contrast, "Look", children = listOfNotNull(
                    BarTool(MuseIcons.Drop, "Opacity", panel = { FilterSlider("", selected.opacity, 0f..1f, "${(selected.opacity * 100).roundToInt()}%") { update("opacity" to it) } }),
                    BarTool(MuseIcons.Contrast, label(selected.blend), active = selected.blend != "normal", panel = { BlendRow(selected.blend) { update("blend" to it) } }),
                    BarTool(MuseIcons.Star, "Effects", active = selected.effects.isNotEmpty()) { showFx = true },
                    BarTool(MuseIcons.Drop, "Style", active = selected.appearance != null) { showStyle = true },
                    BarTool(MuseIcons.Mask, "Mask", active = selected.mask != null) { showMask = true },
                    if (selected is ImageLayer) BarTool(MuseIcons.Key, "Remove BG", active = selected.key != null) { showKey = true } else null,
                )) else null,
                BarTool(MuseIcons.ContentCopy, "Duplicate") { ctx.run("studio_duplicate_layers", "projectId" to id, "layerIds" to ids(sel))?.let { r -> sel = r.jsonObject["layerIds"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet() } },
                BarTool(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_layers", "projectId" to id, "layerIds" to ids(sel)); sel = emptySet() },
            ), key = sel, onClose = { sel = emptySet() })
        }
    }

    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(MuseIcons.Close, "Exit") }
                Spacer(Modifier.weight(1f))
                IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo", Modifier.size(20.dp)) }
                IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo", Modifier.size(20.dp)) }
                Box(Modifier.padding(start = 4.dp, end = 8.dp)) {
                    Button(onClick = { exportMenu = true }, shape = RoundedCornerShape(12.dp)) { Text("Export") }
                    DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                        listOf("png" to "PNG", "jpeg" to "JPEG", "pdf" to "PDF (print, 300 dpi)").forEach { (f, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                exportMenu = false
                                ctx.runSlow("projects_export", "projectId" to id, "format" to f) { ctx.toast("Saved to ${it.str("savedTo")}") }
                            })
                        }
                    }
                }
            }
        },
        bottomBar = bar,
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
        var box by remember { mutableStateOf(IntSize.Zero) }
        val fit = if (box.width == 0) 1f else min(box.width.toFloat() / project.width, box.height.toFloat() / project.height) * 0.94f
        val origin = Offset((box.width - project.width * fit) / 2, (box.height - project.height * fit) / 2)
        val toDoc by rememberUpdatedState { p: Offset -> (p - origin) / fit }
        val current by rememberUpdatedState(project)
        val currentPinch by rememberUpdatedState(pinch)
        fun withGroup(p: DesignProject, l: DesignLayer) = l.group?.let { g -> p.layers.filter { it.group == g }.map { it.id }.toSet() } ?: setOf(l.id)

        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.background).clipToBounds().onSizeChanged { box = it }
                .then(if (trace == null) Modifier else Modifier.pointerInput("trace") {
                    // drawing your own shape: the finger's path becomes a smooth closed shape
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        trace = listOf(toDoc(down.position))
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            trace = trace.orEmpty() + toDoc(c.position); c.consume()
                        }
                        val pts = trace.orEmpty()
                        if (pts.size >= 3) ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to "path", "points" to JsonArray(pts.map { JsonArray(listOf(JsonPrimitive(it.x), JsonPrimitive(it.y))) }))
                            ?.let { sel = setOf(it.str("layerId")) }
                        trace = null
                    }
                })
                .pointerInput(id) {
                    detectTapGestures(
                        onTap = { pt ->
                            val hit = hitTest(current, toDoc(pt))
                            // a second tap on a selected group selects just the tapped member
                            sel = when { hit == null -> emptySet(); hit.group != null && sel == withGroup(current, hit) -> setOf(hit.id); else -> withGroup(current, hit) }
                        },
                        onLongPress = { pt -> hitTest(current, toDoc(pt))?.let { hit -> val g = withGroup(current, hit); sel = if (hit.id in sel) sel - g else sel + g } },
                    )
                }
                .pointerInput(id) {
                    // one finger drags the selection (or the layer under it), with smart guides; two fingers scale and turn the selection
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        var pinching = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > 1 && sel.isNotEmpty()) {
                                if (!pinching) { pinching = true; drag = null; pinch = 1f to 0f }
                                pinch = pinch?.let { (f, r) -> f * ev.calculateZoom() to r + ev.calculateRotation() }
                                ev.changes.forEach { it.consume() }
                            } else if (!pinching) {
                                val c = pressed[0]
                                if (!dragging && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    dragging = true
                                    val hit = hitTest(current, toDoc(down.position))
                                    if (hit != null && hit.id !in sel) sel = withGroup(current, hit)
                                    drag = sel.takeIf { it.isNotEmpty() }?.let { it to Offset.Zero }
                                }
                                if (dragging) { drag = drag?.let { (ls, d) -> ls to d + (c.position - c.previousPosition) / fit }; c.consume() }
                            }
                        }
                        val g = currentGuides
                        drag?.let { (ls, _) -> if (g != null && (g.dx != 0f || g.dy != 0f)) ctx.run("studio_transform_layers", "projectId" to id, "layerIds" to ids(ls), "dx" to g.dx, "dy" to g.dy) }
                        currentPinch?.let { (f, r) -> if (f != 1f || r != 0f) transform("scale" to f.coerceIn(0.05f, 20f), "rotation" to r.coerceIn(-360f, 360f)) }
                        drag = null
                        pinch = null
                    }
                }
        ) {
                withTransform({ translate(origin.x, origin.y); scale(fit, fit, pivot = Offset.Zero) }) {
                drawImage(bitmap, dstSize = IntSize(project.width, project.height), filterQuality = FilterQuality.Medium)
                val blue = Color(0xFF2B7CFF)
                val shown = display.layers.filter { it.id in sel }
                shown.forEach { l ->
                    rotate(l.rotation, Offset(l.x + l.width / 2, l.y + l.height / 2)) {
                        drawRect(blue, Offset(l.x, l.y), Size(l.width, l.height), style = Stroke(width = (if (shown.size > 1) 2f else 3f) / fit))
                    }
                }
                if (shown.size > 1) union(shown.map { it.box() }).let { b ->
                    drawRect(blue, Offset(b[0], b[1]), Size(b[2] - b[0], b[3] - b[1]), style = Stroke(width = 2f / fit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f / fit, 8f / fit))))
                }
                layoutGuides(project.guides, project.width.toFloat(), project.height.toFloat(), fit)
                trace?.takeIf { it.size > 1 }?.let { t -> t.zipWithNext { a, b -> drawLine(blue, a, b, 3f / fit) } }
                guides?.let { s ->
                    val guide = Color(0xFFFF3EA5)
                    s.xs.forEach { x -> drawLine(guide, Offset(x, 0f), Offset(x, project.height.toFloat()), strokeWidth = 2f / fit) }
                    s.ys.forEach { y -> drawLine(guide, Offset(0f, y), Offset(project.width.toFloat(), y), strokeWidth = 2f / fit) }
                }
            }
        }
        }
    }

    if (addingText) TextDialog("Add text", "Your title", singleLine = false, onDismiss = { addingText = false }) {
        ctx.run("studio_add_text_layer", "projectId" to id, "text" to it, "fontSize" to (project.width / 12f).roundToInt(), "align" to "center")?.let { r -> sel = setOf(r.str("layerId")) }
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
    if (showShapes) ShapePickerSheet(onDismiss = { showShapes = false }, onDraw = { showShapes = false; sel = emptySet(); trace = emptyList(); ctx.toast("Draw the outline with one finger") }) { k, sides ->
        showShapes = false
        ctx.run("studio_add_shape_layer", "projectId" to id, "shape" to k, "sides" to sides, *(if (k == "star" && sides > 5) arrayOf<Pair<String, Any?>>("inner" to 0.7f) else emptyArray()))?.let { sel = setOf(it.str("layerId")) }
    }
    if (showStyle && selected != null && selected !is VideoLayer) AppearanceSheet(id, selected) { showStyle = false }
    if (showCanvas) CanvasSheet(project) { showCanvas = false }
    if (showMask && selected != null) MaskSheet(id, "layerId" to selected.id, selected.mask, mattesFor(project.layers, selected)) { showMask = false }
    if (showKey && selected != null) KeySheet(id, "layerId" to selected.id, selected.key) { showKey = false }
    if (showFx && selected != null) EffectsSheet(selected.effects, { showFx = false }, LAYER_FX) { ctx.run("studio_set_effects", "projectId" to id, "layerId" to selected.id, "effects" to fxJson(it)) }
    if (showAdjust && selected is ImageLayer) AdjustSheet(selected.adjust, onDismiss = { showAdjust = false }) { update(*it) }
    if (showCrop && selected is ImageLayer) CropSheet(selected.crop, selected.id, onDismiss = { showCrop = false }) { c -> update("crop" to JsonArray(c.map(::JsonPrimitive))) }
    if (showFonts && selected is TextLayer) FontSheet(selected, onDismiss = { showFonts = false }) { asset, font ->
        if (asset != null) update("fontAsset" to asset) else update("font" to font, "removeFontAsset" to true)
    }
    if (showTextStyle && selected is TextLayer) TextStyleSheet(selected, onDismiss = { showTextStyle = false }) { update(*it) }
    if (showImages) AssetPickerSheet(onDismiss = { showImages = false }) { assetId ->
        ctx.run("studio_add_image_layer", "projectId" to id, "assetId" to assetId)?.let { sel = setOf(it.str("layerId")) }
        showImages = false
    }
}

private val ALIGNS = listOf("start", "center", "end")
private val SPACINGS = listOf(1f, 1.3f, 1.6f, 0.8f)
private fun <T> List<T>.next(v: T) = this[(indexOf(v) + 1) % size]
private val OUTLINES = listOf(0f, 4f, 8f, 16f)

/** [l], one of [chosen], scaled by [f] and turned by [degrees] around the centre of the whole selection. */
private fun transformed(chosen: List<DesignLayer>, l: DesignLayer, f: Float, degrees: Float): DesignLayer {
    val b = union(chosen.map { it.box() })
    return l.transformedAbout(0f, 0f, f, degrees, (b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
}

/** Built-in fonts, then imported ones, each shown in its own face; [onPick] gets (font asset id, built-in font). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FontSheet(t: TextLayer, onDismiss: () -> Unit, onPick: (String?, String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val tick = rememberTick()
    val fonts = remember(tick) { app.muse.assets.list().filter { it.type == "font" }.reversed() }
    val (importing, import) = rememberImporter { a -> if (a.type == "font") onPick(a.id, t.font) else ctx.toast("That is not a font. Pick a .ttf or .otf file.") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Fonts", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !importing, onClick = { import(AssetKind.FONT) }) { Icon(MuseIcons.Upload, null); Spacer(Modifier.width(8.dp)); Text("Import font (.ttf, .otf)") }
                if (importing) CircularProgressIndicator(Modifier.size(24.dp))
            }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(fonts, key = { it.id }) { a -> FontRow(a.name, app.renderer.typeface(a.id, "sans"), t.fontAsset == a.id) { onPick(a.id, t.font) } }
                items(FONTS) { f -> FontRow(fontName(f), app.renderer.typeface(null, f), t.fontAsset == null && t.font == f) { onPick(null, f) } }
            }
            if (fonts.isEmpty()) Text("Imported fonts stay with your projects and backups.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FontRow(name: String, face: android.graphics.Typeface, chosen: Boolean, onClick: () -> Unit) {
    val family = remember(face) { FontFamily(androidx.compose.ui.text.font.Typeface(face)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
        .then(if (chosen) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontFamily = family, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("Aa Bb 123", fontFamily = family, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Presets, letter spacing, outline, curve, gradient and the box behind the text (and, in [video], how it appears); [onApply] gets the tool arguments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextStyleSheet(t: TextLayer, onDismiss: () -> Unit, video: Boolean = false, onApply: (Array<Pair<String, Any?>>) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Text style", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TEXT_STYLES.forEach { (name, args) ->
                    // outline widths are for 64 px text: scale them to this layer
                    AssistChip({ onApply(args.map { (k, v) -> k to if (k == "outlineWidth") (v as Float) * t.fontSize / 64f else v }.toTypedArray()) }, { Text(name) })
                }
            }
            FilterSlider("Curve", t.arc, -360f..360f, "${t.arc.roundToInt()}°") { onApply(arrayOf("arc" to if (kotlin.math.abs(it) < 5f) 0f else it)) }
            FilterSlider("Letter spacing", t.letterSpacing, -0.2f..1f, "%.2f".format(t.letterSpacing)) { onApply(arrayOf("letterSpacing" to it)) }
            Text("Outline", style = MaterialTheme.typography.titleSmall)
            FilterSlider("Width", t.outlineWidth, 0f..maxOf(4f, t.fontSize * 0.2f), "${t.outlineWidth.roundToInt()} px") { onApply(arrayOf("outlineWidth" to it)) }
            ColorRow(t.outlineColor, { onApply(arrayOf("outlineColor" to it, "outlineWidth" to if (t.outlineWidth > 0) t.outlineWidth else maxOf(1f, t.fontSize * 0.05f))) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Background", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(t.background != null, { on -> onApply(if (on) arrayOf("background" to "#FF000000") else arrayOf("removeBackground" to true)) })
            }
            if (t.background != null) {
                ColorRow(t.background, { onApply(arrayOf("background" to it)) })
                FilterSlider("Corners", t.backgroundRadius, 0f..t.fontSize, "${t.backgroundRadius.roundToInt()} px") { onApply(arrayOf("backgroundRadius" to it)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Gradient", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(t.gradient != null, { on -> onApply(if (on) arrayOf("textGradient" to "#FFFF5F6D") else arrayOf("removeTextGradient" to true)) })
            }
            if (t.gradient != null) {
                ColorRow(t.gradient, { onApply(arrayOf("textGradient" to it)) })
                FilterSlider("Direction", t.gradientAngle, 0f..360f, "${t.gradientAngle.roundToInt()}°") { onApply(arrayOf("textGradientAngle" to it)) }
            }
            if (video) {
                Text("Appear", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("none" to "At once", "typewriter" to "Typewriter", "words" to "Word by word").forEach { (k, n) -> FilterChip(t.reveal == k, { onApply(arrayOf("reveal" to k)) }, { Text(n) }) }
                }
                if (t.reveal != "none") FilterSlider("Takes", t.revealMs / 1000f, 0.2f..5f, "%.1f s".format(t.revealMs / 1000f)) { onApply(arrayOf("revealMs" to (it * 1000).roundToInt())) }
            }
        }
    }
}

/** Smart-guide snapping of one layer dragged by [d] (as in Studio); see [snapMove]. */
internal fun snap(p: DesignProject, l: DesignLayer, d: Offset): Guides = p.snapMove(setOf(l.id), d.x, d.y, maxOf(p.width, p.height) * 0.015f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CropSheet(crop: List<Float>?, key: String, onDismiss: () -> Unit, onApply: (List<Float>) -> Unit) {
    val c = remember(key) { (crop ?: listOf(0f, 0f, 0f, 0f)).toMutableStateList() }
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

/** A colour look (LUT-style grade) with its strength, then brightness, contrast and saturation; [onApply] gets the tool arguments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdjustSheet(adjust: Adjust?, onDismiss: () -> Unit, onApply: (Array<Pair<String, Any?>>) -> Unit) {
    val a = adjust ?: Adjust()
    val v = remember { mutableStateListOf(a.brightness, a.contrast, a.saturation) }
    var look by remember { mutableStateOf(a.look) }
    var amount by remember { mutableFloatStateOf(a.lookAmount) }
    val keys = listOf("brightness", "contrast", "saturation")
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Adjust", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(look == null, { look = null }, { Text("No look") })
                LOOKS.forEach { k -> FilterChip(look == k, { look = k }, { Text(k.replace('_', ' ').replaceFirstChar(Char::uppercase)) }) }
            }
            if (look != null) LabeledSlider("Strength ${(amount * 100).roundToInt()}%", amount, 0f..1f) { amount = it }
            listOf("Brightness", "Contrast", "Saturation").forEachIndexed { i, label ->
                LabeledSlider("$label ${(v[i] * 100).roundToInt()}", v[i], -1f..1f) { v[i] = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onApply((keys.map { it to 0f } + ("look" to "none")).toTypedArray()); onDismiss() }) { Text("Reset") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onApply((keys.zip(v.toList()) + ("look" to (look ?: "none")) + ("lookAmount" to amount)).toTypedArray()); onDismiss() }) { Text("Apply") }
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

/** [l] scaled by [f] around its centre and turned by [degrees]; text also scales its font. */
internal fun pinched(l: DesignLayer, f: Float, degrees: Float) = l.transformedAbout(0f, 0f, f, degrees, l.x + l.width / 2, l.y + l.height / 2)

/** Which files an [AssetPickerSheet] offers: images, images and videos (clips), or audio. */
enum class AssetKind(val types: Set<String>, val title: String) {
    IMAGE(setOf("image"), "Images"), CLIP(setOf("image", "video"), "Videos and images"), VIDEO(setOf("video"), "Videos"), AUDIO(setOf("audio"), "Audio"), FONT(setOf("font"), "Fonts")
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
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), onUri)
    return importing to { kind ->
        when (kind) {
            AssetKind.IMAGE -> visual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            AssetKind.CLIP -> visual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            AssetKind.VIDEO -> visual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            AssetKind.AUDIO -> audio.launch("audio/*")
            // font MIME types vary by app, so any file is offered and importAsset checks it is a font
            AssetKind.FONT -> document.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream"))
        }
    }
}

/** One asset as a square preview with its name below. */
@Composable
fun AssetTile(a: Asset, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val app = LocalContext.current.museApp
    Column(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        val bmp = remember(a.id) { if (a.type == "audio" || a.type == "font") null else app.renderer.frame(a.id, 0)?.asImageBitmap() }
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (bmp != null) Image(bmp, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (a.type == "font") Text("Aa", fontFamily = remember(a.id) { FontFamily(androidx.compose.ui.text.font.Typeface(app.renderer.typeface(a.id, "sans"))) }, style = MaterialTheme.typography.headlineMedium)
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
    val all = remember(tick, kind) { app.muse.assets.list().filter { it.type in kind.types } }
    // pictures: the user's own, or the app's stickers, comic marks and backgrounds
    val packs = if (kind == AssetKind.IMAGE) PICKER_PACKS.filter { (_, p) -> p == null || all.any { it.pack == p } } else emptyList()
    var pack by remember(kind) { mutableStateOf(if (all.any { it.pack == null }) null else packs.getOrNull(1)?.second) }
    val assets = all.filter { it.pack == pack }.let { if (pack == null) it.reversed() else it }
    val (importing, import) = rememberImporter { a -> if (a.type in kind.types) onPick(a.id) else ctx.toast("That is ${a.type}; pick ${kind.title.lowercase()}.") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Asset Library · ${kind.title}", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !importing, onClick = { import(kind) }) { Text("Import from phone") }
                if (importing) CircularProgressIndicator(Modifier.size(24.dp))
            }
            if (packs.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                packs.forEach { (label, p) -> FilterChip(pack == p, { pack = p }, { Text(label) }) }
            }
            if (assets.isEmpty()) Text(
                if (kind == AssetKind.AUDIO) "No audio yet. Import a song or voice recording." else "Nothing here yet. Import from your phone, or send artwork from Drawing (⋮ → Send artwork to Asset Library).",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(88.dp), Modifier.heightIn(max = 360.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(assets.size, key = { assets[it].id }) { i -> AssetTile(assets[i]) { onPick(assets[i].id) } }
            }
        }
    }
}

private val PICKER_PACKS = listOf("Mine" to null, "Stickers" to "stickers", "Comic" to "comic", "Backgrounds" to "backgrounds", "Doodles" to "doodles")

/** 83500 → "1:23.5" */
fun formatMs(ms: Long) = "%d:%02d.%d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)
