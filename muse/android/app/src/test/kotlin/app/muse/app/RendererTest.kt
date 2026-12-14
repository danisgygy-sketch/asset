package app.muse.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import app.muse.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.test.core.app.ApplicationProvider
import java.nio.file.Files

/** Pixel checks of the real android.graphics renderer (Robolectric native graphics). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RendererTest {
    private val assets = AssetStore(Files.createTempDirectory("assets").toFile())
    private val r = Renderer(assets, ApplicationProvider.getApplicationContext<android.content.Context>().assets)

    private fun Bitmap.rgb(x: Int, y: Int) = getPixel(x, y) and 0xFFFFFF

    @Test fun designLayersDrawInOrderWithRotationAndOpacity() {
        val p = DesignProject("p", "P", 200, 100, "#FFFF0000", listOf(
            ShapeLayer("a", "a", 10f, 10f, 50f, 50f, fill = "#FF0000FF"),
            ShapeLayer("b", "b", 40f, 10f, 50f, 50f, fill = "#FF00FF00"), // on top of a, overlapping x 40..60
            ShapeLayer("c", "c", 120f, 10f, 60f, 20f, fill = "#FF000000", rotation = 90f), // becomes 20 wide, 60 tall around (150,20)
            ShapeLayer("d", "d", 0f, 80f, 200f, 20f, fill = "#FFFFFFFF", opacity = 0.5f),
        ))
        val b = r.bitmap(p, 200)
        assertEquals(0xFF0000, b.rgb(5, 5))     // background
        assertEquals(0x0000FF, b.rgb(20, 30))   // a
        assertEquals(0x00FF00, b.rgb(50, 30))   // b covers a
        assertEquals(0x000000, b.rgb(150, 45))  // c rotated: now reaches y=50
        assertEquals(0xFF0000, b.rgb(170, 20))  // ...and no longer x=170
        val half = b.rgb(100, 90)                // d: white at 50% over red
        assertTrue(Color.green(half) in 120..135 && Color.red(half) == 255)
    }

    @Test fun drawingStrokesEraseOnlyTheirOwnLayer() {
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(
            DrawingLayer("l1", "under", strokes = listOf(Stroke("s1", listOf(10f, 50f, 1f, 90f, 50f, 1f), "#FF0000FF", 20f))),
            DrawingLayer("l2", "over", strokes = listOf(
                Stroke("s2", listOf(50f, 10f, 1f, 50f, 90f, 1f), "#FF00FF00", 20f),
                Stroke("s3", listOf(50f, 40f, 1f, 50f, 60f, 1f), "#FF000000", 30f, erase = true),
            )),
        ))
        val b = r.bitmap(p, 100)
        assertEquals(0x0000FF, b.rgb(50, 50)) // green erased there, blue beneath survives
        assertEquals(0x00FF00, b.rgb(50, 20))
        assertEquals(0xFFFFFF, b.rgb(5, 5))
        val layerOnly = r.bitmap(p, 100, onlyLayer = "l2")
        assertEquals(0, Color.alpha(layerOnly.getPixel(5, 5))) // transparent background for a single layer
    }

    @Test fun textAndImagesRenderAndPngRoundTrips() {
        val src = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val bytes = java.io.ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val a = assets.add("img", "img", bytes, "image/png", 4, 2, null, 0)
        val p = DesignProject("p", "P", 300, 200, "#FFFFFFFF", listOf(
            ImageLayer("i", "i", 0f, 0f, 100f, 50f, a.id),
            TextLayer("t", "t", 0f, 100f, 300f, 100f, "WWWW", fontSize = 80f, color = "#FF000000", bold = true),
        ))
        val png = r.encode(p, 150)
        assertEquals(150, png.width); assertEquals(100, png.height)
        val back = BitmapFactory.decodeByteArray(png.bytes, 0, png.bytes.size)
        assertEquals(0xFF00FF, back.rgb(20, 10))
        var dark = 0
        for (x in 0 until 150) for (y in 50 until 100) if (back.rgb(x, y) == 0) dark++
        assertTrue("text should paint pixels, got $dark", dark > 200)
    }

    @Test fun gradientCropAndJpeg() {
        val src = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { for (x in 0..39) for (y in 0..19) setPixel(x, y, if (x < 20) Color.RED else Color.BLUE) }
        val bytes = java.io.ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val a = assets.add("half", "half", bytes, "image/png", 40, 20, null, 0)
        val p = DesignProject("p", "P", 200, 200, "#00000000", listOf(
            ShapeLayer("g", "g", 0f, 0f, 200f, 100f, fill = "#FF000000", gradient = "#FFFFFFFF", gradientAngle = 90f),
            ImageLayer("i", "i", 0f, 100f, 100f, 100f, a.id, crop = listOf(0.5f, 0f, 0f, 0f)), // only the blue half
        ))
        val b = r.bitmap(p, 200)
        val top = Color.red(b.getPixel(100, 2)); val bottom = Color.red(b.getPixel(100, 97))
        assertTrue("gradient runs dark to light, got $top → $bottom", top < 30 && bottom > 225)
        assertEquals(0x0000FF, b.rgb(50, 150)) // crop removed the red half
        val jpeg = r.encode(p, 200, format = "jpeg")
        assertEquals("image/jpeg", jpeg.mimeType)
        val back = BitmapFactory.decodeByteArray(jpeg.bytes, 0, jpeg.bytes.size)
        assertTrue(Color.red(back.getPixel(150, 150)) > 240) // transparent area becomes white, not black
    }

    @Test fun snapPullsALayerToTheCanvasCentreAndOtherLayers() {
        val p = DesignProject("p", "P", 1000, 1000, layers = listOf(ShapeLayer("s", "s", 0f, 0f, 200f, 100f), ShapeLayer("o", "o", 700f, 620f, 100f, 100f)))
        val s = app.muse.app.ui.snap(p, p.layers[0], androidx.compose.ui.geometry.Offset(395f, 300f))
        assertEquals(400f, s.dx) // centre 495 → 500
        assertEquals(listOf(500f), s.xs)
        assertEquals(300f, s.dy); assertTrue(s.ys.isEmpty())
        val o = app.muse.app.ui.snap(p, p.layers[0], androidx.compose.ui.geometry.Offset(10f, 615f))
        assertEquals(620f, o.dy); assertTrue(620f in o.ys) // top edge onto the other layer's top
    }

    @Test fun typographyDrawsBackgroundOutlineAndSurvivesABadFont() {
        assets.add("bad", "Bad.ttf", byteArrayOf(0, 1, 0, 0, 9, 9), "font/ttf", 0, 0, null, 1L)
        fun text(vararg mods: (TextLayer) -> TextLayer) = mods.fold(TextLayer("t", "t", 0f, 0f, 200f, 100f, "HH", fontSize = 60f, color = "#FFFFFFFF", align = "center")) { t, m -> m(t) }
        fun draw(t: TextLayer) = r.bitmap(DesignProject("p", "P", 200, 100, "#FF0000FF", layers = listOf(t)), 200)
        val plain = draw(text())
        val boxed = draw(text({ it.copy(background = "#FFFF0000", backgroundRadius = 8f) }))
        fun count(b: android.graphics.Bitmap, c: Int) = (0 until 200).sumOf { x -> (0 until 100).count { y -> b.getPixel(x, y) == c } }
        assertEquals(0, count(plain, Color.RED))
        assertTrue("a red box behind the letters", count(boxed, Color.RED) > 1500)
        assertEquals(Color.BLUE, boxed.getPixel(2, 2)) // only behind the line, not the whole layer
        val outlined = draw(text({ it.copy(outlineWidth = 6f, outlineColor = "#FF000000") }))
        val black = count(outlined, Color.BLACK)
        assertTrue("outline around the letters ($black px)", black > 50)
        val spaced = draw(text({ it.copy(letterSpacing = 0.5f) }))
        fun inkWidth(b: android.graphics.Bitmap) = (0 until 200).filter { x -> (0 until 100).any { y -> Color.green(b.getPixel(x, y)) > 128 } }.let { it.last() - it.first() }
        assertTrue("letter spacing widens the line", inkWidth(spaced) > inkWidth(plain))
        draw(text({ it.copy(fontAsset = "bad", italic = true, underline = true, caps = true) })) // a broken font falls back, no crash
        draw(text({ it.copy(fontAsset = "missing", font = "cursive") }))
    }

    @Test fun customBrushesStampTaperTextureAndPatternFill() {
        fun paint(vararg strokes: Stroke) = r.bitmap(DrawingProject("d", "D", 200, 100, "#FFFFFFFF", layers = listOf(DrawingLayer("l", "L", strokes = strokes.toList()))), 200)
        fun ink(b: Bitmap, x0: Int = 0, x1: Int = 200) = (x0 until x1).sumOf { x -> (0 until 100).count { y -> Color.red(b.getPixel(x, y)) < 128 } }
        val line = listOf(10f, 50f, 1f, 190f, 50f, 1f)
        val solid = paint(Stroke("a", line, "#FF000000", 16f, spec = BrushSpec(spacing = 0.05f)))
        val dotted = paint(Stroke("a", line, "#FF000000", 16f, spec = BrushSpec(spacing = 2f)))
        assertTrue("a close-spaced round tip makes a line", ink(solid) > 180 * 12)
        assertTrue("wide spacing leaves gaps", ink(dotted) < ink(solid) * 0.7)
        val tapered = paint(Stroke("a", line, "#FF000000", 16f, spec = BrushSpec(spacing = 0.05f, taperStart = 0.5f, taperEnd = 0.5f)))
        assertTrue("taper thins the ends", ink(tapered, 10, 40) < ink(tapered, 85, 115))
        val textured = paint(Stroke("a", line, "#FF000000", 16f, spec = BrushSpec(spacing = 0.05f, texture = "builtin:dots")))
        assertTrue("a texture lets only part of the paint through", ink(textured) < ink(solid) * 0.8 && ink(textured) > 0)
        val star = paint(Stroke("a", listOf(100f, 50f, 1f), "#FF000000", 80f, spec = BrushSpec("builtin:star")))
        assertTrue("a stamp tip is its shape, not a disc", ink(star) in 600..3000)
        val erased = paint(Stroke("a", line, "#FF000000", 16f), Stroke("b", line, "#FF000000", 16f, erase = true, spec = BrushSpec("square", 0.05f)))
        assertEquals(0, ink(erased))
        // a pattern fill: dots of colour inside the area, the rest stays as it was
        val box = Stroke("o", listOf(20f, 10f, 1f, 180f, 10f, 1f, 180f, 90f, 1f, 20f, 90f, 1f, 20f, 10f, 1f), "#FF000000", 4f)
        val flat = paint(box, Stroke("f", listOf(100f, 50f, 1f), "#FF000000", 1f, brush = "fill"))
        val dots = paint(box, Stroke("f", listOf(100f, 50f, 1f), "#FF000000", 1f, brush = "fill", spec = BrushSpec(texture = "builtin:dots", textureScale = 0.5f)))
        assertTrue("pattern fill covers part of the area", ink(dots) in (ink(box.let { paint(it) }) + 200) until ink(flat) - 2000)
        listOf("star", "heart", "sparkle", "leaf", "grain", "noise", "paper", "canvas", "dots", "stripes", "checker", "grid").forEach { assertNotNull(it, builtinMask("builtin:$it")) }
    }

    @Test fun videoFrameShowsTheClipAndOverlaysAtThatTime() {
        fun solid(id: String, c: Int) = assets.add(id, id, java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray(), "image/png", 32, 18, null, 0)
        val red = solid("red", Color.RED); val blue = solid("blue", Color.BLUE)
        val p = VideoProject("v", "V", 100, 200, "#FF000000", clips = listOf(VideoClip("c1", red.id, 0, 1000), VideoClip("c2", blue.id, 0, 1000)),
            layers = listOf(ShapeLayer("o", "o", 0f, 0f, 100f, 20f, fill = "#FFFFFFFF")), timing = mapOf("o" to TimeRange(0, 1000)))
        val a = r.bitmap(p, 200, timeMs = 500)
        assertEquals(0xFFFFFF, a.rgb(50, 10))   // overlay visible
        assertEquals(0xFF0000, a.rgb(50, 100))  // first clip, letterboxed to fit 100 wide
        assertEquals(0x000000, a.rgb(50, 190))  // background below the 16:9 picture
        val b = r.bitmap(p, 200, timeMs = 1500)
        assertEquals(0x000000, b.rgb(50, 10))   // overlay gone
        assertEquals(0x0000FF, b.rgb(50, 100))  // second clip
        assertEquals(0x0000FF, r.bitmap(p, 200, timeMs = 5000).rgb(50, 100)) // past the end holds the last frame
    }

    @Test fun drawingCacheMatchesAFullRenderAndOnlyDrawsNewStrokes() {
        var n = 0
        fun stroke(x: Float, color: String, erase: Boolean = false) = Stroke("s${n++}", listOf(x, 10f, 1f, x, 90f, 0.5f), color, 12f, 0.8f, erase)
        var p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(
            DrawingLayer("a", "a", strokes = listOf(stroke(20f, "#FF0000FF"))),
            DrawingLayer("b", "b", opacity = 0.6f, strokes = listOf(stroke(50f, "#FFFF0000"))),
            DrawingLayer("c", "c", strokes = listOf(stroke(80f, "#FF00FF00"))),
        ))
        val cache = DrawingCache(r, 100)
        fun check(label: String, got: android.graphics.Bitmap = cache.render(p, "b")) {
            val want = r.bitmap(p, 100)
            for (x in 0 until 100) for (y in 0 until 100) {
                val (g, w) = got.getPixel(x, y) to want.getPixel(x, y)
                val d = listOf(Color.alpha(g) - Color.alpha(w), Color.red(g) - Color.red(w), Color.green(g) - Color.green(w), Color.blue(g) - Color.blue(w)).maxOf { kotlin.math.abs(it) }
                assertTrue("$label: pixel $x,$y differs by $d", d <= 1) // allow 1/255 rounding between saveLayer and bitmap alpha
            }
        }
        fun withB(f: (DrawingLayer) -> DrawingLayer) { p = p.copy(layers = p.layers.map { if (it.id == "b") f(it) else it }) }
        check("first render")
        val before = cache.strokesDrawn
        // a frame on screen never changes under it, even when the next stroke is only appended
        val shownFrame = cache.frame(p, "b"); val pixel = shownFrame.bitmap.getPixel(55, 50)
        val shownLive = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        withB { it.copy(strokes = it.strokes + stroke(55f, "#FF000000")) }; check("append")
        shownFrame.drawLive(android.graphics.Canvas(shownLive), 100, 100, emptyList())
        assertEquals(pixel, shownLive.getPixel(55, 50)); assertEquals(pixel, shownFrame.bitmap.getPixel(55, 50))
        withB { it.copy(strokes = it.strokes + stroke(50f, "#FF000000", erase = true)) }; check("append eraser")
        assertEquals(before + 2, cache.strokesDrawn)
        withB { it.copy(strokes = it.strokes.dropLast(1)) }; check("undo")
        withB { it.copy(visible = false) }; check("hide")
        p = p.copy(layers = p.layers.map { if (it.id == "c") it.copy(strokes = emptyList()) else it }); check("other layer changed")

        // a stroke in progress, here an erase, is shown exactly as it will look once committed
        withB { it.copy(visible = true) }; cache.render(p, "b")
        val live = stroke(50f, "#FF000000", erase = true)
        val shown = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888)
        cache.drawLive(android.graphics.Canvas(shown), 100, 100, listOf(live))
        withB { it.copy(strokes = it.strokes + live) }; check("live erase", shown)
    }

    @Test fun pinchScalesAroundTheCentreAndTurns() {
        val t = TextLayer("t", "t", 100f, 100f, 200f, 100f, "Hi", fontSize = 50f, rotation = 350f)
        val p = app.muse.app.ui.pinched(t, 2f, 20f) as TextLayer
        assertEquals(200f, p.x + p.width / 2); assertEquals(150f, p.y + p.height / 2) // same centre
        assertEquals(400f, p.width); assertEquals(100f, p.fontSize)
        assertEquals(10f, p.rotation) // 370 wraps to 10
    }

    @Test fun keyframedOverlayFadesAndMoves() {
        val box = ShapeLayer("s", "s", 0f, 0f, 20f, 20f, fill = "#FFFFFFFF")
        val p = VideoProject("v", "V", 100, 100, "#FF000000", layers = listOf(box), timing = mapOf("s" to TimeRange(1000, 3000)),
            keyframes = mapOf("s" to listOf(Keyframe(0, opacity = 0f), Keyframe(1000, dx = 60f))))
        assertEquals(0x000000, r.bitmap(p, 100, timeMs = 1000).rgb(10, 10)) // invisible at its first key
        val mid = r.bitmap(p, 100, timeMs = 1500) // half way: half opaque, 30 px along
        assertEquals(128.0, Color.red(mid.getPixel(40, 10)).toDouble(), 3.0)
        assertEquals(0x000000, mid.rgb(5, 10))
        assertEquals(0xFFFFFF, r.bitmap(p, 100, timeMs = 2500).rgb(70, 10)) // held at the last key
    }

    @Test fun blendModesAdjustmentsAndClipFades() {
        val blend = DesignProject("p", "P", 100, 100, "#FFFF0000", listOf(
            ShapeLayer("m", "m", 0f, 0f, 50f, 100f, fill = "#FF00FF00", blend = "multiply"),
            ShapeLayer("s", "s", 50f, 0f, 50f, 100f, fill = "#FF00FF00", blend = "screen"),
        ))
        val b = r.bitmap(blend, 100)
        assertEquals(0x000000, b.rgb(25, 50)) // red × green
        assertEquals(0xFFFF00, b.rgb(75, 50)) // red screen green

        val red = assets.add("r", "r", java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray(), "image/png", 10, 10, null, 0)
        val grey = r.bitmap(DesignProject("g", "G", 10, 10, "#FFFFFFFF", listOf(ImageLayer("i", "i", 0f, 0f, 10f, 10f, red.id, adjust = Adjust(saturation = -1f)))), 10)
        val px = grey.getPixel(5, 5)
        assertEquals(Color.red(px), Color.green(px)); assertEquals(Color.red(px), Color.blue(px)) // red without colour is a grey
        assertEquals(54.0, Color.red(px).toDouble(), 2.0) // 0.2126 × 255

        val v = VideoProject("v", "V", 10, 10, "#FF000000", clips = listOf(VideoClip("a", red.id, 0, 1000), VideoClip("b", red.id, 0, 1000, transition = "fade")))
        assertEquals(0xFF0000, r.bitmap(v, 10, timeMs = 300).rgb(5, 5))
        assertEquals(128.0, Color.red(r.bitmap(v, 10, timeMs = 800).getPixel(5, 5)).toDouble(), 3.0) // half way into the dip
        assertEquals(0x000000, r.bitmap(v, 10, timeMs = 1000).rgb(5, 5)) // the joint is black
    }

    @Test fun fillClipAndBlendOnDrawingLayers() {
        // a black square outline on layer a, filled red inside; b is a clipped green bar; c multiplies grey over everything
        val ring = listOf(20f, 20f, 80f, 20f, 80f, 80f, 20f, 80f, 20f, 20f, 80f, 20f).chunked(2).flatMap { it + 1f } // a closed square
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(
            DrawingLayer("a", "a", strokes = listOf(Stroke("r", ring, "#FF000000", 4f), Stroke("f", listOf(50f, 50f, 1f), "#FFFF0000", 1f, brush = "fill"))),
            DrawingLayer("b", "b", clip = true, strokes = listOf(Stroke("g", listOf(0f, 50f, 1f, 100f, 50f, 1f), "#FF00FF00", 10f))),
        ))
        val b = r.bitmap(p, 100)
        assertEquals(0xFF0000, b.rgb(50, 35))   // filled inside the ring
        assertEquals(0xFFFFFF, b.rgb(5, 5))     // fill stopped at the ring
        assertEquals(0x00FF00, b.rgb(50, 50))   // clipped bar shows over the fill...
        assertEquals(0xFFFFFF, b.rgb(5, 50))    // ...but not outside the ring
        val m = r.bitmap(p.copy(layers = p.layers + DrawingLayer("c", "c", blend = "multiply",
            strokes = listOf(Stroke("x", listOf(0f, 90f, 1f, 100f, 90f, 1f), "#FF808080", 10f), Stroke("y", listOf(50f, 30f, 1f, 50f, 40f, 1f), "#FF808080", 6f)))), 100)
        assertEquals(128.0, Color.red(m.getPixel(5, 90)).toDouble(), 3.0)   // grey × white
        assertEquals(128.0, Color.red(m.getPixel(50, 35)).toDouble(), 3.0)  // grey × red keeps red's hue
        assertEquals(0, Color.green(m.getPixel(50, 35)))
        // the cache draws the same picture when a clipped layer is the one being painted
        val cached = DrawingCache(r, 100).render(p, "b")
        assertEquals(b.getPixel(5, 50), cached.getPixel(5, 50)); assertEquals(b.getPixel(50, 50), cached.getPixel(50, 50))
    }

    @Test fun cacheMatchesAFullRenderWithClipsAndBlendsForEveryActiveLayer() {
        fun line(id: String, y: Float, c: String) = Stroke(id, listOf(0f, y, 1f, 100f, y, 1f), c, 30f)
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(
            DrawingLayer("a", "a", strokes = listOf(line("1", 30f, "#FF0000FF"))),
            DrawingLayer("b", "b", clip = true, opacity = 0.5f, strokes = listOf(Stroke("2", listOf(50f, 0f, 1f, 50f, 100f, 1f), "#FFFF0000", 30f))),
            DrawingLayer("c", "c", blend = "multiply", strokes = listOf(line("3", 40f, "#FF808080"))),
            DrawingLayer("d", "d", clip = true, strokes = listOf(Stroke("4", listOf(10f, 0f, 1f, 10f, 100f, 1f), "#FF00FF00", 10f))),
            DrawingLayer("e", "e", strokes = listOf(line("5", 80f, "#FF000000")), adjust = Adjust(hue = 180f), blur = 2f),
        ))
        val want = r.bitmap(p, 100)
        p.layers.forEach { l ->
            val got = DrawingCache(r, 100).render(p, l.id)
            for (x in 0 until 100 step 5) for (y in 0 until 100 step 5) {
                val (g, w) = got.getPixel(x, y) to want.getPixel(x, y)
                for (sh in listOf(0, 8, 16)) assertEquals("active ${l.id} at $x,$y", (w ushr sh and 0xFF).toDouble(), (g ushr sh and 0xFF).toDouble(), 3.0)
            }
        }
        // a live stroke and its mirror both show on the clipped layer, inside the base only
        val cache = DrawingCache(r, 100).also { it.render(p, "b") }
        val shown = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val live = Stroke("live", listOf(5f, 18f, 1f, 20f, 18f, 1f), "#FF00FFFF", 6f)
        cache.drawLive(android.graphics.Canvas(shown), 100, 100, listOf(live, live.copy(points = mirrored(live.points, 50f))))
        assertTrue(Color.green(shown.getPixel(12, 18)) > 100 && Color.green(shown.getPixel(88, 18)) > 100)
        assertEquals(0xFFFFFF, shown.rgb(12, 60)) // outside the base: clipped away
    }

    @Test fun aClippedMultiplyShadowDarkensTheBaseAndTheCacheAgrees() {
        // skin base with a grey multiply shadow clipped to it: the shadow must darken the skin, not paint grey over it
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(
            DrawingLayer("skin", "skin", strokes = listOf(Stroke("s", listOf(50f, 0f, 1f, 50f, 100f, 1f), "#FFFFC080", 40f))),
            DrawingLayer("shadow", "shadow", clip = true, blend = "multiply", strokes = listOf(Stroke("h", listOf(0f, 50f, 1f, 100f, 50f, 1f), "#FF808080", 20f))),
            DrawingLayer("line", "line", clip = true, strokes = listOf(Stroke("l", listOf(0f, 80f, 1f, 100f, 80f, 1f), "#FF0000FF", 6f))),
        ))
        val b = r.bitmap(p, 100)
        assertEquals(128.0, Color.red(b.getPixel(50, 50)).toDouble(), 3.0)       // 255 × 0.5
        assertEquals(96.0, Color.green(b.getPixel(50, 50)).toDouble(), 3.0)      // 192 × 0.5: skin's hue stays
        assertEquals(0xFFFFFF, b.rgb(5, 50))                                      // nothing outside the skin
        assertEquals(0x0000FF, b.rgb(50, 80)); assertEquals(0xFFFFFF, b.rgb(5, 80)) // a normal clipped layer still clips
        for (id in listOf("skin", "shadow", "line")) {
            val got = DrawingCache(r, 100).render(p, id)
            for ((x, y) in listOf(50 to 50, 5 to 50, 50 to 80, 5 to 80, 50 to 20)) for (sh in listOf(0, 8, 16))
                assertEquals("active $id at $x,$y", (b.getPixel(x, y) ushr sh and 0xFF).toDouble(), (got.getPixel(x, y) ushr sh and 0xFF).toDouble(), 3.0)
        }
    }

    @Test fun gradientsFiltersAndTurnedImages() {
        val g = r.bitmap(DrawingProject("d", "D", 100, 10, "#FFFFFFFF", listOf(DrawingLayer("a", "a", strokes = listOf(
            Stroke("g", listOf(0f, 5f, 1f, 100f, 5f, 1f), "#FF000000", 1f, brush = "gradient"))))), 100)
        assertTrue(Color.red(g.getPixel(2, 5)) < 20 && Color.red(g.getPixel(97, 5)) > 235 && Color.red(g.getPixel(50, 5)) in 100..160)

        val red = DrawingLayer("a", "a", strokes = listOf(Stroke("s", listOf(0f, 50f, 1f, 100f, 50f, 1f), "#FFFF0000", 20f)))
        val turned = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(red.copy(adjust = Adjust(hue = 120f)))), 100)
        assertTrue(Color.green(turned.getPixel(50, 50)) > Color.red(turned.getPixel(50, 50))) // red turned towards green
        val soft = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(red.copy(blur = 8f))), 100)
        assertTrue(Color.green(soft.getPixel(50, 63)) < 255 && Color.green(soft.getPixel(50, 63)) > 0) // spreads past the edge

        val src = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply { setPixel(0, 0, Color.RED); setPixel(1, 0, Color.BLUE) }
        val bytes = java.io.ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val a = assets.add("lr", "lr", bytes, "image/png", 2, 1, null, 0)
        val flipped = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("i", "i", image = PlacedImage(a.id, 0f, 0f, 100f, 100f, flip = true)))), 100)
        assertEquals(0x0000FF, flipped.rgb(10, 50)); assertEquals(0xFF0000, flipped.rgb(90, 50))
    }

    @Test fun previewCompositionGivesEveryClipItsSourceLength() {
        // the preview player rejects items without a duration ("Playback failed: null"); export never needed it
        val v = assets.add("v", "v", byteArrayOf(0), "video/mp4", 16, 16, null, 0, durationMs = 8000)
        val m = assets.add("m", "m", byteArrayOf(0), "audio/mp4", 0, 0, null, 0, durationMs = 60000)
        val p = VideoProject("p", "P", 1080, 1920, clips = listOf(VideoClip("c", v.id, 1000, 3000)), audio = listOf(AudioClip("a", m.id, 0, 0, 2000)))
        val items = composition(p, assets, r).sequences.flatMap { it.editedMediaItems }
        assertEquals(listOf(8_000_000L, 60_000_000L), items.map { it.durationUs })
        // camera keys reach the export: a move, plus a light effect once a key dims or flashes
        fun fx(c: VideoClip) = composition(p.copy(clips = listOf(c)), assets, r).sequences[0].editedMediaItems[0].effects.videoEffects.size
        val plain = fx(p.clips[0])
        assertEquals(plain + 1, fx(p.clips[0].copy(keys = listOf(Keyframe(0, scale = 1.2f)))))
        assertEquals(plain + 2, fx(p.clips[0].copy(keys = listOf(Keyframe(0, flash = 1f), Keyframe(300)))))
    }

    @Test fun everyBundledFontLoadsFromTheAppsFiles() {
        fun width(font: String) = android.graphics.Paint().apply { typeface = r.typeface(null, font); textSize = 40f }.measureText("Muse comics 123")
        val plain = width("sans")
        BUNDLED_FONTS.forEach { assertTrue("$it should not fall back to the system font", width(it) != plain) }
        assertEquals("Black Han Sans", fontName("black-han-sans"))
    }

    @Test fun balloonsDrawFillOutlineTailAndEveryShape() {
        fun paint(b: Balloon) = r.bitmap(DrawingProject("d", "D", 200, 200, "#FF0000FF", listOf(DrawingLayer("l", "l", balloons = listOf(b)))), 200)
        val speech = Balloon("b", "Hi", 100f, 60f, 120f, fill = "#FFFFFFFF", tailX = 40f, tailY = 180f)
        val img = paint(speech)
        assertEquals(0xFFFFFF, img.rgb(100, 40)) // the white balloon (above the words)
        assertEquals(0x0000FF, img.rgb(180, 180)) // background stays
        assertTrue(img.rgb(52, 158) != 0x0000FF) // the tail reaches toward the speaker
        assertEquals(0x0000FF, paint(speech.copy(tailX = null, tailY = null)).rgb(52, 158))
        BALLOON_SHAPES.forEach { sh -> assertTrue(sh, paint(speech.copy(shape = sh)).let { b -> (0 until 200).any { x -> b.rgb(x, 60) != 0x0000FF } }) }
    }

    @Test fun eachBrushHasItsOwnLook() {
        fun paint(brush: String) = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l",
            strokes = listOf(Stroke("s", listOf(10f, 50f, 1f, 50f, 50f, 1f, 90f, 50f, 1f), "#FF000000", 20f, brush = brush))))), 100)
        val round = paint("round"); val pencil = paint("pencil"); val marker = paint("marker"); val air = paint("airbrush")
        assertEquals(0x000000, round.rgb(50, 50))
        assertEquals(0xFFFFFF, round.rgb(99, 59))             // outside the round cap
        assertEquals(77.0, Color.red(marker.getPixel(50, 50)).toDouble(), 4.0) // translucent ink
        assertTrue(Color.red(marker.getPixel(99, 59)) < 255)   // square cap reaches the corner
        assertTrue(Color.red(air.getPixel(50, 50)) > 0)        // soft, never fully dark
        assertTrue(Color.red(air.getPixel(50, 64)) < 255)      // and spreads past the brush edge
        assertTrue(!pencil.sameAs(round) && Color.red(pencil.getPixel(50, 50)) > 0)
    }

    private fun solid(id: String, c: Int, w: Int = 32, h: Int = 18) = assets.add(id, id, java.io.ByteArrayOutputStream().also {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray(), "image/png", w, h, null, 0)

    @Test fun clipTransformCropFillAndPictureInPicture() {
        val red = solid("red", Color.RED); val blue = solid("blue", Color.BLUE)
        // half size, moved right by a quarter: the 100x56 fitted picture becomes 50x28 centred at (75, 50)
        val moved = VideoClip("c", red.id, 0, 2000, scale = 0.5f, x = 25f)
        val pip = VideoLayer("p", "cam", 60f, 0f, 30f, 30f, blue.id, 0, 1000)
        val p = VideoProject("v", "V", 100, 100, "#FF000000", clips = listOf(moved), layers = listOf(pip), timing = mapOf("p" to TimeRange(0, 1000)))
        val a = r.bitmap(p, 100, timeMs = 500)
        assertEquals(0x000000, a.rgb(40, 50)); assertEquals(0xFF0000, a.rgb(80, 50)); assertEquals(0x000000, a.rgb(80, 30))
        assertEquals(0x0000FF, a.rgb(75, 15)) // the picture-in-picture box, on top
        assertEquals(0x000000, r.bitmap(p, 100, timeMs = 1500).rgb(75, 15)) // after its window
        // turned a quarter: now taller than wide
        val turned = r.bitmap(p.copy(clips = listOf(VideoClip("c", red.id, 0, 2000, rotation = 90f)), layers = emptyList()), 100)
        assertEquals(0xFF0000, turned.rgb(50, 10)); assertEquals(0x000000, turned.rgb(10, 50))
        // fill covers the frame; a crop keeps only part of the picture
        assertEquals(0xFF0000, r.bitmap(p.copy(clips = listOf(VideoClip("c", red.id, 0, 2000, fit = "fill")), layers = emptyList()), 100).rgb(50, 5))
        // left half red, right half blue (wide enough that smoothing does not mix them)
        val src = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED); for (x in 20 until 40) for (y in 0 until 20) setPixel(x, y, Color.BLUE) }
        val lr = assets.add("lr2", "lr", java.io.ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), "image/png", 40, 20, null, 0)
        val cropped = r.bitmap(p.copy(clips = listOf(VideoClip("c", lr.id, 0, 2000, fit = "fill", crop = listOf(0.5f, 0f, 0f, 0f))), layers = emptyList()), 100)
        assertEquals(0x0000FF, cropped.rgb(10, 50)); assertEquals(0x0000FF, cropped.rgb(90, 50))
    }

    @Test fun alphaLockPaintsOnlyOverPaintAndFoldersHideAndFade() {
        val base = Stroke("b", listOf(0f, 50f, 1f, 100f, 50f, 1f), "#FF0000FF", 20f)
        val over = Stroke("o", listOf(50f, 0f, 1f, 50f, 100f, 1f), "#FFFF0000", 20f, alphaLock = true)
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l", strokes = listOf(base, over), alphaLock = true)))
        val b = r.bitmap(p, 100)
        assertEquals(0xFF0000, b.rgb(50, 50)) // red where blue was
        assertEquals(0xFFFFFF, b.rgb(50, 20)) // nothing where the layer was empty
        assertEquals(0x0000FF, b.rgb(20, 50))
        // the cache draws the same as a full render
        assertEquals(0xFF0000, DrawingCache(r, 100).render(p, "l").getPixel(50, 50) and 0xFFFFFF)
        // a hidden folder hides its layers; a faded one fades them
        val f = p.copy(layers = p.layers.map { it.copy(folder = "f") }, folders = listOf(LayerFolder("f", "F", visible = false)))
        assertEquals(0xFFFFFF, r.bitmap(f, 100).rgb(20, 50))
        val faded = r.bitmap(f.copy(folders = listOf(LayerFolder("f", "F", opacity = 0.5f))), 100).rgb(20, 50)
        assertTrue(Color.blue(faded) == 255 && Color.red(faded) in 120..135)
    }

    @Test fun compositionStacksPictureInPictureTracksWithSpeedAndTimedVisibility() {
        val v = assets.add("v", "v", byteArrayOf(0), "video/mp4", 16, 16, null, 0, durationMs = 8000)
        val clip = VideoClip("c", v.id, 0, 4000, speed = 2f, scale = 0.5f, crop = listOf(0.1f, 0f, 0f, 0f))
        val top = VideoLayer("top", "top", 10f, 10f, 200f, 200f, v.id, 0, 1000)
        val under = VideoLayer("under", "under", 300f, 10f, 200f, 200f, v.id, 0, 3000, ramp = SPEED_CURVES["bullet"])
        val p = VideoProject("p", "P", 1080, 1920, clips = listOf(clip), layers = listOf(under, top),
            timing = mapOf("top" to TimeRange(500, 1500), "under" to TimeRange(0, 1800)))
        val c = composition(p, assets, r)
        // topmost first (the compositor draws input 0 on top), then the main track
        assertEquals(3, c.sequences.size)
        assertEquals(3, c.sequences[0].editedMediaItems.size) // gap, the clip, gap up to the end (2000 ms)
        assertEquals(1, c.sequences[1].editedMediaItems.size) // starts at 0 and, slowed down, outlasts the video: no gaps
        val settings = c.videoCompositorSettings
        fun alpha(input: Int, ms: Long) = settings.getOverlaySettings(input, ms * 1000).let { (it as androidx.media3.effect.StaticOverlaySettings).alphaScale }
        assertEquals(0f, alpha(0, 200)); assertEquals(1f, alpha(0, 800)); assertEquals(0f, alpha(0, 1600))
        assertEquals(1f, alpha(1, 100))
        val ramp = speedOf(under)
        assertEquals(3f, ramp.getSpeed(0)); assertEquals(SPEED_STEP_MS * 1000, ramp.getNextSpeedChangeTimeUs(0))
        assertEquals(androidx.media3.common.C.TIME_UNSET, speedOf(clip).getNextSpeedChangeTimeUs(0)); assertEquals(2f, speedOf(clip).getSpeed(123))
        // no picture-in-picture: no compositor settings needed
        assertEquals(1, composition(p.copy(layers = emptyList()), assets, r).sequences.size)
    }

    @Test fun overlapTransitionsBlendWipeAndPush() {
        val red = solid("tr", Color.RED, 100, 100); val blue = solid("tb", Color.BLUE, 100, 100)
        fun p(t: String) = VideoProject("v", "V", 100, 100, "#FF000000", clips = listOf(VideoClip("a", red.id, 0, 2000), VideoClip("b", blue.id, 0, 2000, transition = t, transitionMs = 1000)))
        // the clips overlap from 1000 to 2000
        val mid = r.bitmap(p("dissolve"), 100, timeMs = 1500).getPixel(50, 50)
        assertEquals(128.0, Color.red(mid).toDouble(), 4.0); assertEquals(128.0, Color.blue(mid).toDouble(), 4.0)
        assertEquals(0xFF0000, r.bitmap(p("dissolve"), 100, timeMs = 900).rgb(50, 50))
        assertEquals(0x0000FF, r.bitmap(p("dissolve"), 100, timeMs = 2100).rgb(50, 50))
        // a quarter in (eased to ~16%), the wipe has uncovered the right edge only
        val wipe = r.bitmap(p("wipe_left"), 100, timeMs = 1250)
        assertEquals(0x0000FF, wipe.rgb(95, 50)); assertEquals(0xFF0000, wipe.rgb(50, 50))
        // half way through a push, each clip fills its half
        val push = r.bitmap(p("push_left"), 100, timeMs = 1500)
        assertEquals(0xFF0000, push.rgb(25, 50)); assertEquals(0x0000FF, push.rgb(75, 50))
        assertEquals(3000, p("zoom").durationMs)
    }

    @Test fun effectStacksAndDashedLines() {
        val plain = DesignProject("p", "P", 100, 100, "#FF000000", listOf(ShapeLayer("s", "s", 0f, 0f, 100f, 100f, fill = "#FFFFFFFF")))
        val vig = plain.copy(layers = listOf((plain.layers[0] as ShapeLayer).copy(effects = listOf(Fx("vignette", 1f)))))
        val b = r.bitmap(vig, 100)
        assertTrue(Color.red(b.getPixel(2, 2)) < 120); assertTrue(Color.red(b.getPixel(50, 50)) > 240)
        // a switched-off effect does nothing
        val off = vig.copy(layers = listOf((vig.layers[0] as ShapeLayer).copy(effects = listOf(Fx("vignette", 1f, enabled = false)))))
        assertEquals(0xFFFFFF, r.bitmap(off, 100).rgb(2, 2))
        // blur inside a layer softens its edges: a small square on a big transparent layer box
        val sq = DesignProject("q", "Q", 100, 100, "#FF000000", listOf(ShapeLayer("s", "s", 40f, 40f, 20f, 20f, fill = "#FFFFFFFF", effects = listOf(Fx("blur", 1f)))))
        val soft = Color.red(r.bitmap(sq, 100).getPixel(41, 50))
        assertTrue("$soft", soft in 1..250)

        fun line(dash: String) = DrawingProject("d", "D", 200, 20, "#FFFFFFFF", listOf(DrawingLayer("l", "l", strokes = listOf(Stroke("s", listOf(10f, 10f, 1f, 190f, 10f, 1f), "#FF000000", 6f, dash = dash)))))
        fun gaps(dash: String) = r.bitmap(line(dash), 200).let { bm -> (10 until 190).count { bm.rgb(it, 10) == 0xFFFFFF } }
        assertEquals(0, gaps("solid")); assertTrue(gaps("dashed") > 30); assertTrue(gaps("dotted") > 30)
    }

    @Test fun overlapTransitionsExportOnTwoTracks() {
        val v = assets.add("v2", "v", byteArrayOf(0), "video/mp4", 16, 16, null, 0, durationMs = 8000)
        val p = VideoProject("p", "P", 1080, 1920, clips = listOf(VideoClip("a", v.id, 0, 2000), VideoClip("b", v.id, 0, 2000, transition = "slide_left", transitionMs = 1000), VideoClip("c", v.id, 0, 2000)))
        val c = composition(p, assets, r)
        assertEquals(2, c.sequences.size) // even clips on top, odd ones underneath
        assertEquals(3, c.sequences[0].editedMediaItems.size) // a, the gap while b plays alone, c
        assertEquals(3, c.sequences[1].editedMediaItems.size) // a gap, b, a gap to the end
        fun alpha(input: Int, ms: Long) = (c.videoCompositorSettings.getOverlaySettings(input, ms * 1000) as androidx.media3.effect.StaticOverlaySettings).alphaScale
        assertEquals(0f, alpha(1, 500)); assertEquals(1f, alpha(1, 1500)); assertEquals(1f, alpha(0, 1500)); assertEquals(0f, alpha(0, 2500))
        // plain cuts stay on one track
        assertEquals(1, composition(p.copy(clips = p.clips.map { it.copy(transition = "cut") }), assets, r).sequences.size)
    }

    @Test fun referenceFillColoursUnderLineartAndLassoFillsAShape() {
        // a ring of ink on "Lines", colour on an empty layer under it reading the lines
        val ring = Stroke("r", (0..64).flatMap { k -> val a = k / 64.0 * Math.PI * 2; listOf(50f + 30f * kotlin.math.cos(a).toFloat(), 50f + 30f * kotlin.math.sin(a).toFloat(), 1f) }, "#FF000000", 4f)
        val fill = Stroke("f", listOf(50f, 50f, 1f), "#FFFF0000", 1f, brush = "fill", fill = FillOpts("lines"))
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("c", "Colour", strokes = listOf(fill)), DrawingLayer("lines", "Lines", strokes = listOf(ring))))
        val b = r.bitmap(p, 100)
        assertEquals(0xFF0000, b.rgb(50, 50)); assertEquals(0xFFFFFF, b.rgb(5, 5)) // inside coloured, outside untouched
        // without the reference, the empty layer's fill floods everything
        assertEquals(0xFF0000, r.bitmap(p.copy(layers = listOf(DrawingLayer("c", "Colour", strokes = listOf(fill.copy(fill = null))), p.layers[1])), 100).rgb(5, 5))
        // "all" reads every layer, the same here; the drawing cache agrees
        val all = p.copy(layers = listOf(p.layers[0].copy(strokes = listOf(fill.copy(fill = FillOpts("all")))), p.layers[1]))
        assertEquals(0xFF0000, r.bitmap(all, 100).rgb(50, 50)); assertEquals(0xFFFFFF, r.bitmap(all, 100).rgb(5, 5))
        assertEquals(0xFF0000, DrawingCache(r, 100).render(p, "c").getPixel(50, 50) and 0xFFFFFF)
        val lasso = DrawingProject("l", "L", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("v", "V", vector = true,
            strokes = listOf(Stroke("t", listOf(10f, 10f, 1f, 90f, 10f, 1f, 10f, 90f, 1f), "#FF00FF00", 1f, brush = "lasso")))))
        val lb = r.bitmap(lasso, 100)
        assertEquals(0x00FF00, lb.rgb(20, 20)); assertEquals(0xFFFFFF, lb.rgb(80, 80))
    }

    @Test fun masksMattesAndKeys() {
        val box = ShapeLayer("s", "s", 0f, 0f, 100f, 100f, fill = "#FF0000FF", mask = Mask("rect", 0.25f, 0.25f, 0.5f, 0.5f))
        val p = DesignProject("p", "P", 100, 100, "#FFFFFFFF", listOf(box))
        val b = r.bitmap(p, 100)
        assertEquals(0x0000FF, b.rgb(50, 50)); assertEquals(0xFFFFFF, b.rgb(10, 10))
        val inv = r.bitmap(p.copy(layers = listOf(box.copy(mask = box.mask!!.copy(invert = true)))), 100)
        assertEquals(0xFFFFFF, inv.rgb(50, 50)); assertEquals(0x0000FF, inv.rgb(10, 10))
        // a track matte: the blue square shows only through the small black-on-transparent square, which itself is hidden
        val hole = ShapeLayer("h", "hole", 60f, 60f, 20f, 20f, fill = "#FF000000")
        val matted = p.copy(layers = listOf(box.copy(mask = Mask("alpha", source = "h")), hole))
        val mb = r.bitmap(matted, 100)
        assertEquals(0x0000FF, mb.rgb(70, 70)); assertEquals(0xFFFFFF, mb.rgb(30, 30))
        // luma: a black matte lets nothing through
        assertEquals(0xFFFFFF, r.bitmap(p.copy(layers = listOf(box.copy(mask = Mask("luma", source = "h")), hole)), 100).rgb(70, 70))
        // a green-screen image keyed out shows the background; the red part stays
        val src = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN); for (x in 20 until 40) for (y in 0 until 20) setPixel(x, y, Color.RED) }
        val gs = assets.add("gs", "gs", java.io.ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), "image/png", 40, 20, null, 0)
        val keyed = r.bitmap(DesignProject("k", "K", 100, 50, "#FF000000", listOf(ImageLayer("i", "i", 0f, 0f, 100f, 50f, gs.id, key = Key()))), 100)
        assertEquals(0x000000, keyed.rgb(20, 25)); assertEquals(0xFF0000, keyed.rgb(80, 25))
        // a main-track clip with an ellipse mask: the frame's corner is cut
        val red = solid("mk", Color.RED, 100, 100)
        val v = VideoProject("v", "V", 100, 100, "#FF000000", clips = listOf(VideoClip("c", red.id, 0, 1000, mask = Mask("ellipse", 0f, 0f, 1f, 1f))))
        val vb = r.bitmap(v, 100, timeMs = 100)
        assertEquals(0x000000, vb.rgb(3, 3)); assertEquals(0xFF0000, vb.rgb(50, 50))
    }

    @Test fun shapedAudioGetsItsOwnGainProcessor() {
        val v = assets.add("v3", "v", byteArrayOf(0), "video/mp4", 16, 16, null, 0, durationMs = 4000)
        val song = assets.add("s3", "s", byteArrayOf(0), "audio/mpeg", 0, 0, null, 0, durationMs = 4000)
        val p = VideoProject("p", "P", 1080, 1920, clips = listOf(VideoClip("a", v.id, 0, 4000)),
            audio = listOf(AudioClip("m", song.id, 0, 0, 4000, fadeInMs = 500), AudioClip("n", song.id, 0, 0, 4000)))
        val c = composition(p, assets, r)
        val music = c.sequences.takeLast(2).map { it.editedMediaItems.last().effects.audioProcessors }
        assertEquals(1, music[0].size); assertEquals("GainEnvelope", music[0][0].javaClass.simpleName)
        assertEquals(0, music[1].size) // plain volume 1: nothing to do
    }

    @Test fun shapeLibraryAndAppearance() {
        val star = r.bitmap(DesignProject("s", "S", 100, 100, "#FFFFFFFF", listOf(ShapeLayer("a", "a", 0f, 0f, 100f, 100f, shape = "star", fill = "#FF0000FF"))), 100)
        assertEquals(0x0000FF, star.rgb(50, 55)); assertEquals(0xFFFFFF, star.rgb(8, 92)) // the middle filled, between two points empty
        val arrow = r.bitmap(DesignProject("s", "S", 100, 100, "#FFFFFFFF", listOf(ShapeLayer("a", "a", 0f, 0f, 100f, 100f, shape = "arrow", fill = "#FF0000FF"))), 100)
        assertEquals(0x0000FF, arrow.rgb(95, 50)); assertEquals(0xFFFFFF, arrow.rgb(10, 10)) // the tip reaches the right edge; the shaft is thin
        // an outline around the box, and a hard shadow pushed right
        val box = ShapeLayer("b", "b", 40f, 40f, 20f, 20f, fill = "#FF0000FF", appearance = Appearance(outlineColor = "#FFFF0000", outlineWidth = 6f, shadowColor = "#FF000000", shadowX = 20f))
        val b = r.bitmap(DesignProject("p", "P", 100, 100, "#FFFFFFFF", listOf(box)), 100)
        assertEquals(0x0000FF, b.rgb(50, 50)); assertEquals(0xFF0000, b.rgb(37, 50)); assertEquals(0xFFFFFF, b.rgb(30, 50))
        assertEquals(0x000000, b.rgb(78, 50)) // the shadow shows past the outline's right edge
        // a border inside the box, and rounded corners cut it
        val framed = r.bitmap(DesignProject("p", "P", 100, 100, "#FFFFFFFF", listOf(ShapeLayer("f", "f", 0f, 0f, 100f, 100f, fill = "#FF0000FF",
            appearance = Appearance(borderColor = "#FF00FF00", borderWidth = 10f, cornerRadius = 30f)))), 100)
        assertEquals(0x00FF00, framed.rgb(50, 4)); assertEquals(0x0000FF, framed.rgb(50, 50)); assertEquals(0xFFFFFF, framed.rgb(1, 1))
    }

    @Test fun paintStaysInsideAPixelSelectionAndReferenceFillsSeeEachOther() {
        // the left half selected
        val mask = assets.add("m", "m", java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 25) for (y in 0 until 50) setPixel(x, y, Color.WHITE) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray(), "image/png", 50, 50, "d", 0, hidden = true)
        val line = Stroke("s", listOf(5f, 50f, 1f, 95f, 50f, 1f), "#FFFF0000", 20f, within = mask.id)
        val fill = Stroke("f", listOf(10f, 10f, 1f), "#FF0000FF", 1f, brush = "fill", within = mask.id)
        val clear = Stroke("c", listOf(0f, 0f, 1f), "#FF000000", 1f, brush = "selection", erase = true, within = mask.id)
        fun pic(vararg s: Stroke) = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l", strokes = s.toList()))), 100)
        pic(line).let { assertEquals(0xFF0000, it.rgb(20, 50)); assertEquals(0xFFFFFF, it.rgb(80, 50)) }
        pic(fill).let { assertEquals(0x0000FF, it.rgb(20, 80)); assertEquals(0xFFFFFF, it.rgb(80, 80)) }
        // fill the whole layer, then clear the selection: the right half stays
        pic(Stroke("all", listOf(0f, 0f, 1f), "#FF00FF00", 1f, brush = "selection"), clear).let { assertEquals(0xFFFFFF, it.rgb(20, 20)); assertEquals(0x00FF00, it.rgb(80, 20)) }
        // a fill reading another layer sees that layer's own reference fill: the disk inside the ring
        val ring = Stroke("r", (0..64).flatMap { k -> val a = k / 64.0 * Math.PI * 2; listOf(50f + 30f * kotlin.math.cos(a).toFloat(), 50f + 30f * kotlin.math.sin(a).toFloat(), 1f) }, "#FF000000", 4f)
        val disk = Stroke("a", listOf(50f, 50f, 1f), "#FFFF0000", 1f, brush = "fill", at = 1, fill = FillOpts("lines"))
        val around = Stroke("b", listOf(50f, 50f, 1f), "#FF0000FF", 1f, brush = "fill", at = 2, fill = FillOpts("c1"))
        val p = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("c2", "c2", strokes = listOf(around)), DrawingLayer("c1", "c1", strokes = listOf(disk)), DrawingLayer("lines", "Lines", strokes = listOf(ring))))
        val c2 = r.bitmap(p, 100, onlyLayer = "c2")
        assertEquals(0x0000FF, c2.rgb(50, 50)); assertEquals(0, Color.alpha(c2.getPixel(5, 5))) // the disk only, not the whole layer
    }

    @Test fun clipTrackMatteAndMaskThatFollowsTheClip() {
        val red = solid("tm", Color.RED, 100, 100)
        val hole = ShapeLayer("h", "hole", 60f, 60f, 20f, 20f, fill = "#FF0000FF")
        val v = VideoProject("v", "V", 100, 100, "#FF000000", clips = listOf(VideoClip("c", red.id, 0, 1000, mask = Mask("alpha", source = "h"))), layers = listOf(hole))
        val b = r.bitmap(v, 100, timeMs = 100)
        assertEquals(0xFF0000, b.rgb(70, 70)); assertEquals(0x000000, b.rgb(30, 30)) // shown through the matte only; the matte itself hidden
        // a rect mask on the clip's left half, then the clip halved and moved right (it covers x 50..100): the red follows to x 50..75
        val moved = VideoProject("m", "M", 100, 100, "#FF000000", clips = listOf(VideoClip("c", red.id, 0, 1000, x = 25f, scale = 0.5f, mask = Mask("rect", 0f, 0f, 0.5f, 1f))))
        val mb = r.bitmap(moved, 100, timeMs = 100)
        assertEquals(0xFF0000, mb.rgb(60, 50)); assertEquals(0x000000, mb.rgb(90, 50)); assertEquals(0x000000, mb.rgb(25, 50))
    }

    @Test fun videoClipSoundFadesGetTheGainProcessor() {
        val v = assets.add("v4", "v", byteArrayOf(0), "video/mp4", 16, 16, null, 0, durationMs = 4000)
        val p = VideoProject("p", "P", 1080, 1920, clips = listOf(VideoClip("a", v.id, 0, 4000, fadeOutMs = 800)))
        val fx = composition(p, assets, r).sequences.first().editedMediaItems.first().effects.audioProcessors
        assertTrue(fx.any { it.javaClass.simpleName == "GainEnvelope" })
    }

    @Test fun layerMaskHidesWithoutErasingAndTheCacheAgrees() {
        val ink = Stroke("s", listOf(10f, 50f, 1f, 90f, 50f, 1f), "#FF0000FF", 20f)
        val hide = Stroke("m", listOf(50f, 20f, 1f, 50f, 80f, 1f), "#FF000000", 30f) // hides the middle
        val back = Stroke("e", listOf(50f, 20f, 1f, 50f, 45f, 1f), "#FF000000", 30f, erase = true) // shows part of it again (y < 45)
        fun p(m: LayerMask?) = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l", strokes = listOf(ink), mask = m)))
        val b = r.bitmap(p(LayerMask(listOf(hide))), 100)
        assertEquals(0xFFFFFF, b.rgb(50, 50)); assertEquals(0x0000FF, b.rgb(20, 50))
        assertEquals(0x0000FF, r.bitmap(p(LayerMask(listOf(hide), enabled = false)), 100).rgb(50, 50)) // off: whole again
        r.bitmap(p(LayerMask(listOf(hide), invert = true)), 100).let { assertEquals(0x0000FF, it.rgb(50, 50)); assertEquals(0xFFFFFF, it.rgb(20, 50)) }
        assertEquals(0x0000FF, r.bitmap(p(LayerMask(listOf(hide, back))), 100).rgb(50, 42))
        // the drawing cache shows the same, also after a stroke is added to the masked layer
        val cache = DrawingCache(r, 100)
        assertEquals(0xFFFFFF, cache.render(p(LayerMask(listOf(hide))), "l").getPixel(50, 50) and 0xFFFFFF)
        val more = p(LayerMask(listOf(hide))).let { it.copy(layers = listOf(it.layers[0].copy(strokes = listOf(ink, ink.copy(id = "t", points = listOf(50f, 60f, 1f, 50f, 60f, 1f)))))) }
        assertEquals(0xFFFFFF, cache.render(more, "l").getPixel(50, 60) and 0xFFFFFF)
    }

    @Test fun smudgeMovesPaintAndToneRecolours() {
        val red = Stroke("r", listOf(10f, 50f, 1f, 45f, 50f, 1f), "#FFFF0000", 30f)
        val drag = Stroke("s", listOf(30f, 50f, 1f, 80f, 50f, 1f), "#FF000000", 20f, opacity = 0.9f, brush = "smudge")
        fun p(vararg s: Stroke, tone: Tone? = null) = DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l", strokes = s.toList(), tone = tone)))
        assertEquals(0xFFFFFF, r.bitmap(p(red), 100).rgb(65, 50))
        val smudged = r.bitmap(p(red, drag), 100)
        assertTrue("red dragged into the white: ${Integer.toHexString(smudged.rgb(65, 50))}", (smudged.rgb(65, 50) shr 8 and 255) < 230)
        // the gradient map turns black-to-white into black-to-blue; the white paper (background) is not on the layer
        val blue = r.bitmap(p(red, tone = Tone(gradient = listOf("#FF000000", "#FF0000FF"))), 100).rgb(20, 50)
        assertEquals(0, blue shr 16 and 255); assertTrue(Integer.toHexString(blue), (blue and 255) in 60..90) // red's brightness ≈ 30%
        // the cache agrees after a smudge is added
        val cache = DrawingCache(r, 100)
        cache.render(p(red), "l")
        assertEquals(smudged.rgb(65, 50), cache.render(p(red, drag), "l").getPixel(65, 50) and 0xFFFFFF)
    }

    @Test fun drawingLayerEffectsAndOutlineChangeThePaint() {
        // a red-to-blue band on transparency, so every effect has edges and colours to work on
        val band = listOf(Stroke("a", listOf(20f, 50f, 1f, 50f, 50f, 1f), "#FFFF0000", 30f), Stroke("b", listOf(50f, 50f, 1f, 80f, 50f, 1f), "#FF0000FF", 30f))
        fun draw(l: DrawingLayer) = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(l)), 100)
        val plain = draw(DrawingLayer("l", "l", strokes = band))
        fun differs(b: android.graphics.Bitmap) = (0 until 100 step 2).any { x -> (0 until 100 step 2).any { y -> b.getPixel(x, y) != plain.getPixel(x, y) } }
        LAYER_FX.filter { it != "glitch" && it != "vignette" }.forEach { t -> assertTrue(t, differs(draw(DrawingLayer("l", "l", strokes = band, effects = listOf(Fx(t, 0.8f)))))) }
        // invert turns the red half cyan; a black outline shows just outside the band
        assertEquals(0x00FFFF, draw(DrawingLayer("l", "l", strokes = band, effects = listOf(Fx("invert", 1f)))).rgb(30, 50))
        val outlined = draw(DrawingLayer("l", "l", strokes = band, appearance = Appearance(outlineColor = "#FF000000", outlineWidth = 6f)))
        assertEquals(0x000000, outlined.rgb(50, 32))       // 3 px above the band's top edge (y 35)
        assertEquals(0xFFFFFF, outlined.rgb(50, 10))       // far away: untouched
    }

    @Test fun panelsCutArtAndDrawBordersAndScreentoneMakesDots() {
        // a red fill clipped into the left panel of two; borders drawn black on the panel layer
        val panels = DrawingLayer("p", "Panels", panels = listOf(Panel("a", listOf(10f, 10f, 45f, 10f, 45f, 90f, 10f, 90f), 4f), Panel("b", listOf(55f, 10f, 90f, 10f, 90f, 90f, 55f, 90f), 4f)))
        val art = DrawingLayer("l", "Art", strokes = listOf(Stroke("s", listOf(0f, 50f, 1f, 100f, 50f, 1f), "#FFFF0000", 30f)), inPanel = "a")
        val b = r.bitmap(DrawingProject("d", "D", 100, 100, "#FFFFFFFF", listOf(art, panels)), 100)
        assertEquals(0xFF0000, b.rgb(30, 50))   // inside panel a
        assertEquals(0xFFFFFF, b.rgb(70, 50))   // panel b: cut away
        assertEquals(0xFFFFFF, b.rgb(5, 50))    // the margin: cut away
        assertEquals(0x111111, b.rgb(10, 30))   // a border, in the default ink
        // a 50% grey layer as halftone: dots of black on white, covering about half
        val grey = DrawingLayer("g", "g", strokes = listOf(Stroke("s", listOf(0f, 200f, 1f, 400f, 200f, 1f), "#FF808080", 400f)), effects = listOf(Fx("halftone", 1f)))
        val t = r.bitmap(DrawingProject("d", "D", 400, 400, "#FFFFFFFF", listOf(grey)), 400)
        val px = (100 until 300).flatMap { x -> (100 until 300).map { y -> t.rgb(x, y) and 0xFF } }
        assertEquals(0.5f, px.sum() / 255f / px.size, 0.12f)                       // half the ink
        assertTrue(px.count { it < 40 || it > 215 } > px.size * 0.6f)              // mostly solid dots and paper, few greys
    }

    @Test fun colourJitterVariesStampsAndATaperCanFade() {
        val line = (0..40).flatMap { i -> listOf(10f + i * 7.5f, 50f, 1f) }
        fun draw(spec: BrushSpec) = r.bitmap(DrawingProject("d", "D", 320, 100, "#FFFFFFFF", listOf(DrawingLayer("l", "l",
            strokes = listOf(Stroke("s", line, "#FFFF0000", 20f, spec = spec))))), 320)
        // hue jitter: the red line gets stamps of other hues; none without it
        fun hues(b: android.graphics.Bitmap) = (20 until 300 step 3).map { x -> b.getPixel(x, 50) }.filter { Color.red(it) < 250 || Color.green(it) > 5 || Color.blue(it) > 5 }.size
        assertEquals(0, hues(draw(BrushSpec(spacing = 0.3f))))
        assertTrue(hues(draw(BrushSpec(spacing = 0.3f, hueJitter = 1f))) > 10)
        // a fading taper: the line's end is paler than its middle, where a plain taper only thins it
        val faded = draw(BrushSpec(spacing = 0.05f, taperEnd = 0.5f, taperOpacity = true))
        assertTrue(Color.green(faded.getPixel(280, 50)) > Color.green(faded.getPixel(100, 50)) + 40)
        assertEquals(0, Color.green(draw(BrushSpec(spacing = 0.05f, taperEnd = 0.5f)).getPixel(100, 50)))
    }

    @Test fun everyBlendModeMixesWithWhatIsUnder() {
        // a grey (#808080) band blended over a red (#FF4000) backdrop: each mode's textbook result
        fun over(blend: String) = r.bitmap(DrawingProject("d", "D", 20, 20, "#FFFF4000", listOf(DrawingLayer("l", "l", blend = blend,
            strokes = listOf(Stroke("s", listOf(0f, 10f, 1f, 20f, 10f, 1f), "#FF808080", 20f))))), 20).rgb(10, 10)
        fun near(blend: String, want: Int) = listOf(16, 8, 0).forEach { sh ->
            assertEquals("$blend channel $sh", ((want shr sh) and 255).toDouble(), ((over(blend) shr sh) and 255).toDouble(), 4.0)
        }
        near("normal", 0x808080); near("multiply", 0x802000); near("screen", 0xFFA080)
        near("darken", 0x804000); near("lighten", 0xFF8080); near("add", 0xFFC080)
        near("difference", 0x7F4080); near("exclusion", 0x808080) // a+b-2ab is always 0.5 against mid-grey
        BLENDS.forEach { over(it) } // every mode the tools accept, the renderer draws
    }

    @Test fun everyBuiltInBrushAndMaterialDraws() {
        BUILTIN_MATERIALS.forEach { m -> assertNotNull(m.id, r.material(m.id, m.kind == "stamp")) }
        // the photographed surfaces load from the app's files at their own size
        listOf("paper", "canvas", "linen", "rough", "cold-press", "crumpled", "kraft", "burlap", "mottled", "plaster", "stone", "wood", "leather", "marble")
            .forEach { assertEquals(it, 512, r.material("builtin:$it", false)!!.width) }
        // ...and repeat at that size, while the user's own image textures keep the old repeat so saved drawings look the same
        val wide = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        assertEquals(512f, tile("builtin:paper", wide))
        assertEquals(MASK_SIZE, tile("a1b2c3", wide))
        val line = (0..20).flatMap { i -> listOf(20f + i * 18f, 60f + 25f * kotlin.math.sin(i / 3f), 0.8f) }
        BUILTIN_PRESETS.filter { it.brush !in PIXEL_BRUSHES }.forEach { p ->
            val b = r.bitmap(DrawingProject("d", "D", 400, 120, "#FFFFFFFF", layers = listOf(DrawingLayer("l", "L",
                strokes = listOf(Stroke("s", line, "#FF000000", p.size.coerceIn(4f, 40f), p.opacity, brush = p.brush, spec = p.spec))))), 400)
            val inked = (0 until 400 step 2).sumOf { x -> (0 until 120 step 2).count { y -> Color.red(b.getPixel(x, y)) < 245 } }
            assertTrue("${p.id} paints nothing", inked > 20)
        }
    }

    @Test fun captionsCurvedGradientTextLooksAndClipCamera() {
        val red = solid("red", Color.RED, 100, 100)
        val base = VideoProject("v", "V", 100, 100, "#FF000000", clips = listOf(VideoClip("c", red.id, 0, 2000, fit = "fill")))
        // a white caption on a dark box near the bottom, only in its time
        val cap = base.copy(captions = listOf(Caption(0, 1000, "HH")), captionStyle = CaptionStyle(fontSize = 0.12f, box = "#FF000000"))
        fun count(b: Bitmap, f: (Int) -> Boolean) = (0 until b.width).sumOf { x -> (0 until b.height).count { y -> f(b.getPixel(x, y)) } }
        assertTrue(count(r.bitmap(cap, 100, timeMs = 500)) { it == Color.WHITE } > 20)
        assertEquals(0, count(r.bitmap(cap, 100, timeMs = 1500)) { it == Color.WHITE })
        // camera keys: a flash whitens, a zoom out shows the black around the picture
        val flash = base.copy(clips = listOf(base.clips[0].copy(keys = listOf(Keyframe(0, flash = 1f), Keyframe(1000)))))
        assertEquals(0xFFFFFF, r.bitmap(flash, 100, timeMs = 0).rgb(50, 50)); assertEquals(0xFF0000, r.bitmap(flash, 100, timeMs = 1500).rgb(50, 50))
        val zoom = base.copy(clips = listOf(base.clips[0].copy(keys = listOf(Keyframe(0, scale = 0.5f)))))
        assertEquals(0x000000, r.bitmap(zoom, 100).rgb(5, 5)); assertEquals(0xFF0000, r.bitmap(zoom, 100).rgb(50, 50))
        // a mono look on a red image gives grey; half strength keeps some red
        val img = { a: Adjust -> r.bitmap(DesignProject("g", "G", 10, 10, "#FFFFFFFF", listOf(ImageLayer("i", "i", 0f, 0f, 10f, 10f, red.id, adjust = a))), 10).getPixel(5, 5) }
        img(Adjust(look = "mono")).let { assertEquals(Color.red(it).toDouble(), Color.blue(it).toDouble(), 3.0) }
        img(Adjust(look = "mono", lookAmount = 0.5f)).let { assertTrue(Color.red(it) > Color.blue(it) + 40) }
        // curved text spreads up and down more than straight text; a gradient text has two colours
        fun text(t: TextLayer) = r.bitmap(DesignProject("p", "P", 300, 200, "#FF000000", listOf(t)), 300)
        val word = TextLayer("t", "t", 0f, 50f, 300f, 100f, "CURVED WORDS", fontSize = 40f, color = "#FFFFFFFF", align = "center")
        fun inkRows(b: Bitmap) = (0 until 200).filter { y -> (0 until 300).any { x -> Color.green(b.getPixel(x, y)) > 128 } }.let { it.last() - it.first() }
        assertTrue(inkRows(text(word.copy(arc = 180f))) > inkRows(text(word)) + 20)
        val g = text(word.copy(color = "#FFFF0000", gradient = "#FF0000FF"))
        assertTrue(count(g) { Color.red(it) > 180 && Color.blue(it) < 80 } > 10 && count(g) { Color.blue(it) > 180 && Color.red(it) < 80 } > 10)
    }
}
