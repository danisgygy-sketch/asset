package app.muse.core

/** Layer blend modes, as painting apps name them; "add" is linear dodge. */
val BLENDS = listOf("normal", "multiply", "screen", "overlay", "darken", "lighten", "color_dodge", "color_burn", "add",
    "soft_light", "hard_light", "difference", "exclusion", "hue", "saturation", "color", "luminosity")
/** cut and fade (a dip through black) join clips end to end; the others overlap the two clips by the clip's transitionMs. */
val TRANSITIONS = listOf("cut", "fade", "dissolve", "wipe_left", "wipe_right", "wipe_up", "wipe_down",
    "push_left", "push_right", "slide_left", "slide_right", "slide_up", "zoom")
val OVERLAP_TRANSITIONS = TRANSITIONS - setOf("cut", "fade")
const val FADE_MS = 400L
const val MIN_TRANSITION_MS = 100L

/**
 * How a clip is drawn during a transition, in shares of the frame: moved by [dx]/[dy], scaled by [scale] around the
 * centre, faded to [alpha], and shown only inside [clip] (left, top, right, bottom of the screen; null = everywhere).
 */
data class Look(val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f, val alpha: Float = 1f, val clip: List<Float>? = null)

/**
 * The outgoing and incoming clips' looks [p] (0..1) through a transition. Drawn as is, the incoming clip goes on top.
 * The export stacks clips on two fixed tracks, so half the time the outgoing one is on top: [incomingOnTop] = false
 * gives looks that, stacked that way, show the same picture.
 */
fun transitionLooks(type: String, p: Float, incomingOnTop: Boolean = true): Pair<Look, Look> {
    val t = p.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    val (out, inc) = when (type) {
        "dissolve" -> Look() to Look(alpha = t)
        "zoom" -> Look(scale = 1 + 0.4f * t) to Look(alpha = t)
        "wipe_right" -> Look() to Look(clip = listOf(0f, 0f, t, 1f))
        "wipe_left" -> Look() to Look(clip = listOf(1 - t, 0f, 1f, 1f))
        "wipe_down" -> Look() to Look(clip = listOf(0f, 0f, 1f, t))
        "wipe_up" -> Look() to Look(clip = listOf(0f, 1 - t, 1f, 1f))
        "push_left" -> Look(dx = -t) to Look(dx = 1 - t)
        "push_right" -> Look(dx = t) to Look(dx = t - 1)
        "slide_left" -> Look() to Look(dx = 1 - t)
        "slide_right" -> Look() to Look(dx = t - 1)
        "slide_up" -> Look() to Look(dy = 1 - t)
        else -> Look() to Look()
    }
    if (incomingOnTop) return out to inc
    // the outgoing clip is on top: it must give way where the incoming one would have covered it
    if (inc.alpha < 1f) return out.copy(alpha = 1 - inc.alpha) to inc.copy(alpha = 1f)
    val c = inc.clip ?: listOf(0f, 0f, 1f, 1f)
    val r = listOf(maxOf(c[0], inc.dx), maxOf(c[1], inc.dy), minOf(c[2], 1 + inc.dx), minOf(c[3], 1 + inc.dy)) // where the incoming clip shows
    val rest = when {
        r[0] <= 0f && r[2] >= 1f -> if (r[1] <= 0f) listOf(0f, r[3], 1f, 1f) else listOf(0f, 0f, 1f, r[1])
        r[0] <= 0f -> listOf(r[2], 0f, 1f, 1f)
        else -> listOf(0f, 0f, r[0], 1f)
    }
    return out.copy(clip = rest) to inc
}

/**
 * A 4×5 row-major color matrix (offsets in 0..1 units) for [adjust], dimmed towards black by [fade] (1 = no dimming);
 * null when it would change nothing. The renderer and the video export both use it, so they agree.
 */
