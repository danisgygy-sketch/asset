package app.muse.core

/** Every edit point on the timeline: the start, clip edges, overlay and audio edges, and markers; [exclude] leaves one item's own edges out. */
fun VideoProject.editPoints(exclude: String? = null): List<Long> {
    val starts = clipStarts()
    return (listOf(0L, durationMs) + clips.indices.flatMap { listOf(starts[it], starts[it] + clips[it].lengthMs) } +
        layers.filter { it.id != exclude }.flatMap { l -> timing[l.id]?.let { listOf(it.startMs, it.endMs) } ?: emptyList() } +
        audio.filter { it.id != exclude }.flatMap { listOf(it.startMs, it.startMs + it.lengthMs) } +
        markers.filter { it.id != exclude }.map { it.atMs }).distinct().sorted()
}

/** Magnetic snapping: the edit point nearest [ms] within [range] ms, or null. */
fun VideoProject.snap(ms: Long, range: Long, exclude: String? = null): Long? =
    editPoints(exclude).minByOrNull { kotlin.math.abs(it - ms) }?.takeIf { kotlin.math.abs(it - ms) <= range }

/**
 * Ripple: everything on the overlay and audio tracks, and every marker, that starts at or after [fromMs] moves by [deltaMs],
 * so it stays with the footage it belonged to. Nothing moves to before [fromMs] + [deltaMs] (a removed stretch closes up).
 * Overlays with no timing span the whole video and stay as they are.
 */
fun VideoProject.rippled(fromMs: Long, deltaMs: Long): VideoProject {
    if (deltaMs == 0L) return this
    val floor = maxOf(0L, fromMs + minOf(deltaMs, 0L))
    fun at(t: Long) = if (t >= fromMs) maxOf(floor, t + deltaMs) else t
    return copy(
        timing = timing.mapValues { (_, r) -> if (r.startMs >= fromMs) at(r.startMs).let { s -> TimeRange(s, s + (r.endMs - r.startMs)) } else r },
        audio = audio.map { if (it.startMs >= fromMs) it.copy(startMs = at(it.startMs)) else it },
        markers = markers.map { if (it.atMs >= fromMs) it.copy(atMs = at(it.atMs)) else it }.sortedBy { it.atMs },
    )
}

/** Closes the gaps on the audio track: each clip ([only], or all) starts where the one before it ends, or at 0. Overlaps (crossfades) stay. */
fun VideoProject.audioGapsClosed(only: String? = null): VideoProject {
    var end = 0L
    val packed = audio.sortedBy { it.startMs }.map { c ->
        val n = if ((only == null || c.id == only) && c.startMs > end) c.copy(startMs = end) else c
        end = maxOf(end, n.startMs + n.lengthMs); n
    }.associateBy { it.id }
    return copy(audio = audio.map { packed[it.id]!! })
}
