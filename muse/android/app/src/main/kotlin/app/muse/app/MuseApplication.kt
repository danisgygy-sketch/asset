package app.muse.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import app.muse.adapter.AgentServer
import app.muse.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

class MuseApplication : Application() {
    lateinit var muse: Muse; private set
    lateinit var renderer: Renderer; private set
    lateinit var agent: AgentController; private set
    lateinit var exporter: VideoExporter; private set
    lateinit var waveforms: Waveforms; private set
    lateinit var palettes: PaletteLibrary; private set
    /** Saves in the background; [MainActivity] flushes it when the app leaves the screen. */
    lateinit var projects: ProjectStore; private set

    /** Pen and touch settings (app-wide, not per project). */
    val stylus by lazy { MutableStateFlow(runCatching { museJson.decodeFromString(StylusConfig.serializer(), prefs.getString("stylus", null)!!) }.getOrDefault(StylusConfig())) }
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    fun setStylus(c: StylusConfig) { stylus.value = c; prefs.edit().putString("stylus", museJson.encodeToString(StylusConfig.serializer(), c)).apply() }

    /** Work that must outlive a screen, such as an export the user started before leaving it. */
    val scope = kotlinx.coroutines.MainScope()

    /** Bumped on every change, so Compose screens re-read the projects they show. */
    val changes = MutableStateFlow(0L)

    override fun onCreate() {
        super.onCreate()
        val assets = AssetStore(File(filesDir, "assets"))
        renderer = Renderer(assets, applicationContext.assets)
        exporter = VideoExporter(this, assets, renderer) { id -> muse.project(id) }
        waveforms = Waveforms(assets)
        palettes = PaletteLibrary(File(filesDir, "palettes.json"))
        projects = ProjectStore(File(filesDir, "projects"), background = true).apply {
            onError = { msg -> android.os.Handler(mainLooper).post { android.widget.Toast.makeText(this@MuseApplication, msg, android.widget.Toast.LENGTH_LONG).show() } }
        }
        muse = Muse(projects, assets, AndroidPlatform(this, renderer, exporter) { id -> assets.get(id)?.let(waveforms::peaks) }, library = BrushLibrary(File(filesDir, "library.json")))
        muse.addListener { changes.update { it + 1 } }
        agent = AgentController(this, muse)
        if (agent.enabled) agent.setEnabled(true) // resume after a restart
        kotlin.concurrent.thread(name = "packs") { seedPacks() }
    }

    /**
     * Copies the shipped sticker, comic and background packs (assets/library/index.json) into the Library: the first run
     * copies them, later runs only check ids. Idempotent, so tests and screens may call it directly.
     */
    fun seedPacks(): Int = runCatching {
        val list = museJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(BundledAsset.serializer()),
            applicationContext.assets.open("library/index.json").use { it.readBytes().decodeToString() })
        muse.assets.seed(list, System.currentTimeMillis()) { applicationContext.assets.open(it) }
    }.getOrDefault(0).also { n -> if (n > 0) changes.update { it + 1 } }
}

val Context.museApp get() = applicationContext as MuseApplication

class AndroidPlatform(private val context: Context, private val renderer: Renderer, private val exporter: VideoExporter, private val peaks: (String) -> FloatArray? = { null }) : Platform {
    override fun audioPeaks(assetId: String): FloatArray? = peaks(assetId)

    override fun startVideoExport(project: Project, fileName: String, resolution: Int?, quality: String) = exporter.start(project, fileName, resolution, quality)

