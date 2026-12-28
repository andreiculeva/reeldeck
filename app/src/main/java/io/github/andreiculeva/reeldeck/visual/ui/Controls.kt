package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.SeekBar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A named slider: the label sits on the left, the value on the right, the track underneath. */
class SliderView(
    context: Context, private val name: String, value: Float,
    /** How the value reads; plain sliders show 0 to 100. */
    private val show: (Float) -> String = { "${(it * 100 + 0.5f).toInt()}" },
    private val onChange: (Float) -> Unit,
) : View(context) {
    var value = value
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.regular; textSize = sp(15f); color = Kit.TEXT }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Kit.medium; textSize = sp(14.5f); color = Kit.TEXT; textAlign = Paint.Align.RIGHT; fontFeatureSettings = "tnum"
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    init { isFocusable = true; contentDescription = name }

    private fun sp(v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize((text.textSize + dp(38)).toInt(), h))

    override fun onDraw(c: Canvas) {
        val pad = dpf(8f)
        val base = text.textSize + dpf(2f)
        c.drawText(name, 0f, base, text)
        c.drawText(show(value), width.toFloat(), base, number)
        val y = base + dpf(19f)
        val x0 = pad
        val x1 = width - pad
        val x = x0 + (x1 - x0) * value
        line.color = Kit.LINE
        c.drawRoundRect(x0 - pad / 2, y - dpf(1f), x1 + pad / 2, y + dpf(1f), dpf(1f), dpf(1f), line)
        line.color = Kit.accent
        c.drawRoundRect(x0 - pad / 2, y - dpf(1f), x, y + dpf(1f), dpf(1f), dpf(1f), line)
        c.drawCircle(x, y, if (dragging) dpf(8f) else dpf(6f), line)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val slop = dpf(6f)
                    if (abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) {
                        dragging = true
                        parent.requestDisallowInterceptTouchEvent(true)
                    }
                }
                if (dragging) set(e.x)
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) set(e.x)
                dragging = false
                invalidate()
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> { dragging = false; invalidate() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    private fun set(x: Float) = change((x - dpf(8f)) / (width - dpf(16f)))

    private fun change(v: Float) {
        val n = (v.coerceIn(0f, 1f) * 100 + 0.5f).toInt() / 100f
        if (n == value) return
        if (n == 0f || n == 1f) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        value = n
        onChange(n)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        if (android.os.Build.VERSION.SDK_INT >= 30) info.stateDescription = show(value)
        info.rangeInfo = @Suppress("DEPRECATION") AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, value * 100)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> change(value + 0.1f)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> change(value - 0.1f)
            else -> return super.performAccessibilityAction(action, args)
        }
        return true
    }
}

/** A row of choices where exactly one is on. */
class Segmented(context: Context, private val options: List<String>, selected: Int, private val onPick: (Int) -> Unit) :
    android.widget.LinearLayout(context) {
    var selected = selected
        set(v) { field = v; paint() }
    var enabledAt: (Int) -> Boolean = { true }
        set(v) { field = v; paint() }

    init {
        background = rounded(Kit.PANEL, dpf(12f))
        setPadding(dp(3), dp(3), dp(3), dp(3))
        options.forEachIndexed { i, s ->
            addView(context.label(s, 14f, Kit.medium).apply {
                gravity = android.view.Gravity.CENTER
                maxLines = 2
                setPadding(dp(6), dp(4), dp(6), dp(4))
                setOnClickListener {
                    if (!enabledAt(i) || i == this@Segmented.selected) return@setOnClickListener
                    this@Segmented.selected = i
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onPick(i)
                }
            }, lp(0, MATCH, 1f))
        }
        minimumHeight = dp(44)
        paint()
    }

    private fun paint() {
        for (i in 0 until childCount) {
            val v = getChildAt(i) as android.widget.TextView
            val on = i == selected
            v.isSelected = on
            v.isEnabled = enabledAt(i)
            v.background = if (on) rounded(Kit.RAISED, dpf(10f)) else rippled(null, dpf(10f))
            v.setTextColor(if (on) Kit.TEXT else if (v.isEnabled) Kit.DIM else 0xFF5F6670.toInt())
        }
    }
}

/** The track as bars, with the part that will be exported, the drops, and the playhead. */
class WaveView(context: Context) : View(context) {
    var wave: FloatArray = FloatArray(0)
    var duration = 0f
    var from = 0f
    var to = 0f
    var position = 0f
    /** Start and end of the bright drop sections, in seconds. */
    var drops: List<Pair<Float, Float>> = emptyList()
    var loading = -1f
    var canTrim = true

    var onSeek: (Float) -> Unit = {}
    var onClip: (Float, Float, Boolean) -> Unit = { _, _, _ -> }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()

    private enum class Grab { NONE, LEFT, RIGHT, SEEK }

    private var grab = Grab.NONE
    private var grabOffset = 0f

