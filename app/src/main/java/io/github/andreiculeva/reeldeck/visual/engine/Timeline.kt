package io.github.andreiculeva.reeldeck.visual.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The ways one scene can turn into the next. The numbers match transition.frag. */
enum class Morph(val calm: Boolean) {
    MELT(true), ZOOM(false), SWIRL(true), CELLS(false), WHIP(false), BLOOM(true), FOLD(false), RIPPLE(true), SLICES(false)
}

/** One scene on screen. During a transition there are two. */
class Layer {
    var scene = Scene.SHAPES
    val seed = FloatArray(4)
    /** Beats since the scene started to appear. */
    var beats = 0f
    var lens = Lens.PLAIN
    var tone = Tone.PLAIN
    val lensSeed = FloatArray(2)
    /** A second scene worked into this one, unless [fuse] is NONE. */
    var fuse = Fuse.NONE
    var mate = Scene.SHAPES
    val mateSeed = FloatArray(4)
    /** Linear light: background, main, second, highlight. */
    val colors = FloatArray(12)
}

/** Moves of the whole picture on a hit. The numbers match move() in riff.frag, where 0 is none. */
enum class Move(val odds: Float, val decay: Float) {
    PUNCH(1.6f, 0.15f), RIBBONS(1.4f, 0.12f), FOLD(1f, 0.22f), COPIES(1.1f, 0.17f), ROLL(0.7f, 0.16f), STREAKS(1.1f, 0.15f), SHOCK(1.3f, 0.26f),
    WHIRL(0.9f, 0.18f), TILES(1.2f, 0.13f), ZIGZAG(1f, 0.13f), KALEIDOSCOPE(1f, 0.24f), SPLIT(1f, 0.14f), BULGE(1f, 0.18f), SLATS(0.8f, 0.14f)
}

/** What to draw at one instant. Reused between frames; [Timeline.fill] overwrites everything. */
class Frame {
    val from = Layer()
    val to = Layer()
    /** 0 shows only [from], 1 only [to]; in between, [morph] blends them. */
    var mix = 0f
    var morph = Morph.MELT
    var morphSeed = 0f
    /** Beats since the start of the track. */
    var beat = 0f
    /** Distance travelled; moves faster with energy and jumps on kicks. */
    var travel = 0f
    var kick = 0f
    var bass = 0f
    var mid = 0f
    var high = 0f
    var hat = 0f
    var energy = 0f
    var build = 0f
    var drop = 0f

    /** Highlight colour for flashes and text, blended across transitions. */
    val light = FloatArray(3)
    /** All four colours, blended across transitions. */
    val colors = FloatArray(12)

    /** The hit that just landed and the one about to. 0 is none, otherwise a [Move] plus one. */
    val move = IntArray(2)
    val moveNow = FloatArray(2)
    val moveWas = FloatArray(2)
    val moveSeed = FloatArray(4)
    /** Part of the picture in negative. */
    var flip = 0f
    val flipSeed = FloatArray(2)
    /** Everything printed in the palette's own colours. */
    var ink = 0f
    /** Which club lights are on, 0 for none. */
    var rig = 0
    var lights = 0f
    val rigSeed = FloatArray(2)
    var contrast = 0f

    var glitch = 0f
    var smear = 0f
    var glow = 0f
    var flash = 0f
    var zoom = 1f
    var shakeX = 0f
    var shakeY = 0f
    var grain = 0f
    var time = 0f
}

/**
 * Plans the whole video for a track: which scene is on when, and how hard each effect hits.
 * It is a pure function of its inputs, so the preview and the exported file always match.
 */
class Timeline(private val a: Analysis, private val look: Look) {
    class Cut(
        val beat: Float, val scene: Scene, val seed: FloatArray, val palette: Palette, val swap: Boolean, val turn: Float,
        val lens: Lens, val tone: Tone, val lensSeed: FloatArray, val fuse: Fuse, val mate: Scene, val mateSeed: FloatArray,
        val morph: Morph, val morphSeed: Float, val drop: Boolean,
    ) {
        /** The transition into this scene runs from beat - [lead] to beat + [tail]. */
        var lead = 0f
        var tail = 0f
    }

