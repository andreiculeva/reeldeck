package io.github.andreiculeva.reeldeck.visual.engine

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Listens to a track once and works out its beat, kicks, hats and structure.
 *
 * Feed it mono samples with [push], in any chunk size, then call [finish].
 * Memory use is about 30 bytes per 12 ms of audio, so hour-long mixes are fine.
 */
class Analyzer(private val inputRate: Int) {
    private val fft = Fft(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }

    // Samples are gathered into blocks of many hops, which several processor cores then look at at
    // once. Blocks overlap by what a hop needs to know of the ones before it, so the result is the same.
    private var block = FloatArray(LEAD + BLOCK * HOP)
    private var filled = LEAD
    private var first = true
    private val waiting = ArrayDeque<Future<Heard>>()
    private val cores = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)
    private val pool = Executors.newFixedThreadPool(cores) { Thread(it, "analyzer").apply { isDaemon = true } }

    // Box-filter resampler state
    private val ratio = SR.toDouble() / inputRate
    private var acc = 0.0
    private var accWeight = 0.0
    private var prev = 0f
    private var upPhase = 0.0
    private var samplesIn = 0L

    private val lowL = FloatList()
    private val midL = FloatList()
    private val highL = FloatList()
    private val rmsL = FloatList()
    private val fluxLow = FloatList()
    private val fluxMid = FloatList()
    private val fluxHigh = FloatList()

    fun push(mono: FloatArray, count: Int = mono.size) {
        samplesIn += count
        if (ratio <= 1.0) {
            for (i in 0 until count) {
                val x = mono[i]
                val room = 1.0 - accWeight
                if (ratio < room) {
                    acc += x * ratio
                    accWeight += ratio
                } else {
                    sample((acc + x * room).toFloat())
                    accWeight = ratio - room
                    acc = x * accWeight
                }
            }
        } else {
            for (i in 0 until count) {
                val x = mono[i]
                while (upPhase < 1.0) {
                    sample((prev + (x - prev) * upPhase).toFloat())
                    upPhase += 1.0 / ratio
                }
                upPhase -= 1.0
                prev = x
            }
        }
    }

    private fun sample(x: Float) {
        block[filled++] = x
        if (filled == block.size) send()
    }

    /** Hands the hops gathered so far to the next free core. */
    private fun send() {
        val hops = (filled - LEAD) / HOP
        if (hops > 0) {
            val b = block
            val start = first
            first = false
            waiting.addLast(pool.submit(Callable { listen(b, hops, start) }))
            block = FloatArray(b.size)
            // The rest of an unfinished hop comes along with the overlap
            val keep = LEAD + hops * HOP
            b.copyInto(block, 0, keep - LEAD, filled)
            filled -= hops * HOP
        }
        while (waiting.size > cores * 2) take()
    }

    private fun take() {
        val h = waiting.removeFirst().get()
        lowL.add(h.low); midL.add(h.mid); highL.add(h.high); rmsL.add(h.rms)
        fluxLow.add(h.fluxLow); fluxMid.add(h.fluxMid); fluxHigh.add(h.fluxHigh)
    }

    /** What was found in one block, a number per hop. */
    private class Heard(n: Int) {
        val low = FloatArray(n); val mid = FloatArray(n); val high = FloatArray(n); val rms = FloatArray(n)
        val fluxLow = FloatArray(n); val fluxMid = FloatArray(n); val fluxHigh = FloatArray(n)
    }

    private fun listen(x: FloatArray, hops: Int, start: Boolean): Heard {
        val out = Heard(hops)
        val re = FloatArray(N)
        val im = FloatArray(N)
        val hist = Array(3) { FloatArray(BINS) }
        var histPos = 0
        // Each hop is compared with the one two before it, so begin two early, except at the very start
        for (hop in (if (start) 0 else -2) until hops) {
            val from = LEAD + (hop + 1) * HOP - N
            var sum = 0f
            for (i in 0 until N) {
                re[i] = x[from + i] * window[i]
                im[i] = 0f
                sum += re[i] * re[i]
            }
            fft.transform(re, im)
            val cur = hist[histPos]
            val old = hist[(histPos + 1) % 3] // two hops back
            histPos = (histPos + 1) % 3
            var fl = 0f; var fm = 0f; var fh = 0f
            var l = 0f; var m = 0f; var h = 0f
            for (b in 1 until BINS) {
                val p = (re[b] * re[b] + im[b] * im[b]) / (N * N / 16f)
                // The low band stays linear: compressing it would make every bass note look like a kick
                val lg = if (b <= LOW_TO) sqrt(p) else ln(1f + 300f * sqrt(p))
                val d = lg - old[b]
                val up = if (d > 0) d else 0f
                if (b <= LOW_TO) {
                    if (b >= LOW_FROM) { l += p; fl += up }
                } else if (b <= MID_TO) {
                    if (b >= MID_FROM) { m += p; fm += up }
                } else if (b >= HIGH_FROM) { h += p; fh += up }
                cur[b] = lg
            }
            if (hop < 0) continue
            out.low[hop] = sqrt(l); out.mid[hop] = sqrt(m); out.high[hop] = sqrt(h); out.rms[hop] = sqrt(sum / N)
            out.fluxLow[hop] = fl; out.fluxMid[hop] = fm; out.fluxHigh[hop] = fh
        }
        return out
    }

    /** Stops the helpers. Call when done, also after giving up halfway. */
    fun close() { pool.shutdownNow() }

    fun finish(): Analysis {
        val duration = (samplesIn.toDouble() / inputRate).toFloat()
        // Flush so that the last half window is analysed, and drop the first half window:
        // frame i is then centred on time i * HOP / SR.
        for (i in 0 until N / 2) sample(0f)
        send()
        while (waiting.isNotEmpty()) take()
        close()
        val skip = N / 2 / HOP - 1
        val want = max(1, (duration * RATE).toInt())
        fun cut(l: FloatList) = FloatArray(want) { val k = it + skip; if (k < l.size) l[k] else 0f }
        val low = cut(lowL); val mid = cut(midL); val high = cut(highL); val rms = cut(rmsL)
        val fL = cut(fluxLow); val fM = cut(fluxMid); val fH = cut(fluxHigh)

        val onset = FloatArray(want)
        add(onset, whiten(fL), 1.0f)
        add(onset, whiten(fM), 0.35f)
        add(onset, whiten(fH), 0.25f)
        for (i in onset.indices) onset[i] = max(0f, onset[i])
        normaliseStd(onset)

        val period = tempo(onset)
        var beats = trackBeats(onset, whiten(fL), period)
        beats = extend(beats, duration)
        val bpm = medianBpm(beats, period)

        val kicks = snap(peaks(whiten(fL), 7, 1.0f, KICK_BIAS), beats)
        val hats = peaks(whiten(fH), 4, 0.7f, HAT_BIAS)

        val feats = beatFeatures(beats, low, mid, high, rms)
        beats = alignBars(beats, feats)
        val bf = beatFeatures(beats, low, mid, high, rms)
        val sections = findSections(beats, bf, kicks)

        return Analysis(
            duration = duration,
            rate = RATE,
            bpm = bpm,
            beats = beats,
            sections = sections,
            kicks = kicks,
            hats = hats,
            low = follow(norm(low, 0.97f), 0.15f),
            mid = follow(norm(mid, 0.97f), 0.18f),
            high = follow(norm(high, 0.97f), 0.10f),
            energy = norm(smooth(rms, (RATE * 0.9f).toInt()), 0.95f),
            loudness = norm(rms, 0.995f),
        )
    }

    // ---- tempo and beats -------------------------------------------------------------------

    /** Beat length in frames. Looks for a pulse between 70 and 180 BPM and prefers dance tempos. */
    private fun tempo(o: FloatArray): Float {
        val minLag = RATE * 60f / 180f
        val maxLag = RATE * 60f / 70f
        val top = (maxLag * 8).toInt() + 2
        if (o.size < top / 2) return RATE * 60f / 124f
        // Very long tracks: the middle ten minutes are plenty
        val maxN = (RATE * 600).toInt()
        val from = max(0, (o.size - maxN) / 2)
        val n = min(o.size, maxN)
        val ac = FloatArray(min(top, n - 1) + 1)
        for (lag in 1 until ac.size) {
            var s = 0f
            for (i in from until from + n - lag) s += o[i] * o[i + lag]
            ac[lag] = s / (n - lag)
        }
        fun at(x: Float): Float {
            val i = x.toInt()
            if (i + 1 >= ac.size) return 0f
            return ac[i] + (ac[i + 1] - ac[i]) * (x - i)
        }
        var best = 0f
        var bestScore = -1f
        var bpm = 70f
        while (bpm <= 180f) {
            val lag = RATE * 60f / bpm
            var s = 0f
            var w = 0f
            for (k in intArrayOf(1, 2, 4, 8)) {
                if (lag * k + 1 < ac.size) { val g = if (k == 1) 2.5f else 1f; s += g * at(lag * k); w += g }
            }
            val oct = ln(bpm / 125f) / ln(2f)
            val score = if (w > 0) s / w * exp(-0.5f * (oct / 0.8f) * (oct / 0.8f)) else 0f
            if (score > bestScore) { bestScore = score; best = lag }
            bpm += 0.05f
        }
        return best
    }

    /** Dynamic-programming beat tracker, followed by a local straight-line fit that removes jitter. */
    private fun trackBeats(o: FloatArray, lowOnset: FloatArray, period: Float): FloatArray {
        val n = o.size
        val score = FloatArray(n)
        val back = IntArray(n) { -1 }
        val lo = (period * 0.55f).toInt().coerceAtLeast(1)
        val hi = (period * 1.9f).toInt()
        val penalty = FloatArray(hi + 1)
        for (d in lo..hi) { val x = ln(d / period); penalty[d] = 600f * x * x }
        for (i in 0 until n) {
            var best = 0f
            var arg = -1
            for (d in lo..hi) {
                val j = i - d
                if (j < 0) break
                val s = score[j] - penalty[d]
                if (s > best) { best = s; arg = j }
            }
            score[i] = o[i] + best
            back[i] = arg
        }
        var end = n - 1
        for (i in max(0, n - (period * 1.5f).toInt()) until n) if (score[i] > score[end]) end = i
        val idx = ArrayList<Int>()
        var i = end
        while (i >= 0) { idx.add(i); i = back[i] }
        idx.reverse()
        if (idx.size < 4) return FloatArray(max(2, (n / period).toInt())) { it * period / RATE }

        // Offbeat hats can win the vote. The low end decides which half of the pulse is the beat.
        var on = 0f; var off = 0f
        for (k in 0 until idx.size - 1) {
            on += peakNear(lowOnset, idx[k].toFloat(), 2)
            off += peakNear(lowOnset, (idx[k] + idx[k + 1]) / 2f, 2)
        }
        val shift = if (off > on * 1.3f) 0.5f else 0f

        val found = FloatArray(idx.size) { idx[it] + shift * period }
        val grid = comb(o, lowOnset, period, found)
        val raw = FloatArray((grid ?: found).size) { refine(lowOnset, (grid ?: found)[it]) }
        val weight = FloatArray(raw.size) { 0.05f + max(0f, peakNear(lowOnset, raw[it], 1)) }
        val fitted = FloatArray(raw.size)
        val span = 16
        for (k in raw.indices) {
            var sw = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
            for (j in max(0, k - span)..min(raw.size - 1, k + span)) {
                val w = weight[j].toDouble()
                val x = (j - k).toDouble()
                sw += w; sx += w * x; sy += w * raw[j]; sxx += w * x * x; sxy += w * x * raw[j]
            }
            val det = sw * sxx - sx * sx
            fitted[k] = if (abs(det) > 1e-6) ((sxx * sy - sx * sxy) / det).toFloat() else raw[k]
        }
        steady(raw, weight)?.copyInto(fitted)
        val out = FloatArray(fitted.size) { fitted[it] / RATE + BEAT_BIAS }
        for (k in 1 until out.size) if (out[k] <= out[k - 1]) out[k] = out[k - 1] + 0.05f
        return out
    }

    /**
     * Tries one fixed grid over the whole track. Returns it if it hits the onsets about as well
     * as the free-running tracker did, which rules out the tracker slipping onto the offbeat
     * halfway through.
     */
    private fun comb(o: FloatArray, lowOnset: FloatArray, period: Float, found: FloatArray): FloatArray? {
        val n = o.size
        val count = n / period
        if (count < 16 || count > 2000) return null
        val a = FloatArray(n) { i ->
            val v = lowOnset[i] + 0.5f * o[i]
            val w = if (i > 0) lowOnset[i - 1] + 0.5f * o[i - 1] else 0f
            val x = if (i < n - 1) lowOnset[i + 1] + 0.5f * o[i + 1] else 0f
            max(0f, max(v, 0.7f * max(w, x)))
        }
        fun score(p: Float, phase: Float): Float {
            var s = 0f
            var x = phase
            var c = 0
            while (x < n - 1) { s += a[(x + 0.5f).toInt()]; x += p; c++ }
            return s / c
        }
        var bestP = period
        var bestPhase = 0f
        var best = -1f
        val step = 1.5f / count
        val range = max(period * 0.006f, step * 2)
        var p = period - range
        while (p <= period + range) {
            var ph = 0f
            while (ph < p) {
                val s = score(p, ph)
                if (s > best) { best = s; bestP = p; bestPhase = ph }
                ph += 1f
            }
            p += step
        }
        var free = 0f
        for (x in found) free += a[(x + 0.5f).toInt().coerceIn(0, n - 1)]
        free /= found.size
        if (best < free * 0.85f) return null
        return FloatArray(((n - 1 - bestPhase) / bestP).toInt() + 1) { bestPhase + it * bestP }
    }

    /**
     * Produced music nearly always has one fixed tempo. If a single straight line explains
     * almost every beat, use it: that is far more exact than any local estimate.
     */
    private fun steady(raw: FloatArray, weight: FloatArray): FloatArray? {
        if (raw.size < 16) return null
        val w = DoubleArray(raw.size) { weight[it].toDouble() }
        var a = 0.0
        var b = 0.0
        for (pass in 0 until 4) {
            var sw = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
            for (k in raw.indices) {
                val x = k.toDouble(); val y = raw[k].toDouble()
                sw += w[k]; sx += w[k] * x; sy += w[k] * y; sxx += w[k] * x * x; sxy += w[k] * x * y
            }
            val det = sw * sxx - sx * sx
            if (abs(det) < 1e-6) return null
            b = (sw * sxy - sx * sy) / det
            a = (sy - b * sx) / sw
            for (k in raw.indices) if (abs(raw[k] - (a + b * k)) > 2.5) w[k] = 0.0 else w[k] = weight[k].toDouble()
        }
        var total = 0.0
        var close = 0.0
        for (k in raw.indices) { total += weight[k]; if (abs(raw[k] - (a + b * k)) < 1.5) close += weight[k] }
        return if (close > total * 0.88) FloatArray(raw.size) { (a + b * it).toFloat() } else null
    }

    private fun peakNear(a: FloatArray, at: Float, r: Int): Float {
        var best = 0f
        val c = at.toInt()
        for (i in max(0, c - r)..min(a.size - 1, c + r)) best = max(best, a[i])
        return best
    }

    private fun refine(a: FloatArray, at: Float): Float {
        val c = (at + 0.5f).toInt()
        var arg = -1
        var best = 0.4f
        for (i in max(1, c - 4)..min(a.size - 2, c + 4)) if (a[i] > best) { best = a[i]; arg = i }
        return if (arg < 0) at else parabola(a, arg)
    }

    private fun parabola(a: FloatArray, i: Int): Float {
        if (i < 1 || i > a.size - 2) return i.toFloat()
        val d = a[i - 1] - 2 * a[i] + a[i + 1]
        return if (abs(d) < 1e-6f) i.toFloat() else i + (0.5f * (a[i - 1] - a[i + 1]) / d).coerceIn(-0.5f, 0.5f)
    }

    /** Adds beats before the first and after the last tracked one so the grid covers the whole track. */
    private fun extend(b: FloatArray, duration: Float): FloatArray {
        val out = ArrayList<Float>()
        val head = (b[min(b.size - 1, 8)] - b[0]) / min(b.size - 1, 8)
        var t = b[0] - head
        while (t > -0.02f) { out.add(0, t); t -= head }
        for (x in b) out.add(x)
        val k = min(b.size - 1, 8)
        val tail = (b[b.size - 1] - b[b.size - 1 - k]) / k
        t = b.last() + tail
        while (t < duration + tail) { out.add(t); t += tail }
        return out.toFloatArray()
    }

    private fun medianBpm(b: FloatArray, period: Float): Float {
        if (b.size < 10) return RATE * 60f / period
        val step = 8
        val d = FloatArray(b.size - step) { (b[it + step] - b[it]) / step }
        d.sort()
        return 60f / d[d.size / 2]
    }

    // ---- structure -------------------------------------------------------------------------

    private class BeatFeatures(val low: FloatArray, val mid: FloatArray, val high: FloatArray, val rms: FloatArray)

    private fun beatFeatures(b: FloatArray, low: FloatArray, mid: FloatArray, high: FloatArray, rms: FloatArray): BeatFeatures {
        fun per(c: FloatArray): FloatArray {
            val out = FloatArray(b.size)
            for (k in b.indices) {
                val from = (b[k] * RATE).toInt().coerceIn(0, c.size - 1)
                val to = ((if (k + 1 < b.size) b[k + 1] else b[k] + 0.5f) * RATE).toInt().coerceIn(from + 1, max(from + 1, c.size))
                var s = 0f
                for (i in from until min(to, c.size)) s += c[i]
                out[k] = s / (to - from)
            }
            return norm(out, 0.9f, 1.5f)
        }
        return BeatFeatures(per(low), per(mid), per(high), per(rms))
    }

    /** Drops leading beats so that index 0 starts a bar and, as far as we can tell, a phrase. */
    private fun alignBars(b: FloatArray, f: BeatFeatures): FloatArray {
        val n = b.size
        if (n < 24) return b
        val change = FloatArray(n)
        for (k in 1 until n) {
            var d = 0f
            for (c in arrayOf(f.low, f.mid, f.high)) {
                var before = 0f; var after = 0f; var nb = 0; var na = 0
                for (j in max(0, k - 4) until k) { before += c[j]; nb++ }
                for (j in k until min(n, k + 4)) { after += c[j]; na++ }
                d += abs(after / na - before / nb)
            }
            change[k] = d * d
        }
        // Whatever plays first normally starts on a downbeat
        val first = f.rms.indexOfFirst { it > 0.08f }.coerceAtLeast(0)
        val votes = FloatArray(4)
        for (k in 0 until n) votes[k % 4] += change[k]
        votes[first % 4] += 0.25f * (votes.sum() / 4f)
        val phase = votes.indices.maxByOrNull { votes[it] } ?: 0
        // Keep the beats before the first downbeat by counting them as part of an earlier bar:
        // add virtual beats in front instead of cutting audio off the grid.
        val pad = (4 - phase) % 4
        if (pad == 0) return b
        val len = b[1] - b[0]
        return FloatArray(n + pad) { if (it < pad) b[0] - (pad - it) * len else b[it - pad] }
    }

    private fun findSections(b: FloatArray, f: BeatFeatures, kicks: Hits): List<Section> {
        val n = b.size
        if (n < 2) return listOf(Section(SectionType.GROOVE, 0, max(1, n), 0f))
        val driving = BooleanArray(n)
        for (k in 0 until n) {
            val len = if (k + 1 < n) b[k + 1] - b[k] else b[k] - b[k - 1]
            val i = kicks.lastAt(b[k] + len * 0.6f)
            driving[k] = i >= 0 && kicks.times[i] > b[k] - len * 0.35f && kicks.strengths[i] > 0.3f
        }
        val share = driving.count { it } / n.toFloat()
        if (share < 0.3f) {
            // Not kick-led music: fall back to loudness
            val s = smooth(f.rms, 8)
            for (k in 0 until n) driving[k] = s[k] > 0.55f
        } else {
            // A single missing or extra kick is not a change of section
            for (pass in 0 until 2) {
                val copy = driving.copyOf()
                for (k in 1 until n - 1) if (copy[k - 1] == copy[k + 1]) driving[k] = copy[k - 1]
            }
        }

        bassSections(n, f, driving)?.let { return it }

        // Runs of beats with and without drive
        class Run(var on: Boolean, var from: Int, var to: Int)
        val runs = ArrayList<Run>()
        for (k in 0 until n) {
            val last = runs.lastOrNull()
            if (last != null && last.on == driving[k]) last.to = k + 1 else runs.add(Run(driving[k], k, k + 1))
        }
        // Drop runs that are too short to matter
        var i = 0
        while (i < runs.size) {
            val r = runs[i]
            val minLen = if (r.on) 4 else 3
            if (r.to - r.from < minLen && runs.size > 1) {
                if (i > 0) {
                    runs[i - 1].to = r.to
                    runs.removeAt(i)
                    if (i < runs.size && runs[i].on == runs[i - 1].on) { runs[i - 1].to = runs[i].to; runs.removeAt(i) }
                } else {
                    runs[1].from = r.from
                    runs.removeAt(0)
                }
                i = max(0, i - 1)
            } else i++
        }

        val out = ArrayList<Section>()
        for ((k, r) in runs.withIndex()) {
            if (!r.on) {
                val len = r.to - r.from
                val dropFollows = k + 1 < runs.size
                val build = when {
                    !dropFollows || r.from == 0 && len < 16 -> 0
                    len >= 32 -> 16
                    len >= 12 -> 8
                    else -> min(len, 4)
                }
                if (len - build > 0) out.add(Section(SectionType.CALM, r.from, r.to - build, 0.3f))
                if (build > 0) out.add(Section(SectionType.BUILD, r.to - build, r.to, 0.5f))
            } else {
                val gap = if (k > 0) runs[k - 1].to - runs[k - 1].from else 0
                val isDrop = k > 0 && !(runs[k - 1].from == 0 && gap < 16)
                if (isDrop) {
                    val strength = (0.35f + gap / 48f).coerceAtMost(1f)
                    val len = if (gap >= 8) 32 else 16
                    val mid = min(r.to, r.from + len)
                    out.add(Section(SectionType.DROP, r.from, mid, strength))
                    if (mid < r.to) out.add(Section(SectionType.GROOVE, mid, r.to, 0.2f))
                } else {
                    out.add(Section(SectionType.GROOVE, r.from, r.to, 0.2f))
                }
            }
        }
        return out
    }

    /**
     * Club tracks rarely stop the kick: what comes and goes is the bass under it. Where the low
     * end clearly has two levels, a drop is the bar in which it returns, and everything between
     * drops is groove, breakdown or build-up. Null when a track is not made that way.
     */
    private fun bassSections(n: Int, f: BeatFeatures, driving: BooleanArray): List<Section>? {
        val bars = n / 4
        if (bars < 16) return null
        val level = FloatArray(bars) { b -> (0..3).map { f.low[b * 4 + it] }.sorted().let { (it[1] + it[2]) / 2f } }
        val kicking = BooleanArray(bars) { b -> (0..3).count { driving[b * 4 + it] } >= 2 }
        // Split the bars into two groups, quiet and heavy, where the groups differ most
        val sorted = level.copyOf().also { it.sort() }
        val sum = DoubleArray(bars + 1).also { for (i in 0 until bars) it[i + 1] = it[i] + sorted[i] }
        var cut = 0f
        var apart = 0f
        var bestSpread = 0.0
        for (i in 1 until bars) {
            val lo = sum[i] / i
            val hi = (sum[bars] - sum[i]) / (bars - i)
            val spread = i.toDouble() * (bars - i) * (hi - lo) * (hi - lo)
            if (spread > bestSpread) { bestSpread = spread; cut = ((lo + hi) / 2).toFloat(); apart = (lo / max(hi, 1e-6)).toFloat() }
        }
        if (bestSpread <= 0.0 || apart > 0.75f) return null
        val full = BooleanArray(bars) { kicking[it] && level[it] > cut }
        // Lone bars either way are fills, not sections
        for (b in 1 until bars - 1) if (full[b - 1] == full[b + 1] && full[b] && !full[b - 1]) full[b] = false
        val share = full.count { it } / bars.toFloat()
        if (share < 0.12f || share > 0.93f) return null

        val out = ArrayList<Section>()
        fun add(type: SectionType, from: Int, to: Int, strength: Float) {
            if (to <= from) return
            val last = out.lastOrNull()
            if (last != null && last.type == type && type != SectionType.DROP) { out.removeAt(out.size - 1); out.add(Section(type, last.fromBeat, to, last.strength)) }
            else out.add(Section(type, from, to, strength))
        }
        var b = 0
        var groove = 0f
        var calm = 0f
        while (b < bars) {
            var e = b
            while (e < bars && full[e] == full[b]) e++
            val from = b * 4
            val to = if (e == bars) n else e * 4
            if (full[b]) {
                if (groove + calm < 5f) add(SectionType.GROOVE, from, to, 0.2f)
                else {
                    val mid = min(to, from + 64)
                    add(SectionType.DROP, from, mid, (0.30f + min(0.45f, groove / 128f) + calm / 64f).coerceAtMost(1f))
                    add(SectionType.GROOVE, mid, to, 0.2f)
                }
                groove = 0f
                calm = 0f
            } else {
                val len = to - from
                val build = if (e == bars || b == 0 && len < 16) 0 else when { len >= 32 -> 16; len >= 16 -> 8; len >= 8 -> 4; else -> len }
                // With the kick still going it is a groove; without it, a breakdown
                var k = b
                while (k < e && k * 4 < to - build) {
                    var j = k
                    while (j < e && j * 4 < to - build && kicking[j] == kicking[k]) j++
                    val stop = if (j == e) to - build else min(j * 4, to - build)
                    add(if (kicking[k]) SectionType.GROOVE else SectionType.CALM, k * 4, stop, 0.3f)
                    if (kicking[k]) groove += stop - k * 4 else calm += stop - k * 4
                    k = j
                }
                add(SectionType.BUILD, to - build, to, 0.5f)
                if (kicking[e - 1]) groove += build else calm += build
            }
            b = e
        }
        return out
    }

    // ---- helpers ---------------------------------------------------------------------------

    private fun peaks(a: FloatArray, radius: Int, threshold: Float, bias: Float): Hits {
        val t = FloatList(); val s = FloatList()
        for (i in 1 until a.size - 1) {
            val v = a[i]
            if (v < threshold) continue
            var top = true
            for (j in max(0, i - radius)..min(a.size - 1, i + radius)) {
                if (a[j] > v || (a[j] == v && j < i)) { top = false; break }
            }
            if (top) { t.add(max(0f, parabola(a, i) / RATE + bias)); s.add(v) }
        }
        val strengths = norm(s.toArray(), 0.8f)
        return Hits(t.toArray(), strengths)
    }

    /** Pulls hits that land close to a beat exactly onto it. */
    private fun snap(h: Hits, beats: FloatArray): Hits {
        var b = 0
        val t = h.times.copyOf()
        for (i in t.indices) {
            while (b + 1 < beats.size && abs(beats[b + 1] - t[i]) <= abs(beats[b] - t[i])) b++
            if (abs(beats[b] - t[i]) < 0.03f) t[i] = max(0f, beats[b])
        }
        return Hits(t, h.strengths)
    }

    /** Subtracts the local average and scales by the global spread, so quiet parts count too. */
    private fun whiten(a: FloatArray): FloatArray {
        val m = smooth(a, (RATE * 0.5f).toInt())
        val out = FloatArray(a.size) { a[it] - m[it] }
        normaliseStd(out)
        return out
    }

    private fun normaliseStd(a: FloatArray) {
        var s = 0.0
        for (v in a) s += v * v
        val std = sqrt(s / max(1, a.size)).toFloat()
        if (std > 1e-9f) for (i in a.indices) a[i] = a[i] / std
    }

    private fun add(to: FloatArray, from: FloatArray, w: Float) { for (i in to.indices) to[i] += from[i] * w }

    private fun norm(a: FloatArray, q: Float, limit: Float = 1f): FloatArray {
        if (a.isEmpty()) return a
        val s = a.copyOf(); s.sort()
        val top = s[((s.size - 1) * q).toInt()]
        if (top < 1e-6f) return FloatArray(a.size)
        return FloatArray(a.size) { (a[it] / top).coerceIn(0f, limit) }
    }

    /** Fast rise, exponential fall with time constant [release] seconds. */
    private fun follow(a: FloatArray, release: Float): FloatArray {
        val k = exp(-1f / (release * RATE))
        val out = FloatArray(a.size)
        var v = 0f
        for (i in a.indices) { v = if (a[i] > v) v + (a[i] - v) * 0.6f else a[i] + (v - a[i]) * k; out[i] = v }
        return out
    }

    private fun smooth(a: FloatArray, radius: Int): FloatArray {
        val sum = DoubleArray(a.size + 1)
        for (i in a.indices) sum[i + 1] = sum[i] + a[i]
        return FloatArray(a.size) {
            val lo = max(0, it - radius); val hi = min(a.size, it + radius + 1)
            ((sum[hi] - sum[lo]) / (hi - lo)).toFloat()
        }
    }

    companion object {
        private const val SR = 22050
        private const val N = 1024
        private const val HOP = 256
        private const val BINS = 470
        private const val BLOCK = 512      // hops handed over at a time, about six seconds
        private const val LEAD = N + HOP   // samples before a block that its first hops look back at
        const val RATE = SR.toFloat() / HOP
        // Bands, as FFT bins of 21.5 Hz
        private const val LOW_FROM = 2     // 43 to 118 Hz: kick and sub
        private const val LOW_TO = 5
        private const val MID_FROM = 12    // 250 Hz to 3 kHz: synths, vocals, claps
        private const val MID_TO = 140
        private const val HIGH_FROM = 232  // 5 to 10 kHz: hats

        // Spectral flux peaks slightly off the audible attack. Measured on a synthetic track.
        private const val KICK_BIAS = -0.019f
        private const val HAT_BIAS = -0.005f
        private const val BEAT_BIAS = -0.0195f
    }
}

internal class FloatList {
    private var a = FloatArray(4096)
    var size = 0
        private set

    fun add(v: Float) {
        if (size == a.size) a = a.copyOf(size * 2)
        a[size++] = v
    }

    fun add(v: FloatArray) {
        if (size + v.size > a.size) a = a.copyOf(maxOf(a.size * 2, size + v.size))
        v.copyInto(a, size)
        size += v.size
    }

    operator fun get(i: Int) = a[i]
    fun toArray() = a.copyOf(size)
}
