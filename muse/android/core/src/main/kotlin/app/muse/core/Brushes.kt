package app.muse.core

val BRUSHES = listOf("round", "pencil", "marker", "airbrush")

/** Stroke kinds that are not painted along their points (see [Stroke.brush]). */
val AREA_BRUSHES = setOf("fill", "gradient", "radial", "lasso", "selection")

/** Liquify: push drags the picture along the stroke, pinch pulls it in, bloat swells it, twirl turns it. See [liquify]. */
val LIQUIFY = listOf("liquify_push", "liquify_pinch", "liquify_bloat", "liquify_twirl")

/** Brushes that move paint already on the layer instead of adding a line: see [smudge] and [liquify]. */
val PIXEL_BRUSHES = listOf("smudge", "mixer") + LIQUIFY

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

/**
 * A ruler the stroke snaps to, wherever the stroke starts:
 * - straight: lines parallel to (x1,y1)-(x2,y2);
 * - [circle]: circles round (x1,y1); with [squash] < 1 ellipses, (x2,y2) the end of the long axis and [squash] the short
 *   one's share of it;
 * - [radial]: lines through (x1,y1), as focus lines;
 * - with [vanish] set (1 to 3 vanishing points, x, y pairs), a perspective grid (see [snapPerspective]).
 */
@kotlinx.serialization.Serializable
data class Ruler(val circle: Boolean, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val vanish: List<Float> = emptyList(),
                 val radial: Boolean = false, val squash: Float = 1f) {
    val perspective get() = vanish.isNotEmpty()
    val ellipse get() = circle && squash < 1f
    /** The points a finger can drag: the vanishing points; the centre of a radial ruler; the two ends / centre and edge, plus an ellipse's short axis. */
    val handles get() = when {
        perspective -> vanish.chunked(2).map { it[0] to it[1] }
        radial -> listOf(x1 to y1)
        ellipse -> listOf(x1 to y1, x2 to y2, minorEnd())
        else -> listOf(x1 to y1, x2 to y2)
    }
    /** The end of an ellipse's short axis, a quarter turn from (x2,y2). */
    fun minorEnd() = (x1 - (y2 - y1) * squash) to (y1 + (x2 - x1) * squash)
}

/**
 * The directions a perspective stroke may take from its start: toward each vanishing point, plus the frame's vertical
 * (one and two point) and horizontal (one point) lines, as perspective drawing uses them. Unit x, y pairs.
 */
fun perspectiveDirections(vanish: List<Float>, sx: Float, sy: Float): List<Pair<Float, Float>> {
    val n = vanish.size / 2
    val toVp = (0 until n).mapNotNull { k ->
        val (dx, dy) = vanish[k * 2] - sx to vanish[k * 2 + 1] - sy
        val len = kotlin.math.hypot(dx, dy)
        if (len < 1e-3f) null else dx / len to dy / len
    }
    return toVp + when (n) { 1 -> listOf(1f to 0f, 0f to 1f); 2 -> listOf(0f to 1f); else -> emptyList() }
}

/**
 * Snaps a stroke to the perspective guide through its first point that is closest to the way it was drawn (first to last
 * point): a line to one of the vanishing points in [vanish], or a vertical / horizontal one. [stride] values per point.
 */
fun snapPerspective(points: List<Float>, stride: Int, vanish: List<Float>): List<Float> {
    if (points.size < stride * 2 || vanish.size < 2) return points
    val (sx, sy) = points[0] to points[1]
    val (ex, ey) = points[points.size - stride] - sx to points[points.size - stride + 1] - sy
    val (nx, ny) = perspectiveDirections(vanish, sx, sy).maxByOrNull { (ux, uy) -> kotlin.math.abs(ux * ex + uy * ey) } ?: return points
    val out = points.toMutableList()
    for (i in points.indices step stride) {
        val t = (points[i] - sx) * nx + (points[i + 1] - sy) * ny
        out[i] = sx + t * nx; out[i + 1] = sy + t * ny
    }
    return out
}

/**
 * Moves every point of [points] ([stride] values per point, x and y first) onto the ruler's guide through the first point:
 * the line parallel to a straight ruler, or the circle concentric with a round one.
 */
