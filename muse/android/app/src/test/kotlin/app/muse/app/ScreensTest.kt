package app.muse.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.muse.app.ui.*
import app.muse.core.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real screens on the JVM and checks what user actions do. Looks are covered by [ScreenGalleryTest]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MuseApplication>()
    private val f by lazy { Fixtures(app) }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent { MuseTheme { content() } }

    @Test fun homeListsProjectsAndAgentState() {
        show { HomeScreen(open = {}) }
        rule.onNodeWithText("No projects yet", substring = true).assertExists()
        f.poster()
        rule.onNodeWithText("Night Show poster").assertExists()
        rule.onNodeWithText("Studio · 1080×1350 · 3 layer(s)").assertExists()
    }

    @Test fun studioShowsTheAgentPosterAndEditsTheSelection() {
        val pid = f.poster()
        show { StudioScreen(pid, back = {}) }
        rule.onNodeWithText("+ Rectangle").performClick()
        rule.onNodeWithText("Bigger").performClick()
        rule.onNodeWithText("Forward").assertIsNotEnabled() // the new shape is on top
        val shape = (app.muse.project(pid) as DesignProject).layers.last() as ShapeLayer
        assertEquals(1080 * 0.4f * 1.1f, shape.width, 0.5f)
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(3, (app.muse.project(pid) as DesignProject).layers.size)
        rule.onNodeWithText("Undo").performClick()
        assertEquals(4, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun drawingLayersSheetAddsLayers() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithText("Brush").assertExists()
        rule.onNodeWithText("Layers").performClick()
        rule.onNodeWithText("+ Add layer").performClick()
        assertEquals(2, (app.muse.project(pid) as DrawingProject).layers.size)
    }

    @Test fun agentScreenShowsPairingAndUndoesAgentWork() {
        val pid = f.poster()
        show { AgentScreen(back = {}) }
        rule.onNodeWithText("muse-bridge pair", substring = true).assertExists()
        rule.onNodeWithText("Undo last AI change").assertIsEnabled()
        rule.onNodeWithText("Undo last AI change").performClick()
        assertEquals(2, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun videoScreenShowsTheTimelineAndEditsAClip() {
        val pid = f.video()
        show { VideoScreen(pid, back = {}) }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Preview", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("0:00.0 / 0:05.0").assertExists()
        rule.onNodeWithText("T SUMMER").performClick()
        rule.onNodeWithText("Text overlay").assertExists()
        rule.onNodeWithText("Bottom").performClick()
        val t = (app.muse.project(pid) as VideoProject).layers[0]
        assertEquals(1920 * 0.85f - t.height, t.y, 0.5f)
        rule.onNodeWithText("Done").performClick()
        rule.onAllNodesWithText("sky.png")[0].performClick()
        rule.onNodeWithText("Later ▶").performClick()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(1, (app.muse.project(pid) as VideoProject).clips.size)
        assertEquals(3000, (app.muse.project(pid) as VideoProject).durationMs)
    }
}
