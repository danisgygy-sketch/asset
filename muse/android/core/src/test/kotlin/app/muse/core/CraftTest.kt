package app.muse.core

import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.*

class CraftTest {
    private val dir: File = Files.createTempDirectory("craft").toFile()
    private var n = 0
    private val fake = FakePlatform().apply {
        // a black ring outline (r 30 around 50,50) on transparency, like a line art layer
        picture = { p, max ->
            val s = minOf(1f, max.toFloat() / maxOf(p.width, p.height)); val w = (p.width * s).toInt(); val h = (p.height * s).toInt()
            Platform.Pixels(IntArray(w * h) { i -> val d = hypot(i % w / s - 50f, i / w / s - 50f); if (d in 29f..31.5f) -0x1000000 else 0 }, w, h)
        }
    }
    private val m = Muse(ProjectStore(File(dir, "projects")), AssetStore(File(dir, "assets")), fake, newId = { "id${++n}" }, clock = { 1000L })
    private val agent = agentActor("s1")

    private fun ok(tool: String, a: JsonObject, actor: String = USER): JsonObject {
        val r = m.call(tool, a, actor)
        assertTrue(r["ok"]!!.jsonPrimitive.boolean, "$tool failed: ${r["error"]}")
        return r
    }
    private fun pts(vararg xy: Number) = buildJsonArray { xy.toList().chunked(2).forEach { (x, y) -> add(buildJsonArray { add(x); add(y) }) } }
    private fun doc(): Pair<String, String> = ok("drawing_create_document", buildJsonObject { put("name", "D"); put("width", 100); put("height", 100) })["result"]!!.jsonObject
        .let { it["projectId"]!!.jsonPrimitive.content to it["layerId"]!!.jsonPrimitive.content }
    private fun drawing(id: String) = m.project(id) as DrawingProject

    @Test fun `smooth curves pass through the points and auto weight tapers the ends`() {
        val c = catmullRom(listOf(0f, 0f, 1f, 50f, 40f, 1f, 100f, 0f, 1f))
        assertTrue(c.size / 3 > 20)
        assertTrue(c.chunked(3).any { (x, y) -> hypot(x - 50f, y - 40f) < 0.01f })
        assertEquals(listOf(100f, 0f), c.takeLast(3).take(2))
        val w = autoWeight(c)
        val mid = w[(w.size / 3 / 2) * 3 + 2]
        assertTrue(w[2] < 0.2f && w[w.size - 1] < 0.2f && mid > 0.5f, "ends ${w[2]} mid $mid")
        val closed = catmullRom(listOf(0f, 0f, 1f, 10f, 0f, 1f, 10f, 10f, 1f, 0f, 10f, 1f), closed = true)
        assertTrue(hypot(closed[closed.size - 3] - closed[0], closed[closed.size - 2] - closed[1]) < 3f) // ends just before the start
    }

    @Test fun `shade follows the form away from the light`() {
        val w = 40
        val disk = IntArray(w * w) { i -> if (hypot(i % w - 20f, i / w - 20f) <= 15f) 255 else 0 }
        val s = shadeMask(disk, w, w, -1f, -1f, 6f)
        assertTrue(s[(20 + 13) * w + 20 + 5] > 0) // bottom right rim is in shadow
        assertEquals(0, s[(20 - 13) * w + 20 - 5]) // top left is lit
        assertEquals(0, s[20 * w + 20]) // the middle too
        assertTrue(s.indices.all { s[it] == 0 || disk[it] > 0 }) // never outside the form
        val hi = shadeMask(disk, w, w, -1f, -1f, 6f, highlight = true)
        assertTrue(hi[(20 - 13) * w + 20 - 5] > 0)
    }

