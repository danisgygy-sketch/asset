package app.muse.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.OverlaySettings
import androidx.media3.common.SpeedParameters
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.StaticOverlaySettings
import kotlin.math.roundToInt
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import app.muse.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.UUID

const val MAX_IMAGE_IMPORT = 30L * 1024 * 1024
const val MAX_FONT_IMPORT = 20L * 1024 * 1024
const val MAX_MEDIA_IMPORT = 1024L * 1024 * 1024

/**
 * Copies a picked image, video or audio file into the Asset Library, reading its size and duration.
 * Throws with a message the user can read.
 */
fun importAsset(context: Context, uri: Uri): Asset {
    val cr = context.contentResolver
    val display = runCatching { cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
    // fonts often arrive as application/octet-stream, so they are told by their first bytes
    val fontMime = cr.openInputStream(uri)?.use { s -> ByteArray(4).let { h -> if (s.read(h) == 4) fontMime(h) else null } }
    val mime = fontMime ?: cr.getType(uri) ?: error("Muse could not tell what kind of file that is.")
    val type = mime.substringBefore('/')
    val name = (display ?: uri.lastPathSegment?.substringAfterLast('/'))?.take(60) ?: type.replaceFirstChar { it.uppercase() }
    val length = cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1
    val app = context.museApp
    val id = UUID.randomUUID().toString().replace("-", "").take(12)
    return when (type) {
        "font" -> {
            if (length > MAX_FONT_IMPORT) error("That font is larger than 20 MB.")
            app.muse.assets.add(id, name.substringBeforeLast('.'), mime, 0, 0, null, System.currentTimeMillis(), null) { out -> cr.openInputStream(uri)!!.use { it.copyTo(out) } }
        }
        "image" -> {
            if (length > MAX_IMAGE_IMPORT) error("That image is larger than 30 MB.")
            // some providers report no size (-1), so the limit is also kept while reading
            val bytes = cr.openInputStream(uri)!!.use { s ->
                val o = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
                while (true) { val n = s.read(buf); if (n < 0) break; o.write(buf, 0, n); if (o.size() > MAX_IMAGE_IMPORT) error("That image is larger than 30 MB.") }
                o.toByteArray()
            }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth <= 0) error("Muse could not read that image.")
            app.muse.assets.add(id, name, bytes, mime, o.outWidth, o.outHeight, null, System.currentTimeMillis())
        }
        "video", "audio" -> {
            if (length > MAX_MEDIA_IMPORT) error("That file is larger than 1 GB.")
            val r = MediaMetadataRetriever()
            val (w, h, ms) = try {
                r.setDataSource(context, uri)
                fun meta(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
                val rotated = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 == 90L
                val (vw, vh) = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) to meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                Triple(if (rotated) vh else vw, if (rotated) vw else vh, meta(MediaMetadataRetriever.METADATA_KEY_DURATION))
            } finally {
                r.release()
            }
            if (ms <= 0) error("Muse could not read the length of that $type.")
            app.muse.assets.add(id, name, mime, w.toInt(), h.toInt(), null, System.currentTimeMillis(), ms) { out ->
                cr.openInputStream(uri)!!.use { it.copyTo(out) }
            }
        }
        else -> error("Muse can import images, videos, audio and fonts (.ttf, .otf), not $mime.")
    }
}

/**
 * Encodes video projects (and drawings' time-lapses) to MP4 with Media3 Transformer and saves them to Movies/Muse. Jobs
 * wait in [queue] and run one at a time; a job can be cancelled, retried after a failure, and its file opened, shared or
 * deleted. A job runs the project as it is when its turn comes.
 */
@OptIn(UnstableApi::class)
class VideoExporter(private val context: Context, private val assets: AssetStore, private val renderer: Renderer, private val load: (String) -> Project?) {
    private val queue = ExportQueue(File(context.filesDir, "exports.json"))
    val jobs = MutableStateFlow(queue.jobs)
    /** The job running now, else the latest one, in the shape the export-status tool reports. */
    val status = MutableStateFlow(statusOf(queue.jobs))
    private val main = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private var runningId: String? = null
    internal var now: () -> Long = System::currentTimeMillis // tests pin the time shown in the list

    private fun statusOf(js: List<ExportJob>) = (js.firstOrNull { it.state == "running" } ?: js.lastOrNull { it.format == "mp4" })
        ?.let { ExportStatus(it.state, it.progress, it.projectId, it.savedTo, it.error) } ?: ExportStatus("idle")

