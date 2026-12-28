package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log
import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Budget
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Timeline
import io.github.andreiculeva.reeldeck.visual.gl.EncoderGl
import io.github.andreiculeva.reeldeck.visual.gl.Overlay
import io.github.andreiculeva.reeldeck.visual.gl.VisualEngine
import java.util.concurrent.CancellationException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ExportSpec(
    val pcm: Pcm,
    val analysis: Analysis,
    val look: Look,
    val overlay: Overlay,
    val start: Float,
    val length: Float,
    val width: Int,
    val height: Int,
    val fps: Int,
    val title: String,
    val codec: Codec,
    val bitrate: Int,
    val soundRate: Int,
)

/**
 * Renders every frame, encodes picture and sound, and saves an MP4. The picture is
 * made in parts of some seconds each, so that a part can be made again without losing the others.
 */
class VideoExporter(private val context: Context, item: Shelf.Item, private val spec: ExportSpec) : Job(item) {
    override val seconds get() = spec.length
    private val total = (spec.length * spec.fps).toInt().coerceAtLeast(1)

    override fun run(progress: (Float) -> Unit): ExportResult =
        record(context, this, fileName(spec.title), 0, 2) { film, attempt -> encode(film, attempt > 0, progress) }

    private fun time(frame: Int) = frame * 1_000_000L / spec.fps

    private fun encode(film: Film, plain: Boolean, progress: (Float) -> Unit) {
        // About twenty megabytes each, which wait in memory until it is their turn
        val part = (20e6 * 8 / spec.bitrate).coerceIn(8.0, 40.0).coerceAtMost(maxOf(1.0, spec.length / 6.0))
        val each = (part * spec.fps).toInt().coerceAtLeast(1)
        val count = (total + each - 1) / each
        val sound = Sound(film)
        val budget = Budget(spec.bitrate, 1)
        if (film.parts > 0) budget.resume(film.weight(0), time(minOf(total, film.parts * each)))
        val relay = Relay(this, count, film.parts, 1, { time(minOf(total, (it + 1) * each)) - time(it * each) }) { Painter(each, plain, budget) }
        val length = time(total).toFloat()
        val idle = { progress((relay.done / length).coerceIn(0f, 0.999f)) }
        Log.i("Reeldeck", "Exporting $total frames at ${spec.width} x ${spec.height} in $count parts")
        try {
            relay.run({ i, p ->
                film.setup(0, p.format!!.setup(spec.width, spec.height))
                for (n in 0 until p.count) {
                    sound.upTo(p.time(n) + 500_000, idle)
                    p.packet(n) { data, info -> film.write(0, data, info) }
                }
                film.commit(i + 1)
                item.parts = i + 1
                Log.i("Reeldeck", "Exported ${minOf(total, (i + 1) * each)} of $total frames")
            }, idle)
            sound.upTo(Long.MAX_VALUE, idle)
            film.finish()
            progress(1f)
        } finally {
            sound.close()
        }
    }