    @Test fun `auto flat fills every closed area under the lines and shade paints a crescent`() {
        val (pid, lines) = doc()
        val r = ok("drawing_auto_flat", buildJsonObject { put("projectId", pid); put("lineLayerId", lines) })["result"]!!.jsonObject
        val areas = r["areas"]!!.jsonArray
        assertEquals(1, areas.size) // the inside of the ring; the outside touches the border
        val seed = areas[0].jsonObject["seed"]!!.jsonArray.map { it.jsonPrimitive.float }
        assertTrue(hypot(seed[0] - 50f, seed[1] - 50f) < 3f, "seed $seed")
        val d = drawing(pid)
        assertEquals(listOf(r["layerId"]!!.jsonPrimitive.content, lines), d.layers.map { it.id }) // flats go under the lines
        assertEquals(FillOpts(ref = lines, gap = 2f), d.layers[0].strokes[0].fill)

        val shadow = ok("drawing_add_layer", buildJsonObject { put("projectId", pid) })["result"]!!.jsonObject["layerId"]!!.jsonPrimitive.content
        val sel = ok("drawing_select", buildJsonObject { put("projectId", pid); put("lasso", pts(30, 30, 70, 30, 70, 70, 30, 70)) })["result"]!!.jsonObject["selectionId"]!!.jsonPrimitive.content
        val sh = ok("drawing_shade", buildJsonObject { put("projectId", pid); put("layerId", shadow); put("selection", sel); put("light", "left"); put("depth", 10) })["result"]!!.jsonObject
        val st = drawing(pid).layers.first { it.id == shadow }.strokes.single()
        assertEquals("selection", st.brush); assertEquals(sh["selectionId"]!!.jsonPrimitive.content, st.within)
        val mask = fake.decode(m.assets.file(m.assets.get(st.within!!)!!).readBytes())
        assertTrue(mask.px[50 * 100 + 65] ushr 24 > 0); assertEquals(0, mask.px[50 * 100 + 35] ushr 24) // right side, away from the light
        assertContains(m.call("drawing_shade", buildJsonObject { put("projectId", pid); put("layerId", shadow); put("selection", "nope") })["error"]!!.jsonPrimitive.content, "drawing_select")
    }

