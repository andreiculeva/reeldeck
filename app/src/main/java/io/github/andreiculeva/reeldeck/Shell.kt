package io.github.andreiculeva.reeldeck

import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.github.andreiculeva.reeldeck.visual.Session
import io.github.andreiculeva.reeldeck.visual.media.Encoders
import io.github.andreiculeva.reeldeck.visual.media.Exports
import io.github.andreiculeva.reeldeck.visual.media.Past
import io.github.andreiculeva.reeldeck.visual.media.WorkService
import io.github.andreiculeva.reeldeck.visual.media.Why
import io.github.andreiculeva.reeldeck.visual.ui.progressBar

/**
 * What the main screen shows about work in the background, whichever section is open: a strip above the
 * bottom bar, the Library and Visuals pages, and the black screen for long jobs.
 */
internal class Shell(private val a: MainActivity) {
    val visuals = VisualsHome(a)
    val library = LibraryHome(a, this)
    private val main = Handler(Looper.getMainLooper())
    private val prefs = a.getSharedPreferences("work", 0)
    private var resumed = false
    private var tab = 0

    private val strip = Ui.column(a)
    private val stripText = Ui.text(a, "", 13.5f, Ui.FG, true)
    private val stripBar: ProgressBar = a.progressBar()

    init {
        strip.background = Ui.ripple(a, Ui.SURFACE, 0f)
        strip.setPadding(dp(20), dp(11), dp(14), dp(11))
        val r = Ui.row(a)
        stripText.isSingleLine = true
        stripText.ellipsize = android.text.TextUtils.TruncateAt.END
        r.addView(stripText, Ui.lp(0, Ui.WRAP, 1f))
        r.addView(Ui.icon(a, R.drawable.ic_chevron_right, Ui.DIM, 18f))
        strip.addView(r)
        strip.addView(stripBar, Ui.margins(Ui.lp(Ui.MATCH, dp(3)), a, 0, 8, 6, 0))
        strip.visibility = View.GONE
    }

    fun strip(): View = strip

    private fun dp(v: Int) = Ui.dp(a, v.toFloat())

    private val onWork = { changed() }
    private val onState = { changed() }
    /** Reading a track reports nothing by itself. */
    private val look = object : Runnable {
        override fun run() { if (resumed && Session.state is Session.State.Loading) { changed(); main.postDelayed(this, 500) } }
    }
    private val onPast = { tellPast() }

    fun resume() {
        resumed = true
        Exports.onChange.add(onWork)
        Session.onState.add(onState)
        Past.onKnown.add(onPast)
        // Android may have ended the service in the meantime; from here it can be started again
        if (Exports.running != null) WorkService.start(a)
        if (tab == LIBRARY) library.refresh()
        visuals.active(tab == VISUALS)
        changed()
        tellPast()
        stayAwake()
    }

    fun pause() {
        resumed = false
        black(false)
        stayAwake()
        visuals.active(false)
        Exports.onChange.remove(onWork)
        Session.onState.remove(onState)
        main.removeCallbacks(look)
        Past.onKnown.remove(onPast)
    }

    fun destroy() = visuals.destroy()

    fun tab(n: Int) {
        tab = n
        visuals.active(resumed && n == VISUALS)
        if (n == LIBRARY) library.refresh()
        changed()
    }

    fun back(): Boolean {
        if (dark != null) { black(false); return true }
        return tab == LIBRARY && library.back()
    }

    /** "Compressing, 33%, about 2 minutes left" */
    fun status(r: Exports.Running, long: Boolean): String {
        val what = Tr.t(if (r.paused) "Paused" else if (r.item.compress) "Compressing" else "Making the video")
        val left = if (r.paused) "" else WorkService.left(a, r.secondsLeft)
        val slow = if (long && !r.paused) WorkService.slowed(a) else ""
        return listOf(what, "${(r.progress * 100).toInt()}%", left).filter { it.isNotEmpty() }.joinToString(", ") + if (slow.isEmpty()) "" else "\n" + slow
    }

