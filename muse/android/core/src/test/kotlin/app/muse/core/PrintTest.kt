package app.muse.core

import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.*

class PrintTest {
    /** What a PSD reader sees: the size, dpi, and per layer name, blend key, opacity byte, hidden flag and pixels. */
    private class Read(val w: Int, val h: Int, val dpi: Int, val layers: List<List<Any>>, val composite: IntArray)

    private fun read(bytes: ByteArray): Read {
        val b = ByteBuffer.wrap(bytes)
        fun str(n: Int) = String(ByteArray(n).also { b.get(it) }, Charsets.US_ASCII)
        assertEquals("8BPS", str(4)); assertEquals(1, b.short.toInt()); b.position(b.position() + 6)
        assertEquals(4, b.short.toInt()); val h = b.int; val w = b.int; assertEquals(8, b.short.toInt()); assertEquals(3, b.short.toInt())
        assertEquals(0, b.int) // colour mode data is empty
        val resEnd = b.int.let { b.position() + it }
        assertEquals("8BIM", str(4)); assertEquals(0x03ED, b.short.toInt()); b.short; b.int
        val dpi = b.int ushr 16
        b.position(resEnd)
        val layerSectionEnd = b.int.let { b.position() + it }
        b.int
        val count = -b.short.toInt()
        class Rec(val name: String, val blend: String, val opacity: Int, val hidden: Boolean, val lens: List<Int>)
        val recs = List(count) {
            b.int; b.int; val bh = b.int; val bw = b.int; assertEquals(h to w, bh to bw)
            val lens = List(b.short.toInt()) { b.short; b.int }
            assertEquals("8BIM", str(4)); val blend = str(4); val op = b.get().toInt() and 0xFF; b.get(); val hidden = b.get().toInt() and 2 != 0; b.get()
            val extraEnd = b.int.let { b.position() + it }
            repeat(2) { b.int.let { n -> b.position(b.position() + n) } } // no mask, no blending ranges
            val n = b.get().toInt(); b.position(b.position() + (n + 1 + 3) / 4 * 4 - 1)
            assertEquals("8BIM", str(4)); assertEquals("luni", str(4)); b.int
            val name = String(CharArray(b.int) { b.char })
            b.position(extraEnd)
            Rec(name, blend, op, hidden, lens)
        }
        fun channel(): ByteArray { assertEquals(1, b.short.toInt()); val counts = List(h) { b.short.toInt() and 0xFFFF }; return counts.flatMap { c -> unpackBits(ByteArray(c).also { b.get(it) }, w).toList() }.toByteArray() }
        fun argb(c: List<ByteArray>, order: List<Int>) = IntArray(w * h) { i -> order.foldIndexed(0) { k, acc, shift -> acc or ((c[k][i].toInt() and 0xFF) shl shift) } }
        val layers = recs.map { r -> listOf(r.name, r.blend, r.opacity, r.hidden, argb(List(4) { channel() }, listOf(24, 16, 8, 0))) }
        b.position(layerSectionEnd)
        assertEquals(1, b.short.toInt())
        val counts = List(4 * h) { b.short.toInt() and 0xFFFF }
        val comp = counts.chunked(h).map { rows -> rows.flatMap { c -> unpackBits(ByteArray(c).also { b.get(it) }, w).toList() }.toByteArray() }
        assertEquals(bytes.size, b.position())
        return Read(w, h, dpi, layers, argb(comp, listOf(16, 8, 0, 24)))
    }

    @Test fun `packbits round-trips runs and noise`() {
        val rnd = Random(3)
        listOf(ByteArray(1), ByteArray(300) { 7 }, ByteArray(500) { rnd.nextInt(4).toByte() }, ByteArray(257) { it.toByte() }).forEach { src ->
            val out = ByteArrayOutputStream(); packBits(src, out)
            assertContentEquals(src, unpackBits(out.toByteArray(), src.size))
        }
    }

