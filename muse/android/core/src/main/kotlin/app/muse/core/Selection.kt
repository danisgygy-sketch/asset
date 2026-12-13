package app.muse.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A pixel selection to build, in canvas px: a [lasso] polygon (x, y pairs), magic-wand [wand] seeds (x, y pairs: the
 * touching area of similar colour), and a [color] range (every pixel near that colour), each within [tolerance] (0-255).
 * Then [invert], [grow] (px; negative shrinks) and [feather] (px of soft edge).
 */
class SelectionSpec(
    val lasso: List<Float>? = null,
    val wand: List<Float> = emptyList(),
    val color: Int? = null,
    val tolerance: Int = 32,
    val invert: Boolean = false,
    val grow: Float = 0f,
    val feather: Float = 0f,
) {
    val needsPixels get() = wand.isNotEmpty() || color != null
}

val SELECT_MODES = listOf("replace", "add", "subtract", "intersect")

/**
 * The selection [spec] over pixels [px] (w×h ARGB, the layer or canvas it reads; may be null when it reads none) at [s]
 * pixels per canvas px, combined with [base] by [mode]: a mask of w×h values 0..255 (255 = fully selected).
 */
fun selectionMask(spec: SelectionSpec, px: IntArray?, w: Int, h: Int, s: Float, base: IntArray? = null, mode: String = "replace"): IntArray {
    val n = w * h
    val m = IntArray(n)
    spec.lasso?.takeIf { it.size >= 6 }?.let { poly -> fillPolygon(m, w, h, poly.map { it * s }) }
    fun near(c: Int, k: Int) = (0..24 step 8).all { sh -> abs((c ushr sh and 0xFF) - (k ushr sh and 0xFF)) <= spec.tolerance }
    if (px != null) {
        spec.wand.chunked(2).forEach { (x, y) ->
            val (sx, sy) = (x * s).toInt() to (y * s).toInt()
            if (sx !in 0 until w || sy !in 0 until h) return@forEach
            val seed = px[sy * w + sx]
            val seen = BooleanArray(n)
            val stack = IntArray(n); var top = 0
            stack[top++] = sy * w + sx; seen[sy * w + sx] = true
            while (top > 0) {
                val i = stack[--top]
                m[i] = 255
                val (cx, cy) = i % w to i / w
                for (j in intArrayOf(if (cx > 0) i - 1 else -1, if (cx < w - 1) i + 1 else -1, if (cy > 0) i - w else -1, if (cy < h - 1) i + w else -1)) {
                    if (j >= 0 && !seen[j] && near(px[j], seed)) { seen[j] = true; stack[top++] = j }
                }
            }
        }
        spec.color?.let { c -> for (i in 0 until n) if (near(px[i], c)) m[i] = 255 }
    }
    var out = if (base == null || mode == "replace") m else IntArray(n) { i ->
        when (mode) { "add" -> maxOf(base[i], m[i]); "subtract" -> (base[i] - m[i]).coerceAtLeast(0); else -> minOf(base[i], m[i]) }
    }
    if (spec.invert) out = IntArray(n) { 255 - out[it] }
    val g = spec.grow * s
    if (g != 0f) {
        val inside = BooleanArray(n) { out[it] >= 128 }
        // grow: unselected pixels within g of the selection join it; shrink: selected pixels within -g of the outside leave
        val d = distanceToWalls(if (g > 0) BooleanArray(n) { !inside[it] } else inside, w, h)
        out = IntArray(n) { i -> if (g > 0) (if (inside[i] || d[i] <= g) 255 else 0) else (if (inside[i] && d[i] > -g) 255 else 0) }
    }
    val f = (spec.feather * s / 2).roundToInt()
    if (f > 0) {
        val tmp = IntArray(n) { (out[it] shl 24) or 0xFFFFFF }
        blur(tmp, w, h, f)
        out = IntArray(n) { tmp[it] ushr 24 }
    }
    return out
}

/** Sets the cells of [m] inside [poly] (flat x, y pairs in pixels, even-odd) to 255, sampling pixel centres. */
private fun fillPolygon(m: IntArray, w: Int, h: Int, poly: List<Float>) {
    val k = poly.size / 2
    val xs = ArrayList<Float>()
    for (y in 0 until h) {
        val cy = y + 0.5f
        xs.clear()
        for (i in 0 until k) {
            val j = (i + 1) % k
            val (x0, y0, x1, y1) = listOf(poly[i * 2], poly[i * 2 + 1], poly[j * 2], poly[j * 2 + 1])
            if ((y0 > cy) != (y1 > cy)) xs += x0 + (cy - y0) / (y1 - y0) * (x1 - x0)
        }
        xs.sort()
        for (p in 0 until xs.size - 1 step 2) {
            val a = (xs[p] - 0.5f).roundToInt().coerceAtLeast(0); val b = (xs[p + 1] - 0.5f).roundToInt().coerceAtMost(w)
            for (x in a until b) m[y * w + x] = 255
        }
    }
}

/** The bounding box (l, t, r, b, exclusive) of the cells of [mask] (w wide) above [threshold]; null when none. */
fun maskBounds(mask: IntArray, w: Int, threshold: Int = 0): IntArray? {
    var (l, t, r, b) = listOf(Int.MAX_VALUE, Int.MAX_VALUE, -1, -1)
    for (i in mask.indices) if (mask[i] > threshold) { val x = i % w; val y = i / w; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
    return if (r < 0) null else intArrayOf(l, t, r + 1, b + 1)
}
