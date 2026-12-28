package io.github.andreiculeva.reeldeck.visual.media

import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.util.TreeSet
import java.util.concurrent.CancellationException
import kotlin.concurrent.thread

/** Thrown inside a [Hand] that has been told to stop. */
internal class Dismissed : Exception()

/** Makes parts of a video on the thread of one [Hand]. */
internal interface Maker {
    /** Calls [Hand.beat] at least once per frame. */
    fun make(i: Int, me: Hand): Parcel

    /** On its own thread, when there is nothing more to do. */
    fun close()

    /** From another thread, when this one no longer answers: takes its tools away, which usually wakes it. */
    fun snatch()
}

/** A thread that makes one part after another, and lets others see that it is alive. */
internal class Hand(private val relay: Relay, n: Int) : Thread("hand-$n") {
    @Volatile var quit = false
    /** The part in the works, or -1. */
    @Volatile var part = -1
    /** Microseconds of that part that are done. */
    @Volatile var gone = 0L
        private set
    @Volatile private var seen = SystemClock.uptimeMillis()
    @Volatile private var longest = 0L
    @Volatile private var frames = 0
    @Volatile private var maker: Maker? = null

    /** Says that the work goes on, and that [done] microseconds of the part are finished. */
    fun beat(done: Long) {
        if (quit) throw Dismissed()
        var now = SystemClock.uptimeMillis()
        if (done > gone) {
            frames++
            longest = maxOf(longest, now - seen)
            // To keep the phone cool, rest as long as the work took
            if (relay.gentle) { sleep((now - seen).coerceIn(4, 120)); now = SystemClock.uptimeMillis() }
        }
        seen = now
        gone = done
    }

    fun excuse() { seen = SystemClock.uptimeMillis() }
    fun begin(i: Int) { part = i; gone = 0; excuse() }

    /** Slow phones get more time, judged by the slowest frame so far, and so does everybody at the start of a part. */
    fun stuck(now: Long): Boolean = part >= 0 && now - seen > maxOf(if (frames < 10) 45_000L else if (gone == 0L) 30_000L else 12_000L, minOf(longest * 6, 90_000L))

    fun snatch() { val m = maker ?: return; thread(isDaemon = true, name = "snatch") { runCatching { m.snatch() } } }

    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        try {
            while (true) {
                val i = relay.take(this)
                if (i < 0) return
                try {
                    val m = maker ?: relay.maker().also { maker = it }
                    relay.give(this, i, m.make(i, this))
                } catch (e: Throwable) {
                    // Nothing of it is trusted after a failure
                    maker?.let { runCatching { it.close() } }
                    maker = null
                    if (quit || e is Dismissed) return
                    Log.w("Reeldeck", "Part $i failed", e)
                    val wait = relay.fail(this, i, e)
                    sleep(wait)
                }
            }
        } catch (_: InterruptedException) {
            // Told to stop
        } finally {
            maker?.let { runCatching { it.close() } }
        }
    }
}

/**
 * Has the parts of a video made by several [Hand]s and passes them on in order. This thread never
 * touches a codec or the graphics chip, because those can stop answering for good. It watches the
 * hands instead: one that has gone silent is left behind, and a fresh one makes its part again.
 */
internal class Relay(private val job: Job, private val count: Int, from: Int, private var hands: Int, private val length: (Int) -> Long, val maker: () -> Maker) {
    private val lock = Object()
    private val ready = HashMap<Int, Parcel>()
    private val again = TreeSet<Int>()
    private val tries = IntArray(count)
    private val crew = ArrayList<Hand>()
    private var hired = 0
    private var next = from
    private var poured = from
    private var made = (0 until from).sumOf { length(it) }
    private var trouble: Throwable? = null

    val gentle get() = job.item.gentle

    /** Microseconds of video that are done. */
    val done: Long get() = synchronized(lock) { made + crew.sumOf { if (it.part >= 0) it.gone else 0L } }

    /** The next part for [h], or -1 when it should go home. Finished parts wait in memory, so nobody runs far ahead. */
    fun take(h: Hand): Int = synchronized(lock) {
        while (!h.quit) {
            val i = again.firstOrNull() ?: next
            if (i < count && i <= poured + hands) {
                if (!again.remove(i)) next++
                h.begin(i)
                return i
            }
            lock.wait(500)
        }
        -1
    }

    fun give(h: Hand, i: Int, p: Parcel) = synchronized(lock) {
        if (h.quit) return
        h.part = -1
        ready[i] = p
        made += length(i)
        lock.notifyAll()
    }

    /** Returns how long to wait before trying again. */
    fun fail(h: Hand, i: Int, e: Throwable): Long = synchronized(lock) {
        if (h.quit) return 0
        h.part = -1
        back(i, e)
        500L * tries[i]
    }

