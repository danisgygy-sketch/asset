package app.muse.app

import app.muse.app.ui.thumbDispatcher
import app.muse.app.ui.greetingHour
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
import app.muse.core.Fx
import app.muse.core.Keyframe
import app.muse.core.Mask
import app.muse.core.Key
import app.muse.core.Appearance
import app.muse.core.StylusConfig
import app.muse.core.Palette
import org.junit.Rule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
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
        thumbDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        greetingHour = { 9 }
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC")) // the export list shows clock times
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

        show { SplashScreen(millis = 600_000) {} }
        shot("00-splash")
        show { HomeScreen(open = {}) }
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
        rule.onNodeWithContentDescription("Create").performClick()
        shot("21-create-sheet")

        show { DrawingScreen(drawing, back = {}) }
        shot("04-drawing")
        rule.onNodeWithContentDescription("Layers").performClick()
        shot("05-drawing-layers")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Brush").performClick() // the active brush: opens its options
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("Straight (parallel lines)").performClick()
        shot("18-drawing-brush-ruler")
        f.call("drawing_set_guides", "projectId" to drawing, "ruler" to kotlinx.serialization.json.JsonNull) // rulers stay with the drawing now: clear it for the next shots
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Color").performClick()
        rule.onNodeWithContentDescription("Custom color").performClick()
        shot("17-color-picker")

        show { StudioScreen(poster, back = {}) }
        shot("06-studio")
        tap("Shapes")
        shot("43-shape-picker")
        tap("Star")
        shot("07-studio-shape")
        rule.onNodeWithContentDescription("Close").performClick()
        tap("Image")
        shot("08-asset-picker")
        rule.onAllNodes(androidx.compose.ui.test.hasText("Character"))[0].performClick()
        shot("09-studio-image")
        tap("Crop")
        shot("10-crop-sheet")

        show { StudioScreen(poster, back = {}) }
        rule.onNodeWithText("Select all").performScrollTo().performClick()
        tap("Arrange")
        rule.onNodeWithText("Group").performScrollTo().performClick()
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

        // picture-in-picture (a stand-in video file: Robolectric decodes no video, so the box and thumbnail stay empty)
        val cam = app.muse.assets.add("cam", "cam.mp4", byteArrayOf(0), "video/mp4", 1080, 1920, null, 0, durationMs = 3000)
        f.call("studio_add_video_layer", "projectId" to video, "assetId" to cam.id, "startMs" to 1000)
        show { VideoScreen(video, back = {}) }
        tap("cam.mp4")
        shot("27-video-pip")
        tap("Speed")
        shot("28-speed-sheet")
        show { VideoScreen(video, back = {}) }
        rule.onAllNodes(androidx.compose.ui.test.hasText("sky.png"))[0].performClick()
        tap("Frame")
        tap("Transform")
        shot("29-clip-transform")

        // layer folders and locks
        val d = app.muse.project(drawing) as app.muse.core.DrawingProject
        val second = f.call("drawing_add_layer", "projectId" to drawing, "name" to "Ink").str("layerId")
        f.call("drawing_create_folder", "projectId" to drawing, "name" to "Face", "layerIds" to kotlinx.serialization.json.JsonArray(listOf(d.layers[0].id, second).map { kotlinx.serialization.json.JsonPrimitive(it) }))
        f.call("drawing_update_layer", "projectId" to drawing, "layerId" to d.layers[0].id, "locked" to true, "alphaLock" to true)
        f.call("drawing_add_layer", "projectId" to drawing, "name" to "Notes")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Layers").performClick()
        shot("30-drawing-folders")

        // batch 3: transitions, effects, keyframe curves, vector paths
        val vp = app.muse.project(video) as app.muse.core.VideoProject
        f.call("studio_set_clip_look", "projectId" to video, "clipId" to vp.clips[1].id, "transition" to "dissolve", "transitionMs" to 600)
        show { VideoScreen(video, back = {}) }
        rule.onAllNodes(androidx.compose.ui.test.hasText("sky.png"))[1].performClick()
        tap("Look")
        tap("Transition")
        shot("31-transition-sheet")
        show { EffectsSheet(listOf(Fx("glow", 0.6f), Fx("blur", 0.3f, enabled = false), Fx("vignette", 0.8f)), {}) {} }
        shot("32-effects-sheet")
        val text = vp.layers.filterIsInstance<app.muse.core.TextLayer>().first()
        show { KeyframeSheet(vp, text, Keyframe(1000, dx = 40f, scale = 1.2f, easing = "bezier", curve = listOf(0.2f, 1.4f, 0.4f, 1f)), {}) }
        shot("33-keyframe-curve")
        val vl = f.call("drawing_add_layer", "projectId" to drawing, "name" to "Lines", "vector" to true).str("layerId")
        f.call("drawing_draw_stroke", "projectId" to drawing, "layerId" to vl, "size" to 24, "color" to "#FFE53935",
            "points" to kotlinx.serialization.json.JsonArray((0..40).map { i -> kotlinx.serialization.json.JsonArray(listOf(300f + i * 36f, 1024f + 300f * kotlin.math.sin(i / 40.0 * Math.PI * 2).toFloat()).map { kotlinx.serialization.json.JsonPrimitive(it) }) }))
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Tools").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Path").performClick()
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { click(center) }
        shot("34-vector-path-edit")
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithContentDescription("Layers").performClick()
        rule.onNodeWithContentDescription("Add layer").performClick()
        shot("35-add-vector-layer")

        // batch 4: colouring options, masks, keys, audio shaping, perspective and symmetry
        f.call("drawing_add_layer", "projectId" to drawing, "name" to "Colour")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Fill").performClick()
        shot("36-fill-options")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        shot("37-rulers-menu")
        rule.onNodeWithText("Perspective: 2 points").performClick()
        shot("38-perspective-2pt")
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("No ruler").performClick()
        rule.onNodeWithContentDescription("Rulers and symmetry").performClick()
        rule.onNodeWithText("Kaleidoscope ×8").performScrollTo().performClick()
        shot("39-kaleidoscope")
        show { MaskSheet(video, "layerId" to text.id, Mask("ellipse", feather = 0.15f), listOf(text)) {} }
        shot("40-mask-sheet")
        show { KeySheet(video, "clipId" to vp.clips[0].id, Key()) {} }
        shot("41-key-sheet")
        val song = app.muse.assets.add("song", "song.mp3", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 4000)
        val au = f.call("studio_add_audio_track", "projectId" to video, "assetId" to song.id).str("clipId")
        f.call("studio_set_audio", "projectId" to video, "clipId" to au, "fadeInMs" to 800, "fadeOutMs" to 1200)
        show { VideoScreen(video, back = {}) }
        tap("♪ song.mp3")
        shot("42-audio-panel")

        // batch 5: appearance, canvas presets and guides, reference window, pixel selection
        f.call("drawing_set_guides", "projectId" to drawing, "symmetry" to kotlinx.serialization.json.JsonNull)
        val star = (app.muse.project(poster) as app.muse.core.DesignProject).layers.filterIsInstance<app.muse.core.ShapeLayer>().first()
        show { AppearanceSheet(poster, star.copy(appearance = Appearance(outlineWidth = 8f, shadowBlur = 24f, shadowY = 18f)), onDismiss = {}) }
        shot("44-appearance-sheet")
        f.call("studio_set_guides", "projectId" to poster, "bleed" to 36, "safeMargin" to 90)
        show { StudioScreen(poster, back = {}) }
        shot("46-studio-guides")
        tap("Canvas")
        shot("45-canvas-sheet")
        val ref = app.muse.assets.add("ref", "ref.png", java.io.ByteArrayOutputStream().also {
            android.graphics.Bitmap.createBitmap(120, 90, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(230, 120, 60)) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray(), "image/png", 120, 90, null, 0)
        f.call("drawing_set_references", "projectId" to drawing, "assetIds" to kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(ref.id))))
        show { DrawingScreen(drawing, back = {}) }
        shot("47-reference-window")
        f.call("drawing_set_references", "projectId" to drawing, "assetIds" to kotlinx.serialization.json.JsonArray(emptyList()))
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Wand").performClick()
        rule.onNodeWithContentDescription("Drawing canvas").performTouchInput { click(center + androidx.compose.ui.geometry.Offset(0f, -height * 0.1f)) } // inside the ring, off the red line
        shot("48-magic-wand")

        // batch 6: markers and the magnetic timeline, layer masks, moving several layers
        // markers outside the picture-in-picture (1–4 s): its preview frame arrives at its own pace, which made this shot flaky
        f.call("studio_add_marker", "projectId" to video, "atMs" to 300, "name" to "Intro")
        f.call("studio_add_marker", "projectId" to video, "atMs" to 4200, "name" to "Drop", "color" to "#FFE53935")
        show { VideoScreen(video, back = {}) }
        rule.onNodeWithContentDescription("Marker Drop").performClick()
        shot("49-video-markers")
        val maskLayer = (app.muse.project(drawing) as app.muse.core.DrawingProject).layers.last().id // the one the screen opens on
        fun line(vararg xy: Float) = kotlinx.serialization.json.JsonArray(xy.toList().chunked(2).map { kotlinx.serialization.json.JsonArray(it.map { v -> kotlinx.serialization.json.JsonPrimitive(v) }) })
        f.call("drawing_draw_stroke", "projectId" to drawing, "layerId" to maskLayer, "size" to 160, "color" to "#FF43A047", "points" to line(300f, 1500f, 1750f, 1500f))
        f.call("drawing_set_layer_mask", "projectId" to drawing, "layerId" to maskLayer, "action" to "add")
        f.call("drawing_draw_stroke", "projectId" to drawing, "layerId" to maskLayer, "target" to "mask", "size" to 300, "points" to line(1024f, 1200f, 1024f, 1800f))
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Tools").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Mask").performClick()
        shot("50-drawing-mask")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Move").performScrollTo().performClick()
        rule.onNodeWithContentDescription("With").performClick()
        rule.onAllNodes(androidx.compose.ui.test.hasText("Ink"))[0].performClick()
        shot("51-move-layers")

        // batch 7: tone, pen settings, palettes, the export queue, audio lanes
        fun pairs(vararg v: Float) = kotlinx.serialization.json.JsonArray(v.toList().chunked(2).map { kotlinx.serialization.json.JsonArray(it.map { x -> kotlinx.serialization.json.JsonPrimitive(x) }) })
        f.call("drawing_set_layer_tone", "projectId" to drawing, "layerId" to maskLayer, "curve" to pairs(0f, 0f, 0.3f, 0.5f, 1f, 1f), "gamma" to 1.4,
            "gradientMap" to kotlinx.serialization.json.JsonArray(listOf("#FF2B1055", "#FFD53369", "#FFFFD26F").map { kotlinx.serialization.json.JsonPrimitive(it) }), "gradientAmount" to 0.6)
        show { ToneSheet(app.muse.project(drawing) as app.muse.core.DrawingProject, maskLayer) {} }
        shot("52-tone-sheet")
        app.setStylus(StylusConfig(curve = StylusConfig.SOFT, tilt = 0.4f, palmRejection = true, offsetY = -24f))
        show { StylusSheet {} }
        shot("53-stylus-sheet")
        listOf("#FFE53935", "#FF1E88E5", "#FF43A047").forEach(app.palettes::used)
        app.palettes.save(Palette("skin", "Skin tones", listOf("#FFFFE0BD", "#FFFFCD94", "#FFEAC086", "#FFC68642", "#FF8D5524")))
        app.palettes.setActive("skin")
        show { PaletteSheet("#FFC68642", {}, {}) }
        shot("54-palette-sheet")
        app.palettes.setActive("builtin:skin_tones_portraits/skin_tones_portraits_002")
        show { PaletteSheet("#FFF5C7A9", {}, {}) }
        shot("54b-palette-collections")
        app.palettes.setActive("skin")
        app.exporter.now = { 1_760_000_000_000L }
        app.exporter.record("Poster.png", "Pictures/Muse/Poster.png", "file:///x/Poster.png", "png")
        app.exporter.record("Poster.jpg", "Pictures/Muse/Poster.jpg", "file:///x/Poster.jpg", "jpeg")
        show { ExportsSheet {} }
        shot("55-exports-sheet")
        val voice = f.call("studio_add_audio_track", "projectId" to video, "assetId" to song.id, "startMs" to 1000, "trimEndMs" to 1500, "track" to 1).str("clipId")
        f.call("studio_set_audio_track", "projectId" to video, "track" to 1, "voice" to true, "name" to "Voice")
        f.call("studio_set_audio_track", "projectId" to video, "track" to 0, "duck" to 0.7)
        show { VideoScreen(video, back = {}) }
        rule.onNodeWithText("🎙 song.mp3").performClick()
        shot("56-audio-lanes")
        // comics: a speech balloon with a tail, a thought cloud and a shout; the Text tool open with its shapes
        val dp = app.muse.project(drawing) as app.muse.core.DrawingProject
        fun balloon(text: String, x: Float, y: Float, vararg a: Pair<String, Any?>) =
            f.call("drawing_add_balloon", "projectId" to drawing, "text" to text, "x" to dp.width * x, "y" to dp.height * y, "fontSize" to dp.width * 0.035f, *a)
        balloon("Where were you\nlast night?", 0.3f, 0.2f, "tailX" to dp.width * 0.2f, "tailY" to dp.height * 0.4f)
        balloon("He knows…", 0.72f, 0.45f, "shape" to "thought", "tailX" to dp.width * 0.8f, "tailY" to dp.height * 0.65f)
        balloon("WAIT!", 0.4f, 0.75f, "shape" to "shout", "bold" to true, "fill" to "#FFFFF176")
        show { DrawingScreen(drawing, back = {}) }
        rule.onNodeWithContentDescription("Text").performScrollTo().performClick()
        shot("57-comic-balloons")
        app.seedPacks()
        show { AssetPickerSheet(AssetKind.IMAGE, {}) {} }
        rule.onNodeWithText("Stickers").performClick()
        shot("58-sticker-picker")
    }
}
