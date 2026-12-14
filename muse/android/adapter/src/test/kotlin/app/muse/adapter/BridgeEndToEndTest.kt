package app.muse.adapter

import app.muse.core.*
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * The phone setup, end to end: fetch the bridge the app ships from the adapter's port (as curl in Termux does), pair it,
 * then a real MCP client → that single-file bridge → this Kotlin adapter → core.
 * Skipped when Node or the bridge's node_modules (for the test's MCP client) are missing.
 */
class BridgeEndToEndTest {
    private val bridgeDir = File("../../bridge").canonicalFile

    @Test fun `an MCP client creates a poster through the bridge`() {
        val node = listOf("/usr/bin/node", "/usr/local/bin/node").map(::File).firstOrNull { it.canExecute() }
            ?: System.getenv("PATH").split(':').map { File(it, "node") }.firstOrNull { it.canExecute() }
        if (node == null || !File(bridgeDir, "node_modules/@modelcontextprotocol/sdk").exists()) {
            println("skipped: node or bridge dependencies not installed"); return
        }
        val dir = Files.createTempDirectory("muse-e2e").toFile()
        val platform = object : Platform {
            override fun render(project: Project, maxSize: Int, layerId: String?, format: String, timeMs: Long) = Platform.Image(byteArrayOf(0x89.toByte(), 0x50), 1, 1)
            override fun export(fileName: String, image: Platform.Image) = fileName
        }
        val muse = Muse(ProjectStore(File(dir, "p")), AssetStore(File(dir, "a")), platform)
        val token = AgentServer.newToken()
        // below the ephemeral range (32768+), so a port Gradle just used for a connection is never in TIME_WAIT here
        val bundle = File("../app/src/main/assets/bridge/muse-bridge.mjs").canonicalFile
        val server = AgentServer(muse, { token }, { false }, port = 17698, files = { when (it) { "muse-bridge.mjs" -> bundle.readBytes(); "skill.tgz" -> byteArrayOf(31, -117); else -> null } }).apply { start() }

        // 1. curl -fsS http://127.0.0.1:17698/muse-bridge.mjs -o muse-bridge.mjs
        fun get(path: String) = (java.net.URI("http://127.0.0.1:17698/$path").toURL().openConnection() as java.net.HttpURLConnection)
        assertEquals(404, get("secret.json").responseCode)
        get("skill.tgz").let { c -> assertEquals("application/gzip", c.contentType); assertEquals(listOf<Byte>(31, -117), c.inputStream.readBytes().toList()) }
        val bridge = File(dir, "muse-bridge.mjs").apply { writeBytes(get("muse-bridge.mjs").inputStream.readBytes()) }
        assertContentEquals(bundle.readBytes(), bridge.readBytes())
        // 2. node muse-bridge.mjs pair <token> --port 17698
        val pair = ProcessBuilder(node.path, bridge.path, "pair", token, "--port", "17698").redirectErrorStream(true)
            .apply { environment()["MUSE_CONFIG_DIR"] = dir.path }.start()
        assertTrue(pair.waitFor(30, TimeUnit.SECONDS))
        assertContains(pair.inputStream.bufferedReader().readText(), "OK: connected to Muse")

        // a tiny MCP client script using the SDK's own client, run from the bridge folder
        val script = File(dir, "client.mjs").apply {
            writeText(
                """
                import { Client } from '${bridgeDir.toURI()}node_modules/@modelcontextprotocol/sdk/dist/esm/client/index.js';
                import { StdioClientTransport } from '${bridgeDir.toURI()}node_modules/@modelcontextprotocol/sdk/dist/esm/client/stdio.js';
                const t = new StdioClientTransport({ command: process.execPath, args: ['${bridge.path}'],
                  env: { ...process.env, MUSE_CONFIG_DIR: '${dir}' } });
                const c = new Client({ name: 'e2e', version: '0' });
                await c.connect(t);
                const { tools } = await c.listTools();
                const made = await c.callTool({ name: 'studio_create_design_project', arguments: { name: 'E2E poster', preset: '4:5' } });
                const pid = JSON.parse(made.content[0].text).result.projectId;
                await c.callTool({ name: 'studio_add_text_layer', arguments: { projectId: pid, text: 'Hello from MCP' } });
                const bad = await c.callTool({ name: 'studio_add_text_layer', arguments: { projectId: pid, text: 'x', fontSize: -1 } });
                const img = await c.callTool({ name: 'projects_render_preview', arguments: { projectId: pid } });
                console.log(JSON.stringify({ tools: tools.length, pid, badIsError: bad.isError, imageType: img.content[0].type }));
                await c.close();
                """.trimIndent()
            )
        }
        try {
            val p = ProcessBuilder(node.path, script.path).redirectErrorStream(true).start()
            assertTrue(p.waitFor(60, TimeUnit.SECONDS), "client timed out")
            val out = p.inputStream.bufferedReader().readText()
            val res = Json.parseToJsonElement(out.lines().last { it.startsWith("{") }).jsonObject
            assertEquals(muse.tools.size + 1, res["tools"]!!.jsonPrimitive.int) // + muse_status
            assertTrue(res["badIsError"]!!.jsonPrimitive.boolean)
            assertEquals("image", res["imageType"]!!.jsonPrimitive.content)
            val poster = muse.project(res["pid"]!!.jsonPrimitive.content) as DesignProject
            assertEquals("Hello from MCP", (poster.layers.single() as TextLayer).text)
            assertTrue(muse.operationLog().filter { it.ok }.all { it.actor.startsWith("agent:") })
        } finally {
            server.stop()
        }
    }
}
