package app.muse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

const val APP_VERSION = "0.1.0"
const val USER = "user"
fun agentActor(session: String) = "agent:$session"
val String.isAgent get() = startsWith("agent:")

class CommandException(message: String) : Exception(message)
fun fail(message: String): Nothing = throw CommandException(message)

/** A tool: one typed operation, callable by the UI and by agents through the same path. */
class Tool(
    val name: String,
    val description: String,
    val readOnly: Boolean,
    val inputSchema: JsonObject,
    val handler: Muse.Ctx.(Args) -> JsonElement,
) {
    val allowedKeys: Set<String> = inputSchema["properties"]!!.jsonObject.keys
    val requiredKeys: List<String> = inputSchema["required"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
}

@Serializable
data class LogEntry(val seq: Long, val time: Long, val actor: String, val tool: String, val ok: Boolean, val projectId: String?, val summary: String)

/**
 * The command API. Holds the open projects, applies tools, records undo history and an operation log,
 * and persists every change before it becomes visible.
 */
class Muse(
    private val store: ProjectStore,
    val assets: AssetStore,
    internal val platform: Platform,
    internal val newId: () -> String = { UUID.randomUUID().toString().replace("-", "").take(12) },
    internal val clock: () -> Long = System::currentTimeMillis,
    /** Brush presets, favourites and materials; in memory unless given a file. */
    val library: BrushLibrary = BrushLibrary(null),
) {
    /** [tx] groups an agent's changes made between begin and end of a transaction. */
    private class Entry(val projectId: String, val tool: String, val actor: String, val before: Project?, val after: Project?, val tx: Tx?)
    internal class Tx(val label: String)

    inner class Ctx(val actor: String) {
        val changed = LinkedHashSet<String>()
        internal var projectId: String? = null
        val muse get() = this@Muse
    }

    private val lock = Any()
    private val projects = LinkedHashMap<String, Project>()
    /** A copy of [projects] made on every change, so screens read without waiting for a slow tool to let go of [lock]. */
    @Volatile private var snapshot: Map<String, Project> = emptyMap()
    private val history = ArrayList<Entry>()
    private val redoStack = ArrayList<Entry>()
    private val log = ArrayDeque<LogEntry>()
    private var seq = 0L
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val openTx = HashMap<String, Tx>()
    /** Projects an agent watches (projects_watch): each change returns a preview. Not saved; a restart forgets it. */
    val watching: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Every change to a project also takes returnPreview: the picture after the change comes back with the result. */
    val tools: List<Tool> = buildTools().map { t ->
        if (t.readOnly || "projectId" !in t.allowedKeys) t
        else Tool(t.name, t.description, false, buildJsonObject {
            t.inputSchema.forEach { (k, v) ->
                if (k == "properties") putJsonObject(k) { v.jsonObject.forEach { (pk, pv) -> put(pk, pv) }; put("returnPreview", sBool("Also return a small picture of the project after this change, to check it without another call. Default false.")) }
                else put(k, v)
            }
        }, t.handler)
    }
    private val toolMap = tools.associateBy { it.name }

    /** Project files that failed to load (corrupt or from a newer version). */
    val unreadableProjects: List<String>

    init {
        store.loadAll().forEach { projects[it.id] = it }
        snapshot = LinkedHashMap(projects)
        unreadableProjects = store.unreadable.toList()
    }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    fun project(id: String): Project? = snapshot[id]
    fun projectList(): List<Project> = snapshot.values.toList()
    fun modifiedAt(projectId: String) = store.modified(projectId)
    fun operationLog(): List<LogEntry> = synchronized(lock) { log.toList() }
    fun canUndo(projectId: String) = synchronized(lock) { history.lastOrNull { it.projectId == projectId }?.before != null }
    fun canRedo(projectId: String) = synchronized(lock) { redoStack.any { it.projectId == projectId } }
    fun canUndoAgent() = synchronized(lock) { history.any { it.actor.isAgent } }

    /**
     * Runs [tool] with [args] for [actor]. Never throws: returns `{ok:true, result, changed}` or
     * `{ok:false, error}`. A failed call changes nothing.
     */
    fun call(tool: String, args: JsonObject = JsonObject(emptyMap()), actor: String = USER): JsonObject {
        val t = toolMap[tool] ?: return error(actor, tool, null, "Unknown tool '$tool'. Call app_get_capabilities for the list.")
        val ctx = Ctx(actor)
        val result = try {
            val unknown = args.keys - t.allowedKeys
            if (unknown.isNotEmpty()) fail("Unknown argument(s) ${unknown.joinToString()}. Allowed: ${t.allowedKeys.joinToString()}.")
            for (r in t.requiredKeys) if (args[r] == null || args[r] is JsonNull) fail("Missing required argument '$r'.")
            // shortcut: one lock for every tool, so the user's taps wait while an agent renders a big export; render outside it if that shows up
            synchronized(lock) { t.handler(ctx, Args(args)) }
        } catch (e: CommandException) {
            return error(actor, tool, ctx.projectId, e.message ?: "failed")
        } catch (e: IOException) {
            return error(actor, tool, ctx.projectId, "Storage error: ${e.message}")
        } catch (e: OutOfMemoryError) {
            // a picture too big for this phone's memory: refuse the call instead of closing the app
            return error(actor, tool, ctx.projectId, "Not enough memory for that. Try a smaller size.")
        } catch (e: Exception) {
            return error(actor, tool, ctx.projectId, "Internal error: ${e.javaClass.simpleName}: ${e.message}")
        }
        if (!t.readOnly) addLog(LogEntry(0, clock(), actor, tool, true, ctx.projectId, summarize(args)))
        if (ctx.changed.isNotEmpty() || !t.readOnly) listeners.forEach { it() }
        // a failed picture never fails the change that already happened
        val want = (args["returnPreview"] as? JsonPrimitive)?.booleanOrNull ?: (!t.readOnly && ctx.projectId?.let { it in watching } == true)
        val shot = if (!want) null
            else ctx.projectId?.let { snapshot[it] }?.let { p -> try { platform.render(p, PREVIEW_SIZE) } catch (e: Exception) { null } }
        return buildJsonObject {
            put("ok", true)
            put("result", result)
            putJsonArray("changed") { ctx.changed.forEach { add(it) } }
            shot?.let { putJsonObject("preview") { put("mimeType", it.mimeType); put("width", it.width); put("height", it.height); put("imageBase64", java.util.Base64.getEncoder().encodeToString(it.bytes)) } }
        }
    }

    private fun error(actor: String, tool: String, projectId: String?, message: String): JsonObject {
        addLog(LogEntry(0, clock(), actor, tool, false, projectId, message.take(160)))
        listeners.forEach { it() }
        return buildJsonObject { put("ok", false); put("error", message) }
    }

    private fun addLog(e: LogEntry) = synchronized(lock) {
        log.addLast(e.copy(seq = ++seq))
        while (log.size > MAX_LOG) log.removeFirst()
    }

    private fun summarize(args: JsonObject) = args.entries.joinToString(", ") { (k, v) ->
        val s = v.toString()
        "$k=" + if (s.length > 40) s.take(37) + "…" else s
    }

    /** Adds restored projects as the user's change (undoable one by one); an id already in use gets a new one. Returns how many were renamed. */
    internal fun addImported(list: List<Project>): Int {
        var renamed = 0
        synchronized(lock) {
            val ctx = Ctx(USER)
            for (p in list) {
                val q = if (p.id !in projects) p else { renamed++; newId().let { id -> when (p) { is DrawingProject -> p.copy(id = id); is DesignProject -> p.copy(id = id); is VideoProject -> p.copy(id = id) } } }
                commit(ctx, "projects_import_bundle", null, q)
            }
        }
        addLog(LogEntry(0, clock(), USER, "projects_import_bundle", true, null, "${list.size} project(s)"))
        listeners.forEach { it() }
        return renamed
    }

    // ------------------------------------------------ used by tool handlers (always under lock)

    internal fun get(id: String): Project = projects[id] ?: fail("No project with id '$id'. Call projects_list.")

    /** Persists [after] (or deletes when null), then records the change. */
    internal fun commit(ctx: Ctx, tool: String, before: Project?, after: Project?) {
        val id = (after ?: before ?: error("nothing to commit")).id
        apply(id, after)
        history += Entry(id, tool, ctx.actor, before, after, openTx[ctx.actor])
        if (history.size > MAX_HISTORY) history.removeAt(0)
        redoStack.removeAll { it.projectId == id }
        ctx.changed += id
        ctx.projectId = id
    }

    private fun apply(id: String, p: Project?) {
        if (p == null) { store.delete(id); projects.remove(id) } else { store.save(p); projects[id] = p }
        snapshot = LinkedHashMap(projects)
    }

    internal fun undo(ctx: Ctx, projectId: String) {
        val e = history.lastOrNull { it.projectId == projectId }
        if (e?.before == null) fail("Nothing to undo in this project.")
        revert(ctx, e)
    }

    internal fun redo(ctx: Ctx, projectId: String) {
        val e = redoStack.lastOrNull { it.projectId == projectId } ?: fail("Nothing to redo in this project.")
        apply(projectId, e.after)
        redoStack.remove(e)
        history += e
        ctx.changed += projectId
        ctx.projectId = projectId
    }

    internal fun beginTransaction(actor: String, label: String) {
        if (!actor.isAgent) fail("Only agents use transactions; the user undoes with projects_undo.")
        if (actor in openTx) fail("A transaction is already open; end it with projects_end_agent_transaction first.")
        openTx[actor] = Tx(label)
    }

    /** Returns false when none was open. */
    fun endTransaction(actor: String): Boolean = synchronized(lock) { openTx.remove(actor) != null }

    /**
     * Reverts the newest agent change, or its whole transaction (newest first), unless someone else
     * changed a touched project since.
     */
    internal fun undoAgent(ctx: Ctx): String {
        val last = history.lastOrNull { it.actor.isAgent } ?: fail("There is no agent change to undo.")
        val group = if (last.tx == null) listOf(last) else history.filter { it.tx === last.tx }
        for (pid in group.map { it.projectId }.toSet()) {
            val since = history.indexOfFirst { it.projectId == pid && it in group }
            if (history.drop(since).any { it.projectId == pid && it !in group })
                fail("Project '$pid' was changed after the agent's edit. Undo those newer changes first with projects_undo.")
        }
        group.asReversed().forEach { revert(ctx, it) }
        openTx.entries.removeIf { it.value === last.tx } // undoing an open transaction closes it
        return if (last.tx == null) "${last.tool} on ${last.projectId} by ${last.actor}" else "'${last.tx.label}' (${group.size} change(s)) by ${last.actor}"
    }

    private fun revert(ctx: Ctx, e: Entry) {
        apply(e.projectId, e.before)
        history.remove(e)
        redoStack += e
        ctx.changed += e.projectId
        ctx.projectId = e.projectId
    }

    companion object {
        const val MAX_HISTORY = 300
        const val MAX_LOG = 300
        const val PREVIEW_SIZE = 768
    }
}
