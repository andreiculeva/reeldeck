package io.github.andreiculeva.reeldeck.visual.media

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The decoded track as 16-bit stereo on disk. Analysis, preview and export all count samples in
 * this one file, so they cannot drift apart the way seeking in a compressed file can.
 */
class Pcm(val file: File, val rate: Int, val frames: Long) {
    val duration: Float get() = (frames.toDouble() / rate).toFloat()
    fun open() = Reader()

    inner class Reader : Closeable {
        private val raf = RandomAccessFile(file, "r")

        /** Fills [out] from [frame]; anything outside the track is silence. */
        fun read(frame: Long, out: ByteArray, count: Int) {
            java.util.Arrays.fill(out, 0, count * 4, 0)
            if (frame >= frames || frame < 0) return
            raf.seek(frame * 4)
            val want = minOf(count.toLong(), frames - frame).toInt() * 4
            var got = 0
            while (got < want) { val n = raf.read(out, got, want - got); if (n < 0) break; got += n }
        }

        override fun close() = raf.close()
    }
}

/** Turns decoder blocks into 16-bit stereo at 48 kHz or less, plus mono for the analyser. */
class PcmWriter(private val file: File) : Closeable {
    private val out = BufferedOutputStream(FileOutputStream(file), 1 shl 18)
    private var bytes = ByteArray(0)
    private var inRate = 0
    private var left: Decimator? = null
    private var right: Decimator? = null
    private var l = FloatArray(0)
    private var r = FloatArray(0)
    var mono = FloatArray(0)
        private set
    var rate = 0
        private set
    var frames = 0L
        private set

    /** Returns how many frames were written; the mono mix is in [mono]. */
    fun write(x: FloatArray, count: Int, channels: Int, sampleRate: Int): Int {
        if (inRate == 0) {
            inRate = sampleRate
            var factor = 1
            while (sampleRate / factor > 48000) factor++
            // Keep whole-number ratios: 96 to 48, 88.2 to 44.1, 192 to 48
            rate = sampleRate / factor
            if (factor > 1) { left = Decimator(factor); right = Decimator(factor) }
        }
        if (l.size < count) { l = FloatArray(count); r = FloatArray(count) }
        when {
            channels <= 1 -> for (i in 0 until count) { l[i] = x[i]; r[i] = x[i] }
            channels == 2 -> for (i in 0 until count) { l[i] = x[i * 2]; r[i] = x[i * 2 + 1] }
            else -> for (i in 0 until count) {
                // Surround: front pair plus the centre
                val c = x[i * channels + 2] * 0.7071f
                l[i] = (x[i * channels] + c) * 0.7071f
                r[i] = (x[i * channels + 1] + c) * 0.7071f
            }
        }
        val n = left?.run(l, count) ?: count
        right?.run(r, count)
        if (mono.size < n) mono = FloatArray(n)
        if (bytes.size < n * 4) bytes = ByteArray(n * 4)
        for (i in 0 until n) {
            mono[i] = (l[i] + r[i]) * 0.5f
            val a = (l[i] * 32767f).toInt().coerceIn(-32768, 32767)
            val b = (r[i] * 32767f).toInt().coerceIn(-32768, 32767)
            bytes[i * 4] = a.toByte(); bytes[i * 4 + 1] = (a shr 8).toByte()
            bytes[i * 4 + 2] = b.toByte(); bytes[i * 4 + 3] = (b shr 8).toByte()
        }
        out.write(bytes, 0, n * 4)
        frames += n
        return n
    }

    fun finish(): Pcm { out.close(); return Pcm(file, rate, frames) }
    override fun close() { runCatching { out.close() } }
}

/** Low-pass filter and downsampler for hi-res files. Works in place. */
private class Decimator(private val factor: Int) {
    private val taps = 32 * factor + 1
    private val h = FloatArray(taps).also { h ->
        val fc = 0.45 / factor
        var sum = 0.0
        for (i in h.indices) {
            val x = i - (taps - 1) / 2.0
            val s = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
            val w = 0.42 - 0.5 * cos(2 * PI * i / (taps - 1)) + 0.08 * cos(4 * PI * i / (taps - 1))
            h[i] = (s * w).toFloat()
            sum += h[i]
        }
        for (i in h.indices) h[i] = (h[i] / sum).toFloat()
    }
    // Start half a filter in, so that the output is not delayed
    private val hist = FloatArray(taps)
    private var pos = 0
    private var skip = (taps - 1) / 2
    private var phase = 0

    fun run(x: FloatArray, count: Int): Int {
        var n = 0
        for (i in 0 until count) {
            hist[pos] = x[i]
            pos = (pos + 1) % taps
            if (skip > 0) { skip--; continue }
            if (phase == 0) {
                var s = 0f
                var k = pos
                for (t in 0 until taps) { s += hist[k] * h[t]; if (++k == taps) k = 0 }
                x[n++] = s
            }
            phase = (phase + 1) % factor
        }
        return n
    }
}
