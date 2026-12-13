package app.muse.core

/** The gain at [ms] into the clip: its volume (or volume keys), times the fade in and out. */
fun AudioClip.gainAt(ms: Long): Float {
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
