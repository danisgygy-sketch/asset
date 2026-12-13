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
import androidx.media3.common.util.UnstableApi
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
            val bytes = cr.openInputStream(uri)!!.use { it.readBytes() }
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

/** Encodes video projects to MP4 with Media3 Transformer, one at a time, and saves them to Movies/Muse. */
@OptIn(UnstableApi::class)
class VideoExporter(private val context: Context, private val assets: AssetStore, private val renderer: Renderer) {
    val status = MutableStateFlow(ExportStatus("idle"))
    private val main = Handler(Looper.getMainLooper())

    fun start(p: Project, fileName: String) {
        status.value = ExportStatus("running", 0f, p.id)
        // Transformer must be built and driven on a thread with a Looper
        main.post {
            try {
                run(p, fileName)
            } catch (e: Exception) {
                status.value = ExportStatus("failed", 0f, p.id, error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun run(p: Project, fileName: String) {
        val out = File(context.cacheDir, "export-${p.id}.mp4").apply { delete() }
        val composition = when (p) {
            is VideoProject -> composition(p, assets, renderer)
            is DrawingProject -> timelapse(p, renderer, context.cacheDir)
            else -> error("Only videos and drawings export to MP4.")
        }
        val progress = ProgressHolder()
        lateinit var transformer: Transformer
        val poll = object : Runnable {
            override fun run() {
                if (status.value.state != "running") return
                if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) status.value = status.value.copy(progress = progress.progress / 100f)
                main.postDelayed(this, 500)
            }
        }
        transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) {
                    status.value = try {
                        ExportStatus("done", 1f, p.id, savedTo = save(out, fileName))
                    } catch (e: Exception) {
                        ExportStatus("failed", 1f, p.id, error = "Saving failed: ${e.message}")
                    } finally {
                        out.delete()
                    }
                }

                override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                    out.delete()
                    status.value = ExportStatus("failed", 0f, p.id, error = "${e.errorCodeName}: ${e.message}")
                }
            })
            .build()
        transformer.start(composition, out.path)
        main.post(poll)
    }

    private fun save(file: File, fileName: String): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Muse")
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("The gallery refused the video.")
            context.contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            return "Movies/Muse/$fileName"
        }
        // shortcut: before Android 10 the video stays in the app's own Movies folder, upgrade if users on 8/9 need the gallery
        val f = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), fileName)
        file.copyTo(f, overwrite = true)
        return f.path
    }
}

private fun volume(v: Float) = if (v == 1f) null else ChannelMixingAudioProcessor().apply {
    for (n in 1..2) putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(n, n).scaleBy(v))
}

/** The Media3 composition of a video project; export and live preview both use it, so they cannot disagree. */
@OptIn(UnstableApi::class)
fun composition(p: VideoProject, assets: AssetStore, renderer: Renderer): Composition {
    fun source(assetId: String): Pair<Asset, Uri> {
        val a = assets.get(assetId) ?: error("A clip's file is missing from the Asset Library.")
        return a to Uri.fromFile(assets.file(a))
    }
    val fit = Presentation.createForWidthAndHeight(p.width, p.height, Presentation.LAYOUT_SCALE_TO_FIT)
    val clips = p.clips.map { c ->
        val (a, uri) = source(c.assetId)
        val item = if (a.type == "image") MediaItem.Builder().setUri(uri).setImageDurationMs(c.lengthMs).build()
        else MediaItem.Builder().setUri(uri).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.trimStartMs).setEndPositionMs(c.trimEndMs).build()
        ).build()
        EditedMediaItem.Builder(item)
            // the preview player needs the source's full length (export finds it alone); images take it from setImageDurationMs
            .apply { if (a.type == "image") setFrameRate(p.fps) else setDurationUs((a.durationMs ?: c.trimEndMs).coerceAtLeast(1) * 1000) }
            .setEffects(Effects(listOfNotNull(volume(c.volume)), listOf(fit)))
            .build()
    }
    // audio and video together, so images and silent clips still get a (silent) audio track
    val sequences = mutableListOf(EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)).addItems(clips).build())
    p.audio.forEach { ac ->
        val (a, uri) = source(ac.assetId)
        val item = MediaItem.Builder().setUri(uri).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(ac.trimStartMs).setEndPositionMs(ac.trimEndMs).build()
        ).build()
        sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            .apply { if (ac.startMs > 0) addGap(ac.startMs * 1000) }
            .addItem(EditedMediaItem.Builder(item).setRemoveVideo(true).setDurationUs((a.durationMs ?: ac.trimEndMs).coerceAtLeast(1) * 1000).setEffects(Effects(listOfNotNull(volume(ac.volume)), emptyList())).build())
            .build()
    }
    return Composition.Builder(sequences)
        .setEffects(Effects(emptyList(), listOfNotNull(clipLook(p), OverlayEffect(listOf(Overlays(p, renderer))))))
        .build()
}

/** Clip color adjustments and fades, applied before the overlays; null when no clip has any. */
@OptIn(UnstableApi::class)
private fun clipLook(p: VideoProject): RgbMatrix? {
    if (p.clips.none { it.adjust != null || it.transition == "fade" }) return null
    val starts = p.clipStarts()
    val identity = FloatArray(16).apply { this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f }
    return RgbMatrix { us, _ ->
        // composition time, like the overlays; shortcut: assumes Media3 passes timeline time here, check on a device
        val ms = us / 1000
        val i = starts.indices.lastOrNull { starts[it] <= ms } ?: return@RgbMatrix identity
        val m = colorMatrix(p.clips[i].adjust, p.fadeAt(i, ms - starts[i])) ?: return@RgbMatrix identity
        // 4×5 row-major to Media3's 4×4 column-major; the offsets ride on alpha (1 for video)
        FloatArray(16).apply { for (r in 0..3) { for (c in 0..3) this[c * 4 + r] = if (c == 3) m[r * 5 + 4] else m[r * 5 + c] }; this[15] = 1f }
    }
}

/** Draws a video's overlays for each output frame; re-renders only when what is visible changes (a new overlay, or an animation step). */
@OptIn(UnstableApi::class)
private class Overlays(private val p: VideoProject, private val renderer: Renderer) : BitmapOverlay() {
    private var key: List<DesignLayer>? = null
    private var bitmap: Bitmap? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val visible = renderer.overlaysAt(p, presentationTimeUs / 1000)
        if (visible != key || bitmap == null) {
            bitmap = renderer.bitmap(DesignProject(p.id, p.name, p.width, p.height, "#00000000", visible), maxOf(p.width, p.height))
            key = visible
        }
        return bitmap!!
    }
}

/**
 * A drawing's time-lapse: a blank still of the canvas carries an overlay that paints the strokes in the order they were
 * made, then holds the finished picture for 2 s.
 */
@OptIn(UnstableApi::class)
fun timelapse(p: DrawingProject, renderer: Renderer, dir: File): Composition {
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
    return Composition.Builder(EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItem(edited).build()).build()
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