    private val side get() = dpf(12f)
    private fun x(t: Float) = side + (width - 2 * side) * (if (duration > 0) t / duration else 0f)
    private fun t(x: Float) = ((x - side) / (width - 2 * side)).coerceIn(0f, 1f) * duration

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val mid = h / 2
        val step = dpf(3f)
        val n = ((width - 2 * side) / step).toInt()
        if (n <= 0) return
        p.style = Paint.Style.FILL
        for (i in 0 until n) {
            val f = (i + 0.5f) / n
            var v = 0f
            if (wave.isNotEmpty()) {
                val a = (i.toLong() * wave.size / n).toInt()
                val b = max(a + 1, ((i + 1L) * wave.size / n).toInt())
                for (k in a until min(b, wave.size)) v = max(v, wave[k])
            }
            val time = f * duration
            val inside = loading >= 0f || time in from..to
            val past = loading < 0f && time <= position && inside
            p.color = when {
                loading >= 0f -> if (f <= loading) Kit.TEXT else Kit.LINE
                !inside -> Kit.LINE
                past -> Kit.accent
                else -> 0xFFC9CDD3.toInt()
            }
            val bar = max(dpf(1f), v * (mid - dpf(9f)))
            val x = side + (i + 0.5f) * step
            c.drawRect(x - dpf(0.9f), mid - bar, x + dpf(0.9f), mid + bar, p)
        }
        if (loading >= 0f) return
        // Drops: a solid bar along the bottom edge
        p.color = Kit.accent
        for ((a, b) in drops) c.drawRect(x(a), h - dpf(3f), max(x(a) + dpf(2f), x(b) - dpf(1f)), h, p)

        if (canTrim) {
            p.color = Kit.accent
            for (left in booleanArrayOf(true, false)) {
                val hx = x(if (left) from else to)
                r.set(if (left) hx - side else hx, 0f, if (left) hx else hx + side, h - dpf(5f))
                path.reset()
                val rad = dpf(4f)
                val radii = if (left) floatArrayOf(rad, rad, 0f, 0f, 0f, 0f, rad, rad) else floatArrayOf(0f, 0f, rad, rad, rad, rad, 0f, 0f)
                path.addRoundRect(r, radii, Path.Direction.CW)
                c.drawPath(path, p)
                p.color = Kit.BG
                c.drawRoundRect(r.centerX() - dpf(0.9f), r.centerY() - dpf(7f), r.centerX() + dpf(0.9f), r.centerY() + dpf(7f), dpf(1f), dpf(1f), p)
                p.color = Kit.accent
            }
        }
        val px = x(position.coerceIn(from, to))
        p.color = Kit.BG
        c.drawRect(px - dpf(2.5f), 0f, px + dpf(2.5f), h - dpf(5f), p)
        p.color = Kit.TEXT
        c.drawRect(px - dpf(1f), 0f, px + dpf(1f), h - dpf(5f), p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (loading >= 0f || duration <= 0f) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                val reach = dpf(22f)
                val dl = abs(e.x - (x(from) - side / 2))
                val dr = abs(e.x - (x(to) + side / 2))
                grab = when {
                    canTrim && dl < reach && dl <= dr -> Grab.LEFT
                    canTrim && dr < reach -> Grab.RIGHT
                    else -> Grab.SEEK
                }
                grabOffset = when (grab) { Grab.LEFT -> x(from) - e.x; Grab.RIGHT -> x(to) - e.x; else -> 0f }
                if (grab == Grab.SEEK) seek(e.x) else performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            MotionEvent.ACTION_MOVE -> move(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                move(e.x)
                if (grab == Grab.LEFT || grab == Grab.RIGHT) onClip(from, to, true)
                grab = Grab.NONE
                performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    private fun seek(x: Float) {
        val s = t(x).coerceIn(from, to)
        position = s
        onSeek(s)
        invalidate()
    }

    private fun move(x: Float) {
        val least = min(2f, duration)
        when (grab) {
            Grab.LEFT -> { from = t(x + grabOffset).coerceIn(0f, to - least); onClip(from, to, false) }
            Grab.RIGHT -> { to = t(x + grabOffset).coerceIn(from + least, duration); onClip(from, to, false) }
            Grab.SEEK -> seek(x)
            Grab.NONE -> return
        }
        invalidate()
    }
}

/** Gives its only child the largest size with the right proportions, centred. */
class AspectBox(context: Context) : FrameLayout(context) {
    /** Width over height; 0 fills the box. */
    var ratio = 0f
        set(v) { if (field != v) { field = v; requestLayout() } }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        var cw = w
        var ch = h
        if (ratio > 0f && w > 0 && h > 0) {
            if (w / h.toFloat() > ratio) cw = (h * ratio + 0.5f).toInt() else ch = (w / ratio + 0.5f).toInt()
        }
        for (i in 0 until childCount) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val x = (r - l - c.measuredWidth) / 2
            val y = (b - t - c.measuredHeight) / 2
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }
}
