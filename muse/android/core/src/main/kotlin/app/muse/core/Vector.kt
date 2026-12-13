package app.muse.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

val DASHES = listOf("solid", "dashed", "dotted")
const val NODE = 7

/** Ramer–Douglas–Peucker: the indices of [pts] (x, y, p triples) worth keeping within [tolerance] px. */
private fun simplify(pts: List<Float>, tolerance: Float): List<Int> {
    val n = pts.size / 3
    if (n <= 2) return (0 until n).toList()
    val keep = BooleanArray(n).apply { this[0] = true; this[n - 1] = true }
    val stack = ArrayDeque(listOf(0 to n - 1))
    while (stack.isNotEmpty()) {
        val (a, b) = stack.removeLast()
        val (ax, ay, bx, by) = listOf(pts[a * 3], pts[a * 3 + 1], pts[b * 3], pts[b * 3 + 1])
        val len = hypot(bx - ax, by - ay)
        var far = -1; var dist = tolerance
        for (i in a + 1 until b) {
            val (x, y) = pts[i * 3] to pts[i * 3 + 1]
            val d = if (len < 1e-3f) hypot(x - ax, y - ay) else abs((bx - ax) * (ay - y) - (ax - x) * (by - ay)) / len
            if (d > dist) { dist = d; far = i }
        }
        if (far >= 0) { keep[far] = true; stack += a to far; stack += far to b }
    }
    return keep.indices.filter { keep[it] }
}

/** A hand-drawn line as Bézier nodes: the corners that matter, joined smoothly (Catmull-Rom handles). */
fun fitNodes(pts: List<Float>, tolerance: Float = 1.5f): List<Float> {
    val idx = simplify(pts, tolerance)
    fun p(k: Int) = idx[k.coerceIn(0, idx.size - 1)].let { listOf(pts[it * 3], pts[it * 3 + 1], pts[it * 3 + 2]) }
    return idx.indices.flatMap { k ->
        val (x, y, pr) = p(k)
        val (px, py) = p(k - 1); val (nx, ny) = p(k + 1)
        // a sharp turn stays a corner (handles on the node); elsewhere the line runs smoothly through
        val turn = Math.toDegrees(kotlin.math.atan2((x - px) * (ny - y) - (y - py) * (nx - x), (x - px) * (nx - x) + (y - py) * (ny - y)).toDouble())
        val (tx, ty) = if (k == 0 || k == idx.size - 1 || abs(turn) > 60) 0f to 0f else (nx - px) / 6 to (ny - py) / 6
        listOf(x, y, x - tx, y - ty, x + tx, y + ty, pr)
    }
}

/** Points along the path [nodes], about every [step] px: what the renderer and every other points-based tool see. */
fun sampleNodes(nodes: List<Float>, step: Float = 2f, maxPoints: Int = 4000): List<Float> {
    val n = nodes.size / NODE
    if (n == 0) return emptyList()
    if (n == 1) return listOf(nodes[0], nodes[1], nodes[6])
    fun rough(i: Int) = (i * NODE).let { a -> val b = a + NODE
        hypot(nodes[a + 4] - nodes[a], nodes[a + 5] - nodes[a + 1]) + hypot(nodes[b + 2] - nodes[a + 4], nodes[b + 3] - nodes[a + 5]) + hypot(nodes[b] - nodes[b + 2], nodes[b + 1] - nodes[b + 3]) }
    @Suppress("NAME_SHADOWING") val step = maxOf(step, (0 until n - 1).sumOf { rough(it).toDouble() }.toFloat() / maxPoints)
    val out = ArrayList<Float>()
    for (i in 0 until n - 1) {
        val a = i * NODE; val b = (i + 1) * NODE
        val (x0, y0, x1, y1) = listOf(nodes[a], nodes[a + 1], nodes[a + 4], nodes[a + 5])
        val (x2, y2, x3, y3) = listOf(nodes[b + 2], nodes[b + 3], nodes[b], nodes[b + 1])
        val k = maxOf(1, ceil(rough(i) / step).toInt())
        for (j in (if (i == 0) 0 else 1)..k) {
            val t = j.toFloat() / k; val u = 1 - t
            out += u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3
            out += u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3
            out += nodes[a + 6] + (nodes[b + 6] - nodes[a + 6]) * t
        }
    }
    return out
}

/** The stroke drawn from its own path; strokes without one are left alone. */
fun Stroke.resampled() = nodes?.let { copy(points = sampleNodes(it)) } ?: this

/** A stroke kept as a path: fitted from its points if it has none yet. */
// a looser fit on thicker lines: a hand-drawn wobble smaller than half the width is noise, not shape
fun Stroke.asVector() = if (nodes != null || brush in AREA_BRUSHES) this else copy(nodes = fitNodes(points, maxOf(1.5f, size / 2))).resampled()

