package app.muse.app

import android.graphics.Bitmap
import app.muse.app.ui.jsonArgs
import app.muse.app.ui.str
import app.muse.core.USER
import app.muse.core.agentActor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Projects built the way an agent (or user) would, shared by the screen tests. */
class Fixtures(private val app: MuseApplication) {
    val agent = agentActor("test")

    fun call(tool: String, vararg a: Pair<String, Any?>, actor: String = USER): JsonElement =
        app.muse.call(tool, jsonArgs(*a), actor).also { check(it["ok"].toString() == "true") { it.toString() } }["result"]!!

    /** The poster from the PRD demo task, with a published drawing in it. */
    fun poster(): String {
        val art = call("drawing_create_document", "name" to "Character", "width" to 800, "height" to 800, "background" to "#00000000", actor = agent)
        val pts = JsonArray((0..40).map { i -> val t = i / 40.0 * 2 * Math.PI; JsonArray(listOf(JsonPrimitive(400 + 300 * Math.cos(t)), JsonPrimitive(400 + 300 * Math.sin(t)))) })
        call("drawing_draw_stroke", "projectId" to art.str("projectId"), "layerId" to art.str("layerId"), "points" to pts, "color" to "#FF7CC4FF", "size" to 60, actor = agent)
        val asset = call("drawing_publish_to_library", "projectId" to art.str("projectId"), "name" to "Character", actor = agent)
        val pid = call("studio_create_design_project", "name" to "Night Show poster", "preset" to "4:5", "background" to "#FF101018", actor = agent).str("projectId")
        call("studio_add_shape_layer", "projectId" to pid, "shape" to "rect", "x" to 0, "y" to 950, "width" to 1080, "height" to 400, "fill" to "#FF2B2BFF", actor = agent)
        call("studio_add_image_layer", "projectId" to pid, "assetId" to asset.str("id"), "y" to 120, actor = agent)
        call("studio_add_text_layer", "projectId" to pid, "text" to "NIGHT SHOW\n12 DEC · CITY HALL", "y" to 1000, "fontSize" to 92, "color" to "#FFFFFFFF", "bold" to true, "align" to "center", actor = agent)
        return pid
    }

    fun drawing(): String {
        val r = call("drawing_create_document", "name" to "Sketch", "width" to 2048, "height" to 2048)
        call("drawing_create_shape", "projectId" to r.str("projectId"), "layerId" to r.str("layerId"), "shape" to "ellipse", "x" to 424, "y" to 424, "width" to 1200, "height" to 1200, "color" to "#FF1E88E5", "size" to 40)
        return r.str("projectId")
    }

    /** A 5 s reel: two image clips and a timed title (Robolectric cannot decode real video). */
    fun video(): String {
        val png = java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(30, 120, 200)) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val img = app.muse.assets.add("sky", "sky.png", png, "image/png", 160, 90, null, 0)
        val pid = call("studio_create_video_project", "name" to "Summer reel", "preset" to "9:16", actor = agent).str("projectId")
        call("studio_add_video_clip", "projectId" to pid, "assetId" to img.id, "durationMs" to 2000, actor = agent)
        call("studio_add_video_clip", "projectId" to pid, "assetId" to img.id, "durationMs" to 3000, actor = agent)
        call("studio_add_text_layer", "projectId" to pid, "text" to "SUMMER", "startMs" to 500, "endMs" to 2500, "fontSize" to 120,
            "color" to "#FFFFFFFF", "bold" to true, "align" to "center", "shadow" to true, actor = agent)
        return pid
    }
}