    val cuts: List<Cut> = plan()

    /** One hit of a [Move], at its loudest at [at] seconds. */
    class Hit(val at: Float, val move: Move, val strength: Float, val seed0: Float, val seed1: Float)
    private class Flip(val from: Float, val to: Float, val seed0: Float, val seed1: Float)
    private class Rig(val from: Float, val to: Float, val kind: Int, val strength: Float, val seed0: Float, val seed1: Float)

    private val flips = ArrayList<Flip>()
    private val inks = ArrayList<Flip>()
    private val rigs = ArrayList<Rig>()
    val hits: List<Hit> = perform()

    /**
     * The performance on top of the scenes. A pattern of moves holds for four bars, the way a
     * drum loop does, then changes: busy enough to feel wild, regular enough to feel played.
     */
    private fun perform(): List<Hit> {
        val rnd = Random(look.seed xor 0x5EED)
        val out = ArrayList<Hit>()
        val recent = ArrayDeque<Move>()
        val recentRigs = ArrayDeque<Int>()
        fun pick(): Move {
            val free = Move.entries.filter { it !in recent }
            var r = rnd.nextFloat() * free.sumOf { it.odds.toDouble() }.toFloat()
            val m = free.firstOrNull { r -= it.odds; r <= 0f } ?: free.last()
            recent.addLast(m); if (recent.size > 6) recent.removeFirst()
            return m
        }
        fun kick(beat: Float): Float {
            val t = a.timeOfBeat(beat.toDouble())
            val i = a.kicks.lastAt(t + 0.06f)
            return if (i >= 0 && a.kicks.times[i] > t - 0.06f) a.kicks.strengths[i] else 0f
        }
        for (s in a.sections) {
            val length = s.toBeat - s.fromBeat
            var at = 0
            while (at < length) {
                val end = min(length, at + 16)
                val hard = when (s.type) { SectionType.CALM -> 0.22f; SectionType.BUILD -> 0.7f; SectionType.GROOVE -> 0.8f; SectionType.DROP -> 1f }
                // One bar in eight half-beat steps: which move, if any, falls on each
                val main = pick(); val answer = pick(); val spice = pick()
                val steps = arrayOfNulls<Move>(8)
                if (s.type == SectionType.CALM) steps[0] = main
                else {
                    steps[0] = main; steps[2] = answer; steps[4] = main; steps[6] = if (rnd.nextFloat() < 0.5f) answer else spice
                    for (i in intArrayOf(1, 3, 5, 7)) if (rnd.nextFloat() < (0.12f + 0.38f * look.chaos) * hard * hard) steps[i] = spice
                }
                val s0 = FloatArray(8) { rnd.nextFloat() }; val s1 = FloatArray(8) { rnd.nextFloat() }
                for (b in at until end) for (half in 0..1) {
                    val beat = s.fromBeat + b + half * 0.5f
                    val left = length - b - half * 0.5f
                    val i = (b % 4) * 2 + half
                    var m = steps[i]
                    var push = (if (half == 0) 0.45f + 0.55f * kick(beat) else 0.55f) * hard
                    if (s.type == SectionType.BUILD) {
                        // The last bars before a drop fill up
                        if (left <= 8f && m == null) m = spice
                        push *= 0.45f + 0.75f * (1f - left / length)
                    }
                    if (b == 0 && half == 0 && s.type == SectionType.DROP) push = 1.25f
                    // The last bar of four breaks out of the pattern
                    if (b % 16 >= 14 && s.type != SectionType.CALM) { m = Move.entries[(b * 5 + half * 3 + (s0[0] * 50).toInt()) % Move.entries.size]; push *= 1.1f }
                    if (m == null || look.chaos < 0.02f) continue
                    out.add(Hit(a.timeOfBeat(beat.toDouble()), m, look.chaos * push, s0[i], s1[i]))
                    if (s.type == SectionType.BUILD && left <= 2f)
                        out.add(Hit(a.timeOfBeat(beat + 0.25), answer, look.chaos * push * 0.8f, s1[i], s0[i]))
                }
                if (s.type != SectionType.CALM) {
                    // At most one colour flip every two beats
                    val first = 1 + rnd.nextInt(2) * 2
                    if (rnd.nextFloat() < 0.75f * look.chaos * hard) for (b in at + first until end step if (rnd.nextFloat() < 0.4f) 4 else 8)
                        flips.add(Flip(s.fromBeat + b.toFloat(), s.fromBeat + b + (if (rnd.nextFloat() < 0.6f) 0.5f else 1f), rnd.nextFloat(), rnd.nextFloat()))
                    if (rnd.nextFloat() < 0.55f * look.chaos * hard) {
                        val from = s.fromBeat + at + 4f * rnd.nextInt(3)
                        inks.add(Flip(from, from + 4f, 0f, 0f))
                    }
                }
                val kinds = if (s.type == SectionType.CALM) listOf(1, 3, 6) else listOf(1, 2, 3, 4, 5, 6)
                val k = (kinds.filter { it !in recentRigs }.ifEmpty { kinds }).random(rnd)
                recentRigs.addLast(k); if (recentRigs.size > 3) recentRigs.removeFirst()
                rigs.add(Rig((s.fromBeat + at).toFloat(), (s.fromBeat + end).toFloat(), k, when (s.type) { SectionType.CALM -> 0.45f; SectionType.DROP -> 1f; else -> 0.8f }, rnd.nextFloat(), rnd.nextFloat()))
                at = end
            }
        }
        out.sortBy { it.at }
        return out
    }

