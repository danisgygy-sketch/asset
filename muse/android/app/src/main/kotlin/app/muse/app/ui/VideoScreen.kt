package app.muse.app.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.view.SurfaceView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import app.muse.app.composition
import app.muse.app.museApp
import app.muse.core.*
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class Track { CLIP, OVERLAY, AUDIO, MARKER }
private val DP_PER_SECOND = 64.dp

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoScreen(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.museApp
    val project = rememberProject<VideoProject>(id)
    if (project == null) { LaunchedEffect(Unit) { back() }; return }
    val tick = rememberTick()
    val canUndo = remember(tick) { app.muse.canUndo(id) }
    val canRedo = remember(tick) { app.muse.canRedo(id) }
    val export by app.exporter.status.collectAsState()

    var playhead by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Pair<Track, String>?>(null) }
    var picker by remember { mutableStateOf<AssetKind?>(null) }
    var addingText by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf<TextLayer?>(null) }
    var exportMenu by remember { mutableStateOf(false) }
    var showExports by remember { mutableStateOf(false) }
    if (showExports) ExportsSheet { showExports = false }
    var showCanvas by remember { mutableStateOf(false) }
    // magnetic timeline: drags snap to edit points, and deleting or trimming a clip ripples what follows
    var magnet by remember { mutableStateOf(true) }
    val duration = project.durationMs
    if (playhead > duration) playhead = duration

    // paused: stills rendered off the main thread (fast scrubbing); playing: the export composition, with sound
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(project, playhead) {
        if (!playing) frame = withContext(Dispatchers.IO) { app.renderer.bitmap(project, 720, timeMs = playhead).asImageBitmap() }
    }
    var player by remember { mutableStateOf<CompositionPlayer?>(null) } // created on first play: it needs a GPU
    DisposableEffect(Unit) { onDispose { player?.release() } }
    LaunchedEffect(project) { playing = false } // an edit stops playback so it never shows stale content
    LaunchedEffect(playing) {
        if (!playing) { player?.pause(); return@LaunchedEffect }
        val pl = player ?: CompositionPlayer.Builder(ctx).build().also { player = it }
        runCatching {
            pl.setComposition(composition(project, app.muse.assets, app.renderer))
            pl.prepare(); pl.seekTo(playhead); pl.play()
        }.onFailure { ctx.toast("Playback failed: ${it.message}"); playing = false; return@LaunchedEffect }
        while (playing) {
            delay(50)
            playhead = pl.currentPosition.coerceIn(0, duration)
            if (pl.playbackState == Player.STATE_ENDED || playhead >= duration) playing = false
            pl.playerError?.let { ctx.toast("Playback failed: ${it.message}"); playing = false }
        }
    }
    LaunchedEffect(export.state) {
        if (export.projectId == id && export.state == "done") ctx.toast("Saved to ${export.savedTo}")
        if (export.projectId == id && export.state == "failed") ctx.toast("Export failed: ${export.error}")
    }

    val wide = isWide()
    val tools: @Composable ColumnScope.() -> Unit = {
                    val sel = selected
                    val clip = sel?.takeIf { it.first == Track.CLIP }?.let { s -> project.clips.firstOrNull { it.id == s.second } }
                    val layer = sel?.takeIf { it.first == Track.OVERLAY }?.let { s -> project.layers.firstOrNull { it.id == s.second } }
                    val audio = sel?.takeIf { it.first == Track.AUDIO }?.let { s -> project.audio.firstOrNull { it.id == s.second } }
                    val marker = sel?.takeIf { it.first == Track.MARKER }?.let { s -> project.markers.firstOrNull { it.id == s.second } }
                    when {
                        marker != null -> MarkerPanel(project, marker, playhead, onJump = { playing = false; playhead = it }) { selected = null }
                        clip != null -> ClipPanel(project, clip, playhead, magnet) { selected = null }
                        layer != null -> OverlayPanel(project, layer, playhead, onEditText = { editText = it }) { selected = null }
                        audio != null -> AudioPanel(project, audio, playhead, magnet) { selected = null }
                        else -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                ToolItem(MuseIcons.Movie, "Clip") { picker = AssetKind.CLIP }
                                ToolItem(MuseIcons.TextFields, "Text", duration > 0) { addingText = true }
                                ToolItem(MuseIcons.PictureInPicture, "Overlay", duration > 0 && project.layers.count { it is VideoLayer } < Limits.MAX_VIDEO_TRACKS) { picker = AssetKind.VIDEO }
                                ToolItem(MuseIcons.EmojiEmotions, "Sticker", duration > 0) { picker = AssetKind.IMAGE }
                                ToolItem(MuseIcons.MusicNote, "Audio", duration > 0) { picker = AssetKind.AUDIO }
                            }
                            Text("Swipe the timeline to move through the video. Tap a bar to edit it.",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(back) },
                actions = {
                    IconButton({ showCanvas = true }) { Icon(MuseIcons.FrameCorners, "Canvas size and guides") }
                    Box(Modifier.padding(end = 8.dp)) {
                        Button(onClick = { exportMenu = true }) { Text("Export") }
                        DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                            DropdownMenuItem(text = { Text("MP4 video") }, onClick = {
                                exportMenu = false
                                ctx.run("projects_export", "projectId" to id, "format" to "mp4")
                            })
                            DropdownMenuItem(text = { Text("This frame as PNG") }, onClick = {
                                exportMenu = false
                                ctx.run("projects_export", "projectId" to id, "timeMs" to playhead)?.let { ctx.toast("Saved to ${it.str("savedTo")}") }
                            })
                            DropdownMenuItem(text = { Text("Export queue…") }, onClick = { exportMenu = false; showExports = true })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (export.state == "running" && export.projectId == id) {
                LinearProgressIndicator({ export.progress }, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Exporting MP4… ${(export.progress * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp).weight(1f))
                    TextButton({ showExports = true }) { Text("Queue") }
                }
            }
            Row(Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceDim).padding(12.dp), contentAlignment = Alignment.Center) {
                val pl = player
                if (playing && pl != null) AndroidView({ SurfaceView(it) }, Modifier.aspectRatio(project.width.toFloat() / project.height), update = { pl.setVideoSurfaceView(it) })
                else frame?.let {
                    Box(Modifier.aspectRatio(project.width.toFloat() / project.height)) {
                        Image(it, "Preview at ${formatMs(playhead)}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        val w = project.width.toFloat(); val h = project.height.toFloat()
                        Canvas(Modifier.matchParentSize()) { val k = size.width / w; scale(k, k, Offset.Zero) { layoutGuides(project.guides, w, h, k) } }
                    }
                }
                if (project.clips.isEmpty()) Text("Add a clip to start", color = Color.White)
            }
            // time on the left, play in the middle, undo and redo on the right, right above the timeline
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text("${formatMs(playhead)} / ${formatMs(duration)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterStart))
                FilledTonalIconButton({ if (playhead >= duration) playhead = 0; playing = !playing }, enabled = duration > 0, modifier = Modifier.size(48.dp).align(Alignment.Center)) {
                    Icon(if (playing) MuseIcons.Pause else MuseIcons.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(28.dp))
                }
                Row(Modifier.align(Alignment.CenterEnd)) {
                    IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo") }
                    IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo") }
                }
            }
            // snapping, markers and quick jumps between them
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(magnet, { magnet = it }) { Icon(MuseIcons.Magnet, if (magnet) "Magnetic timeline on" else "Magnetic timeline off", tint = if (magnet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton({ project.markers.lastOrNull { it.atMs < playhead }?.let { playing = false; playhead = it.atMs; selected = Track.MARKER to it.id } }, enabled = project.markers.any { it.atMs < playhead }) { Icon(MuseIcons.SkipBack, "Previous marker") }
                IconButton({ ctx.run("studio_add_marker", "projectId" to id, "atMs" to playhead, "name" to "Marker ${project.markers.size + 1}")?.let { selected = Track.MARKER to it.str("markerId") } }) { Icon(MuseIcons.BookmarkSimple, "Add marker") }
                IconButton({ project.markers.firstOrNull { it.atMs > playhead }?.let { playing = false; playhead = it.atMs; selected = Track.MARKER to it.id } }, enabled = project.markers.any { it.atMs > playhead }) { Icon(MuseIcons.SkipForward, "Next marker") }
                project.markers.forEach { m ->
                    AssistChip({ playing = false; playhead = m.atMs; selected = Track.MARKER to m.id }, { Text(m.name.ifBlank { formatMs(m.atMs) }, maxLines = 1) },
                        modifier = Modifier.padding(end = 4.dp), leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(colorToArgb(m.color)))) })
                }
            }
            Timeline(project, playhead, selected, magnet, onSelect = { selected = it }, onScrub = { playing = false; playhead = it.coerceIn(0, duration) }) { picker = AssetKind.CLIP }
            if (!wide) BottomTools(4.dp, tools)
            }
            if (wide) SidePanel(4.dp, tools)
            }
        }
    }

    if (showCanvas) CanvasSheet(project) { showCanvas = false }
    picker?.let { kind ->
        AssetPickerSheet(kind, onDismiss = { picker = null }) { assetId ->
            picker = null
            when (kind) {
                AssetKind.CLIP -> ctx.run("studio_add_video_clip", "projectId" to id, "assetId" to assetId)?.let { selected = Track.CLIP to it.str("clipId") }
                AssetKind.IMAGE -> ctx.run("studio_add_image_layer", "projectId" to id, "assetId" to assetId, "startMs" to playhead,
                    "endMs" to minOf(duration, playhead + 3000).coerceAtLeast(playhead + Limits.MIN_CLIP_MS))?.let { selected = Track.OVERLAY to it.str("layerId") }
                AssetKind.VIDEO -> ctx.run("studio_add_video_layer", "projectId" to id, "assetId" to assetId, "startMs" to playhead)?.let { selected = Track.OVERLAY to it.str("layerId") }
                AssetKind.AUDIO -> ctx.run("studio_add_audio_track", "projectId" to id, "assetId" to assetId)?.let { selected = Track.AUDIO to it.str("clipId") }
                AssetKind.FONT -> {}
            }
        }
    }
    if (addingText) TextDialog("Add text", "Your title", singleLine = false, onDismiss = { addingText = false }) {
        addingText = false
        ctx.run("studio_add_text_layer", "projectId" to id, "text" to it, "fontSize" to (project.width / 12f).roundToInt(), "align" to "center",
            "color" to "#FFFFFFFF", "bold" to true, "shadow" to true, "y" to project.height * 0.12f,
            "startMs" to playhead, "endMs" to minOf(duration, playhead + 3000).coerceAtLeast(playhead + Limits.MIN_CLIP_MS))
            ?.let { r -> selected = Track.OVERLAY to r.str("layerId") }
    }
    editText?.let { t ->
        TextDialog("Edit text", t.text, singleLine = false, onDismiss = { editText = null }) {
            ctx.run("studio_update_layer", "projectId" to id, "layerId" to t.id, "text" to it); editText = null
        }
    }
}

