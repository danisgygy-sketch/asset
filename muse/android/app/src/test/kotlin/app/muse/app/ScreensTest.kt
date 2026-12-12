package app.muse.app

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.muse.app.ui.*
import app.muse.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Drives the real screens on the JVM and saves screenshots to build/screenshots for review.
 * Dialog flows (new project, add text) are checked on a device: Robolectric cannot settle after a dialog closes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MuseApplication>()
    private val agent = agentActor("test")

    private fun call(tool: String, vararg a: Pair<String, Any?>, actor: String = USER) =
        app.muse.call(tool, jsonArgs(*a), actor).also { check(it["ok"].toString() == "true") { it.toString() } }["result"]!!

    private var view: android.view.View? = null
    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        view = androidx.compose.ui.platform.LocalView.current
        MuseTheme { content() }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        // captureToImage() times out on its second call under Robolectric; drawing the root view is equivalent here.
        val bmp = rule.runOnIdle { val v = view!!.rootView; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The poster an agent would build in the PRD demo task. */
    private fun posterByAgent(): String {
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

    @Test fun homeListsProjectsAndAgentState() {
        show { HomeScreen(open = {}) }
        rule.onNodeWithText("No projects yet", substring = true).assertExists()
        shot("01-home-empty")
        posterByAgent()
        rule.onNodeWithText("Night Show poster").assertExists()
        rule.onNodeWithText("Studio · 1080×1350 · 3 layer(s)").assertExists()
        shot("02-home-projects")
    }

    @Test fun studioShowsTheAgentPosterAndEditsTheSelection() {
        val pid = posterByAgent()
        show { StudioScreen(pid, back = {}) }
        shot("03-studio-poster")
        rule.onNodeWithText("+ Rectangle").performClick()
        rule.onNodeWithText("Bigger").performClick()
        rule.onNodeWithText("Forward").assertIsNotEnabled() // the new shape is on top
        shot("04-studio-selected")
        val p = app.muse.project(pid) as DesignProject
        val shape = p.layers.last() as ShapeLayer
        assertEquals(1080 * 0.4f * 1.1f, shape.width, 0.5f)
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(3, (app.muse.project(pid) as DesignProject).layers.size)
        rule.onNodeWithText("Undo").performClick()
        assertEquals(4, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun drawingLayersSheetAddsLayers() {
        val r = call("drawing_create_document", "name" to "Sketch", "width" to 2048, "height" to 2048)
        val pid = r.str("projectId")
        call("drawing_create_shape", "projectId" to pid, "layerId" to r.str("layerId"), "shape" to "ellipse", "x" to 424, "y" to 424, "width" to 1200, "height" to 1200, "color" to "#FF1E88E5", "size" to 40)
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithText("Brush").assertExists()
        shot("05-drawing")
        rule.onNodeWithText("Layers").performClick()
        rule.onNodeWithText("+ Add layer").performClick()
        shot("06-drawing-layers")
        assertEquals(2, (app.muse.project(pid) as DrawingProject).layers.size)
    }

    @Test fun agentScreenShowsPairingAndUndoesAgentWork() {
        val pid = posterByAgent()
        show { AgentScreen(back = {}) }
        rule.onNodeWithText("muse-bridge pair", substring = true).assertExists()
        rule.onNodeWithText("Undo last AI change").assertIsEnabled()
        shot("07-agent")
        rule.onNodeWithText("Undo last AI change").performClick()
        assertEquals(2, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun videoScreenShowsTheTimelineAndEditsAClip() {
        val png = java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(30, 120, 200)) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val img = app.muse.assets.add("sky", "sky.png", png, "image/png", 160, 90, null, 0)
        val pid = call("studio_create_video_project", "name" to "Summer reel", "preset" to "9:16", actor = agent).str("projectId")
        call("studio_add_video_clip", "projectId" to pid, "assetId" to img.id, "durationMs" to 2000, actor = agent)
        call("studio_add_video_clip", "projectId" to pid, "assetId" to img.id, "durationMs" to 3000, actor = agent)
        call("studio_add_text_layer", "projectId" to pid, "text" to "SUMMER", "startMs" to 500, "endMs" to 2500, "fontSize" to 120,
            "color" to "#FFFFFFFF", "bold" to true, "align" to "center", "shadow" to true, actor = agent)
        show { VideoScreen(pid, back = {}) }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Preview", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("0:00.0 / 0:05.0").assertExists()
        shot("08-video")
        rule.onNodeWithText("T SUMMER").performClick()
        rule.onNodeWithText("Text overlay").assertExists()
        rule.onNodeWithText("Bottom").performClick()
        val t = (app.muse.project(pid) as VideoProject).layers[0]
        assertEquals(1920 * 0.85f - t.height, t.y, 0.5f)
        shot("09-video-overlay")
        rule.onNodeWithText("Done").performClick()
        rule.onAllNodesWithText("sky.png")[0].performClick()
        rule.onNodeWithText("Later ▶").performClick()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(1, (app.muse.project(pid) as VideoProject).clips.size)
        assertEquals(3000, (app.muse.project(pid) as VideoProject).durationMs)
    }
}
