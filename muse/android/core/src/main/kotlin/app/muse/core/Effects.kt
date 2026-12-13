package app.muse.core

val BLENDS = listOf("normal", "multiply", "screen", "overlay")
val TRANSITIONS = listOf("cut", "fade")
const val FADE_MS = 400L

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
    return m
}

/** How bright clip [index] is [localMs] into it: dips to 0 at a fade joint (into this clip or into the next). */
fun VideoProject.fadeAt(index: Int, localMs: Long): Float {
    val clip = clips[index]
    val half = minOf(FADE_MS, clip.lengthMs / 2).coerceAtLeast(1)
    val fadeIn = if (index > 0 && clip.transition == "fade") (localMs.toFloat() / half).coerceIn(0f, 1f) else 1f
    val fadeOut = if (clips.getOrNull(index + 1)?.transition == "fade") ((clip.lengthMs - localMs).toFloat() / half).coerceIn(0f, 1f) else 1f
    return minOf(fadeIn, fadeOut)
}