/**
 * Three tracks drawn to scale under a playhead fixed in the middle, as in phone video editors:
 * swiping the tracks moves through time, and the tracks follow the playhead while playing.
 */
@Composable
private fun Timeline(p: VideoProject, playhead: Long, selected: Pair<Track, String>?, magnet: Boolean, onSelect: (Pair<Track, String>?) -> Unit, onScrub: (Long) -> Unit, onAddClip: () -> Unit) {
    val total = maxOf(p.durationMs, 1000L)
    val ctx = LocalContext.current
    val app = ctx.museApp
    // long-press and drag an overlay or audio bar: it follows the finger, snapping its start or end to the nearest edit point
    var drag by remember { mutableStateOf<Triple<String, Long, Long?>?>(null) } // id, shown start, the point it snapped to
    val snapRange = with(LocalDensity.current) { (12.dp.toPx() / (DP_PER_SECOND.toPx() / 1000f)).roundToLong() }
    fun place(id: String, start: Long, len: Long): Pair<Long, Long?> {
        val s = start.coerceAtLeast(0)
        if (!magnet) return s to null
        p.snap(s, snapRange, id)?.let { return it to it }
        p.snap(s + len, snapRange, id)?.let { return (it - len).coerceAtLeast(0) to it }
        return s to null
    }
    fun Modifier.movable(id: String, start: Long, len: Long, done: (Long) -> Unit) = pointerInput(id, start, len, magnet) {
        var dx = 0f
        val msPerPx = 1000f / DP_PER_SECOND.toPx()
        detectDragGesturesAfterLongPress(
            onDragStart = { dx = 0f; drag = Triple(id, start, null) },
            onDrag = { c, d -> c.consume(); dx += d.x; place(id, start + (dx * msPerPx).roundToLong(), len).let { (s, at) -> drag = Triple(id, s, at) } },
            onDragEnd = { drag?.let { (_, s, _) -> if (s != start) done(s) }; drag = null },
            onDragCancel = { drag = null },
        )
    }
    fun Long.dp(): Dp = DP_PER_SECOND * (this / 1000f)
    val pxPerMs = with(LocalDensity.current) { DP_PER_SECOND.toPx() } / 1000f
    val scroll = rememberScrollState()
    val scrub by rememberUpdatedState(onScrub)
    val target by rememberUpdatedState((playhead * pxPerMs).roundToInt())
    LaunchedEffect(target) { if (!scroll.isScrollInProgress) scroll.scrollTo(target) }
    LaunchedEffect(scroll) {
        // only a finger on the timeline moves the playhead: our own scrollTo above lands exactly on the target, so it never feeds back
        snapshotFlow { scroll.value to scroll.isScrollInProgress }.collect { (v, moving) -> if (moving && v != target) scrub((v / pxPerMs).roundToLong()) }
    }
    // many overlay tracks scroll up and down; the playhead spans them all
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
        val half = maxWidth / 2
        Box(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = half, vertical = 4.dp)) {
            // the edit point a drag snapped to
            drag?.third?.let { at -> Box(Modifier.offset(x = at.dp()).width(2.dp).matchParentSize().background(Color(0xFFFFC107))) }
            Column(Modifier.width(total.dp() + 48.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(20.dp).clickable { onSelect(null) }) {
                    for (s in 0..total / 1000) Text("${s}s", Modifier.offset(x = (s * 1000).dp()), style = MaterialTheme.typography.labelSmall)
                    // markers: a flag on the ruler; a tap jumps there
                    p.markers.forEach { m ->
                        Box(Modifier.offset(x = m.atMs.dp() - 12.dp).size(24.dp, 20.dp).clickable { onScrub(m.atMs); onSelect(Track.MARKER to m.id) }
                            .semantics { contentDescription = "Marker ${m.name.ifBlank { formatMs(m.atMs) }}" }, contentAlignment = Alignment.Center) {
                            Icon(MuseIcons.BookmarkSimple, null, Modifier.size(16.dp), tint = Color(colorToArgb(m.color)))
                        }
                    }
                }
                TrackRow(48.dp) {
                    var end = 0L
                    p.clips.zip(p.clipStarts()).forEach { (c, start) ->
                        val asset = app.muse.assets.get(c.assetId)
                        // shortcut: the filmstrip repeats the clip's first frame; sample frames along the clip if users ask
                        val thumb = remember(c.assetId) { asset?.let { app.renderer.frame(it.id, 0)?.asImageBitmap() } }
                        Bar(start.dp(), c.lengthMs.dp(), asset?.name ?: "missing", Color(0xFF3D5AFE), selected == Track.CLIP to c.id, thumb) { onSelect(Track.CLIP to c.id) }
                        end = start + c.lengthMs
                    }
                    Box(
                        Modifier.offset(x = end.dp() + 4.dp).size(40.dp).align(Alignment.CenterStart).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary).clickable(onClick = onAddClip),
                        contentAlignment = Alignment.Center,
                    ) { Icon(MuseIcons.Add, "Add clip", tint = MaterialTheme.colorScheme.onPrimary) }
                }
                // one track per overlay, the topmost first, as layered editors show them
                if (p.layers.isEmpty()) TrackRow {}
                p.layers.asReversed().forEach { l ->
                    TrackRow {
                        val t = p.timing[l.id] ?: TimeRange(0, p.durationMs)
                        val label = if (l is TextLayer) "T " + l.text.lineSequence().first() else l.name
                        val thumb = if (l is VideoLayer) remember(l.assetId, l.trimStartMs) { app.renderer.frame(l.assetId, l.trimStartMs)?.asImageBitmap() } else null
                        val len = t.endMs - t.startMs
                        val shown = drag?.takeIf { it.first == l.id }?.second ?: t.startMs
                        Bar(shown.dp(), len.dp(), label, if (l is VideoLayer) Color(0xFF6A1B9A) else Color(0xFFC43E00), selected == Track.OVERLAY to l.id, thumb,
                            gesture = Modifier.movable(l.id, t.startMs, len) { s -> ctx.run("studio_update_layer", "projectId" to p.id, "layerId" to l.id, "startMs" to s, "endMs" to s + len) }) { onSelect(Track.OVERLAY to l.id) }
                    }
                }
                // one row per audio lane; a muted (or not soloed) lane shows faded
                for (lane in 0..(p.audio.maxOfOrNull { it.track } ?: 0)) TrackRow {
                    val t = p.audioTrack(lane)
                    val silent = t.muted || (p.audioTracks.any { it.solo } && !t.solo)
                    p.audio.filter { it.track == lane }.forEach { a ->
                        val asset = app.muse.assets.get(a.assetId)
                        val peaks by produceState<FloatArray?>(null, a.assetId) { value = asset?.let { withContext(Dispatchers.IO) { app.waveforms.peaks(it) } } }
                        val shown = drag?.takeIf { it.first == a.id }?.second ?: a.startMs
                        Bar(shown.dp(), a.lengthMs.dp(), (if (t.voice) "🎙 " else "♪ ") + (asset?.name ?: "missing"), Color(0xFF00695C).copy(alpha = if (silent) 0.35f else 1f), selected == Track.AUDIO to a.id,
                            overlay = { drawWaveform(a, peaks) }, gesture = Modifier.movable(a.id, a.startMs, a.lengthMs) { s -> ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to a.id, "startMs" to s) }) { onSelect(Track.AUDIO to a.id) }
                    }
                }
            }
        }
        // the playhead stays put; the tracks move under it
        Box(Modifier.matchParentSize()) { Box(Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface)) }
    }
}

