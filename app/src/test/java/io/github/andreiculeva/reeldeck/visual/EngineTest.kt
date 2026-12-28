package io.github.andreiculeva.reeldeck.visual

import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Analyzer
import io.github.andreiculeva.reeldeck.visual.engine.Blend
import io.github.andreiculeva.reeldeck.visual.engine.Budget
import io.github.andreiculeva.reeldeck.visual.engine.ColorMode
import io.github.andreiculeva.reeldeck.visual.engine.CutRate
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.RateKeeper
import io.github.andreiculeva.reeldeck.visual.engine.Rates
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import io.github.andreiculeva.reeldeck.visual.engine.SectionType
import io.github.andreiculeva.reeldeck.visual.engine.Timeline
import io.github.andreiculeva.reeldeck.visual.engine.Tint
import io.github.andreiculeva.reeldeck.visual.engine.demoAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EngineTest {
    private val rate = 44100

    /** Kick on every beat, hats between them, no kick from bar 8 to bar 16. */
    private fun track(bpm: Float, lead: Float = 0.21f, bars: Int = 28): FloatArray {
        val beat = 60f / bpm
        val x = FloatArray(((lead + bars * 4 * beat + 0.5f) * rate).toInt())
        val rnd = Random(3)
        fun add(at: Float, len: Float, f: (Float) -> Float) {
            val i0 = (at * rate).toInt()
            for (i in 0 until (len * rate).toInt()) if (i0 + i < x.size) x[i0 + i] += f(i / rate.toFloat())
        }
        for (b in 0 until bars * 4) {
            val at = lead + b * beat
            if (b !in 32 until 64) add(at, 0.3f) { t -> 0.85f * exp(-t * 11) * sin(2 * PI.toFloat() * (48 * t + 2.7f * (1 - exp(-38 * t)))) }
            add(at + beat / 2, 0.06f) { t -> 0.18f * exp(-t * 60) * (rnd.nextFloat() * 2 - 1) }
            add(at, beat) { t -> 0.05f * sin(2 * PI.toFloat() * 440 * t) }
        }
        return x
    }

    private fun analyse(x: FloatArray, sampleRate: Int = rate, block: Int = 4096): Analysis {
        val a = Analyzer(sampleRate)
        var i = 0
        val buf = FloatArray(block)
        while (i < x.size) {
            val n = minOf(block, x.size - i)
            x.copyInto(buf, 0, i, i + n)
            a.push(buf, n)
            i += n
        }
        return a.finish()
    }

    @Test fun findsTempoAndBeats() {
        for (bpm in listOf(100f, 118f, 126f, 132f, 140f, 174f)) {
            val a = analyse(track(bpm))
            assertEquals(bpm, a.bpm, 0.1f, "tempo")
            for (b in 0 until 28 * 4) {
                val want = 0.21f + b * 60f / bpm
                val off = a.beats.minOf { abs(it - want) }
                assertTrue(off < 0.012f, "beat $b at $bpm BPM is off by ${off * 1000} ms")
            }
        }
    }

    @Test fun fileSizesCanBeChosen() {
        val hours3 = 3 * 3600f
        fun gb(level: Float) = Rates.bitrate(level, 1280, 720, 30).let { Rates.bytes(it, Rates.sound(it, rate), hours3) / 1e9 }
        assertTrue(gb(0f) < 1.5, "the smallest three hour video is ${gb(0f)} GB")
        assertTrue(gb(1f) > 17, "the largest three hour video is ${gb(1f)} GB")
        assertTrue(abs(gb(Rates.usual) - 6.0) < 0.3, "the usual three hour video is ${gb(Rates.usual)} GB")
        for (q in listOf(720, 1080, 1440)) for (fps in listOf(30, 60)) {
            val w = q * 16 / 9
            var before = 0
            for (i in 0..100) {
                val b = Rates.bitrate(i / 100f, w, q, fps)
                assertTrue(b > before)
                assertEquals(i / 100f, Rates.level(b, w, q, fps), 0.001f)
                before = b
            }
            assertEquals(4, Rates.quality(before, w, q, fps, true))
            assertEquals(3, Rates.quality(Rates.bitrate(Rates.usual, w, q, fps), w, q, fps, true))
        }
        assertEquals(0f, Rates.grain(1_300_000, 1280, 720, 30, true))
        assertEquals(1f, Rates.grain(6_000_000, 1280, 720, 30, true))
    }

    /** Whatever an encoder makes of the bitrate it is given, the file ends up the size that was promised. */
    @Test fun filesKeepToTheChosenSize() {
        for (target in listOf(1_300_000, 4_200_000, 12_000_000)) for (habit in listOf(0.85, 1.0, 1.35, 1.9)) {
            val keeper = RateKeeper(target)
            val rnd = Random(9)
            var asked = target
            var bytes = 0L
            val fps = 30
            val frames = 10 * 60 * fps
            for (i in 0 until frames) {
                val busy = 1 + 0.5 * sin(i / 900.0) + 0.3 * (rnd.nextDouble() - 0.5)
                val size = (asked * habit * busy / 8 / fps * if (i % 90 == 0) 5.0 else 0.955).toInt()
                bytes += size
                val ask = keeper.wrote(size, i * 1_000_000L / fps)
                if (ask > 0) asked = ask
            }
            val got = bytes * 8.0 / (frames / fps)
            assertTrue(got < target * 1.04 && got > target * 0.90, "asked for $target with habit $habit, got ${got.toInt()}")
        }
    }

    /** The same for a video whose parts are encoded side by side, each by an encoder that starts afresh. */
    @Test fun partsKeepToTheChosenSizeTogether() {
        for (target in listOf(1_300_000, 6_000_000)) for (habit in listOf(0.85, 1.35, 1.9)) for (hands in 1..3) {
            val budget = Budget(target, hands)
            val fps = 30
            val part = 30
            val parts = 40
            var bytes = 0L
            for (first in 0 until parts step hands) {
                val keepers = (first until minOf(parts, first + hands)).map { it to budget.keeper(it * part * 1_000_000L) }
                for ((n, keeper) in keepers) {
                    var asked = keeper.opening
                    for (i in 0 until part * fps) {
                        val at = n * part * fps + i
                        val busy = 1 + 0.5 * sin(at / 900.0)
                        val size = (asked * habit * busy / 8 / fps * if (i % 90 == 0) 5.0 else 0.955).toInt()
                        bytes += size
                        val ask = keeper.wrote(size, at * 1_000_000L / fps)
                        if (ask > 0) asked = ask
                    }
                    budget.settle(keeper, part * 1_000_000L)
                }
            }
            val got = bytes * 8.0 / (parts * part)
            assertTrue(got < target * 1.05 && got > target * 0.90, "asked for $target with habit $habit and $hands at once, got ${got.toInt()}")
        }
    }

    @Test fun findsTheDrop() {
        val a = analyse(track(126f))
        val drop = a.sections.first { it.type == SectionType.DROP }
        assertEquals(0.21f + 64 * 60f / 126f, a.timeOfBeat(drop.fromBeat.toDouble()), 0.03f)
        assertTrue(a.sections.any { it.type == SectionType.BUILD && it.toBeat == drop.fromBeat })
        val start = a.bestStart(15f)
        val at = a.timeOfBeat(drop.fromBeat.toDouble())
        assertTrue(at > start + 2 && at < start + 12, "a 15 second clip should contain the drop")
    }

    /** The kick never stops, the way club tracks are built; only the bass leaves and returns. */
    @Test fun findsTheReturnOfTheBass() {
        val x = track(129f, bars = 48)
        val beat = 60f / 129f
        for (i in x.indices) x[i] *= 0.5f
        for (b in 0 until 48 * 4) {
            val at = 0.21f + b * beat
            val i0 = (at * rate).toInt()
            for (i in 0 until (0.2f * rate).toInt()) if (i0 + i < x.size) {
                val t = i / rate.toFloat()
                if (b in 32 until 64) x[i0 + i] += 0.12f * exp(-t * 14) * sin(2 * PI.toFloat() * 55 * t)
                if (b < 64 || b in 96 until 156 || b >= 160) x[i0 + i] += 0.5f * exp(-t * 6) * sin(2 * PI.toFloat() * 50 * t)
            }
        }
        val a = analyse(x)
        val drops = a.sections.filter { it.type == SectionType.DROP }.map { it.fromBeat }
        assertTrue(drops.any { abs(a.timeOfBeat(it.toDouble()) - (0.21f + 96 * beat)) < 0.03f }, "no drop where the bass returns: $drops")
        assertTrue(drops.size <= 3, "too many drops: $drops")
    }

    @Test fun blockSizeDoesNotMatter() {
        val x = track(126f, bars = 16)
        assertEquals(analyse(x, block = 4096).beats.toList(), analyse(x, block = 777).beats.toList())
    }

    @Test fun survivesOddInput() {
        analyse(FloatArray(rate * 3))                                       // silence
        analyse(FloatArray(rate * 2) { Random(it).nextFloat() - 0.5f })     // noise
        analyse(FloatArray(200))                                            // almost nothing
        analyse(track(126f, bars = 8), sampleRate = 8000)
        analyse(track(126f, bars = 8), sampleRate = 48000)
    }

    @Test fun picturesNeverJump() {
        val a = analyse(track(126f))
        val f = Frame()
        for (rateOfCuts in CutRate.entries) for (blend in Blend.entries) for (seed in 1L..4L) {
            val tl = Timeline(a, Look(cutRate = rateOfCuts, blend = blend, seed = seed))
            var shown: Scene? = null
            var mix = 0f
            var next: Scene? = null
            var t = 0f
            while (t < a.duration) {
                tl.fill(t, f)
                val s = shown
                if (s != null) {
                    if (f.from.scene != s) {
                        // The new scene may only take over once it has fully replaced the old one
                        assertEquals(next, f.from.scene)
                        assertTrue(mix > 0.80f, "scene changed at $t with mix $mix")
                    } else if (f.mix > 0f && mix > 0f && f.to.scene == next) {
                        assertTrue(f.mix >= mix - 1e-4f, "transition went backwards at $t")
                        assertTrue(f.mix - mix < 0.2f, "transition jumped by ${f.mix - mix} at $t")
                    }
                }
                for (v in listOf(f.kick, f.glitch, f.smear, f.glow, f.flash, f.zoom, f.travel, f.mix)) assertTrue(v.isFinite())
                shown = f.from.scene
                mix = f.mix
                next = if (f.mix > 0f) f.to.scene else f.from.scene
                t += 1f / 60f
            }
        }
    }

    @Test fun movesSwellAndFade() {
        val a = analyse(track(126f))
        val f = Frame()
        for (seed in 1L..4L) {
            val tl = Timeline(a, Look(seed = seed, chaos = 1f))
            assertTrue(tl.hits.size > 90, "only ${tl.hits.size} hits")
            // The two slots pass a hit from one to the other, so follow each move by what it does in total
            var before = 0f
            var t = 0f
            while (t < a.duration) {
                tl.fill(t, f)
                val now = f.moveNow[0] + f.moveNow[1]
                assertTrue(now.isFinite() && abs(now - before) < 0.75f, "a move jumped by ${now - before} at $t")
                for (v in listOf(f.flip, f.ink, f.lights)) assertTrue(v in 0f..1f, "$v is out of range at $t")
                before = now
                t += 1f / 60f
            }
        }
        assertTrue(Timeline(a, Look(chaos = 0f)).hits.isEmpty())
    }

    /** Nothing may ever melt into one colour: the two that carry the picture always differ in brightness. */
    @Test fun coloursStayApart() {
        val a = analyse(track(126f))
        val f = Frame()
        fun light(c: FloatArray, at: Int) = 0.25f * c[at] + 0.62f * c[at + 1] + 0.13f * c[at + 2]
        for (p in Palette.loud) assertTrue(Tint.apart(p.main, p.second) > 75f, p.id)
        assertTrue(Palette.loud.size >= 9, "only ${Palette.loud.size} palettes in the mix")
        for (p in listOf(Palette.mix) + Palette.all) for (mode in ColorMode.entries) {
            val tl = Timeline(a, Look(palette = p, colorMode = mode))
            var t = 0.5f
            while (t < a.duration) {
                // Halfway between two beats that change colour, when nothing is gliding
                tl.fill(a.timeOfBeat(floor(a.beatAt(t) / 2) * 2 + 1), f)
                val x = light(f.from.colors, 3); val y = light(f.from.colors, 6)
                assertTrue(minOf(x, y) <= maxOf(x, y) * 0.55f, "${p.id} $mode at $t: $x and $y")
                assertTrue(maxOf(x, y) >= 0.18f, "${p.id} $mode is too dark at $t")
                t += 1.9f
            }
        }
    }

    @Test fun scenesStayFreshForAWhile() {
        val a = analyse(track(126f, bars = 120))
        for (seed in 1L..6L) {
            val cuts = Timeline(a, Look(seed = seed, cutRate = CutRate.FAST)).cuts
            val last = HashMap<Scene, Int>()
            for ((i, c) in cuts.withIndex()) {
                last.put(c.scene, i)?.let { assertTrue(i - it > 18, "${c.scene} came back after ${i - it} scenes") }
            }
            assertTrue(last.size > 40, "only ${last.size} different scenes")
            val looks = cuts.map { listOf(it.scene, it.lens, it.tone, it.fuse, it.mate) }
            assertTrue(looks.toSet().size > looks.size * 0.85f, "too many shots look alike")
        }
    }

    @Test fun usesOnlyChosenScenes() {
        val only = setOf(Scene.DOTS, Scene.ORB)
        val tl = Timeline(analyse(track(126f)), Look(scenes = only))
        assertTrue(tl.cuts.all { it.scene in only })
        Timeline(demoAnalysis(), Look(scenes = setOf(Scene.IRIS))).fill(12f, Frame())
    }
}
