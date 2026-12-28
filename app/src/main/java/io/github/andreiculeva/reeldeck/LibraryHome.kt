package io.github.andreiculeva.reeldeck

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import io.github.andreiculeva.reeldeck.visual.media.Exports
import io.github.andreiculeva.reeldeck.visual.media.Orders
import io.github.andreiculeva.reeldeck.visual.media.Shelf
import io.github.andreiculeva.reeldeck.visual.media.Why
import io.github.andreiculeva.reeldeck.visual.media.WorkService
import java.text.DateFormat
import java.util.Date

/**
 * The Library tab: what is being made right now, what was interrupted, and everything the app has saved,
 * whichever section it came from.
 */
@SuppressLint("ViewConstructor")
internal class LibraryHome(private val a: MainActivity, private val shell: Shell) : FrameLayout(a) {
    private val main = Handler(Looper.getMainLooper())
    /** Files next to each other, as many as fit. */
    private val across = (minOf(MainActivity.WIDEST, Ui.pageWidth(a)) / 320).coerceIn(1, 4)
    /** What the page has on both sides beyond the 20 every row brings along. */
    private val edge = Ui.side(a, MainActivity.WIDEST) - dp(20)
    /** One file's width, so that everything on the page lines up. */
    private val cell = if (across == 1) Ui.MATCH else (dp(Ui.pageWidth(a)) - 2 * edge - dp(24)) / across
    private val works = Ui.column(a)
    private val filters = FrameLayout(a)
    private val empty = FrameLayout(a)
    private val list = ListView(a)
    private val adapter = Files()
    private val bar = Ui.row(a)
    private val chosenText = Ui.text(a, "", 15f, Ui.FG, true)
    private val smaller: View
    private var all: List<Media> = emptyList()
    private var loaded = false
    private var kind = 0
    private var turn = 0
    private var shownWorks = ""
    private var wasWorking = false
    private val chosen = LinkedHashSet<Uri>()

    // The parts of the running one that change all the time
    private var liveThumb: ThumbView? = null
    private var liveStatus: TextView? = null
    private var liveSheet: JobSheet? = null

    init {
        val head = Ui.column(a)
        head.addView(works)
        head.addView(filters)
        list.divider = null
        list.setSelector(android.R.color.transparent)
        list.clipToPadding = false
        list.setPadding(edge, 0, edge, dp(28))
        list.isVerticalScrollBarEnabled = false
        list.addHeaderView(head, null, false)
        list.addFooterView(empty, null, false)
        list.adapter = adapter
        addView(list, LayoutParams(Ui.MATCH, Ui.MATCH))

        bar.setBackgroundColor(Ui.SURFACE)
        bar.setPadding(dp(6), dp(6), dp(6), dp(6))
        bar.isClickable = true
        val none = Ui.iconButton(a, R.drawable.ic_x, Tr.t("Clear the selection"))
        none.setOnClickListener { chosen.clear(); chosenChanged() }
        bar.addView(none)
        bar.addView(chosenText, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 6, 0, 6, 0))
        fun tool(icon: Int, name: String, run: (List<Media>) -> Unit): View {
            val b = Ui.iconButton(a, icon, Tr.t(name))
            b.setOnClickListener { val m = all.filter { it.uri in chosen }; if (m.isNotEmpty()) run(m) }
            bar.addView(b)
            return b
        }
        tool(R.drawable.ic_share_2, "Share") { Go.share(a, it) }
        smaller = tool(R.drawable.ic_shrink, "Make them smaller") { m -> Go.compress(a, m.filter { it.video }.map { it.uri }); chosen.clear(); chosenChanged() }
        tool(R.drawable.ic_trash_2, "Delete") { m -> Go.delete(a, m) { chosen.clear(); chosenChanged(); reload() } }
        bar.visibility = GONE
        addView(bar, LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        paintFilters()
        paintEmpty()
    }

    private fun dp(v: Int) = Ui.dp(a, v.toFloat())

    /** Whenever the page comes into view. */
    fun refresh() { shownWorks = ""; update(); reload() }

    /** True if Back was used up by this page. */
    fun back(): Boolean { if (chosen.isEmpty()) return false; chosen.clear(); chosenChanged(); return true }

    /** Takes over what was chosen, and roughly the place, from the page this one replaces. */
    fun like(o: LibraryHome) {
        o.liveSheet?.close()
        all = o.all
        loaded = o.loaded
        kind = o.kind
        chosen.addAll(o.chosen)
        paintFilters()
        files()
        chosenChanged()
        list.setSelection((o.list.firstVisiblePosition - 1).coerceAtLeast(0) * o.across / across + if (o.list.firstVisiblePosition > 0) 1 else 0)
    }

