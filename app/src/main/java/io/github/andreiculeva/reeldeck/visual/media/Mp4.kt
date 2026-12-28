package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import io.github.andreiculeva.reeldeck.visual.engine.RateKeeper
import io.github.andreiculeva.reeldeck.visual.gl.EncoderGl
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/** Something that takes a while and ends in a video. [item] is what is written down about it. */
abstract class Job(val item: Shelf.Item) {
    @Volatile var cancelled = false
    /** While this is set, nothing is worked on and the phone's video chips are free. */
    @Volatile var paused = item.paused
    /** Set when one place went wrong again and again, and the job paused itself instead of giving up. */
    @Volatile var troubled = false
    /** How often something stopped answering and was replaced. */
    @Volatile var rescues = 0
    val meter = Meter()

    /** Length of the video. */
    abstract val seconds: Float
    abstract fun run(progress: (Float) -> Unit): ExportResult
}

/** [before] is the size of the video this one was made from, or 0. */
class ExportResult(val uri: Uri, val name: String, val bytes: Long, val before: Long = 0)

/** H.265 makes smaller files; H.264 plays on everything. */
enum class Codec(val mime: String) { H265(MediaFormat.MIMETYPE_VIDEO_HEVC), H264(MediaFormat.MIMETYPE_VIDEO_AVC) }

object Encoders {
    private val all by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } }

    private fun MediaCodecInfo.fits(mime: String, w: Int, h: Int, fps: Int) = supportedTypes.any { it.equals(mime, true) } &&
        runCatching { getCapabilitiesForType(mime).videoCapabilities?.areSizeAndRateSupported(w, h, fps.toDouble()) == true }.getOrDefault(false)

    /** Emulators have no video chips. There, H.265 is made by a program, so that it can be tested at all. */
    val emulator = android.os.Build.HARDWARE == "ranchu"

    /** H.265 without a chip for it would take many hours, so only the phone's own encoder counts. */
    fun find(codec: Codec, w: Int, h: Int, fps: Int): MediaCodecInfo? =
        all.firstOrNull { it.isHardwareAccelerated && it.fits(codec.mime, w, h, fps) } ?: if (codec == Codec.H264 || emulator) all.firstOrNull { it.fits(codec.mime, w, h, fps) } else null

    /** The encoder that comes with Android: slower than the phone maker's, but the same everywhere. */
    fun plain(): MediaCodecInfo? = all.firstOrNull { c -> c.isSoftwareOnly && c.supportedTypes.any { it.equals(Codec.H264.mime, true) } }
}

/** Takes what an encoder makes. Track 0 is the picture, 1 the sound. */
internal interface Out {
    fun format(track: Int, f: MediaFormat)
    fun write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo)
}

/** Keeps one encoded part of a video in memory until it is its turn to go into the file. */
internal class Parcel : Out {
    var format: MediaFormat? = null
        private set
    private class Packet(val block: ByteArray, val info: MediaCodec.BufferInfo)

    // Small blocks instead of one that doubles: several of these are in memory at a time
    private var block = ByteArray(BLOCK)
    private var used = 0
    private val packets = ArrayList<Packet>()

    override fun format(track: Int, f: MediaFormat) { format = f }

    override fun write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (used + info.size > block.size) { block = ByteArray(maxOf(BLOCK, info.size)); used = 0 }
        data.position(info.offset)
        data.limit(info.offset + info.size)
        data.get(block, used, info.size)
        val i = MediaCodec.BufferInfo()
        i.set(used, info.size, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
        packets.add(Packet(block, i))
        used += info.size
    }

    val count get() = packets.size
    fun time(i: Int) = packets[i].info.presentationTimeUs
    fun packet(i: Int, to: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) = to(ByteBuffer.wrap(packets[i].block), packets[i].info)

    private companion object { const val BLOCK = 1 shl 19 }
}

/** Hands what an encoder made on to the file. */
internal fun Film.write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
    data.limit(info.offset + info.size)
    data.position(info.offset)
    packet(track, data, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
}