    private fun changed() { jobs.value = queue.jobs; status.value = statusOf(queue.jobs) }
    private fun update(id: String, f: (ExportJob) -> ExportJob) { queue.update(id, f); changed() }

    fun start(p: Project, fileName: String, resolution: Int? = null, quality: String = "standard") {
        if (queue.jobs.any { it.projectId == p.id && !it.finished }) return // already waiting or running: no duplicate video
        queue.add(ExportJob(UUID.randomUUID().toString(), p.id, p.name, fileName, "mp4", createdAt = now(), resolution = resolution, quality = quality))
        changed()
        main.post(::pump)
    }

    /** Lists an image export in the history (it is already saved). */
    fun record(fileName: String, savedTo: String, uri: String?, format: String) {
        queue.add(ExportJob(UUID.randomUUID().toString(), null, fileName.substringBeforeLast('.'), fileName, format, "done", 1f, savedTo, uri, createdAt = now()))
        changed()
    }

    fun cancel(id: String) = main.post {
        if (id == runningId) transformer?.cancel()
        update(id) { if (it.finished) it else it.copy(state = "cancelled") }
        if (id == runningId) { runningId = null; transformer = null; File(context.cacheDir, "export-$id.mp4").delete() }
        pump()
    }

    fun retry(id: String) { queue.retry(id); changed(); main.post(::pump) }

    /** Removes a finished job from the list; with [deleteFile], its saved file too. */
    fun remove(id: String, deleteFile: Boolean) {
        val j = queue.get(id) ?: return
        if (!j.finished) return
        if (deleteFile) j.uri?.let { u -> runCatching { if (u.startsWith("content:")) context.contentResolver.delete(Uri.parse(u), null, null) else File(Uri.parse(u).path!!).delete() } }
        queue.remove(id); changed()
    }

    // on the main thread: Transformer must be built and driven on a thread with a Looper
    private fun pump() {
        if (runningId != null) return
        val j = queue.next() ?: return
        val p = j.projectId?.let(load)
        if (p == null) { update(j.id) { it.copy(state = "failed", error = "The project is gone.") }; return pump() }
        runningId = j.id
        update(j.id) { it.copy(state = "running", progress = 0f, error = null) }
        try {
            run(j.id, p, j.fileName, j.resolution, j.quality)
        } catch (e: Exception) {
            finish(j.id) { it.copy(state = "failed", error = e.message ?: e.javaClass.simpleName) }
        }
    }

    private fun finish(id: String, f: (ExportJob) -> ExportJob) {
        if (runningId != id) return // cancelled meanwhile
        runningId = null; transformer = null
        update(id, f)
        pump()
    }

    private fun run(id: String, p: Project, fileName: String, resolution: Int?, quality: String) {
        val out = File(context.cacheDir, "export-$id.mp4").apply { delete() }
        // the chosen size scales the finished frame (even sides, as encoders need); quality sets bits per pixel
        val (w, h) = resolution?.let { r -> val s = r.toFloat() / minOf(p.width, p.height); (p.width * s / 2).roundToInt() * 2 to (p.height * s / 2).roundToInt() * 2 } ?: (p.width to p.height)
        val size = resolution?.let { Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT) }
        val composition = when (p) {
            is VideoProject -> composition(p, assets, renderer, size)
            is DrawingProject -> timelapse(p, renderer, context.cacheDir, size)
            else -> error("Only videos and drawings export to MP4.")
        }
        val fps = (p as? VideoProject)?.fps ?: 30
        val bitrate = (w.toLong() * h * fps * (if (quality == "high") 0.16 else 0.08)).toLong().coerceIn(1_000_000, 80_000_000).toInt()
        val progress = ProgressHolder()
        val t = Transformer.Builder(context)
            .setEncoderFactory(androidx.media3.transformer.DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(androidx.media3.transformer.VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) {
                    try {
                        val (where, uri) = save(out, fileName)
                        finish(id) { it.copy(state = "done", progress = 1f, savedTo = where, uri = uri) }
                    } catch (e: Exception) {
                        finish(id) { it.copy(state = "failed", error = "Saving failed: ${e.message}") }
                    } finally {
                        out.delete()
                    }
                }

                override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                    out.delete()
                    finish(id) { it.copy(state = "failed", error = "${e.errorCodeName}: ${e.message}") }
                }
            })
            .build()
        transformer = t
        t.start(composition, out.path)
        val poll = object : Runnable {
            override fun run() {
                if (runningId != id) return
                if (t.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) update(id) { it.copy(progress = progress.progress / 100f) }
                main.postDelayed(this, 500)
            }
        }
        main.post(poll)
    }

    /** Where it was saved (for people) and its uri (to open, share or delete it). */
    private fun save(file: File, fileName: String): Pair<String, String> {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Muse")
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("The gallery refused the video.")
            context.contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            return "Movies/Muse/$fileName" to uri.toString()
        }
        // shortcut: before Android 10 the video stays in the app's own Movies folder, upgrade if users on 8/9 need the gallery
        val f = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), fileName)
        file.copyTo(f, overwrite = true)
        return f.path to Uri.fromFile(f).toString()
    }
}

