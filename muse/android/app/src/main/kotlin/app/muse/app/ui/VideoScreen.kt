package app.muse.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class Track { CLIP, OVERLAY, AUDIO }
private val DP_PER_SECOND = 40.dp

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
                    when {
                        clip != null -> ClipPanel(project, clip, playhead) { selected = null }
                        layer != null -> OverlayPanel(project, layer, onEditText = { editText = it }) { selected = null }
                        audio != null -> AudioPanel(project, audio) { selected = null }
                        else -> {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip({ picker = AssetKind.CLIP }, { Text("+ Clip") })
                                AssistChip({ addingText = true }, { Text("+ Text") }, enabled = duration > 0)
                                AssistChip({ picker = AssetKind.IMAGE }, { Text("+ Sticker") }, enabled = duration > 0)
                                AssistChip({ picker = AssetKind.AUDIO }, { Text("+ Audio") }, enabled = duration > 0)
                            }
                            Text("Tap a clip, overlay or audio bar to edit it. Drag the slider above to move the playhead.",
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
                    IconButton({ ctx.run("projects_undo", "projectId" to id) }, enabled = canUndo) { Icon(MuseIcons.Undo, "Undo") }
                    IconButton({ ctx.run("projects_redo", "projectId" to id) }, enabled = canRedo) { Icon(MuseIcons.Redo, "Redo") }
                    Box {
                        TextButton(onClick = { exportMenu = true }, enabled = export.state != "running") { Text("Export") }
                        DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                            DropdownMenuItem(text = { Text("MP4 video") }, onClick = {
                                exportMenu = false
                                ctx.run("projects_export", "projectId" to id, "format" to "mp4")
                            })
                            DropdownMenuItem(text = { Text("This frame as PNG") }, onClick = {
                                exportMenu = false
                                ctx.run("projects_export", "projectId" to id, "timeMs" to playhead)?.let { ctx.toast("Saved to ${it.str("savedTo")}") }
                            })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (export.state == "running" && export.projectId == id) {
                LinearProgressIndicator({ export.progress }, Modifier.fillMaxWidth())
                Text("Exporting MP4… ${(export.progress * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Row(Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF2A2B2F)).padding(12.dp), contentAlignment = Alignment.Center) {
                val pl = player
                if (playing && pl != null) AndroidView({ SurfaceView(it) }, Modifier.aspectRatio(project.width.toFloat() / project.height), update = { pl.setVideoSurfaceView(it) })
                else frame?.let { Image(it, "Preview at ${formatMs(playhead)}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                if (project.clips.isEmpty()) Text("Add a clip to start", color = Color.White)
            }
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton({ if (playhead >= duration) playhead = 0; playing = !playing }, enabled = duration > 0, modifier = Modifier.size(48.dp)) {
                    Icon(if (playing) MuseIcons.Pause else MuseIcons.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(28.dp))
                }
                Slider(playhead.toFloat(), { playing = false; playhead = it.roundToLong() }, valueRange = 0f..maxOf(1f, duration.toFloat()), modifier = Modifier.weight(1f))
                Text("${formatMs(playhead)} / ${formatMs(duration)}", style = MaterialTheme.typography.labelMedium)
            }
            Timeline(project, playhead, selected, onSelect = { selected = it })
            if (!wide) BottomTools(4.dp, tools)
            }
            if (wide) SidePanel(4.dp, tools)
            }
        }
    }

    picker?.let { kind ->
        AssetPickerSheet(kind, onDismiss = { picker = null }) { assetId ->
            picker = null
            when (kind) {
                AssetKind.CLIP -> ctx.run("studio_add_video_clip", "projectId" to id, "assetId" to assetId)?.let { selected = Track.CLIP to it.str("clipId") }
                AssetKind.IMAGE -> ctx.run("studio_add_image_layer", "projectId" to id, "assetId" to assetId, "startMs" to playhead,
                    "endMs" to minOf(duration, playhead + 3000).coerceAtLeast(playhead + Limits.MIN_CLIP_MS))?.let { selected = Track.OVERLAY to it.str("layerId") }
                AssetKind.AUDIO -> ctx.run("studio_add_audio_track", "projectId" to id, "assetId" to assetId)?.let { selected = Track.AUDIO to it.str("clipId") }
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

/** Three tracks drawn to scale: clips one after another, overlays and audio at their times. */
@Composable
private fun Timeline(p: VideoProject, playhead: Long, selected: Pair<Track, String>?, onSelect: (Pair<Track, String>?) -> Unit) {
    val total = maxOf(p.durationMs, 5000L)
    val app = LocalContext.current.museApp
    // short videos stretch to fill a wide screen; long ones scroll
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val perSecond = maxOf(DP_PER_SECOND, (maxWidth - 48.dp) / (total / 1000f))
    fun Long.dp(): Dp = perSecond * (this / 1000f)
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.width(total.dp() + 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(20.dp).clickable { onSelect(null) }) {
                for (s in 0..total / 1000) Text("${s}s", Modifier.offset(x = (s * 1000).dp()), style = MaterialTheme.typography.labelSmall)
            }
            TrackRow {
                p.clips.zip(p.clipStarts()).forEach { (c, start) ->
                    val asset = app.muse.assets.get(c.assetId)
                    Bar(start.dp(), c.lengthMs.dp(), asset?.name ?: "missing", Color(0xFF3D5AFE), selected == Track.CLIP to c.id) { onSelect(Track.CLIP to c.id) }
                }
            }
            TrackRow {
                p.layers.forEach { l ->
                    val t = p.timing[l.id] ?: TimeRange(0, p.durationMs)
                    val label = if (l is TextLayer) "T " + l.text.lineSequence().first() else l.name
                    Bar(t.startMs.dp(), (t.endMs - t.startMs).dp(), label, Color(0xFFC43E00), selected == Track.OVERLAY to l.id) { onSelect(Track.OVERLAY to l.id) }
                }
            }
            TrackRow {
                p.audio.forEach { a ->
                    Bar(a.startMs.dp(), a.lengthMs.dp(), "♪ " + (app.muse.assets.get(a.assetId)?.name ?: "missing"), Color(0xFF00695C), selected == Track.AUDIO to a.id) { onSelect(Track.AUDIO to a.id) }
                }
            }
        }
        // playhead
        Box(Modifier.offset(x = playhead.dp()).width(2.dp).height(20.dp + 36.dp * 3 + 12.dp).background(Color(0xFFFF3EA5)))
    }
    }
}

@Composable
private fun TrackRow(content: @Composable BoxScope.() -> Unit) =
    Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), content = content)

