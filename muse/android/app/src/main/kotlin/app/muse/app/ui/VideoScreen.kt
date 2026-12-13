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

/** The editors are dark, like a cutting room: the picture is the brightest thing on screen. */
@Composable
fun VideoScreen(id: String, back: () -> Unit) = app.muse.app.MuseTheme(dark = true) { VideoScreenEditor(id, back) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun VideoScreenEditor(id: String, back: () -> Unit) {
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
    var showCaptions by remember { mutableStateOf(false) }
    if (showCaptions) CaptionsSheet(project, playhead) { showCaptions = false }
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
    ExportToasts(id, "Video")

    // the editor's one bar: what is selected decides the tools; Filter and Effect jump into the clip under the playhead
    var openGroup by remember { mutableStateOf<String?>(null) }
    fun clipAtPlayhead() = project.clips.zip(project.clipStarts()).lastOrNull { (_, st) -> st <= playhead }?.first ?: project.clips.firstOrNull()
    val bar: @Composable () -> Unit = {
        val sel = selected
        val clip = sel?.takeIf { it.first == Track.CLIP }?.let { s -> project.clips.firstOrNull { it.id == s.second } }
        val layer = sel?.takeIf { it.first == Track.OVERLAY }?.let { s -> project.layers.firstOrNull { it.id == s.second } }
        val audio = sel?.takeIf { it.first == Track.AUDIO }?.let { s -> project.audio.firstOrNull { it.id == s.second } }
        val marker = sel?.takeIf { it.first == Track.MARKER }?.let { s -> project.markers.firstOrNull { it.id == s.second } }
        val done = { selected = null; openGroup = null }
        when {
            marker != null -> MarkerBar(project, marker, playhead, onJump = { playing = false; playhead = it }, done)
            clip != null -> ClipBar(project, clip, playhead, magnet, openGroup, done)
            layer != null -> OverlayBar(project, layer, playhead, onEditText = { editText = it }, done)
            audio != null -> AudioBar(project, audio, playhead, magnet, done)
            else -> {
                val has = duration > 0
                fun look(group: String) { clipAtPlayhead()?.let { openGroup = group; selected = Track.CLIP to it.id } }
                EditorBar(listOf(
                    BarTool(MuseIcons.Scissors, "Edit", children = listOf(
                        BarTool(MuseIcons.Movie, "Add clip") { picker = AssetKind.CLIP },
                        BarTool(MuseIcons.PictureInPicture, "Overlay", has && project.layers.count { it is VideoLayer } < Limits.MAX_VIDEO_TRACKS) { picker = AssetKind.VIDEO },
                        BarTool(MuseIcons.Magnet, "Magnet", active = magnet) { magnet = !magnet },
                        BarTool(MuseIcons.FrameCorners, "Canvas") { showCanvas = true },
                    )),
                    BarTool(MuseIcons.MusicNote, "Audio", has) { picker = AssetKind.AUDIO },
                    BarTool(MuseIcons.TextFields, "Text", has, children = listOf(
                        BarTool(MuseIcons.TextFields, "Title") { addingText = true },
                        BarTool(MuseIcons.ChatDots, "Captions", active = project.captions.isNotEmpty()) { showCaptions = true },
                    )),
                    BarTool(MuseIcons.Sticker, "Sticker", has) { picker = AssetKind.IMAGE },
                    BarTool(MuseIcons.Star, "Effect", project.clips.isNotEmpty()) { look("Look") },
                    BarTool(MuseIcons.Contrast, "Filter", project.clips.isNotEmpty()) { look("Look") },
                    BarTool(MuseIcons.BookmarkSimple, "Markers", children = listOf(
                        BarTool(MuseIcons.SkipBack, "Previous", project.markers.any { it.atMs < playhead }) { project.markers.lastOrNull { it.atMs < playhead }?.let { playing = false; playhead = it.atMs } },
                        BarTool(MuseIcons.Add, "Add") { ctx.run("studio_add_marker", "projectId" to id, "atMs" to playhead, "name" to "Marker ${project.markers.size + 1}")?.let { selected = Track.MARKER to it.str("markerId") } },
                        BarTool(MuseIcons.SkipForward, "Next", project.markers.any { it.atMs > playhead }) { project.markers.firstOrNull { it.atMs > playhead }?.let { playing = false; playhead = it.atMs } },
                        // beat edits: mark the song's beats, then cut every clip to them
                        BarTool(MuseIcons.Waveform, "Beats", project.audio.isNotEmpty() || project.clips.isNotEmpty(), panel = { BeatPanel(project, clipAtPlayhead()) }),
                        BarTool(MuseIcons.Scissors, "Fit to beats", project.markers.isNotEmpty() && project.clips.isNotEmpty()) {
                            // clip by clip: each ends on the next marker after where the one before now ends
                            val done = project.clips.map { it.id }.count { cid -> ctx.runQuiet("studio_trim_clip", "projectId" to id, "clipId" to cid, "toNextMarker" to true) }
                            ctx.toast("$done of ${project.clips.size} clips end on a beat")
                        },
                    )),
                ), key = "root")
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(MuseIcons.Close, "Exit") }
                Spacer(Modifier.weight(1f))
                // the output size; tap for canvas size and guides
                AssistChip({ showCanvas = true }, { Text("${minOf(project.width, project.height)}P") }, shape = CircleShape,
                    trailingIcon = { Icon(MuseIcons.ExpandMore, null, Modifier.size(16.dp)) }, border = null,
                    colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.padding(end = 8.dp)) {
                    Button(onClick = { exportMenu = true }, shape = RoundedCornerShape(12.dp)) { Text("Export") }
                    DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                        listOf(Triple("MP4 1080p", "1080", "standard"), Triple("MP4 720p (smaller)", "720", "standard"), Triple("MP4 1080p high quality", "1080", "high"), Triple("MP4 4K", "2160", "high")).forEach { (label, res, q) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { exportMenu = false; ctx.run("projects_export", "projectId" to id, "format" to "mp4", "resolution" to res, "quality" to q) })
                        }
                        if (project.captions.isNotEmpty()) DropdownMenuItem(text = { Text("Captions (.srt)") }, onClick = {
                            exportMenu = false
                            ctx.runSlow("projects_export", "projectId" to id, "format" to "srt") { ctx.toast("Saved to ${it.str("savedTo")}") }
                        })
                        DropdownMenuItem(text = { Text("This frame (PNG)") }, onClick = {
                            exportMenu = false
                            ctx.runSlow("projects_export", "projectId" to id, "timeMs" to playhead) { ctx.toast("Saved to ${it.str("savedTo")}") }
                        })
                        DropdownMenuItem(text = { Text("Queue") }, onClick = { exportMenu = false; showExports = true })
                    }
                }
            }
        },
        bottomBar = bar,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (export.state == "running" && export.projectId == id) LinearProgressIndicator({ export.progress }, Modifier.fillMaxWidth().clickable { showExports = true })
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                val pl = player
                if (playing && pl != null) AndroidView({ SurfaceView(it) }, Modifier.aspectRatio(project.width.toFloat() / project.height), update = { pl.setVideoSurfaceView(it) })
                else frame?.let {
                    Box(Modifier.aspectRatio(project.width.toFloat() / project.height)) {
                        Image(it, "Preview at ${formatMs(playhead)}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        val w = project.width.toFloat(); val h = project.height.toFloat()
                        Canvas(Modifier.matchParentSize()) { val k = size.width / w; scale(k, k, Offset.Zero) { layoutGuides(project.guides, w, h, k) } }
                    }
                }
                if (project.clips.isEmpty()) FilledTonalIconButton({ picker = AssetKind.CLIP }, Modifier.size(72.dp)) { Icon(MuseIcons.Add, "Add clip", Modifier.size(32.dp)) }
            }
            // play in the middle, undo and redo on the right, the time under them
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                IconButton({ if (playhead >= duration) playhead = 0; playing = !playing }, enabled = duration > 0, modifier = Modifier.size(48.dp).align(Alignment.Center)) {
                    Icon(if (playing) MuseIcons.Pause else MuseIcons.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(30.dp))
                }
                Row(Modifier.align(Alignment.CenterEnd)) {
                    IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo", Modifier.size(20.dp)) }
                    IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo", Modifier.size(20.dp)) }
                }
                Text("${formatMs(playhead)} / ${formatMs(duration)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterStart))
            }
            Timeline(project, playhead, selected, magnet, onSelect = { selected = it; openGroup = null }, onScrub = { playing = false; playhead = it.coerceIn(0, duration) }) { picker = AssetKind.CLIP }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipBar(p: VideoProject, c: VideoClip, playhead: Long, magnet: Boolean, open: String?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(c.assetId)
    val index = p.clips.indexOf(c)
    var sheet by remember { mutableStateOf<String?>(null) }
    val video = asset?.type == "video"
    fun trim(vararg a: Pair<String, Any?>) = ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, *a)
    val maxFade = (c.lengthMs / 2).coerceAtLeast(1).coerceAtMost(10_000).toFloat()
    val start = p.clipStarts()[index]
    EditorBar(listOfNotNull(
        if (video) BarTool(MuseIcons.Scissors, "Trim", panel = {
            val len = (asset!!.durationMs ?: c.trimEndMs).toFloat()
            var range by remember(c) { mutableStateOf(c.trimStartMs.toFloat()..c.trimEndMs.toFloat()) }
            Text("${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
            RangeSlider(range, { range = it }, valueRange = 0f..len, onValueChangeFinished = { trim("trimStartMs" to range.start.roundToLong(), "trimEndMs" to range.endInclusive.roundToLong(), "ripple" to magnet) })
        }) else BarTool(MuseIcons.Scissors, "Duration", panel = {
            FilterSlider("", c.lengthMs / 1000f, 0.5f..15f, "%.1f s".format(c.lengthMs / 1000f)) { trim("durationMs" to (it * 1000).roundToLong(), "ripple" to magnet) }
        }),
        BarTool(MuseIcons.Scissors, "Split", children = listOfNotNull(
            BarTool(MuseIcons.Scissors, "At playhead") { ctx.run("studio_split_clip", "projectId" to p.id, "clipId" to c.id, "atMs" to playhead) },
            BarTool(MuseIcons.Waveform, "On markers", p.markers.any { it.atMs - start in 1 until c.lengthMs }) { ctx.run("studio_split_clip", "projectId" to p.id, "clipId" to c.id, "atMarkers" to true) },
            BarTool(MuseIcons.BookmarkSimple, "End on beat", p.markers.any { it.atMs > start }) { ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "toNextMarker" to true) },
            if (video) BarTool(MuseIcons.Image, "Freeze") { ctx.run("studio_freeze_frame", "projectId" to p.id, "clipId" to c.id, "atMs" to playhead, "ripple" to magnet) } else null,
        )),
        if (video) BarTool(MuseIcons.Gauge, "Speed", active = c.speed != 1f || c.ramp != null) { sheet = "speed" } else null,
        if (video) BarTool(MuseIcons.Waveform, "Sound", children = listOf(
            BarTool(MuseIcons.MusicNote, "Volume", panel = { FilterSlider("", c.volume, 0f..2f, "${(c.volume * 100).roundToInt()}%") { trim("volume" to it) } }),
            BarTool(MuseIcons.ExpandLess, "Fade in", active = c.fadeInMs > 0, panel = { FilterSlider("", c.fadeInMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(c.fadeInMs)) { ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to c.id, "fadeInMs" to it.roundToLong()) } }),
            BarTool(MuseIcons.ExpandMore, "Fade out", active = c.fadeOutMs > 0, panel = { FilterSlider("", c.fadeOutMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(c.fadeOutMs)) { ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to c.id, "fadeOutMs" to it.roundToLong()) } }),
        )) else null,
        BarTool(MuseIcons.Move, "Frame", children = listOf(
            BarTool(MuseIcons.Move, "Transform", active = c.placed) { sheet = "transform" },
            BarTool(MuseIcons.Crop, "Crop") { sheet = "crop" },
            BarTool(MuseIcons.ChevronLeft, "Earlier", index > 0) { ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index - 1) },
            BarTool(MuseIcons.ChevronRight, "Later", index < p.clips.size - 1) { ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index + 1) },
        )),
        BarTool(MuseIcons.Diamond, "Motion", active = c.keys.isNotEmpty(), children = motionTools(p, "clipId" to c.id, start, c.lengthMs, playhead, c.keys.isNotEmpty())),
        BarTool(MuseIcons.Contrast, "Look", children = listOf(
            BarTool(MuseIcons.Tune, "Filter", active = c.adjust != null) { sheet = "adjust" },
            BarTool(MuseIcons.Star, "Effects", active = c.effects.isNotEmpty()) { sheet = "effects" },
            BarTool(MuseIcons.Transition, "Transition", index > 0, active = c.transition != "cut") { sheet = "transition" },
        )),
        BarTool(MuseIcons.Mask, "Cutout", children = listOf(
            BarTool(MuseIcons.Mask, "Mask", active = c.mask != null) { sheet = "mask" },
            BarTool(MuseIcons.Key, "Remove BG", active = c.key != null) { sheet = "key" },
        )),
        BarTool(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to c.id, "ripple" to magnet); onDone() },
    ), key = c.id, onClose = onDone, open = open)
    when (sheet) {
        "adjust" -> AdjustSheet(c.adjust, onDismiss = { sheet = null }) { ctx.run("studio_set_clip_look", "projectId" to p.id, "clipId" to c.id, *it) }
        "transform" -> TransformSheet(p, c) { sheet = null }
        "crop" -> CropSheet(c.crop, c.id, onDismiss = { sheet = null }) { v -> ctx.run("studio_set_clip_transform", "projectId" to p.id, "clipId" to c.id, "crop" to JsonArray(v.map(::JsonPrimitive))) }
        "speed" -> SpeedSheet(p.id, "clipId" to c.id, c) { sheet = null }
        "transition" -> TransitionSheet(p, c) { sheet = null }
        "mask" -> MaskSheet(p.id, "clipId" to c.id, c.mask, mattesFor(p.layers, null)) { sheet = null }
        "key" -> KeySheet(p.id, "clipId" to c.id, c.key) { sheet = null }
        "effects" -> EffectsSheet(c.effects, { sheet = null }) { ctx.run("studio_set_effects", "projectId" to p.id, "clipId" to c.id, "effects" to fxJson(it)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlayBar(p: VideoProject, l: DesignLayer, playhead: Long, onEditText: (TextLayer) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun update(vararg a: Pair<String, Any?>) = ctx.run("studio_update_layer", "projectId" to p.id, "layerId" to l.id, *a)
    var sheet by remember { mutableStateOf<String?>(null) }
    val t = p.timing[l.id] ?: TimeRange(0, p.durationMs)
    val keys = p.keyframes[l.id].orEmpty()
    var editing by remember(l.id) { mutableStateOf<Long?>(null) }
    val m = minOf(p.width, p.height) * 0.04f
    val place = listOf(Triple("Top", 0.08f, MuseIcons.AlignTop), Triple("Middle", 0.5f, MuseIcons.AlignMiddle), Triple("Bottom", 0.85f, MuseIcons.AlignBottom)).map { (label, f, icon) ->
        BarTool(icon, label) { update("y" to (p.height * f - if (f == 0.5f) l.height / 2 else if (f > 0.5f) l.height else 0f), "x" to (p.width - l.width) / 2) }
    } + if (l is VideoLayer) listOf("Top left" to (m to m), "Top right" to (p.width - l.width - m to m), "Bottom left" to (m to p.height - l.height - m), "Bottom right" to (p.width - l.width - m to p.height - l.height - m))
        .map { (label, xy) -> BarTool(MuseIcons.PictureInPicture, label) { update("x" to xy.first, "y" to xy.second) } } else emptyList()
    val asset = (l as? VideoLayer)?.let { ctx.museApp.muse.assets.get(it.assetId) }
    EditorBar(listOfNotNull(
        if (l is TextLayer) BarTool(MuseIcons.Edit, "Edit") { onEditText(l) } else null,
        if (l is TextLayer) BarTool(MuseIcons.Palette, "Color", panel = { ColorRow(l.color, { update("color" to it) }) }) else null,
        if (l is TextLayer) BarTool(MuseIcons.TextStyle, "Style", active = l.reveal != "none" || l.arc != 0f || l.gradient != null) { sheet = "style" } else null,
        if (l is VideoLayer) BarTool(MuseIcons.Scissors, "Trim", panel = {
            var trim by remember(l) { mutableStateOf(l.trimStartMs.toFloat()..l.trimEndMs.toFloat()) }
            Text("${formatMs(trim.start.toLong())} – ${formatMs(trim.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
            RangeSlider(trim, { trim = it }, valueRange = 0f..(asset?.durationMs ?: l.trimEndMs).toFloat(), onValueChangeFinished = { update("trimStartMs" to trim.start.roundToLong(), "trimEndMs" to trim.endInclusive.roundToLong()) })
        }) else BarTool(MuseIcons.Scissors, "Timing", panel = {
            var range by remember(l.id, t) { mutableStateOf(t.startMs.toFloat()..t.endMs.toFloat()) }
            Text("${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
            RangeSlider(range, { range = it }, valueRange = 0f..maxOf(p.durationMs, t.endMs).toFloat(), onValueChangeFinished = { update("startMs" to range.start.roundToLong(), "endMs" to range.endInclusive.roundToLong()) })
        }),
        if (l is VideoLayer) BarTool(MuseIcons.SkipForward, "Start", panel = { FilterSlider("", t.startMs.toFloat(), 0f..maxOf(1f, p.durationMs.toFloat()), formatMs(t.startMs)) { update("startMs" to it.roundToLong()) } }) else null,
        if (l is VideoLayer) BarTool(MuseIcons.Gauge, "Speed", active = l.speed != 1f || l.ramp != null) { sheet = "speed" } else null,
        if (l is VideoLayer) BarTool(MuseIcons.MusicNote, "Volume", panel = { FilterSlider("", l.volume, 0f..2f, "${(l.volume * 100).roundToInt()}%") { update("volume" to it) } }) else null,
        BarTool(MuseIcons.Move, "Position", children = place + listOfNotNull(
            if (l is VideoLayer) BarTool(MuseIcons.ZoomIn, "Size", panel = {
                FilterSlider("", l.width / p.width, 0.1f..1f, "${(l.width / p.width * 100).roundToInt()}%") { f ->
                    val w = p.width * f; val h = l.height * w / l.width
                    update("x" to l.x + (l.width - w) / 2, "y" to l.y + (l.height - h) / 2, "width" to w, "height" to h)
                }
            }) else null,
            if (l is VideoLayer) BarTool(MuseIcons.Crop, "Crop") { sheet = "crop" } else null,
            if (l is VideoLayer) BarTool(MuseIcons.FrameCorners, if (l.fit == "fill") "Fill" else "Fit") { update("fit" to if (l.fit == "fill") "fit" else "fill") } else null,
        )),
        BarTool(MuseIcons.Diamond, "Animate", active = keys.isNotEmpty(), children = listOf("fade_in" to "Fade in", "slide_up" to "Slide up", "pop" to "Pop", "spin_in" to "Spin in", "fade_out" to "Fade out").map { (anim, label) ->
            BarTool(MuseIcons.Transition, label) { ctx.run("studio_apply_animation", "projectId" to p.id, "layerId" to l.id, "animation" to anim) }
        } + listOf("pulse" to "Pulse", "shake" to "Shake").map { (anim, label) ->
            // on every beat inside the overlay, or once at the playhead
            val inside = p.markers.any { it.atMs in t.startMs until t.endMs }
            BarTool(MuseIcons.Lightning, if (inside) "$label on beats" else label) {
                ctx.run("studio_apply_animation", "projectId" to p.id, "layerId" to l.id, "animation" to anim, *if (inside) arrayOf("atMarkers" to true) else arrayOf("atMs" to (playhead - t.startMs).coerceAtLeast(0)))
            }
        } + listOf(
            BarTool(MuseIcons.Diamond, "Keys", panel = {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val rel = (playhead - t.startMs).coerceIn(0, t.endMs - t.startMs)
                    FilledTonalIconButton({
                        // a new key holds what is shown now, so adding one never makes the overlay jump
                        val now = keyAt(keys, rel) ?: Keyframe(rel)
                        ctx.run("studio_set_keyframe", "projectId" to p.id, "layerId" to l.id, "atMs" to rel, "dx" to now.dx, "dy" to now.dy, "scale" to now.scale, "rotation" to now.rotation, "opacity" to now.opacity)
                        editing = rel
                    }) { Icon(MuseIcons.Add, "Add key at ${formatMs(rel)}") }
                    keys.forEach { k -> AssistChip({ editing = k.atMs }, { Text(formatMs(k.atMs)) }, leadingIcon = { Icon(MuseIcons.Diamond, null, Modifier.size(16.dp)) }) }
                }
            }),
            BarTool(MuseIcons.Close, "None", keys.isNotEmpty()) { ctx.run("studio_clear_keyframes", "projectId" to p.id, "layerId" to l.id) },
        )),
        BarTool(MuseIcons.Star, "Look", children = listOfNotNull(
            BarTool(MuseIcons.Star, "Effects", active = l.effects.isNotEmpty()) { sheet = "effects" },
            BarTool(MuseIcons.Mask, "Mask", active = l.mask != null) { sheet = "mask" },
            if (l is ImageLayer || l is VideoLayer) BarTool(MuseIcons.Key, "Remove BG", active = l.key != null) { sheet = "key" } else null,
        )),
        BarTool(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_layer", "projectId" to p.id, "layerId" to l.id); onDone() },
    ), key = l.id, onClose = onDone)
    keys.firstOrNull { it.atMs == editing }?.let { KeyframeSheet(p, l, it) { editing = null } }
    when (sheet) {
        "effects" -> EffectsSheet(l.effects, { sheet = null }, LAYER_FX) { ctx.run("studio_set_effects", "projectId" to p.id, "layerId" to l.id, "effects" to fxJson(it)) }
        "style" -> if (l is TextLayer) TextStyleSheet(l, onDismiss = { sheet = null }, video = true) { update(*it) }
        "mask" -> MaskSheet(p.id, "layerId" to l.id, l.mask, mattesFor(p.layers, l)) { sheet = null }
        "key" -> KeySheet(p.id, "layerId" to l.id, l.key) { sheet = null }
        "speed" -> if (l is VideoLayer) SpeedSheet(p.id, "layerId" to l.id, l) { sheet = null }
        "crop" -> if (l is VideoLayer) CropSheet(l.crop, l.id, onDismiss = { sheet = null }) { v -> update("crop" to JsonArray(v.map(::JsonPrimitive))) }
    }
}

/** A clip's camera: moves across the whole clip, hits on its beats (or at the playhead), and clearing them. */
@Composable
private fun motionTools(p: VideoProject, target: Pair<String, Any?>, start: Long, length: Long, playhead: Long, animated: Boolean): List<BarTool> {
    val ctx = LocalContext.current
    fun apply(anim: String, vararg extra: Pair<String, Any?>) = ctx.run("studio_apply_animation", "projectId" to p.id, target, "animation" to anim, *extra)
    val beats = p.markers.any { it.atMs - start in 0 until length }
    val at = (playhead - start).coerceIn(0, length - 1)
    return listOf("zoom_in" to "Zoom in", "zoom_out" to "Zoom out", "pan_left" to "Pan left", "pan_right" to "Pan right").map { (k, n) -> BarTool(MuseIcons.ZoomIn, n) { apply(k) } } +
        listOf("pulse" to "Pulse", "shake" to "Shake", "flash" to "Flash").map { (k, n) ->
            BarTool(MuseIcons.Lightning, if (beats) "$n on beats" else n) { if (beats) apply(k, "atMarkers" to true) else apply(k, "atMs" to at) }
        } + BarTool(MuseIcons.Close, "None", animated) { ctx.run("studio_clear_keyframes", "projectId" to p.id, target) }
}

/** Find a song's beats and mark them: from the first music track, else the clip under the playhead. */
@Composable
private fun BeatPanel(p: VideoProject, clip: VideoClip?) {
    val ctx = LocalContext.current
    var sensitivity by remember { mutableFloatStateOf(0.5f) }
    var every by remember { mutableIntStateOf(1) }
    val source = p.audio.firstOrNull()?.id ?: clip?.id
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabeledSlider("Sensitivity ${(sensitivity * 100).roundToInt()}%", sensitivity, 0f..1f) { sensitivity = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(1 to "Every beat", 2 to "Every 2nd", 4 to "Every 4th").forEach { (n, label) -> FilterChip(every == n, { every = n }, { Text(label) }) }
            Spacer(Modifier.weight(1f))
            Button({
                ctx.runSlow("studio_add_marker", "projectId" to p.id, "beatsFrom" to source, "sensitivity" to sensitivity, "every" to every) { ctx.toast("${it.str("beats")} beats marked") }
            }, enabled = source != null) { Text("Find beats") }
        }
    }
}

/** Subtitles: add at the playhead, edit or delete each, import a .srt file, and how they all look. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptionsSheet(p: VideoProject, playhead: Long, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun set(caps: List<Caption>) = ctx.run("studio_set_captions", "projectId" to p.id, "captions" to JsonArray(caps.map { c ->
        kotlinx.serialization.json.buildJsonObject { put("startMs", JsonPrimitive(c.startMs)); put("endMs", JsonPrimitive(c.endMs)); put("text", JsonPrimitive(c.text)) }
    }))
    fun style(vararg a: Pair<String, Any?>) = ctx.run("studio_set_captions", "projectId" to p.id, *a)
    val importSrt = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess { text -> ctx.run("studio_set_captions", "projectId" to p.id, "srt" to text)?.let { ctx.toast("${it.str("captions")} captions imported") } }
            .onFailure { ctx.toast("Could not read the file") }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Captions", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton({ importSrt.launch(arrayOf("*/*")) }) { Text("Import .srt") }
                FilledTonalButton({
                    // 2 s from the playhead, cut short by the next caption
                    val end = minOf(playhead + 2000, p.captions.firstOrNull { it.startMs > playhead }?.startMs ?: Long.MAX_VALUE, p.durationMs.coerceAtLeast(playhead + 500))
                    set(p.captions + Caption(playhead, end, "Caption"))
                }, enabled = p.captions.at(playhead) == null) { Text("Add") }
            }
            if (p.captions.isEmpty()) Text("No captions yet. Add one at the playhead or import a subtitle file.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            p.captions.forEachIndexed { i, c ->
                var text by remember(c) { mutableStateOf(c.text) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatMs(c.startMs)}–${formatMs(c.endMs)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(96.dp))
                    OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true,
                        trailingIcon = { if (text != c.text && text.isNotBlank()) IconButton({ set(p.captions.mapIndexed { j, o -> if (j == i) o.copy(text = text.trim()) else o }) }) { Icon(MuseIcons.Check, "Save") } })
                    IconButton({ set(p.captions.filterIndexed { j, _ -> j != i }) }) { Icon(MuseIcons.Delete, "Delete caption") }
                }
            }
            Text("Look", style = MaterialTheme.typography.titleSmall)
            val st = p.captionStyle
            FilterSlider("Size", st.fontSize, 0.02f..0.1f, "${(st.fontSize * 1000).roundToInt() / 10f}%") { style("fontSize" to it) }
            FilterSlider("Position", st.y, 0.05f..0.95f, "${(st.y * 100).roundToInt()}%") { style("y" to it) }
            ColorRow(st.color, { style("color" to it) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Box behind", Modifier.weight(1f)); Switch(st.box != null, { on -> style(if (on) "box" to "#99000000" else "removeBox" to true) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Outline", Modifier.weight(1f)); Switch(st.outline != null, { on -> style(if (on) "outline" to "#FF000000" else "removeOutline" to true) })
            }
        }
    }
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
private fun AudioBar(p: VideoProject, a: AudioClip, playhead: Long, magnet: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(a.assetId)
    fun update(vararg x: Pair<String, Any?>) = ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to a.id, *x)
    fun shape(vararg x: Pair<String, Any?>) = ctx.run("studio_set_audio", "projectId" to p.id, "clipId" to a.id, *x)
    fun keys(k: List<VolumeKey>) = shape("volumeKeys" to JsonArray(k.map { JsonArray(listOf(JsonPrimitive(it.atMs), JsonPrimitive(it.volume))) }))
    var renamingLane by remember { mutableStateOf(false) }
    var vol by remember(a) { mutableFloatStateOf(a.volume) }
    val maxFade = (a.lengthMs / 2).coerceAtLeast(1).coerceAtMost(10_000).toFloat()
    val t = p.audioTrack(a.track)
    fun lane(vararg x: Pair<String, Any?>) = ctx.run("studio_set_audio_track", "projectId" to p.id, "track" to a.track, *x)
    val gapFrom = p.audio.filter { it.id != a.id && it.startMs < a.startMs }.maxOfOrNull { it.startMs + it.lengthMs } ?: 0L
    val next = p.audio.filter { it.id != a.id && it.startMs > a.startMs }.minByOrNull { it.startMs }
    EditorBar(listOfNotNull(
        BarTool(MuseIcons.Scissors, "Trim", panel = {
            var range by remember(a) { mutableStateOf(a.trimStartMs.toFloat()..a.trimEndMs.toFloat()) }
            Text("${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
            RangeSlider(range, { range = it }, valueRange = 0f..(asset?.durationMs ?: a.trimEndMs).toFloat(), onValueChangeFinished = { update("trimStartMs" to range.start.roundToLong(), "trimEndMs" to range.endInclusive.roundToLong()) })
        }),
        BarTool(MuseIcons.SkipForward, "Start", panel = { FilterSlider("", a.startMs.toFloat(), 0f..maxOf(1f, p.durationMs.toFloat()), formatMs(a.startMs)) { update("startMs" to it.roundToLong()) } }),
        BarTool(MuseIcons.MusicNote, "Volume", children = listOf(
            BarTool(MuseIcons.MusicNote, "Level", panel = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
                    Slider(vol, { vol = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f), onValueChangeFinished = { if (a.volumeKeys.isEmpty()) update("volume" to vol) })
                }
            }),
            BarTool(MuseIcons.ExpandLess, "Fade in", active = a.fadeInMs > 0, panel = { FilterSlider("", a.fadeInMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(a.fadeInMs)) { shape("fadeInMs" to it.roundToLong()) } }),
            BarTool(MuseIcons.ExpandMore, "Fade out", active = a.fadeOutMs > 0, panel = { FilterSlider("", a.fadeOutMs.toFloat().coerceAtMost(maxFade), 0f..maxFade, formatMs(a.fadeOutMs)) { shape("fadeOutMs" to it.roundToLong()) } }),
            BarTool(MuseIcons.Diamond, "Keys", active = a.volumeKeys.isNotEmpty(), panel = {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val at = (playhead - a.startMs).coerceIn(0, a.lengthMs)
                    // a key at the playhead, at the level set above: two or more make a volume line (ducking under a voice, a swell)
                    FilledTonalIconButton({ keys((a.volumeKeys.filter { it.atMs != at } + VolumeKey(at, vol)).sortedBy { it.atMs }) }) { Icon(MuseIcons.Add, "Volume key at ${formatMs(at)}") }
                    a.volumeKeys.forEach { k ->
                        InputChip(false, { keys(a.volumeKeys - k) }, { Text("${formatMs(k.atMs)} · ${(k.volume * 100).roundToInt()}%") },
                            trailingIcon = { Icon(MuseIcons.Close, "Remove key at ${formatMs(k.atMs)}", Modifier.size(16.dp)) })
                    }
                }
            }),
        )),
        BarTool(MuseIcons.Stack, "Lane", children = listOfNotNull(
            BarTool(MuseIcons.Stack, "Move to", panel = {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val lanes = minOf(Limits.MAX_AUDIO_TRACKS, (p.audio.maxOfOrNull { it.track } ?: 0) + 2)
                    for (i in 0 until lanes) FilterChip(a.track == i, { update("track" to i) }, { Text(p.audioTrack(i).name.ifBlank { "${i + 1}" }) })
                }
            }),
            BarTool(MuseIcons.VisibilityOff, "Mute", active = t.muted) { lane("muted" to !t.muted) },
            BarTool(MuseIcons.Visibility, "Solo", active = t.solo) { lane("solo" to !t.solo) },
            BarTool(MuseIcons.TextAa, "Voice", active = t.voice) { lane("voice" to !t.voice) },
            BarTool(MuseIcons.Sliders, "Level", panel = { FilterSlider("", t.volume, 0f..2f, "${(t.volume * 100).roundToInt()}%") { lane("volume" to it) } }),
            // ducking: this lane gets quieter while a voice-over lane plays
            if (!t.voice) BarTool(MuseIcons.ExpandMore, "Duck", active = t.duck > 0, panel = { FilterSlider("", t.duck, 0f..1f, if (t.duck == 0f) "off" else "−${(t.duck * 100).roundToInt()}%") { lane("duck" to it) } }) else null,
            BarTool(MuseIcons.Edit, "Name") { renamingLane = true },
        )),
        if (a.startMs > gapFrom) BarTool(MuseIcons.Magnet, "Close gap") { ctx.run("studio_close_gaps", "projectId" to p.id, "clipId" to a.id) } else null,
        next?.let { n -> minOf(1000L, minOf(a.lengthMs, n.lengthMs) / 2).takeIf { it > 0 }?.let { d ->
            BarTool(MuseIcons.Waveform, "Crossfade") { ctx.run("studio_crossfade_audio", "projectId" to p.id, "fromClipId" to a.id, "toClipId" to n.id, "durationMs" to d) } } },
        BarTool(MuseIcons.Delete, "Delete") { ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to a.id, "ripple" to magnet); onDone() },
    ), key = a.id, onClose = onDone)
    if (renamingLane) TextDialog("Lane name", t.name.ifBlank { "Lane ${a.track + 1}" }, onDismiss = { renamingLane = false }) { lane("name" to it.take(40)); renamingLane = false }
}

@Composable
private fun MarkerBar(p: VideoProject, m: Marker, playhead: Long, onJump: (Long) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun set(vararg x: Pair<String, Any?>) = ctx.run("studio_update_marker", "projectId" to p.id, "markerId" to m.id, *x)
    var renaming by remember { mutableStateOf(false) }
    EditorBar(listOf(
        BarTool(MuseIcons.Edit, "Rename") { renaming = true },
        BarTool(MuseIcons.Palette, "Color", panel = { ColorRow(m.color, { set("color" to it) }) }),
        BarTool(MuseIcons.Move, "Move here", playhead != m.atMs) { set("atMs" to playhead) },
        BarTool(MuseIcons.SkipBack, "Previous", p.markers.any { it.atMs < m.atMs }) { p.markers.last { it.atMs < m.atMs }.let { onJump(it.atMs) } },
        BarTool(MuseIcons.SkipForward, "Next", p.markers.any { it.atMs > m.atMs }) { p.markers.first { it.atMs > m.atMs }.let { onJump(it.atMs) } },
        BarTool(MuseIcons.Delete, "Delete") { set("delete" to true)?.let { onDone() } },
    ), key = m.id, onClose = onDone)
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
