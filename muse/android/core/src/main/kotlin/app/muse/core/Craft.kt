package app.muse.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Helpers that let an agent draw like an illustrator: smooth lines, line weight, flats, shading, and seeing its work up close.

/** A Catmull-Rom curve through [pts] (x, y, pressure triples), sampled about every [step] px; [closed] joins the last point to the first. */
fun catmullRom(pts: List<Float>, closed: Boolean = false, step: Float = 2f, maxPoints: Int = 10_000): List<Float> {
    val n = pts.size / 3
    if (n < 3) return pts
    fun p(i: Int) = (if (closed) ((i % n) + n) % n else i.coerceIn(0, n - 1)) * 3
    val segs = if (closed) n else n - 1
    val total = (0 until segs).sumOf { i -> hypot(pts[p(i + 1)] - pts[p(i)], pts[p(i + 1) + 1] - pts[p(i) + 1]).toDouble() }.toFloat()
    @Suppress("NAME_SHADOWING") val step = maxOf(step, total / maxPoints)
    val out = ArrayList<Float>()
    for (i in 0 until segs) {
        val (a, b, c, d) = listOf(p(i - 1), p(i), p(i + 1), p(i + 2))
        val k = maxOf(1, ceil(hypot(pts[c] - pts[b], pts[c + 1] - pts[b + 1]) / step).toInt())
        for (j in (if (i == 0) 0 else 1)..k) {
            val t = j.toFloat() / k; val t2 = t * t; val t3 = t2 * t
            for (o in 0..1) out += 0.5f * (2 * pts[b + o] + (pts[c + o] - pts[a + o]) * t + (2 * pts[a + o] - 5 * pts[b + o] + 4 * pts[c + o] - pts[d + o]) * t2 + (3 * pts[b + o] - pts[a + o] - 3 * pts[c + o] + pts[d + o]) * t3)
            out += pts[b + 2] + (pts[c + 2] - pts[b + 2]) * t
        }
    }
    if (closed) repeat(3) { out.removeAt(out.size - 1) } // the last sample repeats the first
    return out
}

/**
 * Inked line weight on [pts] (x, y, pressure triples): the ends taper over [taper] of the length and tight turns thin
 * out, the way a pen lifts in a curve. Pressures are scaled, so a pressure the caller gave still counts.
 */
fun autoWeight(pts: List<Float>, taper: Float = 0.2f): List<Float> {
    val n = pts.size / 3
    if (n < 3) return pts
    val along = FloatArray(n)
    for (i in 1 until n) along[i] = along[i - 1] + hypot(pts[i * 3] - pts[i * 3 - 3], pts[i * 3 + 1] - pts[i * 3 - 2])
    val len = along[n - 1].takeIf { it > 0f } ?: return pts
    val out = pts.toMutableList()
    for (i in 0 until n) {
        // turn angle over a few px either side, so dense samples still see the curve
        var a = i; while (a > 0 && along[i] - along[a] < 6f) a--
        var b = i; while (b < n - 1 && along[b] - along[i] < 6f) b++
        val turn = if (a == i || b == i) 0.0 else abs(atan2(
            ((pts[i * 3] - pts[a * 3]) * (pts[b * 3 + 1] - pts[i * 3 + 1]) - (pts[i * 3 + 1] - pts[a * 3 + 1]) * (pts[b * 3] - pts[i * 3])).toDouble(),
            ((pts[i * 3] - pts[a * 3]) * (pts[b * 3] - pts[i * 3]) + (pts[i * 3 + 1] - pts[a * 3 + 1]) * (pts[b * 3 + 1] - pts[i * 3 + 1])).toDouble()))
        val curve = 1f - 0.45f * (turn / Math.PI).toFloat().coerceIn(0f, 1f)
        val end = minOf(along[i], len - along[i]) / (taper * len).coerceAtLeast(1e-3f)
        val ends = sqrt(end.coerceIn(0f, 1f))
        out[i * 3 + 2] = (pts[i * 3 + 2] * curve * ends).coerceIn(0.05f, 1f)
    }
    return out
}

/** An area closed by lines: [seed] is its most inward pixel (canvas px), [area] in canvas px², [box] l, t, r, b. */
class Region(val seedX: Float, val seedY: Float, val area: Float, val box: FloatArray)

/**
 * The areas enclosed by line art: [alpha] (w×h, 0..255) is the line layer at [s] pixels per canvas px. Pixels at or over
 * [threshold] are line; openings up to [gap] canvas px are closed. Areas touching the border (the outside) are left out,
 * and areas under [minArea] canvas px² (specks between hatching) too. Biggest first.
 */
