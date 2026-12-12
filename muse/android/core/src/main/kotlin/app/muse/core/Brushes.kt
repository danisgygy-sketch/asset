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
