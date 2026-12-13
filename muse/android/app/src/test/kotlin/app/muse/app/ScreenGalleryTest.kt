package app.muse.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.muse.app.ui.*
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every screen, dialog and sheet as a golden image in src/test/screenshots/<variant>/.
 * Record: ./gradlew :app:recordRoborazziDebug — check: ./gradlew :app:verifyRoborazziDebug.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenGalleryTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<MuseApplication>()

    @Test fun phone() = gallery("phone")
    @Config(qualifiers = "+night") @Test fun phoneDark() = gallery("phone-dark")
    @Config(qualifiers = "w1280dp-h800dp-xhdpi") @Test fun tablet() = gallery("tablet")
    @Test fun phoneLargeFont() { RuntimeEnvironment.setFontScale(1.3f); gallery("phone-font130") }

    private fun gallery(variant: String) {
        val f = Fixtures(app)
        var screen by mutableStateOf<@Composable () -> Unit>({ HomeScreen(open = {}) })
        // no ripples: a press ripple left behind by a tap fades on a timer the test clock does not drive
        rule.setContent { MuseTheme { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) { screen() } } }
        fun capture(name: String) = captureScreenRoboImage("src/test/screenshots/$variant/$name.png")
        fun shot(name: String) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000); rule.waitForIdle(); capture(name) } // let tab and ripple animations settle
        fun tap(text: String) = rule.onNodeWithText(text).performClick()
        fun show(s: @Composable () -> Unit) { screen = { }; rule.waitForIdle(); screen = s }
        /** A dialog with a text field never reports idle under Robolectric on phone sizes: open it on a stopped clock, shoot, close it. */
        fun dialogShot(name: String, open: () -> Unit) {
            rule.waitForIdle(); rule.mainClock.autoAdvance = false
            open(); rule.mainClock.advanceTimeBy(2_000); capture(name)
            val back = screen; screen = { }; rule.mainClock.advanceTimeBy(500)
            rule.mainClock.autoAdvance = true; screen = back
        }

        shot("01-home-empty")
        dialogShot("02-new-design-dialog") { tap("Studio") }

        // before any project exists, so the activity list holds no clock times or random ids
        show { AgentScreen(back = {}) }
        shot("15-agent")

        val poster = f.poster(); val drawing = f.drawing(); val video = f.video()
        show { HomeScreen(open = {}) }
        shot("03-home-projects")
        tap("Projects")
        shot("19-projects-tab")
        tap("Library")
        shot("20-library-tab")
        tap("Create")
        shot("21-create-sheet")

        show { DrawingScreen(drawing, back = {}) }
        shot("04-drawing")
        rule.onNodeWithContentDescription("Layers").performClick()
        shot("05-drawing-layers")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick() // the active brush: opens its options
        rule.onNodeWithContentDescription("Ruler: off").performClick()
        rule.onNodeWithContentDescription("Ruler: straight").performClick()
        shot("18-drawing-brush-ruler")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Custom color").performClick()
        shot("17-color-picker")

        show { StudioScreen(poster, back = {}) }
        shot("06-studio")
        tap("Rectangle")
        shot("07-studio-shape")
        tap("Done")
        tap("Image")
        shot("08-asset-picker")
        rule.onAllNodes(androidx.compose.ui.test.hasText("Character"))[0].performClick()
        shot("09-studio-image")
        tap("Crop")
        shot("10-crop-sheet")

        show { StudioScreen(poster, back = {}) }
        rule.onNodeWithText("Select").performScrollTo().performClick()
        tap("Group")
        shot("22-studio-group")
        val title = (app.muse.project(poster) as app.muse.core.DesignProject).layers.filterIsInstance<app.muse.core.TextLayer>().first()
        show { FontSheet(title, onDismiss = {}) { _, _ -> } }
        shot("25-font-sheet")
        show { TextStyleSheet(title.copy(background = "#FF000000", outlineWidth = 4f), onDismiss = {}) { } }
        shot("26-text-style-sheet")

        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick()
        rule.onNodeWithText("Edit brush").performScrollTo().performClick()
        shot("23-brush-editor")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick()
        rule.onNodeWithText("Library").performScrollTo().performClick()
        shot("24-brush-library")

        show { StudioScreen(poster, back = {}) }
        dialogShot("11-add-text-dialog") { tap("Text") }

        show { StudioScreen(f.call("studio_create_from_template", "templateId" to "event-poster").str("projectId"), back = {}) }
        shot("16-template-poster")

        show { VideoScreen(video, back = {}) }
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Preview", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("13-video")
        tap("T SUMMER")
        shot("14-video-overlay")
    }
}
