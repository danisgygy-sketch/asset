package app.muse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException

/** Writes [bytes] to [target] through a temp file and a rename, so a crash never leaves half a file. */
internal fun writeAtomically(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, target.name + ".tmp")
    tmp.outputStream().use { it.write(bytes); it.fd.sync() }
    if (!tmp.renameTo(target)) {
        // some filesystems refuse to rename over an existing file
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("could not replace $target")
    }
}

/** One JSON file per project: `<dir>/<id>.json`. */
class ProjectStore(private val dir: File) {
    /** Files that could not be read, so the UI can tell the user instead of silently dropping them. */
    val unreadable = mutableListOf<String>()

    fun loadAll(): List<Project> {
        dir.mkdirs()
        unreadable.clear()
        return dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }.mapNotNull { f ->
            try {
                val p = museJson.decodeFromString(Project.serializer(), f.readText())
                if (p.formatVersion > FORMAT_VERSION) { unreadable += "${f.name} (made by a newer Muse)"; null } else p
            } catch (e: Exception) {
                unreadable += "${f.name} (${e.message?.take(80)})"
                null
            }
        }
    }

    fun save(p: Project) = writeAtomically(File(dir, "${p.id}.json"), museJson.encodeToString(Project.serializer(), p).toByteArray())

    fun delete(id: String) { File(dir, "$id.json").delete() }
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
) {
    val type: String get() = mimeType.substringBefore('/')
}

/** Imported files and published artwork, with an index of their metadata. Assets are never deleted by tools. */
class AssetStore(private val dir: File) {
    private val index = File(dir, "index.json")
    private val assets = LinkedHashMap<String, Asset>()

    init {
        dir.mkdirs()
        if (index.exists()) museJson.decodeFromString(ListSerializer(Asset.serializer()), index.readText()).forEach { assets[it.id] = it }
    }

    @Synchronized fun list(): List<Asset> = assets.values.toList()
    @Synchronized fun get(id: String): Asset? = assets[id]
    fun file(a: Asset) = File(dir, a.fileName)

    @Synchronized
    fun add(id: String, name: String, bytes: ByteArray, mimeType: String, width: Int, height: Int, sourceProjectId: String?, now: Long): Asset {
        val ext = when (mimeType) { "image/png" -> "png"; "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "bin" }
        val a = Asset(id, name, mimeType, "$id.$ext", width, height, bytes.size.toLong(), sourceProjectId, now)
        writeAtomically(File(dir, a.fileName), bytes)
        assets[id] = a
        writeAtomically(index, museJson.encodeToString(ListSerializer(Asset.serializer()), assets.values.toList()).toByteArray())
        return a
    }
}

/** What only the device can do: rasterize and save to the gallery. */
interface Platform {
    class Image(val bytes: ByteArray, val width: Int, val height: Int, val mimeType: String = "image/png")

    /** Renders [project] (or one drawing layer of it) as [format] png or jpeg, longest side at most [maxSize] px. */
    fun render(project: Project, maxSize: Int, layerId: String? = null, format: String = "png"): Image

    /** Saves an image where the user can find it (e.g. Pictures/Muse) and says where. */
    fun export(fileName: String, image: Image): String
}