@Composable
private fun TrackRow(height: Dp = 32.dp, content: @Composable BoxScope.() -> Unit) =
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), content = content)

@Composable
private fun Bar(x: Dp, w: Dp, label: String, color: Color, selected: Boolean, thumb: ImageBitmap? = null, overlay: (DrawScope.() -> Unit)? = null, gesture: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        Modifier.offset(x = x).width(maxOf(w, 8.dp)).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(5.dp))
            .background(color)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(5.dp)) else Modifier)
            .then(gesture).clickable(onClick = onClick).padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (thumb != null) Row(Modifier.matchParentSize().padding(start = 0.dp)) {
            repeat((w / 40.dp).toInt() + 1) { Image(thumb, null, Modifier.fillMaxHeight().width(40.dp), contentScale = ContentScale.Crop) }
        }
        overlay?.let { Canvas(Modifier.matchParentSize(), onDraw = it) }
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = if (thumb != null) Modifier.background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp) else Modifier)
    }
}

@Composable
private fun PanelHeader(title: String, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(onClick = onDone) { Text("Done") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipPanel(p: VideoProject, c: VideoClip, playhead: Long, magnet: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(c.assetId)
    val index = p.clips.indexOf(c)
    PanelHeader("${asset?.name ?: "Clip"} · ${formatMs(c.lengthMs)}", onDone)
    var adjusting by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<String?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        ToolItem(MuseIcons.Move, if (c.placed) "Transform (on)" else "Transform") { sheet = "transform" }
        ToolItem(MuseIcons.Crop, "Crop") { sheet = "crop" }
        if (asset?.type == "video") ToolItem(MuseIcons.Gauge, speedLabel(c)) { sheet = "speed" }
        ToolItem(MuseIcons.Scissors, "Split") { ctx.run("studio_split_clip", "projectId" to p.id, "clipId" to c.id, "atMs" to playhead) }
        ToolItem(MuseIcons.ChevronLeft, "Earlier", index > 0) { ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index - 1) }
        ToolItem(MuseIcons.ChevronRight, "Later", index < p.clips.size - 1) { ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index + 1) }
        ToolItem(MuseIcons.Transition, if (c.transition == "cut") "Transition" else label(c.transition), index > 0) { sheet = "transition" }
        ToolItem(MuseIcons.Tune, if (c.adjust == null) "Adjust" else "Adjust (on)") { adjusting = true }
        ToolItem(MuseIcons.MagicWand, if (c.effects.isEmpty()) "Effects" else "Effects (${c.effects.size})") { sheet = "effects" }
        ToolItem(MuseIcons.Mask, if (c.mask == null) "Mask" else "Mask (on)") { sheet = "mask" }
        ToolItem(MuseIcons.Key, if (c.key == null) "Remove BG" else "Remove BG (on)") { sheet = "key" }
        ToolItem(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to c.id, "ripple" to magnet); onDone() }
    }
    if (adjusting) AdjustSheet(c.adjust, onDismiss = { adjusting = false }) { ctx.run("studio_set_clip_look", "projectId" to p.id, "clipId" to c.id, *it) }
    when (sheet) {
        "transform" -> TransformSheet(p, c) { sheet = null }
        "crop" -> CropSheet(c.crop, c.id, onDismiss = { sheet = null }) { v -> ctx.run("studio_set_clip_transform", "projectId" to p.id, "clipId" to c.id, "crop" to JsonArray(v.map(::JsonPrimitive))) }
        "speed" -> SpeedSheet(p.id, "clipId" to c.id, c) { sheet = null }
        "transition" -> TransitionSheet(p, c) { sheet = null }
        "mask" -> MaskSheet(p.id, "clipId" to c.id, c.mask, mattesFor(p.layers, null)) { sheet = null }
        "key" -> KeySheet(p.id, "clipId" to c.id, c.key) { sheet = null }
        "effects" -> EffectsSheet(c.effects, { sheet = null }) { ctx.run("studio_set_effects", "projectId" to p.id, "clipId" to c.id, "effects" to fxJson(it)) }
    }
    if (asset?.type == "video") {
        val len = (asset.durationMs ?: c.trimEndMs).toFloat()
        var range by remember(c) { mutableStateOf(c.trimStartMs.toFloat()..c.trimEndMs.toFloat()) }
        Text("Trim ${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
        RangeSlider(range, { range = it }, valueRange = 0f..len, onValueChangeFinished = {
            ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "trimStartMs" to range.start.roundToLong(), "trimEndMs" to range.endInclusive.roundToLong(), "ripple" to magnet)
        })
        var vol by remember(c) { mutableFloatStateOf(c.volume) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volume ${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
            Slider(vol, { vol = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f), onValueChangeFinished = { ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "volume" to vol) })
        }
        // the clip's own sound fades like an audio clip's
        val maxFade = (c.lengthMs / 2).coerceAtLeast(1).coerceAtMost(10_000).toFloat()
        FilterSlider("Sound fade in", c.fadeInMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(c.fadeInMs)) { ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to c.id, "fadeInMs" to it.roundToLong()) }
        FilterSlider("Sound fade out", c.fadeOutMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(c.fadeOutMs)) { ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to c.id, "fadeOutMs" to it.roundToLong()) }
    } else {
        var d by remember(c) { mutableFloatStateOf(c.lengthMs / 1000f) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show for %.1f s".format(d), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
            Slider(d, { d = it }, valueRange = 0.5f..15f, modifier = Modifier.weight(1f), onValueChangeFinished = { ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "durationMs" to (d * 1000).roundToLong(), "ripple" to magnet) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlayPanel(p: VideoProject, l: DesignLayer, playhead: Long, onEditText: (TextLayer) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun update(vararg a: Pair<String, Any?>) = ctx.run("studio_update_layer", "projectId" to p.id, "layerId" to l.id, *a)
    PanelHeader(if (l is TextLayer) "Text overlay" else if (l is VideoLayer) "${l.name} · ${formatMs(l.lengthMs)}" else l.name, onDone)
    var sheet by remember { mutableStateOf<String?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        if (l is TextLayer) ToolItem(MuseIcons.Edit, "Edit text") { onEditText(l) }
        if (l is VideoLayer) {
            ToolItem(MuseIcons.Gauge, speedLabel(l)) { sheet = "speed" }
            ToolItem(MuseIcons.Crop, "Crop") { sheet = "crop" }
            ToolItem(MuseIcons.FrameCorners, if (l.fit == "fill") "Fill" else "Fit") { update("fit" to if (l.fit == "fill") "fit" else "fill") }
            // picture-in-picture corners, a small margin in from the edges
            val m = minOf(p.width, p.height) * 0.04f
            listOf("Top left" to (m to m), "Top right" to (p.width - l.width - m to m), "Bottom left" to (m to p.height - l.height - m), "Bottom right" to (p.width - l.width - m to p.height - l.height - m))
                .forEach { (label, xy) -> ToolItem(MuseIcons.PictureInPicture, label) { update("x" to xy.first, "y" to xy.second) } }
        }
        listOf(Triple("Top", 0.08f, MuseIcons.AlignTop), Triple("Middle", 0.5f, MuseIcons.AlignMiddle), Triple("Bottom", 0.85f, MuseIcons.AlignBottom)).forEach { (label, f, icon) ->
            ToolItem(icon, label) { update("y" to (p.height * f - if (f == 0.5f) l.height / 2 else if (f > 0.5f) l.height else 0f), "x" to (p.width - l.width) / 2) }
        }
        ToolItem(MuseIcons.MagicWand, if (l.effects.isEmpty()) "Effects" else "Effects (${l.effects.size})") { sheet = "effects" }
        ToolItem(MuseIcons.Mask, if (l.mask == null) "Mask" else "Mask (on)") { sheet = "mask" }
        if (l is ImageLayer || l is VideoLayer) ToolItem(MuseIcons.Key, if (l.key == null) "Remove BG" else "Remove BG (on)") { sheet = "key" }
        ToolItem(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_layer", "projectId" to p.id, "layerId" to l.id); onDone() }
    }
    val t = p.timing[l.id] ?: TimeRange(0, p.durationMs)
    val keys = p.keyframes[l.id].orEmpty()
    var editing by remember(l.id) { mutableStateOf<Long?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Keys", style = MaterialTheme.typography.labelMedium)
        keys.forEach { k -> AssistChip({ editing = k.atMs }, { Text(formatMs(k.atMs)) }, leadingIcon = { Icon(MuseIcons.Diamond, null, Modifier.size(16.dp)) }) }
        val rel = (playhead - t.startMs).coerceIn(0, t.endMs - t.startMs)
        AssistChip({
            // a new key holds what is shown now, so adding one never makes the overlay jump
            val now = keyAt(keys, rel) ?: Keyframe(rel)
            ctx.run("studio_set_keyframe", "projectId" to p.id, "layerId" to l.id, "atMs" to rel, "dx" to now.dx, "dy" to now.dy, "scale" to now.scale, "rotation" to now.rotation, "opacity" to now.opacity)
            editing = rel
        }, { Text("Add key at ${formatMs(rel)}") }, leadingIcon = { Icon(MuseIcons.Add, null, Modifier.size(16.dp)) })
    }
    keys.firstOrNull { it.atMs == editing }?.let { KeyframeSheet(p, l, it) { editing = null } }
    if (sheet == "effects") EffectsSheet(l.effects, { sheet = null }) { ctx.run("studio_set_effects", "projectId" to p.id, "layerId" to l.id, "effects" to fxJson(it)) }
    if (sheet == "mask") MaskSheet(p.id, "layerId" to l.id, l.mask, mattesFor(p.layers, l)) { sheet = null }
    if (sheet == "key") KeySheet(p.id, "layerId" to l.id, l.key) { sheet = null }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Animate", style = MaterialTheme.typography.labelMedium)
        listOf("fade_in" to "Fade in", "slide_up" to "Slide up", "pop" to "Pop", "fade_out" to "Fade out").forEach { (id, label) ->
            AssistChip({ ctx.run("studio_apply_animation", "projectId" to p.id, "layerId" to l.id, "animation" to id) }, { Text(label) })
        }
        AssistChip({ ctx.run("studio_clear_keyframes", "projectId" to p.id, "layerId" to l.id) }, { Text("None") }, enabled = p.keyframes[l.id] != null)
    }
    if (l is VideoLayer) {
        when (sheet) {
            "speed" -> SpeedSheet(p.id, "layerId" to l.id, l) { sheet = null }
            "crop" -> CropSheet(l.crop, l.id, onDismiss = { sheet = null }) { v -> update("crop" to JsonArray(v.map(::JsonPrimitive))) }
        }
        // a video layer lasts as long as its video plays: it gets a start, a trim and a size, not an end
        FilterSlider("Starts", t.startMs.toFloat(), 0f..maxOf(1f, p.durationMs.toFloat()), formatMs(t.startMs)) { update("startMs" to it.roundToLong()) }
        FilterSlider("Size", l.width / p.width, 0.1f..1f, "${(l.width / p.width * 100).roundToInt()}%") { f ->
            val w = p.width * f; val h = l.height * w / l.width
            update("x" to l.x + (l.width - w) / 2, "y" to l.y + (l.height - h) / 2, "width" to w, "height" to h)
        }
        val asset = LocalContext.current.museApp.muse.assets.get(l.assetId)
        var trim by remember(l) { mutableStateOf(l.trimStartMs.toFloat()..l.trimEndMs.toFloat()) }
        Text("Trim ${formatMs(trim.start.toLong())} – ${formatMs(trim.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
        RangeSlider(trim, { trim = it }, valueRange = 0f..(asset?.durationMs ?: l.trimEndMs).toFloat(), onValueChangeFinished = {
            update("trimStartMs" to trim.start.roundToLong(), "trimEndMs" to trim.endInclusive.roundToLong())
        })
        FilterSlider("Volume", l.volume, 0f..2f, "${(l.volume * 100).roundToInt()}%") { update("volume" to it) }
        return
    }
    var range by remember(l.id, t) { mutableStateOf(t.startMs.toFloat()..t.endMs.toFloat()) }
    Text("Shown ${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
    RangeSlider(range, { range = it }, valueRange = 0f..maxOf(p.durationMs, t.endMs).toFloat(), onValueChangeFinished = {
        update("startMs" to range.start.roundToLong(), "endMs" to range.endInclusive.roundToLong())
    })
    if (l is TextLayer) ColorRow(l.color, { update("color" to it) })
}

/**
 * An audio clip's waveform, its height following the clip's gain over time (so fades and volume keys show), with the gain
 * itself as a line (the top of the bar is 2×).
 */
private fun DrawScope.drawWaveform(a: AudioClip, peaks: FloatArray?) {
    val w = size.width; val h = size.height
    val wave = Color(0x99FFFFFF)
    if (peaks != null && peaks.isNotEmpty()) for (x in 0 until w.toInt() step 2) {
        val ms = (x / w * a.lengthMs).toLong()
        val i = ((a.trimStartMs + ms) * PEAKS_PER_SECOND / 1000).toInt().coerceIn(0, peaks.size - 1)
        val amp = (peaks[i] * a.gainAt(ms)).coerceAtMost(1f) * h / 2
        drawLine(wave, Offset(x.toFloat(), h / 2 - amp), Offset(x.toFloat(), h / 2 + amp), 1.5f)
    }
    if (a.shaped) {
        val line = androidx.compose.ui.graphics.Path()
        for (x in 0..w.toInt() step 3) { val y = h * (1 - a.gainAt((x / w * a.lengthMs).toLong()) / 2); if (x == 0) line.moveTo(0f, y) else line.lineTo(x.toFloat(), y) }
        drawPath(line, Color(0xFFFFEB3B), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioPanel(p: VideoProject, a: AudioClip, playhead: Long, magnet: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(a.assetId)
    fun update(vararg x: Pair<String, Any?>) = ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to a.id, *x)
    fun shape(vararg x: Pair<String, Any?>) = ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to a.id, *x)
    fun keys(k: List<VolumeKey>) = shape("volumeKeys" to JsonArray(k.map { JsonArray(listOf(JsonPrimitive(it.atMs), JsonPrimitive(it.volume))) }))
    PanelHeader("${asset?.name ?: "Audio"} · ${formatMs(a.lengthMs)}", onDone)
    var renamingLane by remember { mutableStateOf(false) }
    var start by remember(a) { mutableFloatStateOf(a.startMs.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Starts ${formatMs(start.toLong())}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
        Slider(start, { start = it }, valueRange = 0f..maxOf(1f, p.durationMs.toFloat()), modifier = Modifier.weight(1f), onValueChangeFinished = { update("startMs" to start.roundToLong()) })
    }
    var range by remember(a) { mutableStateOf(a.trimStartMs.toFloat()..a.trimEndMs.toFloat()) }
    Text("Part of the song ${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
    RangeSlider(range, { range = it }, valueRange = 0f..(asset?.durationMs ?: a.trimEndMs).toFloat(), onValueChangeFinished = {
        update("trimStartMs" to range.start.roundToLong(), "trimEndMs" to range.endInclusive.roundToLong())
    })
    var vol by remember(a) { mutableFloatStateOf(a.volume) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (a.volumeKeys.isEmpty()) "Volume ${(vol * 100).roundToInt()}%" else "Key volume ${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
        Slider(vol, { vol = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f), onValueChangeFinished = { if (a.volumeKeys.isEmpty()) update("volume" to vol) })
        IconButton({ ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to a.id, "ripple" to magnet); onDone() }) { Icon(MuseIcons.Delete, "Delete") }
    }
    val maxFade = (a.lengthMs / 2).coerceAtLeast(1).coerceAtMost(10_000).toFloat()
    FilterSlider("Fade in", a.fadeInMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(a.fadeInMs)) { shape("fadeInMs" to it.roundToLong()) }
    FilterSlider("Fade out", a.fadeOutMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(a.fadeOutMs)) { shape("fadeOutMs" to it.roundToLong()) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val at = (playhead - a.startMs).coerceIn(0, a.lengthMs)
        // a key at the playhead, at the volume on the slider: two or more make a volume line (ducking under a voice, a swell)
        AssistChip({ keys((a.volumeKeys.filter { it.atMs != at } + VolumeKey(at, vol)).sortedBy { it.atMs }) }, { Text("Volume key at ${formatMs(at)}") },
            leadingIcon = { Icon(MuseIcons.Add, null, Modifier.size(16.dp)) })
        a.volumeKeys.forEach { k ->
            InputChip(false, { keys(a.volumeKeys - k) }, { Text("${formatMs(k.atMs)} · ${(k.volume * 100).roundToInt()}%") },
                trailingIcon = { Icon(MuseIcons.Close, "Remove key at ${formatMs(k.atMs)}", Modifier.size(16.dp)) })
        }
        // the gap before this clip: from the end of the audio before it, or from 0
        val gapFrom = p.audio.filter { it.id != a.id && it.startMs < a.startMs }.maxOfOrNull { it.startMs + it.lengthMs } ?: 0L
        if (a.startMs > gapFrom) AssistChip({ ctx.run("studio_close_gaps", "projectId" to p.id, "clipId" to a.id) }, { Text("Close gap (${formatMs(a.startMs - gapFrom)})") })
        p.audio.filter { it.id != a.id && it.startMs > a.startMs }.minByOrNull { it.startMs }?.let { next ->
            val d = minOf(1000L, minOf(a.lengthMs, next.lengthMs) / 2)
            if (d > 0) AssistChip({ ctx.run("studio_crossfade_audio", "projectId" to p.id, "fromClipId" to a.id, "toClipId" to next.id, "durationMs" to d) },
                { Text("Crossfade into next") }, leadingIcon = { Icon(MuseIcons.Waveform, null, Modifier.size(16.dp)) })
        }
    }
    // the lane this clip plays on, and that lane's own controls (they apply to every clip on it)
    val t = p.audioTrack(a.track)
    fun lane(vararg x: Pair<String, Any?>) = ctx.run("studio_set_audio_track", "projectId" to p.id, "track" to a.track, *x)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Lane", style = MaterialTheme.typography.labelMedium)
        val lanes = minOf(Limits.MAX_AUDIO_TRACKS, (p.audio.maxOfOrNull { it.track } ?: 0) + 2)
        for (i in 0 until lanes) FilterChip(a.track == i, { update("track" to i) }, { Text(p.audioTrack(i).name.ifBlank { "${i + 1}" }) })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(t.muted, { lane("muted" to !t.muted) }, { Text("Mute lane") })
        FilterChip(t.solo, { lane("solo" to !t.solo) }, { Text("Solo") })
        FilterChip(t.voice, { lane("voice" to !t.voice) }, { Text("Voice-over") })
        AssistChip({ renamingLane = true }, { Text("Name lane") })
    }
    FilterSlider("Lane volume", t.volume, 0f..2f, "${(t.volume * 100).roundToInt()}%") { lane("volume" to it) }
    // ducking: this lane gets quieter while a voice-over lane plays
    if (!t.voice) FilterSlider("Duck under voice", t.duck, 0f..1f, if (t.duck == 0f) "off" else "−${(t.duck * 100).roundToInt()}%") { lane("duck" to it) }
    if (renamingLane) TextDialog("Lane name", t.name.ifBlank { "Lane ${a.track + 1}" }, onDismiss = { renamingLane = false }) { lane("name" to it.take(40)); renamingLane = false }
}

@Composable
private fun MarkerPanel(p: VideoProject, m: Marker, playhead: Long, onJump: (Long) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg x: Pair<String, Any?>) = ctx.run("studio_update_marker", "projectId" to p.id, "markerId" to m.id, *x)
    var renaming by remember { mutableStateOf(false) }
    PanelHeader("${m.name.ifBlank { "Marker" }} · ${formatMs(m.atMs)}", onDone)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        ToolItem(MuseIcons.Edit, "Rename") { renaming = true }
        ToolItem(MuseIcons.Move, "Move here", playhead != m.atMs) { set("atMs" to playhead) }
        ToolItem(MuseIcons.SkipBack, "Previous", p.markers.any { it.atMs < m.atMs }) { p.markers.last { it.atMs < m.atMs }.let { onJump(it.atMs) } }
        ToolItem(MuseIcons.SkipForward, "Next", p.markers.any { it.atMs > m.atMs }) { p.markers.first { it.atMs > m.atMs }.let { onJump(it.atMs) } }
        ToolItem(MuseIcons.Delete, "Delete") { set("delete" to true)?.let { onDone() } }
    }
    ColorRow(m.color, { set("color" to it) })
    if (renaming) TextDialog("Marker name", m.name, onDismiss = { renaming = false }) { set("name" to it.take(60)); renaming = false }
}

private fun speedLabel(t: Timed) = when {
    t.ramp != null -> "Speed (curve)"
    t.speed != 1f -> "Speed %s×".format(trimmed(t.speed))
    else -> "Speed"
}
private fun trimmed(f: Float) = "%.2f".format(f).trimEnd('0').trimEnd('.', ',')

/** Move, scale and turn a main-track clip inside the frame; each slider is one undo step. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransformSheet(p: VideoProject, c: VideoClip, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_clip_transform", "projectId" to p.id, "clipId" to c.id, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Transform", style = MaterialTheme.typography.titleMedium)
            FilterSlider("X", c.x, -p.width.toFloat()..p.width.toFloat(), "${c.x.roundToInt()} px") { set("x" to it) }
            FilterSlider("Y", c.y, -p.height.toFloat()..p.height.toFloat(), "${c.y.roundToInt()} px") { set("y" to it) }
            FilterSlider("Scale", c.scale, 0.1f..4f, "${trimmed(c.scale)}×") { set("scale" to it) }
            FilterSlider("Rotation", c.rotation, -180f..180f, "${c.rotation.roundToInt()}°") { set("rotation" to it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(c.fit == "fit", { set("fit" to "fit") }, { Text("Fit") })
                FilterChip(c.fit == "fill", { set("fit" to "fill") }, { Text("Fill") })
                Spacer(Modifier.weight(1f))
                TextButton({ set("reset" to true) }) { Text("Reset") }
            }
        }
    }
}

/** A constant speed (on a log scale, so 0.1× and 10× are equally far from 1×), or a ready-made speed curve. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(projectId: String, target: Pair<String, String>, t: Timed, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg a: Pair<String, Any?>) = ctx.run("studio_set_speed", "projectId" to projectId, target, *a)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Speed", style = MaterialTheme.typography.titleMedium)
            var v by remember(t.speed, t.ramp) { mutableFloatStateOf(kotlin.math.log10(t.speed)) }
            val speed = Math.pow(10.0, v.toDouble()).toFloat()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (t.ramp != null) "Curve" else "${trimmed(speed)}×", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
                Slider(v, { v = it }, valueRange = -1f..1f, modifier = Modifier.weight(1f).semantics { contentDescription = "Speed" },
                    onValueChangeFinished = { set("speed" to (speed * 100).roundToInt() / 100f) })
            }
            Text("Curves", style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(t.ramp == null, { set("curve" to "none") }, { Text("None") })
                SPEED_CURVES.forEach { (k, ramp) ->
                    FilterChip(t.ramp == ramp, { set("curve" to k) }, { Text(k.replace('_', ' ').replaceFirstChar { it.uppercase() }) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Keep voice pitch", Modifier.weight(1f))
                Switch((t as? VideoClip)?.keepPitch ?: (t as? VideoLayer)?.keepPitch ?: true, { set("keepPitch" to it) })
            }
            Text("Plays for ${formatMs(t.playedMs())} of ${formatMs(t.spanMs)} of video.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