    /** Draws and encodes the picture. */
    private inner class Painter(private val each: Int, private val plain: Boolean, private val budget: Budget) : Maker {
        private var gl: EncoderGl? = null
        private var engine: VisualEngine? = null
        @Volatile private var encoder: VideoEncoder? = null
        private val boost = Boost(context)
        private val timeline = Timeline(spec.analysis, spec.look)
        private val frame = Frame()
        private var upNext = -1

        private fun paint(e: VisualEngine, k: Int) {
            timeline.fill((spec.start + k.toDouble() / spec.fps).toFloat(), frame)
            e.draw(frame, spec.width, spec.height)
        }

        override fun make(i: Int, me: Hand): Parcel {
            val first = i * each
            val until = minOf(total, first + each)
            val out = Parcel()
            val keeper = budget.keeper(time(first))
            val clock = meter.Clock()
            val g = gl ?: EncoderGl().also { gl = it }
            var whole = false
            try {
                val c = VideoEncoder(spec.width, spec.height, spec.fps, spec.bitrate, spec.codec, plain, out, g, keeper, 1).also { encoder = it }
                me.beat(0)
                val e = engine ?: VisualEngine(context.assets).apply { create(); setOverlay(spec.overlay) }.also { e ->
                    engine = e
                    me.beat(0)
                    val end = spec.analysis.beatAt(spec.start + spec.length)
                    for (s in timeline.cuts.filter { it.beat <= end + 4 }.flatMap { listOf(it.scene, it.mate) }.toSet()) { e.warm(listOf(s)); me.beat(0) }
                }
                // Trails and smears come from the frames before. After an interruption, draw some of those again.
                if (upNext != first) for (k in maxOf(0, first - RUN_UP) until first) { paint(e, k); g.rest(); me.beat(0) }
                clock.to(Meter.Part.STARTING)
                Trial.maybe(i)
                var drew = g.waitedToDraw
                var encoded = g.waitedToEncode
                for (k in first until until) {
                    paint(e, k)
                    g.submit((k.toDouble() / spec.fps * 1_000_000_000L).toLong())
                    clock.split(g.waitedToDraw - drew, g.waitedToEncode - encoded, Meter.Part.DRAWING)
                    drew = g.waitedToDraw
                    encoded = g.waitedToEncode
                    c.check()
                    boost.frame()
                    me.beat(time(k + 1) - time(first))
                }
                c.finish()
                clock.to(Meter.Part.ENCODER)
                checkNotNull(out.format) { "The encoder produced no video" }
                check(out.count >= until - first - 1) { "Only ${out.count} of ${until - first} frames were encoded" }
                budget.settle(keeper, time(until) - time(first))
                whole = true
                return out
            } finally {
                upNext = if (whole) until else -1
                encoder?.release()
                encoder = null
                clock.to(Meter.Part.STARTING)
            }
        }

        override fun close() { boost.close(); runCatching { gl?.release() } }
        override fun snatch() { encoder?.snatch() }
    }

    /**
     * The sound, encoded ahead of the picture on a thread of its own. Should its encoder stop
     * answering, a new one goes on where the last finished packet ended.
     */
    private inner class Sound(private val film: Film) {
        private val chunks = LinkedBlockingQueue<Pair<Parcel, Boolean>>(6)
        private var feeder: Feeder? = null
        private var now: Parcel? = null
        private var at = 0
        private var over = false
        private var known = false
        private var last = film.last(1)
        private var tries = 0

        /** Writes all packets that begin at or before [us]. */
        fun upTo(us: Long, idle: () -> Unit) {
            while (true) {
                val p = now
                if (p != null && at < p.count) {
                    if (p.time(at) > us) return
                    if (!known) { film.setup(1, p.format!!.setup()); known = true }
                    p.packet(at++) { data, info -> film.write(1, data, info) }
                    last = p.time(at - 1)
                    continue
                }
                if (over) return
                val f = feeder ?: Feeder(chunks, last).also { feeder = it; it.start() }
                val c = chunks.poll(150, TimeUnit.MILLISECONDS)
                if (cancelled || Thread.interrupted()) throw CancellationException()
                if (c != null) { now = c.first; at = 0; over = c.second; continue }
                idle()
                if (f.problem != null || f.silent()) {
                    Log.w("Reeldeck", "The sound broke off at $last, going on from there", f.problem)
                    check(++tries <= 5) { "The sound could not be encoded" }
                    f.quit = true
                    f.interrupt()
                    chunks.clear()
                    rescues++
                    feeder = null
                }
            }
        }

        fun close() { feeder?.let { it.quit = true; it.interrupt(); chunks.clear() } }
    }

    private inner class Feeder(private val to: LinkedBlockingQueue<Pair<Parcel, Boolean>>, private val after: Long) : Thread("sound") {
        @Volatile var quit = false
        @Volatile var problem: Throwable? = null
        @Volatile private var seen = SystemClock.uptimeMillis()

        fun silent() = SystemClock.uptimeMillis() - seen > 30_000

        override fun run() {
            var feed: AudioFeed? = null
            try {
                var chunk = Parcel()
                var format: MediaFormat? = null
                feed = AudioFeed(spec, after)
                while (!feed.drained && !quit) {
                    feed.out = chunk
                    feed.step(20_000)
                    seen = SystemClock.uptimeMillis()
                    chunk.format?.let { format = it }
                    if (chunk.count >= 200 || feed.drained) {
                        // Every chunk can be the first one that is written
                        if (chunk.format == null) format?.let { chunk.format(1, it) }
                        while (!to.offer(chunk to feed.drained, 500, TimeUnit.MILLISECONDS)) { seen = SystemClock.uptimeMillis(); if (quit) return }
                        chunk = Parcel()
                    }
                }
            } catch (_: InterruptedException) {
                // Told to stop
            } catch (e: Throwable) {
                problem = e
            } finally {
                feed?.release()
            }
        }
    }

