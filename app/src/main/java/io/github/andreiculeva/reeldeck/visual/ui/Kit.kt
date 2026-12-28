package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.github.andreiculeva.reeldeck.Ui

/** The app's colours and type, for the parts written in Kotlin. They come from [Ui]. */
object Kit {
    const val BG = Ui.BG
    const val PANEL = Ui.SURFACE
    const val RAISED = Ui.RAISED
    const val LINE = Ui.LINE
    const val TEXT = Ui.FG
    const val DIM = Ui.MUTED

    val regular: Typeface get() = Ui.face(0)
    val medium: Typeface get() = Ui.face(1)
    val bold: Typeface get() = Ui.face(2)

    val accent get() = Ui.ACCENT
    val onAccent get() = Ui.ON_ACCENT

    /** The heavy, wide type of the words inside a music video. Not used on screen. */
    lateinit var film: Typeface
        private set

    @Synchronized fun init(c: Context) {
        if (::film.isInitialized) return
        film = Typeface.Builder(c.assets, "fonts/archivo.ttf").setFontVariationSettings("'wght' 850, 'wdth' 125").setWeight(850).build() ?: Typeface.DEFAULT_BOLD
    }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun View.dp(v: Int): Int = context.dp(v)
fun View.dpf(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.label(text: CharSequence, size: Float, face: Typeface = Kit.regular, color: Int = Kit.TEXT) = TextView(this).apply {
    this.text = text
    textSize = size
    typeface = face
    setTextColor(color)
    includeFontPadding = false
    setLineSpacing(0f, 1.22f)
    fontFeatureSettings = "tnum"
}

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun rippled(content: Drawable?, radius: Float, tint: Int = 0x33FFFFFF): Drawable =
    RippleDrawable(ColorStateList.valueOf(tint), content, rounded(Color.WHITE, radius))

fun Context.icon(res: Int, color: Int = Kit.TEXT) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    scaleType = ImageView.ScaleType.CENTER
}

fun Context.row(vararg views: View, block: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    views.forEach { addView(it) }
    block()
}

fun Context.column(vararg views: View, block: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    views.forEach { addView(it) }
    block()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }

fun clock(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** A flat bar in the app's colour, out of 1000. */
fun Context.progressBar() = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
    max = 1000
    progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(
        rounded(Kit.LINE, dpf(3f)),
        android.graphics.drawable.ClipDrawable(rounded(Kit.accent, dpf(3f)), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL),
    )).apply { setId(0, android.R.id.background); setId(1, android.R.id.progress) }
}
