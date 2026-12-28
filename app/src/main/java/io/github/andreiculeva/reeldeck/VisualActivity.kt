package io.github.andreiculeva.reeldeck

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.andreiculeva.reeldeck.visual.Part
import io.github.andreiculeva.reeldeck.visual.Session
import io.github.andreiculeva.reeldeck.visual.Shape
import io.github.andreiculeva.reeldeck.visual.engine.Blend
import io.github.andreiculeva.reeldeck.visual.engine.ColorMode
import io.github.andreiculeva.reeldeck.visual.engine.CutRate
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.Rates
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import io.github.andreiculeva.reeldeck.visual.engine.SectionType
import io.github.andreiculeva.reeldeck.visual.engine.TextPlace
import io.github.andreiculeva.reeldeck.visual.media.Codec
import io.github.andreiculeva.reeldeck.visual.media.Encoders
import io.github.andreiculeva.reeldeck.visual.media.ExportSpec
import io.github.andreiculeva.reeldeck.visual.media.Exports
import io.github.andreiculeva.reeldeck.visual.media.Orders
import io.github.andreiculeva.reeldeck.visual.media.Player
import io.github.andreiculeva.reeldeck.visual.media.Track
import io.github.andreiculeva.reeldeck.visual.media.VideoExporter
import io.github.andreiculeva.reeldeck.visual.ui.AspectBox
import io.github.andreiculeva.reeldeck.visual.ui.ColorPicker
import io.github.andreiculeva.reeldeck.visual.ui.Kit
import io.github.andreiculeva.reeldeck.visual.ui.MATCH
import io.github.andreiculeva.reeldeck.visual.ui.PaletteCard
import io.github.andreiculeva.reeldeck.visual.ui.PreviewView
import io.github.andreiculeva.reeldeck.visual.ui.SceneCard
import io.github.andreiculeva.reeldeck.visual.ui.Segmented
import io.github.andreiculeva.reeldeck.visual.ui.SliderView
import io.github.andreiculeva.reeldeck.visual.ui.TextArt
import io.github.andreiculeva.reeldeck.visual.ui.WRAP
import io.github.andreiculeva.reeldeck.visual.ui.WaveView
import io.github.andreiculeva.reeldeck.visual.ui.clock
import io.github.andreiculeva.reeldeck.visual.ui.column
import io.github.andreiculeva.reeldeck.visual.ui.dp
import io.github.andreiculeva.reeldeck.visual.ui.dpf
import io.github.andreiculeva.reeldeck.visual.ui.icon
import io.github.andreiculeva.reeldeck.visual.ui.label
import io.github.andreiculeva.reeldeck.visual.ui.lp
import io.github.andreiculeva.reeldeck.visual.ui.rounded
import io.github.andreiculeva.reeldeck.visual.ui.row
import kotlin.random.Random

/**
 * The editor for music videos. It is built like the converter: picture, playback, timeline, the controls of
 * the open tool, and the tools along the bottom. The track itself lives in [Session].
 */
