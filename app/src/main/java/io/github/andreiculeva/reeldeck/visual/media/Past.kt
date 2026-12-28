package io.github.andreiculeva.reeldeck.visual.media

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.MediaStore
import android.util.Log
import io.github.andreiculeva.reeldeck.visual.Signal
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * What became of the app the last time. If it goes down in the middle of a job, nothing of it is
 * left to say so. This asks Android afterwards why the app ended, and has the work taken up again.
 */
object Past {
    /** [why] the app was closed; [details] is for whoever fixes it. */
    class Ending(val why: Why, val details: String)

    /** What there is to tell, until somebody has been told. */
    @Volatile var ending: Ending? = null
        private set
    val onKnown = Signal()
    /** True until it is decided what happens with the work that was interrupted. */
    var waking = false
        private set

    private var began = 0L

    private fun prefs(c: Context) = c.getSharedPreferences("job", Context.MODE_PRIVATE)
    private fun report(c: Context) = File(c.filesDir, "crash.txt")

    /** When the app starts. Nothing can be running yet, so whatever is written down as being worked on was interrupted. */
    fun begin(app: Context) {
        began = System.currentTimeMillis()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { report(app).writeText("${stamp(System.currentTimeMillis())} in ${t.name}\n" + Log.getStackTraceString(e).take(9000)) }
            before?.uncaughtException(t, e)
        }
        Shelf.open(app)
        val broken = Shelf.items.firstOrNull { it.state == Shelf.State.WORKING }
        waking = broken != null
        // What a crash leaves behind in the notifications does not move any more
        if (broken == null) runCatching { app.getSystemService(NotificationManager::class.java).cancel(WorkService.NOTE) }
        val p = prefs(app)
        val seen = p.getLong("seen", 0)
        p.edit().clear().putLong("seen", System.currentTimeMillis()).apply()
        Thread({
            val found = runCatching { look(app, broken, seen) }.onFailure { Log.w("Reeldeck", "Could not find out how the app ended", it) }.getOrNull()
                ?: broken?.let { Ending(Why.SYSTEM, "") }
            if (found != null) Log.i("Reeldeck", "The app ended early: ${found.why}\n${found.details}")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                ending = found.takeIf { it?.why != Why.UPDATED }
                waking = false
                if (broken != null) Exports.wake(app, found!!.why)
                onKnown.fire()
            }
            runCatching { sweep(app) }.onFailure { Log.w("Reeldeck", "Could not look for unfinished files", it) }
        }, "past").start()
    }

    fun told() { ending = null }

    /** Deletes what is left of videos that were never finished. Nobody can see those files, but they can be huge. */
    private fun sweep(c: Context) {
        val m = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        // What has been begun since the app started is still being worked on
        val which = "${MediaStore.MediaColumns.IS_PENDING} = 1 AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaStore.MediaColumns.DATE_ADDED} < ?"
        val args = arrayOf(c.packageName, (began / 1000 - 1).toString())
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME)
        val rows = if (Build.VERSION.SDK_INT >= 30) c.contentResolver.query(m, columns, Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, which)
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }, null) else @Suppress("DEPRECATION") c.contentResolver.query(MediaStore.setIncludePending(m), columns, which, args, null)
        rows?.use {
            while (it.moveToNext()) {
                val uri = ContentUris.withAppendedId(m, it.getLong(0))
                if (Shelf.owns(uri)) continue
                val gone = c.contentResolver.delete(uri, null, null)
                Log.i("Reeldeck", "Unfinished file ${it.getString(1)} deleted: ${gone > 0}")
            }
        }
    }

    private fun stamp(t: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(t))

    private fun look(c: Context, job: Shelf.Item?, seen: Long): Ending? {
        val text = StringBuilder("Reeldeck ${c.packageManager.getPackageInfo(c.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" }}, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
        if (job != null) text.append("Job: ${if (job.compress) "compressing" else "exporting"} to ${Orders.size(job)}, at ${job.percent}%, ${job.parts} parts done, way ${job.attempt}, went down ${job.crashes} times before\n")
        var reason: Why? = null
        val own = report(c).takeIf { it.exists() }?.readText()
        if (own != null) { text.append(own).append('\n'); reason = Why.CRASH; report(c).delete() }
        if (Build.VERSION.SDK_INT >= 30) {
            val all = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 8).filter { it.timestamp > seen && it.pid != Process.myPid() }
            for (e in all) {
                val updated = Build.VERSION.SDK_INT >= 34 && e.reason == ApplicationExitInfo.REASON_PACKAGE_UPDATED || e.description.orEmpty().let { "PackageUpdate" in it || "installPackage" in it }
                val r = if (updated) Why.UPDATED to false else word(e.reason)
                // The newest that says something. Being updated or put away only matters if a job was running.
                if (reason == null && (r.second || job != null)) reason = r.first
                text.append("\n${stamp(e.timestamp)}: reason ${e.reason}, status ${e.status}, importance ${e.importance}, ${e.pss / 1024} MB, ${e.description ?: ""}\n")
                runCatching { e.traceInputStream?.use { it.readBytes() } }.getOrNull()?.let { b ->
                    text.append(if (e.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) Tombstone.read(b) else threads(String(b)))
                }
            }
        }
        return Ending(reason ?: if (job != null) Why.SYSTEM else return null, text.toString().take(30_000))
    }

    /** What a reason is called, and whether it is worth telling when no job was running. */
    private fun word(reason: Int): Pair<Why, Boolean> = when (reason) {
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> Why.CRASH to true
        ApplicationExitInfo.REASON_ANR -> Why.FROZEN to true
        ApplicationExitInfo.REASON_LOW_MEMORY -> Why.MEMORY to false
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> Why.CLOSED to false
        else -> Why.SYSTEM to false
    }

    /** The threads that matter from a list of all of them. */
    private fun threads(all: String): String = all.split("\n\n").filter { t -> OURS.any { t.trimStart().startsWith("\"$it") } }
        .joinToString("\n") { it.lines().filter { l -> l.startsWith("\"") || l.trimStart().startsWith("at ") || "native:" in l || "waiting" in l }.take(16).joinToString("\n") }.take(9000)

    private val OURS = listOf("main", "export", "hand-", "decoder", "encoder", "watch", "snatch", "frames", "GLThread")
}

