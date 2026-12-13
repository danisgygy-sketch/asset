package app.muse.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What of a clip or layer shows. rect / ellipse: the shape at [x], [y], [width], [height] (fractions of the layer's box, or of
 * the frame for main-track clips). luma / alpha: a track matte — layer [source] (hidden itself) shows this one where it is
 * bright / opaque. [feather] softens the edge by that share of the box's shorter side; [invert] shows the outside instead.
 */
@Serializable
data class Mask(
    val shape: String = "rect",
    val x: Float = 0.1f, val y: Float = 0.1f, val width: Float = 0.8f, val height: Float = 0.8f,
    val feather: Float = 0f,
    val invert: Boolean = false,
    val source: String? = null,
)

/**
 * Removes a background. chroma: pixels near [color] (within [similarity] 0–1, fading over [softness]) turn transparent and
 * [spill] (0–1) takes that colour's cast off what is left. luma: pixels darker than [threshold] go ([invert]: brighter ones).
 */
@Serializable
data class Key(
    val type: String = "chroma",
    val color: String = "#FF00FF00",
    val similarity: Float = 0.4f,
    val softness: Float = 0.1f,
    val spill: Float = 0.5f,
    val threshold: Float = 0.3f,
    val invert: Boolean = false,
)

val MASK_SHAPES = listOf("rect", "ellipse", "luma", "alpha")
val KEY_TYPES = listOf("chroma", "luma")

private fun smoothstep(e0: Float, e1: Float, x: Float): Float { val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

/** Luma and the two chroma axes of a straight RGB colour (0–1), as the export's shader computes them. */
private fun ycc(r: Float, g: Float, b: Float): FloatArray { val y = 0.299f * r + 0.587f * g + 0.114f * b; return floatArrayOf(y, (b - y) * 0.564f, (r - y) * 0.713f) }

/** [argb] with [k] applied: its alpha scaled by how much is kept, and chroma spill taken off. */
fun keyPixel(k: Key, argb: Int, keyArgb: Int = colorToArgb(k.color)): Int {
    val a = argb ushr 24
    if (a == 0) return argb
    val (r, g, b) = Triple((argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f)
    val c = ycc(r, g, b)
    var keep: Float
    var (y, cb, cr) = Triple(c[0], c[1], c[2])
    if (k.type == "luma") {
        keep = smoothstep(k.threshold - k.softness / 2, k.threshold + k.softness / 2 + 1e-4f, y)
        if (k.invert) keep = 1 - keep
    } else {
        val kc = ycc((keyArgb shr 16 and 255) / 255f, (keyArgb shr 8 and 255) / 255f, (keyArgb and 255) / 255f)
        val th = k.similarity * 0.5f
        keep = smoothstep(th, th + k.softness * 0.5f + 1e-4f, hypot(cb - kc[1], cr - kc[2]))
        val len = hypot(kc[1], kc[2])
        if (len > 1e-4f) {
            val (ux, uy) = kc[1] / len to kc[2] / len
            val p = cb * ux + cr * uy
            if (p > 0) { cb -= ux * p * k.spill; cr -= uy * p * k.spill }
        }
    }
    val nr = y + cr / 0.713f; val nb = y + cb / 0.564f; val ng = (y - 0.299f * nr - 0.114f * nb) / 0.587f
    fun ch(v: Float) = (v * 255).roundToInt().coerceIn(0, 255)
    return ((a * keep).roundToInt() shl 24) or (ch(nr) shl 16) or (ch(ng) shl 8) or ch(nb)
}

/** How much of a pixel at ([px], [py]) px inside a [bw]×[bh] box a geometric mask keeps (0–1). */
fun maskAlpha(m: Mask, px: Float, py: Float, bw: Float, bh: Float): Float {
    val (hx, hy) = max(0.5f, m.width * bw / 2) to max(0.5f, m.height * bh / 2)
    val (dx, dy) = px - (m.x * bw + hx) to py - (m.y * bh + hy)
    // signed distance to the edge in px, negative inside
    val d = if (m.shape == "ellipse") (hypot(dx / hx, dy / hy) - 1) * min(hx, hy)
    else { val qx = abs(dx) - hx; val qy = abs(dy) - hy; hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) }
    val f = m.feather * min(bw, bh)
    val keep = if (f < 1f) (0.5f - d).coerceIn(0f, 1f) else 1 - smoothstep(-f / 2, f / 2, d)
    return if (m.invert) 1 - keep else keep
}

/**
 * [k] then (a geometric) [m] on the pixels of [px] (w×h ARGB) within [reach]; [box] (l, t, r, b in px) is the frame the
 * mask's fractions refer to (a glow can reach past it, and the mask cuts that too).
 */
fun applyKeyAndMask(px: IntArray, w: Int, h: Int, k: Key?, m: Mask?, box: IntArray = intArrayOf(0, 0, w, h), reach: IntArray = box) {
    val l = box[0]; val t = box[1]; val bw = (box[2] - l).toFloat(); val bh = (box[3] - t).toFloat()
    if (bw < 1 || bh < 1) return
    val keyArgb = k?.let { colorToArgb(it.color) } ?: 0
    val geo = m?.takeIf { it.shape == "rect" || it.shape == "ellipse" }
    for (yy in max(0, reach[1]) until min(h, reach[3])) for (xx in max(0, reach[0]) until min(w, reach[2])) {
        val i = yy * w + xx
        var c = px[i]
        if (k != null) c = keyPixel(k, c, keyArgb)
        if (geo != null) c = (((c ushr 24) * maskAlpha(geo, xx - l + 0.5f, yy - t + 0.5f, bw, bh)).roundToInt() shl 24) or (c and 0xFFFFFF)
        px[i] = c
    }
}

/** A track matte's pixels turned into the alpha they let through: luma × alpha, or alpha; inverted if asked. */
fun matteAlpha(m: Mask, argb: Int): Int {
    val a = argb ushr 24
    val v = if (m.shape == "luma") (a * ycc((argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f)[0]).roundToInt() else a
    return if (m.invert) 255 - v else v
}
