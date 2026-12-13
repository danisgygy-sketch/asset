package app.muse.core

val BRUSHES = listOf("round", "pencil", "marker", "airbrush")

/**
 * Steadies a hand-drawn line: each point's x and y become the average of up to [window] neighbours on each side.
 * [points] holds [stride] values per point (x, y first); the other values and both ends stay as they are.
 */
fun smooth(points: List<Float>, stride: Int, window: Int): List<Float> {
    val n = points.size / stride
    if (window <= 0 || n < 3) return points
    val out = points.toMutableList()
    for (i in 1 until n - 1) {
        val w = minOf(window, i, n - 1 - i)
        for (d in 0..1) out[i * stride + d] = ((i - w)..(i + w)).sumOf { points[it * stride + d].toDouble() }.toFloat() / (2 * w + 1)
    }
    return out
}

/** A ruler the stroke snaps to: a straight edge through (x1,y1)-(x2,y2), or a circle centred on (x1,y1) passing (x2,y2). */
data class Ruler(val circle: Boolean, val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/**
 * Moves every point of [points] ([stride] values per point, x and y first) onto the ruler's guide through the first point:
 * the line parallel to a straight ruler, or the circle concentric with a round one.
 */
fun snap(points: List<Float>, stride: Int, r: Ruler): List<Float> {
    if (points.size < stride) return points
    val (sx, sy) = points[0] to points[1]
    val out = points.toMutableList()
    if (r.circle) {
        val rad = kotlin.math.hypot(sx - r.x1, sy - r.y1)
        for (i in points.indices step stride) {
            val (dx, dy) = points[i] - r.x1 to points[i + 1] - r.y1
            val d = kotlin.math.hypot(dx, dy).takeIf { it > 0f } ?: 1f
            out[i] = r.x1 + dx / d * rad; out[i + 1] = r.y1 + dy / d * rad
        }
    } else {
        val (ux, uy) = (r.x2 - r.x1) to (r.y2 - r.y1)
        val len = kotlin.math.hypot(ux, uy).takeIf { it > 0f } ?: return points
        val (nx, ny) = ux / len to uy / len
        for (i in points.indices step stride) {
            val t = (points[i] - sx) * nx + (points[i + 1] - sy) * ny
            out[i] = sx + t * nx; out[i + 1] = sy + t * ny
        }
    }
    return out
}

/**
 * Bucket fill: paints [fill] over the region of [px] (ARGB, row-major) connected to (x, y) whose colours are within
 * [tolerance] of the seed's on every channel, then grows it by one pixel, under the existing paint, so anti-aliased line edges leave no gap.
 */
fun floodFill(px: IntArray, w: Int, h: Int, x: Int, y: Int, fill: Int, tolerance: Int = 32) {
    if (x !in 0 until w || y !in 0 until h) return
    val seed = px[y * w + x]
    fun near(c: Int) = (0..24 step 8).all { sh -> kotlin.math.abs((c ushr sh and 0xFF) - (seed ushr sh and 0xFF)) <= tolerance }
    val hit = BooleanArray(w * h)
    val stack = ArrayDeque<Int>().apply { add(y * w + x) }
    hit[y * w + x] = true
    while (stack.isNotEmpty()) {
        val i = stack.removeLast()
        val (cx, cy) = i % w to i / w
        for ((nx, ny) in arrayOf(cx - 1 to cy, cx + 1 to cy, cx to cy - 1, cx to cy + 1)) {
            if (nx !in 0 until w || ny !in 0 until h) continue
            val j = ny * w + nx
            if (!hit[j] && near(px[j])) { hit[j] = true; stack.add(j) }
        }
    }
    for (i in hit.indices) {
        val (cx, cy) = i % w to i / w
        if (hit[i]) px[i] = fill
        else if ((cx > 0 && hit[i - 1]) || (cx < w - 1 && hit[i + 1]) || (cy > 0 && hit[i - w]) || (cy < h - 1 && hit[i + w])) px[i] = over(px[i], fill)
    }
}

/** Source-over of two non-premultiplied ARGB colours. */
fun over(top: Int, bottom: Int): Int {
    val ta = (top ushr 24) / 255f
    val ba = (bottom ushr 24) / 255f
    val a = ta + ba * (1 - ta)
    if (a == 0f) return 0
    fun ch(sh: Int) = (((top ushr sh and 0xFF) * ta + (bottom ushr sh and 0xFF) * ba * (1 - ta)) / a).toInt().coerceIn(0, 255)
    return ((a * 255).toInt() shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/** [points] (stride 3) mirrored left-right about the vertical line x = [axis]. */
fun mirrored(points: List<Float>, axis: Float) = points.mapIndexed { i, v -> if (i % 3 == 0) 2 * axis - v else v }