/** Reads what Android writes down when an app crashes outside of Java, just enough to find the place. */
internal object Tombstone {
    private class Reader(val b: ByteArray, var at: Int, val end: Int) {
        fun number(): Long {
            var n = 0L
            var shift = 0
            while (at < end) {
                val x = b[at++].toInt()
                n = n or ((x and 127).toLong() shl shift)
                if (x >= 0) break
                shift += 7
            }
            return n
        }

        /** Calls [each] with the number of a field and either its value or its bytes. */
        fun fields(each: (Int, Long, Reader?) -> Unit) {
            while (at < end) {
                val key = number().toInt()
                when (key and 7) {
                    0 -> each(key ushr 3, number(), null)
                    1 -> at += 8
                    2 -> { val n = number().toInt(); if (n < 0 || n > end - at) return; each(key ushr 3, 0, Reader(b, at, at + n)); at += n }
                    5 -> at += 4
                    else -> return
                }
            }
        }

        fun text() = String(b, at, end - at)
    }

    fun read(b: ByteArray): String = runCatching {
        var tid = 0L
        val out = StringBuilder()
        val threads = HashMap<Long, String>()
        Reader(b, 0, b.size).fields { f, n, r ->
            when (f) {
                6 -> tid = n
                10 -> {
                    var name = ""; var code = ""; var where = 0L
                    r?.fields { g, m, s -> if (g == 2) name = s?.text() ?: ""; if (g == 4) code = s?.text() ?: ""; if (g == 9) where = m }
                    out.append("$name $code at 0x${where.toString(16)}\n")
                }
                14 -> if (r != null) out.append("abort: ${r.text().take(600)}\n")
                15 -> r?.fields { g, _, s -> if (g == 1 && s != null) out.append("cause: ${s.text()}\n") }
                16 -> {
                    var id = 0L
                    r?.fields { g, m, t -> if (g == 1) id = m; if (g == 2 && t != null) threads[id] = thread(t) }
                }
            }
        }
        out.append(threads[tid] ?: "").append("\nOthers: ").append(threads.filterKeys { it != tid }.values.map { it.lineSequence().first() }.sorted().joinToString(", ").take(1500)).append('\n').toString()
    }.getOrElse { "unreadable: $it\n" }

    private fun thread(r: Reader): String {
        var name = ""
        val frames = ArrayList<String>()
        r.fields { f, _, s ->
            if (f == 2 && s != null) name = s.text()
            if (f == 4 && s != null && frames.size < 28) {
                var place = ""; var file = ""; var pc = 0L
                s.fields { g, m, t -> if (g == 1) pc = m; if (g == 4 && t != null) place = t.text(); if (g == 6 && t != null) file = t.text().substringAfterLast('/') }
                frames.add("  $file ${place.take(140)} +${pc.toString(16)}")
            }
        }
        return (listOf("thread $name") + frames).joinToString("\n")
    }
}
