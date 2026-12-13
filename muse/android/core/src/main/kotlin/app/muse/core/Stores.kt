package app.muse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException

/** Writes [bytes] to [target] through a temp file and a rename, so a crash never leaves half a file. */
internal fun writeAtomically(target: File, bytes: ByteArray) = writeAtomically(target) { it.write(bytes) }

internal fun writeAtomically(target: File, write: (java.io.OutputStream) -> Unit) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, target.name + ".tmp")
    try {
        tmp.outputStream().use { write(it); it.fd.sync() }
    } catch (e: Exception) {
        tmp.delete(); throw e
    }
    if (!tmp.renameTo(target)) {
        // some filesystems refuse to rename over an existing file
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("could not replace $target")
    }
}

/**
 * One JSON file per project: `<dir>/<id>.json`. With [background], saves run on a thread of their own, newest version
 * per project only, so a big drawing does not stall the screen on every stroke; call [flush] when the app goes away.
 * A failed background save is reported to [onError] and retried with the next change to that project.
 */
class ProjectStore(private val dir: File, background: Boolean = false) {
    private val pending = LinkedHashMap<String, Project?>() // null = delete
    private val writer = if (!background) null else java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "muse-save").apply { isDaemon = true } }
    @Volatile var onError: (String) -> Unit = {}

    /** Files that could not be read, so the UI can tell the user instead of silently dropping them. */
    val unreadable = mutableListOf<String>()

    fun loadAll(): List<Project> {
        dir.mkdirs()
        unreadable.clear()
        return dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }.mapNotNull { f ->
            try {
                val p = museJson.decodeFromString(Project.serializer(), f.readText())
                val problem = if (p.formatVersion > FORMAT_VERSION) "made by a newer Muse" else p.sizeProblem()
                if (problem != null) { unreadable += "${f.name} ($problem)"; null } else p
            } catch (e: Exception) {
                unreadable += "${f.name} (${e.message?.take(80)})"
                null
            }
        }
    }

    fun save(p: Project) = write(p.id, p)

    fun delete(id: String) = write(id, null)

    /** Blocks until every save handed to the background thread is on disk. */
    fun flush() { writer?.submit(::drain)?.get() }

    private val edited = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun write(id: String, p: Project?) {
        if (p == null) edited.remove(id) else edited[id] = System.currentTimeMillis()
        if (writer == null) return writeNow(id, p)
        synchronized(pending) { pending[id] = p }
        writer.execute(::drain)
    }

    private fun drain() {
        while (true) {
            val (id, p) = synchronized(pending) { pending.entries.firstOrNull()?.let { e -> pending.remove(e.key); e.key to e.value } } ?: return
            try { writeNow(id, p) } catch (e: Exception) { onError("Muse could not save a project: ${e.message}") }
        }
    }

    private fun writeNow(id: String, p: Project?) {
        if (p == null) File(dir, "$id.json").delete()
        else writeAtomically(File(dir, "$id.json"), museJson.encodeToString(Project.serializer(), p).toByteArray())
    }

    /** When the project was last saved, in ms since the epoch (0 if never). */
    // edits not yet on disk still count as edited now, so Home sorts and labels them right away
    fun modified(id: String) = edited[id] ?: File(dir, "$id.json").lastModified()
}

@Serializable
data class Asset(
    val id: String,
    val name: String,
    val mimeType: String,
    val fileName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val sourceProjectId: String? = null,
    val createdAt: Long,
    /** Video and audio only. */
    val durationMs: Long? = null,
    /** Kept out of the Library lists: a picture a project needs, such as a merged layer. */
    val hidden: Boolean = false,
    /** Set on files shipped with the app ("stickers", "comic", "backgrounds"): the Library lists them under their pack, not with the user's own. */
    val pack: String? = null,
) {
    val type: String get() = mimeType.substringBefore('/')
}

/** A file shipped with the app (an entry of assets/library/index.json), copied into the Library the first time it is wanted. */
@Serializable
data class BundledAsset(val id: String, val name: String, val pack: String, val path: String, val mimeType: String, val width: Int, val height: Int)

/** Imported files and published artwork, with an index of their metadata. Assets are never deleted by tools. */
class AssetStore(private val dir: File) {
    private val index = File(dir, "index.json")
    private val assets = LinkedHashMap<String, Asset>()

    init {
        dir.mkdirs()
        // a damaged index must not stop the app from opening: keep it aside for support and start a new one
        if (index.exists()) try { museJson.decodeFromString(ListSerializer(Asset.serializer()), index.readText()).forEach { assets[it.id] = it } }
        catch (e: Exception) { index.copyTo(File(dir, "index.json.corrupt"), overwrite = true) }
    }

    /** What the Library shows; [all] includes hidden assets (for backups). */
    @Synchronized fun list(all: Boolean = false): List<Asset> = assets.values.filter { all || !it.hidden }
    @Synchronized fun get(id: String): Asset? = assets[id]
    fun file(a: Asset) = File(dir, a.fileName)

