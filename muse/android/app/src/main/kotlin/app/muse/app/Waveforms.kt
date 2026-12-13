package app.muse.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import app.muse.core.Asset
import app.muse.core.AssetStore
import app.muse.core.PeakBuilder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Waveforms of audio and video assets: decoded once to peaks (see [PeakBuilder]) and kept next to the asset file as
 * <file>.peaks (little-endian floats), so the timeline draws them at once next time. Null when the file has no sound or
 * the device cannot decode it.
 */
class Waveforms(private val assets: AssetStore) {
    private val memory = HashMap<String, FloatArray?>()

    fun peaks(a: Asset): FloatArray? = synchronized(memory) { memory[a.id] } ?: run {
        val src = assets.file(a)
        val cache = File(src.path + ".peaks")
        val p = if (cache.exists()) runCatching { read(cache) }.getOrNull() else decode(src)?.also { runCatching { write(cache, it) } }
        synchronized(memory) { memory[a.id] = p }
        p
    }

    private fun decode(f: File): FloatArray? = runCatching {
        val ex = MediaExtractor().apply { setDataSource(f.path) }
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0); codec.start()
            var peaks: PeakBuilder? = null
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var shorts = ShortArray(0)
            try {
                while (true) {
                    if (!inDone) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o >= 0) {
                        if (peaks == null) codec.outputFormat.let { of -> peaks = PeakBuilder(of.getInteger(MediaFormat.KEY_SAMPLE_RATE), of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) }
                        val buf: ByteBuffer = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val n = info.size / 2
                        if (shorts.size < n) shorts = ShortArray(n)
                        buf.asShortBuffer().get(shorts, 0, n)
                        peaks!!.add(shorts, n)
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally { codec.stop(); codec.release() }
            peaks?.result()
        } finally { ex.release() }
    }.getOrNull()

    private fun read(f: File) = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { b -> FloatArray(b.remaining()).also { b.get(it) } }
    private fun write(f: File, p: FloatArray) = f.writeBytes(ByteBuffer.allocate(p.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(p) }.array())
}