    private fun back(i: Int, e: Throwable) {
        again.add(i)
        if (++tries[i] >= 4) trouble = e
        lock.notifyAll()
    }

    /**
     * Looks after the hands and does nothing else, so that only one thing can hold it up: the phone
     * putting the whole app to sleep. Then nobody gets blamed for the time that passed.
     */
    private fun watch() {
        var tick = SystemClock.uptimeMillis()
        try {
            while (true) {
                Thread.sleep(250)
                val now = SystemClock.uptimeMillis()
                synchronized(lock) {
                    if (now - tick > 4000) crew.forEach { it.excuse() }
                    crew.filter { it.stuck(now) }
                }.forEach { replace(it) }
                tick = now
            }
        } catch (_: InterruptedException) { }
    }

    /** [pour] gets every part in order; [idle] is called several times a second in between. */
    fun run(pour: (Int, Parcel) -> Unit, idle: () -> Unit) {
        val watch = thread(isDaemon = true, name = "watch") { watch() }
        try {
            while (poured < count) {
                if (job.cancelled || Thread.interrupted()) throw CancellationException()
                if (job.paused) {
                    if (synchronized(lock) { crew.isNotEmpty() }) { dismiss(); Log.i("Reeldeck", "Paused at part $poured of $count") }
                    idle()
                    Thread.sleep(150)
                    continue
                }
                synchronized(lock) { while (crew.size < minOf(hands, count - poured)) crew.add(Hand(this, hired++).also { it.start() }) }
                val t = synchronized(lock) { trouble.also { trouble = null } }
                if (t != null) {
                    // With nothing made yet, another way of doing it may work. Later on, what is there is worth keeping.
                    if (poured == 0 && ready.isEmpty()) throw IllegalStateException("It does not work this way", t)
                    Log.w("Reeldeck", "Part after part fails, pausing", t)
                    tries.fill(0)
                    job.troubled = true
                    job.paused = true
                    continue
                }
                val p = synchronized(lock) { ready.remove(poured) ?: run { lock.wait(150); ready.remove(poured) } }
                idle()
                if (p != null) {
                    pour(poured, p)
                    synchronized(lock) { poured++; lock.notifyAll() }
                }
            }
        } finally {
            watch.interrupt()
            dismiss()
        }
    }

    private fun replace(h: Hand) {
        synchronized(lock) { if (h.quit) return }
        Log.w("Reeldeck", "Part ${h.part} stopped answering, starting it again")
        // What everybody is waiting for right now, to find the reason later
        for ((t, stack) in Thread.getAllStackTraces()) if (t.name.startsWith("hand-") || t.name in listOf("decoder", "encoder", "frames", "snatch"))
            Log.w("Reeldeck", "  ${t.name} ${if (t === h) "(stuck) " else ""}${t.state}: " + stack.take(7).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" })
        synchronized(lock) {
            h.quit = true
            crew.remove(h)
            if (h.part >= 0) back(h.part, IllegalStateException("Part ${h.part} stopped answering"))
            // Perhaps the phone cannot take this many at once
            if (++job.rescues >= 2 && hands > 1) hands--
        }
        h.interrupt()
        h.snatch()
    }

    /** Sends everybody home. Their unfinished parts are made again later. */
    private fun dismiss() {
        synchronized(lock) {
            for (h in crew) { h.quit = true; if (h.part >= 0) again.add(h.part) }
            lock.notifyAll()
        }
        val home = synchronized(lock) { crew.toList().also { crew.clear() } }
        home.forEach { it.interrupt() }
        val end = SystemClock.uptimeMillis() + 2500
        for (h in home) h.join(maxOf(1, end - SystemClock.uptimeMillis()))
        val left = home.filter { it.isAlive }
        left.forEach { it.snatch() }
        left.forEach { it.join(1000) }
    }
}

/** Lets the phone test, which runs on an emulator, have parts get stuck on purpose. */
internal object Trial {
    private val stuck = HashSet<Int>()

    private fun wish(name: String) = runCatching { Runtime.getRuntime().exec(arrayOf("getprop", "debug.reeldeck.$name")).inputStream.bufferedReader().readText().trim() }.getOrDefault("")

    /** An emulator draws the preview without any graphics chip, which takes minutes from everything else. */
    val blind by lazy { Encoders.emulator && wish("blind") == "1" }

    /** Never returns if this part is to get stuck, whatever happens to its thread. */
    fun maybe(part: Int) {
        if (!Encoders.emulator) return
        val wish = wish("stick")
        if (wish != "all" && wish != "$part+" && (wish.toIntOrNull() != part || !synchronized(stuck) { stuck.add(part) })) return
        Log.w("Reeldeck", "Part $part gets stuck on purpose")
        while (true) try { Thread.sleep(1000) } catch (_: InterruptedException) { }
    }
}
