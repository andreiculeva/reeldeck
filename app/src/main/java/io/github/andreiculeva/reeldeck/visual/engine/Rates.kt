package io.github.andreiculeva.reeldeck.visual.engine

import kotlin.math.ln
import kotlin.math.pow

/**
 * How much data a video gets, and what that does to the picture. The steps come from comparing
 * encodes of the app's own visuals at 720p and 30 frames per second, in both formats.
 */
object Rates {
    /** Bits per second at 720p30 at the two ends of the slider. */
    private const val LEAST = 800_000.0
    private const val MOST = 14_000_000.0

    /** H.264 needs this much more data than H.265 to look the same here. */
    private const val H264_COST = 1.4

    /** Where the slider starts: hard to tell from the largest size in H.265. */
    val usual = level(4_200_000, 1280, 720, 30)

    private fun scale(w: Int, h: Int, fps: Int) = (w.toDouble() * h / (1280.0 * 720.0)).pow(0.8) * (fps.coerceAtLeast(10) / 30.0).pow(0.63)

    /** Bits per second for a slider position from 0 to 1. Equal steps multiply the size by the same amount. */
    fun bitrate(level: Float, w: Int, h: Int, fps: Int): Int = between(level, least(w, h, fps), (MOST * scale(w, h, fps)).toInt())

    /** The smallest size on offer. */
    fun least(w: Int, h: Int, fps: Int): Int = (LEAST * scale(w, h, fps)).toInt()

    /** The same kind of slider between any two sizes. */
    fun between(level: Float, least: Int, most: Int): Int = (least * (most.toDouble() / least).pow(level.coerceIn(0f, 1f).toDouble())).toInt()

    fun level(bitrate: Int, w: Int, h: Int, fps: Int): Float =
        (ln(bitrate / scale(w, h, fps) / LEAST) / ln(MOST / LEAST)).toFloat().coerceIn(0f, 1f)

    /** Bits per second for the sound. It only gives way when it would take a large share of a small file. */
    fun sound(video: Int, sampleRate: Int): Int = when { sampleRate < 32_000 -> 128_000; video < 2_400_000 -> 192_000; else -> 256_000 }

    fun bytes(video: Int, sound: Int, seconds: Float): Long = ((video.toDouble() + sound) / 8.0 * seconds).toLong()

    /** Data compared with what 720p30 in H.265 would need, in millions of bits per second. */
    private fun worth(bitrate: Int, w: Int, h: Int, fps: Int, h265: Boolean) = bitrate / scale(w, h, fps) / 1e6 / if (h265) 1.0 else H264_COST

    /** 4: no visible loss, 3: hard to tell, 2: a little softer, 1: soft with some blocks, 0: blocky. */
    fun quality(bitrate: Int, w: Int, h: Int, fps: Int, h265: Boolean): Int {
        val m = worth(bitrate, w, h, fps, h265)
        return when { m >= 5.5 -> 4; m >= 2.9 -> 3; m >= 1.9 -> 2; m >= 1.15 -> 1; else -> 0 }
    }

    /** Film grain costs more data than anything else and turns to mud without it, so small files get less of it. */
    fun grain(bitrate: Int, w: Int, h: Int, fps: Int, h265: Boolean): Float {
        val x = ((worth(bitrate, w, h, fps, h265) - 1.8) / 2.0).coerceIn(0.0, 1.0)
        return (x * x * (3 - 2 * x)).toFloat()
    }
}

/**
 * Holds an encoder to the size that was promised. Phones' encoders often write a good deal more
 * than they are told to when a picture is as busy as these, so this watches what comes out and
 * asks for less, or for a little more, until the average is right.
 *
 * [start] is where this encoder's part of the video begins, [debt] the bits already overspent on
 * other parts, and [gain] how much more than asked this encoder is known to write.
 */
class RateKeeper(private val target: Int, private val start: Long = 0, private val debt: Double = 0.0, gain: Double = 1.0) {
    var bytes = 0L
        private set
    var gain = gain
        private set
    private var markBytes = 0L
    private var markUs = start
    private var asked = clip(want(0L) / gain)

    /** What to ask for before the first packet. */
    val opening get() = asked.toInt()

    /** Call for every packet. Returns the bitrate to ask for from now on, or 0 for no change. */
    fun wrote(size: Int, us: Long): Int {
        bytes += size
        val span = us - markUs
        if (span < 2_000_000L) return 0
        val recent = (bytes - markBytes) * 8e6 / span
        gain = (gain * 0.6 + 0.4 * recent / asked).coerceIn(0.7, 3.0)
        asked = clip(want(us - start) / gain)
        markBytes = bytes
        markUs = us
        return asked.toInt()
    }

    /** What a calm passage saves, the next busy one may spend. */
    private fun want(us: Long): Double {
        val over = debt + bytes * 8.0 - target * (us / 1e6)
        return (target - over / 30.0).coerceIn(target * 0.55, target * 1.4)
    }

    private fun clip(x: Double) = x.coerceIn(target * 0.25, target * 1.8)
}

/** One size for a whole video whose parts are encoded side by side. */
class Budget(private val target: Int, private val hands: Int) {
    private var debt = 0.0
    private var gain = 1.0

    /** Goes on with a video of which [bytes] for [us] microseconds are already there. */
    fun resume(bytes: Long, us: Long) { debt = bytes * 8.0 - target * (us / 1e6) }

    @Synchronized fun keeper(start: Long) = RateKeeper(target, start, debt / hands, gain)

    @Synchronized fun settle(k: RateKeeper, us: Long) {
        debt += k.bytes * 8.0 - target * (us / 1e6)
        gain = gain * 0.5 + k.gain * 0.5
    }
}
