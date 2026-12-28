package io.github.andreiculeva.reeldeck.visual.engine

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max

enum class SectionType { CALM, BUILD, DROP, GROOVE }

/** A stretch of the track, in beats. [strength] says how big the change into it is, 0..1. */
class Section(val type: SectionType, val fromBeat: Int, val toBeat: Int, val strength: Float)

/** A sharp hit: a kick or a hat. */
class Hits(val times: FloatArray, val strengths: FloatArray) {
    /** Index of the last hit at or before [t], or -1. */
    fun lastAt(t: Float): Int {
        var lo = 0
        var hi = times.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid] <= t) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}

/** Everything the visuals need to know about a track. Curves are 0..1 and sampled at [rate] Hz. */
class Analysis(
    val duration: Float,
    val rate: Float,
    val bpm: Float,
    /** Beat times in seconds, covering the whole track. Index 0 is the first beat of a bar. */
    val beats: FloatArray,
    val sections: List<Section>,
    val kicks: Hits,
    val hats: Hits,
    val low: FloatArray,
    val mid: FloatArray,
    val high: FloatArray,
    val energy: FloatArray,
    val loudness: FloatArray,
) {
    /** Distance the camera has covered: faster in loud sections, pushed along by kicks. */
    val travel: FloatArray by lazy {
        val out = FloatArray(max(2, energy.size))
        val dt = 1f / rate
        var x = 0f
        for (i in out.indices) {
            val t = i * dt
            val pace = when (sectionAt(beatAt(t))?.type) {
                SectionType.CALM -> 0.40f
                SectionType.BUILD -> 1.0f
                SectionType.DROP -> 1.8f
                else -> 1.35f
            }
            x += dt * bpm / 60f * pace * (0.40f + 1.8f * kickAt(t))
            out[i] = x
        }
        out
    }

    /**
     * How hard the kick is pushing at [t]. It swells just before the hit and peaks exactly on it:
     * the whole track is known in advance, so nothing has to jump to keep up.
     */
    fun kickAt(t: Float): Float {
        val last = kicks.lastAt(t)
        var v = 0f
        for (i in max(0, last - 2)..last) {
            val s = kicks.strengths[i]
            v = max(v, s * s * s * exp(-(t - kicks.times[i]) / 0.17f))
        }
        val next = last + 1
        if (next < kicks.times.size) {
            val u = 1f - (kicks.times[next] - t) / ATTACK
            if (u > 0f) {
                val s = kicks.strengths[next]
                v += (max(v, s * s * s) - v) * u * u * (3f - 2f * u)
            }
        }
        return v
    }

    fun hatAt(t: Float): Float {
        val i = hats.lastAt(t)
        return if (i < 0) 0f else hats.strengths[i] * exp(-(t - hats.times[i]) / 0.055f)
    }

    fun curve(c: FloatArray, t: Float): Float {
        if (c.isEmpty()) return 0f
        val x = (t * rate).coerceIn(0f, (c.size - 1).toFloat())
        val i = x.toInt().coerceAtMost(c.size - 1)
        val j = (i + 1).coerceAtMost(c.size - 1)
        return c[i] + (c[j] - c[i]) * (x - i)
    }

    private companion object {
        /** Seconds a kick takes to swell. */
        const val ATTACK = 0.085f
    }

    /** Position in beats at time [t]; continues past both ends at the local tempo. */
    fun beatAt(t: Float): Double {
        val b = beats
        if (b.size < 2) return t.toDouble() * bpm / 60.0
        if (t <= b[0]) return (t - b[0]).toDouble() / (b[1] - b[0])
        val last = b.size - 1
        if (t >= b[last]) return last + (t - b[last]).toDouble() / (b[last] - b[last - 1])
        var lo = 0
        var hi = last
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (b[mid] <= t) lo = mid else hi = mid
        }
        return lo + (t - b[lo]).toDouble() / (b[lo + 1] - b[lo])
    }

    fun timeOfBeat(beat: Double): Float {
        val b = beats
        if (b.size < 2) return (beat * 60.0 / bpm).toFloat()
        val i = floor(beat).toInt().coerceIn(0, b.size - 2)
        return (b[i] + (beat - i) * (b[i + 1] - b[i])).toFloat()
    }

    fun sectionAt(beat: Double): Section? {
        for (s in sections) if (beat < s.toBeat) return s
        return sections.lastOrNull()
    }

    /**
     * The best start for a clip of [length] seconds: a few bars before the biggest drop,
     * on a bar line, so the clip has a lead-in and a payoff.
     */
    fun bestStart(length: Float): Float {
        if (length >= duration) return 0f
        val drop = sections.filter { it.type == SectionType.DROP }
            .maxByOrNull { it.strength + 0.15f * ((it.toBeat - it.fromBeat) / 32f).coerceAtMost(1f) }
        val beatLen = 60f / bpm
        val target = if (drop != null) {
            val lead = (length * 0.35f / beatLen / 4).toInt().coerceIn(1, 8) * 4
            timeOfBeat((drop.fromBeat - lead).coerceAtLeast(0).toDouble())
        } else {
            // No drop: start on the bar where the next stretch is loudest.
            val step = maxOf(1, (energy.size / 400))
            var best = 0; var bestSum = -1f
            val win = (length * rate).toInt()
            var i = 0
            while (i + win < energy.size) {
                var sum = 0f
                var k = i
                while (k < i + win) { sum += energy[k]; k += 8 }
                if (sum > bestSum) { bestSum = sum; best = i }
                i += step
            }
            timeOfBeat((beatAt(best / rate) / 4).toInt().coerceAtLeast(0) * 4.0)
        }
        return target.coerceIn(0f, duration - length)
    }
}

/** A made-up track at 126 BPM, used to keep the start screen moving before any music is loaded. */
fun demoAnalysis(): Analysis {
    val bpm = 126f
    val beat = 60f / bpm
    val count = 1024
    val rate = Analyzer.RATE
    val duration = count * beat
    val n = (duration * rate).toInt()
    val beats = FloatArray(count + 1) { it * beat }
    val hats = FloatArray(count) { (it + 0.5f) * beat }
    val phase = FloatArray(n) { val b = it / rate / beat; b - floor(b) }
    return Analysis(
        duration = duration, rate = rate, bpm = bpm, beats = beats,
        sections = (0 until count / 32).map { Section(SectionType.GROOVE, it * 32, it * 32 + 32, 0.2f) },
        kicks = Hits(beats.copyOf(count), FloatArray(count) { 0.85f }),
        hats = Hits(hats, FloatArray(count) { 0.6f }),
        low = FloatArray(n) { 0.8f - 0.5f * phase[it] },
        mid = FloatArray(n) { 0.35f + 0.3f * phase[it] },
        high = FloatArray(n) { if (phase[it] > 0.5f) 0.7f - 0.6f * (phase[it] - 0.5f) else 0.2f },
        energy = FloatArray(n) { 0.7f },
        loudness = FloatArray(n) { 0.7f },
    )
}
