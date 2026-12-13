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
/** Layers are drawn by the renderer (not the video export's GL shaders), so they take a few more. */
val LAYER_FX = FX_TYPES + listOf("noise", "pixelate", "posterize", "invert", "chromatic", "motion_blur", "halftone", "tone_lines")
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
        "noise" -> for (k in src.indices) {
            val c = src[k]; if (c ushr 24 == 0) continue
            // a fixed grain per pixel, so a redraw does not shimmer
            val n = ((((k * 1103515245 + 12345) ushr 16) and 255) - 128) * fx.amount * 0.6f
            out[k] = (c and 0xFF000000.toInt()) or intArrayOf(16, 8, 0).fold(0) { o, s -> o or ((ch(c, s) + n).roundToInt().coerceIn(0, 255) shl s) }
        }
        "pixelate" -> {
            val b = maxOf(2, (fx.amount * 0.05f * short).roundToInt())
            for (by in 0 until bh step b) for (bx in 0 until bw step b) {
                var a = 0L; var r = 0L; var g = 0L; var bl = 0L; var n = 0
                for (y in by until min(by + b, bh)) for (x in bx until min(bx + b, bw)) { val c = src[y * bw + x]; val al = c ushr 24; a += al; r += ch(c, 16) * al; g += ch(c, 8) * al; bl += ch(c, 0) * al; n++ }
                val avg = if (a == 0L) 0 else (((a / n).toInt() shl 24) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (bl / a).toInt())
                for (y in by until min(by + b, bh)) for (x in bx until min(bx + b, bw)) out[y * bw + x] = avg
            }
        }
        "posterize" -> {
            val levels = 2 + ((1 - fx.amount) * 14).roundToInt()
            for (k in src.indices) { val c = src[k]; out[k] = (c and 0xFF000000.toInt()) or intArrayOf(16, 8, 0).fold(0) { o, s -> o or (((ch(c, s) * (levels - 1) / 255f).roundToInt() * 255 / (levels - 1)) shl s) } }
        }
        "invert" -> for (k in src.indices) {
            val c = src[k]
            out[k] = (c and 0xFF000000.toInt()) or intArrayOf(16, 8, 0).fold(0) { o, s -> o or ((ch(c, s) + (255 - 2 * ch(c, s)) * fx.amount).roundToInt() shl s) }
        }
        "chromatic" -> {
            // red pulled one way, blue the other: the colour fringe of a cheap lens
            val d = maxOf(1, (fx.amount * 0.012f * short).roundToInt())
            for (y in 0 until bh) for (x in 0 until bw) {
                val r = at(x + d, y); val g = src[y * bw + x]; val b = at(x - d, y)
                val a = maxOf(r ushr 24, g ushr 24, b ushr 24)
                out[y * bw + x] = (a shl 24) or (r and 0xFF0000) or (g and 0xFF00) or (b and 0xFF)
            }
        }
        "motion_blur" -> {
            // a sideways smear, as of something moving fast
            val len = maxOf(1, (fx.amount * 0.04f * short).roundToInt())
            for (y in 0 until bh) for (x in 0 until bw) {
                var a = 0; var r = 0; var g = 0; var b = 0
                for (dx in -len..len) { val c = at(x + dx, y); val al = c ushr 24; a += al; r += ch(c, 16) * al; g += ch(c, 8) * al; b += ch(c, 0) * al }
                val n = 2 * len + 1
                out[y * bw + x] = if (a == 0) 0 else ((a / n) shl 24) or ((r / a) shl 16) or ((g / a) shl 8) or (b / a)
            }
        }
        "halftone", "tone_lines" -> {
            // screentone: the layer's shading becomes black dots (45° screen) or lines, as big as it is dark
            val cell = maxOf(3f, (0.004f + fx.amount * 0.02f) * short)
            fun dark(c: Int) = (1 - (0.3f * ch(c, 16) + 0.59f * ch(c, 8) + 0.11f * ch(c, 0)) / 255f) * (c ushr 24) / 255f
            val r2 = 0.70710677f
            for (y in 0 until bh) for (x in 0 until bw) {
                val cover = if (fx.type == "halftone") {
                    val (u, v) = (x + y) * r2 to (x - y) * r2
                    val (cu, cv) = (kotlin.math.floor(u / cell) + 0.5f) * cell to (kotlin.math.floor(v / cell) + 0.5f) * cell
                    val d = dark(at(((cu + cv) * r2).roundToInt(), ((cu - cv) * r2).roundToInt()))
                    val rad = cell * kotlin.math.sqrt(d / Math.PI.toFloat())
                    (rad - hypot(u - cu, v - cv) + 0.5f).coerceIn(0f, 1f)
                } else {
                    val d = dark(src[y * bw + x])
                    (d * cell / 2 - kotlin.math.abs((y % cell) - cell / 2) + 0.5f).coerceIn(0f, 1f)
                }
                out[y * bw + x] = (cover * 255).roundToInt() shl 24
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
