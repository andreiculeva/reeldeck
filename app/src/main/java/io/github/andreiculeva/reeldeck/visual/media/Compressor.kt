package io.github.andreiculeva.reeldeck.visual.media

import android.app.ActivityManager
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES30 as GL
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import android.view.Surface
import io.github.andreiculeva.reeldeck.visual.engine.Budget
import io.github.andreiculeva.reeldeck.visual.gl.EncoderGl
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** A finished video on the phone. */
class VideoFile(
    val uri: Uri, val name: String, val bytes: Long, val seconds: Float,
    val width: Int, val height: Int, val fps: Int, val soundRate: Int,
) {
    /** Bits per second of the picture alone. */
    val bitrate: Int get() = ((bytes * 8.0 / seconds.coerceAtLeast(0.1f)) - soundRate).coerceIn(50_000.0, 400_000_000.0).toInt()

    companion object {
        /** Reads what the slider needs to know. Null if this is not a video that can be compressed. */
        fun read(context: Context, uri: Uri): VideoFile? {
            val x = MediaExtractor()
            try {
                x.setDataSource(context, uri, null)
                val formats = (0 until x.trackCount).map { x.getTrackFormat(it) }
                val v = formats.firstOrNull { it.mime().startsWith("video/") } ?: return null
                val a = formats.firstOrNull { it.mime().startsWith("audio/") }
                var name = ""
                var bytes = 0L
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) { name = c.getString(0) ?: ""; bytes = c.getLong(1) }
                    }
                }
                if (name.isEmpty()) name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
                if (bytes <= 0) bytes = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
                val us = if (v.containsKey(MediaFormat.KEY_DURATION)) v.getLong(MediaFormat.KEY_DURATION) else 0L
                val seconds = us / 1e6f
                if (seconds < 0.5f || bytes <= 0) return null
                val fps = frames(context, uri, seconds) ?: v.number(MediaFormat.KEY_FRAME_RATE) ?: 30
                val sound = a?.number(MediaFormat.KEY_BIT_RATE) ?: if (a != null) 256_000 else 0
                return VideoFile(uri, name, bytes, seconds, v.getInteger(MediaFormat.KEY_WIDTH), v.getInteger(MediaFormat.KEY_HEIGHT), fps.coerceIn(10, 120), sound)
            } catch (e: Exception) {
                Log.w("Reeldeck", "Cannot read the video $uri", e)
                return null
            } finally {
                x.release()
            }
        }

        private fun frames(context: Context, uri: Uri, seconds: Float): Int? {
            val r = MediaMetadataRetriever()
            return try {
                r.setDataSource(context, uri)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()?.let { (it / seconds + 0.5f).toInt() }?.takeIf { it > 0 }
            } catch (_: Exception) { null } finally { runCatching { r.release() } }
        }
    }
}

internal fun MediaFormat.mime() = getString(MediaFormat.KEY_MIME) ?: ""

/** Some files store whole numbers as fractions. */
private fun MediaFormat.number(key: String): Int? =
    if (!containsKey(key)) null else runCatching { getInteger(key) }.getOrElse { runCatching { (getFloat(key) + 0.5f).toInt() }.getOrNull() }

class SoundNotSupported(mime: String) : Exception("Cannot copy $mime sound")

/**
 * Makes a finished video smaller: the picture is decoded and encoded again with less data, the
 * sound is copied as it is. The original file is only read.
 *
 * One stream of frames leaves a phone's video chips idle most of the time, so the video is cut at
 * key frames into parts, several parts are worked on at once, and the results are joined in order.
 */
