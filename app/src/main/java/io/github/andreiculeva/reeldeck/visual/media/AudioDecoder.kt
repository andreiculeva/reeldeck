package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads any audio (or the sound of any video) the phone can decode, start to finish. */
class AudioDecoder(context: Context, uri: Uri) : Closeable {
    class Unreadable(message: String, cause: Throwable? = null) : Exception(message, cause)

    private val extractor: MediaExtractor
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var encoding = AudioFormat.ENCODING_PCM_16BIT

    /** From the file header; zero if it does not say. */
    val durationUs: Long
    var sampleRate = 0
        private set
    var channels = 0
        private set

    /** Interleaved samples of the block returned by [next]. */
    var samples = FloatArray(0)
        private set
    private var shorts = ShortArray(0)

    init {
        extractor = open(context, uri)
        var index = -1
        for (i in 0 until extractor.trackCount) {
            if (extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) { index = i; break }
        }
        if (index < 0) { extractor.release(); throw Unreadable("no audio") }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        readFormat(format)
        var c: MediaCodec? = null
        try {
            c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            c.configure(format, null, null, 0)
            c.start()
        } catch (e: Exception) {
            c?.release()
            extractor.release()
            throw Unreadable("decoder", e)
        }
        codec = c
    }

    /** Asks twice, the second time by handing the file over directly: Android's media service sometimes restarts. */
    private fun open(context: Context, uri: Uri): MediaExtractor {
        var first = MediaExtractor()
        try {
            first.setDataSource(context, uri, null)
            return first
        } catch (e: Exception) {
            first.release()
            Log.w("Reeldeck", "Opening $uri failed, trying again", e)
        }
        Thread.sleep(500)
        first = MediaExtractor()
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")!!.use { fd ->
                if (fd.declaredLength < 0) first.setDataSource(fd.fileDescriptor) else first.setDataSource(fd.fileDescriptor, fd.startOffset, fd.declaredLength)
            }
            return first
        } catch (e: Exception) {
            first.release()
            throw Unreadable("open", e)
        }
    }

    private fun readFormat(f: MediaFormat) {
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
    }

    /** Decodes the next block into [samples]. Returns the number of frames, or -1 at the end. */
    fun next(): Int {
        var idle = 0
        while (!outputDone) {
            // Hand over all there is room for, so that the decoder can work ahead
            while (!inputDone) {
                val i = codec.dequeueInputBuffer(0)
                if (i < 0) break
                val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                if (n < 0) {
                    codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
            val o = codec.dequeueOutputBuffer(info, 10_000)
            when {
                o >= 0 -> {
                    idle = 0
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    val frames = if (info.size > 0) convert(codec.getOutputBuffer(o)!!) else 0
                    codec.releaseOutputBuffer(o, false)
                    if (frames > 0) return frames
                }
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> readFormat(codec.outputFormat)
                else -> if (++idle > 1500) throw Unreadable("stalled")
            }
        }
        return -1
    }

    private fun convert(b: ByteBuffer): Int {
        b.position(info.offset)
        b.limit(info.offset + info.size)
        b.order(ByteOrder.LITTLE_ENDIAN)
        val width = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT, 22 /* 32 bit */ -> 4
            21 /* 24 bit packed */ -> 3
            else -> 2
        }
        val n = info.size / width
        if (samples.size < n) samples = FloatArray(n)
        when {
            width == 1 -> for (i in 0 until n) samples[i] = ((b.get().toInt() and 255) - 128) / 128f
            width == 2 -> {
                if (shorts.size < n) shorts = ShortArray(n)
                b.asShortBuffer().get(shorts, 0, n)
                for (i in 0 until n) samples[i] = shorts[i] / 32768f
            }
            width == 3 -> for (i in 0 until n) {
                val v = (b.get().toInt() and 255) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() shl 16)
                samples[i] = v / 8388608f
            }
            encoding == AudioFormat.ENCODING_PCM_FLOAT -> { val s = b.asFloatBuffer(); for (i in 0 until n) samples[i] = s.get(i) }
            else -> { val s = b.asIntBuffer(); for (i in 0 until n) samples[i] = s.get(i) / 2147483648f }
        }
        return n / maxOf(1, channels)
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
    }
}
