package io.github.andreiculeva.reeldeck

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.andreiculeva.reeldeck.visual.Session
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.SectionType
import io.github.andreiculeva.reeldeck.visual.engine.demoAnalysis
import io.github.andreiculeva.reeldeck.visual.media.Track
import io.github.andreiculeva.reeldeck.visual.ui.PreviewView
import io.github.andreiculeva.reeldeck.visual.ui.TextArt
import io.github.andreiculeva.reeldeck.visual.ui.WaveView

/** The Visuals tab: a taste of what it does, the track that is open, and the way to a new one. */
@SuppressLint("ViewConstructor")
internal class VisualsHome(private val a: Activity) : ScrollView(a) {
    private val main = Handler(Looper.getMainLooper())
    private val demo by lazy { demoAnalysis() }
    private val began = SystemClock.elapsedRealtime()
    private var picture: PreviewView? = null
    private val card = FrameLayout(a)
    private val veil = View(a)
    private val below = Ui.column(a)
    private var wave: WaveView? = null
    private var percent: TextView? = null
    private var active = false
    private var busy = false
    /** A track was picked here, so its editor opens as soon as it is ready. */
    private var expecting = false

    init {
        isVerticalScrollBarEnabled = false
        val page = Ui.column(a)
        card.addView(veil, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        veil.background = Ui.round(a, Ui.SURFACE, 0f)
        card.foreground = Corners(dp(16).toFloat(), Ui.BG)
        // Upright the words are below the picture, on its side next to it
        val beside = Ui.beside(a)
        val side = Ui.side(a, if (beside) MainActivity.WIDEST else 720)
        page.setPadding(side, dp(8), side, dp(28))
        val room = dp(Ui.pageWidth(a)) - 2 * side
        val width = if (beside) (room * 0.56f).toInt() else room
        val words = Ui.column(a)
        words.addView(Ui.text(a, Tr.t("Turn a track into a video that moves with it"), if (beside) 22f else 19f, Ui.FG, true))
        words.addView(Ui.text(a, Tr.t("The app finds the beat, the bass and the drops and draws sixty scenes to them. Works without internet."), 14.5f, Ui.MUTED, false), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 8, 0, 0))
        words.addView(below, Ui.lp(Ui.MATCH, Ui.WRAP))
        if (beside) {
            page.orientation = LinearLayout.HORIZONTAL
            page.gravity = Gravity.TOP
            page.addView(card, LinearLayout.LayoutParams(width, width * 9 / 16))
            page.addView(words, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 28, 0, 0, 0))
        } else {
            page.addView(card, LinearLayout.LayoutParams(width, width * 9 / 16))
            page.addView(words, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 20, 0, 0))
        }
        addView(page)
    }

    private fun dp(v: Int) = Ui.dp(a, v.toFloat())
    private val onState = { fill(); arrived() }
    private val onLook = { show() }

    /** Only draws while somebody is looking. */
    fun active(on: Boolean) {
        if (on == active) return
        active = on
        if (on) {
            Session.init(a)
            Session.onState.add(onState)
            Session.onLook.add(onLook)
            if (picture == null) makePicture()
            picture?.renew()
            picture?.onResume()
            fill()
            show()
            arrived()
        } else {
            Session.onState.remove(onState)
            Session.onLook.remove(onLook)
            main.removeCallbacks(tick)
            picture?.run(false)
            picture?.onPause()
            veil.animate().cancel()
            veil.alpha = 1f
        }
        play()
    }

    /** A moving picture behind a long job would only heat the phone and slow the job down. */
    fun busy(on: Boolean) { busy = on; play() }

    fun destroy() { main.removeCallbacksAndMessages(null) }

    private fun play() { picture?.run(active && !busy && Session.state !is Session.State.Loading) }

    private fun makePicture() {
        val p = PreviewView(a)
        p.clock = { (SystemClock.elapsedRealtime() - began) / 1000f % demo.duration }
        p.onFirstFrame = { veil.animate().alpha(0f).setDuration(260).start() }
        p.onBroken = {
            picture = null
            card.removeView(p)
            veil.alpha = 1f
            card.addView(Ui.text(a, a.getString(R.string.error_graphics), 14f, Ui.MUTED, false).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }
        picture = p
        card.addView(p, 0, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    private fun show() {
        val l = Session.look
        picture?.show(demo, Look(palette = l.palette, scenes = l.scenes, chaos = 0.55f, lights = 0.6f, glitch = 0.35f, flash = 0f, seed = began), TextArt.overlay(Look(), 0f))
    }

    /** What is below the picture depends on whether a track is open. */
    private fun fill() {
        below.removeAllViews()
        wave = null
        percent = null
        main.removeCallbacks(tick)
        play()
        when (val s = Session.state) {
            is Session.State.Loading -> loading()
            is Session.State.Ready -> ready(s.track)
            is Session.State.Failed -> {
                val row = Ui.row(a)
                row.background = Ui.round(a, Ui.SURFACE, 14f)
                row.setPadding(dp(16), dp(14), dp(16), dp(14))
                row.addView(Ui.icon(a, R.drawable.ic_triangle_alert, Ui.RED, 20f))
                row.addView(Ui.text(a, a.getString(s.message, s.arg), 14.5f, Ui.FG, false), Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 12, 0, 0, 0))
                below.addView(row, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 20, 0, 0))
                pick(Tr.t("Choose another track"), Btn.PRIMARY)
            }
            else -> pick(Tr.t("Choose a track"), Btn.PRIMARY)
        }
    }

    private fun pick(name: String, style: Int) {
        val b = Btn(a, name, R.drawable.ic_music, style)
        b.setOnClickListener { choose() }
        below.addView(b, Ui.margins(Ui.lp(Ui.MATCH, dp(52)), a, 0, if (style == Btn.PRIMARY) 22 else 10, 0, 0))
    }

    private fun ready(t: Track) {
        val an = t.analysis
        val drops = an.sections.count { it.type == SectionType.DROP }
        val row = Ui.row(a)
        row.background = Ui.ripple(a, Ui.SURFACE, 16f)
        row.setPadding(dp(16), dp(14), dp(12), dp(14))
        row.addView(Ui.icon(a, R.drawable.ic_audio_waveform, Ui.ACCENT, 26f))
        val col = Ui.column(a)
        col.addView(Ui.text(a, t.title, 16f, Ui.FG, true).also { Form.ellipsize(it, 1) })
        col.addView(Ui.text(a, a.resources.getQuantityString(R.plurals.track_facts, drops, (an.bpm + 0.5f).toInt(), drops) + ", " + Media.length(t.pcm.duration), 13.5f, Ui.MUTED, false).apply { setPadding(0, dp(4), 0, 0) })
        row.addView(col, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 14, 0, 8, 0))
        row.addView(Ui.icon(a, R.drawable.ic_chevron_right, Ui.DIM, 20f))
        row.contentDescription = Tr.f("Open %s", t.title)
        Ui.press(row)
        row.setOnClickListener { editor() }
        below.addView(row, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 22, 0, 0))
        pick(Tr.t("Choose another track"), Btn.TONAL)
    }

    private fun loading() {
        val c = Ui.column(a)
        c.background = Ui.round(a, Ui.SURFACE, 16f)
        c.setPadding(dp(16), dp(16), dp(16), dp(8))
        val r = Ui.row(a)
        r.addView(Ui.text(a, Tr.t("Listening to the track"), 16f, Ui.FG, true), Ui.lp(0, Ui.WRAP, 1f))
        percent = Ui.text(a, "", 14.5f, Ui.MUTED, false).also { r.addView(it) }
        c.addView(r)
        wave = WaveView(a).apply { loading = 0f; canTrim = false }.also { c.addView(it, Ui.margins(Ui.lp(Ui.MATCH, dp(56)), a, -12, 12, -12, 0)) }
        val no = Btn(a, Tr.t("Cancel"), 0, Btn.GHOST)
        no.setOnClickListener { expecting = false; Session.close() }
        c.addView(no, Ui.margins(Ui.lp(Ui.MATCH, dp(46)), a, 0, 6, 0, 0))
        below.addView(c, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 22, 0, 0))
        main.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = Session.state as? Session.State.Loading ?: return
            wave?.let { it.wave = s.loader.wave; it.loading = s.loader.progress; it.invalidate() }
            percent?.text = "${(s.loader.progress * 100).toInt()}%"
            main.postDelayed(this, 60)
        }
    }

    private fun choose() {
        val own = Library.list(a, 200).filter { it.audio }.take(30)
        if (own.isEmpty()) { browse(); return }
        val s = Sheet(a).title(Tr.t("Choose a track"))
        s.item(R.drawable.ic_folder_open, Tr.t("Browse this phone"), null) { browse() }
        s.heading(Tr.t("From your library"))
        for (m in own) s.item(R.drawable.ic_music, m.title, m.facts()) { load(m.uri) }
        s.show()
    }

    private fun browse() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "application/ogg", "video/mp4"))
        @Suppress("DEPRECATION") runCatching { a.startActivityForResult(i, PICK) }.onFailure { Snack.show(a, Tr.t("No app on this phone can pick files")) }
    }

    fun load(uri: Uri) {
        Session.init(a)
        expecting = true
        Session.open(uri)
        if (active) smoothScrollTo(0, 0)
    }

    private fun arrived() {
        if (!expecting) return
        when (Session.state) {
            is Session.State.Ready -> if (active) { expecting = false; editor() }
            is Session.State.Loading -> Unit
            else -> expecting = false
        }
    }

    private fun editor() { a.startActivity(Intent(a, VisualActivity::class.java)) }

    /** A moving picture cannot have round corners of its own, so they are painted over. */
    private class Corners(private val r: Float, color: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val path = Path()
        override fun draw(c: Canvas) {
            val b = bounds
            path.reset()
            path.fillType = Path.FillType.INVERSE_EVEN_ODD
            path.addRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, Path.Direction.CW)
            c.save()
            c.clipRect(b)
            c.drawPath(path, p)
            c.restore()
        }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Platform callback") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object { const val PICK = 81 }
}
