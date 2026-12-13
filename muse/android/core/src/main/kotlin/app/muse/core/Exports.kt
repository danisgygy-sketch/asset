package app.muse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * One export the user asked for. state: queued, running, done, failed, cancelled, or interrupted (the app closed while
 * it was queued or running). [uri] is where the saved file can be opened, shared or deleted from.
 */
@Serializable
data class ExportJob(
    val id: String, val projectId: String?, val name: String, val fileName: String, val format: String,
    val state: String = "queued", val progress: Float = 0f, val savedTo: String? = null, val uri: String? = null,
    val error: String? = null, val createdAt: Long = 0,
    /** MP4: the output's shorter side in px (null = the project's own size) and standard or high quality (bitrate). */
    val resolution: Int? = null, val quality: String = "standard",
) {
    val finished get() = state in setOf("done", "failed", "cancelled", "interrupted")
    val canRetry get() = state in setOf("failed", "cancelled", "interrupted") && projectId != null
}

/** The export queue and history, newest last, kept in [file]. Jobs run one at a time in the order they were added. */
class ExportQueue(private val file: File?, private val keep: Int = 50) {
    var jobs: List<ExportJob> = file?.takeIf { it.exists() }?.let { f ->
        try { museJson.decodeFromString(ListSerializer(ExportJob.serializer()), f.readText()) } catch (e: Exception) { emptyList() }
    }.orEmpty().map { if (it.state == "queued" || it.state == "running") it.copy(state = "interrupted", error = "Muse closed before the export finished.") else it }
        private set

    @Synchronized fun add(j: ExportJob) = save(jobs + j)
    @Synchronized fun update(id: String, f: (ExportJob) -> ExportJob) = save(jobs.map { if (it.id == id) f(it) else it })
    @Synchronized fun remove(id: String) = save(jobs.filter { it.id != id })
    @Synchronized fun get(id: String) = jobs.firstOrNull { it.id == id }

    /** The next job to run, unless one is already running. */
    @Synchronized fun next() = if (jobs.any { it.state == "running" }) null else jobs.firstOrNull { it.state == "queued" }

    @Synchronized fun retry(id: String) = update(id) { if (it.canRetry) it.copy(state = "queued", progress = 0f, error = null) else it }

    /** Drops the oldest finished jobs past [keep]; the saved files stay. */
    private fun save(list: List<ExportJob>) {
        val extra = list.count { it.finished } - keep
        jobs = if (extra <= 0) list else list.filterIndexed { i, j -> !(j.finished && list.take(i).count { it.finished } < extra) }
        file?.let { f -> writeAtomically(f, museJson.encodeToString(ListSerializer(ExportJob.serializer()), jobs).toByteArray()) }
    }
}
