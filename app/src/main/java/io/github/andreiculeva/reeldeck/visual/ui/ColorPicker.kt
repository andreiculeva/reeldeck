package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/** A brightness and saturation field with a hue strip under it. */
class ColorPicker(context: Context, private val onPick: (Int) -> Unit) : View(context) {
    private val hsv = floatArrayOf(0f, 1f, 1f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var onHue = false

    private val strip get() = dpf(28f)
    private val gap get() = dpf(14f)
    private val field get() = height - strip - gap

    var color: Int
        get() = Color.HSVToColor(hsv) and 0xFFFFFF
        set(v) {
            val h = hsv[0]
            Color.colorToHSV(v or 0xFF000000.toInt(), hsv)
            if (hsv[1] < 0.01f) hsv[0] = h // grey has no hue of its own, so keep the last one
            invalidate()
        }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val r = dpf(10f)
        val pure = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.shader = LinearGradient(0f, 0f, w, 0f, Color.WHITE, pure, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, field, r, r, p)
        p.shader = LinearGradient(0f, 0f, 0f, field, 0, Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, field, r, r, p)
        val hues = IntArray(13) { Color.HSVToColor(floatArrayOf(it * 30f % 360f, 1f, 1f)) }
        p.shader = LinearGradient(0f, 0f, w, 0f, hues, null, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, height - strip, w, height.toFloat(), r, r, p)
        p.shader = null

        val x = (hsv[1] * w).coerceIn(dpf(11f), w - dpf(11f))
        val y = ((1 - hsv[2]) * field).coerceIn(dpf(11f), field - dpf(11f))
        p.color = Color.BLACK
        c.drawCircle(x, y, dpf(11f), p)
        p.color = Color.WHITE
        c.drawCircle(x, y, dpf(10f), p)
        p.color = Color.HSVToColor(hsv)
        c.drawCircle(x, y, dpf(7.5f), p)

        val hx = (hsv[0] / 360f * w).coerceIn(dpf(5f), w - dpf(5f))
        p.color = Color.BLACK
        c.drawRoundRect(hx - dpf(5f), height - strip - dpf(3f), hx + dpf(5f), height.toFloat(), dpf(3f), dpf(3f), p)
        p.color = Color.WHITE
        c.drawRoundRect(hx - dpf(4f), height - strip - dpf(2f), hx + dpf(4f), height - dpf(1f), dpf(2f), dpf(2f), p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); onHue = e.y > field + gap / 2 }
            MotionEvent.ACTION_UP -> performClick()
        }
        val x = (e.x / width).coerceIn(0f, 1f)
        if (onHue) hsv[0] = (x * 360f).coerceAtMost(359.9f) else { hsv[1] = x; hsv[2] = 1f - (e.y / field).coerceIn(0f, 1f) }
        invalidate()
        onPick(color)
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
