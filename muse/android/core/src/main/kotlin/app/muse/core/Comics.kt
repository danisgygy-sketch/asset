package app.muse.core

/** Panels in [rows] × [cols] cells inside a [margin] px border, [gutter] px apart; each a rectangle as x, y pairs. */
fun panelGrid(w: Int, h: Int, rows: Int, cols: Int, margin: Float, gutter: Float): List<List<Float>> {
    val cw = (w - 2 * margin - (cols - 1) * gutter) / cols
    val ch = (h - 2 * margin - (rows - 1) * gutter) / rows
    if (cw < 8 || ch < 8) fail("Panels would be under 8 px; use fewer rows or columns, or a smaller margin and gutter.")
    return (0 until rows).flatMap { r -> (0 until cols).map { c ->
        val (x, y) = margin + c * (cw + gutter) to margin + r * (ch + gutter)
        listOf(x, y, x + cw, y, x + cw, y + ch, x, y + ch)
    } }
}

/**
 * [poly] cut along the line through (x1,y1)-(x2,y2), with a [gutter] px gap left between the two halves; null when the
 * line misses the panel (or the gap swallows one side).
 */
fun dividePanel(poly: List<Float>, x1: Float, y1: Float, x2: Float, y2: Float, gutter: Float): Pair<List<Float>, List<Float>>? {
    val len = kotlin.math.hypot(x2 - x1, y2 - y1).takeIf { it > 0f } ?: return null
    val (nx, ny) = -(y2 - y1) / len to (x2 - x1) / len
    fun side(sign: Float): List<Float> {
        // Sutherland–Hodgman against the half-plane sign·(distance to the line) ≥ gutter / 2
        fun d(i: Int) = sign * ((poly[i * 2] - x1) * nx + (poly[i * 2 + 1] - y1) * ny) - gutter / 2
        val n = poly.size / 2
        val out = mutableListOf<Float>()
        for (i in 0 until n) {
            val j = (i + 1) % n
            val (di, dj) = d(i) to d(j)
            if (di >= 0) { out += poly[i * 2]; out += poly[i * 2 + 1] }
            if ((di >= 0) != (dj >= 0)) {
                val t = di / (di - dj)
                out += poly[i * 2] + (poly[j * 2] - poly[i * 2]) * t; out += poly[i * 2 + 1] + (poly[j * 2 + 1] - poly[i * 2 + 1]) * t
            }
        }
        return out
    }
    val (a, b) = side(1f) to side(-1f)
    return if (a.size >= 6 && b.size >= 6 && area(a) > 16f && area(b) > 16f) a to b else null
}

fun area(poly: List<Float>): Float {
    var s = 0f
    val n = poly.size / 2
    for (i in 0 until n) { val j = (i + 1) % n; s += poly[i * 2] * poly[j * 2 + 1] - poly[j * 2] * poly[i * 2 + 1] }
    return kotlin.math.abs(s) / 2
}

/** Whether (x, y) is inside [poly] (even-odd). */
fun inside(poly: List<Float>, x: Float, y: Float): Boolean {
    var inside = false
    val n = poly.size / 2
    var j = n - 1
    for (i in 0 until n) {
        val (xi, yi, xj, yj) = listOf(poly[i * 2], poly[i * 2 + 1], poly[j * 2], poly[j * 2 + 1])
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}
