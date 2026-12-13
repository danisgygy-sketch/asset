package app.muse.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------- shapes

val SHAPES = listOf("rect", "ellipse", "triangle", "diamond", "polygon", "star", "arrow", "cross", "heart", "path")
const val MAX_SIDES = 24
const val MAX_PATH_NODES = 200

/** Numbers per node of a shape [ShapeLayer.path]: x, y, in-handle x, y, out-handle x, y. */
const val SHAPE_NODE = 6

/**
 * The outline of [l] as closed cubic nodes ([SHAPE_NODE] numbers each) in px from the box's top-left; empty for rect and
 * ellipse, which the renderer draws itself. Polygons and stars are stretched to fill the box.
 */
fun ShapeLayer.outline(): List<Float> {
    val (w, h) = width to height
    fun corners(vararg p: Float) = p.toList().chunked(2).flatMap { (x, y) -> List(3) { listOf(x * w, y * h) }.flatten() }
    fun fitted(pts: List<Pair<Double, Double>>): List<Float> {
        val (x0, x1) = pts.minOf { it.first } to pts.maxOf { it.first }
        val (y0, y1) = pts.minOf { it.second } to pts.maxOf { it.second }
        return corners(*pts.flatMap { (x, y) -> listOf(((x - x0) / (x1 - x0)).toFloat(), ((y - y0) / (y1 - y0)).toFloat()) }.toFloatArray())
    }
    val n = sides.coerceIn(3, MAX_SIDES)
    val t = inner.coerceIn(0.1f, 0.9f)
    return when (shape) {
        "triangle" -> corners(0.5f, 0f, 1f, 1f, 0f, 1f)
        "diamond" -> corners(0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0f, 0.5f)
        "polygon" -> fitted((0 until n).map { k -> -PI / 2 + 2 * PI * k / n }.map { a -> cos(a) to sin(a) })
        "star" -> fitted((0 until n * 2).map { k -> val r = if (k % 2 == 0) 1.0 else t.toDouble(); val a = -PI / 2 + PI * k / n; r * cos(a) to r * sin(a) })
        "arrow" -> { val a = (1 - t) / 2; corners(0f, a, 0.6f, a, 0.6f, 0f, 1f, 0.5f, 0.6f, 1f, 0.6f, 1 - a, 0f, 1 - a) }
        "cross" -> { val a = (1 - t) / 2; val b = 1 - a; corners(a, 0f, b, 0f, b, a, 1f, a, 1f, b, b, b, b, 1f, a, 1f, a, b, 0f, b, 0f, a, a, a) }
        "heart" -> listOf(0.5f, 1f, 1.1f, 0.5f, -0.1f, 0.5f, 0.5f, 0.2f, 0.2f, -0.08f, 0.8f, -0.08f).chunked(2).flatMap { (x, y) -> listOf(x * w, y * h) }
        "path" -> path.orEmpty().chunked(2).flatMap { (x, y) -> listOf(x * w, y * h) }
        else -> emptyList()
    }
}

/**
 * A closed path through [pts] (flat x, y, pressure in canvas px, at least 3 points) as a shape: its box, and its nodes as
 * fractions of that box. [smooth] fits curves through a drawn line; otherwise every point is a corner.
 */
fun pathShape(pts: List<Float>, smooth: Boolean): Pair<FloatArray, List<Float>> {
    val nodes = if (smooth) fitNodes(pts, 2f).chunked(NODE).flatMap { it.take(6) }
        else pts.chunked(3).flatMap { (x, y) -> listOf(x, y, x, y, x, y) }
    if (nodes.size / SHAPE_NODE > MAX_PATH_NODES) fail("A path shape can have at most $MAX_PATH_NODES points; draw it simpler.")
    val xs = nodes.filterIndexed { i, _ -> i % 2 == 0 }; val ys = nodes.filterIndexed { i, _ -> i % 2 == 1 }
    val box = floatArrayOf(xs.min(), ys.min(), max(1f, xs.max() - xs.min()), max(1f, ys.max() - ys.min()))
    return box to nodes.mapIndexed { i, v -> if (i % 2 == 0) (v - box[0]) / box[2] else (v - box[1]) / box[3] }
}

// ---------------------------------------------------------------- appearance

