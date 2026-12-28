package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.CheckBox
import io.github.andreiculeva.reeldeck.visual.engine.Palette

/** A scene: its own picture in the current colours, its name, and whether it is in the mix. */
class SceneCard(context: Context, private val name: String) : View(context) {
    var picture: Bitmap? = null
        set(v) { field = v; shader = null; invalidate() }
    var on = true
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.medium; textSize = 13f * resources.displayMetrics.scaledDensity }
    private val r = RectF()
    private var shader: BitmapShader? = null

    init { contentDescription = name; background = null }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(dp(124), (dpf(70f) + t.textSize * 1.75f).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = dpf(70f)
        val rad = dpf(10f)
        r.set(0f, 0f, w, h)
        val b = picture
        p.alpha = 255
        if (b != null) {
            val s = shader ?: BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                it.setLocalMatrix(Matrix().apply { setScale(w / b.width, h / b.height) })
                shader = it
            }
            p.shader = s
            p.alpha = if (on) 255 else 70
        } else p.color = Kit.RAISED
        c.drawRoundRect(r, rad, rad, p)
        p.shader = null
        p.alpha = 255
        if (on) {
            val x = w - dpf(15f)
            val y = dpf(15f)
            p.color = Kit.accent
            c.drawCircle(x, y, dpf(9f), p)
            p.color = Kit.onAccent
            p.style = Paint.Style.STROKE
            p.strokeWidth = dpf(1.8f)
            p.strokeCap = Paint.Cap.ROUND
            c.drawLine(x - dpf(3.6f), y + dpf(0.2f), x - dpf(1f), y + dpf(2.8f), p)
            c.drawLine(x - dpf(1f), y + dpf(2.8f), x + dpf(3.8f), y - dpf(2.6f), p)
            p.style = Paint.Style.FILL
        }
        t.color = if (on) Kit.TEXT else Kit.DIM
        c.drawText(name, dpf(1f), h + t.textSize * 1.35f, t)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = CheckBox::class.java.name
        info.isCheckable = true
        info.isChecked = on
    }
}

/** A palette drawn as a small poster: background, a broad main band, second and highlight. */
class PaletteCard(context: Context, private val name: String, palette: Palette) : View(context) {
    var palette = palette
        set(v) { field = v; invalidate() }
    var on = false
        set(v) { field = v; isSelected = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.medium; textSize = 13f * resources.displayMetrics.scaledDensity }
    private val r = RectF()

    init { contentDescription = name }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(dp(92), (dpf(62f) + t.textSize * 1.75f).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = dpf(62f)
        val rad = dpf(10f)
        fun full(x: Int) = x or 0xFF000000.toInt()
        val save = c.save()
        val clip = android.graphics.Path().apply { r.set(0f, 0f, w, h); addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW) }
        c.clipPath(clip)
        c.drawColor(full(palette.bg))
        p.style = Paint.Style.FILL
        if (palette.id == Palette.MIX) {
            val n = Palette.all.size
            for ((i, x) in Palette.all.withIndex()) {
                p.color = full(x.main); c.drawRect(w * i / n, 0f, w * (i + 1) / n + 1f, h * 0.68f, p)
                p.color = full(x.second); c.drawRect(w * i / n, h * 0.68f, w * (i + 1) / n + 1f, h, p)
            }
        } else {
            p.color = full(palette.main); c.drawRect(0f, 0f, w * 0.56f, h, p)
            p.color = full(palette.second); c.drawRect(w * 0.56f, 0f, w * 0.80f, h, p)
            p.color = full(palette.light); c.drawRect(w * 0.80f, 0f, w * 0.88f, h, p)
        }
        c.restoreToCount(save)
        if (on) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = dpf(3f)
            p.color = Kit.PANEL
            r.set(dpf(3.5f), dpf(3.5f), w - dpf(3.5f), h - dpf(3.5f))
            c.drawRoundRect(r, rad - dpf(2f), rad - dpf(2f), p)
            p.strokeWidth = dpf(2f)
            p.color = Kit.TEXT
            r.set(dpf(1f), dpf(1f), w - dpf(1f), h - dpf(1f))
            c.drawRoundRect(r, rad, rad, p)
        } else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = dpf(1f)
            p.color = Kit.LINE
            r.set(dpf(0.5f), dpf(0.5f), w - dpf(0.5f), h - dpf(0.5f))
            c.drawRoundRect(r, rad, rad, p)
        }
        t.color = if (on) Kit.TEXT else Kit.DIM
        c.drawText(name, dpf(1f), h + t.textSize * 1.35f, t)
    }
}
