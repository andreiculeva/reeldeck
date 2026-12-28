package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import io.github.andreiculeva.reeldeck.R
import io.github.andreiculeva.reeldeck.visual.Signal
import java.util.concurrent.CancellationException

/**
 * Works through the videos on the [Shelf], one after another. The work runs on its own thread and
 * belongs to the app, not to the screen: [WorkService] keeps the app alive while it runs. Main thread only.
 */
object Exports {
    /**
     * [speed] is how many seconds of video are done per second right now, [average] since the start,
     * [dark] while the screen was off; 0 while that is not clear yet. [rescues] counts how often
     * something got stuck and was started again; [troubled] is set if that did not help.
     */
    class Running(
        val item: Shelf.Item, val progress: Float, val secondsLeft: Int, val speed: Float, val average: Float, val dark: Float,
        val paused: Boolean, val troubled: Boolean, val rescues: Int,
    )

    /** A video that has just been finished. */
    class Done(val item: Shelf.Item, val result: ExportResult, val took: Int)

    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var worker: Thread? = null
    private val leaving = HashMap<String, Thread>()
    @Volatile private var pulse = 0L

    /** What is being worked on right now, or null. */
    var running: Running? = null
        private set
    /** The last finished video, until somebody has seen it. */
    var done: Done? = null
    /** Called whenever any of this, or the list of unfinished videos, changes. */
    val onChange = Signal()

    /** What the time goes to, in percent. */
    val shares get() = job?.meter?.shares() ?: emptyList()

    /** Puts a new video at the end of the line. */
    fun add(context: Context, i: Shelf.Item) {
        Shelf.add(i)
        next(context)
        changed()
    }

    /** Lets a video that was interrupted go on, before the ones that wait. */
    fun go(context: Context, i: Shelf.Item, asked: Boolean = true) {
        if (asked) { i.crashes = 0; i.carriedOn = Why.NONE }
        i.state = Shelf.State.WAITING
        i.paused = false
        i.why = Why.NONE
        Shelf.remove(i)
        Shelf.add(i, first = true)
        next(context)
        changed()
    }

    /** Begins with the next one if nothing is being worked on. */
    private fun next(context: Context) {
        if (job != null || running != null) return
        val app = context.applicationContext
        val i = Shelf.next() ?: return
        i.state = Shelf.State.WORKING
        Shelf.save()
        running = Running(i, i.percent / 100f, -1, 0f, 0f, 0f, false, false, 0)
        WorkService.start(app)
        pulse = SystemClock.uptimeMillis()
        val before = worker
        worker = Thread({
            // Without this, Android may move the work to the slowest cores once the app is hidden
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            // A cancelled job may still be putting its tools away
            runCatching { before?.join(8000) }
            var made: Done? = null
            var why = Why.NONE
            var mine: Job? = null
            try {
                val e = Orders.job(app, i, app.getString(R.string.small_suffix)).also { mine = it }
                main.post { if (running?.item === i) { job = e; e.paused = i.paused } else { e.cancelled = true } }
                val gauge = Gauge(app, e)
                val earlier = i.spent
                val r = e.run { p ->
                    if (!Shelf.items.contains(i)) e.cancelled = true
                    pulse = SystemClock.uptimeMillis()
                    i.spent = earlier + gauge.worked().toInt()
                    gauge.read(p)?.let { s -> main.post { if (running?.item === i) { note(i, p); running = s; changed() } } }
                }
                Log.i("Reeldeck", "Finished ${r.name}, ${r.bytes / 1000} kB, in ${gauge.worked().toInt()} s")
                made = Done(i, r, i.spent)
            } catch (_: CancellationException) {
                // Nobody is waiting for this any more
            } catch (x: Throwable) {
                // While it is being cancelled, all kinds of things break off
                if (mine?.cancelled != true) Log.e("Reeldeck", "Export failed", x)
                why = when {
                    isFull(x) -> Why.FULL
                    x is SoundNotSupported -> Why.SOUND
                    x is SourceGone || x is SecurityException || x is java.io.FileNotFoundException -> Why.GONE
                    i.compress -> Why.COMPRESS
                    else -> Why.EXPORT
                }
            }
            main.post { if (running?.item === i) leave(app, i, made, why) }
        }, "export").also { it.start() }
        watch(app, i, SystemClock.uptimeMillis())
    }

    private fun changed() { onChange.fire() }

    /** Should the app go down, this is how far it had got. */
    private fun note(i: Shelf.Item, p: Float) {
        val percent = (p * 100).toInt()
        if (percent != i.percent) { i.percent = percent; Shelf.save() }
    }

    private fun leave(app: Context, i: Shelf.Item, made: Done?, why: Why) {
        running = null
        job = null
        if (made != null) { done = made; Shelf.remove(app, i, published = true) }
        else if (why != Why.NONE) { i.state = Shelf.State.STOPPED; i.why = why; Shelf.save() }
        if (made != null || why != Why.NONE) WorkService.finished(app, i, made, why)
        next(app)
        changed()
    }

    /** The last resort: if even the thread that watches the others goes silent, the app does not stay locked. */
    private fun watch(app: Context, i: Shelf.Item, last: Long) {
        main.postDelayed({
            if (running?.item === i) {
                val now = SystemClock.uptimeMillis()
                // This one was late too, so the phone had stopped the whole app for a while
                if (now - last > 20_000) pulse = now
                if (now - pulse > 150_000) {
                    Log.e("Reeldeck", "The job itself has stopped answering")
                    job?.cancelled = true
                    worker?.interrupt()
                    leave(app, i, null, Why.STUCK)
                } else watch(app, i, now)
            }
        }, 5000)
    }