/**
 * An audio clip's loudness over time (fades, volume keys) on 16-bit PCM. The time comes from the frames passed since the
 * last flush plus the flush's position, so a seek in the preview lands on the right gain.
 * shortcut: assumes the position offset counts from the clip's own start; check on a device if fades drift after seeking.
 */
@OptIn(UnstableApi::class)
private class GainEnvelope(private val gain: (Long) -> Float) : androidx.media3.common.audio.BaseAudioProcessor() {
    private var startUs = 0L
    private var frames = 0L
    override fun onConfigure(f: androidx.media3.common.audio.AudioProcessor.AudioFormat) =
        if (f.encoding == C.ENCODING_PCM_16BIT) f else throw androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException(f)
    override fun onFlush(m: androidx.media3.common.audio.AudioProcessor.StreamMetadata) { startUs = maxOf(0, m.positionOffsetUs); frames = 0 }
    override fun queueInput(input: java.nio.ByteBuffer) {
        val ch = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val out = replaceOutputBuffer(input.remaining())
        input.order(java.nio.ByteOrder.nativeOrder())
        while (input.remaining() >= 2 * ch) {
            val g = gain((startUs / 1000) + frames * 1000 / rate)
            repeat(ch) { out.putShort((input.short * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()) }
            frames++
        }
        input.position(input.limit())
        out.flip()
    }
}

private fun volume(v: Float) = if (v == 1f) null else ChannelMixingAudioProcessor().apply {
    for (n in 1..2) putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(n, n).scaleBy(v))
}

