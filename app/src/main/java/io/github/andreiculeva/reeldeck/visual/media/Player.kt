package io.github.andreiculeva.reeldeck.visual.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack

/**
 * Plays the decoded track and always knows which sample is being heard right now.
 * That position drives the preview picture.
 */
class Player(private val pcm: Pcm) {
    private class Mark(val written: Long, val media: Long)

    private val lock = Object()
    private var track: AudioTrack? = null
    private var worker: Thread? = null
    private val marks = ArrayDeque<Mark>()
    private val stamp = AudioTimestamp()
    private var stopped = 0L

    /** The part that repeats, in frames. */
    @Volatile private var loopFrom = 0L
    @Volatile private var loopTo = pcm.frames

    @Volatile var playing = false
        private set

    fun setLoop(from: Float, to: Float) {
        loopFrom = (from.toDouble() * pcm.rate).toLong().coerceIn(0, pcm.frames)
        loopTo = (to.toDouble() * pcm.rate).toLong().coerceIn(loopFrom + 1, maxOf(loopFrom + 1, pcm.frames))
    }

    fun play() {
        synchronized(lock) {
            if (playing) return
            if (stopped >= loopTo - pcm.rate / 20 || stopped < loopFrom) stopped = loopFrom
            val format = AudioFormat.Builder()
                .setSampleRate(pcm.rate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            val min = AudioTrack.getMinBufferSize(pcm.rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(min, pcm.rate / 5 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
            track = t
            marks.clear()
            marks.add(Mark(0, stopped))
            playing = true
            t.play()
            worker = Thread({ feed(t, stopped) }, "player").also { it.start() }
        }
    }

    private fun feed(t: AudioTrack, from: Long) {
        val block = pcm.rate / 50
        val buf = ByteArray(block * 4)
        var media = from
        var written = 0L
        try {
            pcm.open().use { r ->
                while (playing && track === t) {
                    if (media >= loopTo || media < loopFrom) {
                        media = loopFrom
                        synchronized(lock) { marks.add(Mark(written, media)); while (marks.size > 64) marks.removeFirst() }
                    }
                    val n = minOf(block.toLong(), loopTo - media).toInt().coerceAtLeast(1)
                    r.read(media, buf, n)
                    var done = 0
                    while (done < n * 4 && playing && track === t) {
                        val w = t.write(buf, done, n * 4 - done)
                        if (w < 0) return
                        done += w
                    }
                    media += n
                    written += n
                }
            }
        } catch (_: Exception) {
            // The track was released under us: a pause or a seek
        }
    }

    fun pause() {
        val t: AudioTrack
        val w: Thread?
        synchronized(lock) {
            if (!playing) return
            stopped = heard()
            playing = false
            t = track ?: return
            track = null
            w = worker
            worker = null
        }
        runCatching { t.pause(); t.flush() }
        w?.join(300)
        t.release()
    }

    fun seek(seconds: Float) {
        val was = playing
        pause()
        stopped = (seconds.toDouble() * pcm.rate).toLong().coerceIn(0, maxOf(0, pcm.frames - 1))
        if (was) play()
    }

    /** Seconds into the track that are audible now. */
    fun position(): Float = synchronized(lock) { ((if (playing) heard() else stopped).toDouble() / pcm.rate).toFloat() }

    private fun heard(): Long {
        val t = track ?: return stopped
        val played = if (t.getTimestamp(stamp) && stamp.framePosition > 0) {
            stamp.framePosition + (System.nanoTime() - stamp.nanoTime) * pcm.rate / 1_000_000_000L
        } else {
            (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL)
        }.coerceAtLeast(0)
        var m = marks.first()
        for (k in marks) if (k.written <= played) m = k else break
        return (m.media + played - m.written).coerceIn(0, pcm.frames)
    }
}
