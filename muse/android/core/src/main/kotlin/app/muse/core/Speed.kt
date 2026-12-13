package app.muse.core

import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/** One point of a speed curve: at [at] (0 = start, 1 = end of the source part) play at [speed] (1 = normal). */
@Serializable
data class SpeedKey(val at: Float, val speed: Float)

const val MIN_SPEED = 0.1f
const val MAX_SPEED = 10f

/** The curve is played in steps of this much source time, each at one speed (Media3 changes speed in steps too). */
const val SPEED_STEP_MS = 50L

/** Speed curves in the style of phone editors; speeds at evenly spread points. */
val SPEED_CURVES: Map<String, List<SpeedKey>> = listOf(
    "montage" to listOf(1f, 1f, 3f, 3f, 0.5f, 1f),
    "hero" to listOf(1f, 3f, 0.3f, 0.3f, 3f, 1f),
    "bullet" to listOf(3f, 0.25f, 0.25f, 0.25f, 3f),
    "jump_cut" to listOf(1f, 1f, 6f, 1f, 1f),
    "flash_in" to listOf(4f, 4f, 1f, 1f, 1f),
    "flash_out" to listOf(1f, 1f, 1f, 4f, 4f),
).associate { (name, v) -> name to v.mapIndexed { i, s -> SpeedKey(i / (v.size - 1f), s) } }

/** A clip or layer that plays part of a source ([spanMs] long) at a speed. */
interface Timed {
    val speed: Float
    val ramp: List<SpeedKey>?
    val spanMs: Long

    /** Speed at [sourceMs] into the part: the curve at the start of that step, or the constant speed. */
    fun speedAt(sourceMs: Long): Float {
        val r = ramp ?: return speed
        val f = ((sourceMs / SPEED_STEP_MS * SPEED_STEP_MS).toFloat() / spanMs.coerceAtLeast(1)).coerceIn(0f, 1f)
        val i = r.indexOfLast { it.at <= f }.coerceAtLeast(0)
        val a = r[i]; val b = r.getOrNull(i + 1) ?: return a.speed
        return a.speed + (b.speed - a.speed) * ((f - a.at) / (b.at - a.at).coerceAtLeast(1e-6f))
    }

    /** How long the part plays on the timeline. */
    fun playedMs(): Long {
        if (ramp == null) return if (speed == 1f) spanMs else (spanMs / speed).roundToLong().coerceAtLeast(1)
        var t = 0.0
        var s = 0L
        while (s < spanMs) { val step = minOf(SPEED_STEP_MS, spanMs - s); t += step / speedAt(s); s += step }
        return t.roundToLong().coerceAtLeast(1)
    }

    /** Source time (into the part) shown [playedMs] after the part starts on the timeline. */
    fun sourceAt(playedMs: Long): Long {
        if (ramp == null) return (playedMs * speed).roundToLong().coerceIn(0, spanMs)
        var t = 0.0
        var s = 0L
        while (s < spanMs) {
            val step = minOf(SPEED_STEP_MS, spanMs - s)
            val v = speedAt(s)
            if (t + step / v >= playedMs) return (s + (playedMs - t) * v).roundToLong().coerceIn(0, spanMs)
            t += step / v; s += step
        }
        return spanMs
    }
}

/** The part of [ramp] between source fractions [from] and [to], stretched to 0..1 (for splitting a clip). */
fun subRamp(t: Timed, from: Float, to: Float): List<SpeedKey>? = t.ramp?.let {
    val inside = it.filter { k -> k.at > from && k.at < to }.map { k -> SpeedKey((k.at - from) / (to - from), k.speed) }
    fun at(f: Float) = t.speedAt((f * t.spanMs).toLong())
    listOf(SpeedKey(0f, at(from))) + inside + SpeedKey(1f, at(to))
}