    /** Reads the selected part of the track and encodes it as AAC, from just behind the packet at [after]. */
    private class AudioFeed(spec: ExportSpec, private val after: Long) {
        private val pcm = spec.pcm
        private val reader = pcm.open()
        private val from = (spec.start.toDouble() * pcm.rate).toLong()
        private val count = (spec.length.toDouble() * pcm.rate).toLong()
        private val codec: MediaCodec
        private val info = MediaCodec.BufferInfo()
        // A new encoder needs a few packets to settle, so begin some packets early and leave those out
        private var sent = if (after < 0) 0L else maxOf(0L, (after * pcm.rate / 1_000_000L + 512) / 1024 - 4) * 1024
        private var ended = false
        var drained = false
            private set
        lateinit var out: Out
        private var buf = ByteArray(0)
        private val fade = pcm.rate / 100

        init {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.rate, 2)
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            f.setInteger(MediaFormat.KEY_BIT_RATE, spec.soundRate)
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        }

        /** Hands over some sound if there is room, and takes what is finished. */
        fun step(wait: Long) {
            val i = if (ended) -1 else codec.dequeueInputBuffer(0)
            if (i < 0) { take(wait); return }
            val b = codec.getInputBuffer(i)!!
            b.clear()
            val n = minOf((b.capacity() / 4).toLong(), 1024L, count - sent).toInt()
            val us = sent * 1_000_000L / pcm.rate
            if (n <= 0) {
                codec.queueInputBuffer(i, 0, 0, us, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                ended = true
                return
            }
            if (buf.size < n * 4) buf = ByteArray(n * 4)
            reader.read(from + sent + LEAD, buf, n)
            soften(n)
            b.put(buf, 0, n * 4)
            codec.queueInputBuffer(i, 0, n * 4, us, 0)
            sent += n
            take(0)
        }

        /** Ten milliseconds of fade at both ends, so a clip cut mid-sound does not click. */
        private fun soften(n: Int) {
            for (k in 0 until n) {
                val at = sent + k
                val g = minOf(at, count - 1 - at)
                if (g >= fade) continue
                val v = g / fade.toFloat()
                for (c in 0..1) {
                    val p = (k * 2 + c) * 2
                    val s = ((buf[p].toInt() and 255) or (buf[p + 1].toInt() shl 8)) * v
                    val q = s.toInt()
                    buf[p] = q.toByte(); buf[p + 1] = (q shr 8).toByte()
                }
            }
        }

        /** Moves finished packets on. */
        private fun take(wait: Long) {
            while (!drained) {
                val o = codec.dequeueOutputBuffer(info, wait)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { out.format(1, codec.outputFormat); continue }
                if (o < 0) return
                val known = after >= 0 && info.presentationTimeUs <= after + 512 * 1_000_000L / pcm.rate
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && !known) out.write(1, codec.getOutputBuffer(o)!!, info)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) drained = true
            }
        }

        fun release() {
            runCatching { codec.stop() }
            codec.release()
            reader.close()
        }
    }

    companion object {
        /**
         * Samples by which Android's AAC encoder delays the sound. The file does not say so and players
         * do not correct for it, so the sound is fed in that much early. Measured on an exported video.
         */
        private const val LEAD = 2048

        /** Frames drawn again before going on after an interruption. */
        private const val RUN_UP = 45

        fun supported(w: Int, h: Int, fps: Int): Boolean = Encoders.find(Codec.H264, w, h, fps) != null

        private fun fileName(title: String): String {
            val clean = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(80)
            return "${clean.ifEmpty { "Track" }} - visuals.mp4"
        }
    }
}