/** The Media3 composition of a video project; export and live preview both use it, so they cannot disagree. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
fun composition(p: VideoProject, assets: AssetStore, renderer: Renderer, size: Presentation? = null): Composition {
    fun source(assetId: String): Pair<Asset, Uri> {
        val a = assets.get(assetId) ?: error("A clip's file is missing from the Asset Library.")
        return a to Uri.fromFile(assets.file(a))
    }
    fun clipped(uri: Uri, from: Long, to: Long) = MediaItem.Builder().setUri(uri).setClippingConfiguration(
        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(to).build()
    ).build()
    val starts = p.clipStarts()
    // overlapping transitions need both clips at once: then clips alternate between two tracks (even on top)
    val twoTracks = p.clips.indices.any { p.overlapMs(it) > 0 }
    val clips = p.clips.mapIndexed { i, c ->
        val (a, uri) = source(c.assetId)
        val item = if (a.type == "image") MediaItem.Builder().setUri(uri).setImageDurationMs(c.lengthMs).build() else clipped(uri, c.trimStartMs, c.trimEndMs)
        // crop, fit or fill the frame, key and shape mask (on the clip's own picture, so they move with it), then the clip's
        // own move/scale/turn, its colour, effects, a track matte (where the matte sits on screen) and the transition
        val video = listOfNotNull(crop(c.crop), Presentation.createForWidthAndHeight(p.width, p.height, layout(c.fit)), keyEffect(c.key), maskEffect(c.mask),
            if (c.placed) placement(c, p.width, p.height) else null, colorMatrix(c.adjust)?.let { m -> val g = glMatrix(m); RgbMatrix { _, _ -> g } }) +
            fxEffects(c.effects, p.width, p.height) + camera(p, i) +
            listOfNotNull(c.mask?.takeIf { it.source != null }?.let { m -> matteEffect(renderer, p, m, minOf(p.width, p.height).toFloat()) { floatArrayOf(0f, 0f, 1f, 1f) } },
                if (twoTracks) transitionEffect(p, i, i % 2 == 0) else null)
        EditedMediaItem.Builder(item)
            // the preview player needs the source's full length (export finds it alone); images take it from setImageDurationMs
            .apply { if (a.type == "image") setFrameRate(p.fps) else setDurationUs((a.durationMs ?: c.trimEndMs).coerceAtLeast(1) * 1000) }
            .apply { if (a.type != "image" && (c.speed != 1f || c.ramp != null)) setSpeed(SpeedParameters(speedOf(c), c.keepPitch)) }
            .setEffects(Effects(listOfNotNull(if (c.shaped) GainEnvelope(c::gainAt) else volume(c.volume)), video))
            .build()
    }
    // picture-in-picture: one sequence per video layer, topmost first (the compositor draws input 0 on top), each as long
    // as the main track with gaps around the layer's window; outside its window the layer is made invisible
    val total = p.durationMs
    val pips = p.layers.filterIsInstance<VideoLayer>().filter { it.visible && (p.timing[it.id]?.startMs ?: 0) < total }.reversed()
    val pipSequences = pips.map { v ->
        val (a, uri) = source(v.assetId)
        val start = p.timing[v.id]?.startMs ?: 0L
        val play = minOf(v.lengthMs, total - start)
        val item = EditedMediaItem.Builder(clipped(uri, v.trimStartMs, v.trimStartMs + v.sourceAt(play)))
            .setDurationUs((a.durationMs ?: v.trimEndMs).coerceAtLeast(1) * 1000)
            .apply { if (v.speed != 1f || v.ramp != null) setSpeed(SpeedParameters(speedOf(v), v.keepPitch)) }
            .setEffects(Effects(listOfNotNull(volume(v.volume)), listOfNotNull(crop(v.crop),
                Presentation.createForWidthAndHeight(maxOf(2, v.width.roundToInt()), maxOf(2, v.height.roundToInt()), layout(v.fit)), keyEffect(v.key)) +
                fxEffects(v.effects, maxOf(2, v.width.roundToInt()), maxOf(2, v.height.roundToInt())) + listOfNotNull(maskEffect(v.mask),
                    // shortcut: the matte is read through the layer's box as keyframes move it, but its turn is ignored; rotate the lookup if users turn matted PiPs
                    v.mask?.takeIf { it.source != null }?.let { m -> matteEffect(renderer, p, m, minOf(v.width, v.height)) { us ->
                        val b = p.animated(v, us / 1000); floatArrayOf(b.x / p.width, b.y / p.height, b.width / p.width, b.height / p.height)
                    } })))
            .build()
        EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
            .apply { if (start > 0) addGap(start * 1000) }
            .addItem(item)
            .apply { (total - start - play).takeIf { it > 0 }?.let { addGap(it * 1000) } }
            .build()
    }
    // audio and video together, so images and silent clips still get a (silent) audio track
    val sequences = pipSequences.toMutableList()
    if (!twoTracks) sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)).addItems(clips).build()
    else for (k in 0..1) sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)).apply {
        var at = 0L
        clips.forEachIndexed { i, item ->
            if (i % 2 != k) return@forEachIndexed
            if (starts[i] > at) addGap((starts[i] - at) * 1000)
            addItem(item); at = starts[i] + p.clips[i].lengthMs
        }
        if (total > at) addGap((total - at) * 1000)
    }.build()
    val voices = p.voiceSpans()
    p.audio.forEach { ac ->
        val (a, uri) = source(ac.assetId)
        sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            .apply { if (ac.startMs > 0) addGap(ac.startMs * 1000) }
            .addItem(EditedMediaItem.Builder(clipped(uri, ac.trimStartMs, ac.trimEndMs)).setRemoveVideo(true).setDurationUs((a.durationMs ?: ac.trimEndMs).coerceAtLeast(1) * 1000).setEffects(Effects(listOfNotNull(
                // the clip's own shape times its lane's volume, mute, solo and ducking (timeline time)
                if (ac.shaped || !p.trackSteady(ac.track)) GainEnvelope { ms -> ac.gainAt(ms) * p.trackGain(ac.track, ac.startMs + ms, voices) }
                else volume(ac.volume * p.trackGain(ac.track, ac.startMs, voices))), emptyList())).build())
            .build()
    }
    return Composition.Builder(sequences)
        .apply { if (pips.isNotEmpty() || twoTracks) setVideoCompositorSettings(Tracks(p, pips, twoTracks)) }
        .setEffects(Effects(emptyList(), listOfNotNull(clipFades(p), OverlayEffect(listOf(Overlays(p, renderer))), size)))
        .build()
}

@OptIn(UnstableApi::class)
private fun layout(fit: String) = if (fit == "fill") Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT

/** Media3's crop works in normalised device coordinates (-1..1, y up). */
@OptIn(UnstableApi::class)
private fun crop(c: List<Float>?) = c?.let { (l, t, r, b) -> Crop(-1 + 2 * l, 1 - 2 * r, -1 + 2 * b, 1 - 2 * t) }