fun lineRegions(alpha: IntArray, w: Int, h: Int, s: Float, threshold: Int = 96, gap: Float = 0f, minArea: Float = 16f, max: Int = 300): List<Region> {
    val n = w * h
    val dist = distanceToWalls(BooleanArray(n) { alpha[it] < threshold }, w, h)
    val wall = BooleanArray(n) { alpha[it] >= threshold || dist[it] <= gap * s / 2 }
    val label = IntArray(n) { -1 }
    val stack = IntArray(n)
    val out = ArrayList<Region>()
    for (start in 0 until n) {
        if (wall[start] || label[start] >= 0) continue
        var top = 0; stack[top++] = start; label[start] = start
        var count = 0; var border = false; var best = start
        var (l, t, r, b) = listOf(w, h, -1, -1)
        while (top > 0) {
            val i = stack[--top]; count++
            val x = i % w; val y = i / w
            if (x == 0 || y == 0 || x == w - 1 || y == h - 1) border = true
            if (dist[i] > dist[best]) best = i
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
            if (x > 0 && !wall[i - 1] && label[i - 1] < 0) { label[i - 1] = start; stack[top++] = i - 1 }
            if (x < w - 1 && !wall[i + 1] && label[i + 1] < 0) { label[i + 1] = start; stack[top++] = i + 1 }
            if (y > 0 && !wall[i - w] && label[i - w] < 0) { label[i - w] = start; stack[top++] = i - w }
            if (y < h - 1 && !wall[i + w] && label[i + w] < 0) { label[i + w] = start; stack[top++] = i + w }
        }
        val area = count / (s * s)
        if (!border && area >= minArea) out += Region((best % w + 0.5f) / s, (best / w + 0.5f) / s, area, floatArrayOf(l / s, t / s, (r + 1) / s, (b + 1) / s))
    }
    return out.sortedByDescending { it.area }.take(max)
}

/** Distinct flat colours for [n] areas: hues spread by the golden angle, soft enough to read lines over. */
fun flatColors(n: Int): List<String> = List(n) { i ->
    val h = (i * 137.508f) % 360f / 60f
    val (sat, v) = (0.35f + (i % 3) * 0.1f) to (0.95f - (i % 2) * 0.1f)
    fun ch(n: Int) = ((v - v * sat * maxOf(0f, minOf((n + h) % 6, 4 - (n + h) % 6, 1f))) * 255).roundToInt()
    "#FF%02X%02X%02X".format(ch(5), ch(3), ch(1))
}

/**
 * Form shading inside a selection [sel] (w×h, 0..255): the band of the shape facing away from the light, [depth] px deep,
 * where light comes from direction ([lx], [ly]) (towards the light, any length). [highlight] gives the lit rim instead.
 * The band follows the outline, so a round shape gets a crescent; [soft] px blurs its inner edge. Stays inside [sel].
 */
fun shadeMask(sel: IntArray, w: Int, h: Int, lx: Float, ly: Float, depth: Float, soft: Float = 0f, highlight: Boolean = false): IntArray {
    val len = hypot(lx, ly).takeIf { it > 1e-6f } ?: fail("The light direction must not be zero.")
    val sign = if (highlight) -1f else 1f
    val (dx, dy) = (sign * lx / len * depth).roundToInt() to (sign * ly / len * depth).roundToInt()
    // a pixel is in shadow when the shape, moved toward the light, no longer covers it
    var m = IntArray(w * h) { i ->
        val x = i % w - dx; val y = i / w - dy
        val moved = if (x in 0 until w && y in 0 until h) sel[y * w + x] else 0
        (sel[i] - moved).coerceAtLeast(0)
    }
    val r = (soft / 2).roundToInt()
    if (r > 0) {
        val tmp = IntArray(m.size) { (m[it] shl 24) or 0xFFFFFF }
        blur(tmp, w, h, r)
        m = IntArray(m.size) { (tmp[it] ushr 24) * sel[it] / 255 }
    }
    return m
}

/** [px] (w×h) cut to the box [l], [t], [rw]×[rh] (pixels, inside the picture). */
fun crop(px: IntArray, w: Int, l: Int, t: Int, rw: Int, rh: Int) = IntArray(rw * rh) { k -> px[(t + k / rw) * w + l + k % rw] }

private val DIGITS = listOf(
    "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
    "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111",
)

/**
 * Draws a coordinate grid onto [px] (w×h): a line every [step] canvas px, labelled with its canvas coordinate, for a view
 * of the canvas from ([ox], [oy]) at [s] pixels per canvas px. Lines are thin and translucent so the art stays readable.
 */
fun drawGrid(px: IntArray, w: Int, h: Int, ox: Float, oy: Float, s: Float, step: Float) {
    fun mix(i: Int, c: Int, a: Int) {
        val o = px[i]
        fun ch(sh: Int) = (((o ushr sh) and 0xFF) * (255 - a) + ((c ushr sh) and 0xFF) * a) / 255
        px[i] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    fun label(v: Int, x0: Int, y0: Int) {
        val k = 2 // 3×5 digits drawn 2× so they survive the viewer scaling the image down
        v.toString().forEachIndexed { d, ch ->
            val g = DIGITS[ch - '0']
            for (gy in 0 until 5 * k) for (gx in -1 until 3 * k + 1) {
                val x = x0 + d * (4 * k) + gx; val y = y0 + gy
                if (x !in 0 until w || y !in 0 until h) continue
                val on = gx in 0 until 3 * k && g[(gy / k) * 3 + gx / k] == '1'
                mix(y * w + x, if (on) 0xFF00FF else 0xFFFFFF, if (on) 255 else 200)
            }
        }
    }
    var gx = ceil(ox / step) * step
    while ((gx - ox) * s < w) { val x = ((gx - ox) * s).toInt(); if (x in 0 until w) { for (y in 0 until h) mix(y * w + x, 0xFF00FF, 110); label(gx.toInt(), x + 2, 2) }; gx += step }
    var gy = ceil(oy / step) * step
    while ((gy - oy) * s < h) { val y = ((gy - oy) * s).toInt(); if (y in 0 until h) { for (x in 0 until w) mix(y * w + x, 0xFF00FF, 110); label(gy.toInt(), 2, y + 2) }; gy += step }
}