/** What a file has to say about a track, taken from what an encoder or another file says. */
internal fun MediaFormat.setup(width: Int = 0, height: Int = 0): TrackSetup {
    fun n(k: String) = if (containsKey(k)) runCatching { getInteger(k) }.getOrDefault(0) else 0
    val parts = listOf("csd-0", "csd-1", "csd-2").mapNotNull { k -> getByteBuffer(k)?.duplicate()?.let { b -> b.rewind(); ByteArray(b.remaining()).also { b.get(it) } } }
    return TrackSetup(
        getString(MediaFormat.KEY_MIME)!!, width, height, n(MediaFormat.KEY_SAMPLE_RATE), n(MediaFormat.KEY_CHANNEL_COUNT), n(MediaFormat.KEY_BIT_RATE), parts,
        n(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL,
    )
}

/**
 * Codecs call back on one thread and are put away by another. Their buffers are not the app's own
 * memory: touching one after its codec has stopped takes the whole app down. So whoever works with a
 * buffer does it in here, and nobody stops the codec before the last one is out.
 */
internal class Gate {
    private val lock = ReentrantLock()
    @Volatile var closed = false
        private set

    fun use(what: () -> Unit) {
        lock.lock()
        try { if (!closed) what() } finally { lock.unlock() }
    }

    /** Lets nobody in any more. Returns false if somebody is still inside after three seconds: then the codec must stay. */
    fun close(): Boolean {
        closed = true
        val end = SystemClock.uptimeMillis() + 3000
        var told = false
        try {
            while (true) try {
                if (!lock.tryLock(maxOf(0, end - SystemClock.uptimeMillis()), TimeUnit.MILLISECONDS)) return false.also { Log.w("Reeldeck", "A codec is left behind") }
                lock.unlock()
                return true
            } catch (_: InterruptedException) { told = true }
        } finally { if (told) Thread.currentThread().interrupt() }
    }
}

internal class VideoEncoder(
    private val w: Int, private val h: Int, private val fps: Int, private val bitrate: Int, codec: Codec, plain: Boolean, private val sink: Out,
    private val gl: EncoderGl, private val keeper: RateKeeper, private val hands: Int,
) : MediaCodec.Callback() {
    private val thread = HandlerThread("encoder").apply { start() }
    private val encoder: MediaCodec
    private val end = CountDownLatch(1)
    @Volatile private var problem: Throwable? = null
    private val gate = Gate()

    init {
        val mime = if (plain) Codec.H264.mime else codec.mime
        val with = if (plain) Encoders.plain() else Encoders.find(codec, w, h, fps)
        var ready: Pair<MediaCodec, Surface>? = null
        var refusal: Exception? = null
        // First with everything that helps, then with the bare minimum
        for (extras in listOf(true, false)) {
            val c = if (with != null) MediaCodec.createByCodecName(with.name) else MediaCodec.createEncoderByType(mime)
            try {
                c.setCallback(this, Handler(thread.looper))
                c.configure(format(mime, if (extras) c.codecInfo.getCapabilitiesForType(mime) else null), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val s = c.createInputSurface()
                c.start()
                ready = c to s
                break
            } catch (e: Exception) {
                Log.w("Reeldeck", "${c.name} refused ${w} x $h at $bitrate, extras: $extras", e)
                refusal = e
                c.release()
            }
        }
        if (ready == null) { thread.quitSafely(); throw IllegalStateException("No encoder accepts this video", refusal) }
        encoder = ready.first
        try { gl.attach(ready.second) } catch (e: Exception) { release(); throw e }
        // Asked for afterwards, so that every part of a video is set up the same way and they fit together
        if (keeper.opening != bitrate) ask(keeper.opening)
        Log.i("Reeldeck", "Encoding with ${encoder.name} at ${bitrate / 1000} kbps, asking for ${keeper.opening / 1000}")
    }

    private fun format(mime: String, can: MediaCodecInfo.CodecCapabilities?) = MediaFormat.createVideoFormat(mime, w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3)
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        if (can == null) return@apply
        // As fast as it goes, rather than at the speed of playback
        setInteger(MediaFormat.KEY_PRIORITY, 1)
        setInteger(MediaFormat.KEY_OPERATING_RATE, if (hands == 1) 1000 else 1200 / hands)
        if (can.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        // Left alone, many H.264 encoders use the oldest and least efficient profile
        val high = MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
        if (mime == Codec.H264.mime && can.profileLevels.any { it.profile == high }) setInteger(MediaFormat.KEY_PROFILE, high)
    }

    private fun ask(rate: Int) { runCatching { encoder.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, rate) }) } }

    override fun onInputBufferAvailable(c: MediaCodec, i: Int) = Unit

    override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) = gate.use { sink.format(0, f) }

    override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) = gate.use {
        try {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                sink.write(0, c.getOutputBuffer(i)!!, info)
                val rate = keeper.wrote(info.size, info.presentationTimeUs)
                if (rate > 0) ask(rate)
            }
            c.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) end.countDown()
        } catch (e: Throwable) { problem = e }
    }

    override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { if (!gate.closed) problem = e }

    /** Throws if the encoder has run into a problem. */
    fun check() { problem?.let { throw IllegalStateException("The video encoder failed", it) } }

    /** Waits for the last packet. */
    fun finish() {
        encoder.signalEndOfInputStream()
        for (n in 0 until 150) { if (end.await(200, TimeUnit.MILLISECONDS)) return check(); check() }
        error("The video encoder stopped responding")
    }

    /** From another thread: ends all waiting for this encoder. */
    fun snatch() { if (gate.close()) runCatching { encoder.release() } }

    fun release() {
        val free = gate.close()
        runCatching { gl.detach() }
        if (free) { runCatching { encoder.stop() }; runCatching { encoder.release() } }
        thread.quitSafely()
    }
}