fun snap(points: List<Float>, stride: Int, r: Ruler): List<Float> {
    if (points.size < stride) return points
    if (r.perspective) return snapPerspective(points, stride, r.vanish)
    val (sx, sy) = points[0] to points[1]
    val out = points.toMutableList()
    if (r.radial) {
        // the line from the centre through where the stroke began
        val (dx, dy) = sx - r.x1 to sy - r.y1
        val len = kotlin.math.hypot(dx, dy).takeIf { it > 0f } ?: return points
        val (nx, ny) = dx / len to dy / len
        for (i in points.indices step stride) {
            val t = (points[i] - r.x1) * nx + (points[i + 1] - r.y1) * ny
            out[i] = r.x1 + t * nx; out[i + 1] = r.y1 + t * ny
        }
    } else if (r.ellipse) {
        // in the ellipse's own axes, stretched to a circle: snap there, then squash back
        val major = kotlin.math.hypot(r.x2 - r.x1, r.y2 - r.y1).takeIf { it > 0f } ?: return points
        val (ux, uy) = (r.x2 - r.x1) / major to (r.y2 - r.y1) / major
        fun local(x: Float, y: Float) = ((x - r.x1) * ux + (y - r.y1) * uy) to ((-(x - r.x1) * uy + (y - r.y1) * ux) / r.squash)
        val rad = local(sx, sy).let { (u, v) -> kotlin.math.hypot(u, v) }
        for (i in points.indices step stride) {
            val (u, v) = local(points[i], points[i + 1])
            val d = kotlin.math.hypot(u, v).takeIf { it > 0f } ?: 1f
            val (su, sv) = u / d * rad to v / d * rad * r.squash
            out[i] = r.x1 + su * ux - sv * uy; out[i + 1] = r.y1 + su * uy + sv * ux
        }
    } else if (r.circle) {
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
 * Bucket fill: paints [fill] over the region of [px] (ARGB, row-major) connected to (x, y) whose colours in [ref] (the layer
 * itself, or the layers it reads its lines from) are within [tolerance] of the seed's on every channel.
 * [gap] closes openings in the lines up to that many px wide: the region is found with the lines thickened by [gap], then grown
 * back by as much. It then reaches [expand] px further, under the lines' anti-aliased edges, painted over what is there.
 */
fun floodFill(px: IntArray, w: Int, h: Int, x: Int, y: Int, fill: Int, tolerance: Int = 32, ref: IntArray = px, gap: Int = 0, expand: Int = 1) {
    if (x !in 0 until w || y !in 0 until h) return
    val seed = ref[y * w + x]
    fun near(c: Int) = (0..24 step 8).all { sh -> kotlin.math.abs((c ushr sh and 0xFF) - (seed ushr sh and 0xFF)) <= tolerance }
    val open = BooleanArray(w * h) { near(ref[it]) }
    var pass = open
    if (gap > 0) {
        val d = distanceToWalls(open, w, h)
        pass = BooleanArray(w * h) { open[it] && d[it] > gap }
        if (!pass[y * w + x]) pass = open // seeded inside a narrow spot: fill it without gap closing
    }
    val hit = grow(BooleanArray(w * h).also { it[y * w + x] = true }, w, h, Int.MAX_VALUE) { pass[it] }
    if (pass !== open) grow(hit, w, h, gap + 1, diagonal = true) { open[it] } // back out to the real lines (corners too), not past them
    val ring = if (expand > 0) grow(hit.copyOf(), w, h, expand) { true } else hit
    for (i in hit.indices) if (hit[i]) px[i] = fill else if (ring[i]) px[i] = over(px[i], fill)
}

/** Grows the true cells of [m] into 4-neighbours (8 with [diagonal]) that [ok] allows, at most [steps] times (in place; returns [m]). */
private fun grow(m: BooleanArray, w: Int, h: Int, steps: Int, diagonal: Boolean = false, ok: (Int) -> Boolean): BooleanArray {
    var front = m.indices.filter { m[it] }
    var k = 0
    while (front.isNotEmpty() && k++ < steps) {
        val next = ArrayList<Int>()
        for (i in front) {
            val (cx, cy) = i % w to i / w
            if (cx > 0 && !m[i - 1] && ok(i - 1)) { m[i - 1] = true; next += i - 1 }
            if (cx < w - 1 && !m[i + 1] && ok(i + 1)) { m[i + 1] = true; next += i + 1 }
            if (cy > 0 && !m[i - w] && ok(i - w)) { m[i - w] = true; next += i - w }
            if (cy < h - 1 && !m[i + w] && ok(i + w)) { m[i + w] = true; next += i + w }
            if (diagonal) for (j in intArrayOf(i - w - 1, i - w + 1, i + w - 1, i + w + 1)) {
                if (j < 0 || j >= m.size || kotlin.math.abs(j % w - cx) != 1 || m[j] || !ok(j)) continue
                m[j] = true; next += j
            }
        }
        front = next
    }
    return m
}

/** Approximate distance (px, 3-4 chamfer) from each open cell to the nearest closed one; the image edge is not a wall. */
internal fun distanceToWalls(open: BooleanArray, w: Int, h: Int): FloatArray {
    val big = (w + h).toFloat() * 2
    val d = FloatArray(w * h) { if (open[it]) big else 0f }
    fun relax(i: Int, j: Int, c: Float) { if (d[j] + c < d[i]) d[i] = d[j] + c }
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (x > 0) relax(i, i - 1, 1f)
        if (y > 0) { relax(i, i - w, 1f); if (x > 0) relax(i, i - w - 1, 1.4f); if (x < w - 1) relax(i, i - w + 1, 1.4f) }
    }
    for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
        val i = y * w + x
        if (x < w - 1) relax(i, i + 1, 1f)
        if (y < h - 1) { relax(i, i + w, 1f); if (x < w - 1) relax(i, i + w + 1, 1.4f); if (x > 0) relax(i, i + w - 1, 1.4f) }
    }
    return d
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

/**
 * Symmetry painting around ([cx], [cy]): vertical (left-right mirror), horizontal (top-bottom), quad (both), or radial —
 * [count] copies turned evenly round the centre, each also mirrored when [mirror] is set (a kaleidoscope).
 */
@kotlinx.serialization.Serializable
data class Symmetry(val type: String = "vertical", val cx: Float, val cy: Float, val count: Int = 6, val mirror: Boolean = false)

val SYMMETRIES = listOf("vertical", "horizontal", "quad", "radial")
const val MAX_SYMMETRY = 32

/** Every copy of [points] ([stride] values per point, x, y first) the symmetry paints, the original first. */
fun Symmetry.copies(points: List<Float>, stride: Int = 3): List<List<Float>> {
    fun map(f: (Float, Float) -> Pair<Float, Float>) = points.toMutableList().also { o ->
        for (i in points.indices step stride) f(points[i], points[i + 1]).let { (x, y) -> o[i] = x; o[i + 1] = y }
    }
    val flipX = { x: Float, y: Float -> 2 * cx - x to y }
    val flipY = { x: Float, y: Float -> x to 2 * cy - y }
    fun turn(deg: Double, x: Float, y: Float): Pair<Float, Float> {
        val r = Math.toRadians(deg); val (c, s) = kotlin.math.cos(r).toFloat() to kotlin.math.sin(r).toFloat()
        return cx + (x - cx) * c - (y - cy) * s to cy + (x - cx) * s + (y - cy) * c
    }
    return when (type) {
        "horizontal" -> listOf(points, map(flipY))
        "quad" -> listOf(points, map(flipX), map(flipY), map { x, y -> 2 * cx - x to 2 * cy - y })
        "radial" -> (0 until count.coerceIn(2, MAX_SYMMETRY)).flatMap { k ->
            val a = 360.0 * k / count.coerceIn(2, MAX_SYMMETRY)
            listOfNotNull(if (k == 0) points else map { x, y -> turn(a, x, y) }, if (mirror) map { x, y -> flipX(x, y).let { (fx, fy) -> turn(a, fx, fy) } } else null)
        }
        else -> listOf(points, map(flipX))
    }
}

/** The guide spokes to draw from the centre, as angles in degrees (0 = right, clockwise, y down). */
fun Symmetry.spokes(): List<Double> = when (type) {
    "horizontal" -> listOf(0.0, 180.0)
    "quad" -> listOf(0.0, 90.0, 180.0, 270.0)
    "radial" -> count.coerceIn(2, MAX_SYMMETRY).let { n -> (0 until n).map { 360.0 * it / n - 90 } }
    else -> listOf(90.0, 270.0)
}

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

val ACTION_LINES = listOf("focus", "speed")

/**
 * Manga action lines as stroke points (x, y, pressure per point), full pressure at the outer end so a round brush tapers
 * them inward. focus: [count] spokes from beyond the corners toward (cx, cy), stopping [inner] (0-1) of the way short;
 * speed: parallel streaks along [angle] degrees from one edge, [inner] the share of the canvas left clear. [jitter] (0-1)
 * scatters spacing and length; the same [seed] gives the same lines.
 */
fun actionLines(w: Int, h: Int, kind: String, cx: Float, cy: Float, angle: Float, count: Int, inner: Float, jitter: Float, seed: Int): List<List<Float>> {
    val rnd = kotlin.random.Random(seed)
    fun line(x0: Float, y0: Float, x1: Float, y1: Float) = (0..8).flatMap { k -> val t = k / 8f; listOf(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 1f - t) }
    return if (kind == "focus") {
        val reach = listOf(0f to 0f, w.toFloat() to 0f, 0f to h.toFloat(), w.toFloat() to h.toFloat()).maxOf { (x, y) -> kotlin.math.hypot(x - cx, y - cy) } + 4f
        List(count) { i ->
            val a = (i + (rnd.nextFloat() - 0.5f) * jitter) * 2 * Math.PI.toFloat() / count
            val end = (reach * inner * (1 + (rnd.nextFloat() - 0.5f) * jitter)).coerceIn(0f, reach * 0.98f)
            val (dx, dy) = kotlin.math.cos(a) to kotlin.math.sin(a)
            line(cx + dx * reach, cy + dy * reach, cx + dx * end, cy + dy * end)
        }
    } else {
        val rad = Math.toRadians(angle.toDouble())
        val (dx, dy) = kotlin.math.cos(rad).toFloat() to kotlin.math.sin(rad).toFloat()
        val span = kotlin.math.hypot(w.toFloat(), h.toFloat())
        val (mx, my) = w / 2f to h / 2f
        List(count) { i ->
            val o = ((i + 0.5f + (rnd.nextFloat() - 0.5f) * jitter) / count - 0.5f) * span // across the streaks
            val len = span * (1 - inner) * (1 - jitter * 0.6f * rnd.nextFloat())
            val (sx, sy) = mx - dx * span / 2 - dy * o to my - dy * span / 2 + dx * o
            line(sx, sy, sx + dx * len, sy + dy * len)
        }
    }
}
