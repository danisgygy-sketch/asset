package app.muse.core

import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One effect in a clip's or layer's effect stack (applied in list order): [type] from [FX_TYPES], [amount] 0..1.
 * The preview renderer applies them with [applyFx]; the video export runs the same formulas as GL shaders.
 */
@Serializable
data class Fx(val type: String, val amount: Float = 0.5f, val enabled: Boolean = true)

val FX_TYPES = listOf("blur", "glow", "sharpen", "glitch", "vignette")
const val MAX_FX = 8
/** A glitch jumps to a new look this often. */
const val GLITCH_STEP_MS = 83L

/** Sizes are a share of the effect frame's shorter side, so the preview and a full-size export look alike. */
fun fxRadius(type: String, amount: Float, shortSide: Int): Float = when (type) {
    "blur" -> amount * 0.04f * shortSide
    "glow" -> (0.01f + amount * 0.03f) * shortSide
    "sharpen" -> maxOf(1f, shortSide / 540f)
    else -> 0f
}

/** Glitch: the RGB split as a share of the frame width, and three torn bands (top, bottom, shift as shares of the frame). */
fun glitchLook(amount: Float, timeMs: Long): FloatArray {
    var seed = (timeMs / GLITCH_STEP_MS).toInt() * 1103515245 + 12345
    fun rnd(): Float { seed = seed * 1664525 + 1013904223; return ((seed ushr 8) and 0xFFFF) / 65535f }
    val out = FloatArray(10)
    out[0] = amount * 0.012f * (0.5f + rnd())
    for (b in 0 until 3) {
        val top = rnd(); val h = 0.02f + rnd() * 0.08f
        out[1 + b * 3] = top; out[2 + b * 3] = top + h; out[3 + b * 3] = (rnd() - 0.5f) * 0.12f * amount
    }
    return out
}

/** How dark the vignette makes a pixel at (u, v) in 0..1 of its frame. */
fun vignetteAt(amount: Float, u: Float, v: Float): Float {
    val d = hypot((u - 0.5f) * 2, (v - 0.5f) * 2) / 1.4142135f
    val t = ((d - 0.35f) / 0.6f).coerceIn(0f, 1f)
    return 1 - amount * t * t * (3 - 2 * t)
}

/** The 16 glow taps: two rings, as unit offsets (the GL shader uses the same). */
val GLOW_TAPS: List<Pair<Float, Float>> = (0 until 16).map { i ->
    val r = if (i % 2 == 0) 1f else 0.5f
    val a = i * Math.PI / 8
    (r * cos(a)).toFloat() to (r * sin(a)).toFloat()
}

/**
 * [fx] on [px] (w×h, ARGB), inside the frame [box] (left, top, right, bottom in px); pixels outside stay.
 * Sharpen, glitch, glow and vignette match the export's shaders; blur is the renderer's box blur (the export's Gaussian is close).
 */
fun applyFx(px: IntArray, w: Int, h: Int, fx: Fx, box: IntArray = intArrayOf(0, 0, w, h), timeMs: Long = 0) {
    if (!fx.enabled || fx.amount <= 0f) return
    val (l, t, r, b) = box.map { it }.let { listOf(it[0].coerceIn(0, w), it[1].coerceIn(0, h), it[2].coerceIn(0, w), it[3].coerceIn(0, h)) }
    val bw = r - l; val bh = b - t
    if (bw < 2 || bh < 2) return
    val src = IntArray(bw * bh) { k -> px[(t + k / bw) * w + l + k % bw] }
    val out = src.copyOf()
    fun at(x: Int, y: Int) = src[y.coerceIn(0, bh - 1) * bw + x.coerceIn(0, bw - 1)]
    fun ch(c: Int, s: Int) = (c ushr s) and 0xFF
    val short = min(bw, bh)
    when (fx.type) {
        "blur" -> blur(out, bw, bh, fxRadius("blur", fx.amount, short).roundToInt())
        "sharpen" -> {
            val d = fxRadius("sharpen", fx.amount, short).roundToInt()
            val k = fx.amount * 2
            for (y in 0 until bh) for (x in 0 until bw) {
                val c = src[y * bw + x]
                val n = intArrayOf(at(x - d, y), at(x + d, y), at(x, y - d), at(x, y + d))
                var o = c and 0xFF000000.toInt()
                for (s in intArrayOf(16, 8, 0)) {
                    val v = ch(c, s) + k * (ch(c, s) - n.sumOf { ch(it, s) } / 4f)
                    o = o or (v.roundToInt().coerceIn(0, 255) shl s)
                }
                out[y * bw + x] = o
            }
        }
        "glow" -> {
            val rad = fxRadius("glow", fx.amount, short)
            for (y in 0 until bh) for (x in 0 until bw) {
                val c = src[y * bw + x]
                var o = c and 0xFF000000.toInt()
                for (s in intArrayOf(16, 8, 0)) {
                    val g = GLOW_TAPS.sumOf { (u, v) -> ch(at((x + u * rad).roundToInt(), (y + v * rad).roundToInt()), s) } / 16f / 255f * fx.amount
                    val base = ch(c, s) / 255f
                    o = o or ((1 - (1 - base) * (1 - g)) * 255).roundToInt().coerceIn(0, 255).shl(s) // screen
                }
                out[y * bw + x] = o
            }
        }
        "vignette" -> for (y in 0 until bh) for (x in 0 until bw) {
            val c = src[y * bw + x]
            val f = vignetteAt(fx.amount, (x + 0.5f) / bw, (y + 0.5f) / bh)
            out[y * bw + x] = (c and 0xFF000000.toInt()) or (intArrayOf(16, 8, 0).fold(0) { o, s -> o or ((ch(c, s) * f).roundToInt() shl s) })
        }
        "glitch" -> {
            val g = glitchLook(fx.amount, timeMs)
            for (y in 0 until bh) {
                val v = (y + 0.5f) / bh
                var shift = 0f
                for (k in 0 until 3) if (v >= g[1 + k * 3] && v < g[2 + k * 3]) shift = g[3 + k * 3]
                for (x in 0 until bw) {
                    val sx = x - shift * bw
                    val split = g[0] * bw
                    val red = at((sx + split).roundToInt(), y); val mid = at(sx.roundToInt(), y); val blue = at((sx - split).roundToInt(), y)
                    out[y * bw + x] = (mid and 0xFF000000.toInt()) or (red and 0xFF0000) or (mid and 0xFF00) or (blue and 0xFF)
                }
            }
        }
    }
    for (k in out.indices) px[(t + k / bw) * w + l + k % bw] = out[k]
}

/** Whether a stack changes over time (and so needs redrawing every frame). */
fun List<Fx>.animated() = any { it.enabled && it.type == "glitch" && it.amount > 0f }
fun List<Fx>.active() = filter { it.enabled && it.amount > 0f }
