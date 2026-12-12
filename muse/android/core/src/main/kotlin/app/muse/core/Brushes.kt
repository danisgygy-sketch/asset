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
