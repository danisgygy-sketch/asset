package app.muse.core

/** The gain at [ms] into the clip: its volume (or volume keys), times the fade in and out. */
fun Loudness.gainAt(ms: Long): Float {
    val k = volumeKeys
    val v = when {
        k.isEmpty() -> volume
        ms <= k.first().atMs -> k.first().volume
        ms >= k.last().atMs -> k.last().volume
        else -> k.zipWithNext().first { (a, b) -> ms < b.atMs }.let { (a, b) -> a.volume + (b.volume - a.volume) * (ms - a.atMs) / (b.atMs - a.atMs).toFloat() }
    }
    val fin = if (fadeInMs > 0) (ms.toFloat() / fadeInMs).coerceIn(0f, 1f) else 1f
    val fout = if (fadeOutMs > 0) ((lengthMs - ms).toFloat() / fadeOutMs).coerceIn(0f, 1f) else 1f
    return v * fin * fout
}

fun VideoProject.audioTrack(i: Int) = audioTracks.getOrNull(i) ?: AudioTrack()

const val DUCK_RAMP_MS = 300L

/** Where clips on unmuted voice lanes play: (start, end) on the timeline. */
fun VideoProject.voiceSpans(): List<LongArray> = audio.filter { c -> audioTrack(c.track).let { it.voice && !it.muted } }.map { longArrayOf(it.startMs, it.startMs + it.lengthMs) }

/**
 * Lane [i]'s gain at [atMs] on the timeline: its volume, mute and solo, and ducking that ramps in and out around voice
 * clips. Audio calls this per sample, so it passes [voices] worked out once.
 */
fun VideoProject.trackGain(i: Int, atMs: Long, voices: List<LongArray> = voiceSpans()): Float {
    val t = audioTrack(i)
    if (t.muted || (audioTracks.any { it.solo } && !t.solo)) return 0f
    if (t.duck <= 0f || t.voice) return t.volume
    // 0 inside a voice clip, growing to DUCK_RAMP_MS away from the nearest one
    var away = Long.MAX_VALUE
    for (v in voices) away = minOf(away, maxOf(0L, v[0] - atMs, atMs - v[1]))
    if (away == Long.MAX_VALUE) return t.volume
    return t.volume * (1f - t.duck * (1f - away.toFloat() / DUCK_RAMP_MS).coerceIn(0f, 1f))
}

/** Whether lane [i] plays at an unchanging gain (so no per-sample envelope is needed). */
fun VideoProject.trackSteady(i: Int) = audioTrack(i).let { it.duck <= 0f || it.voice || it.muted } || audio.none { c -> audioTrack(c.track).voice }

/**
 * Builds a waveform: the loudest sample (0–1) of every 1/[perSecond] s of 16-bit PCM fed to [add], all channels together.
 * The app decodes the audio in pieces and feeds each piece as it comes.
 */
class PeakBuilder(sampleRate: Int, private val channels: Int, perSecond: Int = PEAKS_PER_SECOND) {
    private val bucket = maxOf(1, sampleRate / perSecond) * channels
    private val out = ArrayList<Float>()
    private var max = 0
    private var n = 0
    fun add(samples: ShortArray, count: Int = samples.size) {
        for (i in 0 until count) {
            val v = kotlin.math.abs(samples[i].toInt())
            if (v > max) max = v
            if (++n == bucket) { out += minOf(1f, max / 32767f); max = 0; n = 0 }
        }
    }
    fun result(): FloatArray = (if (n > 0) out + minOf(1f, max / 32767f) else out).toFloatArray()
}

const val PEAKS_PER_SECOND = 50

/**
 * Beat times in ms from a waveform's [peaks] ([PEAKS_PER_SECOND] a second): onsets where the level jumps well above the
 * jumps around it (a second either side), at least 250 ms apart. [sensitivity] 0..1: higher finds softer beats.
 * shortcut: level jumps only (no spectral flux), fine for drum-led music; use FFT bands if quiet intros miss beats.
 */
fun detectBeats(peaks: FloatArray, sensitivity: Float = 0.5f): List<Long> {
    val n = peaks.size
    val rise = FloatArray(n) { i -> maxOf(0f, peaks[i] - maxOf(peaks.getOrElse(i - 1) { 0f }, peaks.getOrElse(i - 2) { 0f })) }
    val w = PEAKS_PER_SECOND
    val step = 1000L / PEAKS_PER_SECOND
    val k = 1.2f + (1 - sensitivity.coerceIn(0f, 1f)) * 2.3f
    val out = ArrayList<Long>()
    var sum = 0.0
    // running sum over the window [i - w, i + w]
    for (j in 0..minOf(w, n - 1)) sum += rise[j]
    for (i in 0 until n) {
        if (i > 0) { if (i + w < n) sum += rise[i + w]; if (i - w - 1 >= 0) sum -= rise[i - w - 1] }
        val mean = sum / (minOf(n - 1, i + w) - maxOf(0, i - w) + 1)
        val r = rise[i]
        if (r < 0.04f || r <= mean * k) continue
        if ((maxOf(0, i - 2)..minOf(n - 1, i + 2)).any { it != i && rise[it] > r }) continue
        val t = i * step
        if (out.isNotEmpty() && t - out.last() < 250) continue
        out += t
    }
    return out
}