    fun changed() {
        val now = Exports.running
        val m = DownloadManager.get(a)
        val loading = Session.state as? Session.State.Loading
        var to = LIBRARY
        var progress = -1f
        var text = ""
        val down = if (tab == 0) emptyList() else m.snapshot().filter { it.isActive }
        when {
            now != null && tab != LIBRARY -> { text = status(now, false); progress = now.progress }
            down.isNotEmpty() -> {
                to = 0
                progress = down.map { it.progress }.average().toFloat() / 100f
                text = Tr.n(down.size, "Downloading", "%d downloading") + ", ${(progress * 100).toInt()}%"
            }
            loading != null && tab != VISUALS -> { to = VISUALS; progress = loading.loader.progress; text = Tr.t("Listening to the track") }
        }
        main.removeCallbacks(look)
        if (loading != null) main.postDelayed(look, 500)
        if (stripText.text.toString() != text) stripText.text = text
        val want = if (text.isEmpty()) View.GONE else View.VISIBLE
        if (strip.visibility != want) strip.visibility = want
        if (progress >= 0) stripBar.progress = (progress * 1000).toInt()
        strip.setOnClickListener { a.goTo(to) }
        if (tab == LIBRARY) library.update()
        val busy = now != null && !now.paused
        if (busy != working) { working = busy; stayAwake(); visuals.busy(now != null) }
        darkText?.let { t ->
            val s = if (now == null) Tr.t(if (Exports.done != null) "Video saved" else "It stopped") else status(now, false).replace(", ", "\n")
            if (t.text.toString() != s) t.text = s
        }
    }

    /** If the app went down by itself, says so once, and why. */
    private fun tellPast() {
        val e = Past.ending ?: return
        if (!resumed) return
        Past.told()
        // Being closed on purpose needs no explanation; the library shows what was interrupted
        if (e.why != Why.CRASH && e.why != Why.FROZEN && e.why != Why.MEMORY) return
        val s = Sheet(a).title(Tr.t("Reeldeck was closed")).message(a.getString(e.why.text) + "\n" + Tr.t(if (Exports.running != null) "The video it was working on goes on from where it was." else "Your files and projects are safe."))
        s.button(Tr.t("OK"), 0, Btn.PRIMARY, null)
        if (e.details.isNotEmpty()) s.button(Tr.t("Copy details"), R.drawable.ic_copy, Btn.TONAL) { Sheet.copy(a, e.details) }
        s.show()
    }

    // ---- a black screen that stays on --------------------------------------------------------

    private var working = false
    private var dark: FrameLayout? = null
    private var darkText: TextView? = null
    private val goDark = Runnable { black(true) }
    private val wander = object : Runnable {
        override fun run() {
            // Moves now and then, so that nothing burns into the screen
            val t = darkText ?: return
            val w = dark ?: return
            t.translationX = (Math.random().toFloat() - 0.5f) * w.width * 0.4f
            t.translationY = (Math.random().toFloat() - 0.5f) * w.height * 0.6f
            main.postDelayed(this, 30_000)
        }
    }

    /**
     * Phones slow down work a lot while the screen is off. So during a long job the screen stays on
     * as long as this screen is open, and turns black by itself when nobody touches it.
     */
    fun stayAwake() {
        main.removeCallbacks(goDark)
        if (resumed && working) {
            a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Emulators, where the tests run, need much longer for everything
            if (dark == null && prefs.getBoolean("black", true)) main.postDelayed(goDark, if (Encoders.emulator) 300_000 else 90_000)
        } else a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun black(on: Boolean) {
        if (on == (dark != null) || on && Exports.running == null) return
        val w = a.window
        w.attributes = w.attributes.apply { screenBrightness = if (on) 0.08f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        if (Build.VERSION.SDK_INT >= 30) w.insetsController?.let {
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) it.hide(WindowInsets.Type.systemBars()) else it.show(WindowInsets.Type.systemBars())
        }
        main.removeCallbacks(wander)
        val root = a.findViewById<FrameLayout>(android.R.id.content)
        if (on) {
            val text = Ui.text(a, "", 22f, 0xFFB4B4B8.toInt(), true).apply { gravity = Gravity.CENTER }
            val hint = Ui.text(a, Tr.t("Touch to go back"), 14f, 0xFF8A8A8F.toInt(), false).apply { gravity = Gravity.CENTER }
            darkText = text
            dark = FrameLayout(a).apply {
                setBackgroundColor(Color.BLACK)
                contentDescription = Tr.t("Touch to go back")
                addView(text, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
                addView(hint, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM).apply { bottomMargin = dp(48) })
                setOnClickListener { black(false) }
            }.also { root.addView(it, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }
            main.postDelayed(wander, 30_000)
            changed()
        } else {
            root.removeView(dark)
            dark = null
            darkText = null
        }
        stayAwake()
    }

    companion object {
        const val EDIT = 1
        const val VISUALS = 2
        const val STICKERS = 3
        const val LIBRARY = 4
    }
}
