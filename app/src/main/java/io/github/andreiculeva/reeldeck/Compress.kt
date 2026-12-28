package io.github.andreiculeva.reeldeck

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import io.github.andreiculeva.reeldeck.visual.engine.Rates
import io.github.andreiculeva.reeldeck.visual.media.Codec
import io.github.andreiculeva.reeldeck.visual.media.Encoders
import io.github.andreiculeva.reeldeck.visual.media.Exports
import io.github.andreiculeva.reeldeck.visual.media.Orders
import io.github.andreiculeva.reeldeck.visual.media.VideoFile
import io.github.andreiculeva.reeldeck.visual.media.WorkService
import io.github.andreiculeva.reeldeck.visual.ui.MATCH
import io.github.andreiculeva.reeldeck.visual.ui.SliderView
import io.github.andreiculeva.reeldeck.visual.ui.WRAP
import kotlin.math.ln

/**
 * Makes finished videos smaller. This is the sheet with the choices; the work is done one after another in
 * the background, and the library shows how it goes.
 */
internal object Compress {
    private val main = Handler(Looper.getMainLooper())

    /** What a video becomes at one picture size and one place of the slider. */
    private class Plan(val v: VideoFile, private val cut: Int) {
        val short = minOf(v.width, v.height)
        private fun scaled(x: Int) = if (cut == 0 || cut >= short) x else (x.toLong() * cut / short / 2 * 2).toInt()
        val w = scaled(v.width)
        val h = scaled(v.height)
        val fast = Encoders.find(Codec.H265, w, h, v.fps) != null
        val able = fast || Encoders.find(Codec.H264, w, h, v.fps) != null
        private val least = Rates.least(w, h, v.fps)
        // A smaller picture never needs more than the largest size of a music video
        private val most = minOf((v.bitrate * 0.85).toInt(), if (w == v.width) Int.MAX_VALUE else Rates.bitrate(1f, w, h, v.fps))
        val room get() = most >= least * 1.15

        fun rate(level: Float) = if (room) Rates.between(level, least, most) else most
        fun bytes(level: Float) = Rates.bytes(rate(level), v.soundRate, v.seconds)

        /** The usual quality if that saves something, or else the middle. */
        fun usual(): Float {
            val u = Rates.bitrate(Rates.usual, w, h, v.fps)
            return if (room && u < most) (ln(u.toDouble() / least) / ln(most.toDouble() / least)).toFloat().coerceIn(0f, 1f) else 0.5f
        }
        fun words(level: Float, codec: Codec) = quality(rate(level), w, h, v.fps, codec == Codec.H265)
    }

    /** What this much data does to the picture, in plain words. */
    @JvmStatic fun quality(bitrate: Int, w: Int, h: Int, fps: Int, h265: Boolean): String = Tr.t(
        when (Rates.quality(bitrate, w, h, fps, h265)) {
            0 -> "Blocky, only for previews."
            1 -> "Soft, with some blocks in fast parts."
            2 -> "A little softer than the original."
            3 -> "Hard to tell from the original."
            else -> "No visible loss."
        })

    @JvmStatic fun size(bytes: Long): String = Fmt.size(bytes.toDouble()).replace(' ', '\u00a0')

    fun open(a: Activity, uris: List<Uri>) {
        var gone = false
        val wait = Sheet(a).title(if (uris.size == 1) Tr.t("Make it smaller") else Tr.t("Make them smaller")).message(Tr.t("Reading the video"))
        wait.onCancel { gone = true }
        // Most files are read at once; only a slow one gets a sheet that says so
        var shown = false
        val late = Runnable { if (!gone) { shown = true; wait.show() } }
        main.postDelayed(late, 350)
        Thread {
            val read = uris.map { VideoFile.read(a.applicationContext, it) }
            main.post {
                main.removeCallbacks(late)
                if (gone || a.isDestroyed || a.isFinishing) return@post
                val good = read.filterNotNull()
                val next = { if (good.isEmpty()) refuse(a, if (uris.size == 1) "This video can't be made smaller" else "These videos can't be made smaller", "The phone can't read it. Convert it to MP4 first, then try again.") else choose(a, good, uris.size - good.size) }
                if (shown) wait.close { next() } else next()
            }
        }.start()
    }

    private fun refuse(a: Activity, title: String, text: String) {
        val s = Sheet(a).title(Tr.t(title)).message(Tr.t(text))
        s.button(Tr.t("OK"), 0, Btn.PRIMARY, null)
        s.show()
    }