/** A clip's move, scale and clockwise turn in a [w]×[h] frame, done in pixels so turning does not skew a non-square frame. */
@OptIn(UnstableApi::class)
internal fun placement(c: VideoClip, w: Int, h: Int): MatrixTransformation {
    val m = android.graphics.Matrix().apply {
        setScale(w / 2f, -h / 2f) // NDC (y up) to pixels around the centre (y down)
        postScale(c.scale, c.scale); postRotate(c.rotation); postTranslate(c.x, c.y)
        postScale(2f / w, -2f / h)
    }
    return MatrixTransformation { m }
}

/**
 * Clip [i]'s camera keys (zoom, pan, turn, then dim and flash) as Media3 effects; none without keys. Times are timeline
 * time, as the transition shader reads them.
 */
@OptIn(UnstableApi::class)
internal fun camera(p: VideoProject, i: Int): List<androidx.media3.effect.GlEffect> {
    val c = p.clips[i]
    if (c.keys.isEmpty()) return emptyList()
    val (w, h) = p.width.toFloat() to p.height.toFloat()
    fun at(us: Long) = keyAt(c.keys, us / 1000 - p.clipStarts()[i]) ?: Keyframe(0)
    val move = MatrixTransformation { us ->
        val k = at(us)
        android.graphics.Matrix().apply {
            setScale(w / 2, -h / 2); postScale(k.scale, k.scale); postRotate(k.rotation); postTranslate(k.dx, k.dy); postScale(2 / w, -2 / h)
        }
    }
    val light = RgbMatrix { us, _ ->
        val k = at(us)
        val g = k.opacity * (1 - k.flash)
        // rgb · opacity, mixed toward white by flash; the offsets ride on alpha (1 for video)
        floatArrayOf(g, 0f, 0f, 0f, 0f, g, 0f, 0f, 0f, 0f, g, 0f, k.flash, k.flash, k.flash, 1f)
    }
    return if (c.keys.any { it.opacity != 1f || it.flash != 0f }) listOf(move, light) else listOf(move)
}

/** A speed (or speed curve) as Media3 wants it: one speed per [SPEED_STEP_MS] of source, as [Timed] computes lengths. */
@OptIn(UnstableApi::class)
internal fun speedOf(t: Timed) = object : SpeedProvider {
    override fun getSpeed(timeUs: Long) = t.speedAt(timeUs / 1000)
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
        if (t.ramp == null) return C.TIME_UNSET
        val next = (timeUs / 1000 / SPEED_STEP_MS + 1) * SPEED_STEP_MS * 1000
        return if (next >= t.spanMs * 1000) C.TIME_UNSET else next
    }
}

/** Where each picture-in-picture track shows at each moment (keyframes included); hidden outside its window. */
@OptIn(UnstableApi::class)
internal class Tracks(private val p: VideoProject, private val pips: List<VideoLayer>, private val twoTracks: Boolean = false) : VideoCompositorSettings {
    private val starts = p.clipStarts()
    override fun getOutputSize(inputSizes: List<Size>) = Size(p.width, p.height)
    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val ms = presentationTimeUs / 1000
        val v = pips.getOrNull(inputId) ?: run {
            // the main track; split in two, each half is see-through where it has no clip (its gaps)
            val k = inputId - pips.size
            val shows = !twoTracks || p.clips.indices.any { i -> i % 2 == k && ms >= starts[i] && ms < starts[i] + p.clips[i].lengthMs }
            return if (shows) StaticOverlaySettings.Builder().build() else StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        }
        val t = p.timing[v.id]
        if (t == null || ms !in t.startMs until t.endMs) return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        val a = p.animated(v, ms)
        val (cx, cy) = a.x + a.width / 2 to a.y + a.height / 2
        return StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(cx / p.width * 2 - 1, 1 - cy / p.height * 2)
            .setScale(a.width / v.width, a.height / v.height)
            .setRotationDegrees(-a.rotation) // Media3 turns counter-clockwise
            .setAlphaScale(a.opacity * p.fadeAt(p.clipIndexAt(ms), ms - p.clipStartAt(ms)))
            .build()
    }
}