fun colorMatrix(adjust: Adjust?, fade: Float = 1f): FloatArray? {
    if ((adjust == null || adjust == Adjust()) && fade >= 1f) return null
    val a = adjust ?: Adjust()
    val s = 1 + a.saturation
    val c = 1 + a.contrast
    val lum = floatArrayOf(0.2126f, 0.7152f, 0.0722f)
    val offset = fade * (0.5f * (1 - c) + a.brightness)
    // hue turns colours around the grey axis (the SVG hueRotate matrix), then saturation and contrast apply
    val (cos, sin) = Math.toRadians(a.hue.toDouble()).let { kotlin.math.cos(it).toFloat() to kotlin.math.sin(it).toFloat() }
    val hue = floatArrayOf(
        0.213f + cos * 0.787f - sin * 0.213f, 0.715f - cos * 0.715f - sin * 0.715f, 0.072f - cos * 0.072f + sin * 0.928f,
        0.213f - cos * 0.213f + sin * 0.143f, 0.715f + cos * 0.285f + sin * 0.140f, 0.072f - cos * 0.072f - sin * 0.283f,
        0.213f - cos * 0.213f - sin * 0.787f, 0.715f - cos * 0.715f + sin * 0.715f, 0.072f + cos * 0.928f + sin * 0.072f,
    )
    val m = FloatArray(20)
    for (row in 0..2) {
        for (col in 0..2) m[row * 5 + col] = fade * c * (0..2).sumOf { k -> (((1 - s) * lum[k] + if (row == k) s else 0f) * hue[k * 3 + col]).toDouble() }.toFloat()
        m[row * 5 + 4] = offset
    }
    m[18] = 1f
    val look = a.look ?: return m
    // the look goes over the adjustment, mixed in by its amount (identity at 0)
    val l = lookMatrix(look).copyOf(15).let { lm -> FloatArray(15) { k -> val id = if (k % 5 == k / 5) 1f else 0f; id + (lm[k] - id) * a.lookAmount } }
    val out = m.copyOf()
    for (r in 0..2) {
        for (c in 0..3) out[r * 5 + c] = (0..2).sumOf { k -> (l[r * 5 + k] * m[k * 5 + c]).toDouble() }.toFloat() + if (c == 3) l[r * 5 + 3] else 0f
        out[r * 5 + 4] = (0..2).sumOf { k -> (l[r * 5 + k] * m[k * 5 + 4]).toDouble() }.toFloat() + l[r * 5 + 4] * fade
    }
    return out
}

/** How bright clip [index] is [localMs] into it: dips to 0 at a fade joint (into this clip or into the next). */
fun VideoProject.fadeAt(index: Int, localMs: Long): Float {
    val clip = clips[index]
    val half = minOf(FADE_MS, clip.lengthMs / 2).coerceAtLeast(1)
    val fadeIn = if (index > 0 && clip.transition == "fade") (localMs.toFloat() / half).coerceIn(0f, 1f) else 1f
    val fadeOut = if (clips.getOrNull(index + 1)?.transition == "fade") ((clip.lengthMs - localMs).toFloat() / half).coerceIn(0f, 1f) else 1f
    return minOf(fadeIn, fadeOut)
}

/**
 * Clip [i]'s look at timeline [ms] for the export, where clips alternate between two tracks: its side of the
 * transition into it or out of it, given whether its track is drawn on top ([onTop]); plain otherwise.
 */
fun VideoProject.clipLookAt(i: Int, ms: Long, onTop: Boolean): Look {
    val starts = clipStarts()
    val into = overlapMs(i)
    if (into > 0 && ms - starts[i] in 0 until into) return transitionLooks(clips[i].transition, (ms - starts[i]).toFloat() / into, onTop).second
    val next = overlapMs(i + 1)
    if (next > 0 && ms - starts[i + 1] in 0 until next) return transitionLooks(clips[i + 1].transition, (ms - starts[i + 1]).toFloat() / next, !onTop).first
    return Look()
}