    private fun choose(a: Activity, videos: List<VideoFile>, unread: Int) {
        val whole = videos.map { Plan(it, 0) }
        if (whole.none { it.able }) { refuse(a, "This phone can't make this video again", "Its picture is larger than the phone's video encoder can handle."); return }
        val short = videos.maxOf { minOf(it.width, it.height) }
        val cuts = listOf(0) + listOf(1440, 1080, 720, 480, 360).filter { it < short * 0.9f }.take(3)
        if (cuts.size == 1 && whole.none { it.room }) { refuse(a, if (videos.size == 1) "It's already small" else "They're already small", "Making it even smaller would only spoil the picture."); return }

        var plans = whole
        var level = 0.5f
        fun h265() = plans.all { it.fast }
        var codec = if (h265()) Codec.H265 else Codec.H264
        val before = videos.sumOf { it.bytes }
        fun after() = plans.sumOf { minOf(it.bytes(level), it.v.bytes) }

        val s = Sheet(a).title(if (videos.size == 1) Tr.t("Make it smaller") else Tr.n(videos.size, "Make %d video smaller", "Make %d videos smaller"))
        val v = videos[0]
        s.message(if (videos.size == 1) v.name + "\n" + listOf(size(v.bytes), Media.length(v.seconds), "${v.width} × ${v.height}").joinToString(", ")
        else Tr.f("Together %s", size(before)) + if (unread > 0) ". " + Tr.n(unread, "%d can't be read and is left out.", "%d can't be read and are left out.") else "")

        val note = Ui.text(a, "", 13.5f, Ui.MUTED, false).apply { minLines = 2 }
        fun paint() {
            // With several videos, the one that suffers most counts
            val worst = plans.minByOrNull { Rates.quality(it.rate(level), it.w, it.h, it.v.fps, codec == Codec.H265) }!!
            val saved = 100 - (after() * 100 / before.coerceAtLeast(1)).toInt()
            note.text = Tr.f("%d%% less.", saved.coerceIn(0, 99)) + " " + worst.words(level, codec)
        }
        level = plans.map { it.usual() }.average().toFloat()
        val slot = FrameLayout(a)
        fun slider() {
            slot.removeAllViews()
            slot.addView(SliderView(a, Tr.t(if (videos.size == 1) "New size" else "New size together"), level, { size(after()) }) { level = it; paint() }, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        val formats = FrameLayout(a)
        fun format() {
            formats.removeAllViews()
            formats.visibility = if (h265()) FrameLayout.VISIBLE else FrameLayout.GONE
            if (!h265()) { codec = Codec.H264; return }
            formats.addView(Segmented(a, null, Tr.all("Smallest (H.265)", "Plays anywhere (H.264)"), codec.ordinal) { codec = Codec.entries[it]; paint() }, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        if (cuts.size > 1) {
            s.body.addView(Ui.text(a, Tr.t("Resolution"), 14f, Ui.MUTED, true), Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), a, 20, 4, 20, 9))
            s.body.addView(Chips.words(a, (listOf(Tr.t("As it is")) + cuts.drop(1).map { "${it}p" }).toTypedArray(), 0, null) { k ->
                plans = videos.map { Plan(it, cuts[k]) }
                level = plans.map { it.usual() }.average().toFloat()
                format(); slider(); paint()
            })
        }
        format(); slider(); paint()
        s.body.addView(slot, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 20, 18, 20, 0))
        s.body.addView(note, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 20, 4, 20, 14))
        s.body.addView(formats, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 20, 0, 20, 14))
        s.body.addView(Ui.text(a, Tr.t(if (videos.size == 1) "Makes a new file and keeps the original. The sound stays as it is." else "Makes new files and keeps the originals. The sound stays as it is."), 13.5f, Ui.MUTED, false), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 20, 0, 20, 10))
        val go = s.button(Tr.t("Compress"), R.drawable.ic_shrink, Btn.PRIMARY, null)
        go.setOnClickListener(View.OnClickListener {
            if (Environment.getExternalStorageDirectory().usableSpace < after() + 100_000_000L) {
                s.close { refuse(a, "Not enough space", "The phone doesn't have room for the new file. Free some space and try again.") }
                return@OnClickListener
            }
            s.close { begin(a, plans.filter { it.able }, codec, level) }
        })
        s.show()
    }

    private fun begin(a: Activity, plans: List<Plan>, codec: Codec, level: Float) {
        for (p in plans) runCatching { a.contentResolver.takePersistableUriPermission(p.v.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val busy = Exports.running != null
        for (p in plans) Exports.add(a, Orders.compress(p.v, codec, p.rate(level), p.w, p.h))
        WorkService.lend(a, plans.map { it.v.uri })
        if (a is MainActivity) a.goTo("library")
        else Snack.show(a, Tr.t(if (busy) "Added. It starts when the others are done." else "Compressing in the background"), Tr.t("Show"), { Go.library(a) }, null)
    }
}
