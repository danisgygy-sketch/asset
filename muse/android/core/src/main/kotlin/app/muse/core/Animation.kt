package app.muse.core

import kotlin.math.max

/** Easing presets; "bezier" uses the key's own [Keyframe.curve], "hold" jumps at the key. */
val EASINGS = listOf("linear", "ease_in", "ease_out", "ease_in_out", "ease_in_cubic", "ease_out_cubic", "ease_in_out_cubic",
    "back_in", "back_out", "bounce", "elastic", "hold", "bezier")
val ANIMATIONS = listOf("fade_in", "fade_out", "slide_up", "pop")

/** [t] (0..1 of the way between two keys) shaped by [kind]; [curve] is x1, y1, x2, y2 of a CSS-style cubic Bézier. */
fun ease(kind: String, t: Float, curve: List<Float>? = null): Float = when (kind) {
    "ease_in" -> t * t
    "ease_out" -> 1 - (1 - t) * (1 - t)
    "ease_in_out" -> t * t * (3 - 2 * t)
    "ease_in_cubic" -> t * t * t
    "ease_out_cubic" -> 1 - (1 - t) * (1 - t) * (1 - t)
    "ease_in_out_cubic" -> if (t < 0.5f) 4 * t * t * t else 1 - (-2 * t + 2).let { it * it * it } / 2
    "back_in" -> 2.70158f * t * t * t - 1.70158f * t * t
    "back_out" -> (t - 1).let { 1 + 2.70158f * it * it * it + 1.70158f * it * it }
    "bounce" -> bounce(t)
    "elastic" -> if (t <= 0f || t >= 1f) t else (Math.pow(2.0, -10.0 * t) * kotlin.math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1).toFloat()
    "hold" -> if (t >= 1f) 1f else 0f
    "bezier" -> curve?.let { (x1, y1, x2, y2) -> cubicBezier(x1, y1, x2, y2, t) } ?: t
    else -> t
}

private fun bounce(t: Float): Float {
    val (n, d) = 7.5625f to 2.75f
    return when {
        t < 1 / d -> n * t * t
        t < 2 / d -> (t - 1.5f / d).let { n * it * it + 0.75f }
        t < 2.5 / d -> (t - 2.25f / d).let { n * it * it + 0.9375f }
        else -> (t - 2.625f / d).let { n * it * it + 0.984375f }
    }
}

/** y of the Bézier (0,0) (x1,y1) (x2,y2) (1,1) where its x is [x] (x1, x2 in 0..1, so x only grows). */
fun cubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, x: Float): Float {
    fun b(a: Float, c: Float, s: Float) = 3 * a * s * (1 - s) * (1 - s) + 3 * c * s * s * (1 - s) + s * s * s
    var lo = 0f; var hi = 1f; var s = x
    repeat(30) { // bisection: always converges, plenty precise for an animation step
        if (b(x1, x2, s) < x) lo = s else hi = s
        s = (lo + hi) / 2
    }
    return b(y1, y2, s)
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The key in effect [ms] after the overlay appears: held before the first and after the last key, eased in between. */
fun keyAt(keys: List<Keyframe>, ms: Long): Keyframe? {
    if (keys.isEmpty()) return null
    if (ms <= keys.first().atMs) return keys.first()
    if (ms >= keys.last().atMs) return keys.last()
    val i = keys.indexOfLast { it.atMs <= ms }
    val (a, b) = keys[i] to keys[i + 1]
    val t = ease(b.easing, (ms - a.atMs).toFloat() / (b.atMs - a.atMs), b.curve)
    return Keyframe(ms, lerp(a.dx, b.dx, t), lerp(a.dy, b.dy, t), lerp(a.scale, b.scale, t), lerp(a.rotation, b.rotation, t), lerp(a.opacity, b.opacity, t))
}

/** When overlay [id] is shown: its timing, or the whole video. */
fun VideoProject.window(id: String) = timing[id] ?: TimeRange(0, max(durationMs, 1))

/** [l] as it looks at timeline position [ms]; the same layer when it has no keyframes. */
fun VideoProject.animated(l: DesignLayer, ms: Long): DesignLayer {
    val k = keyAt(keyframes[l.id].orEmpty(), ms - window(l.id).startMs) ?: return l
    val w = l.width * k.scale
    val h = l.height * k.scale
    val n = l.withCommon(x = l.x + k.dx - (w - l.width) / 2, y = l.y + k.dy - (h - l.height) / 2, width = w, height = h,
        rotation = l.rotation + k.rotation, opacity = (l.opacity * k.opacity).coerceIn(0f, 1f))
    return if (n is TextLayer) n.copy(fontSize = n.fontSize * k.scale) else n
}

/** Keys for a preset over [durationMs], merged into [keys]: a preset's keys replace keys at the same time. */
fun animationKeys(preset: String, keys: List<Keyframe>, windowMs: Long, durationMs: Long, canvasHeight: Int): List<Keyframe> {
    val d = durationMs.coerceAtMost(windowMs)
    val end = windowMs - 1
    val add = when (preset) {
        "fade_in" -> listOf(Keyframe(0, opacity = 0f), Keyframe(d, easing = "ease_out"))
        "fade_out" -> listOf(Keyframe(end - d), Keyframe(end, opacity = 0f, easing = "ease_in"))
        "slide_up" -> listOf(Keyframe(0, dy = canvasHeight * 0.08f, opacity = 0f), Keyframe(d, easing = "ease_out"))
        "pop" -> listOf(Keyframe(0, scale = 0.6f, opacity = 0f), Keyframe(d * 7 / 10, scale = 1.08f, easing = "ease_out"), Keyframe(d, easing = "ease_in_out"))
        else -> error(preset)
    }
    return (keys.filter { k -> add.none { it.atMs == k.atMs } } + add).sortedBy { it.atMs }
}
