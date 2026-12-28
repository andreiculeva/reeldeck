package io.github.andreiculeva.reeldeck.visual.media

import io.github.andreiculeva.reeldeck.R
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

/** Adds up what a long job spends its time on, so that the app can say what holds it up. */
class Meter {
    /** The first three are chips being waited for; the others are the processor's own work. */
    enum class Part(val label: Int) {
        DECODER(R.string.part_decoder), GRAPHICS(R.string.part_graphics), ENCODER(R.string.part_encoder),
        DRAWING(R.string.part_drawing), STARTING(R.string.part_starting),
        REST(R.string.part_rest),
    }

    private val spent = AtomicLongArray(Part.entries.size)
    private val total = AtomicLong()

    /** One of these per thread. Each [to] books the time since the previous one. */
    inner class Clock {
        private var mark = System.nanoTime()

        fun to(p: Part) {
            val now = System.nanoTime()
            spent.addAndGet(p.ordinal, now - mark)
            total.addAndGet(now - mark)
            mark = now
        }

        /** Books the time since the last call to [p], except for [waited] and [encoded], which were spent waiting for chips. */
        fun split(waited: Long, encoded: Long, p: Part) {
            to(p)
            spent.addAndGet(p.ordinal, -waited - encoded)
            spent.addAndGet(Part.GRAPHICS.ordinal, waited)
            spent.addAndGet(Part.ENCODER.ordinal, encoded)
        }
    }

    /** Percent of the time, the largest first and the rest last, or nothing while it is too early to say. */
    fun shares(): List<Pair<Part, Int>> {
        val sum = total.get()
        if (sum < 3_000_000_000L) return emptyList()
        val all = Part.entries.filter { it != Part.REST }.map { it to (spent.get(it.ordinal) * 100.0 / sum + 0.5).toInt().coerceIn(0, 100) }
        val shown = all.filter { it.second >= 2 }.sortedByDescending { it.second }
        val rest = 100 - shown.sumOf { it.second }
        return if (rest >= 2) shown + (Part.REST to rest) else shown
    }
}