/** A 4×5 row-major colour matrix as Media3's 4×4 column-major one; the offsets ride on alpha (1 for video). */
private fun glMatrix(m: FloatArray) = FloatArray(16).apply { for (r in 0..3) { for (c in 0..3) this[c * 4 + r] = if (c == 3) m[r * 5 + 4] else m[r * 5 + c] }; this[15] = 1f }

/** Fades through black between clips, applied before the overlays; null when no clip fades. */
@OptIn(UnstableApi::class)
private fun clipFades(p: VideoProject): RgbMatrix? {
    if (p.clips.none { it.transition == "fade" }) return null
    val identity = FloatArray(16).apply { this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f }
    return RgbMatrix { us, _ ->
        // composition time, like the overlays; shortcut: assumes Media3 passes timeline time here, check on a device
        val ms = us / 1000
        val i = p.clipIndexAt(ms).takeIf { it >= 0 } ?: return@RgbMatrix identity
        colorMatrix(null, p.fadeAt(i, ms - p.clipStartAt(ms)))?.let(::glMatrix) ?: identity
    }
}

/** Draws a video's overlays for each output frame; re-renders only when what is visible changes (a new overlay, or an animation step). */
@OptIn(UnstableApi::class)
private class Overlays(private val p: VideoProject, private val renderer: Renderer) : BitmapOverlay() {
    private var key: Pair<List<DesignLayer>, Long>? = null
    private var bitmap: Bitmap? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val ms = presentationTimeUs / 1000
        val visible = renderer.overlaysAt(p, ms).filter { it !is VideoLayer } // the compositor draws those
        // a glitch changes look every few frames, so then the time is part of what the bitmap shows; a new caption too
        val k = (visible + listOfNotNull(p.captions.at(ms)?.let { TextLayer("caption", "", 0f, 0f, 1f, 1f, it.text + it.startMs) })) to
            if (visible.any { it.effects.animated() }) ms / GLITCH_STEP_MS else -1L
        if (k != key || bitmap == null) {
            bitmap = renderer.overlayBitmap(p, ms)
            key = k
        }
        return bitmap!!
    }
}

/**
 * A drawing's time-lapse: a blank still of the canvas carries an overlay that paints the strokes in the order they were
 * made, then holds the finished picture for 2 s.
 */
@OptIn(UnstableApi::class)
fun timelapse(p: DrawingProject, renderer: Renderer, dir: File, size: Presentation? = null): Composition {
    // encoders want even sizes, and phones rarely encode past 1920
    val s = minOf(1f, 1920f / maxOf(p.width, p.height))
    val (w, h) = ((p.width * s).toInt() / 2 * 2).coerceAtLeast(2) to ((p.height * s).toInt() / 2 * 2).coerceAtLeast(2)
    val still = File(dir, "timelapse-${p.id}.png").apply {
        outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    val total = timelapseMs(p)
    val item = MediaItem.Builder().setUri(Uri.fromFile(still)).setImageDurationMs(total).build()
    val edited = EditedMediaItem.Builder(item).setFrameRate(30)
        .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT), OverlayEffect(listOf(Growth(p, renderer, total - 2000, maxOf(w, h)))))))
        .build()
    return Composition.Builder(EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItem(edited).build())
        .apply { size?.let { setEffects(Effects(emptyList(), listOf(it))) } }.build()
}

/** The drawing after as many strokes as fit [playMs] by this frame; re-rendered only when that count changes. */
@OptIn(UnstableApi::class)
private class Growth(private val p: DrawingProject, private val renderer: Renderer, private val playMs: Long, private val size: Int) : BitmapOverlay() {
    private val strokes = p.layers.sumOf { it.strokes.size }
    private var shown = -1
    private var bitmap: Bitmap? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val n = (presentationTimeUs / 1000 * strokes / playMs.coerceAtLeast(1)).toInt().coerceAtMost(strokes)
        if (n != shown || bitmap == null) {
            // shortcut: each step renders the whole drawing; fine for a few hundred strokes, make it incremental if long drawings export slowly
            bitmap = renderer.bitmap(p.upTo(n), size)
            shown = n
        }
        return bitmap!!
    }
}