    /** Strength of a hit at [t]: it swells for a moment, lands, and is gone before the next. */
    private fun swell(h: Hit, next: Float, t: Float): Float {
        val into = t - h.at
        if (into < 0f) return h.strength * ease(1f + into / RISE)
        val room = ease((next - t) / 0.12f)
        return h.strength * exp(-into / h.move.decay) * room
    }

    private fun ease(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    /** Fades something in and out over [edge] beats at both ends. */
    private fun window(beat: Float, from: Float, to: Float, edge: Float) = ease((beat - from + edge) / edge) * ease((to - beat) / edge)

    private fun performAt(t: Float, beat: Float, f: Frame) {
        var lo = 0
        var hi = hits.size - 1
        var last = -1
        while (lo <= hi) { val mid = (lo + hi) ushr 1; if (hits[mid].at <= t) { last = mid; lo = mid + 1 } else hi = mid - 1 }
        for (slot in 0..1) {
            val h = hits.getOrNull(last + slot)
            if (h == null) { f.move[slot] = 0; f.moveNow[slot] = 0f; f.moveWas[slot] = 0f; continue }
            val next = hits.getOrNull(last + slot + 1)?.at ?: (h.at + 9f)
            f.move[slot] = h.move.ordinal + 1
            f.moveNow[slot] = swell(h, next, t)
            f.moveWas[slot] = swell(h, next, t - 0.014f)
            f.moveSeed[slot * 2] = h.seed0
            f.moveSeed[slot * 2 + 1] = h.seed1
        }
        f.flip = 0f
        for (x in flips) if (beat > x.from - 0.2f && beat < x.to) { f.flip = window(beat, x.from, x.to, 0.18f); f.flipSeed[0] = x.seed0; f.flipSeed[1] = x.seed1 }
        f.ink = 0f
        for (x in inks) if (beat > x.from - 0.5f && beat < x.to) f.ink = 0.85f * window(beat, x.from, x.to, 0.5f)
        f.rig = 0
        f.lights = 0f
        val r = rigs.lastOrNull { it.from <= beat } ?: return
        f.rig = r.kind
        f.lights = look.lights * r.strength * ease((beat - r.from) / 0.5f + 0.15f) * ease((r.to - beat) / 0.5f + 0.15f)
        f.rigSeed[0] = r.seed0
        f.rigSeed[1] = r.seed1
    }

    /** Loudness of one band between two beats, compared with the whole track. 1 is average. */
    private class Band(private val curve: FloatArray, private val rate: Float) {
        private val sum = DoubleArray(curve.size + 1).also { s -> for (i in curve.indices) s[i + 1] = s[i] + curve[i] }
        private val mean = (sum[curve.size] / max(1, curve.size)).coerceAtLeast(1e-4)
        fun between(t0: Float, t1: Float): Float {
            val i = (t0 * rate).toInt().coerceIn(0, curve.size)
            val j = (t1 * rate).toInt().coerceIn(i, curve.size)
            return if (j <= i) 1f else ((sum[j] - sum[i]) / (j - i) / mean).toFloat().coerceIn(0f, 2.5f)
        }
    }

    private fun plan(): List<Cut> {
        val rnd = Random(look.seed)
        val pool = look.scenes.ifEmpty { Scene.entries.toSet() }.toList()
        val out = ArrayList<Cut>()
        val low = Band(a.low, a.rate); val mid = Band(a.mid, a.rate); val high = Band(a.high, a.rate)
        val lastUse = HashMap<Scene, Int>()
        var used = 0
        val colors = ArrayList<Palette>()
        var palette = look.palette
        val recentLens = ArrayDeque<Lens>()
        val recentTone = ArrayDeque<Tone>()
        var lastMorph: Morph? = null
        var drops = 0

        fun <T> draw(items: List<T>, weight: (T) -> Float): T {
            val w = FloatArray(items.size) { max(0f, weight(items[it])) }
            var r = rnd.nextFloat() * w.sum()
            for (i in items.indices) { r -= w[i]; if (r <= 0f && w[i] > 0f) return items[i] }
            return items[w.indices.maxByOrNull { w[it] } ?: 0]
        }

        /** Picks a scene that suits the next stretch of music and has not been seen for a long time. */
        fun choose(hardness: Float, from: Float, to: Float, except: Scene? = null): Scene {
            val t0 = a.timeOfBeat(from.toDouble()); val t1 = a.timeOfBeat(to.toDouble())
            val l = low.between(t0, t1) - 1f; val m = mid.between(t0, t1) - 1f; val h = high.between(t0, t1) - 1f
            val s = draw(if (except != null && pool.size > 1) pool - except else pool) { x ->
                val fit = x.calm + (x.hard - x.calm) * hardness
                val ears = exp(1.5f * (x.low * l + x.mid * m + x.high * h))
                val ago = lastUse[x]?.let { (used - it) / (pool.size * 0.85f) } ?: 1f
                (fit * fit * fit + 0.004f) * ears * (min(1f, ago).pow(9) + 1e-7f)
            }
            lastUse[s] = used++
            return s
        }

        /** A new palette for each phrase when "all palettes" is on. */
        fun nextPalette() {
            if (look.palette.id != Palette.MIX) return
            if (colors.isEmpty()) { colors.addAll(Palette.loud.shuffled(rnd)); if (colors.last() == palette && colors.size > 1) colors.add(0, colors.removeAt(colors.size - 1)) }
            palette = colors.removeAt(colors.size - 1)
        }

        fun cut(beat: Float, length: Float, hardness: Float, drop: Boolean = false) {
            val scene = choose(hardness, beat, beat + length)
            var fuse = Fuse.NONE
            var mate = scene
            if (length >= 4f && rnd.nextFloat() < (0.25f + 0.35f * hardness * look.chaos) * look.variety && pool.size > 1) {
                fuse = draw(Fuse.entries) { if (it == Fuse.NONE) 0f else if (it.busy) 1.6f * hardness * look.chaos else if (it == Fuse.EXPOSURE) 0.4f else 1f }
                mate = choose(hardness, beat, beat + length, except = scene)
            }
            var tone = Tone.PLAIN
            if (rnd.nextFloat() < 0.42f * look.variety) tone = draw(Tone.entries) { if (it in recentTone) 0f else it.odds }
            var lens = Lens.PLAIN
            if (rnd.nextFloat() < (if (fuse == Fuse.NONE) 0.70f else 0.25f) * look.variety)
                // Fine print over a busy frame turns to mush, so only one of the two at a time
                lens = draw(Lens.entries) { if (it in recentLens || (it.busy && (tone.fine || fuse != Fuse.NONE))) 0f else it.odds }
            if (tone != Tone.PLAIN) { recentTone.addLast(tone); if (recentTone.size > 3) recentTone.removeFirst() }
            if (lens != Lens.PLAIN) { recentLens.addLast(lens); if (recentLens.size > 6) recentLens.removeFirst() }
            val options = Morph.entries.filter { it != lastMorph && (hardness > 0.3f || it.calm) }
            val m = options[rnd.nextInt(options.size)]
            lastMorph = m
            out.add(
                Cut(
                    beat, scene,
                    seed = FloatArray(4) { rnd.nextFloat() },
                    palette = palette,
                    swap = look.colorMode != ColorMode.FIXED && out.size % 2 == 1,
                    turn = if (look.colorMode == ColorMode.DROPS) drops * 137.5f else 0f,
                    lens = lens, tone = tone, lensSeed = FloatArray(2) { rnd.nextFloat() },
                    fuse = fuse, mate = mate, mateSeed = FloatArray(4) { rnd.nextFloat() },
                    morph = m, morphSeed = rnd.nextFloat(), drop = drop,
                )
            )
        }

        for (s in a.sections) {
            val length = s.toBeat - s.fromBeat
            if (length <= 0) continue
            if (s.type == SectionType.DROP) drops++
            val hardness = when (s.type) {
                SectionType.CALM -> 0.2f
                SectionType.BUILD -> 0.8f
                SectionType.GROOVE -> 0.9f
                SectionType.DROP -> 1f
            }
            if (s.type == SectionType.BUILD) {
                // Scenes change faster and faster until the drop
                nextPalette()
                val floorLen = if (look.cutRate == CutRate.FAST) 2f else 4f
                var at = 0f
                while (at < length - 0.01f) {
                    val left = length - at
                    var len = when {
                        left > 8 -> 8f
                        else -> 4f
                    } * look.cutRate.factor
                    len = min(max(len, floorLen), left)
                    cut(s.fromBeat + at, len, hardness)
                    at += len
                }
                continue
            }
            var at = 0f
            while (at < length - 0.01f) {
                // Colours hold for a phrase of 32 beats, so the changing scenes still belong together
                nextPalette()
                val end = min(length.toFloat(), at + 32f)
                while (at < end - 0.01f) {
                    val base = when (s.type) {
                        SectionType.DROP -> if (at < 16f) 8f else 16f
                        else -> 16f
                    }
                    var len = max(1f, base * look.cutRate.factor)
                    len = min(len, end - at)
                    if (length - at - len < 2f) len = length - at
                    cut(s.fromBeat + at, len, hardness, s.type == SectionType.DROP && at == 0f)
                    at += len
                }
            }
        }
        if (out.isEmpty()) cut(0f, 16f, 0f)
        for (i in 1 until out.size) {
            // Less than half of each neighbour, so every scene has a moment to itself
            val before = (out[i].beat - out[i - 1].beat) * 0.43f
            val after = ((if (i + 1 < out.size) out[i + 1].beat else out[i].beat + 16f) - out[i].beat) * 0.43f
            val c = out[i]
            c.lead = min(before, look.blend.beats * if (c.drop) 1.5f else 1f)
            c.tail = min(after, look.blend.beats * if (c.drop) 0.6f else 1f)
        }
        return out
    }

    /** The last scene whose transition has begun. */
    private fun cutAt(beat: Float): Int {
        var lo = 0
        var hi = cuts.size - 1
        var found = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cuts[mid].beat - cuts[mid].lead <= beat) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }

    private fun paint(l: Layer, c: Cut, beat: Float) {
        l.scene = c.scene
        c.seed.copyInto(l.seed)
        l.beats = max(0f, beat - (c.beat - c.lead))
        l.lens = c.lens
        l.tone = c.tone
        c.lensSeed.copyInto(l.lensSeed)
        l.fuse = c.fuse
        l.mate = c.mate
        c.mateSeed.copyInto(l.mateSeed)
        if (look.colorMode != ColorMode.BEAT) { tint(c, 0f, false, l.colors); return }
        // Every two beats the colours lurch somewhere else. A palette someone chose keeps its hues and only trades places.
        val at = (beat + 0.15f) / 2f
        val step = floor(at).toInt()
        val g = ease((at - step) * 2f / 0.3f)
        val mixed = look.palette.id == Palette.MIX
        tint(c, if (mixed) hue(step) else 0f, !mixed && step % 2 == 0, l.colors)
        if (g < 1f) {
            tint(c, if (mixed) hue(step - 1) else 0f, !mixed && step % 2 != 0, before)
            for (i in 3..8) l.colors[i] = before[i] + (l.colors[i] - before[i]) * g
        }
    }

    private val before = FloatArray(12)

    /** The colours of [c], turned round the colour circle and kept apart from one another. */
    private fun tint(c: Cut, turn: Float, trade: Boolean, out: FloatArray) {
        val p = c.palette
        val swap = c.swap != trade
        Tint.linear(p.bg, out, 0)
        Tint.linear(if (swap) p.second else p.main, out, 3)
        Tint.linear(if (swap) p.main else p.second, out, 6)
        Tint.linear(p.light, out, 9)
        val all = c.turn + turn
        if (all != 0f) {
            Tint.rotate(out, 3, all)
            Tint.rotate(out, 6, all)
        }
        if (p.id != Palette.CUSTOM) Tint.separate(out)
    }