    @Test fun `inspect, zoomed and gridded previews, filled shapes, smooth lasso`() {
        val (pid, lid) = doc()
        val r = ok("drawing_inspect", buildJsonObject { put("projectId", pid); put("layerId", lid); put("points", pts(80, 50, 50, 50)) })["result"]!!.jsonObject
        assertEquals(listOf("#FF000000", "#00000000"), r["colors"]!!.jsonArray.map { it.jsonPrimitive.content })
        val b = r["bounds"]!!.jsonArray.map { it.jsonPrimitive.float }
        assertTrue(b[0] in 18f..20f && b[2] in 62f..64f, "bounds $b")
        // the whole picture sits on the white background
        assertEquals("#FFFFFFFF", ok("drawing_inspect", buildJsonObject { put("projectId", pid); put("points", pts(50, 50)) })["result"]!!.jsonObject["colors"]!!.jsonArray[0].jsonPrimitive.content)

        val z = ok("projects_render_preview", buildJsonObject { put("projectId", pid); put("region", buildJsonArray { add(10); add(20); add(40); add(30) }); put("grid", 10) })["result"]!!.jsonObject
        assertEquals(40, z["width"]!!.jsonPrimitive.int); assertEquals(30, z["height"]!!.jsonPrimitive.int)
        val img = fake.decode(java.util.Base64.getDecoder().decode(z["imageBase64"]!!.jsonPrimitive.content))
        assertNotEquals(-1, img.px[5 * 40 + 10]) // a grid line at canvas x = 20
        assertEquals(m.call("projects_render_preview", buildJsonObject { put("projectId", pid); put("region", buildJsonArray { add(500); add(500); add(4); add(4) }) })["ok"]!!.jsonPrimitive.boolean, false)

        ok("drawing_create_shape", buildJsonObject { put("projectId", pid); put("layerId", lid); put("shape", "ellipse"); put("x", 40); put("y", 40); put("width", 10); put("height", 10); put("fill", true) })
        assertEquals("lasso", drawing(pid).layers[0].strokes.last().brush)
        ok("drawing_fill", buildJsonObject { put("projectId", pid); put("layerId", lid); put("lasso", pts(10, 10, 30, 10, 20, 30)); put("smooth", true) })
        assertTrue(drawing(pid).layers[0].strokes.last().points.size / 3 > 10)
        ok("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", lid); put("points", pts(0, 0, 50, 40, 100, 0)); put("smooth", true); put("autoWeight", true) })
        assertTrue(drawing(pid).layers[0].strokes.last().points[2] < 0.2f)
    }

    @Test fun `a batch is one undo step, returnPreview sends a picture, and state shows blend and clip`() {
        val (pid, lid) = doc()
        val ops = buildJsonArray {
            repeat(3) { i -> addJsonObject { put("tool", "drawing_draw_stroke"); putJsonObject("args") { put("layerId", lid); put("points", pts(i, 0, i, 50)) } } }
            addJsonObject { put("tool", "drawing_update_layer"); putJsonObject("args") { put("layerId", lid); put("blend", "multiply"); put("clip", true) } }
        }
        val r = ok("projects_batch", buildJsonObject { put("projectId", pid); put("ops", ops); put("returnPreview", true) }, agent)
        assertEquals(4, r["result"]!!.jsonObject["done"]!!.jsonPrimitive.int)
        assertNotNull(r["preview"]!!.jsonObject["imageBase64"])
        val layer = ok("projects_get_state", buildJsonObject { put("projectId", pid) })["result"]!!.jsonObject["layers"]!!.jsonArray[0].jsonObject
        assertEquals("multiply", layer["blend"]!!.jsonPrimitive.content); assertEquals(true, layer["clip"]!!.jsonPrimitive.boolean)
        assertNull(layer["strokes"]); assertNull(layer["locked"]) // defaults stay out
        ok("projects_undo_last_agent_transaction", buildJsonObject {}, agent)
        assertTrue(drawing(pid).layers[0].strokes.isEmpty())

        val bad = ok("projects_batch", buildJsonObject { put("projectId", pid); put("ops", buildJsonArray { addJsonObject { put("tool", "drawing_fill"); putJsonObject("args") { put("layerId", "nope") } }; addJsonObject { put("tool", "projects_rename"); putJsonObject("args") { put("name", "X") } } }) })
        assertEquals(0, bad["result"]!!.jsonObject["done"]!!.jsonPrimitive.int)
        assertEquals(1, bad["result"]!!.jsonObject["results"]!!.jsonArray.size)
        assertContains(m.call("projects_batch", buildJsonObject { put("projectId", pid); put("ops", buildJsonArray { addJsonObject { put("tool", "projects_batch") } }) })["error"]!!.jsonPrimitive.content, "another batch")
    }

    @Test fun `named points resolve percent anchors landmarks halfway and offsets`() {
        val marks = mapOf("a" to listOf(10f, 20f), "b" to listOf(30f, 60f))
        assertEquals(50f to 25f, namedPoint("50%,25%", 100, 100, marks))
        assertEquals(100f to 50f, namedPoint("right", 100, 100, marks))
        assertEquals(20f to 40f, namedPoint("a~b", 100, 100, marks))
        assertEquals(15f to 30f, namedPoint("a~b:0.25", 100, 100, marks))
        assertEquals(15f to 10f, namedPoint("a@5,-10", 100, 100, marks))
        assertNull(namedPoint("nope", 100, 100, marks))
    }

    @Test fun `a turned head moves its face toward the turn and hides the far ear`() {
        val front = headGuide(100f, 100f, 40f, 0f, 0f)
        assertEquals(front.marks["eye_left"]!!.second, front.marks["eye_right"]!!.second, 0.01f)
        assertTrue(front.marks["eye_left"]!!.first < 100f && front.marks["chin"]!!.second > 140f)
        val right = headGuide(100f, 100f, 40f, 85f, 0f)
        assertTrue(right.marks["nose"]!!.first > 135f, "nose ${right.marks["nose"]}")
        assertTrue("ear_right" in right.hidden && "ear_left" !in right.hidden)
        val up = headGuide(100f, 100f, 40f, 0f, 30f)
        assertTrue(up.marks["eye_left"]!!.second < front.marks["eye_left"]!!.second)
    }

    @Test fun `construct fits a figure and lets strokes shapes and fills use its names`() {
        val (pid, layer) = doc()
        val r = ok("drawing_construct", buildJsonObject { put("projectId", pid); put("pose", "walk"); put("view", "three_quarter_right") })["result"]!!.jsonObject
        val lm = r["landmarks"]!!.jsonObject
        val crown = lm["crown"]!!.jsonArray.map { it.jsonPrimitive.float }; val ground = lm["ground"]!!.jsonArray.map { it.jsonPrimitive.float }
        assertTrue(crown[1] in 0f..15f && ground[1] in 85f..100f, "crown $crown ground $ground") // the full figure fills the canvas
        val d = drawing(pid)
        assertEquals("Construction", d.layers.last().name); assertTrue(d.layers.last().strokes.size > 10)
        assertTrue("knee_left" in d.landmarks)
        ok("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer)
            put("points", buildJsonArray { add("jaw_left"); add(buildJsonArray { add("chin"); add(0.5) }); add("jaw_right"); add("40%,30%") }); put("smooth", true) })
        val st = drawing(pid).layers.first().strokes.last()
        val chin = d.landmarks["chin"]!!
        assertTrue(st.points.chunked(3).any { (x, y, pr) -> hypot(x - chin[0], y - chin[1]) < 0.01f && pr == 0.5f })
        ok("drawing_create_shape", buildJsonObject { put("projectId", pid); put("layerId", layer); put("shape", "ellipse"); put("at", "eye_left"); put("width", 4); put("height", 6); put("fill", true) })
        val eye = drawing(pid).layers.first().strokes.last().points.chunked(3)
        val e = d.landmarks["eye_left"]!!
        assertEquals(e[0], eye.map { it[0] }.average().toFloat(), 0.2f)
        ok("drawing_create_shape", buildJsonObject { put("projectId", pid); put("layerId", layer); put("shape", "line"); put("at", "hip_left"); put("to", "knee_left") })
        assertEquals(d.landmarks["knee_left"]!![1], drawing(pid).layers.first().strokes.last().points[4], 0.01f)
        ok("drawing_fill", buildJsonObject { put("projectId", pid); put("layerId", layer); put("at", "chest") })
        val err = m.call("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer); put("points", buildJsonArray { add("elbow"); add("chin") }) })
        assertTrue(err["error"]!!.jsonPrimitive.content.contains("elbow_left"))
        // a second character keeps the first one's points; set and remove by hand
        ok("drawing_construct", buildJsonObject { put("projectId", pid); put("framing", "head"); put("prefix", "b"); put("place", "right") })
        ok("drawing_landmarks", buildJsonObject { put("projectId", pid); put("set", buildJsonObject { put("grip", "wrist_right@3,0"); put("spot", buildJsonArray { add(1); add(2) }) }); put("remove", buildJsonArray { add("toe_left") }) })
        val all = drawing(pid).landmarks
        assertTrue("b.chin" in all && "chin" in all && "toe_left" !in all && all["spot"] == listOf(1f, 2f))
        assertEquals(all["wrist_right"]!![0] + 3f, all["grip"]!![0], 0.01f)
        // the drawing still saves and loads with its landmarks
        assertEquals(all, (museJson.decodeFromString(Project.serializer(), museJson.encodeToString(Project.serializer(), drawing(pid))) as DrawingProject).landmarks)
    }

    @Test fun `watching a project returns a preview with every change`() {
        val (pid, layer) = doc()
        val stroke = buildJsonObject { put("projectId", pid); put("layerId", layer); put("points", pts(1, 1, 5, 5)) }
        assertNull(m.call("drawing_draw_stroke", stroke, agent)["preview"])
        ok("projects_watch", buildJsonObject { put("projectId", pid) }, agent)
        assertNotNull(m.call("drawing_draw_stroke", stroke, agent)["preview"])
        assertNull(m.call("drawing_draw_stroke", JsonObject(stroke + ("returnPreview" to JsonPrimitive(false))), agent)["preview"])
        ok("projects_watch", buildJsonObject { put("projectId", pid); put("on", false) }, agent)
        assertNull(m.call("drawing_draw_stroke", stroke, agent)["preview"])
    }

    @Test fun `a pen goes by direction length turn and bend like a hand`() {
        val straight = penPath(0f to 0f, listOf(PenMove(dir = 0f, len = 30f), PenMove(turn = 90f, len = 20f)))
        assertEquals(listOf(30f, 20f), straight.takeLast(3).take(2).map { Math.round(it).toFloat() })
        // bend + bulges to the right of the way it goes: going right, that is down
        val arc = penPath(0f to 0f, listOf(PenMove(to = 40f to 0f, bend = 0.25f, pressure = 0.4f)))
        val mid = arc.chunked(3)[arc.size / 6]
        assertTrue(mid[1] in 9f..11f, "bulge ${mid[1]}")
        assertEquals(0.4f, arc.last(), 0.001f)
        val (pid, layer) = doc()
        ok("drawing_construct", buildJsonObject { put("projectId", pid); put("framing", "head") })
        val r = ok("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer); put("autoWeight", true)
            put("pen", buildJsonObject { put("from", "ear_left"); putJsonArray("moves") {
                addJsonObject { put("dir", "down"); put("len", "0.2h"); put("bend", -0.1) }
                addJsonObject { put("to", "chin"); put("bend", -0.15); put("pressure", 0.6) } } }) })["result"]!!.jsonObject
        val chin = drawing(pid).landmarks["chin"]!!
        assertEquals(listOf(Math.round(chin[0]), Math.round(chin[1])), r["end"]!!.jsonArray.map { it.jsonPrimitive.int })
        // the next stroke can carry on from where the pen stopped
        ok("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer)
            put("pen", buildJsonObject { put("from", "pen"); putJsonArray("moves") { addJsonObject { put("turn", -60); put("len", "5%") } } }) })
        val e = m.call("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer); put("pen", buildJsonObject { put("from", "chin"); putJsonArray("moves") { addJsonObject { put("dir", "sideways"); put("len", 5) } } }) })
        assertTrue(e["error"]!!.jsonPrimitive.content.contains("dir"))
        val both = m.call("drawing_draw_stroke", buildJsonObject { put("projectId", pid); put("layerId", layer); put("points", pts(1, 1, 2, 2)); put("pen", buildJsonObject { put("from", "chin") }) })
        assertTrue(both["error"]!!.jsonPrimitive.content.contains("one of them"))
    }

    @Test fun `a figure bends along its line of action and keeps its proportions`() {
        val straight = figureGuide("stand", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, action = listOf(500f, 100f, 500f, 1600f))
        val hp = straight.head.r * 2.42f
        assertEquals(1500f / 7.5f, hp, 5f) // as tall as the line, 7.5 heads
        assertEquals(500f, straight.marks["chest"]!!.first, 0.5f)
        val bent = figureGuide("stand", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, action = penPath(500f to 100f, listOf(PenMove(to = 500f to 1600f, bend = 0.2f))).chunked(3).flatMap { it.take(2) })
        assertTrue(bent.marks["waist"]!!.first < 450f, "waist ${bent.marks["waist"]}") // bulges to the right of the way down: the viewer's left
        assertTrue(abs(bent.head.roll) > 10f) // the head tilts with the line
        // arms stay their length however the body bends
        fun arm(c: Construction) = hypot(c.marks["elbow_left"]!!.first - c.marks["shoulder_left"]!!.first, c.marks["elbow_left"]!!.second - c.marks["shoulder_left"]!!.second) / (c.head.r * 2.42f)
        assertEquals(arm(straight), arm(bent), 0.01f)
        val female = figureGuide("stand", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, "female", listOf(500f, 100f, 500f, 1600f))
        fun width(c: Construction, a: String, b: String) = abs(c.marks[b]!!.first - c.marks[a]!!.first)
        assertTrue(width(female, "shoulder_left", "shoulder_right") < width(straight, "shoulder_left", "shoulder_right"))
        assertTrue(width(female, "hip_left", "hip_right") > width(straight, "hip_left", "hip_right"))
        // shoulders and hips tilt against each other in contrapposto
        val tilted = figureGuide("contrapposto", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, action = listOf(500f, 100f, 500f, 1600f), shoulderTilt = -10f, hipTilt = 10f)
        fun slope(c: Construction, a: String, b: String) = Math.toDegrees(kotlin.math.atan2((c.marks[b]!!.second - c.marks[a]!!.second).toDouble(), (c.marks[b]!!.first - c.marks[a]!!.first).toDouble()))
        assertTrue(slope(tilted, "shoulder_left", "shoulder_right") < slope(straight, "shoulder_left", "shoulder_right") - 5)
        assertTrue(slope(tilted, "hip_left", "hip_right") > slope(figureGuide("contrapposto", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, action = listOf(500f, 100f, 500f, 1600f)), "hip_left", "hip_right") + 5)
        // through the tools: a pen line of action, proportions back, and measuring in heads
        val (pid, _) = doc()
        ok("drawing_create_document", buildJsonObject { put("name", "Big"); put("width", 800); put("height", 1600) })
        val big = m.projectList().first { it.name == "Big" }.id
        val r = ok("drawing_construct", buildJsonObject { put("projectId", big); put("build", "female")
            put("lineOfAction", buildJsonObject { putJsonArray("from") { add(400); add(100) }; putJsonArray("moves") { addJsonObject { putJsonArray("to") { add(420); add(1500) }; put("bend", -0.1) } } }) })["result"]!!.jsonObject
        assertEquals(7.5f, r["proportions"]!!.jsonObject["heightInHeads"]!!.jsonPrimitive.float, 0.3f)
        val meas = ok("drawing_measure", buildJsonObject { put("projectId", big); put("from", "shoulder_left"); put("to", "shoulder_right") })["result"]!!.jsonObject
        assertEquals(r["proportions"]!!.jsonObject["shouldersInHeads"]!!.jsonPrimitive.float, meas["heads"]!!.jsonPrimitive.float, 0.02f)
        assertEquals(2, drawing(big).layers.last().strokes.count { it.color == "#FFE0475B" } + 1) // the red line of action is on the guide
        assertTrue(m.call("drawing_construct", buildJsonObject { put("projectId", pid); put("lineOfAction", buildJsonObject { putJsonArray("from") { add(1); add(1) }; putJsonArray("moves") { addJsonObject { putJsonArray("to") { add(2); add(3) } } } }) })["error"]!!.jsonPrimitive.content.contains("64 px"))
    }

    @Test fun `a mannequin is built from forms that turn, with both feet on the ground`() {
        val line = penPath(500f to 100f, listOf(PenMove(to = 520f to 800f, bend = 0.1f), PenMove(to = 470f to 1500f, bend = -0.1f))).chunked(3).flatMap { it.take(2) }
        val c = figureGuide("contrapposto", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, "female", line, -7f, 10f)
        assertEquals(c.marks["toe_left"]!!.second, c.marks["toe_right"]!!.second, 0.5f) // one ground line, wherever the curve left the feet
        assertEquals(c.marks["ground"]!!.second, c.marks["toe_left"]!!.second, 0.5f)
        val turned = figureGuide("contrapposto", "full", 0f, 0f, 0f, 0f, 0.5f, 7.5f, 0f, 0f, 0f, false, "female", line, -7f, 10f, chestTurn = 60f)
        fun across(x: Construction) = abs(x.marks["shoulder_right"]!!.first - x.marks["shoulder_left"]!!.first)
        assertEquals(across(c) * 0.5f, across(turned), across(c) * 0.08f) // cos 60: a turned chest narrows the shoulders
        assertTrue(turned.lines.size > c.lines.size) // the turned box shows a side face too
    }

    @Test fun `offsets can be in heads and hands have fingers`() {
        val marks = mapOf("a.waist" to listOf(500f, 600f), "waist" to listOf(100f, 100f))
        val head = { pre: String -> if (pre == "a") 200f else 100f }
        assertEquals(420f to 620f, namedPoint("a.waist@-0.4h,0.1h", 1000, 1000, marks, head))
        assertEquals(60f to 105f, namedPoint("waist@-0.4h,5", 1000, 1000, marks, head)) // no prefix: the drawing's own head; px and heads mix
        assertEquals(null, namedPoint("waist@-0.4h,0", 1000, 1000, marks)) // heads need a construction
        val c = figureGuide("stand", "full", 0f, 0f, 1000f, 1600f, 0.5f, 7.5f, 0f, 0f, 0f, false)
        val hp = c.head.r * 2.42f
        val (w, tip) = c.marks["wrist_left"]!! to c.marks["fingertips_left"]!!
        assertEquals(0.75f * hp, hypot(tip.first - w.first, tip.second - w.second), 0.1f * hp) // a hand is about a face long
        assertTrue(c.marks["thumb_left"]!!.first > c.marks["knuckles_left"]!!.first) // the left hand's thumb faces the body's middle
    }
}