/**
 * How a layer is dressed: an [outlineWidth] px outline around what it shows (letters, a cut-out photo's edge), a drop
 * shadow ([shadowBlur] px soft, moved by [shadowX], [shadowY]), an outer glow [glowSize] px wide, and a [borderWidth] px frame
 * around its box with [cornerRadius] px rounded corners (which also round the layer itself).
 */
@Serializable
data class Appearance(
    val outlineColor: String = "#FFFFFFFF", val outlineWidth: Float = 0f,
    val shadowColor: String = "#73000000", val shadowBlur: Float = 0f, val shadowX: Float = 0f, val shadowY: Float = 0f,
    val glowColor: String = "#FFFFD54F", val glowSize: Float = 0f,
    val borderColor: String = "#FF111111", val borderWidth: Float = 0f, val cornerRadius: Float = 0f,
) {
    val shadow get() = (colorToArgb(shadowColor) ushr 24) > 0 && (shadowBlur > 0f || shadowX != 0f || shadowY != 0f)
    /** Whether it needs a pass over pixels (outline, glow, shadow); border and corners are drawn directly. */
    val pixels get() = outlineWidth > 0f || glowSize > 0f || shadow
    /** How far past the layer (px) it can paint. */
    val reach get() = outlineWidth + glowSize * 2 + (if (shadow) shadowBlur * 2 + max(abs(shadowX), abs(shadowY)) else 0f)
    fun scaled(k: Float) = copy(outlineWidth = outlineWidth * k, shadowBlur = shadowBlur * k, shadowX = shadowX * k, shadowY = shadowY * k,
        glowSize = glowSize * k, borderWidth = borderWidth * k, cornerRadius = cornerRadius * k)
}

/**
 * Outline, glow and shadow of what is drawn in [px] (w×h ARGB, straight) inside [area] (l, t, r, b), at [s] pixels per
 * canvas px: the layer on top of its outline, on its glow, on its shadow. Outside [area] nothing changes.
 */
fun applyAppearance(px: IntArray, w: Int, h: Int, a: Appearance, s: Float, area: IntArray = intArrayOf(0, 0, w, h)) {
    if (!a.pixels) return
    val l = area[0].coerceIn(0, w); val t = area[1].coerceIn(0, h); val r = area[2].coerceIn(0, w); val b = area[3].coerceIn(0, h)
    val bw = r - l; val bh = b - t
    if (bw < 1 || bh < 1) return
    val n = bw * bh
    val src = IntArray(n) { k -> px[(t + k / bw) * w + l + k % bw] }
    var top = src
    if (a.outlineWidth > 0f) {
        // d is to the nearest inside pixel's centre: the shape's edge is half a pixel nearer
        val d = distanceToWalls(BooleanArray(n) { (src[it] ushr 24) < 128 }, bw, bh)
        val c = colorToArgb(a.outlineColor)
        val rad = a.outlineWidth * s
        top = IntArray(n) { i -> val cover = (rad + 1f - d[i]).coerceIn(0f, 1f); if (cover <= 0f) src[i] else over(src[i], withAlpha(c, cover)) }
    }
    fun soft(color: String, radius: Float, strength: Float, dx: Int = 0, dy: Int = 0): IntArray {
        val c = colorToArgb(color)
        val m = IntArray(n) { i ->
            val x = i % bw - dx; val y = i / bw - dy
            if (x !in 0 until bw || y !in 0 until bh) 0 else ((top[y * bw + x] ushr 24) shl 24) or 0xFFFFFF
        }
        blur(m, bw, bh, radius.roundToInt())
        return IntArray(n) { i -> withAlpha(c, minOf(1f, (m[i] ushr 24) / 255f * strength)) }
    }
    val glow = if (a.glowSize > 0f) soft(a.glowColor, a.glowSize * s, 2f) else null
    val shadow = if (a.shadow) soft(a.shadowColor, a.shadowBlur * s, 1f, (a.shadowX * s).roundToInt(), (a.shadowY * s).roundToInt()) else null
    for (i in 0 until n) {
        var under = shadow?.get(i) ?: 0
        glow?.let { under = over(it[i], under) }
        px[(t + i / bw) * w + l + i % bw] = over(top[i], under)
    }
}