    override fun videoFrame(assetId: String, ms: Long): Platform.Pixels {
        val bmp = renderer.frame(assetId, ms) ?: fail("That frame of the video could not be read.")
        return Platform.Pixels(IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }, bmp.width, bmp.height)
    }

    override fun pdf(project: Project, dpi: Int): ByteArray {
        // one page in points (1/72 inch): the canvas drawn scaled, so text and shapes stay vectors
        val k = 72f / dpi
        val doc = android.graphics.pdf.PdfDocument()
        try {
            val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(maxOf(1, Math.round(project.width * k)), maxOf(1, Math.round(project.height * k)), 1).create())
            page.canvas.scale(k, k)
            renderer.draw(page.canvas, project)
            doc.finishPage(page)
            return java.io.ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } finally {
            doc.close()
        }
    }
    override fun videoExportStatus() = exporter.status.value

    override fun render(project: Project, maxSize: Int, layerId: String?, format: String, timeMs: Long) = renderer.encode(project, maxSize, layerId, format, timeMs)

    override fun pixels(project: DrawingProject, layerId: String?, maxSize: Int): Platform.Pixels {
        // one layer reads at full strength even when it is faded or hidden; the whole picture reads as seen
        val p = if (layerId == null) project else project.copy(layers = project.layers.map { if (it.id == layerId) it.copy(opacity = 1f, visible = true) else it })
        val bmp = renderer.bitmap(p, maxSize, layerId)
        return Platform.Pixels(IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }, bmp.width, bmp.height).also { bmp.recycle() }
    }

    override fun png(p: Platform.Pixels): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(p.px, p.width, p.height, android.graphics.Bitmap.Config.ARGB_8888)
        return java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); bmp.recycle() }.toByteArray()
    }

    override fun jpeg(p: Platform.Pixels): ByteArray {
        // JPEG has no transparency: white under the paint
        val bmp = android.graphics.Bitmap.createBitmap(p.width, p.height, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(p.px, 0, p.width, 0f, 0f, p.width, p.height, true, null) }
        return java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it); bmp.recycle() }.toByteArray()
    }

    override fun decode(bytes: ByteArray): Platform.Pixels {
        val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: fail("That picture could not be read.")
        return Platform.Pixels(IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }, bmp.width, bmp.height).also { bmp.recycle() }
    }

    override fun export(fileName: String, image: Platform.Image): String {
        // PDFs, PSDs and subtitles are documents, not gallery pictures: they go to Download/Muse
        if (image.mimeType != "image/png" && image.mimeType != "image/jpeg") {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, image.mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Muse")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: fail("Downloads refused the export.")
                context.contentResolver.openOutputStream(uri)!!.use { it.write(image.bytes) }
                return "Download/Muse/$fileName".also { exporter.record(fileName, it, uri.toString(), fileName.substringAfterLast('.')) }
            }
            val f = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
            f.writeBytes(image.bytes)
            return f.path.also { exporter.record(fileName, it, android.net.Uri.fromFile(f).toString(), fileName.substringAfterLast('.')) }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, image.mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Muse")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: fail("The gallery refused the export.")
            context.contentResolver.openOutputStream(uri)!!.use { it.write(image.bytes) }
            return "Pictures/Muse/$fileName".also { exporter.record(fileName, it, uri.toString(), image.mimeType.substringAfter('/')) }
        }
        // shortcut: before Android 10 we save to the app's own Pictures folder, upgrade if users on 8/9 need the gallery
        val f = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), fileName)
        f.writeBytes(image.bytes)
        return f.path.also { exporter.record(fileName, it, android.net.Uri.fromFile(f).toString(), image.mimeType.substringAfter('/')) }
    }
}

/** Owns the loopback server, its settings (enabled, read-only, token) and the status the UI shows. */
private const val BRIDGE = "muse-bridge.mjs"
private const val SKILL = "manhwa-development.tgz"

class AgentController(private val context: Context, muse: Muse) {
    private val prefs = context.getSharedPreferences("agent", Context.MODE_PRIVATE)

    val connections = MutableStateFlow(0)
    val error = MutableStateFlow<String?>(null)
    val running = MutableStateFlow(false)

    var token: String = prefs.getString("token", null) ?: AgentServer.newToken().also { prefs.edit().putString("token", it).apply() }
        private set
    var readOnly: Boolean
        get() = prefs.getBoolean("readOnly", false)
        set(v) { prefs.edit().putBoolean("readOnly", v).apply() }
    val enabled: Boolean get() = prefs.getBoolean("enabled", false)

    // the bridge script ships in the APK and is served on the same loopback port, so Termux needs no repo or npm registry
    val server = AgentServer(muse, { token }, { readOnly }, onConnectionsChanged = { connections.value = it },
        files = { name -> if (name == BRIDGE || name == SKILL) runCatching { context.assets.open("bridge/$name").use { it.readBytes() } }.getOrNull() else null })

    private val portArg get() = if (server.port != AgentServer.DEFAULT_PORT) " --port ${server.port}" else ""

    /** Fetches (or updates) the bridge into Termux's home; no secret in it. */
    val fetchCommand get() = "curl -fsS http://127.0.0.1:${server.port}/$BRIDGE -o ~/$BRIDGE"

    /**
     * Everything Termux needs in one paste: Node (only when missing, so it also runs in proot Debian, which has Node but
     * no pkg), the bridge, and the pairing token.
     */
    val setupCommand get() = "(command -v node >/dev/null || pkg install -y nodejs) && $fetchCommand && node ~/$BRIDGE pair $token$portArg"

    val pairCommand get() = "node ~/$BRIDGE pair $token$portArg"

    /** Registers the bridge with Claude Code in Termux. */
    val claudeCommand = "claude mcp add muse -- node ~/$BRIDGE"
    /** Installs the Manhwa Development skill where Claude Code finds it (run it where Claude Code runs, e.g. in proot Debian). */
    val skillCommand get() = "mkdir -p ~/.claude/skills && curl -fsS http://127.0.0.1:${server.port}/$SKILL | tar xz -C ~/.claude/skills"

    /** For other MCP clients (Gemini CLI, Codex, ...): the usual mcpServers entry; Termux's home is fixed. */
    val clientConfig = """{"mcpServers":{"muse":{"command":"node","args":["/data/data/com.termux/files/home/$BRIDGE"]}}}"""

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        val intent = Intent(context, AgentService::class.java)
        if (on) ContextCompat.startForegroundService(context, intent) else context.stopService(intent)
    }

    /** Called by [AgentService]. */
    internal fun startServer() {
        try { server.start(); running.value = true; error.value = null }
        catch (e: Exception) { running.value = false; error.value = "Could not open port ${server.port}: ${e.message}" }
    }

    internal fun stopServer() { server.stop(); running.value = false }

    /** New token: every paired agent must pair again. */
    fun rotateToken() {
        token = AgentServer.newToken()
        prefs.edit().putString("token", token).apply()
        server.disconnectAll()
    }
}
