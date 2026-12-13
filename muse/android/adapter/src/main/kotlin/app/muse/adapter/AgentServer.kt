package app.muse.adapter

import app.muse.core.Muse
import app.muse.core.agentActor
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * The app-side MCP adapter (ADR-004): a loopback-only TCP server speaking newline-delimited JSON.
 *
 * 1. client → `{"type":"hello","token":"…"}`  server → `{"type":"welcome",…}` or `{"type":"error",…}` and close
 * 2. client → `{"id":1,"tool":"…","args":{…}}`  server → `{"id":1,"ok":true,"result":…,"changed":[…]}` / `{"id":1,"ok":false,"error":"…"}`
 */
class AgentServer(
    private val muse: Muse,
    private val token: () -> String,
    private val readOnly: () -> Boolean,
    val port: Int = DEFAULT_PORT,
    private val onConnectionsChanged: (Int) -> Unit = {},
) {
    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Socket>()
    private val sessions = AtomicInteger()
    private val open = AtomicInteger()

    val connections: Int get() = clients.size
    val isRunning: Boolean get() = server?.isClosed == false

    @Synchronized
    fun start() {
        if (isRunning) return
        val s = ServerSocket(port, 8, InetAddress.getLoopbackAddress()) // never 0.0.0.0
        server = s
        Thread({ acceptLoop(s) }, "muse-agent-accept").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun stop() {
        server?.close()
        server = null
        disconnectAll()
    }

    /** Drops every connected agent (e.g. after the token is rotated). */
    fun disconnectAll() {
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        onConnectionsChanged(0)
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = try { s.accept() } catch (_: Exception) { break }
            // each socket holds a thread: a flood of sockets (even ones that never pair) must not exhaust the app
            if (open.incrementAndGet() > MAX_SOCKETS) { open.decrementAndGet(); runCatching { c.close() }; continue }
            Thread({ try { serve(c) } finally { open.decrementAndGet() } }, "muse-agent-client").apply { isDaemon = true }.start()
        }
    }

    private fun serve(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 0
            val input = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val out = OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8)
            fun send(o: JsonObject) { out.write(o.toString()); out.write("\n"); out.flush() }

            // handshake: a short timeout so an idle unauthenticated socket cannot linger
            sock.soTimeout = 10_000
            val hello = try { readLine(input)?.let { Json.parseToJsonElement(it).jsonObject } } catch (_: Exception) { null }
            val given = hello?.get("token")?.jsonPrimitive?.contentOrNull
            if (hello?.get("type")?.jsonPrimitive?.contentOrNull != "hello" || given == null || !sameToken(given, token())) {
                send(buildJsonObject { put("type", "error"); put("error", "Pairing token rejected. Copy the pairing command from Muse → AI agent and run it in Termux.") })
                return
            }
            sock.soTimeout = 0
            val session = "s${sessions.incrementAndGet()}"
            clients += sock
            onConnectionsChanged(clients.size)
            try {
                send(buildJsonObject { put("type", "welcome"); put("app", "muse"); put("session", session); put("readOnly", readOnly()) })
                while (true) {
                    val line = readLine(input) ?: break
                    send(handle(line, session))
                }
            } catch (_: Exception) {
                // client went away or sent an oversized line: just drop the connection
            } finally {
                muse.endTransaction(agentActor(session)) // an agent that drops mid-task leaves an undoable whole
                clients -= sock
                onConnectionsChanged(clients.size)
            }
        }
    }

    internal fun handle(line: String, session: String): JsonObject {
        val req = try { Json.parseToJsonElement(line).jsonObject } catch (_: Exception) {
            return buildJsonObject { put("id", JsonNull); put("ok", false); put("error", "Request is not a JSON object.") }
        }
        val id = req["id"] ?: JsonNull
        fun error(msg: String) = buildJsonObject { put("id", id); put("ok", false); put("error", msg) }
        val tool = req["tool"]?.jsonPrimitive?.contentOrNull ?: return error("Missing 'tool'.")
        val args = req["args"] as? JsonObject ?: if (req["args"] == null || req["args"] is JsonNull) JsonObject(emptyMap()) else return error("'args' must be an object.")
        val spec = muse.tools.firstOrNull { it.name == tool }
        if (spec != null && !spec.readOnly && readOnly()) return error("Muse is in read-only mode for AI agents; '$tool' changes projects. The user can turn this off in Muse → AI agent.")
        val r = muse.call(tool, args, agentActor(session))
        return buildJsonObject { put("id", id); r.forEach { (k, v) -> put(k, v) } }
    }

    companion object {
        const val DEFAULT_PORT = 47615
        const val MAX_LINE = 1 shl 20 // 1 MiB per request
        const val MAX_SOCKETS = 16

        fun newToken(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

        private fun sameToken(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

        /** Reads one line of at most [MAX_LINE] chars; null at end of stream. */
        internal fun readLine(r: BufferedReader): String? {
            val sb = StringBuilder()
            while (true) {
                val c = r.read()
                if (c == -1) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) return sb.toString()
                if (sb.length >= MAX_LINE) throw IllegalStateException("request line too long")
                sb.append(c.toChar())
            }
        }
    }
}
