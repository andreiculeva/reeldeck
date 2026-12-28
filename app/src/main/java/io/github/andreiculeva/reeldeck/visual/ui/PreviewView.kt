package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.util.Log
import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import io.github.andreiculeva.reeldeck.visual.engine.Timeline
import io.github.andreiculeva.reeldeck.visual.engine.Tint
import io.github.andreiculeva.reeldeck.visual.gl.Overlay
import io.github.andreiculeva.reeldeck.visual.gl.VisualEngine
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

/** The live picture. It asks [clock] for the current time and draws exactly what the export would. */
class PreviewView(context: Context) : GLSurfaceView(context), GLSurfaceView.Renderer {
    @Volatile var clock: () -> Float = { 0f }
    @Volatile private var timeline: Timeline? = null
    /** Called on the main thread if the phone cannot run the visuals at all. */
    var onBroken: () -> Unit = {}
    /** Called on the main thread when there is something to see, each time the picture has to start again. */
    var onFirstFrame: () -> Unit = {}
    private var fresh = true

    /** Has [onFirstFrame] called again for the next picture. */
    fun renew() = queueEvent { fresh = true }

    private val engine = VisualEngine(context.assets)
    private val frame = Frame()
    private var w = 1
    private var h = 1
    private var ready = false
    private var lastT = -1f
    private var overlayLate = false
    private var overlay = Overlay(null, corner = false, timecode = false, bpm = 0)

    // Picture size follows what the phone can keep up with
    private var short = 540
    private var lastNs = 0L
    private var slow = 0
    private var counted = 0
    @Volatile private var running = false

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(a: Analysis, look: Look, overlay: Overlay) {
        val t = Timeline(a, look)
        queueEvent {
            timeline = t
            this.overlay = overlay
            if (ready && engine.hasContext()) engine.setOverlay(overlay) else overlayLate = true
        }
        requestRender()
    }

    fun run(on: Boolean) {
        running = on
        lastNs = 0L
        renderMode = if (on) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        requestRender()
    }

    /** Draws a small still of one scene. The first one of each also compiles it for the preview. */
    fun thumbnail(s: Scene, palette: Palette, width: Int, height: Int, done: (Bitmap?) -> Unit) = queueEvent {
        val b = if (!ready || !engine.hasContext()) null else try {
            val began = System.nanoTime()
            engine.thumbnail(still(s, palette), width, height).also { Log.i("Reeldeck", "${s.id} ready in ${(System.nanoTime() - began) / 1_000_000} ms") }
        } catch (e: Exception) {
            Log.e("Reeldeck", "Thumbnail ${s.id} failed", e)
            null
        }
        post { done(b) }
    }

    private fun still(s: Scene, p: Palette) = Frame().apply {
        from.scene = s
        // Hand-picked where the first choice does not show the scene at its best
        val pick = when (s) {
            Scene.SHAPES -> floatArrayOf(0.12f, 0.3f, 0.62f, 0.4f)
            Scene.BLOCKS -> floatArrayOf(0.8f, 0.25f, 0.3f, 0.2f)
            Scene.TUNNEL -> floatArrayOf(0.2f, 0.62f, 0.7f, 0.3f)
            Scene.MACHINE -> floatArrayOf(0.7f, 0.7f, 0.3f, 0.1f)
            Scene.IRIS -> floatArrayOf(0.3f, 0.9f, 0.3f, 0.2f)
            Scene.BARS -> floatArrayOf(0.2f, 0.2f, 0.3f, 0.8f)
            Scene.CORRIDOR -> floatArrayOf(0.62f, 0.7f, 0.2f, 0.4f)
            Scene.HELIX -> floatArrayOf(0.7f, 0.3f, 0.8f, 0.5f)
            Scene.PENDULUM -> floatArrayOf(0.8f, 0.5f, 0.5f, 0.5f)
            Scene.SKULL -> floatArrayOf(0.3f, 0.2f, 0.05f, 0.5f)
            Scene.SCOPE -> floatArrayOf(0.5f, 0.3f, 0.5f, 0.5f)
            else -> floatArrayOf(0.3f, 0.45f, 0.42f, 0.5f)
        }
        pick.copyInto(from.seed)
        beat = 33.18f
        from.beats = 9.2f
        travel = 24.3f
        kick = 0.45f; bass = 0.6f; mid = 0.55f; high = 0.4f; hat = 0.3f; energy = 0.8f
        glow = 0.4f
        contrast = 0.75f
        time = 15f
        Tint.linear(p.bg, from.colors, 0)
        Tint.linear(p.main, from.colors, 3)
        Tint.linear(p.second, from.colors, 6)
        Tint.linear(p.light, from.colors, 9)
        Tint.linear(p.light, light, 0)
        Tint.separate(from.colors)
        from.colors.copyInto(colors)
    }

    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(nw, nh, ow, oh)
        fit()
    }

    private fun fit() {
        if (width == 0 || height == 0) return
        val s = minOf(short, minOf(width, height))
        val k = s / minOf(width, height).toFloat()
        holder.setFixedSize((width * k).toInt().coerceAtLeast(2), (height * k).toInt().coerceAtLeast(2))
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            fresh = true
            engine.create()
            engine.setOverlay(overlay)
            ready = true
        } catch (e: Exception) {
            Log.e("Reeldeck", "Graphics failed to start", e)
            post { onBroken() }
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height }

    override fun onDrawFrame(gl: GL10?) {
        val tl = timeline ?: return
        if (!ready) return
        val t = clock()
        try {
            if (overlayLate) { overlayLate = false; engine.setOverlay(overlay) }
            if (abs(t - lastT) > 0.25f) engine.reset()
            lastT = t
            tl.fill(t, frame)
            engine.draw(frame, w, h)
            if (fresh) { fresh = false; post { onFirstFrame() } }
        } catch (e: Exception) {
            Log.e("Reeldeck", "Drawing failed", e)
            ready = false
            post { onBroken() }
            return
        }
        pace()
    }

    /** Lowers the preview size, never the export size, when frames come too slowly. */
    private fun pace() {
        val now = System.nanoTime()
        val gap = now - lastNs
        lastNs = now
        if (!running || gap > 400_000_000L) { slow = 0; counted = 0; return }
        counted++
        if (gap > 27_000_000L) slow++
        if (counted >= 60) {
            if (slow > 30 && short > 240) {
                short = short * 3 / 4
                post { fit() }
            }
            slow = 0
            counted = 0
        }
    }
}
