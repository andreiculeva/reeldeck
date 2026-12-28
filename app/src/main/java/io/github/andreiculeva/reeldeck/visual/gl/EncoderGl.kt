package io.github.andreiculeva.reeldeck.visual.gl

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES30
import android.view.Surface

/** An OpenGL ES 3.0 context that draws into the input surface of one video encoder after another. */
class EncoderGl {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: android.opengl.EGLContext
    private var window: android.opengl.EGLSurface = EGL14.EGL_NO_SURFACE
    private var surface: Surface? = null

    init {
        check(display != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL did not start" }
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0) { "No recordable EGL config" }
        config = configs[0]!!
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "No OpenGL ES 3 context" }
    }

    /** Draws into [s] from now on. Everything drawn with so far, such as textures, stays. */
    fun attach(s: Surface) {
        detach()
        surface = s
        window = EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0)
        check(window != EGL14.EGL_NO_SURFACE) { "No encoder window surface" }
        check(EGL14.eglMakeCurrent(display, window, window, context)) { "Could not make the context current" }
    }

    fun detach() {
        if (surface == null) return
        forget(0)
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
        window = EGL14.EGL_NO_SURFACE
        surface?.release()
        surface = null
        last = 0L
    }

    private val drawing = ArrayDeque<Long>()
    private var pace = 1f        // seconds per frame lately; assumes a slow phone until it has seen better
    private var last = 0L

    /** Time spent waiting so far, in nanoseconds: for the drawing to finish, and for the encoder to take a frame. */
    var waitedToDraw = 0L
        private set
    var waitedToEncode = 0L
        private set

    /**
     * Hands a drawn frame to the encoder. A fast graphics chip gets the next frames to work on while
     * it finishes this one. A slow one does not: the encoder waits a few seconds for a frame at most,
     * and gives up on the whole video if it was handed several that are far from done.
     */
    fun submit(nanos: Long) {
        val now = System.nanoTime()
        if (last != 0L) pace += ((now - last) / 1e9f - pace) * 0.25f
        last = now
        val fence = if (pace < 0.15f) GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0) else 0L
        if (fence == 0L) { GLES30.glFinish(); forget(0) }
        else {
            drawing.addLast(fence)
            while (drawing.size > AHEAD) GLES30.glClientWaitSync(drawing.first(), GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 5_000_000_000L).also { forget(drawing.size - 1) }
        }
        val drawn = System.nanoTime()
        waitedToDraw += drawn - now
        EGLExt.eglPresentationTimeANDROID(display, window, nanos)
        check(EGL14.eglSwapBuffers(display, window)) { "The encoder rejected a frame (EGL ${EGL14.eglGetError()})" }
        waitedToEncode += System.nanoTime() - drawn
    }

    /** For frames that are drawn but not kept. */
    fun rest() { GLES30.glFinish() }

    /** Drops the oldest fences until [keep] are left. */
    private fun forget(keep: Int) { while (drawing.size > keep) GLES30.glDeleteSync(drawing.removeFirst()) }

    fun release() {
        detach()
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142
        /** Frames the graphics chip may still be drawing when the next one starts. */
        const val AHEAD = 2
    }
}