    fun add(id: String, name: String, bytes: ByteArray, mimeType: String, width: Int, height: Int, sourceProjectId: String?, now: Long, durationMs: Long? = null, hidden: Boolean = false): Asset =
        add(id, name, mimeType, width, height, sourceProjectId, now, durationMs, hidden) { it.write(bytes) }

    /**
     * Copies in the shipped files the Library does not hold yet (ids are stable, so this runs once per file), with one
     * index write. A file that fails to open is skipped and tried again next time. Returns how many were added.
     */
    fun seed(items: List<BundledAsset>, now: Long, open: (String) -> java.io.InputStream): Int = synchronized(seeding) {
        // the copying runs outside the store's lock: the first run copies ~500 files, and screens read the Library meanwhile
        val copied = synchronized(this) { items.filter { it.id !in assets } }.mapNotNull { b ->
            val file = File(dir, b.id + "." + b.path.substringAfterLast('.'))
            runCatching { writeAtomically(file) { out -> open(b.path).use { it.copyTo(out) } } }.getOrNull()
                ?.let { Asset(b.id, b.name, b.mimeType, file.name, b.width, b.height, file.length(), null, now, pack = b.pack) }
        }
        return synchronized(this) {
            val added = copied.filter { assets.putIfAbsent(it.id, it) == null }
            if (added.isNotEmpty()) writeAtomically(index, museJson.encodeToString(ListSerializer(Asset.serializer()), assets.values.toList()).toByteArray())
            added.size
        }
    }
    private val seeding = Any() // two seeds at once would write the same temp files

    /** Streams the file in (for large videos); [write] fills it. Nothing is indexed if [write] throws. */
    @Synchronized
    fun add(id: String, name: String, mimeType: String, width: Int, height: Int, sourceProjectId: String?, now: Long, durationMs: Long?, hidden: Boolean = false, write: (java.io.OutputStream) -> Unit): Asset {
        val ext = when (mimeType) {
            "image/jpeg" -> "jpg"; "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"
            else -> mimeType.substringAfter('/').filter { it.isLetterOrDigit() }.take(5).ifEmpty { "bin" }
        }
        val file = File(dir, "$id.$ext")
        writeAtomically(file, write)
        val a = Asset(id, name, mimeType, file.name, width, height, file.length(), sourceProjectId, now, durationMs, hidden)
        assets[id] = a
        writeAtomically(index, museJson.encodeToString(ListSerializer(Asset.serializer()), assets.values.toList()).toByteArray())
        return a
    }
}

/** What only the device can do: rasterize and save to the gallery. */
interface Platform {
    class Image(val bytes: ByteArray, val width: Int, val height: Int, val mimeType: String = "image/png")

    /** Renders [project] (or one drawing layer of it; a video at [timeMs]) as [format] png or jpeg, longest side at most [maxSize] px. */
    fun render(project: Project, maxSize: Int, layerId: String? = null, format: String = "png", timeMs: Long = 0): Image

    /** Saves an image where the user can find it (e.g. Pictures/Muse) and says where. */
    fun export(fileName: String, image: Image): String

    /** Queues encoding [project] to MP4 in the background (jobs run one at a time): a video, or a drawing's time-lapse. Progress via [videoExportStatus]. */
    fun startVideoExport(project: Project, fileName: String, resolution: Int? = null, quality: String = "standard"): Unit = fail("Video export is not available on this platform.")

    /** A still of video asset [assetId] at [ms] of its source. */
    fun videoFrame(assetId: String, ms: Long): Pixels = fail("Reading video frames is not available on this platform.")
    /** An audio or video asset's loudness, [PEAKS_PER_SECOND] values a second in 0..1; null when it has no sound. */
    fun audioPeaks(assetId: String): FloatArray? = fail("Reading sound is not available on this platform.")

    fun videoExportStatus(): ExportStatus = ExportStatus("idle")

    /** ARGB pixels (straight alpha), row-major. */
    class Pixels(val px: IntArray, val width: Int, val height: Int)

    /** One drawing layer at full opacity (or, with [layerId] null, every visible layer on transparency), longest side at most [maxSize]. */
    fun pixels(project: DrawingProject, layerId: String?, maxSize: Int): Pixels = fail("Reading pixels is not available on this platform.")

    /** [p] as PNG bytes. */
    fun png(p: Pixels): ByteArray = fail("Saving pictures is not available on this platform.")

    /** [project] as a one-page PDF, the page sized for [dpi] (text and shapes stay sharp vectors where the platform can). */
    fun pdf(project: Project, dpi: Int): ByteArray = fail("PDF export is not available on this platform.")

    /** [p] as JPEG bytes on white (high quality). */
    fun jpeg(p: Pixels): ByteArray = fail("Saving pictures is not available on this platform.")

    /** A PNG or JPEG back to pixels. */
    fun decode(bytes: ByteArray): Pixels = fail("Reading pictures is not available on this platform.")
}

/** state: idle, queued, running, done, failed, cancelled or interrupted. */
@Serializable
data class ExportStatus(val state: String, val progress: Float = 0f, val projectId: String? = null, val savedTo: String? = null, val error: String? = null)