/** [c] with its alpha multiplied by [f]. */
private fun withAlpha(c: Int, f: Float) = (((c ushr 24) * f).roundToInt().coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

// ---------------------------------------------------------------- canvas presets and layout guides

/**
 * Editing guides of a design or video: the [bleed] (px cut off when printed, all round) and the safe area — [safe] is the
 * left, top, right and bottom margin (px from the canvas edge) that text should stay inside. Shown, never exported.
 */
@Serializable
data class LayoutGuides(val bleed: Float = 0f, val safe: List<Float> = emptyList())

class CanvasPreset(val id: String, val name: String, val group: String, val width: Int, val height: Int, val guides: LayoutGuides? = null)

/** Print sizes at 300 dpi with 3 mm (35 px) bleed all round and a 5 mm safe margin inside the trim. */
private fun print(id: String, name: String, mmW: Int, mmH: Int) = (35f to 35f + 59f).let { (bleed, safe) ->
    CanvasPreset(id, name, "Print", (mmW * 300 / 25.4f).roundToInt() + 70, (mmH * 300 / 25.4f).roundToInt() + 70, LayoutGuides(bleed, List(4) { safe }))
}

val CANVAS_PRESETS = listOf(
    CanvasPreset("instagram_post", "Instagram post", "Social", 1080, 1080),
    CanvasPreset("instagram_portrait", "Instagram portrait", "Social", 1080, 1350),
    // the top and bottom of a story are covered by the app's own bars
    CanvasPreset("story", "Story / Reel", "Social", 1080, 1920, LayoutGuides(safe = listOf(64f, 250f, 64f, 340f))),
    CanvasPreset("tiktok", "TikTok video", "Social", 1080, 1920, LayoutGuides(safe = listOf(64f, 160f, 140f, 440f))),
    CanvasPreset("facebook_post", "Facebook post", "Social", 1200, 630),
    CanvasPreset("facebook_cover", "Facebook cover", "Social", 1640, 624, LayoutGuides(safe = listOf(80f, 40f, 80f, 40f))),
    CanvasPreset("x_header", "X header", "Social", 1500, 500, LayoutGuides(safe = listOf(0f, 60f, 0f, 60f))),
    CanvasPreset("linkedin_banner", "LinkedIn banner", "Social", 1584, 396),
    CanvasPreset("pinterest_pin", "Pinterest pin", "Social", 1000, 1500),
    CanvasPreset("youtube_thumbnail", "YouTube thumbnail", "Thumbnail", 1280, 720, LayoutGuides(safe = listOf(40f, 40f, 200f, 90f))),
    // channel art is cropped to its middle 1546×423 on phones
    CanvasPreset("youtube_banner", "YouTube channel art", "Cover", 2560, 1440, LayoutGuides(safe = listOf(507f, 508f, 507f, 509f))),
    CanvasPreset("podcast_cover", "Podcast / album cover", "Cover", 3000, 3000),
    CanvasPreset("ebook_cover", "E-book cover", "Cover", 1600, 2560),
    CanvasPreset("presentation", "Presentation 16:9", "Cover", 1920, 1080),
    // webtoon platforms show 800 px wide strips; export cuts the episode into 1280 px tall parts
    CanvasPreset("webtoon", "Webtoon episode", "Comic", 800, 6400),
    CanvasPreset("webtoon_long", "Webtoon episode (long)", "Comic", 800, 8000),
    CanvasPreset("webtoon_panel", "Webtoon panel", "Comic", 800, 1280),
    print("a5_flyer", "A5 flyer", 148, 210),
    print("a4_poster", "A4 poster", 210, 297),
    print("a3_poster", "A3 poster", 297, 420),
    print("letter", "US Letter", 216, 279),
    print("business_card", "Business card", 85, 55),
)

fun canvasPreset(id: String) = CANVAS_PRESETS.firstOrNull { it.id == id }

/**
 * The layers of a [w]×[h] canvas fitted into [nw]×[nh]: "scale" shrinks or grows everything together and centres it
 * (Canva's resize); "keep" leaves sizes alone and keeps the content centred.
 */
fun resizeLayers(layers: List<DesignLayer>, w: Int, h: Int, nw: Int, nh: Int, scale: Boolean): List<DesignLayer> {
    val k = if (scale) minOf(nw.toFloat() / w, nh.toFloat() / h) else 1f
    val (ox, oy) = (nw - w * k) / 2 to (nh - h * k) / 2
    return layers.map { it.transformedAbout(ox / k, oy / k, k, 0f, 0f, 0f) }
}
