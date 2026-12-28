package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log

/**
 * Tells Android that the calling thread has a goal it is not reaching. Frames pass between several
 * chips, so the processor looks half idle, and without this the phone turns its speed down.
 * Does nothing before Android 12, or where the phone does not support it.
 */
internal class Boost(context: Context) {
    private val session: Any? = if (Build.VERSION.SDK_INT < 31) null else
        runCatching { context.getSystemService(PerformanceHintManager::class.java)?.createHintSession(intArrayOf(Process.myTid()), GOAL) }.getOrNull()
    private var last = 0L

    init { Log.i("Reeldeck", if (session != null) "Speed hints are on" else "No speed hints here") }

    /** Call once per frame. */
    fun frame() {
        if (Build.VERSION.SDK_INT < 31 || session == null) return
        val now = System.nanoTime()
        if (last != 0L) runCatching { (session as PerformanceHintManager.Session).reportActualWorkDuration(maxOf(1L, now - last)) }
        last = now
    }

    fun close() { if (Build.VERSION.SDK_INT >= 31 && session != null) runCatching { (session as PerformanceHintManager.Session).close() } }

    private companion object {
        /** Nanoseconds per frame: ambitious on purpose. */
        const val GOAL = 3_000_000L
    }
}
