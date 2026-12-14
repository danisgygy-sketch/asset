package app.muse.core

import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FakePlatform : Platform {
    val exported = mutableListOf<String>()
    override fun render(project: Project, maxSize: Int, layerId: String?, format: String, timeMs: Long) = Platform.Image(byteArrayOf(1, 2, 3), minOf(maxSize, project.width), minOf(maxSize, project.height), "image/$format")
    override fun export(fileName: String, image: Platform.Image) = "Pictures/Muse/$fileName".also { exported += it }
    /** What pixels() returns: by default a white canvas with a black 2 px frame from (20,20) to (80,80) on 100×100. */
    var picture: (DrawingProject, Int) -> Platform.Pixels = { p, max ->
        val s = minOf(1f, max.toFloat() / maxOf(p.width, p.height)); val w = (p.width * s).toInt(); val h = (p.height * s).toInt()
        Platform.Pixels(IntArray(w * h) { i -> val x = i % w; val y = i / w; if ((x in 20..21 || x in 79..80) && y in 20..80 || (y in 20..21 || y in 79..80) && x in 20..80) -0x1000000 else -1 }, w, h)
    }
    override fun pixels(project: DrawingProject, layerId: String?, maxSize: Int) = picture(project, maxSize)
    // raw, not PNG: width, height, then the pixels
    override fun jpeg(p: Platform.Pixels) = png(p)
    override fun png(p: Platform.Pixels): ByteArray = java.nio.ByteBuffer.allocate(8 + p.px.size * 4).putInt(p.width).putInt(p.height).apply { p.px.forEach { putInt(it) } }.array()
    override fun decode(bytes: ByteArray): Platform.Pixels = java.nio.ByteBuffer.wrap(bytes).let { b -> val w = b.int; val h = b.int; Platform.Pixels(IntArray(w * h) { b.int }, w, h) }
    override fun videoFrame(assetId: String, ms: Long) = Platform.Pixels(IntArray(16) { -1 }, 4, 4)
    override fun pdf(project: Project, dpi: Int) = byteArrayOf(0x25, 0x50, 0x44, 0x46)
    /** A song: quiet, with a loud hit every 500 ms (25 peaks), for beat detection. */
    var peaks: FloatArray? = FloatArray(50 * 10) { i -> if (i % 25 == 0) 0.9f else 0.05f + (i % 3) * 0.01f }
    override fun audioPeaks(assetId: String) = peaks
}

