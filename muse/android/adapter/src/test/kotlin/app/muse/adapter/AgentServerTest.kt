package app.muse.adapter

import app.muse.core.*
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import kotlin.test.*

class AgentServerTest {
    private val dir: File = Files.createTempDirectory("muse-adapter").toFile()
    private val platform = object : Platform {
        override fun render(project: Project, maxSize: Int, layerId: String?, format: String, timeMs: Long) = Platform.Image(byteArrayOf(9), 1, 1)
        override fun export(fileName: String, image: Platform.Image) = fileName
    }
    private val muse = Muse(ProjectStore(File(dir, "p")), AssetStore(File(dir, "a")), platform)
    private val token = AgentServer.newToken()
    private var readOnly = false
    private val counts = mutableListOf<Int>()
    private val server = AgentServer(muse, { token }, { readOnly }, port = 17699, onConnectionsChanged = { synchronized(counts) { counts += it } })

    private class Client(port: Int) : AutoCloseable {
        val socket = Socket(InetAddress.getLoopbackAddress(), port).apply { soTimeout = 5000 }
        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
        fun send(s: String) { socket.getOutputStream().write((s + "\n").toByteArray()); socket.getOutputStream().flush() }
        fun recv(): JsonObject? = reader.readLine()?.let { Json.parseToJsonElement(it).jsonObject }
        fun call(id: Int, tool: String, args: String = "{}"): JsonObject { send("""{"id":$id,"tool":"$tool","args":$args}"""); return recv()!! }
        override fun close() = socket.close()
    }

    @BeforeTest fun start() = server.start()
    @AfterTest fun stop() = server.stop()

    @Test fun `token is 64 hex chars and new each time`() {
        assertTrue(Regex("^[0-9a-f]{64}$").matches(token))
        assertNotEquals(token, AgentServer.newToken())
    }

    @Test fun `wrong token is rejected and the connection closed`() {
        Client(17699).use { c ->
            c.send("""{"type":"hello","token":"guess"}""")
            assertEquals("error", c.recv()!!["type"]!!.jsonPrimitive.content)
            assertNull(c.recv())
        }
        assertTrue(muse.projectList().isEmpty())
    }

    @Test fun `paired agent can create a poster and its edits are tagged`() {
        Client(17699).use { c ->
            c.send("""{"type":"hello","token":"$token"}""")
            val welcome = c.recv()!!
            assertEquals("welcome", welcome["type"]!!.jsonPrimitive.content)
            val caps = c.call(1, "app_get_capabilities")
            assertTrue(caps["ok"]!!.jsonPrimitive.boolean)
            assertEquals(1, caps["id"]!!.jsonPrimitive.int)
            val made = c.call(2, "studio_create_design_project", """{"name":"Gig","preset":"4:5"}""")
            val pid = made["result"]!!.jsonObject["projectId"]!!.jsonPrimitive.content
            assertEquals(listOf(pid), made["changed"]!!.jsonArray.map { it.jsonPrimitive.content })
            val bad = c.call(3, "studio_add_text_layer", """{"projectId":"$pid"}""")
            assertFalse(bad["ok"]!!.jsonPrimitive.boolean)
            assertContains(bad["error"]!!.jsonPrimitive.content, "text")
            c.send("not json")
            assertFalse(c.recv()!!["ok"]!!.jsonPrimitive.boolean)
            assertTrue(muse.operationLog().first { it.ok }.actor.startsWith("agent:"))
        }
    }

    @Test fun `read-only mode blocks writes but allows reads`() {
        readOnly = true
        Client(17699).use { c ->
            c.send("""{"type":"hello","token":"$token"}""")
            c.recv()
            assertTrue(c.call(1, "projects_list")["ok"]!!.jsonPrimitive.boolean)
            val w = c.call(2, "drawing_create_document", """{"name":"x","preset":"1:1"}""")
            assertFalse(w["ok"]!!.jsonPrimitive.boolean)
            assertContains(w["error"]!!.jsonPrimitive.content, "read-only")
        }
        assertTrue(muse.projectList().isEmpty())
    }

    @Test fun `listens on loopback only and reports connections`() {
        assertEquals("127.0.0.1", server.address!!.hostAddress) // IPv4, which the bridge and curl use (not ::1)
        Client(17699).use { c -> c.send("""{"type":"hello","token":"$token"}"""); c.recv(); assertEquals(1, server.connections) }
        Thread.sleep(200)
        assertEquals(0, server.connections)
        assertTrue(synchronized(counts) { counts.contains(1) && counts.last() == 0 })
    }
}
