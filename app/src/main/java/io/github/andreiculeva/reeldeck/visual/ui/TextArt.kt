package io.github.andreiculeva.reeldeck.visual.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.TextPlace
import io.github.andreiculeva.reeldeck.visual.gl.Overlay

/** Draws the user's text into a tight white-on-clear bitmap. */
object TextArt {
    fun overlay(look: Look, bpm: Float): Overlay {
        val s = look.text.trim()
        return Overlay(if (s.isEmpty()) null else draw(s), look.textPlace == TextPlace.CORNER, look.timecode, (bpm + 0.5f).toInt())
    }

    private fun draw(s: String): Bitmap {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Kit.film; textSize = 400f; color = Color.WHITE; letterSpacing = -0.02f }
        val b = Rect()
        p.getTextBounds(s, 0, s.length, b)
        val scale = minOf(1f, 1960f / b.width().coerceAtLeast(1))
        p.textSize *= scale
        p.getTextBounds(s, 0, s.length, b)
        val pad = 12
        val out = Bitmap.createBitmap((b.width() + pad * 2).coerceAtLeast(8), (b.height() + pad * 2).coerceAtLeast(8), Bitmap.Config.ARGB_8888)
        Canvas(out).drawText(s, pad - b.left.toFloat(), pad - b.top.toFloat(), p)
        return out
    }
}
