package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.andreiculeva.reeldeck.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Why a job is not going on. */
enum class Why(val text: Int) {
    NONE(0), FULL(R.string.error_disk_full), SOUND(R.string.error_sound), COMPRESS(R.string.error_compress), EXPORT(R.string.error_export),
    STUCK(R.string.error_stuck), GONE(R.string.error_gone),
    CRASH(R.string.ended_crash), FROZEN(R.string.ended_frozen), MEMORY(R.string.ended_memory), CLOSED(R.string.ended_user), UPDATED(R.string.ended_update), SYSTEM(R.string.ended_other),
}

/**
 * The videos that are not finished: in the works, waiting for their turn, or interrupted. This is
 * kept on disk together with everything needed to go on with them, so it outlives the app.
 * Changes are made on the main thread only.
 */
object Shelf {
    enum class State { WAITING, WORKING, STOPPED }

    /** [spec] is what to do; see [Orders]. */
    class Item(val id: String, val compress: Boolean, val title: String, val spec: JSONObject) {
        @Volatile var state = State.WAITING
        @Volatile var percent = 0
        /** Parts that are safely in the file. */
        @Volatile var parts = 0
        /** The unfinished video. Nobody but this app can see it yet. */
        @Volatile var out: Uri? = null
        /** Which way of doing it is being tried, the more careful ones later. */
        @Volatile var attempt = 0
        /** Seconds of work so far, over all the times it was taken up. */
        @Volatile var spent = 0
        /** Times the app went down since the last bit of progress. */
        @Volatile var crashes = 0
        @Volatile var partsAtCrash = 0
        @Volatile var paused = false
        /** Work only half of the time, to keep the phone cool. */
        @Volatile var gentle = false
        @Volatile var why = Why.NONE
        /** Set if the app went down and this was taken up again without anybody asking. */
        @Volatile var carriedOn = Why.NONE

        fun json(): JSONObject = JSONObject().put("id", id).put("compress", compress).put("title", title).put("spec", spec).put("state", state.name).put("percent", percent).put("parts", parts)
            .put("out", out?.toString() ?: "").put("spent", spent).put("attempt", attempt).put("crashes", crashes).put("partsAtCrash", partsAtCrash).put("paused", paused).put("gentle", gentle).put("why", why.name).put("carriedOn", carriedOn.name)
    }

    private val list = ArrayList<Item>()
    /** In the order in which they are worked on. */
    val items: List<Item> get() = synchronized(this) { list.toList() }
    private lateinit var dir: File
    private val index get() = File(dir, "items.json")

    /** The notes that let an unfinished file be continued. */
    fun notes(i: Item) = File(dir, i.id + ".film")
    /** What was heard in the track of an export. */
    fun heard(i: Item) = File(dir, i.id + ".heard")
    /** Where decoded tracks are kept. */
    fun sounds(c: Context) = File(c.noBackupFilesDir, "pcm").apply { mkdirs() }

    fun open(c: Context) {
        if (::dir.isInitialized) return
        dir = File(c.noBackupFilesDir, "work").apply { mkdirs() }
        runCatching {
            if (!index.exists()) return@runCatching
            val a = JSONArray(index.readText())
            for (k in 0 until a.length()) runCatching {
                val j = a.getJSONObject(k)
                list.add(Item(j.getString("id"), j.getBoolean("compress"), j.getString("title"), j.getJSONObject("spec")).apply {
                    state = State.valueOf(j.getString("state")); percent = j.getInt("percent"); parts = j.getInt("parts")
                    out = j.getString("out").ifEmpty { null }?.let(Uri::parse)
                    spent = j.optInt("spent"); attempt = j.getInt("attempt"); crashes = j.getInt("crashes"); partsAtCrash = j.getInt("partsAtCrash")
                    paused = j.getBoolean("paused"); gentle = j.getBoolean("gentle")
                    why = Why.valueOf(j.getString("why")); carriedOn = Why.valueOf(j.getString("carriedOn"))
                })
            }.onFailure { Log.w("Reeldeck", "One unfinished video was unreadable", it) }
        }.onFailure { Log.w("Reeldeck", "The list of unfinished videos was unreadable", it) }
        // What belongs to none of them is left over
        val known = list.map { it.id }.toSet()
        dir.listFiles()?.forEach { if (it != index && it.name.substringBefore('.') !in known) it.delete() }
    }

    fun save() {
        val tmp = File(dir, "items.tmp")
        runCatching {
            tmp.writeText(JSONArray(synchronized(this) { list.map { it.json() } }).toString())
            check(tmp.renameTo(index))
        }.onFailure { Log.w("Reeldeck", "Could not save the list of unfinished videos", it) }
    }

    fun add(i: Item, first: Boolean = false) { synchronized(this) { if (first) list.add(0, i) else list.add(i) }; save() }

    /** Takes one out of the line without touching its files. */
    fun remove(i: Item) { synchronized(this) { list.remove(i) } }

    /** Forgets one. Its file is deleted too unless it has been [published]. */
    fun remove(c: Context, i: Item, published: Boolean) {
        synchronized(this) { list.remove(i) }
        save()
        val out = i.out
        Thread {
            if (!published && out != null) runCatching { Spot.delete(c, out) }.onFailure { Log.w("Reeldeck", "Could not delete an unfinished video", it) }
            notes(i).delete()
            heard(i).delete()
        }.start()
    }

    /** Whether an unfinished export still needs this decoded track. */
    fun needs(sound: File) = synchronized(this) { list.any { it.spec.optString("pcm") == sound.path } }
    /** The same file has several addresses, but only one number. */
    fun owns(uri: Uri) = synchronized(this) { list.any { it.out?.authority == uri.authority && it.out?.lastPathSegment == uri.lastPathSegment } }

    fun next(): Item? = items.firstOrNull { it.state == State.WAITING }
}
