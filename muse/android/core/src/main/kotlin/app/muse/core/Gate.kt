package app.muse.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import java.util.concurrent.locks.ReentrantReadWriteLock

/** What a call touches, which decides what it may run alongside. */
sealed interface Scope {
    /** Reads only: it runs at once, beside anything. */
    data object Free : Scope
    /** Changes one project: it runs beside changes to other projects and waits only for the one before it on this project. */
    data class Project(val id: String) : Scope
    /** Changes more than one project, or something with no project: it runs alone. */
    data object World : Scope
}

/**
 * Lets calls run at the same time where that is safe: reads never wait, changes to different projects run side by side,
 * and two changes to the same project take turns, so neither is lost. A [patient] caller (an agent, or the app's own
 * background queue) waits its turn; an impatient one (a tap on the screen) gives up after [userWaitMs] instead of
 * freezing the screen while a slow change runs.
 */
class Gate(private val userWaitMs: Long = 300) {
    private val world = ReentrantReadWriteLock()
    private val projects = ConcurrentHashMap<String, ReentrantLock>()

    fun <T> run(scope: Scope, patient: Boolean, body: () -> T): T = when (scope) {
        Scope.Free -> body()
        Scope.World -> {
            // a read lock cannot become a write lock: a change that must run alone cannot start inside one on a single project
            if (world.readHoldCount > 0 && !world.isWriteLockedByCurrentThread) fail("This change touches more than one project; run it on its own, not inside a batch on one project.")
            hold(world.writeLock(), patient) { body() }
        }
        is Scope.Project -> hold(world.readLock(), patient) {
            hold(projects.computeIfAbsent(scope.id) { ReentrantLock() }, patient) { body() }
        }
    }

    /** Whether this thread may change project [id] now: it holds that project, or everything. */
    fun mayChange(id: String) = world.isWriteLockedByCurrentThread || projects[id]?.isHeldByCurrentThread == true

    private inline fun <T> hold(lock: java.util.concurrent.locks.Lock, patient: Boolean, body: () -> T): T {
        if (patient) lock.lock()
        else if (!lock.tryLock(userWaitMs, TimeUnit.MILLISECONDS)) fail("Busy: another change to this project is still running (the AI may be working). Try again in a moment.")
        try { return body() } finally { lock.unlock() }
    }
}

/** What [tool] called with [args] touches (see [Scope]); [find] looks up a tool by name, for the ops of a batch. */
fun scopeOf(tool: Tool, args: kotlinx.serialization.json.JsonObject, find: (String) -> Tool?): Scope {
    if (tool.readOnly) return Scope.Free
    fun idOf(a: kotlinx.serialization.json.JsonObject?) = (a?.get("projectId") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
    val own = idOf(args)
    if (tool.name == "projects_batch") {
        // a batch is as narrow as its ops: all on one project, it runs beside other projects' changes
        val targets = HashSet<String>()
        for (op in (args["ops"] as? kotlinx.serialization.json.JsonArray).orEmpty()) {
            val o = op as? kotlinx.serialization.json.JsonObject ?: continue
            val t = (o["tool"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.let(find) ?: continue
            if (t.readOnly) continue
            if ("projectId" !in t.allowedKeys) return Scope.World
            targets += idOf(o["args"] as? kotlinx.serialization.json.JsonObject) ?: own ?: return Scope.World
        }
        return targets.singleOrNull()?.let { Scope.Project(it) } ?: if (targets.isEmpty() && own != null) Scope.Project(own) else Scope.World
    }
    return if ("projectId" in tool.allowedKeys && own != null) Scope.Project(own) else Scope.World
}

private val kotlinx.serialization.json.JsonPrimitive.contentOrNull get() = if (isString) content else null