class Compressor(
    private val context: Context, item: Shelf.Item, private val file: VideoFile, private val codec: Codec, private val bitrate: Int,
    private val width: Int, private val height: Int, private val suffix: String,
) : Job(item) {
    override val seconds get() = file.seconds

    override fun run(progress: (Float) -> Unit): ExportResult {
        val base = file.name.substringBeforeLast('.').ifEmpty { "Video" }.take(90)
        return record(context, this, "$base ($suffix).mp4", file.bytes, 3) { film, attempt ->
            // First several parts side by side, then one at a time, and last with Android's own encoder
            convert(film, if (attempt == 0) crew() else 1, attempt == 0, attempt == 2, progress)
        }
    }

    private fun open(kind: String): Pair<MediaExtractor, MediaFormat>? {
        val x = MediaExtractor()
        try {
            x.setDataSource(context, file.uri, null)
            for (i in 0 until x.trackCount) {
                val f = x.getTrackFormat(i)
                if (f.mime().startsWith(kind)) { x.selectTrack(i); return x to f }
            }
        } catch (e: Throwable) { x.release(); throw e }
        x.release()
        return null
    }

    /** A decoded frame that waits in the decoder. */
    private class Shot(val index: Int, val time: Long, val there: Boolean, val end: Boolean)

    /**
     * Decodes from [from] on, fed on a thread of its own, so that reading never holds up the drawing.
     * It counts the packets that are shown before [to].
     */
    private inner class Decoder(private val source: Source, private val from: Long, private val to: Long, screen: Surface, hands: Int) : MediaCodec.Callback() {
        private val thread = HandlerThread("decoder").apply { start() }
        private val codec: MediaCodec
        private val shots = LinkedBlockingQueue<Shot>()
        private var fed = false
        @Volatile private var problem: Throwable? = null
        private val gate = Gate()
        @Volatile var expected = 0
            private set

        init {
            source.seek(from)
            val format = MediaFormat(source.format)
            if (format.containsKey(MediaFormat.KEY_ROTATION)) format.setInteger(MediaFormat.KEY_ROTATION, 0)
            format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0)
            if (Build.VERSION.SDK_INT >= 31) format.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            // As fast as the phone goes if it lets us ask for that, or else at its usual speed. Unlike the
            // encoder, the decoder must not be given a low priority: many phones then run it slowly.
            var ready: MediaCodec? = null
            for (share in listOf(1f, 0.5f, 0f)) {
                val c = MediaCodec.createDecoderByType(format.mime())
                try {
                    val most = runCatching { c.codecInfo.getCapabilitiesForType(format.mime()).videoCapabilities!!.getSupportedFrameRatesFor(file.width, file.height).upper }.getOrDefault(240.0)
                    // What a chip made for 8K can do in all, shared between the parts
                    val rate = minOf(most, 1.4e9 / (file.width * file.height) / hands) * share
                    format.setFloat(MediaFormat.KEY_OPERATING_RATE, maxOf(rate.toFloat(), file.fps.toFloat()))
                    c.setCallback(this, Handler(thread.looper))
                    c.configure(format, screen, null, 0)
                    ready = c
                    c.start()
                    Log.i("Reeldeck", "Decoding with ${c.name} at up to ${rate.toInt()} frames a second")
                    break
                } catch (e: Exception) {
                    ready = null
                    c.release()
                    if (share == 0f) { thread.quitSafely(); throw e }
                    Log.w("Reeldeck", "The decoder will not hurry", e)
                }
            }
            codec = ready!!
        }

        override fun onInputBufferAvailable(c: MediaCodec, i: Int) = gate.use {
            if (!fed) try {
                val time = source.time
                val n = source.read(c.getInputBuffer(i)!!)
                if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                else { if (time in from until to) expected++; c.queueInputBuffer(i, 0, n, time, 0) }
            } catch (e: Throwable) { problem = e }
        }

        override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) {
            shots.add(Shot(i, info.presentationTimeUs, info.size > 0, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0))
        }

        override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) = Unit
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { if (!gate.closed) problem = e }

        /** The next frame, or null if there is none within [wait] milliseconds. */
        fun next(wait: Long): Shot? {
            problem?.let { throw IllegalStateException("The video decoder failed", it) }
            return if (wait > 0) shots.poll(wait, TimeUnit.MILLISECONDS) else shots.poll()
        }

        fun letGo(s: Shot, show: Boolean) = codec.releaseOutputBuffer(s.index, show)

        fun snatch() { if (gate.close()) runCatching { codec.release() } }

        fun release() {
            if (gate.close()) { runCatching { codec.stop() }; runCatching { codec.release() } }
            thread.quitSafely()
            thread.join(2000)      // the source is about to be used again
        }
    }

    /** How many parts to work on at once: as many as the codecs and the memory allow, up to three. */
    private fun crew(): Int {
        if (Build.VERSION.SDK_INT < 31) return 1
        val encoders = Encoders.find(codec, width, height, file.fps)?.let { runCatching { it.getCapabilitiesForType(codec.mime).maxSupportedInstances }.getOrNull() } ?: 1
        val memory = context.getSystemService(ActivityManager::class.java).memoryClass
        val most = if (file.width * file.height > 1920 * 1088 || memory < 192) 2 else 3
        return minOf(most, encoders).coerceAtLeast(1)
    }

    /** Where the hands get the packets of the picture from. */
    private interface Source {
        val format: MediaFormat
        /** When the packet that comes next is shown. Can be negative: many programs begin with a packet that is not meant to be heard. */
        val time: Long
        val over: Boolean
        fun seek(us: Long)
        /** Puts the next packet into [to] and moves on. Returns its size, or -1 at the end. */
        fun read(to: ByteBuffer): Int
        fun close()
    }

    /** Android's own reader, which understands every kind of file. */
    private class Ordinary(private val x: MediaExtractor, override val format: MediaFormat) : Source {
        override val time get() = x.sampleTime
        override val over get() = x.sampleTrackIndex < 0
        override fun seek(us: Long) = x.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        override fun read(to: ByteBuffer): Int { val n = x.readSampleData(to, 0); if (n >= 0) x.advance(); return n }
        override fun close() = x.release()
    }

    /** Reads an ordinary MP4 without a detour. Several of these can share one [table]. */
    private class Direct(private val table: Table, override val format: MediaFormat) : Source {
        private var i = 0
        override val time get() = if (i < table.index.count) table.index.times[i] + table.shift else -1L
        override val over get() = i >= table.index.count
        override fun seek(us: Long) { i = table.index.keyAt(us - table.shift) }
        override fun read(to: ByteBuffer): Int = if (i < table.index.count) table.index.read(table.channel, i++, to) else -1
        override fun close() = Unit
    }

    /** An open file and where its packets are. [shift] is what the file's edit list adds to every time. */
    private class Table(private val fd: ParcelFileDescriptor, val index: Mp4Index, val shift: Long) {
        val channel: FileChannel = FileInputStream(fd.fileDescriptor).channel
        fun close() { runCatching { fd.close() } }
    }

    /** Opens the file for direct reading, but only if that gives exactly what Android's own reader gives. */
    private fun table(x: MediaExtractor, sound: Boolean): Table? {
        var fd: ParcelFileDescriptor? = null
        try {
            fd = context.contentResolver.openFileDescriptor(file.uri, "r") ?: return null
            val channel = FileInputStream(fd.fileDescriptor).channel
            val index = Mp4Index.read(channel, sound) ?: return null.also { fd.close() }
            val mine = ByteBuffer.allocateDirect(index.largest)
            val theirs = ByteBuffer.allocateDirect(index.largest + 1024)
            fun same(i: Int): Boolean {
                val n = index.read(channel, i, mine)
                theirs.clear()
                val m = x.readSampleData(theirs, 0)
                mine.position(0).limit(n)
                theirs.position(0).limit(maxOf(0, m))
                return m == n && mine == theirs
            }
            x.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            // Newer Androids leave out a first packet that is not meant to be heard
            val start = (0..minOf(3, index.count - 1)).firstOrNull { same(it) } ?: return null.also { Log.w("Reeldeck", "The file does not begin as expected"); fd.close() }
            val shift = x.sampleTime - index.times[start]
            for (k in 0..7) {
                val key = maxOf(start, index.keys[(index.keys.size - 1) * k / 7])
                x.seekTo(index.times[key] + shift + 2, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                for (i in key until minOf(key + 3, index.count)) {
                    if (!same(i) || abs(x.sampleTime - index.times[i] - shift) > 2) {
                        Log.w("Reeldeck", "Packet $i differs, ${x.sampleTime} against ${index.times[i] + shift}")
                        fd.close()
                        return null
                    }
                    x.advance()
                }
            }
            return Table(fd, index, shift)
        } catch (e: Exception) {
            Log.w("Reeldeck", "Cannot read the file directly", e)
            runCatching { fd?.close() }
            return null
        }
    }

    /** Key frames at which to cut the video, beginning with its first frame. */
    private fun cuts(x: MediaExtractor, table: Table?): List<Long> {
        // About sixteen megabytes each, so that a few of them fit in memory
        val part = (16e6 * 8 / bitrate).coerceIn(10.0, 45.0).coerceAtMost(maxOf(1.0, file.seconds / 6.0))
        val span = (part * 1e6).toLong()
        val length = (file.seconds * 1e6).toLong()
        if (table != null) {
            val keys = table.index.keys.map { table.index.times[it] + table.shift }
            val out = arrayListOf(maxOf(0L, keys[0]))
            for (k in keys) if (k >= out.last() + span && k < length - span / 2) out.add(k)
            return out
        }
        x.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val out = arrayListOf(maxOf(0L, x.sampleTime))
        var t = out[0] + span
        while (t < length - span / 2) {
            x.seekTo(t, MediaExtractor.SEEK_TO_NEXT_SYNC)
            val at = x.sampleTime
            if (at < 0) break
            if (at > out.last() && x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) out.add(at)
            t = maxOf(t, at) + span
        }
        return out
    }

    /** The fastest way to read one track of the file that gives the right result. The caller closes it. */
    private fun source(x: MediaExtractor, format: MediaFormat, table: Table?): Source = if (table != null) { x.release(); Direct(table, format) } else Ordinary(x, format)

    private fun convert(film: Film, hands: Int, fast: Boolean, plain: Boolean, progress: (Float) -> Unit) {
        val tables = ArrayList<Table>()
        var sound: Source? = null
        try {
            val heard = open("audio/")
            if (heard != null) {
                val table = if (fast) table(heard.first, true)?.also { tables.add(it) } else null
                if (table == null) heard.first.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                sound = source(heard.first, heard.second, table)
                if (heard.second.mime() != MediaFormat.MIMETYPE_AUDIO_AAC) throw SoundNotSupported(heard.second.mime())
                film.setup(1, sound.format.setup())
            }
            val (x, format) = open("video/") ?: error("No picture in this file")
            val table: Table?
            try {
                table = if (fast) table(x, false)?.also { tables.add(it) } else null
                if (film.plan.isEmpty()) film.plan(cuts(x, table).toLongArray())
            } finally { x.release() }
            val cuts = film.plan.toList()
            // Keep a turn as a note in the file instead of turning every frame
            if (format.containsKey(MediaFormat.KEY_ROTATION)) { film.rotation = format.getInteger(MediaFormat.KEY_ROTATION); item.spec.put("rotation", film.rotation) }

            val length = (file.seconds * 1e6).toLong().coerceAtLeast(cuts.last() + 1)
            val crew = minOf(hands, cuts.size)
            val budget = Budget(bitrate, crew)
            if (film.parts > 0) budget.resume(film.weight(0), cuts.getOrElse(film.parts) { length } - cuts[0])
            val relay = Relay(this, cuts.size, film.parts, crew, { cuts.getOrElse(it + 1) { length } - cuts[it] }) { Converter(cuts, crew, plain, table, format, budget) }
            Log.i("Reeldeck", "Compressing ${cuts.size} parts, $crew at a time, reading ${if (table != null) "directly" else "through Android"}")
            val copy = Copier(sound, film)
            relay.run({ i, p ->
                film.setup(0, p.format!!.setup(width, height))
                for (n in 0 until p.count) {
                    copy.upTo(p.time(n) + 500_000)
                    p.packet(n) { data, info -> film.write(0, data, info) }
                }
                film.commit(i + 1)
                item.parts = i + 1
            }, { progress((relay.done / length.toFloat()).coerceIn(0f, 0.999f)) })
            copy.finish()
            film.finish()
            progress(1f)
        } finally {
            sound?.close()
            tables.forEach { it.close() }
        }
    }

    /** Decodes and encodes one part after another. */
    private inner class Converter(
        private val cuts: List<Long>, private val hands: Int, private val plain: Boolean,
        private val table: Table?, private val format: MediaFormat, private val budget: Budget,
    ) : Maker {
        private var source: Source? = null
        private var gl: EncoderGl? = null
        @Volatile private var encoder: VideoEncoder? = null
        @Volatile private var decoder: Decoder? = null
        private val boost = Boost(context)

        override fun make(i: Int, me: Hand): Parcel {
            val from = cuts[i]
            val to = cuts.getOrElse(i + 1) { Long.MAX_VALUE }
            val out = Parcel()
            val keeper = budget.keeper(from)
            val clock = meter.Clock()
            val s = source ?: (if (table != null) Direct(table, format) else open("video/")?.let { Ordinary(it.first, it.second) } ?: error("No picture in this file")).also { source = it }
            val g = gl ?: EncoderGl().also { gl = it }
            var screen: Screen? = null
            try {
                val c = VideoEncoder(width, height, file.fps, bitrate, codec, plain, out, g, keeper, hands).also { encoder = it }
                me.beat(0)
                screen = Screen()
                val d = Decoder(s, from, to, screen.surface, hands).also { decoder = it }
                me.beat(0)
                clock.to(Meter.Part.STARTING)
                Trial.maybe(i)

                var ended = false
                var last = from - 1
                var shown = 0
                // Frames the decoder has let go of and that are not drawn yet. Several at once keep every
                // chip busy; where Android might drop one, or if that went wrong before, it is one at a time.
                val room = if (Build.VERSION.SDK_INT >= 31 && hands > 1) 4 else 1
                val under = ArrayDeque<Long>()
                var drew = g.waitedToDraw
                var encoded = g.waitedToEncode
                while (!ended || under.isNotEmpty()) {
                    while (!ended && under.size < room) {
                        // Waiting here for long counts as being stuck, so there is no beat in between
                        val shot = d.next(if (under.isEmpty()) 250 else 0) ?: if (under.isEmpty()) { if (me.quit) throw Dismissed(); c.check(); continue } else break
                        // Frames come out in the order they are shown, so the first one past the end is the end
                        if (shot.end || shot.there && shot.time >= to) ended = true
                        val show = shot.there && shot.time > last && shot.time < to
                        if (show) { last = shot.time; shown++; under.addLast(last) }
                        d.letGo(shot, show)
                    }
                    clock.to(Meter.Part.DECODER)
                    if (under.isEmpty()) continue
                    val time = under.removeFirst()
                    screen.await()
                    clock.to(Meter.Part.DECODER)
                    screen.draw(width, height)
                    g.submit(time * 1000)
                    clock.split(g.waitedToDraw - drew, g.waitedToEncode - encoded, Meter.Part.DRAWING)
                    drew = g.waitedToDraw
                    encoded = g.waitedToEncode
                    c.check()
                    boost.frame()
                    me.beat(maxOf(1L, time - from))
                }
                check(last >= from) { "The video could not be decoded" }
                check(shown >= d.expected - maxOf(2, d.expected / 100)) { "Only $shown of ${d.expected} frames were decoded" }
                c.finish()
                clock.to(Meter.Part.ENCODER)
                checkNotNull(out.format) { "The encoder produced no video" }
                check(out.count >= shown - 1) { "Only ${out.count} of $shown frames were encoded" }
                budget.settle(keeper, last - from + 1_000_000L / file.fps)
                return out
            } finally {
                decoder?.release()
                decoder = null
                runCatching { screen?.release() }
                encoder?.release()
                encoder = null
                clock.to(Meter.Part.STARTING)
            }
        }

        override fun close() { boost.close(); source?.close(); runCatching { gl?.release() } }
        override fun snatch() { decoder?.snatch(); encoder?.snatch() }
    }

    /** Copies the sound packet by packet, in step with the picture. */
    private class Copier(private val x: Source?, private val film: Film) {
        private val length = x?.format?.let { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) else 0L } ?: 0L
        private val info = MediaCodec.BufferInfo()
        private val buffer: ByteBuffer = ByteBuffer.allocateDirect(maxOf(64 * 1024, x?.format?.number(MediaFormat.KEY_MAX_INPUT_SIZE) ?: 0))
        private var last = film.last(1)

        init { if (last > 0) x?.seek(last) }

        fun upTo(us: Long) {
            val x = x ?: return
            while (!x.over) {
                val t = x.time
                if (t > us) return
                val n = x.read(buffer)
                if (n < 0) return
                if (t < 0 || t <= last) continue
                info.set(0, n, t, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                film.write(1, buffer, info)
                last = t
            }
        }

        /** Copies the rest, and makes sure that none of the sound is missing. */
        fun finish() {
            upTo(Long.MAX_VALUE)
            check(x == null || last >= length - 1_000_000L) { "The sound breaks off at $last of $length" }
        }
    }

    /** Where the decoder shows its frames. Each is waited for and drawn once, so none is lost or doubled. */
    private class Screen : SurfaceTexture.OnFrameAvailableListener {
        private val thread = HandlerThread("frames").apply { start() }
        private val ready = Semaphore(0)
        private val tex = IntArray(1)
        private val picture: SurfaceTexture
        val surface: Surface
        private val program: Int
        private val turnAt: Int
        private val turn = FloatArray(16)
        private val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }

        init {
            GL.glGenTextures(1, tex, 0)
            GL.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0])
            GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            picture = SurfaceTexture(tex[0])
            picture.setOnFrameAvailableListener(this, Handler(thread.looper))
            surface = Surface(picture)
            program = GL.glCreateProgram()
            for ((type, code) in listOf(GL.GL_VERTEX_SHADER to VERTEX, GL.GL_FRAGMENT_SHADER to FRAGMENT)) {
                val s = GL.glCreateShader(type)
                GL.glShaderSource(s, code)
                GL.glCompileShader(s)
                GL.glAttachShader(program, s)
                GL.glDeleteShader(s)
            }
            GL.glBindAttribLocation(program, 0, "aPos")
            GL.glLinkProgram(program)
            val ok = IntArray(1)
            GL.glGetProgramiv(program, GL.GL_LINK_STATUS, ok, 0)
            check(ok[0] != 0) { "The copy shader did not link: ${GL.glGetProgramInfoLog(program)}" }
            // Nothing else draws in this context, so all this stays as it is for every frame
            GL.glUseProgram(program)
            GL.glUniform1i(GL.glGetUniformLocation(program, "uPicture"), 0)
            turnAt = GL.glGetUniformLocation(program, "uTurn")
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glEnableVertexAttribArray(0)
            GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, corners)
        }

        override fun onFrameAvailable(s: SurfaceTexture) = ready.release()

        fun await() = check(ready.tryAcquire(20, TimeUnit.SECONDS)) { "A decoded frame never arrived" }

        fun draw(w: Int, h: Int) {
            picture.updateTexImage()
            picture.getTransformMatrix(turn)
            GL.glViewport(0, 0, w, h)
            GL.glUniformMatrix4fv(turnAt, 1, false, turn, 0)
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun release() {
            surface.release()
            picture.release()
            GL.glDeleteTextures(1, tex, 0)
            GL.glDeleteProgram(program)
            thread.quitSafely()
        }

        private companion object {
            const val VERTEX = "attribute vec2 aPos;\nuniform mat4 uTurn;\nvarying vec2 vUv;\nvoid main() { vUv = (uTurn * vec4(aPos * 0.5 + 0.5, 0.0, 1.0)).xy; gl_Position = vec4(aPos, 0.0, 1.0); }"
            const val FRAGMENT = "#extension GL_OES_EGL_image_external : require\nprecision highp float;\nvarying vec2 vUv;\nuniform samplerExternalOES uPicture;\nvoid main() { gl_FragColor = vec4(texture2D(uPicture, vUv).rgb, 1.0); }"
        }
    }
}