class MuseTest {
    private val dir: File = Files.createTempDirectory("muse").toFile()
    private var n = 0
    private fun muse() = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), FakePlatform(), newId = { "id${++n}" }, clock = { 1000L })
    private val agent = agentActor("s1")

    private fun args(vararg p: Pair<String, Any?>) = buildJsonObject {
        p.forEach { (k, v) ->
            when (v) {
                is String -> put(k, v); is Number -> put(k, v); is Boolean -> put(k, v)
                is JsonElement -> put(k, v); null -> put(k, JsonNull)
                else -> error("unsupported $v")
            }
        }
    }

    private fun Muse.ok(tool: String, vararg p: Pair<String, Any?>, actor: String = USER): JsonElement {
        val r = call(tool, args(*p), actor)
        assertTrue(r["ok"]!!.jsonPrimitive.boolean, "$tool failed: ${r["error"]}")
        return r["result"]!!
    }

    private fun Muse.err(tool: String, vararg p: Pair<String, Any?>, actor: String = USER): String {
        val r = call(tool, args(*p), actor)
        assertFalse(r["ok"]!!.jsonPrimitive.boolean, "$tool should have failed")
        return r["error"]!!.jsonPrimitive.content
    }

    private fun JsonElement.s(k: String) = jsonObject[k]!!.jsonPrimitive.content
    private fun pts(vararg xy: Float) = JsonArray(xy.toList().chunked(2).map { JsonArray(it.map(::JsonPrimitive)) })

    @Test fun `every tool name is valid for Claude and has an object schema`() {
        val m = muse()
        val names = m.tools.map { it.name }
        assertEquals(names.size, names.toSet().size)
        for (t in m.tools) {
            assertTrue(Regex("^[a-zA-Z0-9_-]{1,64}$").matches(t.name), t.name)
            assertEquals("object", t.inputSchema["type"]!!.jsonPrimitive.content)
            assertTrue(t.requiredKeys.all { it in t.allowedKeys }, t.name)
        }
        val caps = m.ok("app_get_capabilities")
        assertEquals(m.tools.size, caps.jsonObject["tools"]!!.jsonArray.size)
    }

    @Test fun `drawing flow - create, layers, strokes, shapes`() {
        val m = muse()
        val created = m.ok("drawing_create_document", "name" to "Emblem", "width" to 2000, "height" to 2000)
        val pid = created.s("projectId")
        val sketch = created.s("layerId")
        val color = m.ok("drawing_add_layer", "projectId" to pid, "name" to "Color").s("layerId")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to sketch, "points" to pts(10f, 10f, 500f, 500f), "color" to "#3366ff", "size" to 12)
        m.ok("drawing_create_shape", "projectId" to pid, "layerId" to color, "shape" to "ellipse", "x" to 500, "y" to 500, "width" to 1000, "height" to 1000, "color" to "#0000FF")
        val p = m.project(pid) as DrawingProject
        assertEquals(listOf("Layer 1", "Color"), p.layers.map { it.name })
        assertEquals("#FF3366FF", p.layers[0].strokes[0].color)
        assertEquals(73 * 3, p.layers[1].strokes[0].points.size)
        val state = m.ok("projects_get_state", "projectId" to pid).jsonObject
        assertEquals(1, state["layers"]!!.jsonArray[0].jsonObject["strokeCount"]!!.jsonPrimitive.int)
        assertNull(state["layers"]!!.jsonArray[0].jsonObject["strokes"])
    }

    @Test fun `invalid input is rejected and changes nothing`() {
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "A", "preset" to "1:1").s("projectId")
        val lid = (m.project(pid) as DrawingProject).layers[0].id
        val before = m.project(pid)
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to lid, "points" to pts(1f, 1f), "color" to "blue"), "color")
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to lid, "points" to pts(1f, 1f), "quill" to 3), "Unknown argument")
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to lid), "points")
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to "nope", "points" to pts(1f, 1f)), "No layer")
        val tooMany = JsonArray(List(Limits.MAX_POINTS + 1) { JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(1))) })
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to lid, "points" to tooMany), "at most")
        assertContains(m.err("drawing_create_document", "name" to "B", "width" to 99999, "height" to 10), "width")
        assertContains(m.err("studio_add_text_layer", "projectId" to pid, "text" to "hi"), "drawing project")
        assertContains(m.err("no_such_tool"), "Unknown tool")
        assertEquals(before, m.project(pid))
        assertTrue(m.operationLog().count { !it.ok } >= 7)
    }

    @Test fun `poster flow with an artwork from Drawing Studio`() {
        val m = muse()
        val draw = m.ok("drawing_create_document", "name" to "Hero", "width" to 800, "height" to 800).s("projectId")
        val asset = m.ok("drawing_publish_to_library", "projectId" to draw, "name" to "Hero art")
        assertEquals(draw, asset.s("sourceProjectId"))
        assertEquals(1, m.ok("assets_search", "query" to "hero").jsonArray.size)

        val pid = m.ok("studio_create_design_project", "name" to "Event", "preset" to "4:5", "background" to "#101018").s("projectId")
        val img = m.ok("studio_add_image_layer", "projectId" to pid, "assetId" to asset.s("id")).s("layerId")
        val title = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "NIGHT SHOW\n12 Dec", "fontSize" to 96, "color" to "#FFFFFF", "bold" to true, "align" to "center").s("layerId")
        val band = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "x" to 0, "y" to 1100, "width" to 1080, "height" to 250, "fill" to "#CC000000").s("layerId")
        m.ok("studio_set_layer_order", "projectId" to pid, "layerId" to band, "index" to 0)
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to title, "y" to 1150, "rotation" to -5)
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to img, "fontSize" to 20), "text layers")
        val copy = m.ok("studio_duplicate_layer", "projectId" to pid, "layerId" to title).s("layerId")

        val p = m.project(pid) as DesignProject
        assertEquals(listOf(band, img, title, copy), p.layers.map { it.id })
        val t = p.layers[2] as TextLayer
        assertEquals(1150f, t.y); assertEquals(-5f, t.rotation); assertEquals(2 * 96 * 1.3f, t.height)
        val i = p.layers[1] as ImageLayer
        assertEquals(1080 * 0.6f, i.width) // 800x800 art fitted into 60% of 1080 wide
        assertEquals("#FF101018", p.background)

        val preview = m.ok("projects_render_preview", "projectId" to pid, "maxSize" to 512).jsonObject
        assertEquals("image/png", preview["mimeType"]!!.jsonPrimitive.content)
        assertEquals("AQID", preview["imageBase64"]!!.jsonPrimitive.content)
    }

    @Test fun `undo and redo per project, never past creation`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "P", "preset" to "1:1").s("projectId")
        assertFalse(m.canUndo(pid))
        m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "ellipse")
        m.ok("projects_rename", "projectId" to pid, "name" to "Q")
        m.ok("projects_undo", "projectId" to pid)
        assertEquals("P", m.project(pid)!!.name)
        m.ok("projects_undo", "projectId" to pid)
        assertEquals(0, (m.project(pid) as DesignProject).layers.size)
        assertContains(m.err("projects_undo", "projectId" to pid), "Nothing to undo")
        m.ok("projects_redo", "projectId" to pid)
        assertEquals(1, (m.project(pid) as DesignProject).layers.size)
        m.ok("studio_set_background", "projectId" to pid, "background" to "#000000")
        assertFalse(m.canRedo(pid)) // a new change clears redo
    }

    @Test fun `agent transactions can be rolled back, but not over the user's newer edits`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "Mine", "preset" to "1:1").s("projectId")
        m.ok("studio_add_text_layer", "projectId" to pid, "text" to "by agent", actor = agent)
        m.ok("projects_undo_last_agent_transaction", actor = agent)
        assertEquals(0, (m.project(pid) as DesignProject).layers.size)

        m.ok("studio_add_text_layer", "projectId" to pid, "text" to "by agent", actor = agent)
        m.ok("studio_set_background", "projectId" to pid, "background" to "#FF0000") // the user edits after
        assertContains(m.err("projects_undo_last_agent_transaction", actor = agent), "changed after")
        assertEquals(1, (m.project(pid) as DesignProject).layers.size)

        val made = m.ok("drawing_create_document", "name" to "Agent's", "preset" to "1:1", actor = agent).s("projectId")
        m.ok("projects_undo_last_agent_transaction")
        assertNull(m.project(made)) // rolling back a creation removes the project
        assertFalse(File(dir, "projects/$made.json").exists())
    }

    @Test fun `projects and assets survive a restart, corrupt files are reported`() {
        val m1 = muse()
        val pid = m1.ok("drawing_create_document", "name" to "Keep me", "width" to 300, "height" to 200).s("projectId")
        val lid = (m1.project(pid) as DrawingProject).layers[0].id
        m1.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to lid, "points" to pts(1f, 2f, 3f, 4f))
        m1.ok("drawing_publish_to_library", "projectId" to pid)
        File(dir, "projects/broken.json").writeText("{not json")
        File(dir, "projects/future.json").writeText("""{"kind":"design","id":"f","name":"f","width":10,"height":10,"formatVersion":99}""")

        val m2 = muse()
        assertEquals(m1.project(pid), m2.project(pid))
        assertEquals(1, m2.assets.list().size)
        assertEquals(2, m2.unreadableProjects.size)
        assertFalse(File(dir, "projects/$pid.json.tmp").exists())
    }

    @Test fun `export goes through the platform`() {
        val p = FakePlatform()
        val m = Muse(ProjectStore(File(dir, "p")), AssetStore(File(dir, "a")), p)
        val pid = m.ok("studio_create_design_project", "name" to "Poster/1", "preset" to "9:16").s("projectId")
        assertEquals("Pictures/Muse/Poster_1.png", m.ok("projects_export", "projectId" to pid).s("savedTo"))
        assertEquals("Pictures/Muse/Poster_1.jpg", m.ok("projects_export", "projectId" to pid, "format" to "jpeg").s("savedTo"))
        assertTrue("only applies to drawings" in m.err("projects_export", "projectId" to pid, "layerId" to "x"))
    }

    @Test fun `only the user can delete a project and it can be undone`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "P", "preset" to "1:1").s("projectId")
        assertTrue("Agents cannot delete" in m.err("projects_delete", "projectId" to pid, actor = agent))
        m.ok("projects_delete", "projectId" to pid)
        assertNull(m.project(pid))
        assertFalse(File(dir, "projects/$pid.json").exists())
        m.ok("projects_undo", "projectId" to pid)
        assertEquals("P", m.project(pid)!!.name)
    }

    @Test fun `drawing layer transform moves and scales strokes and image`() {
        val m = muse()
        val r = m.ok("drawing_create_document", "name" to "D", "width" to 1000, "height" to 1000)
        val (pid, lid) = r.s("projectId") to r.s("layerId")
        assertTrue("empty" in m.err("drawing_transform_layer", "projectId" to pid, "layerId" to lid, "dx" to 5))
        m.ok("drawing_create_shape", "projectId" to pid, "layerId" to lid, "shape" to "line", "x" to 100, "y" to 100, "width" to 200, "height" to 0, "size" to 10)
        val b = m.ok("drawing_transform_layer", "projectId" to pid, "layerId" to lid, "dx" to 50, "dy" to 10, "scale" to 2)
            .jsonObject["bounds"]!!.jsonArray.map { it.jsonPrimitive.float }
        assertEquals(listOf(50f, 110f, 450f, 110f), b) // centre 200,100 → widened to 400 px, then shifted
        val s = (m.project(pid) as DrawingProject).layers[0].strokes[0]
        assertEquals(20f, s.size)
        assertEquals(1f, s.points[2]) // pressure untouched
        m.ok("projects_undo", "projectId" to pid)
        assertEquals(100f, (m.project(pid) as DrawingProject).layers[0].strokes[0].points[0])
    }

    @Test fun `design styling - gradient, typography and crop are validated per layer type`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "P", "preset" to "4:5").s("projectId")
        val bg = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "fill" to "#101018", "gradient" to "#3A1C71", "gradientAngle" to 90).s("layerId")
        val t = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "A\nB", "fontSize" to 100, "font" to "serif", "lineSpacing" to 1.5, "shadow" to true).s("layerId")
        val d = m.project(pid) as DesignProject
        assertEquals("#FF3A1C71", (d.layers[0] as ShapeLayer).gradient)
        val text = d.layers[1] as TextLayer
        assertEquals("serif", text.font); assertTrue(text.shadow)
        assertEquals(2 * 100 * 1.3f * 1.5f, text.height, 0.01f)
        assertTrue("only applies to shape" in m.err("studio_update_layer", "projectId" to pid, "layerId" to t, "gradient" to "#FFFFFF"))
        assertTrue("only applies to text" in m.err("studio_update_layer", "projectId" to pid, "layerId" to bg, "font" to "mono"))
        assertTrue("only applies to image" in m.err("studio_update_layer", "projectId" to pid, "layerId" to bg, "crop" to JsonArray(List(4) { JsonPrimitive(0) })))
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to bg, "removeGradient" to true)
        assertNull(((m.project(pid) as DesignProject).layers[0] as ShapeLayer).gradient)

        val asset = m.assets.add("a1", "photo", byteArrayOf(1), "image/png", 1000, 500, null, 0)
        fun crop(vararg v: Number) = JsonArray(v.map { JsonPrimitive(it) })
        assertTrue("less than 10%" in m.err("studio_add_image_layer", "projectId" to pid, "assetId" to asset.id, "crop" to crop(0.5, 0, 0.5, 0)))
        val img = m.ok("studio_add_image_layer", "projectId" to pid, "assetId" to asset.id, "crop" to crop(0.25, 0, 0.25, 0), "width" to 300).s("layerId")
        val il = (m.project(pid) as DesignProject).layers.last() as ImageLayer
        assertEquals(listOf(0.25f, 0f, 0.25f, 0f), il.crop)
        assertEquals(300f, il.height) // cropped to 500x500, so square
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to img, "crop" to crop(0, 0, 0, 0))
        assertNull(((m.project(pid) as DesignProject).layers.last() as ImageLayer).crop)
    }

    @Test fun `video timeline - clips, trims, splits, overlays and audio`() {
        val m = muse()
        val clipA = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val still = m.assets.add("im", "logo", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val song = m.assets.add("au", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 60_000)
        assertEquals("au.mp3", song.fileName)

        assertTrue("even" in m.err("studio_create_video_project", "name" to "V", "width" to 101, "height" to 100))
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        assertTrue("past the end" in m.err("studio_add_video_clip", "projectId" to pid, "assetId" to clipA.id, "trimEndMs" to 9000))
        assertTrue("No video or image asset" in m.err("studio_add_video_clip", "projectId" to pid, "assetId" to song.id))
        val c1 = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to clipA.id, "trimStartMs" to 1000, "trimEndMs" to 6000).s("clipId")
        val c2 = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 2000).s("clipId")
        var v = m.project(pid) as VideoProject
        assertEquals(7000, v.durationMs); assertEquals(listOf(0L, 5000L), v.clipStarts())

        // split at 3 s on the timeline = 4 s into the source
        val split = m.ok("studio_split_clip", "projectId" to pid, "clipId" to c1, "atMs" to 3000)
        v = m.project(pid) as VideoProject
        assertEquals(listOf(1000L to 4000L, 4000L to 6000L, 0L to 2000L), v.clips.map { it.trimStartMs to it.trimEndMs })
        assertTrue("inside the clip" in m.err("studio_split_clip", "projectId" to pid, "clipId" to c2, "atMs" to 100))
        m.ok("studio_move_clip", "projectId" to pid, "clipId" to c2, "index" to 0)
        m.ok("studio_trim_clip", "projectId" to pid, "clipId" to split.s("secondClipId"), "trimEndMs" to 5000, "volume" to 0.5)
        assertTrue("durationMs" in m.err("studio_trim_clip", "projectId" to pid, "clipId" to c2, "trimEndMs" to 100))
        v = m.project(pid) as VideoProject
        assertEquals(listOf(c2, c1, split.s("secondClipId")), v.clips.map { it.id })
        assertEquals(6000, v.durationMs); assertEquals(0.5f, v.clips[2].volume)

        // overlays reuse the design layer tools, with a time window
        val title = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "SUMMER", "startMs" to 500, "endMs" to 2500, actor = agent).s("layerId")
        val logo = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect").s("layerId")
        v = m.project(pid) as VideoProject
        assertEquals(TimeRange(500, 2500), v.timing[title]); assertEquals(TimeRange(0, 6000), v.timing[logo])
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to title, "endMs" to 4000)
        assertEquals(TimeRange(500, 4000), (m.project(pid) as VideoProject).timing[title])
        val copy = m.ok("studio_duplicate_layer", "projectId" to pid, "layerId" to title).s("layerId")
        assertEquals(TimeRange(500, 4000), (m.project(pid) as VideoProject).timing[copy])
        m.ok("studio_delete_layer", "projectId" to pid, "layerId" to copy)
        assertNull((m.project(pid) as VideoProject).timing[copy])
        val poster = m.ok("studio_create_design_project", "name" to "P", "preset" to "1:1").s("projectId")
        assertTrue("only apply to video" in m.err("studio_add_text_layer", "projectId" to poster, "text" to "x", "startMs" to 0))

        // music stops with the video unless told otherwise
        val music = m.ok("studio_add_audio_track", "projectId" to pid, "assetId" to song.id, "startMs" to 1000, "trimStartMs" to 10_000)
        assertEquals(5000, music.jsonObject["lengthMs"]!!.jsonPrimitive.long)
        m.ok("studio_trim_clip", "projectId" to pid, "clipId" to music.s("clipId"), "startMs" to 0, "volume" to 0.3)
        assertEquals(0L, (m.project(pid) as VideoProject).audio[0].startMs)
        m.ok("studio_delete_clip", "projectId" to pid, "clipId" to music.s("clipId"))

        val state = m.ok("projects_get_state", "projectId" to pid).jsonObject
        assertEquals("video", state["kind"]!!.jsonPrimitive.content)
        assertEquals(6000, state["durationMs"]!!.jsonPrimitive.long)
        m.ok("projects_render_preview", "projectId" to pid, "timeMs" to 1500)
        assertTrue("only applies to video" in m.err("projects_render_preview", "projectId" to poster, "timeMs" to 1))
        assertTrue("not available" in m.err("projects_export", "projectId" to pid, "format" to "mp4"))
        assertTrue("needs a video" in m.err("projects_export", "projectId" to poster, "format" to "mp4"))
        assertEquals("idle", m.ok("projects_get_export_status").s("state"))

        // survives a restart, and the agent's edit can be rolled back
        assertEquals(m.project(pid), muse().project(pid))
        val longClip = m.assets.add("long", "long", byteArrayOf(0), "video/mp4", 100, 100, null, 0, durationMs = Limits.MAX_VIDEO_MS)
        assertTrue("at most 10 minutes" in m.err("studio_add_video_clip", "projectId" to pid, "assetId" to longClip.id))
    }

    @Test fun `an agent transaction is undone as a whole, and only if nobody edited since`() {
        val m = muse()
        val other = agentActor("s2")
        val poster = m.ok("studio_create_design_project", "name" to "Old", "preset" to "1:1").s("projectId")
        assertTrue("Only agents" in m.err("projects_begin_agent_transaction", "label" to "x"))
        m.ok("projects_begin_agent_transaction", "label" to "Night show", actor = agent)
        assertTrue("already open" in m.err("projects_begin_agent_transaction", "label" to "y", actor = agent))
        val art = m.ok("drawing_create_document", "name" to "Art", "width" to 100, "height" to 100, actor = agent).s("projectId")
        m.ok("studio_add_text_layer", "projectId" to poster, "text" to "A", actor = agent)
        m.ok("projects_rename", "projectId" to poster, "name" to "New", actor = agent)
        m.ok("studio_add_text_layer", "projectId" to poster, "text" to "lone", actor = other) // another agent, outside the transaction
        m.ok("projects_end_agent_transaction", actor = agent)
        assertTrue("No transaction" in m.err("projects_end_agent_transaction", actor = agent))

        // the newest agent change is the lone one from s2: undone alone
        assertTrue("studio_add_text_layer" in m.ok("projects_undo_last_agent_transaction").jsonObject["undone"]!!.jsonPrimitive.content)
        // a user edit after the transaction blocks it, and nothing changes
        m.ok("studio_set_background", "projectId" to poster, "background" to "#000000")
        assertTrue("changed after" in m.err("projects_undo_last_agent_transaction"))
        assertNotNull(m.project(art))
        m.ok("projects_undo", "projectId" to poster)
        val r = m.ok("projects_undo_last_agent_transaction").jsonObject["undone"]!!.jsonPrimitive.content
        assertTrue("'Night show' (3 change(s))" in r, r)
        assertNull(m.project(art))
        assertEquals("Old", m.project(poster)!!.name)
        assertEquals(0, (m.project(poster) as DesignProject).layers.size)
        assertFalse(m.canUndoAgent())
    }

    @Test fun `every template builds a valid, editable project that survives a reload`() {
        val m = muse()
        val list = m.ok("templates_list").jsonObject["templates"]!!.jsonArray
        assertEquals(TEMPLATES.size, list.size)
        for (t in TEMPLATES) {
            val pid = m.ok("studio_create_from_template", "templateId" to t.id).s("projectId")
            val p = m.project(pid) as LayeredProject
            assertEquals(t.title, p.name)
            assertEquals(p.layers.size, p.layers.map { it.id }.toSet().size, t.id)
            p.layers.forEach { l -> assertTrue(l.x >= 0 && l.y >= 0 && l.x + l.width <= p.width && l.y + l.height <= p.height, "${t.id}/${l.name} off canvas") }
            if (p is VideoProject) assertEquals(p.layers.map { it.id }.toSet(), p.timing.keys)
            assertEquals(p, museJson.decodeFromString<Project>(museJson.encodeToString<Project>(p)))
            val text = p.layers.filterIsInstance<TextLayer>().first()
            m.ok("studio_update_layer", "projectId" to pid, "layerId" to text.id, "text" to "Mine")
        }
        assertTrue(m.err("studio_create_from_template", "templateId" to "nope").contains("must be one of"))
    }

    @Test fun `keyframes ease between keys, hold outside them and follow the overlay window`() {
        val keys = listOf(Keyframe(0, opacity = 0f), Keyframe(1000, dx = 100f, scale = 2f))
        assertEquals(0f, keyAt(keys, -50)!!.opacity)
        assertEquals(0.5f, keyAt(keys, 500)!!.opacity, 1e-4f)
        assertEquals(50f, keyAt(keys, 500)!!.dx, 1e-4f)
        assertEquals(100f, keyAt(keys, 5000)!!.dx)
        assertEquals(0.25f, keyAt(listOf(Keyframe(0), Keyframe(1000, dx = 1f, easing = "ease_in")), 500)!!.dx, 1e-4f)

        val l = ShapeLayer("s", "s", 100f, 100f, 200f, 100f)
        val v = VideoProject("v", "v", 1080, 1920, layers = listOf(l), timing = mapOf("s" to TimeRange(2000, 4000)), keyframes = mapOf("s" to keys))
        assertSame(l, v.copy(keyframes = emptyMap()).animated(l, 2500))
        val mid = v.animated(l, 2500) // 500 ms into the window
        assertEquals(300f, mid.width, 1e-3f)
        assertEquals(100f + 50f - 50f, mid.x, 1e-3f) // offset 50, grown 100 around the centre
        assertEquals(0.5f, mid.opacity, 1e-4f)
    }

    @Test fun `animation tools write, combine and clear keyframes and deleting the overlay drops them`() {
        val m = muse()
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        val lid = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "Hi", "startMs" to 0, "endMs" to 3000).s("layerId")
        m.ok("studio_apply_animation", "projectId" to pid, "layerId" to lid, "animation" to "pop", "durationMs" to 1000)
        m.ok("studio_apply_animation", "projectId" to pid, "layerId" to lid, "animation" to "fade_out")
        val keys = (m.project(pid) as VideoProject).keyframes[lid]!!
        assertEquals(listOf(0L, 700L, 1000L, 2499L, 2999L), keys.map { it.atMs })
        m.ok("studio_set_keyframe", "projectId" to pid, "layerId" to lid, "atMs" to 700, "scale" to 1.2)
        assertEquals(1.2f, (m.project(pid) as VideoProject).keyframes[lid]!!.first { it.atMs == 700L }.scale, 1e-4f)
        assertTrue(m.err("studio_apply_animation", "projectId" to pid, "layerId" to lid, "animation" to "spin").contains("must be one of"))
        m.ok("studio_clear_keyframes", "projectId" to pid, "layerId" to lid)
        assertNull((m.project(pid) as VideoProject).keyframes[lid])
        m.ok("studio_apply_animation", "projectId" to pid, "layerId" to lid, "animation" to "fade_in")
        m.ok("studio_delete_layer", "projectId" to pid, "layerId" to lid)
        assertTrue((m.project(pid) as VideoProject).keyframes.isEmpty())
        // projects saved before keyframes existed still load
        assertEquals(emptyMap(), museJson.decodeFromString<Project>("""{"kind":"video","id":"a","name":"a","width":2,"height":2}""").let { (it as VideoProject).keyframes })
    }

    @Test fun `color matrix, fades and the effect tools`() {
        assertNull(colorMatrix(null))
        assertNull(colorMatrix(Adjust()))
        val grey = colorMatrix(Adjust(saturation = -1f))!!
        assertEquals(grey[0], grey[5], 1e-6f) // every channel takes the same luminance mix
        assertEquals(0.7152f, grey[1], 1e-4f)
        assertTrue(colorMatrix(null, fade = 0f)!!.take(15).all { it == 0f }) // fully faded is black
        assertEquals(0.2f, colorMatrix(Adjust(brightness = 0.2f))!![4], 1e-6f)

        val v = VideoProject("v", "v", 2, 2, clips = listOf(VideoClip("a", "x", 0, 2000), VideoClip("b", "x", 0, 2000, transition = "fade")))
        assertEquals(1f, v.fadeAt(0, 0))
        assertEquals(0.5f, v.fadeAt(0, 1800), 1e-4f)
        assertEquals(0f, v.fadeAt(1, 0))
        assertEquals(1f, v.fadeAt(1, 1000))

        val m = muse()
        val vid = m.ok("studio_create_video_project", "name" to "V", "preset" to "9:16").s("projectId")
        val text = m.ok("studio_add_text_layer", "projectId" to vid, "text" to "Hi").s("layerId")
        assertTrue(m.err("studio_update_layer", "projectId" to vid, "layerId" to text, "blend" to "multiply").contains("design projects only"))
        assertTrue(m.err("studio_update_layer", "projectId" to vid, "layerId" to text, "brightness" to 0.2).contains("image layers"))
        val des = m.ok("studio_create_design_project", "name" to "D", "preset" to "1:1").s("projectId")
        val shape = m.ok("studio_add_shape_layer", "projectId" to des, "shape" to "rect").s("layerId")
        m.ok("studio_update_layer", "projectId" to des, "layerId" to shape, "blend" to "screen")
        assertEquals("screen", (m.project(des) as DesignProject).layers[0].blend)
        val img = m.assets.add("im", "logo", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val clip = m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to img.id).s("clipId")
        m.ok("studio_set_clip_look", "projectId" to vid, "clipId" to clip, "saturation" to -1, "transition" to "fade")
        assertEquals(VideoClip(clip, img.id, 0, 3000, adjust = Adjust(saturation = -1f), transition = "fade"), (m.project(vid) as VideoProject).clips[0])
        m.ok("studio_set_clip_look", "projectId" to vid, "clipId" to clip, "saturation" to 0)
        assertNull((m.project(vid) as VideoProject).clips[0].adjust) // back to neutral is stored as none
    }

    @Test fun `rulers snap a wobbly stroke onto a parallel line or a concentric circle`() {
        val wobbly = listOf(0f, 10f, 1f, 5f, 12f, 0.5f, 10f, 9f, 1f)
        val line = snap(wobbly, 3, Ruler(false, 0f, 0f, 100f, 0f)) // horizontal ruler: y stays at the start's 10
        assertEquals(listOf(0f, 10f, 1f, 5f, 10f, 0.5f, 10f, 10f, 1f), line)
        val ring = snap(listOf(10f, 0f, 1f, 0f, 20f, 1f), 3, Ruler(true, 0f, 0f, 50f, 0f)) // radius taken from the start: 10
        assertEquals(0f, ring[3], 1e-4f); assertEquals(10f, ring[4], 1e-4f)
    }

    @Test fun `focus lines run through the centre and an ellipse ruler keeps its squash`() {
        // radial round (0,0): a stroke starting at (10,10) stays on the diagonal
        val ray = snap(listOf(10f, 10f, 1f, 30f, 10f, 1f), 3, Ruler(false, 0f, 0f, 0f, 0f, radial = true))
        assertEquals(20f, ray[3], 1e-4f); assertEquals(20f, ray[4], 1e-4f)
        // ellipse with long axis along x (100) and squash 0.5: started at (10,0), a point straight up lands at (0,5)
        val oval = snap(listOf(10f, 0f, 1f, 0f, 30f, 1f), 3, Ruler(true, 0f, 0f, 100f, 0f, squash = 0.5f))
        assertEquals(0f, oval[3], 1e-4f); assertEquals(5f, oval[4], 1e-4f)
        assertEquals(listOf(0f to 0f, 100f to 0f, 0f to 50f), Ruler(true, 0f, 0f, 100f, 0f, squash = 0.5f).handles)
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 200, "height" to 200).s("projectId")
        m.ok("drawing_set_guides", "projectId" to d, "ruler" to buildJsonObject { put("type", "ellipse"); put("x1", 10); put("y1", 10); put("x2", 90); put("y2", 10); put("squash", 0.3) })
        assertEquals(0.3f, (m.project(d) as DrawingProject).guides!!.ruler!!.squash, 1e-4f)
        m.ok("drawing_set_guides", "projectId" to d, "ruler" to buildJsonObject { put("type", "radial"); put("x1", 50); put("y1", 50) })
        assertTrue((m.project(d) as DrawingProject).guides!!.ruler!!.radial)
    }

    @Test fun `action lines are tapered strokes closing in on the focus or streaking one way`() {
        val focus = actionLines(200, 100, "focus", 100f, 50f, 0f, 12, 0.5f, 0f, 1)
        assertEquals(12, focus.size)
        focus.forEach { pts ->
            val (x0, y0) = pts[0] - 100f to pts[1] - 50f
            val (x1, y1) = pts[pts.size - 3] - 100f to pts[pts.size - 2] - 50f
            assertTrue(kotlin.math.hypot(x0, y0) > 111f) // starts beyond the far corner
            assertEquals(kotlin.math.hypot(x0, y0) / 2, kotlin.math.hypot(x1, y1), 0.5f) // stops halfway in
            assertEquals(1f, pts[2]); assertEquals(0f, pts.last()) // thick outside, thin inside
        }
        val speed = actionLines(200, 100, "speed", 0f, 0f, 0f, 10, 0.3f, 0f, 1)
        speed.forEach { pts -> assertEquals(pts[1], pts[pts.size - 2], 1e-3f) } // horizontal
        assertEquals(actionLines(200, 100, "focus", 0f, 0f, 0f, 20, 0.4f, 1f, 7), actionLines(200, 100, "focus", 0f, 0f, 0f, 20, 0.4f, 1f, 7))
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100).s("projectId")
        val lid = (m.project(pid) as DrawingProject).layers.last().id
        assertEquals(30, m.ok("drawing_action_lines", "projectId" to pid, "layerId" to lid, "count" to 30, "color" to "#FF2040").jsonObject["strokes"]!!.jsonPrimitive.int)
        assertEquals(30, (m.project(pid) as DrawingProject).layers.last().strokes.count { it.color == "#FFFF2040" })
        assertContains(m.err("drawing_action_lines", "projectId" to pid, "layerId" to lid, "kind" to "zoom"), "focus, speed")
    }

    @Test fun `comic panels lay out, divide along a line, clip a layer and go away cleanly`() {
        val grid = panelGrid(100, 200, 2, 1, 10f, 10f)
        assertEquals(listOf(10f, 10f, 90f, 10f, 90f, 95f, 10f, 95f), grid[0]); assertEquals(105f, grid[1][1])
        val (top, bottom) = dividePanel(listOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f), 0f, 50f, 100f, 50f, 10f)!!
        assertEquals(4500f, area(top), 1f); assertEquals(4500f, area(bottom), 1f)
        assertTrue(inside(top, 50f, 70f) != inside(bottom, 50f, 70f))
        assertNull(dividePanel(listOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f), 0f, 150f, 100f, 150f, 10f)) // misses
        val (a, b) = dividePanel(listOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f), 0f, 30f, 100f, 70f, 0f)!! // slanted: two quads
        assertEquals(10000f, area(a) + area(b), 1f)

        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "Ep", "width" to 800, "height" to 2400).s("projectId")
        val art = (m.project(pid) as DrawingProject).layers.last().id
        val r = m.ok("drawing_panels", "projectId" to pid, "action" to "layout", "rows" to 3, "cols" to 1)
        val lid = r.s("layerId"); val ids = r.jsonObject["panelIds"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(3, ids.size); assertEquals("Panels", (m.project(pid) as DrawingProject).layers.last().name)
        val cut = m.ok("drawing_panels", "projectId" to pid, "action" to "divide", "panelId" to ids[0], "x1" to 400, "y1" to 0, "x2" to 400, "y2" to 2400)
        assertEquals(4, cut.jsonObject["panelIds"]!!.jsonArray.size)
        assertContains(m.err("drawing_panels", "projectId" to pid, "action" to "divide", "panelId" to ids[1], "x1" to 0, "y1" to 5, "x2" to 800, "y2" to 5), "does not cut")
        m.ok("drawing_panels", "projectId" to pid, "action" to "update", "panelId" to ids[1], "border" to 0, "color" to "#FF2244")
        assertEquals(0f, (m.project(pid) as DrawingProject).layers.last().panels.first { it.id == ids[1] }.border)
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to art, "inPanel" to ids[1])
        assertEquals(ids[1], (m.project(pid) as DrawingProject).layers.first { it.id == art }.inPanel)
        assertContains(m.err("drawing_update_layer", "projectId" to pid, "layerId" to art, "inPanel" to "nope"), "No panel")
        m.ok("drawing_panels", "projectId" to pid, "action" to "delete", "panelId" to ids[1])
        assertNull((m.project(pid) as DrawingProject).layers.first { it.id == art }.inPanel) // freed when its panel goes
        // moving the panel layer moves the borders; a new layout replaces them
        m.ok("drawing_transform_layer", "projectId" to pid, "layerId" to lid, "dx" to 10)
        assertEquals(42f, (m.project(pid) as DrawingProject).layers.first { it.id == lid }.panels.first().points[0], 0.01f)
        m.ok("drawing_panels", "projectId" to pid, "action" to "layout", "layerId" to lid, "rows" to 1, "cols" to 2)
        assertEquals(2, (m.project(pid) as DrawingProject).layers.first { it.id == lid }.panels.size)
        // balloons turn; the shaky one is a shape; series and episode
        val bal = m.ok("drawing_add_balloon", "projectId" to pid, "text" to "BOOM", "x" to 400, "y" to 300, "shape" to "wavy", "rotation" to -15).s("balloonId")
        assertEquals(-15f, (m.project(pid) as DrawingProject).layers.flatMap { it.balloons }.first { it.id == bal }.rotation)
        m.ok("drawing_set_series", "projectId" to pid, "series" to " Moon Road ", "episode" to 3)
        (m.project(pid) as DrawingProject).let { assertEquals("Moon Road" to 3, it.series to it.episode) }
        m.ok("drawing_set_series", "projectId" to pid, "series" to "")
        (m.project(pid) as DrawingProject).let { assertNull(it.series); assertNull(it.episode) }
    }

    @Test fun `flood fill stops at lines and tucks under their soft edge`() {
        val w = 5; val ink = 0xFF000000.toInt(); val red = 0xFFFF0000.toInt()
        val px = IntArray(w * 3).also { for (y in 0 until 3) it[y * w + 2] = ink } // a vertical line at x = 2
        px[7] = 0x80000000.toInt() // soft edge pixel on the line
        floodFill(px, w, 3, 0, 0, red)
        assertEquals(red, px[0]); assertEquals(red, px[1]); assertEquals(0, px[3]) // right of the line stays empty
        assertEquals(ink, px[2]) // the line keeps its colour
        assertEquals(0xFF, px[7] ushr 24); assertTrue(px[7] and 0xFF0000 != 0) // soft edge now sits on red
        assertEquals(listOf(90f, 5f, 1f), mirrored(listOf(10f, 5f, 1f), 50f))
    }

    @Test fun `layers duplicate, merge down, blend, clip, fill and mirror`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val id = d.s("projectId"); val base = d.s("layerId")
        fun doc() = m.project(id) as DrawingProject
        m.ok("drawing_draw_stroke", "projectId" to id, "layerId" to base, "points" to pts(10f, 10f, 20f, 20f), "mirror" to true)
        assertEquals(90f, doc().layers[0].strokes[1].points[0])
        m.ok("drawing_fill", "projectId" to id, "layerId" to base, "x" to 50, "y" to 50, "color" to "#FF0000")
        assertEquals("fill", doc().layers[0].strokes.last().brush)
        val copy = m.ok("drawing_duplicate_layer", "projectId" to id, "layerId" to base).s("layerId")
        assertEquals(listOf(base, copy), doc().layers.map { it.id })
        assertTrue(doc().layers[1].strokes.map { it.id }.none { it in doc().layers[0].strokes.map { s -> s.id } })
        m.ok("drawing_update_layer", "projectId" to id, "layerId" to copy, "blend" to "multiply", "clip" to true)
        assertEquals("multiply" to true, doc().layers[1].let { it.blend to it.clip })
        m.ok("drawing_update_layer", "projectId" to id, "layerId" to copy, "blend" to "color_dodge")
        assertTrue(m.err("drawing_update_layer", "projectId" to id, "layerId" to copy, "blend" to "glow").contains("color_dodge"))
        assertTrue(m.err("drawing_merge_down", "projectId" to id, "layerId" to base).contains("no layer below"))
        m.ok("drawing_merge_down", "projectId" to id, "layerId" to copy)
        val merged = doc().layers.single()
        assertEquals(base, merged.id); assertTrue(merged.strokes.isEmpty()); assertEquals(100f, merged.image!!.width)
        m.ok("projects_undo", "projectId" to id)
        assertEquals(2, doc().layers.size)
    }

    @Test fun `lasso cuts strokes at its edge, transforms turn and mirror, time-lapse replays in paint order`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val id = d.s("projectId"); val l = d.s("layerId")
        fun doc() = m.project(id) as DrawingProject
        m.ok("drawing_draw_stroke", "projectId" to id, "layerId" to l, "points" to pts(10f, 50f, 30f, 50f, 70f, 50f, 90f, 50f))
        val lasso = JsonArray(listOf(0f to 0f, 50f to 0f, 50f to 100f, 0f to 100f).map { (x, y) -> JsonArray(listOf(JsonPrimitive(x), JsonPrimitive(y))) })
        assertEquals(1, m.ok("drawing_selection", "projectId" to id, "layerId" to l, "lasso" to lasso, "dy" to 10).s("selected").toInt())
        val (left, right) = doc().layers[0].strokes
        assertEquals(listOf(10f, 60f, 1f, 30f, 60f, 1f), left.points) // the inside half moved down
        assertEquals(70f, right.points[0]); assertEquals(50f, right.points[1])
        val cut = m.ok("drawing_selection", "projectId" to id, "layerId" to l, "lasso" to lasso, "action" to "new_layer").s("layerId")
        assertEquals(listOf(1, 1), doc().layers.map { it.strokes.size }); assertEquals(cut, doc().layers[1].id)
        assertTrue(m.err("drawing_selection", "projectId" to id, "layerId" to l, "lasso" to lasso, "action" to "delete").contains("Nothing"))
        // copy: the original stays, the copy lands on a new layer mirrored around x = 50, like a second eye
        val rightHalf = JsonArray(listOf(50f to 0f, 100f to 0f, 100f to 100f, 50f to 100f).map { (x, y) -> JsonArray(listOf(JsonPrimitive(x), JsonPrimitive(y))) })
        val eye = m.ok("drawing_selection", "projectId" to id, "layerId" to l, "lasso" to rightHalf, "action" to "copy", "flipX" to true, "pivotX" to 50).s("layerId")
        assertEquals(listOf(l, eye, cut), doc().layers.map { it.id })
        assertEquals(1, doc().layers[0].strokes.size)
        assertEquals(listOf(30f, 50f, 1f, 10f, 50f, 1f), doc().layers[1].strokes[0].points)
        m.ok("projects_undo", "projectId" to id)

        // turn 90° around (50, 50): (70, 50) → (50, 70); then mirror left-right: x 50 stays
        m.ok("drawing_transform_layer", "projectId" to id, "layerId" to l, "rotation" to 90, "pivotX" to 50, "pivotY" to 50)
        assertEquals(50f, doc().layers[0].strokes[0].points[0], 1e-3f); assertEquals(70f, doc().layers[0].strokes[0].points[1], 1e-3f)

        m.ok("drawing_gradient", "projectId" to id, "layerId" to cut, "x1" to 0, "y1" to 0, "x2" to 100, "y2" to 0, "shape" to "radial")
        m.ok("drawing_update_layer", "projectId" to id, "layerId" to cut, "hue" to 90, "blur" to 4)
        assertEquals(90f, doc().layers[1].adjust!!.hue); assertEquals(4f, doc().layers[1].blur)
        val p = doc()
        assertEquals("radial", p.paintOrder().last().let { (li, si) -> p.layers[li].strokes[si].brush })
        assertEquals(0, p.upTo(0).layers.sumOf { it.strokes.size }); assertEquals(3, p.upTo(99).layers.sumOf { it.strokes.size })
    }

    @Test fun `blur keeps colour and spreads alpha, hue turns red towards green`() {
        val px = IntArray(9).also { it[4] = 0xFFFF0000.toInt() }
        blur(px, 3, 3, 1)
        assertEquals(0xFF0000, px[0] and 0xFFFFFF); assertTrue(px[0] ushr 24 in 1..254)
        val m = colorMatrix(Adjust(hue = 120f))!!
        assertTrue(m[5] > 0.4f && m[0] < 0f) // red input lands mostly in green
    }

    @Test fun `smoothing steadies the middle and keeps the ends and pressure`() {
        val zigzag = listOf(0f, 0f, 1f, 10f, 10f, 0.5f, 20f, 0f, 1f, 30f, 10f, 1f, 40f, 0f, 1f)
        val s = smooth(zigzag, 3, 1)
        assertEquals(zigzag.take(3), s.take(3)); assertEquals(zigzag.takeLast(3), s.takeLast(3))
        assertEquals(10f / 3, s[4], 1e-4f) // y of the 2nd point: (0 + 10 + 0) / 3
        assertEquals(0.5f, s[5]) // pressure untouched
        assertEquals(zigzag, smooth(zigzag, 3, 0))

        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        m.ok("drawing_draw_stroke", "projectId" to d.s("projectId"), "layerId" to d.s("layerId"), "points" to pts(1f, 1f, 9f, 9f), "brush" to "airbrush")
        assertEquals("airbrush", (m.project(d.s("projectId")) as DrawingProject).layers[0].strokes[0].brush)
        assertTrue(m.err("drawing_draw_stroke", "projectId" to d.s("projectId"), "layerId" to d.s("layerId"), "points" to pts(1f, 1f), "brush" to "crayon").contains("must be one of"))
    }

    @Test fun `a backup restores everything, never overwrites, and a bad zip changes nothing`() {
        val a = muse()
        val img = a.assets.add("im1", "logo", byteArrayOf(7, 8, 9), "image/png", 5, 5, null, 0)
        val poster = a.ok("studio_create_design_project", "name" to "Poster", "preset" to "4:5").s("projectId")
        a.ok("studio_add_image_layer", "projectId" to poster, "assetId" to img.id)
        a.ok("drawing_create_document", "name" to "Sketch", "preset" to "1:1")
        val zip = java.io.ByteArrayOutputStream().also { a.exportBundle(it) }.toByteArray()

        val dir2 = Files.createTempDirectory("muse2").toFile()
        val b = Muse(ProjectStore(File(dir2, "projects")), AssetStore(File(dir2, "assets")), FakePlatform(), newId = { "b${++n}" }, clock = { 1000L })
        assertEquals(ImportResult(2, 1, 0), b.importBundle(zip.inputStream(), dir2))
        assertEquals(a.projectList().toSet(), b.projectList().toSet())
        assertContentEquals(byteArrayOf(7, 8, 9), b.assets.file(b.assets.get("im1")!!).readBytes())

        assertEquals(ImportResult(2, 0, 2), b.importBundle(zip.inputStream(), dir2)) // again: copies with new ids
        assertEquals(4, b.projectList().size)
        assertEquals(poster, b.project(poster)!!.id) // the original is untouched

        fun zipOf(vararg entries: Pair<String, String>) = java.io.ByteArrayOutputStream().also { o ->
            java.util.zip.ZipOutputStream(o).use { z -> entries.forEach { (k, v) -> z.putNextEntry(java.util.zip.ZipEntry(k)); z.write(v.toByteArray()); z.closeEntry() } }
        }.toByteArray()
        fun refused(zip: ByteArray) = assertFailsWith<CommandException> { b.importBundle(zip.inputStream(), dir2) }.message!!
        assertContains(refused(zipOf("muse-bundle.json" to """{"format":1}""", "../evil.txt" to "x")), "unexpected file")
        // ids become file names: a "../" id would write outside the app's folders
        val evilAsset = """[{"id":"../../shared_prefs/agent","name":"x","mimeType":"application/xml","fileName":"x.png","width":1,"height":1,"sizeBytes":1,"createdAt":0}]"""
        assertContains(refused(zipOf("muse-bundle.json" to """{"format":1}""", "assets/index.json" to evilAsset, "assets/x.png" to "x")), "bad id")
        assertContains(refused(zipOf("muse-bundle.json" to """{"format":1}""", "projects/x.json" to "{broken")), "damaged")
        assertContains(refused(zipOf("muse-bundle.json" to """{"format":9}""")), "newer Muse")
        // a 0 px canvas cannot be drawn: restoring it would close the app on every start
        val zero = museJson.encodeToString(Project.serializer(), DrawingProject("z", "Zero", 0, 0, "#FFFFFFFF"))
        assertContains(refused(zipOf("muse-bundle.json" to """{"format":1}""", "projects/z.json" to zero)), "outside 1..")
        // ...and one already on disk is listed as unreadable instead of opened
        File(dir2, "saved").apply { mkdirs(); File(this, "z.json").writeText(zero) }.let { d ->
            assertEquals(emptyList(), ProjectStore(d).loadAll()); assertContains(ProjectStore(d).apply { loadAll() }.unreadable.single(), "outside")
        }
        assertContains(refused(zipOf("projects/x.json" to "{}")), "muse-bundle.json")
        assertEquals(4, b.projectList().size)
        assertTrue(dir2.listFiles()!!.none { it.name.startsWith("import-") }) // scratch cleaned up
    }

    @Test fun `groups move, align, distribute and copy as one, typography is validated and kept`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "Arrange", "preset" to "1:1").s("projectId")
        fun shape(x: Int, y: Int, w: Int = 100) = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "x" to x, "y" to y, "width" to w, "height" to 100).s("layerId")
        val a = shape(0, 0); val b = shape(500, 300); val c = shape(900, 900, 50); val d = shape(200, 600)
        fun ids(vararg i: String) = JsonArray(i.map(::JsonPrimitive))
        fun doc() = m.project(pid) as DesignProject
        fun l(id: String) = doc().layers.first { it.id == id }

        assertContains(m.err("studio_group_layers", "projectId" to pid, "layerIds" to ids(a)), "at least 2")
        assertContains(m.err("studio_group_layers", "projectId" to pid, "layerIds" to ids(a, "nope")), "nope")
        val g = m.ok("studio_group_layers", "projectId" to pid, "layerIds" to ids(a, c)).s("groupId")
        assertEquals(listOf(b, a, c, d), doc().layers.map { it.id }) // gathered at the topmost member
        assertEquals(g, l(a).group); assertEquals(null, l(b).group)

        // a group aligns as one unit: its box's left edge goes to the canvas edge
        m.ok("studio_align_layers", "projectId" to pid, "layerIds" to ids(a, c, b), "edge" to "right", "to" to "canvas")
        assertEquals(1080f - 950f, l(a).x); assertEquals(1030f, l(c).x); assertEquals(980f, l(b).x)
        m.ok("studio_align_layers", "projectId" to pid, "layerIds" to ids(b, d), "edge" to "top")
        assertEquals(300f, l(d).y)

        // distribute: outermost stay, equal gaps
        val e = shape(0, 0); val f = shape(100, 0); val h = shape(980, 0)
        m.ok("studio_distribute_layers", "projectId" to pid, "layerIds" to ids(e, f, h), "axis" to "horizontal")
        assertEquals(0f, l(e).x); assertEquals(490f, l(f).x); assertEquals(980f, l(h).x)
        assertContains(m.err("studio_distribute_layers", "projectId" to pid, "layerIds" to ids(e, f), "axis" to "vertical"), "at least 3")

        // scale 2 around the selection centre
        m.ok("studio_transform_layers", "projectId" to pid, "layerIds" to ids(e, f), "scale" to 2)
        assertEquals(200f, l(e).width); assertEquals(-295f, l(e).x) // centre 50 is 245 left of the pair centre 295, doubled

        val copies = m.ok("studio_duplicate_layers", "projectId" to pid, "layerIds" to ids(a, c)).jsonObject["layerIds"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(2, copies.size)
        val ng = l(copies[0]).group
        assertTrue(ng != null && ng != g && l(copies[1]).group == ng)
        m.ok("studio_ungroup", "projectId" to pid, "layerId" to a)
        assertEquals(null, l(c).group); assertEquals(ng, l(copies[1]).group)
        m.ok("studio_delete_layers", "projectId" to pid, "layerIds" to ids(*copies.toTypedArray()))
        assertEquals(7, doc().layers.size)
        m.ok("projects_undo", "projectId" to pid)
        assertEquals(9, doc().layers.size)

        // snapping to canvas centre and to another layer's edge
        val s = doc().snapMove(setOf(b), 3f, 0f, 8f)
        assertEquals(0f, s.dx) // b's right edge (1080) already on the canvas edge; small drags hold
        val moved = doc().snapMove(setOf(d), -195f, 0f, 8f) // d at x=200 -> left edge 5 snaps to 0
        assertEquals(-200f, moved.dx); assertTrue(0f in moved.xs)

        // typography
        val t = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "Hi", "letterSpacing" to 0.1, "italic" to true, "outlineWidth" to 4, "outlineColor" to "#000000", "background" to "#FFCC00", "font" to "cursive").s("layerId")
        var tl = l(t) as TextLayer
        assertEquals(0.1f, tl.letterSpacing); assertTrue(tl.italic); assertEquals("#FFFFCC00", tl.background); assertEquals("cursive", tl.font)
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to t, "fontAsset" to "x"), "No font asset")
        val font = m.assets.add("fnt", "Brand.ttf", byteArrayOf(0, 1, 0, 0), "font/ttf", 0, 0, null, 1L)
        assertEquals("font", font.type)
        assertEquals("font/otf", fontMime("OTTO".toByteArray())); assertEquals("font/ttf", fontMime(byteArrayOf(0, 1, 0, 0))); assertEquals(null, fontMime("\u0089PNG".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(1, m.ok("assets_search", "type" to "font").jsonArray.size)
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to t, "fontAsset" to "fnt", "removeBackground" to true, "caps" to true)
        tl = l(t) as TextLayer
        assertEquals("fnt", tl.fontAsset); assertEquals(null, tl.background); assertTrue(tl.caps); assertTrue(tl.italic)
        val group2 = m.ok("studio_group_layers", "projectId" to pid, "layerIds" to ids(t, b)).s("groupId")
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to t, "fontSize" to 80)
        assertEquals(group2, l(t).group) // editing a member keeps it in its group
        val m2 = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), FakePlatform())
        assertEquals("fnt", ((m2.project(pid) as DesignProject).layers.first { it.id == t } as TextLayer).fontAsset)
    }

    @Test fun `custom brushes, presets, favourites, materials and brush files`() {
        val m = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), FakePlatform(), newId = { "id${++n}" }, clock = { 1000L }, library = BrushLibrary(File(dir, "library.json")))
        val id = m.ok("drawing_create_document", "name" to "B", "width" to 400, "height" to 400).s("projectId")
        val layer = (m.project(id) as DrawingProject).layers.last().id
        m.ok("drawing_draw_stroke", "projectId" to id, "layerId" to layer, "points" to pts(10f, 10f, 200f, 200f), "tip" to "builtin:star", "spacing" to 0.8, "taperEnd" to 0.5, "texture" to "builtin:paper")
        val st = (m.project(id) as DrawingProject).layers.last().strokes.last()
        assertEquals("builtin:star", st.spec!!.tip); assertEquals(0.5f, st.spec!!.taperEnd); assertEquals("builtin:paper", st.spec!!.texture)
        assertContains(m.err("drawing_draw_stroke", "projectId" to id, "layerId" to layer, "points" to pts(1f, 1f), "tip" to "nope"), "No stamp material")
        assertContains(m.err("drawing_draw_stroke", "projectId" to id, "layerId" to layer, "points" to pts(1f, 1f), "texture" to "builtin:star"), "No texture")
        // a preset sets the brush; arguments override it
        m.ok("drawing_draw_stroke", "projectId" to id, "layerId" to layer, "points" to pts(1f, 1f, 5f, 5f), "preset" to "chisel", "size" to 3)
        val ch = (m.project(id) as DrawingProject).layers.last().strokes.last()
        assertEquals(0.2f, ch.spec!!.roundness); assertEquals(3f, ch.size)
        m.ok("drawing_fill", "projectId" to id, "layerId" to layer, "x" to 300, "y" to 50, "pattern" to "builtin:dots")
        assertEquals("builtin:dots", (m.project(id) as DrawingProject).layers.last().strokes.last().spec!!.texture)

        val saved = m.ok("brushes_save_preset", "name" to "My ink", "from" to "ink", "taperStart" to 0.4, "size" to 14).s("id")
        assertContains(m.err("brushes_save_preset", "name" to "x", "id" to "pen"), "Built-in")
        assertContains(m.err("brushes_delete_preset", "id" to "pen"), "Built-in")
        m.ok("brushes_set_favorite", "id" to saved, "favorite" to true)
        val list = m.ok("brushes_list").jsonArray
        assertEquals(saved, list[0].s("id")) // favourites first
        assertEquals(0.4f, m.library.preset(saved)!!.spec!!.taperStart); assertEquals(0.3f, m.library.preset(saved)!!.spec!!.taperEnd) // kept from 'ink'

        val png = m.assets.add("stampimg", "Splat", byteArrayOf(1, 2, 3), "image/png", 10, 10, null, 1L)
        m.ok("materials_add", "assetId" to png.id, "kind" to "stamp", "name" to "Splat")
        m.ok("brushes_save_preset", "name" to "Splatter", "tip" to "stampimg", "scatter" to 1)
        assertEquals(1, m.ok("materials_list", "kind" to "stamp").jsonArray.count { !it.jsonObject["builtin"]!!.jsonPrimitive.boolean })

        val file = m.ok("brushes_export").s("data")
        assertTrue("\"muse-brushes\"" in file && "AQID" in file) // the stamp image travels with it
        // a fresh install imports them as new presets with their own material
        val dir2 = File(dir, "other").apply { mkdirs() }
        val m2 = Muse(ProjectStore(File(dir2, "p")), AssetStore(File(dir2, "a")), FakePlatform(), newId = { "x${++n}" }, library = BrushLibrary(null))
        val ids = m2.ok("brushes_import", "data" to file).jsonObject["presetIds"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(2, ids.size)
        val splat = ids.map { m2.library.preset(it)!! }.first { it.name == "Splatter" }
        val mat = m2.library.material(splat.spec!!.tip)!!
        assertEquals("stamp", mat.kind); assertTrue(m2.assets.get(mat.id)!!.hidden)
        assertContains(m2.err("brushes_import", "data" to "{\"format\":\"other\"}"), "not a Muse brush file")
        assertContains(m2.err("brushes_import", "data" to file.replace("\"stamp\"", "\"bogus\"")), "damaged")

        // the library survives a restart and travels in backups
        assertEquals(true, BrushLibrary(File(dir, "library.json")).favorites().contains(saved))
        val zip = java.io.ByteArrayOutputStream().also { m.exportBundle(it) }.toByteArray()
        val m3 = Muse(ProjectStore(File(dir2, "p3")), AssetStore(File(dir2, "a3")), FakePlatform(), library = BrushLibrary(null))
        m3.importBundle(zip.inputStream(), dir2)
        assertTrue(m3.library.presets().any { it.name == "My ink" }); assertTrue(saved in m3.library.favorites())
        m.ok("materials_remove", "id" to "stampimg")
        assertContains(m.err("materials_remove", "id" to "builtin:star"), "Built-in")
        // ~230 built-ins: agents can ask for one purpose at a time; saved ones are "Mine"
        val ink = m.ok("brushes_list", "category" to "Ink").jsonArray
        assertTrue(ink.size >= 8 && ink.all { it.jsonObject["category"]!!.jsonPrimitive.content == "Ink" })
        assertTrue(m.ok("brushes_list", "category" to "Mine").jsonArray.any { it.jsonObject["name"]!!.jsonPrimitive.content == "My ink" })
    }

    @Test fun `speed - constant, curves, source mapping and split ramps`() {
        val c = VideoClip("c", "a", 0, 4000, speed = 2f)
        assertEquals(2000, c.lengthMs); assertEquals(2000, c.sourceAt(1000))
        val slow = c.copy(speed = 0.5f)
        assertEquals(8000, slow.lengthMs)
        val r = c.copy(ramp = SPEED_CURVES["flash_in"])
        // 4x for the first quarter-ish, then normal: shorter than the source, longer than all-fast
        assertTrue(r.lengthMs in 1001 until 4000, "${r.lengthMs}")
        assertEquals(4f, r.speedAt(0)); assertEquals(1f, r.speedAt(3999))
        // the timeline-to-source map runs end to end and never goes back
        val src = (0..r.lengthMs step 100).map { r.sourceAt(it) }
        assertEquals(0, src.first()); assertEquals(4000, r.sourceAt(r.lengthMs))
        assertTrue(src.zipWithNext().all { (x, y) -> y >= x })
        val left = subRamp(r, 0f, 0.5f)!!; val right = subRamp(r, 0.5f, 1f)!!
        assertEquals(0f, left.first().at); assertEquals(1f, left.last().at); assertEquals(4f, left.first().speed)
        assertEquals(1f, right.last().speed)
        assertNull(subRamp(c, 0f, 0.5f))
    }

    @Test fun `video speed tool - clips and layers, curves, validation and split`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val still = m.assets.add("im", "logo", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        val c = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to clip.id).s("clipId")
        val img = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 2000).s("clipId")
        assertEquals("4000", m.ok("studio_set_speed", "projectId" to pid, "clipId" to c, "speed" to 2).s("videoDurationMs").let { (it.toLong() - 2000).toString() })
        assertContains(m.err("studio_set_speed", "projectId" to pid, "clipId" to img, "speed" to 2), "Still images")
        assertContains(m.err("studio_set_speed", "projectId" to pid, "clipId" to c, "speed" to 2, "curve" to "hero"), "one of")
        assertContains(m.err("studio_set_speed", "projectId" to pid, "clipId" to c, "speed" to 50), "speed")
        assertContains(m.err("studio_set_speed", "projectId" to pid, "speed" to 2), "either")
        assertContains(m.err("studio_set_speed", "projectId" to pid, "clipId" to c, "ramp" to JsonArray(listOf(pts(0.2f, 1f)))), "'ramp' points")
        assertContains(m.err("studio_set_speed", "projectId" to pid, "clipId" to c, "ramp" to pts(0.2f, 1f)), "2 to 20 points")
        m.ok("studio_set_speed", "projectId" to pid, "clipId" to c, "curve" to "montage", "keepPitch" to false)
        var v = m.project(pid) as VideoProject
        val curved = v.clips[0]
        assertEquals(1f, curved.speed); assertEquals(SPEED_CURVES["montage"], curved.ramp); assertFalse(curved.keepPitch)
        // a custom ramp: slow start, fast end
        m.ok("studio_set_speed", "projectId" to pid, "clipId" to c, "ramp" to pts(0f, 0.5f, 1f, 4f))
        v = m.project(pid) as VideoProject
        val ramped = v.clips[0]
        assertEquals(listOf(SpeedKey(0f, 0.5f), SpeedKey(1f, 4f)), ramped.ramp)
        // splitting keeps the played length (to within a speed step each side) and the source cut matches the timeline time
        m.ok("studio_split_clip", "projectId" to pid, "clipId" to c, "atMs" to ramped.lengthMs / 2)
        v = m.project(pid) as VideoProject
        val (a, b) = v.clips[0] to v.clips[1]
        assertEquals(a.trimEndMs, b.trimStartMs); assertEquals(ramped.sourceAt(ramped.lengthMs / 2), a.trimEndMs)
        assertTrue(kotlin.math.abs(a.lengthMs + b.lengthMs - ramped.lengthMs) <= 2 * SPEED_STEP_MS, "${a.lengthMs}+${b.lengthMs} vs ${ramped.lengthMs}")
        assertEquals(0.5f, a.ramp!!.first().speed); assertEquals(4f, b.ramp!!.last().speed); assertEquals("cut", b.transition)
        m.ok("studio_set_speed", "projectId" to pid, "clipId" to a.id, "curve" to "none")
        assertNull((m.project(pid) as VideoProject).clips[0].ramp)
    }

    @Test fun `picture in picture - video layers, timing, limits and transform`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val cam = m.assets.add("vb", "face.mp4", byteArrayOf(0), "video/mp4", 1080, 1920, null, 0, durationMs = 3000)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "width" to 1920, "height" to 1080).s("projectId")
        assertContains(m.err("studio_add_video_layer", "projectId" to pid, "assetId" to cam.id), "clip") // nothing to overlay yet
        val c = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to clip.id).s("clipId")
        val l = m.ok("studio_add_video_layer", "projectId" to pid, "assetId" to cam.id, "startMs" to 1000).s("layerId")
        var v = m.project(pid) as VideoProject
        var pip = v.layers.single() as VideoLayer
        assertEquals(TimeRange(1000, 4000), v.timing[l])
        // default: 40% of the width, the video's shape, top right
        assertEquals(1920 * 0.4f, pip.width, 0.5f); assertEquals(pip.width * 1920 / 1080, pip.height, 0.5f); assertTrue(pip.x > 1920 / 2)
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to l, "endMs" to 5000), "trim it")
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to l, "fit" to "stretch"), "fit")
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to l, "trimStartMs" to 1000, "volume" to 0.5, "fit" to "fit", "crop" to JsonArray(listOf(0.1f, 0f, 0.1f, 0f).map(::JsonPrimitive)))
        v = m.project(pid) as VideoProject; pip = v.layers.single() as VideoLayer
        assertEquals(TimeRange(1000, 3000), v.timing[l]); assertEquals(0.5f, pip.volume); assertEquals("fit", pip.fit); assertEquals(0.1f, pip.crop!![0])
        m.ok("studio_set_speed", "projectId" to pid, "layerId" to l, "speed" to 0.5)
        assertEquals(TimeRange(1000, 5000), (m.project(pid) as VideoProject).timing[l])
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to l, "fontSize" to 20), "")
        repeat(3) { m.ok("studio_add_video_layer", "projectId" to pid, "assetId" to cam.id) }
        assertContains(m.err("studio_add_video_layer", "projectId" to pid, "assetId" to cam.id), "at most")
        assertContains(m.err("studio_add_video_layer", "projectId" to pid, "assetId" to clip.id, "trimEndMs" to 9000), "")

        // per-clip transform on the main track
        m.ok("studio_set_clip_transform", "projectId" to pid, "clipId" to c, "x" to 100, "y" to -50, "scale" to 1.5, "rotation" to 15, "fit" to "fill",
            "crop" to JsonArray(listOf(0f, 0.2f, 0f, 0.2f).map(::JsonPrimitive)))
        var mc = (m.project(pid) as VideoProject).clips.single()
        assertEquals(listOf(100f, -50f, 1.5f, 15f), listOf(mc.x, mc.y, mc.scale, mc.rotation)); assertEquals("fill", mc.fit); assertTrue(mc.placed)
        assertContains(m.err("studio_set_clip_transform", "projectId" to pid, "clipId" to c, "scale" to 20), "scale")
        assertContains(m.err("studio_set_clip_transform", "projectId" to pid, "clipId" to c, "crop" to JsonArray(listOf(0.6f, 0f, 0.6f, 0f).map(::JsonPrimitive))), "")
        m.ok("studio_set_clip_transform", "projectId" to pid, "clipId" to c, "reset" to true)
        mc = (m.project(pid) as VideoProject).clips.single()
        assertFalse(mc.placed); assertNull(mc.crop); assertEquals("fit", mc.fit)
        // old files without the new fields still load
        val old = museJson.decodeFromString(Project.serializer(), """{"kind":"video","id":"o","name":"o","width":100,"height":100,"clips":[{"id":"c","assetId":"a","trimStartMs":0,"trimEndMs":1000}]}""") as VideoProject
        assertEquals(1f, old.clips[0].speed); assertEquals(1000, old.durationMs)
    }

    @Test fun `drawing folders - create, join, leave, transform, duplicate, merge, ungroup, delete`() {
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "D", "width" to 400, "height" to 400).s("projectId")
        val l1 = (m.project(pid) as DrawingProject).layers[0].id
        val l2 = m.ok("drawing_add_layer", "projectId" to pid).s("layerId")
        val l3 = m.ok("drawing_add_layer", "projectId" to pid).s("layerId")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l1, "points" to pts(10f, 10f, 50f, 50f))
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l3, "points" to pts(100f, 100f, 150f, 150f))
        fun d() = m.project(pid) as DrawingProject
        fun order() = d().layers.map { it.id }
        // l1 and l3 gathered where l3 (the topmost) was
        val f = m.ok("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(listOf(l1, l3).map(::JsonPrimitive)), "name" to "Face").s("folderId")
        assertEquals(listOf(l2, l1, l3), order()); assertEquals(listOf(null, f, f), d().layers.map { it.folder })
        assertContains(m.err("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(listOf(JsonPrimitive("nope")))), "nope")
        // a new layer in the folder goes on its top
        val l4 = m.ok("drawing_add_layer", "projectId" to pid, "folderId" to f).s("layerId")
        assertEquals(listOf(l2, l1, l3, l4), order()); assertEquals(f, d().layers.last().folder)
        // reorder: between two folder layers joins; away from them leaves
        m.ok("drawing_reorder_layer", "projectId" to pid, "layerId" to l2, "index" to 1)
        assertEquals(listOf(l1, l2, l3, l4), order()); assertEquals(f, d().layers[1].folder)
        m.ok("drawing_move_to_folder", "projectId" to pid, "layerId" to l2, "folderId" to null)
        assertEquals(listOf(l1, l3, l4, l2), order()); assertNull(d().layers.last().folder)
        m.ok("drawing_move_to_folder", "projectId" to pid, "layerId" to l2, "folderId" to f)
        assertEquals(f, d().layers.last().folder)
        m.ok("drawing_move_to_folder", "projectId" to pid, "layerId" to l2, "folderId" to null)
        // group transform: every layer moves together
        val before = d().layers.associate { it.id to it.bounds() }
        m.ok("drawing_transform_folder", "projectId" to pid, "folderId" to f, "dx" to 20, "dy" to 5)
        assertEquals(before[l1]!![0] + 20, d().layers.first { it.id == l1 }.bounds()!![0], 0.01f)
        assertEquals(before[l3]!![1] + 5, d().layers.first { it.id == l3 }.bounds()!![1], 0.01f)
        assertContains(m.err("drawing_transform_folder", "projectId" to pid, "folderId" to "x", "dx" to 1), "No folder")
        // the folder's look: visibility and opacity fold into its layers when drawn
        m.ok("drawing_update_folder", "projectId" to pid, "folderId" to f, "opacity" to 0.5, "visible" to false, "collapsed" to true)
        val eff = d().effective()
        assertEquals(listOf(false, false, false, true), eff.layers.map { it.visible }); assertEquals(0.5f, eff.layers[0].opacity); assertTrue(eff.folders.isEmpty())
        m.ok("drawing_update_folder", "projectId" to pid, "folderId" to f, "visible" to true)
        // duplicate goes above, with new ids
        val f2 = m.ok("drawing_duplicate_folder", "projectId" to pid, "folderId" to f).s("folderId")
        assertEquals(7, d().layers.size); assertEquals(listOf(f, f, f, f2, f2, f2, null), d().layers.map { it.folder })
        assertEquals(7, d().layers.map { it.id }.toSet().size)
        // merge flattens into one picture layer with the folder's name and opacity
        val merged = m.ok("drawing_merge_folder", "projectId" to pid, "folderId" to f2).s("layerId")
        d().layers.first { it.id == merged }.let { assertEquals("Face copy", it.name); assertEquals(0.5f, it.opacity); assertNotNull(it.image); assertNull(it.folder) }
        assertEquals(1, d().folders.size)
        // ungroup keeps the look by folding the folder into its layers
        m.ok("drawing_ungroup_folder", "projectId" to pid, "folderId" to f)
        assertTrue(d().folders.isEmpty()); assertEquals(0.5f, d().layers.first { it.id == l1 }.opacity)
        // deleting a folder removes its layers but never the last one
        val f3 = m.ok("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(listOf(l1, l3).map(::JsonPrimitive))).s("folderId")
        m.ok("drawing_delete_folder", "projectId" to pid, "folderId" to f3)
        assertFalse(d().layers.any { it.id == l1 || it.id == l3 }); assertTrue(d().folders.isEmpty())
        val all = m.ok("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(d().layers.map { JsonPrimitive(it.id) })).s("folderId")
        assertContains(m.err("drawing_delete_folder", "projectId" to pid, "folderId" to all), "at least one")
        // a folder whose last layer is deleted goes away
        val solo = m.ok("drawing_add_layer", "projectId" to pid).s("layerId")
        assertContains(m.err("drawing_move_to_folder", "projectId" to pid, "layerId" to solo, "folderId" to null), "not in a folder")
        val f4 = m.ok("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(listOf(JsonPrimitive(solo)))).s("folderId")
        m.ok("drawing_delete_layer", "projectId" to pid, "layerId" to solo)
        assertTrue(d().folders.none { it.id == f4 })
        assertTrue("folders" in m.ok("projects_get_state", "projectId" to pid).jsonObject)
    }

    @Test fun `layer lock and alpha lock`() {
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "D", "width" to 200, "height" to 200).s("projectId")
        fun d() = m.project(pid) as DrawingProject
        val l1 = d().layers[0].id
        val l2 = m.ok("drawing_add_layer", "projectId" to pid).s("layerId")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l1, "points" to pts(10f, 10f, 50f, 50f))
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l1, "locked" to true)
        for ((tool, extra) in listOf(
            "drawing_draw_stroke" to arrayOf<Pair<String, Any?>>("points" to pts(1f, 1f, 2f, 2f)),
            "drawing_fill" to arrayOf<Pair<String, Any?>>("x" to 5, "y" to 5),
            "drawing_gradient" to arrayOf<Pair<String, Any?>>("x1" to 0, "y1" to 0, "x2" to 10, "y2" to 10),
            "drawing_create_shape" to arrayOf<Pair<String, Any?>>("shape" to "rect", "x" to 0, "y" to 0, "width" to 10, "height" to 10),
            "drawing_transform_layer" to arrayOf<Pair<String, Any?>>("dx" to 5),
            "drawing_clear_layer" to arrayOf(),
            "drawing_delete_layer" to arrayOf(),
            "drawing_selection" to arrayOf<Pair<String, Any?>>("lasso" to pts(0f, 0f, 100f, 0f, 100f, 100f), "action" to "delete"),
        )) assertContains(m.err(tool, "projectId" to pid, "layerId" to l1, *extra), "locked", message = tool)
        assertContains(m.err("drawing_merge_down", "projectId" to pid, "layerId" to l2), "locked")
        // the other settings stay changeable, so it can be hidden or unlocked
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l1, "visible" to false)
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l1, "locked" to false, "visible" to true)
        m.ok("drawing_transform_layer", "projectId" to pid, "layerId" to l1, "dx" to 5)
        // a locked folder locks its layers
        val f = m.ok("drawing_create_folder", "projectId" to pid, "layerIds" to JsonArray(listOf(JsonPrimitive(l2)))).s("folderId")
        m.ok("drawing_update_folder", "projectId" to pid, "folderId" to f, "locked" to true)
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to l2, "points" to pts(1f, 1f, 2f, 2f)), "by its folder")
        assertContains(m.err("drawing_transform_folder", "projectId" to pid, "folderId" to f, "dx" to 1), "locked")
        assertContains(m.err("drawing_delete_folder", "projectId" to pid, "folderId" to f), "locked")
        // alpha lock: new paint is marked to stay inside, erasing is not
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l1, "alphaLock" to true)
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l1, "points" to pts(0f, 0f, 100f, 100f), "color" to "#FFFF0000")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l1, "points" to pts(0f, 0f, 100f, 100f), "erase" to true)
        m.ok("drawing_fill", "projectId" to pid, "layerId" to l1, "x" to 5, "y" to 5)
        assertEquals(listOf(false, true, false, true), d().layers.first { it.id == l1 }.strokes.map { it.alphaLock })
        assertEquals(true, m.ok("projects_get_state", "projectId" to pid).jsonObject["layers"]!!.jsonArray[0].jsonObject["alphaLock"]?.jsonPrimitive?.boolean)
    }

    @Test fun `easing presets and custom bezier curves`() {
        for (e in EASINGS.filter { it != "bezier" && it != "hold" }) { assertEquals(0f, ease(e, 0f), 0.001f, e); assertEquals(1f, ease(e, 1f), 0.001f, e) }
        assertEquals(0f, ease("hold", 0.99f)); assertEquals(0.5f, ease("linear", 0.5f))
        assertTrue(ease("ease_in", 0.25f) < 0.25f); assertTrue(ease("ease_out", 0.25f) > 0.25f); assertTrue(ease("back_in", 0.2f) < 0f)
        // a straight-line bezier is linear; ease (0.42, 0, 0.58, 1) is symmetric
        assertEquals(0.3f, cubicBezier(0.3f, 0.3f, 0.7f, 0.7f, 0.3f), 0.001f)
        assertEquals(0.5f, cubicBezier(0.42f, 0f, 0.58f, 1f, 0.5f), 0.001f)
        assertEquals(1f - cubicBezier(0.42f, 0f, 0.58f, 1f, 0.2f), cubicBezier(0.42f, 0f, 0.58f, 1f, 0.8f), 0.001f)
        // overshoot (y outside 0..1) survives
        assertTrue(cubicBezier(0.34f, 1.56f, 0.64f, 1f, 0.6f) > 1f)
    }

    @Test fun `keyframes - easing, bezier curve, merge and delete`() {
        val m = muse()
        val still = m.assets.add("im", "bg", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 4000)
        val l = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "Hi").s("layerId")
        m.ok("studio_set_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 0, "dx" to 0)
        m.ok("studio_set_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 1000, "dx" to 100, "easing" to "ease_out_cubic")
        assertContains(m.err("studio_set_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 1000, "easing" to "bezier"), "curve")
        assertContains(m.err("studio_set_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 1000, "curve" to JsonArray(listOf(2f, 0f, 1f, 1f).map(::JsonPrimitive))), "")
        // a curve alone means bezier; the same atMs updates the key instead of adding one, keeping its other values
        m.ok("studio_set_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 1000, "curve" to JsonArray(listOf(0.3f, 0.3f, 0.7f, 0.7f).map(::JsonPrimitive)))
        var keys = (m.project(pid) as VideoProject).keyframes[l]!!
        assertEquals(2, keys.size); assertEquals(100f, keys[1].dx); assertEquals("bezier", keys[1].easing)
        assertEquals(50f, keyAt(keys, 500)!!.dx, 0.5f) // a straight curve is linear
        m.ok("studio_delete_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 1000)
        keys = (m.project(pid) as VideoProject).keyframes[l]!!
        assertEquals(listOf(0L), keys.map { it.atMs })
        assertContains(m.err("studio_delete_keyframe", "projectId" to pid, "layerId" to l, "atMs" to 777), "")
        // old keys load without a curve
        assertNull(museJson.decodeFromString(Keyframe.serializer(), """{"atMs":5}""").curve)
    }

    @Test fun `overlap transitions shorten the timeline and blend the clips`() {
        val m = muse()
        val still = m.assets.add("im", "bg", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "width" to 100, "height" to 100).s("projectId")
        repeat(3) { m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 2000) }
        var v = m.project(pid) as VideoProject
        val (_, b, c) = v.clips
        assertEquals(6000, v.durationMs)
        assertContains(m.err("studio_set_clip_look", "projectId" to pid, "clipId" to b.id, "transition" to "spin"), "one of")
        assertContains(m.err("studio_set_clip_look", "projectId" to pid, "clipId" to b.id, "transitionMs" to 50), "transitionMs")
        val r = m.ok("studio_set_clip_look", "projectId" to pid, "clipId" to b.id, "transition" to "dissolve", "transitionMs" to 800)
        assertEquals("5200", r.s("videoDurationMs"))
        m.ok("studio_set_clip_look", "projectId" to pid, "clipId" to c.id, "transition" to "push_left", "transitionMs" to 5000) // clamped to half a clip
        v = m.project(pid) as VideoProject
        assertEquals(listOf(0L, 1200L, 2200L), v.clipStarts()); assertEquals(4200, v.durationMs); assertEquals(1000, v.overlapMs(2))
        // fade is a dip to black, not an overlap
        m.ok("studio_set_clip_look", "projectId" to pid, "clipId" to c.id, "transition" to "fade")
        assertEquals(5200, (m.project(pid) as VideoProject).durationMs)
        // halfway through a dissolve the incoming clip is half there; before and after, untouched
        assertEquals(0.5f, v.clipLookAt(1, 1600, true).alpha, 0.01f)
        assertEquals(1f, v.clipLookAt(1, 2100, true).alpha)
        // drawn the other way round (outgoing on top), it fades out instead, and the picture is the same
        assertEquals(0.5f, v.clipLookAt(0, 1600, true).alpha, 0.01f)
        // pushes move both clips the same way, one frame apart
        val (out, inc) = transitionLooks("push_left", 0.5f)
        assertEquals(-0.5f, out.dx, 0.01f); assertEquals(0.5f, inc.dx, 0.01f)
        // a wipe reveals the incoming clip from one side; with the outgoing clip on top, it shows the rest
        val w = transitionLooks("wipe_left", 0.25f).second.clip!!
        val wTop = transitionLooks("wipe_left", 0.25f, incomingOnTop = false).first.clip!!
        assertEquals(1f, w[2]); assertEquals(w[0], wTop[2], 0.001f)
        TRANSITIONS.forEach { t -> transitionLooks(t, 0f); transitionLooks(t, 1f) }
    }

    @Test fun `effect stacks - validate, order, enable and the pixel math`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "Poster", "preset" to "1:1").s("projectId")
        val l = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "x" to 10, "y" to 10, "width" to 100, "height" to 100).s("layerId")
        fun fx(vararg e: Triple<String, Float, Boolean>) = JsonArray(e.map { (t, a, on) -> buildJsonObject { put("type", t); put("amount", a); put("enabled", on) } })
        m.ok("studio_set_effects", "projectId" to pid, "layerId" to l, "effects" to fx(Triple("glow", 0.6f, true), Triple("blur", 0.2f, false), Triple("vignette", 1f, true)))
        val layer = (m.project(pid) as DesignProject).layers.single()
        assertEquals(listOf("glow", "blur", "vignette"), layer.effects.map { it.type }); assertEquals(listOf("glow", "vignette"), layer.effects.active().map { it.type })
        assertContains(m.err("studio_set_effects", "projectId" to pid, "layerId" to l, "effects" to fx(Triple("swirl", 1f, true))), "one of")
        assertContains(m.err("studio_set_effects", "projectId" to pid, "layerId" to l, "effects" to fx(*Array(MAX_FX + 1) { Triple("blur", 0.1f, true) })), "")
        assertContains(m.err("studio_set_effects", "projectId" to pid, "effects" to fx()), "")
        m.ok("studio_set_effects", "projectId" to pid, "layerId" to l, "effects" to fx())
        assertTrue((m.project(pid) as DesignProject).layers.single().effects.isEmpty())
        // drawing layers take the layer-only effects and an outline/shadow/glow, but no box border
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val (did, dl) = d.s("projectId") to d.s("layerId")
        m.ok("studio_set_effects", "projectId" to did, "layerId" to dl, "effects" to fx(Triple("pixelate", 0.5f, true), Triple("chromatic", 0.3f, true)))
        assertEquals(listOf("pixelate", "chromatic"), (m.project(did) as DrawingProject).layers.single().effects.map { it.type })
        m.ok("studio_set_appearance", "projectId" to did, "layerId" to dl, "outlineWidth" to 4, "outlineColor" to "#FFFFFFFF")
        assertEquals(4f, (m.project(did) as DrawingProject).layers.single().appearance!!.outlineWidth)
        assertContains(m.err("studio_set_appearance", "projectId" to did, "layerId" to dl, "borderWidth" to 4), "no box")
        // the video export's shaders know only the first five, so a clip refuses the rest
        assertContains(m.err("studio_set_effects", "projectId" to pid, "clipId" to "c", "effects" to fx(Triple("pixelate", 0.5f, true))), "one of")

        // vignette darkens corners, not the centre; blur spreads a dot; glitch changes over time but is repeatable
        val w = 40; val h = 40
        val grey = IntArray(w * h) { 0xFF808080.toInt() }
        applyFx(grey, w, h, Fx("vignette", 1f))
        assertTrue(kotlin.math.abs((grey[20 * w + 20] and 0xFF) - 0x80) <= 2); assertTrue((grey[0] and 0xFF) < 0x60)
        val dot = IntArray(w * h).also { it[20 * w + 20] = -1 }
        applyFx(dot, w, h, Fx("blur", 0.5f))
        assertTrue(dot[20 * w + 22] ushr 24 > 0)
        applyFx(dot.copyOf(), w, h, Fx("sharpen", 0.5f, enabled = false))
        assertContentEquals(glitchLook(0.5f, 100), glitchLook(0.5f, 100)); assertFalse(glitchLook(0.5f, 0).contentEquals(glitchLook(0.5f, 500)))
        assertTrue(listOf(Fx("glitch")).animated()); assertFalse(listOf(Fx("glitch", enabled = false), Fx("blur")).animated())
    }

    @Test fun `vector layers - fit, restyle, edit path and erase parts`() {
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "Ink", "width" to 1000, "height" to 1000).s("projectId")
        val raster = (m.project(pid) as DrawingProject).layers.single().id
        val vl = m.ok("drawing_add_layer", "projectId" to pid, "name" to "Lines", "vector" to true).s("layerId")
        // a gentle arc of many points becomes a few Bézier points
        val arc = (0..100).flatMap { i -> val t = i / 100f; listOf(100f + 800f * t, 500f - 300f * kotlin.math.sin(Math.PI * t).toFloat()) }.toFloatArray()
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to vl, "points" to pts(*arc), "size" to 10, "dash" to "dashed")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to vl, "points" to pts(100f, 900f, 900f, 900f), "size" to 10)
        var l = (m.project(pid) as DrawingProject).layers.first { it.id == vl }
        assertTrue(l.vector)
        val (curve, flat) = l.strokes
        assertEquals("dashed", curve.dash)
        val n = curve.nodes!!.size / NODE
        assertTrue(n in 3..20, "$n nodes")
        // the sampled curve stays on the arc
        val top = curve.points.chunked(3).minOf { it[1] }
        assertEquals(200f, top, 6f)
        // raster layers refuse vector-only tools; vector layers refuse pixel fills
        assertContains(m.err("drawing_update_strokes", "projectId" to pid, "layerId" to raster, "color" to "#ff0000"), "vector")
        assertContains(m.err("drawing_fill", "projectId" to pid, "layerId" to vl, "x" to 5, "y" to 5, "color" to "#ff0000"), "vector")
        // restyle after drawing
        m.ok("drawing_update_strokes", "projectId" to pid, "layerId" to vl, "strokeIds" to JsonArray(listOf(JsonPrimitive(flat.id))), "color" to "#ff0000", "size" to 30, "dash" to "dotted")
        l = (m.project(pid) as DrawingProject).layers.first { it.id == vl }
        assertEquals(listOf(10f, 30f), l.strokes.map { it.size }); assertEquals("dotted", l.strokes[1].dash); assertEquals("#FFFF0000", l.strokes[1].color.uppercase())
        // move a point and its handles; move a handle with the other mirrored; add and delete points
        m.ok("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "move_node", "index" to 0, "dx" to 0, "dy" to -100)
        var f = (m.project(pid) as DrawingProject).layers.first { it.id == vl }.strokes[1]
        assertEquals(800f, f.nodes!![1]); assertEquals(800f, f.points[1], 0.01f)
        m.ok("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "add_node", "index" to 0)
        f = (m.project(pid) as DrawingProject).layers.first { it.id == vl }.strokes[1]
        assertEquals(3, f.nodes!!.size / NODE)
        m.ok("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "move_handle", "index" to 1, "handle" to "out", "x" to 600, "y" to 700)
        f = (m.project(pid) as DrawingProject).layers.first { it.id == vl }.strokes[1]
        val b = NODE
        assertEquals(2 * f.nodes!![b] - 600f, f.nodes!![b + 2], 0.01f)
        assertContains(m.err("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "delete_node", "index" to 9), "past")
        m.ok("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "delete_node", "index" to 1)
        assertContains(m.err("drawing_edit_path", "projectId" to pid, "layerId" to vl, "strokeId" to flat.id, "action" to "delete_node", "index" to 0), "at least 2")
        // erasing across the middle of the arc leaves two editable pieces; whole mode removes the line
        m.ok("drawing_vector_erase", "projectId" to pid, "layerId" to vl, "points" to pts(500f, 0f, 500f, 400f), "size" to 40)
        l = (m.project(pid) as DrawingProject).layers.first { it.id == vl }
        val pieces = l.strokes.filter { it.dash == "dashed" }
        assertEquals(2, pieces.size); assertTrue(pieces.all { it.nodes != null && it.points.chunked(3).all { p -> kotlin.math.abs(p[0] - 500f) > 15f } })
        assertEquals(2, pieces.map { it.id }.toSet().size)
        m.ok("drawing_vector_erase", "projectId" to pid, "layerId" to vl, "points" to pts(300f, 0f, 300f, 1000f), "mode" to "whole")
        assertEquals(1, (m.project(pid) as DrawingProject).layers.first { it.id == vl }.strokes.size) // the right half of the arc; the left half and the slanted line are crossed
        // the eraser brush on a vector layer cuts lines too, instead of painting an erase mark
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to vl, "points" to pts(800f, 0f, 800f, 1000f), "size" to 20, "erase" to true)
        assertTrue((m.project(pid) as DrawingProject).layers.first { it.id == vl }.strokes.none { it.erase })
        // fit / sample / split round-trip
        val nodes = fitNodes(listOf(0f, 0f, 1f, 50f, 0f, 1f, 100f, 0f, 1f))
        assertEquals(listOf(0f, 0f), nodes.take(2)); assertEquals(listOf(100f, 0f), sampleNodes(nodes).takeLast(3).take(2))
        val split = insertNode(listOf(0f, 0f, 0f, 0f, 0f, 0f, 1f, 100f, 0f, 100f, 0f, 100f, 0f, 1f), 0)
        assertEquals(50f, split[NODE], 0.01f)
    }

    @Test fun `flood fill reads reference lines, closes gaps and expands`() {
        val w = 30; val h = 24; val ink = 0xFF000000.toInt(); val red = 0xFFFF0000.toInt()
        // a box of ink from x 5..24, y 2..21, with a 2 px opening in its left side; the paint layer itself is empty
        val ref = IntArray(w * h)
        for (x in 5..24) { ref[2 * w + x] = ink; ref[21 * w + x] = ink }
        for (y in 2..21) { if (y !in 11..12) ref[y * w + 5] = ink; ref[y * w + 24] = ink }
        fun fill(gap: Int, expand: Int = 0) = IntArray(w * h).also { floodFill(it, w, h, 15, 11, red, ref = ref, gap = gap, expand = expand) }
        assertEquals(red, fill(0)[0]) // leaks out through the opening
        val closed = fill(2)
        assertEquals(0, closed[0]); assertEquals(red, closed[11 * w + 15]); assertEquals(red, closed[3 * w + 6]) // reaches the corners again
        assertEquals(0, closed[11 * w + 1]) // and not far out of the opening
        assertEquals(0, closed[2 * w + 15]); assertEquals(red ushr 24, fill(2, expand = 1)[2 * w + 15] ushr 24) // expand tucks under the line
    }

    @Test fun `reference and lasso fills through the tool`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val id = d.s("projectId"); val ink = d.s("layerId")
        val color = m.ok("drawing_add_layer", "projectId" to id, "name" to "Colour").s("layerId")
        val vec = m.ok("drawing_add_layer", "projectId" to id, "name" to "V", "vector" to true).s("layerId")
        m.ok("drawing_fill", "projectId" to id, "layerId" to color, "x" to 50, "y" to 50, "reference" to ink, "gap" to 4, "tolerance" to 64, "expand" to 2)
        val f = (m.project(id) as DrawingProject).layers.first { it.id == color }.strokes.single()
        assertEquals(FillOpts(ink, 4f, 64, 2f), f.fill)
        m.ok("drawing_fill", "projectId" to id, "layerId" to color, "x" to 5, "y" to 5)
        assertNull((m.project(id) as DrawingProject).layers.first { it.id == color }.strokes.last().fill) // defaults are not stored
        assertContains(m.err("drawing_fill", "projectId" to id, "layerId" to color, "x" to 5, "y" to 5, "reference" to "nope"), "nope")
        assertContains(m.err("drawing_fill", "projectId" to id, "layerId" to vec, "x" to 5, "y" to 5), "lasso")
        assertContains(m.err("drawing_fill", "projectId" to id, "layerId" to color), "x and y")
        assertContains(m.err("drawing_fill", "projectId" to id, "layerId" to vec, "lasso" to pts(1f, 1f, 5f, 5f)), "3 points")
        m.ok("drawing_fill", "projectId" to id, "layerId" to vec, "lasso" to pts(10f, 10f, 90f, 10f, 50f, 90f), "color" to "#00FF00")
        val tri = (m.project(id) as DrawingProject).layers.first { it.id == vec }.strokes.single()
        assertEquals("lasso", tri.brush); assertNull(tri.nodes) // a filled shape, not a path
    }

    @Test fun `perspective snaps to the nearest guide and symmetry makes copies`() {
        // one point: a stroke heading at the vanishing point runs straight to it; a flat one stays level
        val toVp = snapPerspective(listOf(0f, 0f, 1f, 48f, 52f, 1f, 90f, 110f, 1f), 3, listOf(100f, 100f))
        assertEquals(toVp[6], toVp[7], 0.01f)
        val flat = snapPerspective(listOf(0f, 50f, 1f, 80f, 55f, 1f), 3, listOf(100f, 0f))
        assertEquals(50f, flat[4], 0.01f)
        // three points: no level guide any more, so a near-level stroke goes to the closest vanishing point
        val three = snapPerspective(listOf(0f, 50f, 1f, 80f, 55f, 1f), 3, listOf(1000f, 60f, -1000f, 60f, 0f, 5000f))
        assertTrue(three[4] > 50f)
        assertEquals(3, perspectiveDirections(listOf(100f, 0f), 0f, 0f).size)
        assertEquals(listOf(0f to 1f), perspectiveDirections(listOf(1f, 0f, 2f, 0f, 3f, 0f), 0f, 0f).drop(3).ifEmpty { listOf(0f to 1f) })

        val p = listOf(60f, 50f, 1f)
        assertEquals(listOf(40f, 50f), Symmetry("vertical", 50f, 50f).copies(p)[1].take(2))
        assertEquals(4, Symmetry("quad", 50f, 50f).copies(listOf(60f, 40f, 1f)).size)
        assertEquals(listOf(40f, 60f), Symmetry("quad", 50f, 50f).copies(listOf(60f, 40f, 1f))[3].take(2))
        val radial = Symmetry("radial", 50f, 50f, count = 4).copies(p)
        assertEquals(4, radial.size); assertEquals(50f, radial[1][0], 0.01f); assertEquals(60f, radial[1][1], 0.01f) // a quarter turn clockwise
        assertEquals(12, Symmetry("radial", 50f, 50f, count = 6, mirror = true).copies(p).size)
        assertEquals(6, Symmetry("radial", 0f, 0f, count = 6).spokes().size)

        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val sym = buildJsonObject { put("type", "radial"); put("count", 8); put("mirror", true) }
        m.ok("drawing_draw_stroke", "projectId" to d.s("projectId"), "layerId" to d.s("layerId"), "points" to pts(60f, 50f, 70f, 50f), "symmetry" to sym)
        assertEquals(16, (m.project(d.s("projectId")) as DrawingProject).layers[0].strokes.size)
        assertContains(m.err("drawing_draw_stroke", "projectId" to d.s("projectId"), "layerId" to d.s("layerId"), "points" to pts(1f, 1f), "symmetry" to sym, "mirror" to true), "not both")
        m.ok("drawing_draw_stroke", "projectId" to d.s("projectId"), "layerId" to d.s("layerId"), "points" to pts(10f, 10f, 30f, 31f), "perspective" to pts(90f, 90f))
        val st = (m.project(d.s("projectId")) as DrawingProject).layers[0].strokes.last().points
        assertEquals(st[3], st[4], 0.01f) // on the line to (90, 90)
    }

    @Test fun `masks and keys - validation, mattes and the pixel math`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "Poster", "preset" to "1:1").s("projectId")
        val shape = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect").s("layerId")
        val text = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "HELLO").s("layerId")
        m.ok("studio_set_mask", "projectId" to pid, "layerId" to shape, "shape" to "ellipse", "feather" to 0.1, "invert" to true)
        var l = (m.project(pid) as DesignProject).layers.first { it.id == shape }
        assertEquals(Mask("ellipse", feather = 0.1f, invert = true), l.mask)
        assertContains(m.err("studio_set_mask", "projectId" to pid, "layerId" to shape, "shape" to "luma"), "source")
        assertContains(m.err("studio_set_mask", "projectId" to pid, "layerId" to shape, "shape" to "luma", "source" to shape), "own matte")
        m.ok("studio_set_mask", "projectId" to pid, "layerId" to shape, "shape" to "alpha", "source" to text)
        l = (m.project(pid) as DesignProject).layers.first { it.id == shape }
        assertEquals(text, l.mask!!.source); assertTrue(l.mask!!.invert) // other settings kept
        assertContains(m.err("studio_set_mask", "projectId" to pid, "layerId" to text, "shape" to "luma", "source" to shape), "already uses")
        m.ok("studio_set_mask", "projectId" to pid, "layerId" to shape, "shape" to "rect")
        assertNull((m.project(pid) as DesignProject).layers.first { it.id == shape }.mask!!.source)
        m.ok("studio_set_mask", "projectId" to pid, "layerId" to shape, "remove" to true)
        assertNull((m.project(pid) as DesignProject).layers.first { it.id == shape }.mask)
        assertContains(m.err("studio_set_key", "projectId" to pid, "layerId" to shape, "type" to "chroma"), "image")

        val clipAsset = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val vid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        val c = m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clipAsset.id).s("clipId")
        m.ok("studio_set_key", "projectId" to vid, "clipId" to c, "type" to "chroma", "color" to "#0000FF", "similarity" to 0.3)
        assertEquals(Key(color = "#FF0000FF", similarity = 0.3f), (m.project(vid) as VideoProject).clips[0].key)
        assertContains(m.err("studio_set_mask", "projectId" to vid, "clipId" to c, "shape" to "luma", "source" to "x"), "No layer")

        // chroma: pure green goes, red stays, a greenish skin loses its green cast; luma: dark goes
        val green = Key()
        assertEquals(0, keyPixel(green, 0xFF00FF00.toInt()) ushr 24)
        assertEquals(255, keyPixel(green, 0xFFFF0000.toInt()) ushr 24)
        val cast = keyPixel(green.copy(spill = 1f), 0xFFC0E0A0.toInt())
        assertTrue((cast shr 8 and 255) < 0xE0)
        val luma = Key("luma", threshold = 0.5f, softness = 0.1f)
        assertEquals(0, keyPixel(luma, 0xFF101010.toInt()) ushr 24); assertEquals(255, keyPixel(luma, 0xFFF0F0F0.toInt()) ushr 24)
        assertEquals(0, keyPixel(luma.copy(invert = true), 0xFFF0F0F0.toInt()) ushr 24)
        // masks: inside kept, outside gone, feather in between, invert swaps
        val rect = Mask("rect", 0.25f, 0.25f, 0.5f, 0.5f)
        assertEquals(1f, maskAlpha(rect, 50f, 50f, 100f, 100f)); assertEquals(0f, maskAlpha(rect, 5f, 5f, 100f, 100f))
        val soft = maskAlpha(rect.copy(feather = 0.2f), 25f, 50f, 100f, 100f)
        assertEquals(0.5f, soft, 0.05f)
        assertEquals(0f, maskAlpha(rect.copy(invert = true), 50f, 50f, 100f, 100f))
        assertEquals(0f, maskAlpha(Mask("ellipse", 0f, 0f, 1f, 1f), 3f, 3f, 100f, 100f)) // the corner is outside the ellipse
        assertEquals(255, matteAlpha(Mask("luma"), -1)); assertEquals(0, matteAlpha(Mask("luma"), 0xFF000000.toInt())); assertEquals(255, matteAlpha(Mask("alpha", invert = true), 0))
    }

    @Test fun `audio fades, volume keys, crossfade and peaks`() {
        val m = muse()
        val song = m.assets.add("au", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 20000)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        val still = m.assets.add("im", "bg", byteArrayOf(0), "image/png", 500, 500, null, 0)
        m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 15000)
        val a = m.ok("studio_add_audio_track", "projectId" to pid, "assetId" to song.id, "trimEndMs" to 10000).s("clipId")
        val b = m.ok("studio_add_audio_track", "projectId" to pid, "assetId" to song.id, "startMs" to 10000, "trimEndMs" to 5000).s("clipId")
        m.ok("studio_set_audio", "projectId" to pid, "clipId" to a, "fadeInMs" to 1000, "fadeOutMs" to 2000)
        assertContains(m.err("studio_set_audio", "projectId" to pid, "clipId" to a, "fadeInMs" to 9000), "longer")
        assertContains(m.err("studio_set_audio", "projectId" to pid, "clipId" to a, "volumeKeys" to pts(0f, 3f)), "volume 0-2")
        var c = (m.project(pid) as VideoProject).audio[0]
        assertEquals(0f, c.gainAt(0)); assertEquals(0.5f, c.gainAt(500), 0.001f); assertEquals(1f, c.gainAt(5000)); assertEquals(0.5f, c.gainAt(9000), 0.001f)
        m.ok("studio_set_audio", "projectId" to pid, "clipId" to a, "fadeInMs" to 0, "fadeOutMs" to 0, "volumeKeys" to pts(2000f, 1f, 4000f, 0.2f))
        c = (m.project(pid) as VideoProject).audio[0]
        assertEquals(1f, c.gainAt(0)); assertEquals(0.6f, c.gainAt(3000), 0.001f); assertEquals(0.2f, c.gainAt(9000), 0.001f); assertTrue(c.shaped)
        m.ok("studio_crossfade_audio", "projectId" to pid, "fromClipId" to a, "toClipId" to b, "durationMs" to 1500)
        val (x, y) = (m.project(pid) as VideoProject).audio
        assertEquals(1500, x.fadeOutMs); assertEquals(1500, y.fadeInMs); assertEquals(8500, y.startMs)
        assertContains(m.err("studio_crossfade_audio", "projectId" to pid, "fromClipId" to a, "toClipId" to b, "durationMs" to 4000), "half")
        assertFalse(museJson.decodeFromString(AudioClip.serializer(), """{"id":"a","assetId":"s","startMs":0,"trimStartMs":0,"trimEndMs":10}""").shaped)

        // peaks: one per 1/50 s, the loudest of each, all channels
        val pb = PeakBuilder(1000, 2)
        pb.add(ShortArray(40) { if (it == 5) 16384 else 100 }); pb.add(ShortArray(40) { -32767 })
        val peaks = pb.result()
        assertEquals(2, peaks.size); assertEquals(0.5f, peaks[0], 0.001f); assertEquals(1f, peaks[1], 0.001f)
    }

    @Test fun `shape library - outlines, path shapes and edits`() {
        val star = ShapeLayer("s", "s", 0f, 0f, 100f, 50f, "star", sides = 6, inner = 0.5f).outline()
        assertEquals(12 * SHAPE_NODE, star.size)
        val xs = star.filterIndexed { i, _ -> i % 2 == 0 }; val ys = star.filterIndexed { i, _ -> i % 2 == 1 }
        assertEquals(0f, xs.min(), 0.01f); assertEquals(100f, xs.max(), 0.01f); assertEquals(0f, ys.min(), 0.01f); assertEquals(50f, ys.max(), 0.01f) // stretched to the box
        assertEquals(3 * SHAPE_NODE, ShapeLayer("t", "t", 0f, 0f, 10f, 10f, "triangle").outline().size)
        assertTrue(ShapeLayer("r", "r", 0f, 0f, 10f, 10f).outline().isEmpty())

        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "P", "width" to 400, "height" to 400).s("projectId")
        assertContains(m.err("studio_add_shape_layer", "projectId" to pid, "shape" to "path"), "points")
        val path = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "path", "smooth" to false,
            "points" to buildJsonArray { listOf(100f to 100f, 300f to 120f, 200f to 300f).forEach { (x, y) -> add(buildJsonArray { add(x); add(y) }) } }).s("layerId")
        val pl = (m.project(pid) as DesignProject).layers.first { it.id == path } as ShapeLayer
        assertEquals(listOf(100f, 100f, 200f, 200f), listOf(pl.x, pl.y, pl.width, pl.height))
        assertEquals(listOf(0f, 0f), pl.path!!.take(2)); assertEquals(3 * SHAPE_NODE, pl.path!!.size)
        val poly = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "polygon", "sides" to 6).s("layerId")
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to poly, "shape" to "star", "sides" to 8, "inner" to 0.3)
        val st = (m.project(pid) as DesignProject).layers.first { it.id == poly } as ShapeLayer
        assertEquals(Triple("star", 8, 0.3f), Triple(st.shape, st.sides, st.inner))
        assertContains(m.err("studio_update_layer", "projectId" to pid, "layerId" to poly, "shape" to "path"), "no path")
    }

    @Test fun `appearance - tool and pixel outline, glow and shadow`() {
        val m = muse()
        val pid = m.ok("studio_create_design_project", "name" to "P", "preset" to "1:1").s("projectId")
        val t = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "SALE").s("layerId")
        m.ok("studio_set_appearance", "projectId" to pid, "layerId" to t, "outlineWidth" to 6, "shadowBlur" to 8, "shadowY" to 6, "cornerRadius" to 12)
        m.ok("studio_set_appearance", "projectId" to pid, "layerId" to t, "outlineColor" to "#FF0000")
        val ap = (m.project(pid) as DesignProject).layers[0].appearance!!
        assertEquals(Appearance(outlineColor = "#FFFF0000", outlineWidth = 6f, shadowBlur = 8f, shadowY = 6f, cornerRadius = 12f), ap)
        m.ok("studio_set_appearance", "projectId" to pid, "layerId" to t, "remove" to true)
        assertNull((m.project(pid) as DesignProject).layers[0].appearance)

        // a 4×4 white square in 20×20: a 2 px red outline rings it, the shadow lands below
        val w = 20
        fun square() = IntArray(w * w) { i -> if (i % w in 8..11 && i / w in 8..11) -1 else 0 }
        val px = square()
        applyAppearance(px, w, w, Appearance(outlineColor = "#FFFF0000", outlineWidth = 2f), 1f)
        assertEquals(-1, px[9 * w + 9]); assertEquals(0xFFFF0000.toInt(), px[9 * w + 6]); assertEquals(0, px[9 * w + 3])
        val sh = square()
        applyAppearance(sh, w, w, Appearance(shadowColor = "#FF000000", shadowY = 6f), 1f)
        assertEquals(0xFF000000.toInt(), sh[16 * w + 9]); assertEquals(0, sh[3 * w + 9])
        val gl = square()
        applyAppearance(gl, w, w, Appearance(glowSize = 2f), 1f)
        assertTrue((gl[9 * w + 6] ushr 24) > 0); assertEquals(-1, gl[9 * w + 9])
    }

    @Test fun `canvas presets, resize and layout guides`() {
        val m = muse()
        val names = m.ok("canvas_presets_list").jsonObject["presets"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertTrue("story" in names && "a4_poster" in names && "youtube_thumbnail" in names)
        val pid = m.ok("studio_create_design_project", "name" to "Flyer", "preset" to "a4_poster").s("projectId")
        val p = m.project(pid) as DesignProject
        assertEquals(2550 to 3578, p.width to p.height)
        assertEquals(35f, p.guides!!.bleed)
        val sq = m.ok("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "x" to 0, "y" to 0, "width" to 2550, "height" to 3578, "strokeWidth" to 10).s("layerId")
        m.ok("studio_resize_canvas", "projectId" to pid, "preset" to "instagram_post")
        val r = m.project(pid) as DesignProject
        val l = r.layers.first { it.id == sq } as ShapeLayer
        assertEquals(1080 to 1080, r.width to r.height)
        assertEquals(1080f * 3578 / 3578, l.height, 0.5f); assertEquals((1080 - l.width) / 2, l.x, 0.5f) // fitted and centred
        assertTrue(l.strokeWidth < 10f)
        assertNull(r.guides) // instagram has none
        m.ok("studio_resize_canvas", "projectId" to pid, "width" to 1200, "height" to 1080, "mode" to "keep")
        assertEquals(60f + l.x, (m.project(pid) as DesignProject).layers[0].x, 0.5f)
        m.ok("studio_set_guides", "projectId" to pid, "bleed" to 20, "safeMargin" to 50)
        assertEquals(LayoutGuides(20f, listOf(50f, 50f, 50f, 50f)), (m.project(pid) as DesignProject).guides)
        assertContains(m.err("studio_set_guides", "projectId" to pid, "safe" to buildJsonArray { add(700); add(0); add(600); add(0) }), "nothing inside")
        m.ok("studio_set_guides", "projectId" to pid, "remove" to true)
        assertNull((m.project(pid) as DesignProject).guides)
    }

    @Test fun `selection masks - lasso, wand, colour range, invert, grow, feather`() {
        val w = 10
        val px = IntArray(100) { i -> if (i % w == 5) -0x1000000 else -1 } // a black line down x = 5
        val wand = selectionMask(SelectionSpec(wand = listOf(1f, 1f)), px, w, w, 1f)
        assertEquals(255, wand[3 * w + 4]); assertEquals(0, wand[3 * w + 5]); assertEquals(0, wand[3 * w + 7]) // stops at the line
        val range = selectionMask(SelectionSpec(color = -0x1000000), px, w, w, 1f)
        assertEquals(10, range.count { it == 255 })
        assertEquals(90, selectionMask(SelectionSpec(color = -0x1000000, invert = true), px, w, w, 1f).count { it == 255 })
        val grown = selectionMask(SelectionSpec(color = -0x1000000, grow = 1f), px, w, w, 1f)
        assertEquals(30, grown.count { it == 255 })
        assertEquals(0, selectionMask(SelectionSpec(color = -0x1000000, grow = -1f), px, w, w, 1f).count { it == 255 })
        val lasso = selectionMask(SelectionSpec(lasso = listOf(0f, 0f, 4f, 0f, 4f, 4f, 0f, 4f)), null, w, w, 1f)
        assertEquals(16, lasso.count { it == 255 })
        assertEquals(intArrayOf(0, 0, 4, 4).toList(), maskBounds(lasso, w)!!.toList())
        val sub = selectionMask(SelectionSpec(lasso = listOf(0f, 0f, 2f, 0f, 2f, 4f, 0f, 4f)), null, w, w, 1f, lasso, "subtract")
        assertEquals(8, sub.count { it == 255 })
        val soft = selectionMask(SelectionSpec(lasso = listOf(0f, 0f, 4f, 0f, 4f, 4f, 0f, 4f), feather = 4f), null, w, w, 1f)
        assertTrue(soft[2 * w + 4] in 1..254)
    }

    @Test fun `pixel selection tools - select, paint within, fill, delete, copy`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val (pid, lid) = d.s("projectId") to d.s("layerId")
        assertContains(m.err("drawing_select", "projectId" to pid), "Give lasso")
        val inside = m.ok("drawing_select", "projectId" to pid, "wand" to buildJsonArray { add(buildJsonArray { add(50); add(50) }) })
        val sel = inside.s("selectionId")
        val b = inside.jsonObject["bounds"]!!.jsonArray.map { it.jsonPrimitive.float }
        assertEquals(listOf(22f, 22f, 79f, 79f), b) // inside the frame
        val grown = m.ok("drawing_select", "projectId" to pid, "from" to sel, "grow" to 3, "feather" to 2).s("selectionId")
        assertNotEquals(sel, grown)
        assertContains(m.err("drawing_select", "projectId" to pid, "lasso" to buildJsonArray { listOf(200, 200, 210, 200, 210, 210).chunked(2).forEach { (x, y) -> add(buildJsonArray { add(x); add(y) }) } }), "empty")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to lid, "points" to buildJsonArray { add(buildJsonArray { add(0); add(50) }); add(buildJsonArray { add(100); add(50) }) }, "within" to sel)
        assertEquals(sel, (m.project(pid) as DrawingProject).layers[0].strokes[0].within)
        assertContains(m.err("drawing_fill", "projectId" to pid, "layerId" to lid, "x" to 5, "y" to 5, "within" to "nope"), "drawing_select")
        m.ok("drawing_selection", "projectId" to pid, "layerId" to lid, "selection" to sel, "action" to "fill", "color" to "#FF0000")
        m.ok("drawing_selection", "projectId" to pid, "layerId" to lid, "selection" to sel, "action" to "delete")
        val strokes = (m.project(pid) as DrawingProject).layers[0].strokes
        assertEquals(listOf("round", "selection", "selection"), strokes.map { it.brush }); assertTrue(strokes.last().erase)
        val copy = m.ok("drawing_selection", "projectId" to pid, "layerId" to lid, "selection" to sel, "action" to "copy", "dx" to 10).s("layerId")
        val p = m.project(pid) as DrawingProject
        assertEquals(listOf(lid, copy), p.layers.map { it.id })
        val im = p.layers[1].image!!
        assertEquals(listOf(32f, 22f, 57f, 57f), listOf(im.x, im.y, im.width, im.height))
        assertEquals(3, p.layers[0].strokes.size) // a copy leaves the original
        m.ok("drawing_selection", "projectId" to pid, "layerId" to lid, "selection" to sel, "action" to "new_layer")
        assertEquals(4, (m.project(pid) as DrawingProject).layers[0].strokes.size) // a cut erases it from the original
        val v = m.ok("drawing_add_layer", "projectId" to pid, "vector" to true).s("layerId")
        assertContains(m.err("drawing_selection", "projectId" to pid, "layerId" to v, "selection" to sel, "action" to "delete"), "vector")
    }

    @Test fun `references, saved guides, vector eraser fixes and clip sound`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val pid = d.s("projectId")
        val img = m.assets.add("ref1", "pose.png", byteArrayOf(0), "image/png", 10, 10, null, 0)
        m.ok("drawing_set_references", "projectId" to pid, "assetIds" to buildJsonArray { add(img.id); add(img.id) })
        assertEquals(listOf(img.id), (m.project(pid) as DrawingProject).references)
        assertContains(m.err("drawing_set_references", "projectId" to pid, "assetIds" to buildJsonArray { add("zzz") }), "No image asset")
        m.ok("drawing_set_guides", "projectId" to pid, "ruler" to buildJsonObject { put("type", "perspective"); put("vanish", buildJsonArray { add(buildJsonArray { add(10); add(40) }); add(buildJsonArray { add(90); add(40) }) }) },
            "symmetry" to buildJsonObject { put("type", "radial"); put("count", 6) })
        var g = (m.project(pid) as DrawingProject).guides!!
        assertEquals(listOf(10f, 40f, 90f, 40f), g.ruler!!.vanish); assertEquals(6, g.symmetry!!.count)
        m.ok("drawing_set_guides", "projectId" to pid, "ruler" to null)
        g = (m.project(pid) as DrawingProject).guides!!
        assertNull(g.ruler); assertEquals("radial", g.symmetry!!.type)
        // saved projects keep them
        assertEquals(g, (ProjectStore(File(dir, "projects")).loadAll().first { it.id == pid } as DrawingProject).guides)

        // whole-line erase removes a touched lasso fill, and follows symmetry
        val v = m.ok("drawing_add_layer", "projectId" to pid, "vector" to true).s("layerId")
        fun line(x: Int) = buildJsonArray { add(buildJsonArray { add(x); add(10) }); add(buildJsonArray { add(x); add(30) }) }
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to v, "points" to line(20))
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to v, "points" to line(80))
        m.ok("drawing_fill", "projectId" to pid, "layerId" to v, "lasso" to buildJsonArray { listOf(40, 60, 60, 60, 60, 80, 40, 80).chunked(2).forEach { (x, y) -> add(buildJsonArray { add(x); add(y) }) } })
        m.ok("drawing_vector_erase", "projectId" to pid, "layerId" to v, "points" to buildJsonArray { add(buildJsonArray { add(10); add(20) }); add(buildJsonArray { add(25); add(20) }) }, "mode" to "whole", "mirror" to true)
        assertEquals(listOf("lasso"), (m.project(pid) as DrawingProject).layers[1].strokes.map { it.brush }) // both lines gone
        m.ok("drawing_vector_erase", "projectId" to pid, "layerId" to v, "points" to buildJsonArray { add(buildJsonArray { add(50); add(70) }) }, "mode" to "whole")
        assertTrue((m.project(pid) as DrawingProject).layers[1].strokes.isEmpty())

        // a main-track clip's sound fades; a clip can use an overlay as its track matte
        val clipAsset = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val vid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "story").s("projectId")
        assertEquals(listOf(64f, 250f, 64f, 340f), (m.project(vid) as VideoProject).guides!!.safe)
        val c = m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clipAsset.id).s("clipId")
        m.ok("studio_set_audio", "projectId" to vid, "clipId" to c, "fadeInMs" to 500, "fadeOutMs" to 1000)
        val clip = (m.project(vid) as VideoProject).clips[0]
        assertEquals(0f, clip.gainAt(0), 0.001f); assertEquals(1f, clip.gainAt(4000), 0.001f); assertTrue(clip.shaped)
        val t = m.ok("studio_add_text_layer", "projectId" to vid, "text" to "BIG").s("layerId")
        m.ok("studio_set_mask", "projectId" to vid, "clipId" to c, "shape" to "alpha", "source" to t)
        assertEquals(t, (m.project(vid) as VideoProject).clips[0].mask!!.source)
    }

    @Test fun `ripple edits, snapping, markers and closing audio gaps`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val song = m.assets.add("s", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 2000)
        val vid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        fun v() = m.project(vid) as VideoProject
        val a = m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clip.id, "trimEndMs" to 3000).s("clipId")
        m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clip.id, "trimEndMs" to 4000)
        val t = m.ok("studio_add_text_layer", "projectId" to vid, "text" to "Hi", "startMs" to 4000, "endMs" to 5000).s("layerId")
        val early = m.ok("studio_add_text_layer", "projectId" to vid, "text" to "Intro", "startMs" to 500, "endMs" to 1500).s("layerId")
        val music = m.ok("studio_add_audio_track", "projectId" to vid, "assetId" to song.id, "startMs" to 3500).s("clipId")
        val mk = m.ok("studio_add_marker", "projectId" to vid, "atMs" to 6000, "name" to "Drop").s("markerId")
        m.ok("studio_add_marker", "projectId" to vid, "atMs" to 1000)
        assertEquals(listOf(1000L, 6000L), v().markers.map { it.atMs })

        // ripple delete of the first clip: what followed moves 3 s earlier; the intro (inside the removed clip) stays
        m.ok("studio_delete_clip", "projectId" to vid, "clipId" to a, "ripple" to true)
        assertEquals(TimeRange(1000, 2000), v().timing[t]); assertEquals(TimeRange(500, 1500), v().timing[early])
        assertEquals(500L, v().audio[0].startMs); assertEquals(3000L, v().markers.first { it.id == mk }.atMs)
        m.ok("projects_undo", "projectId" to vid)
        // without ripple nothing else moves
        m.ok("studio_delete_clip", "projectId" to vid, "clipId" to a)
        assertEquals(TimeRange(4000, 5000), v().timing[t])
        m.ok("projects_undo", "projectId" to vid)
        // ripple insert at the front pushes everything after 0 along by the new clip
        m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clip.id, "trimEndMs" to 2000, "index" to 0, "ripple" to true)
        assertEquals(TimeRange(6000, 7000), v().timing[t]); assertEquals(5500L, v().audio[0].startMs); assertEquals(8000L, v().markers.last().atMs)
        // ripple trim: the clip at 2..5 s gets 1 s shorter, so what starts at or after its old end comes 1 s earlier
        val second = v().clips[1].id
        m.ok("studio_trim_clip", "projectId" to vid, "clipId" to second, "trimEndMs" to 2000, "ripple" to true)
        assertEquals(TimeRange(5000, 6000), v().timing[t]); assertEquals(7000L, v().markers.last().atMs)

        // snapping finds the nearest edit point within range
        assertEquals(5000L, v().snap(5080, 100)); assertNull(v().snap(5300, 100))
        assertEquals(4000L, v().snap(4040, 100, exclude = t)) // its own edges left out: the clip edge at 4 s
        assertTrue(7000L in v().editPoints())

        // markers: rename, move, delete
        m.ok("studio_update_marker", "projectId" to vid, "markerId" to mk, "name" to "Chorus", "atMs" to 100)
        assertEquals("Chorus", v().markers.first().name)
        m.ok("studio_update_marker", "projectId" to vid, "markerId" to mk, "delete" to true)
        assertEquals(1, v().markers.size)
        assertContains(m.err("studio_update_marker", "projectId" to vid, "markerId" to "zz"), "No marker")

        // closing audio gaps, and ripple delete on the audio track
        val second2 = m.ok("studio_add_audio_track", "projectId" to vid, "assetId" to song.id, "startMs" to 9000).s("clipId")
        m.ok("studio_close_gaps", "projectId" to vid)
        assertEquals(listOf(0L, 2000L), v().audio.sortedBy { it.startMs }.map { it.startMs })
        m.ok("studio_delete_clip", "projectId" to vid, "clipId" to music, "ripple" to true)
        assertEquals(0L, v().audio.first { it.id == second2 }.startMs)
    }

    @Test fun `layer masks hide without erasing and several layers transform together`() {
        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 200, "height" to 200)
        val pid = d.s("projectId"); val l = d.s("layerId")
        fun layer(id: String) = (m.project(pid) as DrawingProject).layers.first { it.id == id }
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l, "points" to pts(20f, 20f, 80f, 20f))
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to l, "points" to pts(20f, 50f, 80f, 50f), "target" to "mask"), "no mask")
        m.ok("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "action" to "add")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l, "points" to pts(20f, 20f, 40f, 20f), "target" to "mask")
        m.ok("drawing_gradient", "projectId" to pid, "layerId" to l, "x1" to 0, "y1" to 0, "x2" to 0, "y2" to 100, "target" to "mask")
        m.ok("drawing_fill", "projectId" to pid, "layerId" to l, "lasso" to pts(0f, 0f, 10f, 0f, 10f, 10f), "target" to "mask")
        assertContains(m.err("drawing_fill", "projectId" to pid, "layerId" to l, "x" to 5, "y" to 5, "target" to "mask"), "lasso")
        assertEquals(1, layer(l).strokes.size); assertEquals(3, layer(l).mask!!.strokes.size) // the artwork is untouched
        m.ok("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "enabled" to false, "invert" to true)
        assertEquals(LayerMask(layer(l).mask!!.strokes, enabled = false, invert = true), layer(l).mask)
        assertContains(m.err("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "action" to "add"), "already")
        // moving the layer moves its mask with it
        m.ok("drawing_transform_layer", "projectId" to pid, "layerId" to l, "dx" to 10, "dy" to 0)
        assertEquals(30f, layer(l).mask!!.strokes[0].points[0], 0.01f)
        // apply bakes it into a picture; remove drops it
        m.ok("drawing_set_layer_tone", "projectId" to pid, "layerId" to l, "gamma" to 2)
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l, "blur" to 3, "brightness" to 0.2)
        m.ok("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "action" to "apply")
        assertNull(layer(l).mask); assertNotNull(layer(l).image); assertTrue(layer(l).strokes.isEmpty())
        // the filters are baked into the picture, so the layer must not apply them a second time
        assertNull(layer(l).tone); assertNull(layer(l).adjust); assertEquals(0f, layer(l).blur)
        m.ok("projects_undo", "projectId" to pid); m.ok("projects_undo", "projectId" to pid) // with the undo below: back before the tone
        m.ok("projects_undo", "projectId" to pid)
        m.ok("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "action" to "remove")
        assertNull(layer(l).mask)
        m.ok("drawing_set_layer_mask", "projectId" to pid, "layerId" to l, "action" to "add", "fill" to "hide")
        assertEquals("selection", layer(l).mask!!.strokes.single().brush)

        // two layers scaled together around the centre of both
        val l2 = m.ok("drawing_add_layer", "projectId" to pid).s("layerId")
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l2, "points" to pts(100f, 100f, 130f, 100f))
        m.ok("drawing_transform_layers", "projectId" to pid, "layerIds" to buildJsonArray { add(l); add(l2) }, "dx" to 5, "dy" to 7)
        assertEquals(105f, layer(l2).strokes[0].points[0], 0.01f); assertEquals(35f, layer(l).strokes[0].points[0], 0.01f)
        m.ok("drawing_set_layer_tone", "projectId" to pid, "layerId" to l2, "gamma" to 2)
        m.ok("drawing_merge_down", "projectId" to pid, "layerId" to l2)
        (m.project(pid) as DrawingProject).layers.last().let { assertNull(it.tone); assertNull(it.adjust) }
        m.ok("projects_undo", "projectId" to pid); m.ok("projects_undo", "projectId" to pid)
        m.ok("drawing_update_layer", "projectId" to pid, "layerId" to l2, "locked" to true)
        assertContains(m.err("drawing_transform_layers", "projectId" to pid, "layerIds" to buildJsonArray { add(l); add(l2) }, "dx" to 5), "locked")
    }

    @Test fun `audio lanes - volume, mute, solo and ducking under a voice lane`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val song = m.assets.add("s", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 8000)
        val vid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        fun v() = m.project(vid) as VideoProject
        m.ok("studio_add_video_clip", "projectId" to vid, "assetId" to clip.id)
        m.ok("studio_add_audio_track", "projectId" to vid, "assetId" to song.id)
        val voice = m.ok("studio_add_audio_track", "projectId" to vid, "assetId" to song.id, "startMs" to 2000, "trimEndMs" to 1000, "track" to 1).s("clipId")
        assertEquals(1, v().audio.first { it.id == voice }.track)
        assertEquals(1f, v().trackGain(0, 2500)) // nothing set yet
        m.ok("studio_set_audio_track", "projectId" to vid, "track" to 1, "voice" to true, "name" to "Voice")
        m.ok("studio_set_audio_track", "projectId" to vid, "track" to 0, "duck" to 0.75, "volume" to 0.8)
        assertEquals(2, v().audioTracks.size)
        assertEquals(0.2f, v().trackGain(0, 2500), 0.001f) // under the voice: 0.8 × (1 − 0.75)
        assertEquals(0.8f, v().trackGain(0, 500), 0.001f) // far from it
        assertEquals(0.5f, v().trackGain(0, 2000 - DUCK_RAMP_MS / 2), 0.001f) // halfway down the ramp
        assertEquals(1f, v().trackGain(1, 2500)) // the voice itself is not ducked
        assertFalse(v().trackSteady(0)); assertTrue(v().trackSteady(1))
        m.ok("studio_set_audio_track", "projectId" to vid, "track" to 1, "solo" to true)
        assertEquals(0f, v().trackGain(0, 500))
        m.ok("studio_set_audio_track", "projectId" to vid, "track" to 1, "solo" to false, "muted" to true)
        assertEquals(0f, v().trackGain(1, 2500)); assertEquals(0.8f, v().trackGain(0, 2500), 0.001f) // a muted voice ducks nothing
        m.ok("studio_trim_clip", "projectId" to vid, "clipId" to voice, "track" to 3)
        assertEquals(3, v().audio.first { it.id == voice }.track)
        assertContains(m.err("studio_trim_clip", "projectId" to vid, "clipId" to v().clips[0].id, "track" to 1), "audio")
        assertContains(m.err("studio_set_audio_track", "projectId" to vid, "track" to 9), "track")
    }

    @Test fun `export queue runs in order, retries, and recovers after a restart`() {
        val f = File(dir, "exports.json")
        val q = ExportQueue(f, keep = 2)
        q.add(ExportJob("a", "p", "A", "a.mp4", "mp4")); q.add(ExportJob("b", "p", "B", "b.mp4", "mp4"))
        assertEquals("a", q.next()!!.id)
        q.update("a") { it.copy(state = "running") }
        assertNull(q.next()) // one at a time
        q.update("a") { it.copy(state = "failed", error = "boom") }
        assertEquals("b", q.next()!!.id)
        q.retry("a"); assertEquals("queued", q.get("a")!!.state); assertNull(q.get("a")!!.error)
        q.update("b") { it.copy(state = "running") }
        // the app dies: what was queued or running comes back interrupted, ready to retry
        val again = ExportQueue(f, keep = 2)
        assertEquals(listOf("interrupted", "interrupted"), again.jobs.map { it.state })
        assertTrue(again.get("a")!!.canRetry)
        listOf("c", "d").forEach { again.add(ExportJob(it, null, it, "$it.png", "png", state = "done")) }
        assertEquals(listOf("c", "d"), again.jobs.map { it.id }) // only the newest finished ones are kept
        again.remove("c"); assertEquals(listOf("d"), again.jobs.map { it.id })
        assertFalse(again.get("d")!!.canRetry) // an image export has no project to redo
    }

    @Test fun `palettes - history, swatches, gpl round trip`() {
        val f = File(dir, "palettes.json")
        val lib = PaletteLibrary(f)
        listOf("#ff112233", "#FF445566", "#FF112233").forEach(lib::used)
        assertEquals(listOf("#FF112233", "#FF445566"), lib.history())
        lib.save(Palette("p1", "Skin", listOf("#FFFFCCAA", "#80102030")))
        lib.setActive("p1")
        val back = PaletteLibrary(f)
        assertEquals("Skin", back.active()!!.name)
        val gpl = back.active()!!.toGpl()
        assertTrue(gpl.startsWith("GIMP Palette"))
        val read = parsePalette(gpl, "p2", "x")
        assertEquals("Skin", read.name); assertEquals("#FFFFCCAA", read.colors[0]); assertEquals("#FF102030", read.colors[1]) // .gpl has no alpha
        assertEquals(listOf("#FFABCDEF", "#80123456"), parsePalette("abcdef\n#80123456\nnot a colour", "p3", "Hex").colors)
        assertFailsWith<CommandException> { parsePalette("hello", "p4", "x") }
        back.delete("p1"); assertNull(back.active())
    }

    @Test fun `tone curves, levels, gradient map, smudge and mixer`() {
        assertEquals((0..255).toList(), curveTable(listOf(0f, 0f, 1f, 1f)).toList())
        val s = curveTable(listOf(0f, 0f, 0.25f, 0.5f, 1f, 1f)) // brighter mid-tones, never overshooting
        assertTrue(s[64] in 125..130); assertTrue(s.toList().zipWithNext().all { (a, b) -> b >= a })
        assertEquals(255, Levels(inWhite = 0.5f).table()[128]); assertEquals(0, Levels(inBlack = 0.5f).table()[100])
        val px = intArrayOf(0xFF808080.toInt(), 0x00FFFFFF)
        Tone(gradient = listOf("#FF000000", "#FFFF0000")).apply(px)
        assertEquals(0xFF800000.toInt(), px[0]); assertEquals(0x00FFFFFF, px[1]) // red by brightness; transparent untouched
        val inv = intArrayOf(0xFF204060.toInt()); Tone(curve = listOf(0f, 1f, 1f, 0f)).apply(inv)
        assertEquals(0xFFDFBF9F.toInt(), inv[0])

        // smudge drags the red half into the white half; mixer leaves its colour on a blank canvas
        val w = 40
        val canvas = IntArray(w * 10) { if (it % w < 20) 0xFFFF0000.toInt() else -1 }
        smudge(canvas, w, 10, listOf(15f, 5f, 1f, 30f, 5f, 1f), 4f, 0.9f)
        val c = canvas[5 * w + 25]
        assertTrue((c shr 8 and 255) < 200, "green dropped: ${Integer.toHexString(c)}")
        val blank = IntArray(w * 10)
        smudge(blank, w, 10, listOf(5f, 5f, 1f, 35f, 5f, 1f), 3f, 0.8f, 0xFF0000FF.toInt())
        assertTrue((blank[5 * w + 20] ushr 24) > 0 && (blank[5 * w + 20] and 255) > 200)

        val m = muse()
        val d = m.ok("drawing_create_document", "name" to "D", "width" to 100, "height" to 100)
        val pid = d.s("projectId"); val l = d.s("layerId")
        fun layer() = (m.project(pid) as DrawingProject).layers.first { it.id == l }
        m.ok("drawing_draw_stroke", "projectId" to pid, "layerId" to l, "points" to pts(10f, 10f, 50f, 10f), "brush" to "smudge", "opacity" to 0.7)
        assertEquals("smudge", layer().strokes[0].brush)
        assertContains(m.err("drawing_draw_stroke", "projectId" to pid, "layerId" to l, "points" to pts(1f, 1f), "brush" to "mixer", "erase" to true), "erase")
        m.ok("drawing_set_layer_tone", "projectId" to pid, "layerId" to l, "curve" to pts(0f, 0f, 0.5f, 0.7f, 1f, 1f), "gamma" to 1.5, "gradientMap" to buildJsonArray { add("#000000"); add("#FFFFFF") })
        assertEquals(Levels(gamma = 1.5f), layer().tone!!.levels); assertEquals(6, layer().tone!!.curve.size); assertEquals(2, layer().tone!!.gradient.size)
        assertContains(m.err("drawing_set_layer_tone", "projectId" to pid, "layerId" to l, "inBlack" to 0.8, "inWhite" to 0.5), "white point")
        assertContains(m.err("drawing_set_layer_tone", "projectId" to pid, "layerId" to l, "red" to pts(0f, 0f)), "points")
        m.ok("drawing_set_layer_tone", "projectId" to pid, "layerId" to l, "reset" to true)
        assertNull(layer().tone)
    }

    @Test fun `stylus pressure curve, minimum and tilt`() {
        assertEquals(0.5f, StylusConfig().pressure(0.5f), 0.01f)
        assertTrue(StylusConfig(curve = StylusConfig.SOFT).pressure(0.5f) > 0.7f)
        assertTrue(StylusConfig(curve = StylusConfig.FIRM).pressure(0.5f) < 0.3f)
        assertEquals(0.3f, StylusConfig(minPressure = 0.3f).pressure(0f), 0.001f)
        assertEquals(0.75f, StylusConfig(tilt = 1f).pressure(0.5f, (Math.PI / 4).toFloat()), 0.01f) // half tilted: 1.5×
        assertEquals(1f, StylusConfig(tilt = 1f).pressure(0.9f, 1.5f), 0.001f)
        val json = museJson.encodeToString(StylusConfig.serializer(), StylusConfig(curve = StylusConfig.SOFT, palmRejection = true))
        assertEquals(StylusConfig(curve = StylusConfig.SOFT, palmRejection = true), museJson.decodeFromString(StylusConfig.serializer(), json))
    }

    @Test fun `comics - webtoon canvas, balloons on their own layer, sliced export`() {
        val m = muse()
        val pid = m.ok("drawing_create_document", "name" to "Ep 1", "preset" to "webtoon").s("projectId")
        val d0 = m.project(pid) as DrawingProject
        assertEquals(800 to 6400, d0.width to d0.height)
        // the first balloon makes a "Balloons" layer on top; the next one joins it
        val r = m.ok("drawing_add_balloon", "projectId" to pid, "text" to "Who are you?", "x" to 400, "y" to 300, "tailX" to 300, "tailY" to 500)
        val second = m.ok("drawing_add_balloon", "projectId" to pid, "text" to "BOOM", "x" to 600, "y" to 900, "shape" to "none", "fontSize" to 90, "bold" to true)
        var d = m.project(pid) as DrawingProject
        assertEquals(2, d.layers.size); assertEquals("Balloons", d.layers.last().name); assertEquals(r.s("layerId"), second.s("layerId"))
        val b = d.layers.last().balloons[0]
        assertEquals("oval", b.shape); assertEquals(300f, b.tailX); assertEquals(320f, b.width) // 40% of the width
        m.ok("drawing_update_balloon", "projectId" to pid, "balloonId" to b.id, "text" to "Who\nare you?", "shape" to "shout", "tail" to false, "fill" to "#FFFFEEAA")
        d = m.project(pid) as DrawingProject
        d.layers.last().balloons[0].let { assertEquals("shout", it.shape); assertNull(it.tailX); assertEquals("#FFFFEEAA", it.fill) }
        assertContains(m.err("drawing_add_balloon", "projectId" to pid, "text" to "  ", "x" to 1, "y" to 1), "empty")
        assertContains(m.err("drawing_add_balloon", "projectId" to pid, "text" to "a", "x" to 1, "y" to 1, "tailX" to 5), "both tailX and tailY")
        assertContains(m.err("drawing_add_balloon", "projectId" to pid, "text" to "a", "x" to 1, "y" to 99999), "'y'")
        assertContains(m.err("drawing_update_balloon", "projectId" to pid, "balloonId" to "nope"), "No balloon 'nope'")
        // moving the layer moves its balloons (upright); a copy gets new balloon ids; merging bakes them into the picture
        val lid = d.layers.last().id
        m.ok("drawing_transform_layer", "projectId" to pid, "layerId" to lid, "dx" to 10, "dy" to 20)
        assertEquals(410f, (m.project(pid) as DrawingProject).layers.last().balloons[0].x)
        val copy = m.ok("drawing_duplicate_layer", "projectId" to pid, "layerId" to lid).s("layerId")
        d = m.project(pid) as DrawingProject
        assertTrue(d.layers.first { it.id == copy }.balloons.map { it.id }.none { id -> d.layers.first { it.id == lid }.balloons.any { it.id == id } })
        m.ok("drawing_merge_down", "projectId" to pid, "layerId" to copy)
        assertTrue((m.project(pid) as DrawingProject).layers.last().balloons.isEmpty())
        m.ok("projects_undo", "projectId" to pid); m.ok("projects_undo", "projectId" to pid)
        m.ok("drawing_delete_balloon", "projectId" to pid, "balloonId" to second.s("balloonId"))
        assertEquals(1, (m.project(pid) as DrawingProject).layers.last().balloons.size)
        // the episode leaves as 1280 px parts, the last one shorter
        val out = m.ok("projects_export", "projectId" to pid, "sliceHeight" to 1500).jsonObject
        assertEquals(5, out["parts"]!!.jsonPrimitive.int)
        assertEquals("Pictures/Muse/Ep 1-05.png", out["savedTo"]!!.jsonArray.last().jsonPrimitive.content)
        // upload-ready JPEG parts
        assertEquals("Pictures/Muse/Ep 1-01.jpg", m.ok("projects_export", "projectId" to pid, "sliceHeight" to 1280, "format" to "jpeg").jsonObject["savedTo"]!!.jsonArray[0].jsonPrimitive.content)
        assertContains(m.err("projects_export", "projectId" to pid, "sliceHeight" to 1280, "format" to "psd"), "PSD")
    }

    @Test fun `captions, looks and reveals - pure helpers`() {
        val caps = parseSrt("1\n00:00:01,000 --> 00:00:03,500\n<i>Hello</i>\nthere\n\n2\n00:00:03,000 --> 00:00:05,000\nNext\n")
        assertEquals(listOf(Caption(1000, 3000, "Hello\nthere"), Caption(3000, 5000, "Next")), caps) // the overlap is trimmed
        assertEquals(caps, parseSrt(toSrt(caps)))
        assertEquals("Next", caps.at(4000)?.text); assertEquals(null, caps.at(5000))
        assertContains(assertFailsWith<CommandException> { parseSrt("nothing here") }.message!!, "No captions")
        assertEquals("", revealed("one two three", "words", 900, 0))
        assertEquals("one two", revealed("one two three", "words", 900, 600))
        assertEquals("one t", revealed("one two three", "typewriter", 1300, 500))
        assertEquals("one two three", revealed("one two three", "typewriter", 1300, 5000))
        // mono: every row the same; no look and full strength: no matrix at all
        val mono = lookMatrix("mono")
        assertEquals(mono.slice(0..4), mono.slice(5..9)); assertEquals(mono.slice(0..4), mono.slice(10..14))
        assertEquals(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f).toList(), colorMatrix(Adjust(look = "warm", lookAmount = 0f))!!.toList())
        assertTrue(colorMatrix(Adjust(look = "warm"))!!.let { it[0] != it[12] }) // warm lifts red over blue
    }

    @Test fun `captions tool, text styles and pro exports`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val pid = m.ok("studio_create_video_project", "name" to "Reel", "preset" to "9:16").s("projectId")
        val cid = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to clip.id).s("clipId")
        assertContains(m.err("projects_export", "projectId" to pid, "format" to "srt"), "caption")
        assertEquals("2", m.ok("studio_set_captions", "projectId" to pid, "srt" to "1\n00:00:00,500 --> 00:00:02,000\nHi\n\n2\n00:00:02,000 --> 00:00:03,000\nBye", "removeBox" to true, "y" to 0.5).s("captions"))
        var v = m.project(pid) as VideoProject
        assertEquals(null, v.captionStyle.box); assertEquals(0.5f, v.captionStyle.y)
        assertContains(m.err("studio_set_captions", "projectId" to pid, "captions" to JsonArray(listOf(buildJsonObject { put("startMs", 5); put("endMs", 1); put("text", "x") }))), "end after")
        assertEquals("Pictures/Muse/Reel.srt", m.ok("projects_export", "projectId" to pid, "format" to "srt").s("savedTo"))
        assertContains(m.err("projects_export", "projectId" to pid, "format" to "pdf"), "design")
        assertContains(m.err("projects_export", "projectId" to pid, "format" to "png", "resolution" to "720"), "mp4")
        // every text preset applies, and switching presets clears the last one's box and gradient
        val t = m.ok("studio_add_text_layer", "projectId" to pid, "text" to "GO", "startMs" to 0, "endMs" to 2000).s("layerId")
        TEXT_STYLES.forEach { (_, args) -> m.ok("studio_update_layer", "projectId" to pid, "layerId" to t, *args.map { (k, x) -> k to x }.toTypedArray()) }
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to t, *TEXT_STYLES.first { it.first == "Label" }.second.map { (k, x) -> k to x }.toTypedArray())
        m.ok("studio_update_layer", "projectId" to pid, "layerId" to t, *TEXT_STYLES.first { it.first == "Outline" }.second.map { (k, x) -> k to x }.toTypedArray(),
            "arc" to 90, "reveal" to "typewriter", "revealMs" to 800)
        val text = (m.project(pid) as VideoProject).layers.first { it.id == t } as TextLayer
        assertEquals(null, text.background); assertEquals(null, text.gradient); assertEquals(6f, text.outlineWidth); assertEquals(90f, text.arc); assertEquals("typewriter", text.reveal)
        // freeze: the clip splits around a 1.5 s still of that frame
        m.ok("studio_freeze_frame", "projectId" to pid, "clipId" to cid, "atMs" to 3000, "durationMs" to 1500)
        v = m.project(pid) as VideoProject
        assertEquals(3, v.clips.size); assertEquals(9500, v.durationMs); assertEquals(0f, v.clips[1].volume)
    }

    @Test fun `beat edits - beat markers, cuts, fit to beats and camera hits`() {
        val m = muse()
        val clip = m.assets.add("va", "beach.mp4", byteArrayOf(0), "video/mp4", 1920, 1080, null, 0, durationMs = 8000)
        val still = m.assets.add("im", "logo", byteArrayOf(0), "image/png", 500, 500, null, 0)
        val song = m.assets.add("au", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 10_000)
        val pid = m.ok("studio_create_video_project", "name" to "JJ", "preset" to "9:16").s("projectId")
        val c = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to clip.id, "trimEndMs" to 3000).s("clipId")
        val img = m.ok("studio_add_video_clip", "projectId" to pid, "assetId" to still.id, "durationMs" to 3000).s("clipId")
        val a = m.ok("studio_add_audio_track", "projectId" to pid, "assetId" to song.id, "startMs" to 250).s("clipId")
        // the hits every 500 ms of the song land 250 ms later on the timeline
        assertEquals(beatsOf(FloatArray(500) { i -> if (i % 25 == 0) 0.9f else 0.05f + (i % 3) * 0.01f }), (0 until 20).map { it * 500L })
        assertEquals("6", m.ok("studio_add_marker", "projectId" to pid, "beatsFrom" to a, "every" to 2).s("beats")) // the song is cut to the 6 s video
        var v = m.project(pid) as VideoProject
        assertEquals(listOf(250L, 1250L, 2250L), v.markers.take(3).map { it.atMs }); assertTrue(v.markers.all { it.name == "Beat" })
        assertContains(m.err("studio_add_marker", "projectId" to pid, "beatsFrom" to a, "atMs" to 5), "not both")
        // cut the video on every beat inside it, then make the still end on the next beat
        assertEquals(4, m.ok("studio_split_clip", "projectId" to pid, "clipId" to c, "atMarkers" to true).jsonObject["clipIds"]!!.jsonArray.size)
        v = m.project(pid) as VideoProject
        assertEquals(listOf(0L, 250L, 1250L, 2250L, 3000L), v.clipStarts())
        m.ok("studio_trim_clip", "projectId" to pid, "clipId" to img, "toNextMarker" to true)
        v = m.project(pid) as VideoProject
        assertEquals(250L, v.clips.last().lengthMs) // 3000 → the beat at 3250
        assertEquals(250L, v.audio.single().startMs) // the music stays put
        // a slow zoom plus a pulse on every beat inside the clip; keys split with the clip
        m.ok("studio_apply_animation", "projectId" to pid, "clipId" to c, "animation" to "zoom_in")
        assertContains(m.err("studio_apply_animation", "projectId" to pid, "clipId" to c, "animation" to "zoom_in", "atMarkers" to true), "hits")
        assertContains(m.err("studio_apply_animation", "projectId" to pid, "clipId" to c, "layerId" to "x", "animation" to "pulse"), "either")
        assertContains(m.err("studio_apply_animation", "projectId" to pid, "clipId" to c, "animation" to "pulse", "atMarkers" to true), "No markers")
        val last = v.clips[3].id // 2250..3000 holds no beat; the image after it does
        m.ok("studio_apply_animation", "projectId" to pid, "clipId" to v.clips[4].id, "animation" to "flash", "atMs" to 0, "durationMs" to 200)
        m.ok("studio_apply_animation", "projectId" to pid, "clipId" to last, "animation" to "shake", "atMs" to 100)
        m.ok("studio_set_keyframe", "projectId" to pid, "clipId" to last, "atMs" to 0, "scale" to 1.5, "flash" to 0.2)
        v = m.project(pid) as VideoProject
        assertEquals(0.85f, keyAt(v.clips[4].keys, 0)!!.flash); assertEquals(0f, keyAt(v.clips[4].keys, 200)!!.flash, 0.001f)
        assertEquals(0.85f, v.cameraAt(3000)!!.flash) // the camera on the timeline is the clip's
        assertEquals(1.5f, keyAt(v.clips[3].keys, 0)!!.scale)
        assertTrue(v.clips[3].keys.size >= 8)
        m.ok("studio_clear_keyframes", "projectId" to pid, "clipId" to last)
        assertTrue((m.project(pid) as VideoProject).clips[3].keys.isEmpty())
        // a pulse on a beat settles back to what a zoom showed there
        val z = animationKeys("pulse", animationKeys("zoom_in", emptyList(), 1000, 500, 100), 1000, 200, 100, at = 500)
        assertEquals(keyAt(z, 499)!!.scale * 1.18f, keyAt(z, 500)!!.scale, 0.01f)
        (m.platform as FakePlatform).peaks = null
        assertContains(m.err("studio_add_marker", "projectId" to pid, "beatsFrom" to a), "no sound")
    }

    private fun beatsOf(peaks: FloatArray) = detectBeats(peaks)

    @Test fun `a slow agent change blocks neither the screen nor other projects`() {
        val fake = FakePlatform()
        val m = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), fake, newId = { synchronized(this) { "id${++n}" } }, clock = { 1000L })
        val a = m.ok("drawing_create_document", "name" to "A", "width" to 100, "height" to 100)
        val b = m.ok("drawing_create_document", "name" to "B", "width" to 100, "height" to 100)
        val entered = java.util.concurrent.CountDownLatch(1); val release = java.util.concurrent.CountDownLatch(1)
        val picture = fake.picture
        fake.picture = { p, max -> entered.countDown(); release.await(); picture(p, max) }
        val slow = Thread { m.ok("drawing_select", "projectId" to a.s("projectId"), "color" to "#000000", actor = agent) }
        slow.start(); assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        fake.picture = picture
        val t0 = System.nanoTime()
        m.canUndo(a.s("projectId")); m.canRedo(a.s("projectId")); m.project(a.s("projectId")); m.operationLog()
        m.ok("drawing_draw_stroke", "projectId" to b.s("projectId"), "layerId" to b.s("layerId"), "points" to pts(1f, 1f, 9f, 9f))
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 500, "reads and another project's change must not wait")
        // the same project: a tap gives up quickly, a patient caller waits its turn and lands after
        val stroke = arrayOf<Pair<String, Any?>>("projectId" to a.s("projectId"), "layerId" to a.s("layerId"), "points" to pts(1f, 1f, 9f, 9f))
        assertContains(m.err("drawing_draw_stroke", *stroke), "Busy")
        val queued = Thread { assertTrue(m.call("drawing_draw_stroke", args(*stroke), USER, patient = true)["ok"]!!.jsonPrimitive.boolean) }
        queued.start(); Thread.sleep(100); assertTrue(queued.isAlive)
        release.countDown(); slow.join(5000); queued.join(5000)
        assertEquals(1, (m.project(a.s("projectId")) as DrawingProject).layers[0].strokes.size)
        assertEquals(listOf("drawing_select", "drawing_draw_stroke"), m.operationLog().filter { it.projectId == a.s("projectId") && it.ok }.map { it.tool }.takeLast(2))
        assertTrue(m.canUndo(a.s("projectId")))
    }

    @Test fun `a batch on one project runs beside others, one across projects runs alone`() {
        val m = muse(); val find = { n: String -> m.tools.firstOrNull { it.name == n } }
        fun scope(tool: String, a: JsonObject) = scopeOf(find(tool)!!, a, find)
        fun op(tool: String, pid: String?) = buildJsonObject { put("tool", tool); putJsonObject("args") { if (pid != null) put("projectId", pid) } }
        assertEquals(Scope.Free, scope("projects_list", JsonObject(emptyMap())))
        assertEquals(Scope.Project("a"), scope("drawing_draw_stroke", args("projectId" to "a")))
        assertEquals(Scope.World, scope("drawing_create_document", args("name" to "x")))
        assertEquals(Scope.Project("a"), scope("projects_batch", buildJsonObject { put("ops", JsonArray(listOf(op("drawing_draw_stroke", "a"), op("projects_list", null), op("drawing_fill", "a")))) }))
        assertEquals(Scope.World, scope("projects_batch", buildJsonObject { put("ops", JsonArray(listOf(op("drawing_draw_stroke", "a"), op("drawing_fill", "b")))) }))
        assertEquals(Scope.World, scope("projects_batch", buildJsonObject { put("ops", JsonArray(listOf(op("drawing_draw_stroke", "a"), op("drawing_create_document", null)))) }))
    }
}