    /** Jumps of a third or half of the colour circle, coming home once a bar. */
    private fun hue(step: Int): Float = when (Math.floorMod(step, 2)) { 0 -> 0f; else -> JUMPS[Math.floorMod(step / 2, JUMPS.size)] }

    fun fill(t: Float, f: Frame) {
        val beat = a.beatAt(t + 0.004f).toFloat()
        val index = cutAt(beat)
        val c = cuts[index]
        val s = a.sectionAt(beat.toDouble())
        f.time = t
        f.beat = beat

        // Halfway through falls exactly on the beat, and that is also where it moves fastest
        val span = beat - c.beat
        val u = when {
            index == 0 -> 1f
            span < 0f -> 0.5f + 0.5f * span / max(c.lead, 0.01f)
            else -> 0.5f + 0.5f * span / max(c.tail, 0.01f)
        }.coerceIn(0f, 1f)
        val swell: Float
        if (u < 1f) {
            f.mix = 0.5f - 0.5f * cos(PI.toFloat() * u)
            paint(f.from, cuts[index - 1], beat)
            paint(f.to, c, beat)
            f.morph = c.morph
            f.morphSeed = c.morphSeed
            swell = 16f * u * u * (1f - u) * (1f - u)
        } else {
            f.mix = 0f
            paint(f.from, c, beat)
            swell = 0f
        }
        for (i in 0..11) f.colors[i] = if (f.mix > 0f) f.from.colors[i] * (1f - f.mix) + f.to.colors[i] * f.mix else f.from.colors[i]
        for (i in 0..2) f.light[i] = f.colors[9 + i]
        performAt(t + 0.004f, beat, f)
        // A scene change is an effect of its own, so the moves step back for it
        for (i in 0..1) { f.moveNow[i] *= 1f - 0.5f * swell; f.moveWas[i] *= 1f - 0.5f * swell }
        f.contrast = look.contrast

        f.kick = a.kickAt(t + 0.004f)
        f.hat = a.hatAt(t + 0.004f)
        f.bass = a.curve(a.low, t)
        f.mid = a.curve(a.mid, t)
        f.high = a.curve(a.high, t)
        f.energy = a.curve(a.energy, t)
        f.travel = a.curve(a.travel, t)

        f.build = 0f
        f.drop = 0f
        var hit = 0f
        for (x in a.sections) {
            if (beat < x.fromBeat) break
            val into = beat - x.fromBeat
            if (x.type == SectionType.BUILD) {
                // Rises through the build-up, then lets go over a beat instead of snapping back
                val len = (x.toBeat - x.fromBeat).toFloat()
                f.build = max(f.build, if (into <= len) into / len else exp(-(into - len) * 3f))
            } else if (x.type == SectionType.DROP && into < 40f) {
                val rise = (into / 0.3f).coerceAtMost(1f).let { it * it * (3f - 2f * it) }
                f.drop = max(f.drop, x.strength * rise * exp(-into / 2.2f))
                hit = max(hit, x.strength * rise * exp(-into * 1.6f))
            }
        }

        // Transitions carry their own distortion, so glitches only season them; plus a fill on the last beat of every fourth bar
        val inPhrase = Math.floorMod(floor(beat).toInt(), 16)
        val frac = beat - floor(beat)
        val fill = if (inPhrase == 15 && s != null && s.type != SectionType.CALM) 0.6f * sin(PI.toFloat() * frac) else 0f
        f.glitch = look.glitch * min(1f, 0.22f * swell + fill + 0.8f * f.drop + 0.35f * f.build * f.build * f.kick + (if (s?.type == SectionType.CALM) 0f else 0.45f * look.chaos * f.hat * f.energy))
        f.smear = look.smear * min(1f, 0.32f * swell + 0.35f * fill + 0.25f * f.drop)
        f.glow = look.glow * (0.75f + 0.35f * f.kick + 0.5f * f.drop + 0.25f * swell)
        f.grain = look.grain

        // Flashes stay at one per beat (about two a second) unless the slider is pushed past 70 %
        val strobe = if (look.flash > 0.7f) 2f else 1f
        val pulse = exp(-(beat * strobe - floor(beat * strobe)) * 5f)
        val rising = if (s?.type == SectionType.BUILD) f.build * f.build * f.build else 0f
        f.flash = look.flash * min(1f, hit * 1.1f + 0.45f * rising * pulse)

        val lift = look.punch * (0.10f * f.kick * (0.4f + 0.6f * f.energy) + 0.10f * f.drop)
        f.zoom = 1f + lift - look.punch * 0.10f * f.build * f.build
        val sh = look.punch * (0.030f * f.drop + 0.012f * f.kick * f.energy)
        f.shakeX = sh * noise(t * 23f)
        f.shakeY = sh * noise(t * 19f + 71f)
    }

    private fun noise(x: Float): Float {
        val i = floor(x)
        val u = x - i
        val s = u * u * (3 - 2 * u)
        return hash(i) * (1 - s) + hash(i + 1) * s
    }

    private fun hash(x: Float): Float {
        var h = x.toInt() * 374761393 + 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 32767.5f - 1f
    }

    private companion object {
        /** Seconds a move takes to swell. */
        const val RISE = 0.075f
        val JUMPS = floatArrayOf(110f, 180f, 250f, 145f)
    }
}