@Composable
private fun Bar(x: Dp, w: Dp, label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.offset(x = x).width(maxOf(w, 8.dp)).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(5.dp))
            .background(color)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(5.dp)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
private fun ClipPanel(p: VideoProject, c: VideoClip, playhead: Long, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(c.assetId)
    val index = p.clips.indexOf(c)
    PanelHeader("${asset?.name ?: "Clip"} · ${formatMs(c.lengthMs)}", onDone)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AssistChip({ ctx.run("studio_split_clip", "projectId" to p.id, "clipId" to c.id, "atMs" to playhead) }, { Text("Split at playhead") })
        AssistChip({ ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index - 1) }, { Text("◀ Earlier") }, enabled = index > 0)
        AssistChip({ ctx.run("studio_move_clip", "projectId" to p.id, "clipId" to c.id, "index" to index + 1) }, { Text("Later ▶") }, enabled = index < p.clips.size - 1)
        AssistChip({ ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to c.id); onDone() }, { Text("Delete") })
    }
    var adjusting by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AssistChip({ adjusting = true }, { Text(if (c.adjust == null) "Adjust" else "Adjust (on)") })
        FilterChip(c.transition == "fade", { ctx.run("studio_set_clip_look", "projectId" to p.id, "clipId" to c.id, "transition" to if (c.transition == "fade") "cut" else "fade") },
            { Text("Fade in from previous") }, enabled = index > 0)
    }
    if (adjusting) AdjustSheet(c.adjust, onDismiss = { adjusting = false }) { ctx.run("studio_set_clip_look", "projectId" to p.id, "clipId" to c.id, *it) }
    if (asset?.type == "video") {
        val len = (asset.durationMs ?: c.trimEndMs).toFloat()
        var range by remember(c) { mutableStateOf(c.trimStartMs.toFloat()..c.trimEndMs.toFloat()) }
        Text("Trim ${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
        RangeSlider(range, { range = it }, valueRange = 0f..len, onValueChangeFinished = {
            ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "trimStartMs" to range.start.roundToLong(), "trimEndMs" to range.endInclusive.roundToLong())
        })
        var vol by remember(c) { mutableFloatStateOf(c.volume) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volume ${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
            Slider(vol, { vol = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f), onValueChangeFinished = { ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "volume" to vol) })
        }
    } else {
        var d by remember(c) { mutableFloatStateOf(c.lengthMs / 1000f) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show for %.1f s".format(d), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
            Slider(d, { d = it }, valueRange = 0.5f..15f, modifier = Modifier.weight(1f), onValueChangeFinished = { ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to c.id, "durationMs" to (d * 1000).roundToLong()) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlayPanel(p: VideoProject, l: DesignLayer, onEditText: (TextLayer) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun update(vararg a: Pair<String, Any?>) = ctx.run("studio_update_layer", "projectId" to p.id, "layerId" to l.id, *a)
    PanelHeader(if (l is TextLayer) "Text overlay" else l.name, onDone)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (l is TextLayer) AssistChip({ onEditText(l) }, { Text("Edit text") })
        listOf("Top" to 0.08f, "Middle" to 0.5f, "Bottom" to 0.85f).forEach { (label, f) ->
            AssistChip({ update("y" to (p.height * f - if (f == 0.5f) l.height / 2 else if (f > 0.5f) l.height else 0f), "x" to (p.width - l.width) / 2) }, { Text(label) })
        }
        AssistChip({ ctx.run("studio_delete_layer", "projectId" to p.id, "layerId" to l.id); onDone() }, { Text("Delete") })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Animate", style = MaterialTheme.typography.labelMedium)
        listOf("fade_in" to "Fade in", "slide_up" to "Slide up", "pop" to "Pop", "fade_out" to "Fade out").forEach { (id, label) ->
            AssistChip({ ctx.run("studio_apply_animation", "projectId" to p.id, "layerId" to l.id, "animation" to id) }, { Text(label) })
        }
        AssistChip({ ctx.run("studio_clear_keyframes", "projectId" to p.id, "layerId" to l.id) }, { Text("None") }, enabled = p.keyframes[l.id] != null)
    }
    val t = p.timing[l.id] ?: TimeRange(0, p.durationMs)
    var range by remember(l.id, t) { mutableStateOf(t.startMs.toFloat()..t.endMs.toFloat()) }
    Text("Shown ${formatMs(range.start.toLong())} – ${formatMs(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelMedium)
    RangeSlider(range, { range = it }, valueRange = 0f..maxOf(p.durationMs, t.endMs).toFloat(), onValueChangeFinished = {
        update("startMs" to range.start.roundToLong(), "endMs" to range.endInclusive.roundToLong())
    })
    if (l is TextLayer) ColorRow(l.color, { update("color" to it) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioPanel(p: VideoProject, a: AudioClip, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val asset = ctx.museApp.muse.assets.get(a.assetId)
    fun update(vararg x: Pair<String, Any?>) = ctx.run("studio_trim_clip", "projectId" to p.id, "clipId" to a.id, *x)
    PanelHeader("♪ ${asset?.name ?: "Audio"} · ${formatMs(a.lengthMs)}", onDone)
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
        Text("Volume ${(vol * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(112.dp))
        Slider(vol, { vol = it }, valueRange = 0f..2f, modifier = Modifier.weight(1f), onValueChangeFinished = { update("volume" to vol) })
        TextButton(onClick = { ctx.run("studio_delete_clip", "projectId" to p.id, "clipId" to a.id); onDone() }) { Text("Delete") }
    }
}
