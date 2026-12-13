package app.muse.core

val BRUSHES = listOf("round", "pencil", "marker", "airbrush")

/** Stroke kinds that are not painted along their points (see [Stroke.brush]). */
val AREA_BRUSHES = setOf("fill", "gradient", "radial")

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

/** Blurs [px] (ARGB, row-major) in place: two box passes each way, close to a gaussian of [radius]. Edges stay soft into transparency. */
fun blur(px: IntArray, w: Int, h: Int, radius: Int) {
    if (radius < 1) return
    // premultiplied channels, so transparent pixels don't darken the edges
    val ch = Array(4) { IntArray(w * h) }
    for (i in px.indices) {
        val a = px[i] ushr 24
        ch[0][i] = a
        for (c in 1..3) ch[c][i] = (px[i] ushr (24 - 8 * c) and 0xFF) * a / 255
    }
    val tmp = IntArray(w * h)
    repeat(2) { ch.forEach { c -> boxPass(c, tmp, w, h, radius, true); boxPass(tmp, c, w, h, radius, false) } }
    for (i in px.indices) {
        val a = ch[0][i]
        px[i] = if (a == 0) 0 else (a shl 24) or (1..3).fold(0) { acc, c -> acc or ((ch[c][i] * 255 / a).coerceAtMost(255) shl (24 - 8 * c)) }
    }
}

private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val (n, lines) = if (horizontal) w to h else h to w
    for (line in 0 until lines) {
        fun at(k: Int) = if (horizontal) line * w + k.coerceIn(0, n - 1) else k.coerceIn(0, n - 1) * w + line
        var sum = 0
        for (k in -r..r) sum += src[at(k)]
        for (k in 0 until n) {
            dst[at(k)] = sum / (2 * r + 1)
            sum += src[at(k + r + 1)] - src[at(k - r)]
        }
    }
}

/** Whether (x, y) is inside the polygon [poly] (flat x, y pairs), by the even-odd rule. */
fun inside(x: Float, y: Float, poly: List<Float>): Boolean {
    var hit = false
    var j = poly.size - 2
    for (i in poly.indices step 2) {
        val (xi, yi, xj, yj) = listOf(poly[i], poly[i + 1], poly[j], poly[j + 1])
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) hit = !hit
        j = i
    }
    return hit
}

/**
 * Cuts [strokes] at the lasso [poly]: each stroke becomes runs of points inside or outside, in order, each paired with
 * whether it is inside. A stroke wholly on one side is kept as it is (same object); fills and gradients go by their first point.
 */
fun lassoSplit(strokes: List<Stroke>, poly: List<Float>, newId: () -> String): List<Pair<Stroke, Boolean>> = strokes.flatMap { s ->
    val pts = s.points.chunked(3)
    if (s.brush in AREA_BRUSHES) return@flatMap listOf(s to inside(pts[0][0], pts[0][1], poly))
    val flags = pts.map { inside(it[0], it[1], poly) }
    if (flags.all { it == flags[0] }) return@flatMap listOf(s to flags[0])
    val runs = mutableListOf<Pair<MutableList<List<Float>>, Boolean>>()
    pts.forEachIndexed { i, p -> if (runs.isEmpty() || runs.last().second != flags[i]) runs += mutableListOf<List<Float>>() to flags[i]; runs.last().first += p }
    runs.map { (r, f) -> s.copy(id = newId(), points = r.flatten()) to f }
}

/** Every stroke as (layer index, stroke index), in the order it was painted; older strokes without a time go by layer order. */
fun DrawingProject.paintOrder(): List<Pair<Int, Int>> =
    layers.flatMapIndexed { li, l -> l.strokes.indices.map { si -> Triple(li, si, l.strokes[si].at) } }.sortedBy { it.third }.map { it.first to it.second }

/** The drawing as it looked after its first [count] strokes; pictures on layers are there from the start. */
fun DrawingProject.upTo(count: Int): DrawingProject {
    val keep = paintOrder().take(count).toSet()
    return copy(layers = layers.mapIndexed { li, l -> l.copy(strokes = l.strokes.filterIndexed { si, _ -> (li to si) in keep }) })
}

/** Length of a drawing's time-lapse: 1/15 s per stroke, 3 to 30 seconds, plus a 2 s hold on the finished picture. */
fun timelapseMs(p: DrawingProject): Long = (p.layers.sumOf { it.strokes.size } * 1000L / 15).coerceIn(3000, 30000) + 2000
