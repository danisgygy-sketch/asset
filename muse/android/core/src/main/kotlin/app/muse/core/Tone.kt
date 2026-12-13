package app.muse.core

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A drawing layer's tone adjustment, applied in this order: [levels], the per-channel curves ([red], [green], [blue]),
 * the [curve] on all three, then a gradient map. Curves are x, y pairs in 0..1 (at least two points, x rising) joined
 * smoothly; empty means unchanged. The gradient map recolours by brightness, dark to light through [gradient] (#AARRGGBB),
 * mixed in by [gradientAmount].
 */
@Serializable
data class Tone(
    val curve: List<Float> = emptyList(),
    val red: List<Float> = emptyList(),
    val green: List<Float> = emptyList(),
    val blue: List<Float> = emptyList(),
    val levels: Levels = Levels(),
    val gradient: List<String> = emptyList(),
    val gradientAmount: Float = 1f,
) {
    val identity get() = curve.isEmpty() && red.isEmpty() && green.isEmpty() && blue.isEmpty() && levels == Levels() && gradient.isEmpty()
}

/** Input black and white points, gamma (mid-tones; >1 brightens), and the output range; all 0..1 except gamma. */
@Serializable
data class Levels(val inBlack: Float = 0f, val inWhite: Float = 1f, val gamma: Float = 1f, val outBlack: Float = 0f, val outWhite: Float = 1f)

/** 256 outputs for 256 inputs along a curve through [pts] (x, y pairs), monotone so it never overshoots between points. */
fun curveTable(pts: List<Float>): IntArray {
    if (pts.size < 4) return IntArray(256) { it }
    val xs = pts.filterIndexed { i, _ -> i % 2 == 0 }; val ys = pts.filterIndexed { i, _ -> i % 2 == 1 }
    val n = xs.size
    val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / maxOf(1e-6f, xs[it + 1] - xs[it]) }
    // Fritsch–Carlson tangents
    val m = FloatArray(n) { i -> when (i) { 0 -> d[0]; n - 1 -> d[n - 2]; else -> if (d[i - 1] * d[i] <= 0) 0f else (d[i - 1] + d[i]) / 2 } }
    for (i in 0 until n - 1) {
        if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
        val a = m[i] / d[i]; val b = m[i + 1] / d[i]
        val s = a * a + b * b
        if (s > 9) { val t = 3 / sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
    }
    return IntArray(256) { v ->
        val x = v / 255f
        val y = when {
            x <= xs[0] -> ys[0]
            x >= xs[n - 1] -> ys[n - 1]
            else -> {
                val i = (0 until n - 1).first { x <= xs[it + 1] }
                val h = xs[i + 1] - xs[i]; val t = (x - xs[i]) / h
                val t2 = t * t; val t3 = t2 * t
                (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m[i] + (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m[i + 1]
            }
        }
        (y * 255).roundToInt().coerceIn(0, 255)
    }
}

fun Levels.table() = IntArray(256) { v ->
    val x = ((v / 255f - inBlack) / maxOf(1e-3f, inWhite - inBlack)).coerceIn(0f, 1f).pow(1f / gamma)
    ((outBlack + x * (outWhite - outBlack)) * 255).roundToInt().coerceIn(0, 255)
}

/** Applies the tone to straight-alpha ARGB pixels in place; alpha is kept. */
fun Tone.apply(px: IntArray) {
    if (identity) return
    val lv = levels.table(); val all = curveTable(curve)
    val r = curveTable(red).let { c -> IntArray(256) { all[c[lv[it]]] } }
    val g = curveTable(green).let { c -> IntArray(256) { all[c[lv[it]]] } }
    val b = curveTable(blue).let { c -> IntArray(256) { all[c[lv[it]]] } }
    val map = gradient.takeIf { it.size >= 2 }?.map(::argbOf)?.let { stops -> IntArray(256) { v -> lerpStops(stops, v / 255f) } }
    val k = (gradientAmount.coerceIn(0f, 1f) * 256).toInt()
    for (i in px.indices) {
        val c = px[i]
        val a = c ushr 24
        if (a == 0) continue
        var rr = r[(c shr 16) and 255]; var gg = g[(c shr 8) and 255]; var bb = b[c and 255]
        if (map != null) {
            val m = map[(rr * 77 + gg * 150 + bb * 29) shr 8]
            rr += ((((m shr 16) and 255) - rr) * k) shr 8; gg += ((((m shr 8) and 255) - gg) * k) shr 8; bb += (((m and 255) - bb) * k) shr 8
        }
        px[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
    }
}

private fun argbOf(hex: String) = hex.removePrefix("#").let { if (it.length == 6) "FF$it" else it }.toLong(16).toInt()

private fun lerpStops(stops: List<Int>, t: Float): Int {
    val f = t * (stops.size - 1)
    val i = f.toInt().coerceAtMost(stops.size - 2)
    val u = f - i
    val (a, b) = stops[i] to stops[i + 1]
    fun ch(s: Int) = ((((a shr s) and 255) * (1 - u) + ((b shr s) and 255) * u).roundToInt() and 255) shl s
    return ch(16) or ch(8) or ch(0)
}

/**
 * Smudge and mixer brushes, on straight-alpha ARGB pixels in place. The brush carries a round patch of paint along
 * [pts] (x, y, pressure; pixel coordinates) and lays it down by [strength] times pressure, softer towards its edge,
 * picking up what it passes over. Smudge starts with the paint under its first dab, so it drags colour; mixer starts
 * loaded with [color] and keeps reloading a little, so it blends the brush colour into the canvas.
 */
fun smudge(px: IntArray, w: Int, h: Int, pts: List<Float>, radius: Float, strength: Float, color: Int? = null) {
    val n = pts.size / 3
    if (n == 0) return
    val r = radius.roundToInt().coerceIn(1, 200)
    val side = 2 * r + 1
    val carry = FloatArray(side * side * 4) // premultiplied a, r, g, b
    fun pre(c: Int, out: FloatArray, o: Int) {
        val a = (c ushr 24) / 255f
        out[o] = a; out[o + 1] = ((c shr 16) and 255) / 255f * a; out[o + 2] = ((c shr 8) and 255) / 255f * a; out[o + 3] = (c and 255) / 255f * a
    }
    val tmp = FloatArray(4)
    val load = FloatArray(4).also { if (color != null) pre(color, it, 0) }
    for (j in 0 until side * side) {
        val (x, y) = pts[0].roundToInt() + j % side - r to pts[1].roundToInt() + j / side - r
        if (color != null) load.copyInto(carry, j * 4) else if (x in 0 until w && y in 0 until h) pre(px[y * w + x], carry, j * 4)
    }
    val step = maxOf(1f, r / 4f)
    fun dab(cx: Float, cy: Float, pressure: Float) {
        val (ix, iy) = cx.roundToInt() to cy.roundToInt()
        for (j in 0 until side * side) {
            val (dx, dy) = j % side - r to j / side - r
            val d2 = (dx * dx + dy * dy).toFloat() / (r * r)
            if (d2 > 1f) continue
            val (x, y) = ix + dx to iy + dy
            if (x !in 0 until w || y !in 0 until h) continue
            val f = (strength * pressure * (1 - d2)).coerceIn(0f, 1f)
            pre(px[y * w + x], tmp, 0)
            val o = j * 4
            for (q in 0..3) {
                val under = tmp[q]
                tmp[q] = under + (carry[o + q] - under) * f
                // pick up some of what was under; a mixer also reloads towards its colour
                carry[o + q] += (under - carry[o + q]) * (1 - strength) * 0.5f
                if (color != null) carry[o + q] += (load[q] - carry[o + q]) * 0.08f
            }
            val a = tmp[0]
            px[y * w + x] = if (a <= 0.002f) 0 else ((a * 255).roundToInt().coerceIn(0, 255) shl 24) or
                ((tmp[1] / a * 255).roundToInt().coerceIn(0, 255) shl 16) or ((tmp[2] / a * 255).roundToInt().coerceIn(0, 255) shl 8) or (tmp[3] / a * 255).roundToInt().coerceIn(0, 255)
        }
    }
    var (lx, ly) = pts[0] to pts[1]
    dab(lx, ly, pts[2])
    for (i in 1 until n) {
        val (x, y, p) = Triple(pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2])
        val dist = kotlin.math.hypot(x - lx, y - ly)
        var t = step
        while (t <= dist) { dab(lx + (x - lx) * t / dist, ly + (y - ly) * t / dist, p); t += step }
        if (dist >= step) { lx += (x - lx) * (t - step) / dist; ly += (y - ly) * (t - step) / dist }
    }
}

/**
 * Liquify [mode] (from [LIQUIFY]) on straight-alpha ARGB pixels in place, along [pts] (x, y, pressure; pixel
 * coordinates) with a brush of [radius]: each dab resamples the pixels under it from where the warp says they came
 * from, strongest in the middle and fading to nothing at the edge, by [strength] times pressure.
 */
fun liquify(px: IntArray, w: Int, h: Int, pts: List<Float>, radius: Float, strength: Float, mode: String) {
    val n = pts.size / 3
    if (n == 0) return
    val r = radius.roundToInt().coerceIn(2, 300)
    val step = maxOf(1f, r / 4f)
    val src = IntArray((2 * r + 1) * (2 * r + 1))
    fun sample(x: Float, y: Float, out: FloatArray) { // bilinear, premultiplied a, r, g, b
        val x0 = kotlin.math.floor(x).toInt(); val y0 = kotlin.math.floor(y).toInt()
        val fx = x - x0; val fy = y - y0
        out.fill(0f)
        for (k in 0..3) {
            val (sx, sy) = (x0 + (k and 1)).coerceIn(0, w - 1) to (y0 + (k shr 1)).coerceIn(0, h - 1)
            val wgt = (if (k and 1 == 1) fx else 1 - fx) * (if (k shr 1 == 1) fy else 1 - fy)
            val c = px[sy * w + sx]; val a = (c ushr 24) / 255f * wgt
            out[0] += a; out[1] += ((c shr 16) and 255) * a; out[2] += ((c shr 8) and 255) * a; out[3] += (c and 255) * a
        }
    }
    val tmp = FloatArray(4)
    fun dab(cx: Float, cy: Float, mx: Float, my: Float, pressure: Float) {
        val k = (strength * pressure).coerceIn(0f, 1f)
        val (ix, iy) = cx.roundToInt() to cy.roundToInt()
        var j = 0
        for (dy in -r..r) for (dx in -r..r) {
            val (x, y) = ix + dx to iy + dy
            val d2 = (dx * dx + dy * dy).toFloat() / (r * r)
            if (d2 >= 1f || x !in 0 until w || y !in 0 until h) { src[j++] = if (x in 0 until w && y in 0 until h) px[y * w + x] else 0; continue }
            val f = (1 - d2) * (1 - d2) * k
            val (ox, oy) = x - cx to y - cy
            // where this pixel's paint comes from
            val (sx, sy) = when (mode) {
                "liquify_push" -> x - mx * f to y - my * f
                "liquify_pinch" -> cx + ox * (1 + 0.25f * f) to cy + oy * (1 + 0.25f * f)
                "liquify_bloat" -> cx + ox * (1 - 0.25f * f) to cy + oy * (1 - 0.25f * f)
                else -> { val t = -0.35f * f; val (c, s) = kotlin.math.cos(t) to kotlin.math.sin(t); cx + ox * c - oy * s to cy + ox * s + oy * c }
            }
            sample(sx, sy, tmp)
            val a = tmp[0]
            src[j++] = if (a <= 0.002f) 0 else ((a * 255).roundToInt().coerceIn(0, 255) shl 24) or
                ((tmp[1] / a).roundToInt().coerceIn(0, 255) shl 16) or ((tmp[2] / a).roundToInt().coerceIn(0, 255) shl 8) or (tmp[3] / a).roundToInt().coerceIn(0, 255)
        }
        // written after reading, so a dab never samples its own output
        j = 0
        for (dy in -r..r) for (dx in -r..r) { val (x, y) = ix + dx to iy + dy; if (x in 0 until w && y in 0 until h) px[y * w + x] = src[j]; j++ }
    }
    var (lx, ly) = pts[0] to pts[1]
    if (n == 1 || mode != "liquify_push") dab(lx, ly, 0f, 0f, pts[2])
    for (i in 1 until n) {
        val (x, y, p) = Triple(pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2])
        val dist = kotlin.math.hypot(x - lx, y - ly)
        if (dist < step) continue
        val steps = (dist / step).toInt()
        val (ux, uy) = (x - lx) / steps to (y - ly) / steps
        repeat(steps) { dab(lx + ux * (it + 1), ly + uy * (it + 1), ux, uy, p) }
        lx = x; ly = y
    }
}