/** Node [i] split in two at the middle of the segment after it, keeping the curve's shape (de Casteljau). */
fun insertNode(nodes: List<Float>, i: Int): List<Float> {
    val a = i * NODE; val b = (i + 1) * NODE
    fun mid(p: Float, q: Float) = (p + q) / 2
    val p0 = nodes[a] to nodes[a + 1]; val p1 = nodes[a + 4] to nodes[a + 5]; val p2 = nodes[b + 2] to nodes[b + 3]; val p3 = nodes[b] to nodes[b + 1]
    val q0 = mid(p0.first, p1.first) to mid(p0.second, p1.second)
    val q1 = mid(p1.first, p2.first) to mid(p1.second, p2.second)
    val q2 = mid(p2.first, p3.first) to mid(p2.second, p3.second)
    val r0 = mid(q0.first, q1.first) to mid(q0.second, q1.second)
    val r1 = mid(q1.first, q2.first) to mid(q1.second, q2.second)
    val s = mid(r0.first, r1.first) to mid(r0.second, r1.second)
    val first = nodes.subList(a, a + NODE).toMutableList().apply { this[4] = q0.first; this[5] = q0.second }
    val second = nodes.subList(b, b + NODE).toMutableList().apply { this[2] = q2.first; this[3] = q2.second }
    val added = listOf(s.first, s.second, r0.first, r0.second, r1.first, r1.second, (nodes[a + 6] + nodes[b + 6]) / 2)
    return nodes.subList(0, a) + first + added + second + nodes.subList(b + NODE, nodes.size)
}

/**
 * The vector eraser: [strokes] with what lies within [radius] of the eraser line [path] (x, y pairs) removed.
 * [whole] removes every line it touches; otherwise only the touched parts go and each remaining piece stays an editable path.
 */
fun vectorErase(strokes: List<Stroke>, path: List<Float>, radius: Float, whole: Boolean, newId: () -> String): List<Stroke> {
    fun hit(x: Float, y: Float): Boolean {
        if (path.size == 2) return hypot(x - path[0], y - path[1]) <= radius
        for (i in 0 until path.size / 2 - 1) {
            val (ax, ay, bx, by) = listOf(path[i * 2], path[i * 2 + 1], path[i * 2 + 2], path[i * 2 + 3])
            val (dx, dy) = bx - ax to by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
            if (hypot(x - (ax + t * dx), y - (ay + t * dy)) <= radius) return true
        }
        return false
    }
    return strokes.flatMap { s ->
        if (s.brush in AREA_BRUSHES) {
            // a lasso fill goes whole when the eraser touches its outline or crosses inside it
            val poly = s.points.chunked(3).flatMap { it.take(2) }
            val touched = whole && s.brush == "lasso" && (s.points.chunked(3).any { (x, y) -> hit(x, y) } || path.chunked(2).any { (x, y) -> inside(x, y, poly) })
            return@flatMap if (touched) emptyList() else listOf(s)
        }
        val pts = s.points.chunked(3)
        // a line counts as touched by its own width too
        val gone = pts.map { (x, y) -> hit(x, y) }
        if (gone.none { it }) return@flatMap listOf(s)
        if (whole) return@flatMap emptyList()
        val runs = mutableListOf<MutableList<List<Float>>>()
        pts.forEachIndexed { i, p -> if (!gone[i]) { if (i == 0 || gone[i - 1]) runs += mutableListOf<List<Float>>(); runs.last() += p } }
        runs.filter { it.size >= 2 }.map { r -> s.copy(id = newId(), points = r.flatten(), nodes = null).let { if (s.nodes != null) it.asVector() else it } }
    }
}

/** Point [i] moved by [dx], [dy], its handles with it. */
fun moveNode(nodes: List<Float>, i: Int, dx: Float, dy: Float) =
    nodes.toMutableList().apply { for (k in 0..4 step 2) { this[i * NODE + k] += dx; this[i * NODE + k + 1] += dy } }

/** Point [i]'s out (or in) handle put at [x], [y]; with [mirror] the other handle turns opposite, keeping the point smooth. */
fun moveHandle(nodes: List<Float>, i: Int, out: Boolean, x: Float, y: Float, mirror: Boolean = true) = nodes.toMutableList().apply {
    val b = i * NODE; val (h, o) = if (out) 4 to 2 else 2 to 4
    this[b + h] = x; this[b + h + 1] = y
    if (mirror) { this[b + o] = 2 * this[b] - x; this[b + o + 1] = 2 * this[b + 1] - y }
}
