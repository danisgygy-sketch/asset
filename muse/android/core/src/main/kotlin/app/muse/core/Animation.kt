package app.muse.core

import kotlin.math.max

val EASINGS = listOf("linear", "ease_in", "ease_out", "ease_in_out")
val ANIMATIONS = listOf("fade_in", "fade_out", "slide_up", "pop")

private fun ease(kind: String, t: Float) = when (kind) {
    "ease_in" -> t * t
    "ease_out" -> 1 - (1 - t) * (1 - t)
    "ease_in_out" -> t * t * (3 - 2 * t)
    else -> t
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The key in effect [ms] after the overlay appears: held before the first and after the last key, eased in between. */
fun keyAt(keys: List<Keyframe>, ms: Long): Keyframe? {
    if (keys.isEmpty()) return null
    if (ms <= keys.first().atMs) return keys.first()
    if (ms >= keys.last().atMs) return keys.last()
    val i = keys.indexOfLast { it.atMs <= ms }
    val (a, b) = keys[i] to keys[i + 1]
    val t = ease(b.easing, (ms - a.atMs).toFloat() / (b.atMs - a.atMs))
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