    /** Works out how fast a job goes, leaving out the time it was paused. */
    private class Gauge(app: Context, private val e: Job) {
        private val power = app.getSystemService(PowerManager::class.java)
        private val began = SystemClock.elapsedRealtime()
        private val marks = ArrayDeque<Pair<Float, Float>>()     // time and progress over the last twenty seconds
        private var shown = 0L
        private var first = -1f
        private var rest = 0f
        private var pausedAt = -1f
        private var darkTime = 0f
        private var darkDone = 0f
        private var before = 0f to 0f
        private var wasDark = false

        private fun spent() = (SystemClock.elapsedRealtime() - began) / 1000f
        fun worked() = spent() - rest

        fun read(p: Float): Running? {
            // A few times a second is enough, however fast the frames go by
            val now = SystemClock.elapsedRealtime()
            if (now - shown < 200 && p < 1f) return null
            shown = now
            if (first < 0) first = p
            if (e.paused) {
                if (pausedAt < 0) pausedAt = spent()
                return Running(e.item, p, -1, 0f, 0f, 0f, true, e.troubled, e.rescues)
            }
            if (pausedAt >= 0) { rest += spent() - pausedAt; pausedAt = -1f; marks.clear(); before = worked() to p; wasDark = false }
            val at = worked()
            val clear = at > 4f && (p - first) * e.seconds > 2f
            // After a pause, unfinished parts are made again, so the progress can step back
            if (marks.isNotEmpty() && p < marks.last().second) marks.clear()
            marks.addLast(at to p)
            // Phones hold back what runs while the screen is off, some of them a lot
            val dark = !power.isInteractive
            if (dark && wasDark && p >= before.second) { darkTime += at - before.first; darkDone += p - before.second }
            before = at to p
            wasDark = dark
            while (marks.size > 2 && marks[1].first < at - 20f) marks.removeFirst()
            val (since, from) = marks.first()
            val speed = if (at - since > 1f) (p - from) * e.seconds / (at - since) else 0f
            val left = if (clear && speed > 0f) ((1 - p) * e.seconds / speed).toInt() else -1
            return Running(
                e.item, p, left, if (clear) speed else 0f, if (clear) (p - first) * e.seconds / at else 0f, if (darkTime > 5f) darkDone * e.seconds / darkTime else 0f,
                false, false, e.rescues,
            )
        }
    }

    /** Takes effect at once, whatever state the work is in. It puts its tools away by itself. */
    fun cancel(context: Context, i: Shelf.Item) {
        val app = context.applicationContext
        if (running?.item === i) {
            job?.cancelled = true
            worker?.interrupt()
            running = null
            job = null
        }
        Shelf.remove(app, i, published = false)
        next(app)
        changed()
    }

    /** Puts the running one aside. What is done stays, and it can go on later. */
    fun stop(context: Context, i: Shelf.Item) {
        if (running?.item === i) {
            job?.cancelled = true
            worker?.let { it.interrupt(); leaving[i.id] = it }
            running = null
            job = null
        }
        i.state = Shelf.State.STOPPED
        i.why = Why.NONE
        Shelf.save()
        next(context.applicationContext)
        changed()
    }

    /** Pausing frees the phone's video chips; going on starts them afresh. */
    fun pause(on: Boolean) {
        val s = running ?: return
        s.item.paused = on
        Shelf.save()
        job?.let { it.troubled = false; it.paused = on }
        running = Running(s.item, s.progress, -1, 0f, 0f, 0f, on, false, s.rescues)
        changed()
    }

    /** Ends an interrupted video where it is, so that what is there can be watched. */
    fun keep(context: Context, i: Shelf.Item, then: (Boolean) -> Unit) {
        val app = context.applicationContext
        val before = leaving.remove(i.id)
        Thread {
            // It may have been stopped just now, and its thread is still putting things away
            runCatching { before?.join(10_000) }
            val r = runCatching { cutShort(app, i) }.onFailure { Log.w("Reeldeck", "Could not keep the finished part", it) }.getOrNull()
            main.post { if (r != null) { done = Done(i, r, 0); Shelf.remove(app, i, published = true) }; changed(); then(r != null) }
        }.start()
    }

    /**
     * After the app has started again: what was being worked on when it ended goes on by itself, unless
     * it was closed on purpose, paused, or keeps going down at the same place.
     */
    fun wake(context: Context, ending: Why) {
        val app = context.applicationContext
        for (i in Shelf.items.toList()) if (i.state == Shelf.State.WORKING && running?.item !== i) {
            val crashed = ending == Why.CRASH || ending == Why.FROZEN || ending == Why.MEMORY
            if (i.parts > i.partsAtCrash) i.crashes = 0
            i.partsAtCrash = i.parts
            if (crashed) i.crashes++
            // The faster ways come first; a phone that cannot take them gets the careful one
            if (i.crashes >= 2 && i.attempt == 0) i.attempt = 1
            i.state = Shelf.State.STOPPED
            i.why = ending
            if (ending != Why.CLOSED && !i.paused && i.crashes < 4) { i.carriedOn = ending; go(app, i, asked = false) }
            else Shelf.save()
        }
        next(app)
        changed()
    }

    private fun isFull(e: Throwable): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is ErrnoException && c.errno == OsConstants.ENOSPC) return true
            if (c.message?.contains("ENOSPC") == true) return true
            c = c.cause
        }
        return false
    }
}
