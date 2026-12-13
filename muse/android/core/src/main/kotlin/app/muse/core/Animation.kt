package app.muse.core

import kotlin.math.max

/** Easing presets; "bezier" uses the key's own [Keyframe.curve], "hold" jumps at the key. */
val EASINGS = listOf("linear", "ease_in", "ease_out", "ease_in_out", "ease_in_cubic", "ease_out_cubic", "ease_in_out_cubic",
    "back_in", "back_out", "bounce", "elastic", "hold", "bezier")
/** Presets: entrances and exits, camera moves across the whole window, and short hits (see [HITS]). */
val ANIMATIONS = listOf("fade_in", "fade_out", "slide_up", "pop", "spin_in", "zoom_in", "zoom_out", "pan_left", "pan_right", "pulse", "shake", "flash")
/** Hits last durationMs from a moment (a beat): they can be stamped at every marker. */
val HITS = setOf("pulse", "shake", "flash")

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
    return Keyframe(ms, lerp(a.dx, b.dx, t), lerp(a.dy, b.dy, t), lerp(a.scale, b.scale, t), lerp(a.rotation, b.rotation, t), lerp(a.opacity, b.opacity, t),
        flash = lerp(a.flash, b.flash, t))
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

/**
 * Keys for a preset, merged into [keys] (a preset's keys replace keys at the same time). Moves span the window; a hit
 * starts at [at] and settles back to what the keys showed there, so hits stamped on beats stack on top of a zoom.
 */
fun animationKeys(preset: String, keys: List<Keyframe>, windowMs: Long, durationMs: Long, canvasHeight: Int, canvasWidth: Int = canvasHeight, at: Long = 0): List<Keyframe> {
    val d = durationMs.coerceAtMost(windowMs)
    val end = windowMs - 1
    val pan = canvasWidth * 0.08f
    val add = when (preset) {
        "fade_in" -> listOf(Keyframe(0, opacity = 0f), Keyframe(d, easing = "ease_out"))
        "fade_out" -> listOf(Keyframe(end - d), Keyframe(end, opacity = 0f, easing = "ease_in"))
        "slide_up" -> listOf(Keyframe(0, dy = canvasHeight * 0.08f, opacity = 0f), Keyframe(d, easing = "ease_out"))
        "pop" -> listOf(Keyframe(0, scale = 0.6f, opacity = 0f), Keyframe(d * 7 / 10, scale = 1.08f, easing = "ease_out"), Keyframe(d, easing = "ease_in_out"))
        "spin_in" -> listOf(Keyframe(0, scale = 0.3f, rotation = -180f, opacity = 0f), Keyframe(d, easing = "ease_out_cubic"))
        "zoom_in" -> listOf(Keyframe(0), Keyframe(end, scale = 1.25f, easing = "ease_in_out"))
        "zoom_out" -> listOf(Keyframe(0, scale = 1.25f), Keyframe(end, easing = "ease_in_out"))
        "pan_left" -> listOf(Keyframe(0, dx = pan, scale = 1.2f), Keyframe(end, dx = -pan, scale = 1.2f, easing = "ease_in_out"))
        "pan_right" -> listOf(Keyframe(0, dx = -pan, scale = 1.2f), Keyframe(end, dx = pan, scale = 1.2f, easing = "ease_in_out"))
        in HITS -> {
            val base = keyAt(keys, at) ?: Keyframe(at)
            val e = (at + d).coerceAtMost(end)
            fun k(t: Long, easing: String = "linear", f: (Keyframe) -> Keyframe = { it }) = f(base.copy(atMs = t, easing = easing, curve = null))
            // the key just before holds the look until the beat, so the hit lands at once instead of ramping in
            listOfNotNull(if (at > 0) k(at - 1) else null) + when (preset) {
                "pulse" -> listOf(k(at) { it.copy(scale = it.scale * 1.18f) }, k(e, "ease_out_cubic"))
                "flash" -> listOf(k(at) { it.copy(flash = 0.85f) }, k(e, "ease_out"))
                else -> (0..5).map { j -> // shake: six jolts that die away
                    val fade = 1 - j / 6f; val sx = if (j % 2 == 0) 1 else -1; val sy = if (j % 3 == 0) -1 else 1
                    k(at + (e - at) * j / 6) { it.copy(dx = it.dx + sx * pan * 0.4f * fade, dy = it.dy + sy * pan * 0.25f * fade, rotation = it.rotation + sx * 2f * fade) }
                } + k(e, "ease_out")
            }
        }
        else -> error(preset)
    }
    return (keys.filter { k -> add.none { it.atMs == k.atMs } } + add).sortedBy { it.atMs }
}

/** How the main track is moved and lit [ms] into the video: the clip at that moment's camera keys. */
fun VideoProject.cameraAt(ms: Long): Keyframe? {
    val i = clipIndexAt(ms).takeIf { it >= 0 } ?: return null
    return keyAt(clips[i].keys, ms - clipStarts()[i])
}