/**
 * Has [write] fill a new video, and shows it to other apps once it is whole. A video
 * that was begun earlier is continued. If nothing works at all, it is tried again in a more careful way.
 */
internal fun record(context: Context, job: Job, name: String, before: Long, attempts: Int, write: (Film, Int) -> Unit): ExportResult {
    val item = job.item
    val resolver = context.contentResolver
    val notes = Shelf.notes(item)
    var fd = item.out?.let { runCatching { resolver.openFileDescriptor(it, "rw") }.onFailure { x -> Log.w("Reeldeck", "The unfinished file is gone", x) }.getOrNull() }
    if (fd == null) {
        notes.delete()
        val uri = Spot.create(context, name)
        item.out = uri
        Shelf.save()
        fd = resolver.openFileDescriptor(uri, "rw") ?: error("The phone did not open the new video")
    }
    fd.use { f ->
        Film(FileOutputStream(f.fileDescriptor).channel, notes).use { film ->
            if (film.parts > 0) Log.i("Reeldeck", "Going on after part ${film.parts}, with ${film.bytes / 1000} kB")
            while (true) try {
                write(film, item.attempt)
                break
            } catch (e: IllegalStateException) {
                // CancellationException is one of these too
                if (job.cancelled || e is CancellationException || item.attempt >= attempts - 1 || film.parts > 0) throw e
                Log.w("Reeldeck", "Attempt ${item.attempt + 1} broke off, starting over", e)
                item.attempt++
                film.reset()
            }
            if (job.cancelled) throw CancellationException()
        }
    }
    return publish(context, item, name, before)
}

/** Makes a finished video visible to everybody. */
internal fun publish(context: Context, item: Shelf.Item, name: String, before: Long): ExportResult {
    val uri = Spot.publish(context, item.out!!, name)
    item.out = uri
    val bytes = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
    return ExportResult(uri, Spot.name(context, uri) ?: name, bytes, before)
}

/** Closes an unfinished video where it is, so that the part that is there can be watched. */
internal fun cutShort(context: Context, item: Shelf.Item): ExportResult {
    val uri = item.out ?: error("Nothing there yet")
    context.contentResolver.openFileDescriptor(uri, "rw")!!.use { f ->
        Film(FileOutputStream(f.fileDescriptor).channel, Shelf.notes(item)).use { film ->
            check(film.parts > 0) { "Nothing there yet" }
            film.rotation = item.spec.optInt("rotation")
            film.finish()
        }
    }
    return publish(context, item, item.title.removeSuffix(".mp4") + ".mp4", 0)
}