class VisualActivity : Screen() {
    private enum class Tool(val title: Int, val icon: Int) {
        STYLE(R.string.tab_style, R.drawable.ic_layers), COLOR(R.string.tab_color, R.drawable.ic_palette), EFFECTS(R.string.tab_effects, R.drawable.ic_wand_sparkles),
        TEXT(R.string.tab_text, R.drawable.ic_type), CLIP(R.string.tab_clip, R.drawable.ic_crop)
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var track: Track
    private lateinit var player: Player
    private lateinit var preview: PreviewView
    private lateinit var stage: AspectBox
    private lateinit var split: LinearLayout
    private lateinit var controls: LinearLayout
    private lateinit var transport: LinearLayout
    private lateinit var wave: WaveView
    private lateinit var scroller: ScrollView
    private lateinit var panel: LinearLayout
    private lateinit var tools: LinearLayout
    private lateinit var playButton: ImageView
    private lateinit var now: TextView
    private var tool = Tool.STYLE
    private var own = false
    private var countLabel: TextView? = null
    private val sceneCards = HashMap<Scene, SceneCard>()
    private var resumed = false
    private var typing = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Kit.init(this)
        Session.init(this)
        val t = Session.track
        if (t == null) {
            // The app was closed in the meantime and the track with it
            startActivity(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN).putExtra(MainActivity.EXTRA_TAB, "visuals"))
            finish()
            return
        }
        track = t
        player = Player(t.pcm)
        player.setLoop(Session.clipStart, Session.clipStart + Session.clipLength)
        player.seek(Session.clipStart)
        if (b != null) { tool = Tool.entries[b.getInt("tool")]; player.seek(b.getFloat("at")) }
        setContentView(build())
        arrange(resources.configuration)
        showPanel()
        show()
    }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        if (!::track.isInitialized) return
        b.putInt("tool", tool.ordinal)
        b.putFloat("at", player.position())
    }

    private val onLook = { show() }

    override fun onResume() {
        super.onResume()
        if (!::track.isInitialized) return
        resumed = true
        Session.onLook.add(onLook)
        preview.onResume()
        preview.requestRender()
        askForPictures()
        Choreographer.getInstance().postFrameCallback(tick)
    }

    override fun onPause() {
        if (::track.isInitialized) {
            resumed = false
            Session.onLook.remove(onLook)
            pause()
            preview.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (::track.isInitialized) player.pause()
        super.onDestroy()
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (resized(c) && ::track.isInitialized) { arrange(c); showPanel() }
    }

    @Deprecated("Platform callback")
    override fun onBackPressed() {
        if (own) { own = false; showPanel(); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---- layout ----------------------------------------------------------------------------------

    private fun build(): View {
        val root = Ui.column(this)
        root.setBackgroundColor(Ui.BG)
        val bar = Ui.row(this)
        bar.setPadding(dp(6), dp(6), dp(14), dp(6))
        val back = Ui.iconButton(this, R.drawable.ic_chevron_left, getString(R.string.back))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val a = track.analysis
        val drops = a.sections.count { it.type == SectionType.DROP }
        val names = Ui.column(this)
        names.addView(Ui.text(this, track.title, 17f, Ui.FG, true).also { Form.ellipsize(it, 1) })
        names.addView(Ui.text(this, resources.getQuantityString(R.plurals.track_facts, drops, (a.bpm + 0.5f).toInt(), drops), 13f, Ui.MUTED, false).also { Form.ellipsize(it, 1); it.setPadding(0, dp(3), 0, 0) })
        bar.addView(names, Ui.margins(Ui.lp(0, Ui.WRAP, 1f), this, 4, 0, 10, 0))
        val export = Btn(this, getString(R.string.export), 0, Btn.PRIMARY).small()
        export.setOnClickListener { exportSheet() }
        bar.addView(export, Ui.lp(Ui.WRAP, dp(40)))
        root.addView(bar)

        split = LinearLayout(this)
        root.addView(split, Ui.lp(Ui.MATCH, 0, 1f))
        preview = PreviewView(this)
        preview.clock = { player.position() }
        preview.onBroken = {
            stage.removeAllViews()
            stage.ratio = 0f
            stage.addView(Ui.text(this, getString(R.string.error_graphics), 15f, Ui.MUTED, false).apply { gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), 0) })
        }
        stage = AspectBox(this).apply {
            setBackgroundColor(Ui.BLACK)
            ratio = Session.output.shape.ratio
            contentDescription = getString(R.string.preview)
            addView(preview)
            setOnClickListener { if (player.playing) pause() else play() }
        }
        split.addView(stage)
        controls = Ui.column(this)
        split.addView(controls)

        transport = Ui.row(this)
        transport.setPadding(dp(20), dp(4), dp(20), dp(4))
        now = Ui.text(this, clock(0f), 14f, Ui.FG, true)
        transport.addView(now, Ui.lp(0, Ui.WRAP, 1f))
        playButton = Ui.iconButton(this, R.drawable.ic_play, getString(R.string.play))
        playButton.background = Ui.ripple(this, Ui.RAISED, 23f)
        playButton.setOnClickListener { if (player.playing) pause() else play() }
        transport.addView(playButton)
        transport.addView(Ui.text(this, clock(track.pcm.duration), 14f, Ui.MUTED, false).apply { gravity = Gravity.END }, Ui.lp(0, Ui.WRAP, 1f))
        controls.addView(transport)

        wave = WaveView(this).apply {
            wave = track.wave
            duration = track.pcm.duration
            from = Session.clipStart
            to = Session.clipStart + Session.clipLength
            this.drops = a.sections.filter { it.type == SectionType.DROP }.map { a.timeOfBeat(it.fromBeat.toDouble()) to a.timeOfBeat(it.toBeat.toDouble()) }
            contentDescription = getString(R.string.waveform)
            onSeek = { player.seek(it); preview.requestRender() }
            onClip = { f, e, done ->
                Session.setClip(f, e - f)
                if (done) {
                    player.setLoop(f, e)
                    val at = player.position()
                    if (at < f || at > e) player.seek(f)
                    preview.requestRender()
                }
            }
        }
        Ui.ownEdges(wave)
        controls.addView(wave, Ui.margins(Ui.lp(Ui.MATCH, dp(54)), this, 8, 4, 8, 8))

        scroller = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        panel = Ui.column(this)
        scroller.addView(panel)
        controls.addView(scroller)
        controls.addView(Ui.line(this))
        tools = Ui.row(this)
        tools.setPadding(dp(4), dp(4), dp(4), dp(4))
        for (x in Tool.entries) {
            val t = Ui.column(this)
            t.gravity = Gravity.CENTER
            t.background = Ui.ripple(this, 0, 12f)
            t.addView(Ui.icon(this, x.icon, Ui.MUTED, 22f))
            t.addView(Ui.text(this, getString(x.title), 12f, Ui.MUTED, true).apply { setPadding(0, dp(5), 0, 0); isSingleLine = true }, Ui.lp(Ui.WRAP, Ui.WRAP))
            t.setOnClickListener { Ui.tick(it); if (tool != x || own) { tool = x; own = false; showPanel() } }
            Ui.press(t)
            tools.addView(t, Ui.lp(0, dp(56), 1f))
        }
        controls.addView(tools)

        // While typing, only the picture and the text field stay
        root.addOnLayoutChangeListener { v, _, t, _, bt, _, _, _, _ ->
            val on = resources.displayMetrics.heightPixels - (bt - t) > dp(180) && currentFocus is android.widget.EditText
            if (on != typing) { typing = on; v.post { arrange(resources.configuration) } }
        }
        return root
    }

    /** Picture above the controls, or beside them when the phone is sideways. */
    private fun arrange(c: Configuration) {
        val wide = c.screenWidthDp > c.screenHeightDp
        split.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        stage.layoutParams = if (wide) Ui.lp(0, Ui.MATCH, 1f) else Ui.lp(Ui.MATCH, 0, 1f)
        controls.layoutParams = if (wide) Ui.lp(dp((c.screenWidthDp * 0.46f).toInt().coerceIn(300, 460)), Ui.MATCH) else Ui.lp(Ui.MATCH, Ui.WRAP)
        scroller.layoutParams = if (wide) Ui.lp(Ui.MATCH, 0, 1f) else Ui.lp(Ui.MATCH, dp(if (typing) 112 else (c.screenHeightDp * 0.33f).toInt().coerceIn(190, 320)))
        val less = if (typing) View.GONE else View.VISIBLE
        for (v in listOf(transport, wave, tools)) v.visibility = less
    }

    // ---- playback --------------------------------------------------------------------------------

    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { if (it < 0) main.post { pause() } }
            .build()
    }

    private fun play() {
        getSystemService(AudioManager::class.java).requestAudioFocus(focus)
        player.play()
        preview.run(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        paintPlay()
    }

    private fun pause() {
        if (player.playing) {
            player.pause()
            getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
        }
        preview.run(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        paintPlay()
    }

    private fun paintPlay() {
        Ui.setIcon(playButton, if (player.playing) R.drawable.ic_pause else R.drawable.ic_play, Ui.FG)
        Ui.describe(playButton, getString(if (player.playing) R.string.pause else R.string.play))
    }

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (!resumed) return
            val t = player.position()
            if (wave.position != t) { wave.position = t; wave.invalidate() }
            val s = clock(t)
            if (now.text != s) now.text = s
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun show() {
        val l = Session.look
        preview.show(track.analysis, l, TextArt.overlay(l, track.analysis.bpm))
        if (picturesFor != l.palette) askForPictures()
    }

    // ---- small pictures of the scenes --------------------------------------------------------------

    private val pictures = HashMap<Scene, Bitmap>()
    private var picturesFor: Palette? = null

    /** Draws them one after another, leaving room for the preview in between. */
    private val requestPictures = Runnable {
        val p = Session.look.palette
        picturesFor = p
        nextPicture(p, 0)
    }

    private fun nextPicture(p: Palette, i: Int) {
        if (!resumed) { picturesFor = null; return }   // onResume starts over
        val s = Scene.entries.getOrNull(i) ?: return
        val colors = if (p.id == Palette.MIX) Palette.loud[i * 5 % Palette.loud.size] else p
        preview.thumbnail(s, colors, 248, 140) { b ->
            if (picturesFor != p || isDestroyed) return@thumbnail
            if (b == null) { picturesFor = null; return@thumbnail }
            pictures[s] = b
            sceneCards[s]?.picture = b
            main.postDelayed({ if (picturesFor == p) nextPicture(p, i + 1) }, 40)
        }
    }

    private fun askForPictures() {
        main.removeCallbacks(requestPictures)
        if (!resumed || picturesFor == Session.look.palette) return
        main.postDelayed(requestPictures, 250)
    }

    // ---- panels ----------------------------------------------------------------------------------

    private fun showPanel() {
        hideKeyboard()
        panel.removeAllViews()
        scroller.scrollTo(0, 0)
        sceneCards.clear()
        countLabel = null
        for (x in Tool.entries) (tools.getChildAt(x.ordinal) as LinearLayout).let { t ->
            val on = x == tool
            t.isSelected = on
            Ui.setIcon(t.getChildAt(0) as ImageView, x.icon, if (on) Ui.ACCENT else Ui.MUTED)
            (t.getChildAt(1) as TextView).setTextColor(if (on) Ui.ACCENT else Ui.MUTED)
        }
        panel.setPadding(0, dp(10), 0, dp(20))
        when (tool) {
            Tool.STYLE -> stylePanel(panel)
            Tool.COLOR -> if (own) ownColors(panel) else colorPanel(panel)
            Tool.EFFECTS -> effectsPanel(panel)
            Tool.TEXT -> textPanel(panel)
            Tool.CLIP -> clipPanel(panel)
        }
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(160).start()
    }

    private fun LinearLayout.heading(text: Int, first: Boolean = false, extra: View? = null) {
        val h = label(getString(text), 14f, Kit.medium, Kit.DIM)
        val side = dp(16)
        if (extra == null) addView(h, lp(MATCH, WRAP, l = side, r = side, t = if (first) dp(4) else dp(20), b = dp(9)))
        else addView(row(h.apply { layoutParams = lp(0, WRAP, 1f) }, extra), lp(MATCH, WRAP, l = side, r = side, t = if (first) 0 else dp(12), b = dp(8)))
    }

    private fun LinearLayout.choice(options: List<Int>, selected: Int, onPick: (Int) -> Unit): Segmented {
        val s = Segmented(context, options.map { getString(it) }, selected, onPick)
        addView(s, lp(MATCH, WRAP, l = dp(16), r = dp(16)))
        return s
    }

    private fun strip(views: List<View>): HorizontalScrollView = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(dp(16), 0, dp(6), 0)
        addView(row { gravity = Gravity.TOP; views.forEach { addView(it, lp(WRAP, WRAP, r = dp(10))) } })
    }

    private fun stylePanel(b: LinearLayout) {
        val shuffle = Btn(this, getString(R.string.shuffle), R.drawable.ic_shuffle, Btn.TONAL).small()
        shuffle.setOnClickListener { Ui.tick(it); Session.setLook(Session.look.copy(seed = Random.nextLong())) }
        b.heading(R.string.scenes, first = true, extra = shuffle)
        val cards = Scene.entries.map { s ->
            SceneCard(this, getString(Looks.sceneName(s))).apply {
                picture = pictures[s]
                on = s in Session.look.scenes
                sceneCards[s] = this
                setOnClickListener {
                    val now = Session.look.scenes
                    val next = if (s in now) now - s else now + s
                    if (next.isEmpty()) { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); return@setOnClickListener }
                    pickScenes(next)
                }
                setOnLongClickListener {
                    pickScenes(if (Session.look.scenes == setOf(s)) Scene.entries.toSet() else setOf(s))
                    true
                }
            }
        }
        // Two rows that scroll sideways together
        b.addView(strip(cards.chunked(2).map { pair -> column { pair.forEachIndexed { i, c -> addView(c, lp(WRAP, WRAP, t = if (i == 0) 0 else dp(6))) } } }), lp(MATCH, WRAP))
        val count = label("", 12.5f, Kit.regular, Kit.DIM)
        countLabel = count
        b.addView(row(
            column(count, label(getString(R.string.scenes_hint), 12.5f, Kit.regular, Kit.DIM).apply { setPadding(0, dp(3), 0, 0) }).apply { layoutParams = lp(0, WRAP, 1f, r = dp(12)) },
            Btn(this, getString(R.string.all_scenes), 0, Btn.TONAL).small().onClick { pickScenes(Scene.entries.toSet()) },
        ), lp(MATCH, WRAP, l = dp(16), r = dp(16), t = dp(8)))
        paintCount()

        b.heading(R.string.presets)
        b.addView(strip(Looks.presets.map { (name, apply) ->
            Btn(this, getString(name), 0, Btn.TONAL).small().onClick { Session.setLook(apply(Session.look)); showPanel() }.apply { minimumHeight = dp(40) }
        }), lp(MATCH, WRAP))

        b.addView(SliderView(this, getString(R.string.variety), Session.look.variety) { Session.setLook(Session.look.copy(variety = it)) }, lp(MATCH, WRAP, l = dp(16), r = dp(16), t = dp(22)))
        b.addView(label(getString(R.string.variety_hint), 12.5f, Kit.regular, Kit.DIM), lp(MATCH, WRAP, l = dp(16), r = dp(16), t = dp(4)))

        b.heading(R.string.transitions)
        b.choice(listOf(R.string.blend_quick, R.string.blend_smooth, R.string.blend_long), Session.look.blend.ordinal) {
            Session.setLook(Session.look.copy(blend = Blend.entries[it]))
        }
        b.heading(R.string.pace)
        b.choice(listOf(R.string.pace_slow, R.string.pace_normal, R.string.pace_fast), Session.look.cutRate.ordinal) {
            Session.setLook(Session.look.copy(cutRate = CutRate.entries[it]))
        }
    }

    private fun pickScenes(set: Set<Scene>) {
        Session.setLook(Session.look.copy(scenes = set))
        for ((s, c) in sceneCards) c.on = s in set
        paintCount()
    }

    private fun paintCount() { countLabel?.text = getString(R.string.scenes_on, Session.look.scenes.size, Scene.entries.size) }

    private fun colorPanel(b: LinearLayout) {
        b.heading(R.string.palettes, first = true)
        val cards = ArrayList<Pair<Palette, PaletteCard>>()
        fun mark() { for ((p, c) in cards) c.on = p.id == Session.look.palette.id }
        val views = ArrayList<View>()
        val own = PaletteCard(this, getString(R.string.palette_custom), Session.custom).apply {
            setOnClickListener { Session.setCustom(Session.custom); own = true; showPanel() }
        }
        for (p in listOf(Palette.mix) + Palette.all) {
            val c = PaletteCard(this, getString(Looks.paletteName(p.id)), p).apply {
                setOnClickListener { Session.setLook(Session.look.copy(palette = p)); mark() }
            }
            cards.add(p to c)
            views.add(c)
            if (p.id == Palette.MIX) { cards.add(Session.custom to own); views.add(own) }
        }
        mark()
        b.addView(strip(views), lp(MATCH, WRAP))
        b.heading(R.string.color_changes)
        b.choice(listOf(R.string.color_fixed, R.string.color_swap, R.string.color_drops, R.string.color_beat), Session.look.colorMode.ordinal) {
            Session.setLook(Session.look.copy(colorMode = ColorMode.entries[it]))
        }
    }

    /** Four colours, one picker. The picture above keeps playing while they change. */
    private fun ownColors(b: LinearLayout) {
        val names = listOf(R.string.color_main, R.string.color_second, R.string.color_light, R.string.color_bg)
        var which = 0
        fun get(p: Palette, i: Int) = when (i) { 0 -> p.main; 1 -> p.second; 2 -> p.light; else -> p.bg }
        lateinit var chips: List<View>
        fun paint() = chips.forEachIndexed { i, v ->
            v.background = rounded(get(Session.custom, i) or 0xFF000000.toInt(), dpf(10f), dp(if (i == which) 3 else 1), if (i == which) Kit.TEXT else Kit.LINE)
            v.isSelected = i == which
        }
        val picker = ColorPicker(this) { rgb ->
            val p = Session.custom
            Session.setCustom(when (which) { 0 -> p.copy(main = rgb); 1 -> p.copy(second = rgb); 2 -> p.copy(light = rgb); else -> p.copy(bg = rgb) })
            paint()
        }
        val line = row { gravity = Gravity.TOP }
        chips = names.mapIndexed { i, n ->
            val chip = View(this).apply { contentDescription = getString(n) }
            line.addView(column(chip.apply { layoutParams = lp(MATCH, dp(36)) }, label(getString(n), 12.5f, Kit.medium, Kit.DIM).apply { setPadding(0, dp(5), 0, 0); Form.ellipsize(this, 1) }).apply {
                setOnClickListener { which = i; picker.color = get(Session.custom, i); paint() }
            }, lp(0, WRAP, 1f, r = if (i < 3) dp(10) else 0))
            chip
        }
        paint()
        picker.color = Session.custom.main
        val done = Btn(this, getString(R.string.done), R.drawable.ic_check, Btn.TONAL).small()
        done.setOnClickListener { own = false; showPanel() }
        b.heading(R.string.palette_custom, first = true, extra = done)
        b.addView(line, lp(MATCH, WRAP, l = dp(16), r = dp(16)))
        b.addView(picker, lp(MATCH, dp(150), l = dp(16), r = dp(16), t = dp(10)))
    }

    private fun effectsPanel(b: LinearLayout) {
        val l = Session.look
        fun strobes() = Session.look.run { flash > 0.7f || chaos > 0.3f }
        val warning = row(
            icon(R.drawable.ic_triangle_alert, Kit.TEXT).apply { layoutParams = lp(dp(22), dp(22), r = dp(12)); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER },
            label(getString(R.string.flash_warning), 13f).apply { layoutParams = lp(0, WRAP, 1f) },
        ).apply {
            background = rounded(Kit.RAISED, dpf(12f))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            visibility = if (strobes()) View.VISIBLE else View.GONE
        }
        fun add(name: Int, v: Float, set: Look.(Float) -> Look) = b.addView(
            SliderView(this, getString(name), v) { Session.setLook(Session.look.set(it)); warning.visibility = if (strobes()) View.VISIBLE else View.GONE },
            lp(MATCH, WRAP, l = dp(16), r = dp(16), b = dp(8)),
        )
        add(R.string.fx_chaos, l.chaos) { copy(chaos = it) }
        add(R.string.fx_lights, l.lights) { copy(lights = it) }
        add(R.string.fx_contrast, l.contrast) { copy(contrast = it) }
        add(R.string.fx_glitch, l.glitch) { copy(glitch = it) }
        add(R.string.fx_smear, l.smear) { copy(smear = it) }
        add(R.string.fx_glow, l.glow) { copy(glow = it) }
        add(R.string.fx_punch, l.punch) { copy(punch = it) }
        add(R.string.fx_flash, l.flash) { copy(flash = it) }
        add(R.string.fx_grain, l.grain) { copy(grain = it) }
        b.addView(warning, lp(MATCH, WRAP, l = dp(16), r = dp(16), t = dp(6), b = dp(12)))
    }

    private fun textPanel(b: LinearLayout) {
        val edit = Ui.edit(this, getString(R.string.text_hint), false).apply {
            setText(Session.look.text)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_FULLSCREEN
            filters = arrayOf(InputFilter.LengthFilter(40))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) { Session.setLook(Session.look.copy(text = s.toString())) }
            })
            setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
        }
        b.heading(R.string.your_text, first = true)
        b.addView(edit, lp(MATCH, WRAP, l = dp(16), r = dp(16)))
        b.heading(R.string.text_place)
        b.choice(listOf(R.string.place_back, R.string.place_corner), Session.look.textPlace.ordinal) {
            Session.setLook(Session.look.copy(textPlace = TextPlace.entries[it]))
        }
        b.heading(R.string.timecode)
        b.choice(listOf(R.string.off, R.string.on), if (Session.look.timecode) 1 else 0) { Session.setLook(Session.look.copy(timecode = it == 1)) }
    }

    private fun clipPanel(b: LinearLayout) {
        val o = Session.output
        b.heading(R.string.part, first = true)
        val length = track.pcm.duration
        val parts = Segmented(this, listOf(getString(R.string.whole_track), "60 s", "30 s", "15 s"), o.part.ordinal) {
            Session.setOutput(Session.output.copy(part = Part.entries[it]))
            val from = Session.clipStart
            val to = from + Session.clipLength
            wave.from = from; wave.to = to; wave.invalidate()
            player.setLoop(from, to)
            player.seek(from)
            preview.requestRender()
        }
        parts.enabledAt = { it == 0 || Part.entries[it].seconds < length }
        b.addView(parts, lp(MATCH, WRAP, l = dp(16), r = dp(16)))
        b.addView(label(getString(R.string.part_hint), 12.5f, Kit.regular, Kit.DIM), lp(MATCH, WRAP, l = dp(16), r = dp(16), t = dp(8)))

        b.heading(R.string.shape)
        b.addView(Segmented(this, Shape.entries.map { it.label }, o.shape.ordinal) {
            Session.setOutput(Session.output.copy(shape = Shape.entries[it]))
            stage.ratio = Session.output.shape.ratio
            preview.requestRender()
        }, lp(MATCH, WRAP, l = dp(16), r = dp(16)))
    }

    // ---- export ----------------------------------------------------------------------------------

    /** H.265 only where the phone has a chip for it. */
    private fun codec(): Codec {
        val o = Session.output
        val (w, h) = o.shape.size(o.quality)
        return if (o.codec == Codec.H265 && Encoders.find(Codec.H265, w, h, o.fps) != null) Codec.H265 else Codec.H264
    }

    private fun bitrate(): Int { val o = Session.output; val (w, h) = o.shape.size(o.quality); return Rates.bitrate(o.size, w, h, o.fps) }

    private fun bytes(): Long = Rates.bytes(bitrate(), Rates.sound(bitrate(), track.pcm.rate), Session.clipLength)

    /** The same questions as in the video editor, in the same order. */
    private fun exportSheet() {
        pause()
        hideKeyboard()
        val sizes = listOf(720, 1080, 1440)
        fun ok(q: Int, fps: Int): Boolean { val (w, h) = Session.output.shape.size(q); return VideoExporter.supported(w, h, fps) }
        // What was picked last may not fit this shape
        var o = Session.output
        while (!ok(o.quality, o.fps) && (o.fps == 60 || o.quality > 720)) o = if (o.fps == 60) o.copy(fps = 30) else o.copy(quality = if (o.quality > 1080) 1080 else 720)
        Session.setOutput(o)

        val s = Sheet(this).title(getString(R.string.export))
        val pic = Ui.column(this)
        val info = Ui.text(this, "", 14f, Ui.MUTED, false)
        val note = Ui.text(this, "", 13.5f, Ui.MUTED, false).apply { minLines = 2 }
        fun title(text: String, first: Boolean = false) = pic.addView(Ui.text(this, text, 14f, Ui.MUTED, true), Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), this, 20, if (first) 2 else 16, 20, 9))
        fun paint() {
            val (w, h) = Session.output.shape.size(Session.output.quality)
            note.text = Compress.quality(bitrate(), w, h, Session.output.fps, codec() == Codec.H265)
            info.text = "$w × $h, ${Media.length(Session.clipLength)}, " + Tr.f("about %s", Compress.size(bytes()))
        }
        fun fill() {
            pic.removeAllViews()
            val q = sizes.filter { ok(it, 30) }
            title(Tr.t("Resolution"), true)
            pic.addView(Chips.words(this, q.map { if (it == 1440) "2K" else "${it}p" }.toTypedArray(), q.indexOf(Session.output.quality), null) {
                Session.setOutput(Session.output.copy(quality = q[it]).let { x -> if (x.fps == 60 && !ok(x.quality, 60)) x.copy(fps = 30) else x }); fill()
            })
            if (ok(Session.output.quality, 60)) {
                title(getString(R.string.fps))
                pic.addView(Chips.words(this, arrayOf("30", "60"), if (Session.output.fps == 60) 1 else 0, null) { Session.setOutput(Session.output.copy(fps = if (it == 1) 60 else 30)); fill() })
            }
            pic.addView(SliderView(this, getString(R.string.file_size), Session.output.size, { Compress.size(bytes()) }) { Session.setOutput(Session.output.copy(size = it)); paint() }, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 20, 22, 20, 0))
            pic.addView(note.also { (it.parent as? ViewGroup)?.removeView(it) }, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 20, 4, 20, 10))
            val (w, h) = Session.output.shape.size(Session.output.quality)
            if (Encoders.find(Codec.H265, w, h, Session.output.fps) != null)
                pic.addView(Segmented(this, listOf(Tr.t("Smallest (H.265)"), Tr.t("Plays anywhere (H.264)")), if (codec() == Codec.H265) 0 else 1) { Session.setOutput(Session.output.copy(codec = Codec.entries[it])); paint() }, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 20, 0, 20, 8))
            paint()
        }
        fill()
        s.body.addView(pic)
        s.body.addView(info, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 20, 10, 20, 4))
        s.body.addView(Ui.text(this, Tr.f("Saved to %s", Storage.label(DownloadManager.get(this).destUri)), 14f, Ui.MUTED, false), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 20, 0, 20, 8))
        val go = s.button(getString(R.string.export), R.drawable.ic_upload, Btn.PRIMARY, null)
        go.setOnClickListener {
            if (Environment.getExternalStorageDirectory().usableSpace < bytes() + 100_000_000L) s.close {
                val x = Sheet(this).title(Tr.t("Not enough space")).message(Tr.t("The phone doesn't have room for this video. Choose a smaller size or free some space."))
                x.button(Tr.t("Change settings"), 0, Btn.PRIMARY) { exportSheet() }
                x.button(Tr.t("Close"), 0, Btn.TONAL, null)
                x.show()
            } else s.close { export() }
        }
        s.show()
    }

    private fun export() {
        val o = Session.output
        val (w, h) = o.shape.size(o.quality)
        val rate = bitrate()
        val codec = codec()
        val l = Session.look.let { it.copy(grain = it.grain * Rates.grain(rate, w, h, o.fps, codec == Codec.H265)) }
        Exports.add(this, Orders.export(ExportSpec(
            track.pcm, track.analysis, l, TextArt.overlay(l, track.analysis.bpm), Session.clipStart, Session.clipLength, w, h, o.fps, track.title,
            codec, rate, Rates.sound(rate, track.pcm.rate),
        )))
        Go.library(this)
        finish()
    }

    private fun hideKeyboard() {
        val v = currentFocus ?: return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
        v.clearFocus()
    }
}
