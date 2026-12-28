package io.github.andreiculeva.reeldeck.visual.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30 as GL
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import io.github.andreiculeva.reeldeck.visual.engine.Timeline
import io.github.andreiculeva.reeldeck.visual.engine.Tint
import io.github.andreiculeva.reeldeck.visual.gl.Overlay
import io.github.andreiculeva.reeldeck.visual.gl.VisualEngine
import io.github.andreiculeva.reeldeck.visual.media.Trial
import kotlin.math.abs

/**
 * The live picture. It asks [clock] for the current time and draws exactly what the export would.
 *
 * All drawing happens on a thread of its own, and the main thread never waits for it: preparing a scene can take
 * the phone a while, and buttons have to answer all the same. The picture is part of the page like any other
 * view, so it scrolls, fades and changes pages together with the rest.
 */
class PreviewView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile var clock: () -> Float = { 0f }
    @Volatile private var timeline: Timeline? = null
    @Volatile private var overlay = Overlay(null, corner = false, timecode = false, bpm = 0)
    /** Called on the main thread if the phone cannot run the visuals at all. */
    var onBroken: () -> Unit = {}
    /** Called on the main thread when there is something to see, each time the picture has to start again. */
    var onFirstFrame: () -> Unit = {}

    @Volatile private var running = false
    @Volatile private var paused = false
    /** The shorter side of the picture. It follows what the phone can keep up with. */
    private var short = 540
    private var painter: Painter? = null

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    private fun painter() = painter ?: Painter().also { painter = it }

    /** Has [onFirstFrame] called again for the next picture. */
    fun renew() { painter?.let { p -> p.run { p.fresh = true } } }

    fun show(a: Analysis, look: Look, overlay: Overlay) {
        val t = Timeline(a, look)
        val p = painter()
        p.run {
            timeline = t
            this.overlay = overlay
            p.engine.setOverlay(overlay)
            p.ask()
        }
    }

    fun run(on: Boolean) {
        running = on
        requestRender()
    }

    fun requestRender() { painter?.let { p -> p.run { p.lastNs = 0L; p.ask() } } }

    fun onPause() { paused = true }

    fun onResume() { paused = false; requestRender() }

    /** Draws a small still of one scene. The first one of each also compiles it for the preview. */
    fun thumbnail(s: Scene, palette: Palette, width: Int, height: Int, done: (Bitmap?) -> Unit) {
        val p = painter()
        p.run {
            val b = if (Trial.blind) null else try {
                val began = System.nanoTime()
                p.engine.thumbnail(still(s, palette), width, height).also { Log.i("Reeldeck", "${s.id} ready in ${(System.nanoTime() - began) / 1_000_000} ms") }
            } catch (e: Exception) {
                Log.e("Reeldeck", "Thumbnail ${s.id} failed", e)
                null
            }
            post { done(b) }
        }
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

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) = fit()

    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = fit()

    override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit

    /** The drawing thread may be using it this very moment, so it is that thread that lets go of it. */
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        val p = painter ?: return true
        if (!p.post { p.detach(); t.release() }) t.release()
        return false
    }

    private fun fit() {
        val t = surfaceTexture ?: return
        if (width == 0 || height == 0) return
        val w = width
        val h = height
        val p = painter()
        p.run { p.attach(t, w, h) }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        painter?.quit()
        painter = null
    }

    /** The thread that draws, with everything only it may touch. */
    private inner class Painter : Choreographer.FrameCallback {
        val engine = VisualEngine(context.assets)
        private val thread = HandlerThread("preview", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        private val hands = Handler(thread.looper)
        private var display = EGL14.EGL_NO_DISPLAY
        private var gl: EGLContext = EGL14.EGL_NO_CONTEXT
        private var config: EGLConfig? = null
        /** Somewhere to draw to while the view is not there, so that small pictures can be made at any time. */
        private var idle: EGLSurface = EGL14.EGL_NO_SURFACE
        private var window: EGLSurface = EGL14.EGL_NO_SURFACE
        private val frame = Frame()
        /** The size of the view. */
        private var wide = 1
        private var high = 1
        /**
         * The picture is drawn here first, as small as this phone needs it, and then stretched over the view. The view's
         * own buffers have to keep the size of the view: Android sets it again, without a word, whenever the page comes back.
         */
        private val stage = IntArray(1)
        private val stageTex = IntArray(1)
        private var stageW = 0
        private var stageH = 0
        private var ready = false
        private var asked = false
        private var lastT = -1f
        var fresh = true

        // How well the phone keeps up
        var lastNs = 0L
        private var slow = 0
        private var counted = 0

        init { hands.post { start() } }

        fun post(what: () -> Unit) = hands.post(what)

        /** Does something that needs the graphics, unless there are none. */
        fun run(what: () -> Unit) = hands.post { if (ready) try { what() } catch (e: Exception) { broken(e) } }

        private fun start() {
            try {
                display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                val v = IntArray(2)
                check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, v, 0, v, 1)) { "No graphics display" }
                val configs = arrayOfNulls<EGLConfig>(1)
                val n = IntArray(1)
                val attrs = intArrayOf(
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
                )
                check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0) { "No graphics mode" }
                config = configs[0]
                gl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
                check(gl != EGL14.EGL_NO_CONTEXT) { "No OpenGL ES 3" }
                idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 2, EGL14.EGL_HEIGHT, 2, EGL14.EGL_NONE), 0)
                check(EGL14.eglMakeCurrent(display, idle, idle, gl)) { "The graphics did not start" }
                engine.create()
                engine.setOverlay(overlay)
                ready = true
            } catch (e: Exception) {
                broken(e)
            }
        }

        private fun broken(e: Exception) {
            Log.e("Reeldeck", "The preview failed", e)
            ready = false
            this@PreviewView.post { onBroken() }
        }

        fun attach(t: SurfaceTexture, width: Int, height: Int) {
            detach()
            window = EGL14.eglCreateWindowSurface(display, config, t, intArrayOf(EGL14.EGL_NONE), 0)
            if (window == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, window, window, gl)) {
                // The view has gone in the meantime. It says so itself, right after this
                Log.w("Reeldeck", "The preview has nowhere to draw")
                detach()
                return
            }
            // Frames are timed by the screen, below. Waiting for one to be shown could take forever on a hidden page
            EGL14.eglSwapInterval(display, 0)
            wide = width
            high = height
            ask()
        }

        fun detach() {
            if (window == EGL14.EGL_NO_SURFACE) return
            EGL14.eglMakeCurrent(display, idle, idle, gl)
            EGL14.eglDestroySurface(display, window)
            window = EGL14.EGL_NO_SURFACE
        }

        /** One more picture, together with the screen's next one. */
        fun ask() {
            if (asked || window == EGL14.EGL_NO_SURFACE) return
            asked = true
            Choreographer.getInstance().postFrameCallback(this)
        }

        override fun doFrame(ns: Long) {
            asked = false
            val tl = timeline
            if (!ready || paused || tl == null || window == EGL14.EGL_NO_SURFACE || Trial.blind) return
            try {
                val t = clock()
                if (abs(t - lastT) > 0.25f) engine.reset()
                lastT = t
                tl.fill(t, frame)
                draw(frame)
            } catch (e: Exception) {
                broken(e)
                return
            }
            if (!EGL14.eglSwapBuffers(display, window)) {
                Log.w("Reeldeck", "The preview lost its page: 0x" + Integer.toHexString(EGL14.eglGetError()))
                detach()
                return
            }
            if (fresh) { fresh = false; this@PreviewView.post { onFirstFrame() } }
            if (running) { pace(); ask() }
        }

        private fun draw(f: Frame) {
            val side = minOf(wide, high)
            val k = minOf(short, side) / side.toFloat()
            val w = (wide * k).toInt().coerceAtLeast(2)
            val h = (high * k).toInt().coerceAtLeast(2)
            if (w != stageW || h != stageH) {
                if (stage[0] != 0) { GL.glDeleteFramebuffers(1, stage, 0); GL.glDeleteTextures(1, stageTex, 0) }
                GL.glGenTextures(1, stageTex, 0)
                GL.glBindTexture(GL.GL_TEXTURE_2D, stageTex[0])
                GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_RGBA8, w, h)
                GL.glGenFramebuffers(1, stage, 0)
                GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, stage[0])
                GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, stageTex[0], 0)
                stageW = w
                stageH = h
            }
            engine.draw(f, w, h, stage[0])
            GL.glBindFramebuffer(GL.GL_READ_FRAMEBUFFER, stage[0])
            GL.glBindFramebuffer(GL.GL_DRAW_FRAMEBUFFER, 0)
            GL.glBlitFramebuffer(0, 0, w, h, 0, 0, wide, high, GL.GL_COLOR_BUFFER_BIT, GL.GL_LINEAR)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        }

        /** Lowers the preview size, never the export size, when frames come too slowly. */
        private fun pace() {
            val now = System.nanoTime()
            val gap = now - lastNs
            lastNs = now
            if (gap > 400_000_000L) { slow = 0; counted = 0; return }
            counted++
            if (gap > 27_000_000L) slow++
            if (counted < 60) return
            if (slow > 30 && short > 240) short = short * 3 / 4
            slow = 0
            counted = 0
        }

        fun quit() {
            hands.post {
                ready = false
                Choreographer.getInstance().removeFrameCallback(this)
                if (gl != EGL14.EGL_NO_CONTEXT) {
                    detach()
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    EGL14.eglDestroySurface(display, idle)
                    EGL14.eglDestroyContext(display, gl)
                    EGL14.eglReleaseThread()
                }
                thread.quitSafely()
            }
        }
    }
}
