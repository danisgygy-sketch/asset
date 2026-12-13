package app.muse.core

import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup of every project and asset as one zip, for the user to keep anywhere (Drive, a PC, another phone):
 * muse-bundle.json, projects/<id>.json, assets/index.json and assets/<file>.
 */
object Bundle {
    const val FORMAT = 1
    const val MAX_FILE = 1L shl 30   // 1 GiB per entry
    const val MAX_TOTAL = 8L shl 30  // 8 GiB per backup
    private val NAME = Regex("^(muse-bundle\\.json|library\\.json|assets/index\\.json|projects/[A-Za-z0-9_-]{1,64}\\.json|assets/[A-Za-z0-9_-]{1,64}\\.[A-Za-z0-9]{1,8})$")
    internal fun allowed(name: String) = NAME.matches(name)
    /** Ids become file names, so a backup's ids must be plain (no "../"). */
    internal val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
}

data class ImportResult(val projects: Int, val assets: Int, val renamed: Int)

fun Muse.exportBundle(out: OutputStream) {
    ZipOutputStream(out).use { z ->
        fun put(name: String, write: (OutputStream) -> Unit) { z.putNextEntry(ZipEntry(name)); write(z); z.closeEntry() }
        put("muse-bundle.json") { it.write("""{"format":${Bundle.FORMAT}}""".toByteArray()) }
        projectList().forEach { p -> put("projects/${p.id}.json") { it.write(museJson.encodeToString(Project.serializer(), p).toByteArray()) } }
        // the app's own packs are not backed up: every install has them, under the same ids
        val list = assets.list(all = true).filter { it.pack == null && assets.file(it).exists() }
        put("library.json") { it.write(library.exportJson().toByteArray()) }
        put("assets/index.json") { it.write(museJson.encodeToString(ListSerializer(Asset.serializer()), list).toByteArray()) }
        list.forEach { a -> put("assets/${a.fileName}") { o -> assets.file(a).inputStream().use { it.copyTo(o) } } }
    }
}

/**
 * Restores a backup made by [exportBundle]. The whole zip is unpacked into [scratch] and checked first, so a broken
 * or foreign file changes nothing. Existing projects are never overwritten (a clash gets a new id); assets already
 * in the library are kept as they are.
 */
fun Muse.importBundle(input: InputStream, scratch: File): ImportResult {
    val tmp = File(scratch, "import-${newId()}").apply { mkdirs() }
    try {
        var total = 0L
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                if (!Bundle.allowed(e.name)) fail("Not a Muse backup: unexpected file '${e.name.take(80)}'.")
                val f = File(tmp, e.name).apply { parentFile.mkdirs() }
                f.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        val n = z.read(buf); if (n < 0) break
                        size += n; total += n
                        if (size > Bundle.MAX_FILE || total > Bundle.MAX_TOTAL) fail("The backup is too large.")
                        o.write(buf, 0, n)
                    }
                }
            }
        }
        val marker = File(tmp, "muse-bundle.json").takeIf { it.exists() } ?: fail("Not a Muse backup: muse-bundle.json is missing.")
        val format = Regex("\"format\"\\s*:\\s*(\\d+)").find(marker.readText())?.groupValues?.get(1)?.toInt()
        if (format != Bundle.FORMAT) fail("This backup was made by a newer Muse (format $format). Update the app to restore it.")
        val projects = File(tmp, "projects").listFiles().orEmpty().sortedBy { it.name }.map { f ->
            try { museJson.decodeFromString(Project.serializer(), f.readText()) } catch (e: Exception) { fail("Project ${f.name} in the backup is damaged.") }
        }
        val index = File(tmp, "assets/index.json").takeIf { it.exists() }?.let {
            try { museJson.decodeFromString(ListSerializer(Asset.serializer()), it.readText()) } catch (e: Exception) { fail("The asset list in the backup is damaged.") }
        }.orEmpty()
        projects.firstNotNullOfOrNull { p -> p.sizeProblem()?.let { "Project '${p.name.take(40)}' in the backup is damaged: $it." } }?.let { fail(it) }
        (projects.map { it.id } + index.map { it.id }).firstOrNull { !Bundle.ID.matches(it) }?.let { fail("Not a Muse backup: bad id '${it.take(40)}'.") }
        index.forEach { a -> if (!Bundle.allowed("assets/${a.fileName}") || !File(tmp, "assets/${a.fileName}").isFile) fail("The backup is missing the file of asset '${a.name.take(40)}'.") }

        val lib = File(tmp, "library.json").takeIf { it.exists() }?.readText()?.also { BrushLibrary(null).mergeJson(it) } // checked on a scratch library first

        // everything checked: now change the library
        val added = index.filter { assets.get(it.id) == null }.onEach { a ->
            assets.add(a.id, a.name, a.mimeType, a.width, a.height, a.sourceProjectId, a.createdAt, a.durationMs, a.hidden) { o -> File(tmp, "assets/${a.fileName}").inputStream().use { it.copyTo(o) } }
        }
        lib?.let { library.mergeJson(it) }
        val renamed = addImported(projects)
        return ImportResult(projects.size, added.size, renamed)
    } finally {
        tmp.deleteRecursively()
    }
}
