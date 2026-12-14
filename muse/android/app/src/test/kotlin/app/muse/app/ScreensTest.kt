package app.muse.app

import app.muse.app.ui.backgroundWork
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.muse.app.ui.*
import app.muse.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** The drawing once the user's queued strokes have landed. */
    private fun drawingNow(id: String) = rule.settled().let { app.muse.project(id) as DrawingProject }
    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent { MuseTheme { content() } }

    @Test fun homeListsProjectsAndAgentState() {
        show { HomeScreen(open = {}) }
        rule.onNodeWithText("New Project").assertExists()
        f.poster()
        rule.onAllNodesWithText("Night Show poster").assertCountEquals(1) // the Recent row
        rule.onNodeWithText("Projects").performClick()
        rule.onNodeWithText("Design · 1080×1350 · 3 layer(s)").assertExists()
    }

    @Test fun studioShowsTheAgentPosterAndEditsTheSelection() {
        val pid = f.poster()
        show { StudioScreen(pid, back = {}) }
        rule.onNodeWithText("Shapes").performClick()
        rule.onNodeWithText("Rectangle").performClick()
        rule.onNodeWithText("Arrange").performClick()
        rule.onNodeWithText("Bigger").performClick()
        rule.onNodeWithText("Forward").assertIsNotEnabled() // the new shape is on top
        val shape = (app.muse.project(pid) as DesignProject).layers.last() as ShapeLayer
        assertEquals(1080 * 0.4f * 1.1f, shape.width, 0.5f)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(3, (app.muse.project(pid) as DesignProject).layers.size)
        rule.onNodeWithContentDescription("Undo").performClick()
        assertEquals(4, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun drawingLayersSheetAddsLayers() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Brush").assertExists()
        rule.onNodeWithContentDescription("Layers").performClick()
        rule.onNodeWithContentDescription("Add layer").performClick()
        rule.onNodeWithText("Layer").performClick()
        assertEquals(2, drawingNow(pid).layers.size)
    }

    @Test fun layersReorderByLongPressAndDrag() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Layers").performClick()
        rule.onNodeWithContentDescription("Add layer").performClick()
        rule.onNodeWithText("Layer").performClick()
        val top = drawingNow(pid).layers.last()
        rule.onNodeWithText(top.name).performTouchInput {
            down(center)
            moveBy(Offset.Zero, delayMillis = viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(0f, 400f)) // far below the last row: clamps to the bottom
            up()
        }
        assertEquals(top.id, drawingNow(pid).layers.first().id)
    }

    @Test fun agoIsShortAndHuman() {
        val now = 10L * 24 * 3_600_000
        assertEquals("just now", ago(now - 60_000, now))
        assertEquals("12 min ago", ago(now - 12 * 60_000, now))
        assertEquals("3 h ago", ago(now - 3 * 3_600_000, now))
        assertEquals("2 d ago", ago(now - 2 * 24 * 3_600_000, now))
        assertEquals("", ago(0, now))
    }

    @Test fun straightRulerKeepsAWobblyStrokeOnOneLine() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("Straight (parallel lines)").performClick()
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.55f, height * 0.35f))
            moveTo(Offset(width * 0.7f, height * 0.38f)); moveTo(Offset(width * 0.85f, height * 0.33f))
            up()
        }
        val pts = drawingNow(pid).layers.last().strokes.last().points
        val ys = pts.filterIndexed { i, _ -> i % 3 == 1 }
        assertEquals(3, ys.size)
        ys.forEach { assertEquals(ys[0], it, 0.01f) } // the ruler is horizontal, so every point keeps the start's height
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        assertEquals(false, drawingNow(pid).guides?.ruler?.circle) // kept with the drawing
    }

    @Test fun textToolPicksMovesRestylesAndDeletesBalloons() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        fun balloons() = drawingNow(pid).layers.flatMap { it.balloons }
        // shortcut: a text field inside a Dialog never idles under Robolectric, so the "New balloon" dialog is skipped and the balloon added by its tool
        val d = app.muse.project(pid) as DrawingProject
        f.call("drawing_add_balloon", "projectId" to pid, "text" to "Hello!", "x" to d.width / 2f, "y" to d.height / 2f, "tailX" to d.width / 2f, "tailY" to d.height * 0.9f)
        val b = balloons().single()
        assertEquals("Balloons", drawingNow(pid).layers.last().name)
        rule.onNodeWithContentDescription("Text").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { click(center) } // a tap picks the balloon
        rule.onNodeWithContentDescription("Shape").performClick()
        rule.onNodeWithContentDescription("Shout").performClick()
        assertEquals("shout", balloons().single().shape)
        rule.onNodeWithContentDescription("Back").performClick()
        // a drag inside the balloon moves it; the tail tip stays on the speaker
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { down(center); moveTo(center + Offset(width * 0.1f, 0f)); moveTo(center + Offset(width * 0.2f, 0f)); up() }
        assertTrue(balloons().single().x > b.x + 1f)
        assertEquals(b.tailX, balloons().single().tailX)
        rule.onNodeWithContentDescription("Tail").performClick()
        assertEquals(null, balloons().single().tailX)
        rule.onNodeWithContentDescription("Delete").performScrollTo().performClick()
        assertTrue(balloons().isEmpty())
    }

    @Test fun shippedPacksSeedIntoTheLibraryAndShowInThePicker() {
        app.seedPacks()
        val index = museJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(BundledAsset.serializer()), app.assets.open("library/index.json").use { it.readBytes().decodeToString() })
        val packs = app.muse.assets.list().filter { it.pack != null }.associateBy { it.id }
        assertEquals(index.map { it.id }.toSet(), packs.keys)
        index.forEach { b -> // every shipped file is a picture of the size its entry says
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.muse.assets.file(packs.getValue(b.id)).inputStream().use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            assertEquals(b.id, b.width to b.height, o.outWidth to o.outHeight)
        }
        show { AssetPickerSheet(AssetKind.IMAGE, {}) {} }
        rule.onNodeWithText("Comic").performClick()
        rule.onNodeWithText("Focus lines").assertExists()
    }

    @Test fun markersAndMagneticRippleDelete() {
        val pid = f.video()
        show { VideoScreen(pid, back = {}) }
        rule.onNodeWithText("Markers").performScrollTo().performClick()
        rule.onNodeWithText("Add").performClick()
        assertEquals(1, (app.muse.project(pid) as app.muse.core.VideoProject).markers.size)
        rule.onNodeWithText("Delete").assertExists() // the new marker's panel
        // ripple delete of the first (2 s) clip, magnet on by default: a caption over the second clip moves 2 s earlier with it
        val caption = f.call("studio_add_text_layer", "projectId" to pid, "text" to "Later", "startMs" to 3000, "endMs" to 4000).str("layerId")
        rule.onAllNodes(androidx.compose.ui.test.hasText("sky.png"))[0].performClick()
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(1000L, (app.muse.project(pid) as app.muse.core.VideoProject).timing[caption]!!.startMs)
    }

    @Test fun magicWandSelectionKeepsPaintInside() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Wand").performClick()
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { click(center) }
        rule.onNodeWithContentDescription("Deselect").assertExists()
        rule.onNodeWithText("Edge").performClick()
        rule.onNodeWithText("Feather").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Paint").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { down(center); moveTo(center + Offset(width * 0.3f, 0f)); up() }
        val sel = drawingNow(pid).layers.last().strokes.last().within
        assertTrue(sel != null && app.muse.assets.get(sel)!!.hidden)
        rule.onNodeWithContentDescription("Deselect").performClick()
        rule.onNodeWithContentDescription("Deselect").assertDoesNotExist()
    }

    @Test fun fillEyedropperAndMirrorFromTheToolRail() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        fun strokes() = drawingNow(pid).layers.last().strokes
        val before = strokes().size
        rule.onNodeWithContentDescription("Fill").performClick()
        rule.onRoot().performTouchInput { click(Offset(width * 0.6f, height * 0.4f)) }
        assertEquals("fill", strokes().last().brush)
        rule.onNodeWithContentDescription("Tools").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Picker").performClick()
        rule.onRoot().performTouchInput { click(Offset(width * 0.6f, height * 0.4f)) }
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Brush").assertIsSelected() // picking a colour hands back the brush
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("Mirror left-right").performClick()
        rule.onRoot().performTouchInput { down(Offset(width * 0.55f, height * 0.35f)); moveTo(Offset(width * 0.7f, height * 0.38f)); up() }
        assertEquals(before + 3, strokes().size) // fill + stroke + its mirror
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("Radial ×6").performClick()
        rule.onRoot().performTouchInput { down(Offset(width * 0.55f, height * 0.35f)); moveTo(Offset(width * 0.6f, height * 0.38f)); up() }
        assertEquals(before + 9, strokes().size) // and six turned copies
        // a drag with the fill tool is a lasso fill
        rule.onNodeWithContentDescription("Fill").performClick()
        rule.onRoot().performTouchInput { down(Offset(width * 0.4f, height * 0.3f)); moveTo(Offset(width * 0.7f, height * 0.3f)); moveTo(Offset(width * 0.7f, height * 0.5f)); moveTo(Offset(width * 0.4f, height * 0.5f)); up() }
        assertEquals("lasso", strokes().last().brush)
    }

    @Test fun gradientLassoAndViewTools() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        fun layer() = drawingNow(pid).layers.last()
        rule.onNodeWithContentDescription("Tools").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Gradient").performClick()
        rule.onRoot().performTouchInput { down(center); moveTo(center + Offset(120f, 0f)); up() }
        assertEquals("gradient", layer().strokes.last().brush)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Lasso").performClick()
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.2f, height * 0.1f)); moveTo(Offset(width * 0.98f, height * 0.1f))
            moveTo(Offset(width * 0.98f, height * 0.8f)); moveTo(Offset(width * 0.2f, height * 0.8f)); up()
        }
        rule.onNodeWithText("Copy").performScrollTo().performClick() // the copy lands on a new layer, ready to move
        assertEquals(2, drawingNow(pid).layers.size)
        rule.onNodeWithText("Flip").performClick()
        rule.onNodeWithContentDescription("Undo").performClick(); rule.onNodeWithContentDescription("Undo").performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Lasso").performClick()
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.2f, height * 0.1f)); moveTo(Offset(width * 0.98f, height * 0.1f))
            moveTo(Offset(width * 0.98f, height * 0.8f)); moveTo(Offset(width * 0.2f, height * 0.8f)); up()
        }
        val before = layer().strokes.sumOf { it.points.size }
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertTrue(layer().strokes.none { it.brush == "gradient" }) // its start was inside the lasso
        assertTrue(layer().strokes.sumOf { it.points.size } < before) // the circle was cut at the lasso's edge
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Flip view").performClick()
        rule.onNodeWithContentDescription("Reset view").performClick()
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Flip view").assertExists()
    }

    @Test fun studioSelectsAllGroupsAlignsAndSpaces() {
        val pid = f.poster()
        show { StudioScreen(pid, back = {}) }
        fun layers() = (app.muse.project(pid) as DesignProject).layers
        rule.onNodeWithText("Select all").performScrollTo().performClick()
        rule.onNodeWithText("Arrange").performClick()
        rule.onNodeWithText("Group").performScrollTo().performClick()
        assertEquals(1, layers().map { it.group }.distinct().size)
        assertTrue(layers().all { it.group != null })
        val bandY = layers()[0].y
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Align").performClick()
        rule.onNodeWithText("Top").performScrollTo().performClick() // one group: aligns to the page as a whole
        assertEquals(bandY - 120f, layers()[0].y, 0.5f)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Arrange").performClick()
        rule.onNodeWithText("Ungroup").performScrollTo().performClick()
        assertTrue(layers().all { it.group == null })
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Align").performClick()
        rule.onNodeWithText("Space down").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Select all").assertExists()
    }

    @Test fun drawingUsesPresetsAndOpensTheBrushEditorAndLibrary() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick() // the active brush: opens its options
        rule.onNodeWithText("Calligraphy").performScrollTo().performClick()
        rule.onRoot().performTouchInput { down(center); moveTo(center + Offset(150f, 60f)); up() }
        val st = drawingNow(pid).layers.last().strokes.last()
        assertEquals(0.2f, st.spec!!.roundness)
        rule.onNodeWithText("Edit brush").performScrollTo().performClick()
        rule.onNodeWithText("Brush settings").assertExists()
        rule.onNodeWithContentDescription("Brush preview").assertExists()
    }

    @Test fun paletteSheetFillsMyPaletteAndCopiesBuiltIns() {
        show { PaletteSheet("#FF123456", {}, {}) }
        rule.onNodeWithText("My Palette").assertIsSelected()
        rule.onNodeWithContentDescription("Add current colour").performClick()
        assertEquals(listOf("#FF123456"), app.palettes.palettes()[0].colors)
        rule.onNodeWithContentDescription("Colour 123456").performTouchInput { longClick() }
        assertTrue(app.palettes.palettes()[0].colors.isEmpty())
        val tab = PALETTE_TABS.first(); val cat = tab.categories.first()
        rule.onNodeWithText(tab.name).performScrollTo().performClick()
        rule.onNodeWithText(cat.palettes[0].name).performClick()
        rule.onNodeWithContentDescription("Add current colour").assertDoesNotExist() // built-ins are read-only
        rule.onNodeWithText("Copy to Mine").performScrollTo().performClick()
        assertEquals(cat.palettes[0].colors, app.palettes.palettes().last().colors)
    }

    @Test fun drawingBrushLibraryShowsPresetsAndMaterials() {
        val pid = f.drawing()
        show { DrawingScreen(pid, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick()
        rule.onNodeWithText("Library").performScrollTo().performClick()
        rule.onNodeWithText("Brush library").assertExists()
        rule.onNodeWithText("Ink").performScrollTo().performClick()
        rule.onAllNodesWithContentDescription("Add to favourites")[0].performClick()
        assertEquals(setOf("pen"), app.muse.library.favorites())
        rule.onNodeWithText("Favourites").assertExists()
        rule.onNodeWithText("Materials").performClick()
        rule.onNodeWithText("Patterns (fill)").assertExists()
    }

    @Test fun agentScreenShowsPairingAndUndoesAgentWork() {
        val pid = f.poster()
        show { AgentScreen(back = {}) }
        rule.onNodeWithText("muse-bridge.mjs pair", substring = true).assertDoesNotExist() // the token stays hidden until asked for
        rule.onNodeWithContentDescription("Show").performClick()
        rule.onNodeWithText("muse-bridge.mjs pair", substring = true).assertExists()
        rule.onNodeWithText("Undo AI").assertIsEnabled()
        rule.onNodeWithText("Undo AI").performClick()
        assertEquals(2, (app.muse.project(pid) as DesignProject).layers.size)
    }

    @Test fun videoScreenShowsTheTimelineAndEditsAClip() {
        val pid = f.video()
        show { VideoScreen(pid, back = {}) }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Preview", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("0:00.0 / 0:05.0").assertExists()
        rule.onNodeWithText("T SUMMER").performClick()
        rule.onNodeWithText("Position").performScrollTo().performClick()
        rule.onNodeWithText("Bottom").performClick()
        val t = (app.muse.project(pid) as VideoProject).layers[0]
        assertEquals(1920 * 0.85f - t.height, t.y, 0.5f)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onAllNodesWithText("sky.png")[0].performClick()
        rule.onNodeWithText("Frame").performScrollTo().performClick()
        rule.onNodeWithText("Later").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(1, (app.muse.project(pid) as VideoProject).clips.size)
        assertEquals(3000, (app.muse.project(pid) as VideoProject).durationMs)
    }
}

/**
 * Waits for the user's queued changes and the canvas pictures, which run on their own threads and report back through
 * the main looper, then for the UI. waitUntil alone does not run the looper under Robolectric.
 */
fun androidx.compose.ui.test.junit4.ComposeContentTestRule.settled() {
    waitForIdle() // lets effects start, so their work is counted
    repeat(500) {
        if (backgroundWork.get() == 0) return waitForIdle()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); mainClock.advanceTimeByFrame(); Thread.sleep(10)
    }
    error("background work stuck: ${backgroundWork.get()}")
}