    // ---- the files -------------------------------------------------------------------------------

    fun reload() {
        val t = ++turn
        Thread {
            val l = Library.list(a.applicationContext)
            main.post {
                if (t != turn || a.isDestroyed) return@post
                all = l
                loaded = true
                chosen.retainAll(l.map { it.uri }.toSet())
                paintFilters()
                files()
                chosenChanged()
            }
        }.start()
    }

    private fun files() { adapter.show(if (kind == 0) all else all.filter { fits(it, kind) }); paintEmpty() }

    private fun fits(m: Media, k: Int) = when (k) { 1 -> m.video; 2 -> m.audio; 3 -> m.image; else -> true }

    /** Only kinds there is something of are offered. */
    private fun paintFilters() {
        val kinds = listOf(0, 1, 2, 3).filter { k -> k == 0 || all.any { fits(it, k) } }
        if (kind !in kinds) kind = 0
        filters.removeAllViews()
        if (kinds.size < 3) return
        val names = Tr.all("All", "Videos", "Music", "Pictures")
        filters.addView(Chips.words(a, kinds.map { names[it] }.toTypedArray(), kinds.indexOf(kind), null) { kind = kinds[it]; files() }, LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(4), dp(8), 0, dp(8)) })
    }

    private fun paintEmpty() {
        empty.removeAllViews()
        if (!loaded || all.isNotEmpty()) return
        empty.addView(Ui.empty(a, R.drawable.ic_library, Tr.t("Nothing here yet"), Tr.t("Everything you download, edit, compress or create in Reeldeck shows up here.")), LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = if (Ui.rail(a)) Ui.drop(a) else dp(48) })
    }

    private fun chosenChanged() {
        adapter.notifyDataSetChanged()
        val on = chosen.isNotEmpty()
        if (on) {
            chosenText.text = Tr.n(chosen.size, "%d selected", "%d selected")
            smaller.visibility = if (all.any { it.video && it.uri in chosen }) VISIBLE else GONE
        }
        if (on && bar.visibility != VISIBLE) { bar.visibility = VISIBLE; bar.alpha = 0f; bar.animate().alpha(1f).setDuration(140).start() }
        if (!on) bar.visibility = GONE
        list.setPadding(edge, 0, edge, dp(if (on) 90 else 28))
    }

    private inner class Files : BaseAdapter() {
        private var items: List<Media> = emptyList()
        fun show(l: List<Media>) { items = l; notifyDataSetChanged() }
        override fun getCount() = (items.size + across - 1) / across
        override fun getItem(i: Int) = items[i * across]
        override fun getItemId(i: Int) = items[i * across].uri.hashCode().toLong()
        override fun hasStableIds() = true
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            if (across == 1) {
                val r = old?.tag as? Row ?: Row()
                r.bind(items[i])
                return r.view
            }
            @Suppress("UNCHECKED_CAST") val cells = old?.tag as? List<Row> ?: List(across) { Row() }
            val line = old ?: Ui.row(a).also { l ->
                l.gravity = Gravity.TOP
                l.setPadding(dp(8), 0, dp(8), 0)
                for (c in cells) l.addView(c.view, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 0, 2, 0, 2))
                l.tag = cells
            }
            for ((k, c) in cells.withIndex()) {
                val m = items.getOrNull(i * across + k)
                c.view.visibility = if (m == null) INVISIBLE else VISIBLE
                if (m != null) c.bind(m)
            }
            return line
        }
    }

    private inner class Row {
        private val thumb = ThumbView(a)
        private val title = Ui.text(a, "", 15f, Ui.FG, true)
        private val sub = Ui.text(a, "", 13.5f, Ui.MUTED, false)
        private val open = Ui.iconButton(a, R.drawable.ic_square_play, "")
        private var m: Media? = null
        val view: LinearLayout = Ui.row(a)

        init {
            if (across == 1) view.setPadding(dp(20), dp(9), dp(8), dp(9)) else view.setPadding(dp(12), dp(10), dp(2), dp(10))
            view.addView(thumb, Ui.lp(dp(112), dp(64)))
            title.maxLines = 2
            title.ellipsize = TextUtils.TruncateAt.END
            val col = Ui.column(a)
            col.addView(title)
            sub.setPadding(0, dp(5), 0, 0)
            sub.maxLines = 2
            col.addView(sub)
            view.addView(col, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 14, 0, 4, 0))
            view.addView(open)
            view.tag = this
            view.setOnClickListener { m?.let { if (chosen.isEmpty()) Go.sheet(a, it, art(it)) { reload() } else toggle(it) } }
            view.setOnLongClickListener { m?.let { toggle(it) }; true }
            open.setOnClickListener { m?.let { if (chosen.isEmpty()) Go.open(a, it) else toggle(it) } }
        }

        private fun toggle(x: Media) {
            if (!chosen.remove(x.uri)) chosen.add(x.uri)
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            chosenChanged()
        }

        private fun art(x: Media): Bitmap? = Thumbs.of(a, x) { if (m === x) thumb.setArt(art(x), Go.glyph(x)) }

        fun bind(x: Media) {
            m = x
            title.text = x.title
            sub.text = x.facts() + "\n" + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(x.time))
            thumb.setArt(art(x), Go.glyph(x))
            val on = x.uri in chosen
            view.isSelected = on
            view.background = Ui.ripple(a, if (on) Ui.RAISED else 0, if (across == 1) 0f else 14f)
            if (chosen.isEmpty()) { Ui.setIcon(open, if (x.image) R.drawable.ic_image else R.drawable.ic_square_play, Ui.FG); Ui.describe(open, Tr.t("Open")) }
            else { Ui.setIcon(open, if (on) R.drawable.ic_square_check else R.drawable.ic_square, if (on) Ui.ACCENT else Ui.DIM); Ui.describe(open, Tr.t("Select")) }
        }
    }

    // ---- what is being made ----------------------------------------------------------------------

    private fun allowed() = a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName)

    /** Shows how things stand. Rebuilds only when something appears, disappears or changes its state. */
    fun update() {
        val now = Exports.running
        val key = Shelf.items.joinToString { "${it.id}${it.state}${it.why}${it.parts > 0}" } + now?.item?.id + now?.paused + now?.troubled + Exports.done?.item?.id + (now != null && allowed())
        if (key != shownWorks) {
            shownWorks = key
            build()
            val working = now != null
            if (wasWorking || Exports.done != null) reload()
            wasWorking = working
        }
        if (now != null) paint(now)
        liveSheet?.paint()
    }

    private fun build() {
        works.removeAllViews()
        liveThumb = null
        liveStatus = null
        Exports.done?.let { finished(it) }
        val now = Exports.running
        val items = Shelf.items
        if (items.isEmpty()) return
        works.addView(Ui.text(a, Tr.t("In progress"), 18f, Ui.FG, true), Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), a, 20, 8, 20, 6))
        for (i in items) row(i, if (now?.item === i) now else null)
        if (now != null && !now.paused && !allowed()) works.addView(nudge(), Ui.margins(Ui.lp(if (across == 1) Ui.MATCH else wide(), Ui.WRAP), a, 20, 6, 20, 8))
        works.addView(Ui.line(a), Ui.margins(Ui.lp(Ui.MATCH, dp(1).coerceAtLeast(1)), a, 20, 10, 20, 6))
    }

    private fun source(i: Shelf.Item): Media? = Orders.source(i)?.let { Media(it, i.title, "video/mp4", Orders.before(i), 0f, 0, 0, 0) }

    /** Looks and works like a row of the download queue. */
    private fun row(i: Shelf.Item, now: Exports.Running?) {
        val r = Ui.row(a)
        r.setPadding(dp(20), dp(9), dp(8), dp(9))
        r.background = Ui.ripple(a, 0, 0f)
        val thumb = ThumbView(a)
        val glyph = if (i.compress) R.drawable.ic_film else R.drawable.ic_audio_waveform
        fun art() { thumb.setArt(source(i)?.let { m -> Thumbs.of(a, m) { art() } }, glyph) }
        art()
        thumb.setState(i.percent / 100f, false, false)
        r.addView(thumb, Ui.lp(dp(112), dp(64)).apply { gravity = Gravity.TOP })
        val col = Ui.column(a)
        col.addView(Ui.text(a, i.title, 15f, Ui.FG, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.MIDDLE })
        val status = Ui.text(a, "", 13.5f, Ui.MUTED, false)
        status.setPadding(0, dp(5), 0, 0)
        col.addView(status)
        r.addView(col, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 14, 0, 4, 0))
        fun button(icon: Int, what: String, run: () -> Unit) {
            val b = Ui.iconButton(a, icon, Tr.t(what))
            b.setOnClickListener { Ui.tick(it); run() }
            r.addView(b)
        }
        when {
            now != null -> {
                liveThumb = thumb
                liveStatus = status
                if (now.paused) button(R.drawable.ic_play, "Resume") { Exports.pause(false) } else button(R.drawable.ic_pause, "Pause") { Exports.pause(true) }
            }
            i.state == Shelf.State.STOPPED -> {
                status.text = Tr.f("Interrupted at %d%%", i.percent) + if (i.why == Why.NONE) "" else ". " + a.getString(i.why.text)
                val go = Btn(a, Tr.t("Continue"), R.drawable.ic_play, Btn.TONAL).small()
                go.setOnClickListener { Exports.go(a, i) }
                col.addView(go, Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), a, 0, 8, 0, 0))
                button(R.drawable.ic_ellipsis_vertical, "More") { stopped(i) }
            }
            else -> {
                status.text = Tr.t("Waiting")
                button(R.drawable.ic_x, "Remove") { Exports.cancel(a, i) }
            }
        }
        r.setOnClickListener { if (Exports.running?.item === i) { liveSheet = JobSheet(i) } else if (i.state == Shelf.State.STOPPED) stopped(i) }
        works.addView(r, Ui.lp(if (across == 1) Ui.MATCH else wide() + dp(28), Ui.WRAP))
    }

    /** Whatever is above the files takes the width of one or two of them. */
    private fun wide() = if (across < 3) dp(Ui.pageWidth(a)) - 2 * edge - dp(40) else cell * 2 - dp(24)

    private fun paint(r: Exports.Running) {
        val busy = r.progress <= 0f && !r.paused
        liveThumb?.setState(r.progress, busy, true)
        liveStatus?.say(shell.status(r, true))
        liveStatus?.setTextColor(if (r.paused) Ui.MUTED else Ui.FG)
    }

    private fun TextView.say(t: String) { if (text.toString() != t) text = t }

    private fun nudge(): View {
        val c = Ui.row(a)
        c.background = Ui.round(a, Ui.SURFACE, 14f)
        c.setPadding(dp(16), dp(12), dp(12), dp(12))
        c.addView(Ui.text(a, Tr.t("The phone may stop this when the screen is off."), 13.5f, Ui.MUTED, false), Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 0, 0, 12, 0))
        val b = Btn(a, Tr.t("Allow it"), 0, Btn.TONAL).small()
        b.setOnClickListener { askForBackground() }
        c.addView(b)
        return c
    }

    /** Without this, Samsung phones among others put the app to sleep once the screen is off. */
    @SuppressLint("BatteryLife")
    private fun askForBackground() {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))
        runCatching { a.startActivity(direct) }.onFailure { runCatching { a.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
    }

    private fun finished(d: Exports.Done) {
        val c = Ui.column(a)
        c.background = Ui.round(a, Ui.SURFACE, 16f)
        c.setPadding(dp(16), dp(8), dp(8), dp(16))
        val r = d.result
        val top = Ui.row(a)
        top.addView(Ui.icon(a, R.drawable.ic_check, Ui.GREEN, 18f))
        top.addView(Ui.text(a, Tr.t("Video saved"), 14f, Ui.GREEN, true), Ui.margins(Ui.lp(0, Ui.WRAP, 1f), a, 8, 0, 8, 0))
        val x = Ui.iconButton(a, R.drawable.ic_x, Tr.t("Close"))
        x.setOnClickListener { Exports.done = null; update() }
        top.addView(x)
        c.addView(top)
        c.addView(Ui.text(a, r.name, 15.5f, Ui.FG, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.MIDDLE }, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 2, 8, 0))
        val sizes = if (r.before > 0) Tr.f("Was %1\$s, now %2\$s", Compress.size(r.before), Compress.size(r.bytes)) else Compress.size(r.bytes)
        c.addView(Ui.text(a, sizes + if (d.took > 0) ". " + Tr.f("Took %s", Media.length(d.took.toFloat())) else "", 13.5f, Ui.MUTED, false), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), a, 0, 5, 8, 14))
        val m = Media(r.uri, r.name, "video/mp4", r.bytes, 0f, 0, 0, 0)
        val b = Ui.row(a)
        b.addView(Btn(a, Tr.t("Open"), R.drawable.ic_square_play, Btn.PRIMARY).onClick { Go.open(a, m) }, Ui.margins(Ui.lp(0, dp(46), 1f), a, 0, 0, 10, 0))
        b.addView(Btn(a, Tr.t("Share"), R.drawable.ic_share_2, Btn.TONAL).onClick { Go.share(a, listOf(m)) }, Ui.margins(Ui.lp(0, dp(46), 1f), a, 0, 0, 8, 0))
        c.addView(b)
        val old = if (r.before > 0) Orders.source(d.item) else null
        if (old != null && r.bytes < r.before) c.addView(Btn(a, Tr.t("Delete the original"), R.drawable.ic_trash_2, Btn.GHOST).onClick {
            Go.delete(a, listOf(Media(old, d.item.title, "video/mp4", r.before, 0f, 0, 0, 0))) { Exports.done = null; update(); reload() }
        }, Ui.margins(Ui.lp(Ui.MATCH, dp(44)), a, 0, 8, 8, 0))
        works.addView(c, Ui.margins(Ui.lp(if (across == 1) Ui.MATCH else wide(), Ui.WRAP), a, 20, 4, 20, 14))
    }

    /** An interrupted one: go on, keep what is there, or give up. */
    private fun stopped(i: Shelf.Item) {
        val s = Sheet(a).title(i.title).message(Tr.f("Interrupted at %d%%", i.percent) + ". " + if (i.why == Why.NONE) Tr.t("What is done so far is safe.") else a.getString(i.why.text))
        s.item(R.drawable.ic_play, Tr.t("Continue"), Tr.t("Goes on from where it stopped")) { Exports.go(a, i) }
        if (i.parts > 0) s.item(R.drawable.ic_scissors, Tr.t("Save the finished part"), Tr.t("As a shorter video")) { keep(i) }
        s.item(R.drawable.ic_trash_2, Tr.t("Delete"), Tr.t("Throws away what is done so far"), Ui.RED, false) { Exports.cancel(a, i) }
        s.show()
    }

    private fun keep(i: Shelf.Item) {
        Snack.show(a, Tr.t("Saving the finished part"))
        Exports.keep(a, i) { ok -> if (!ok) Snack.show(a, Tr.t("The finished part couldn't be saved")); refresh() }
    }

    /** Everything about the running one, up to date while it is open. */
    private inner class JobSheet(private val i: Shelf.Item) {
        private val s = Sheet(a).title(i.title)
        private val big = Ui.text(a, "", 34f, Ui.FG, true)
        private val more = Ui.text(a, "", 14f, Ui.MUTED, false)

        init {
            s.add(big)
            s.add(more.apply { minLines = 3 })
            val r = Exports.running
            if (r?.paused == true) s.item(R.drawable.ic_play, Tr.t("Resume"), null) { leave(); Exports.pause(false) }
            else s.item(R.drawable.ic_pause, Tr.t("Pause"), Tr.t("Frees the phone for something else")) { leave(); Exports.pause(true) }
            val cool = i.gentle
            s.item(R.drawable.ic_snowflake, Tr.t(if (cool) "Full speed again" else "Slower, but cooler"), Tr.t(if (cool) "The phone may get warm" else "Works half of the time, so the phone stays cool")) { leave(); i.gentle = !cool; Shelf.save() }
            if (r?.paused != true) s.item(R.drawable.ic_moon, Tr.t("Black screen now"), Tr.t("Faster than turning the screen off")) { leave(); shell.black(true) }
            s.divider()
            if (i.percent >= 3 || i.parts > 0) s.item(R.drawable.ic_clock, Tr.t("Stop and continue later"), null) { leave(); Exports.stop(a, i) }
            if (i.parts > 0) s.item(R.drawable.ic_scissors, Tr.t("Stop and save the finished part"), Tr.t("As a shorter video")) { leave(); Exports.stop(a, i); keep(i) }
            s.item(R.drawable.ic_trash_2, Tr.t("Cancel"), Tr.t("Throws away what is done so far"), Ui.RED, false) { leave(); Exports.cancel(a, i) }
            s.onCancel { leave() }
            paint()
            s.show()
        }

        fun close() { leave(); s.close {} }

        private fun leave() { if (liveSheet === this) liveSheet = null }

        fun paint() {
            val r = Exports.running
            if (r == null || r.item !== i) { leave(); s.close(); return }
            big.say("${(r.progress * 100).toInt()}%")
            val shares = Exports.shares
            more.say(listOf(
                if (r.paused) Tr.t("Paused") else WorkService.left(a, r.secondsLeft).ifEmpty { Tr.t("Working out how long it takes") },
                if (r.speed > 0f) Tr.f("%1$.1f× playback speed, %2$.1f× on average", r.speed, r.average) else "",
                if (r.dark > 0f) Tr.f("%.1f× while the screen was off", r.dark) else "",
                WorkService.slowed(a),
                if (shares.isEmpty()) "" else a.getString(R.string.time_goes, shares.joinToString(", ") { (part, share) -> a.getString(part.label) + " $share%" }),
                if (i.carriedOn != Why.NONE) Tr.t("It was interrupted and went on by itself.") else "",
                if (r.troubled) a.getString(R.string.troubled) else "",
            ).filter { it.isNotEmpty() }.joinToString("\n"))
        }
    }
}