    @Test fun `a psd keeps every layer with its name, blend, opacity and visibility`() {
        val (w, h) = 5 to 3
        val a = IntArray(w * h) { if (it % 2 == 0) 0xFFFF0000.toInt() else 0 }
        val b = IntArray(w * h) { 0x800020FF.toInt() + it }
        val flat = IntArray(w * h) { 0xFF102030.toInt() }
        val r = read(psd(w, h, listOf(PsdLayer("Ink", 1f, "normal", true) { a }, PsdLayer("Schatten · 影", 0.5f, "multiply", false) { b }), flat, 300))
        assertEquals(5 to 3, r.w to r.h); assertEquals(300, r.dpi)
        assertEquals(listOf("Ink", "norm", 255, false), r.layers[0].take(4))
        assertEquals(listOf("Schatten · 影", "mul ", 128, true), r.layers[1].take(4))
        assertContentEquals(a, r.layers[0][4] as IntArray); assertContentEquals(b, r.layers[1][4] as IntArray)
        assertContentEquals(flat, r.composite)
    }

    @Test fun `dpi lands in png and jpeg headers`() {
        // a minimal PNG: signature, IHDR, an old pHYs that must go, IEND
        fun chunk(type: String, data: ByteArray) = ByteBuffer.allocate(12 + data.size).putInt(data.size).put(type.toByteArray()).put(data).putInt(0).array()
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10) + chunk("IHDR", ByteArray(13)) + chunk("pHYs", ByteArray(9)) + chunk("IEND", ByteArray(0))
        val out = withDpi(png, 300)
        assertEquals("pHYs", String(out, 37, 4)); assertEquals(11811, ByteBuffer.wrap(out, 41, 4).int) // 300 dpi in px per metre
        assertEquals(1, Regex("pHYs").findAll(String(out, Charsets.ISO_8859_1)).count())
        assertEquals("IEND", String(out, out.size - 8, 4))
        val crc = java.util.zip.CRC32().apply { update(out, 37, 13) }.value.toInt()
        assertEquals(crc, ByteBuffer.wrap(out, 50, 4).int)
        val jpeg = withDpi(byteArrayOf(-1, -40, -1, -37, 0, 2), 600) // no JFIF yet: one is put in
        assertEquals("JFIF", String(jpeg, 6, 4)); assertEquals(1, jpeg[13].toInt()); assertEquals(600, ByteBuffer.wrap(jpeg, 14, 2).short.toInt())
        assertEquals(-37, jpeg[21].toInt()) // the original segment follows
        assertEquals(300, printDpi(CANVAS_PRESETS.first { it.id == "a4_poster" }.width, CANVAS_PRESETS.first { it.id == "a4_poster" }.height)); assertNull(printDpi(1080, 1080))
    }

    @Test fun `a drawing exports as a layered psd`() {
        val dir: File = Files.createTempDirectory("muse").toFile()
        val platform = object : Platform by FakePlatform() {
            val saved = mutableMapOf<String, ByteArray>()
            override fun render(project: Project, maxSize: Int, layerId: String?, format: String, timeMs: Long) =
                Platform.Image(png(pixels(project as DrawingProject, layerId, maxSize)), project.width, project.height)
            override fun export(fileName: String, image: Platform.Image) = fileName.also { saved[it] = image.bytes }
        }
        var n = 0
        val m = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), platform, newId = { "id${++n}" }, clock = { 1000L })
        fun ok(tool: String, vararg p: Pair<String, Any>) = m.call(tool, buildJsonObject { p.forEach { (k, v) -> if (v is Number) put(k, v) else put(k, v.toString()) } }, USER)
            .also { assertTrue(it["ok"]!!.jsonPrimitive.boolean, "$tool: ${it["error"]}") }["result"]!!.jsonObject
        val pid = ok("drawing_create_document", "name" to "Cover", "width" to 100, "height" to 100)["projectId"]!!.jsonPrimitive.content
        ok("drawing_add_layer", "projectId" to pid)
        val r = ok("projects_export", "projectId" to pid, "format" to "psd", "dpi" to 350)
        val layers = (m.project(pid) as DrawingProject).layers
        val bg = if (colorToArgb((m.project(pid) as DrawingProject).background) ushr 24 != 0) 1 else 0
        assertEquals(layers.size + bg, r["layers"]!!.jsonPrimitive.int)
        val back = read(platform.saved.getValue("Cover.psd"))
        assertEquals(350, back.dpi); assertEquals(layers.map { it.name }, back.layers.drop(bg).map { it[0] })
        val e = m.call("projects_export", buildJsonObject { put("projectId", pid); put("format", "psd"); put("maxSize", 50) }, USER)
        assertContains(e["error"]!!.jsonPrimitive.content, "canvas size")
    }
}
