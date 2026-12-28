package io.github.andreiculeva.reeldeck.visual.gl

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import android.util.Log
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Fuse
import io.github.andreiculeva.reeldeck.visual.engine.Layer
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Text laid over the picture. The bitmap is white on transparent. */
class Overlay(val text: Bitmap?, val corner: Boolean, val timecode: Boolean, val bpm: Int)

/**
 * Draws frames with OpenGL ES 3.0. Everything here must be called on one thread with a
 * current context. The preview, the thumbnails and the exporter all use this class, so what
 * you see is what gets written to the file.
 */
class VisualEngine(private val assets: AssetManager) {
    private class Program(val id: Int) {
        private val at = HashMap<String, Int>()
        fun loc(name: String): Int = at.getOrPut(name) { GL.glGetUniformLocation(id, name) }
        fun set(name: String, v: Float) = GL.glUniform1f(loc(name), v)
        fun set(name: String, x: Float, y: Float) = GL.glUniform2f(loc(name), x, y)
    }

    private class Target(val w: Int, val h: Int) {
        val tex = IntArray(1)
        val fbo = IntArray(1)

        init {
            GL.glGenTextures(1, tex, 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, tex[0])
            // Ten bits per channel: smooth gradients without needing float render targets
            GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_RGB10_A2, w, h)
            smoothClamped()
            GL.glGenFramebuffers(1, fbo, 0)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo[0])
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, tex[0], 0)
            val status = GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER)
            check(status == GL.GL_FRAMEBUFFER_COMPLETE) { "Framebuffer $w x $h incomplete: $status" }
            clear()
        }

        fun clear() {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo[0])
            GL.glClearColor(0f, 0f, 0f, 1f)
            GL.glClear(GL.GL_COLOR_BUFFER_BIT)
        }

        fun free() {
            GL.glDeleteFramebuffers(1, fbo, 0)
            GL.glDeleteTextures(1, tex, 0)
        }
    }

    /** The set of buffers for one picture size. */
    private class Chain(val w: Int, val h: Int) {
        val scene = Target(w, h)
        /** The picture with the beat's moves, colour flips and lights on it. */
        val riff = Target(w, h)
        /** Only needed while one scene turns into another. */
        val next by lazy { Target(w, h) }
        val mixed by lazy { Target(w, h) }
        val spareA by lazy { Target(w, h).also { spares.add(it) } }
        val spareB by lazy { Target(w, h).also { spares.add(it) } }
        private val spares = ArrayList<Target>()
        var mixes = false
        val history = arrayOf(Target(w, h), Target(w, h))
        val tiny = Target(maxOf(1, w / 8), maxOf(1, h / 8))
        val facts = Target(2, 1)
        val q1 = Target(maxOf(1, w / 4), maxOf(1, h / 4))
        val q2 = Target(q1.w, q1.h)
        val s1 = Target(maxOf(1, w / 16), maxOf(1, h / 16))
        val s2 = Target(s1.w, s1.h)
        var last = 0
        fun free() { scene.free(); riff.free(); if (mixes) { next.free(); mixed.free() }; spares.forEach { it.free() }; history.forEach { it.free() }; tiny.free(); facts.free(); q1.free(); q2.free(); s1.free(); s2.free() }
    }

    private val programs = HashMap<String, Program>()
    private var common = ""
    private val vao = IntArray(1)
    private val textTex = IntArray(1)
    private var textAspect = 0f
    private var overlay = Overlay(null, corner = false, timecode = false, bpm = 0)
    private var chain: Chain? = null
    private var small: Chain? = null
    private val code = IntArray(20)
    private var skull: Skull? = null

    /** Call once per GL context. Safe to call again after the context was lost. */
    fun create() {
        programs.clear()
        refused.clear()
        chain = null
        small = null
        skull = null
        common = read("common.glsl")
        GL.glGenVertexArrays(1, vao, 0)
        GL.glBindVertexArray(vao[0])
        GL.glGenTextures(1, textTex, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, textTex[0])
        smoothClamped()
        val clear = ByteBuffer.allocateDirect(4)
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, 1, 1, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, clear)
        textAspect = 0f
        GL.glDisable(GL.GL_BLEND)
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glDisable(GL.GL_DITHER)
    }

    fun setOverlay(o: Overlay) {
        overlay = o
        textAspect = 0f
        val b = o.text ?: return
        GL.glBindTexture(GL.GL_TEXTURE_2D, textTex[0])
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, b, 0)
        textAspect = b.width / b.height.toFloat()
    }

    /** Forgets the previous frame, for example after a seek. */
    fun reset() { chain?.history?.forEach { it.clear() } }

    /** Compiles everything a video needs up front, so that nothing stutters on first appearance. */
    fun warm(scenes: Collection<Scene>) {
        scenes.forEach { sceneProgram(it) }
        program("transition")
        program("fuse")
        program("riff")
    }

    /** Draws [f] at [w] x [h] into framebuffer [out] (0 is the window). */
    fun draw(f: Frame, w: Int, h: Int, out: Int = 0) {
        var c = chain
        if (c == null || c.w != w || c.h != h) {
            c?.free()
            c = Chain(w, h)
            chain = c
        }
        render(f, c, out, true)
    }

    /** Draws a single still into a bitmap. */
    fun thumbnail(f: Frame, w: Int, h: Int): Bitmap {
        var c = small
        if (c == null || c.w != w || c.h != h) {
            c?.free()
            c = Chain(w, h)
            small = c
        }
        val out = IntArray(1)
        val tex = IntArray(1)
        GL.glGenTextures(1, tex, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, tex[0])
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_RGBA8, w, h)
        GL.glGenFramebuffers(1, out, 0)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, out[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, tex[0], 0)
        render(f, c, out[0], false)
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GL.glReadPixels(0, 0, w, h, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, buf)
        GL.glDeleteFramebuffers(1, out, 0)
        GL.glDeleteTextures(1, tex, 0)
        // GL rows run bottom to top
        val flipped = ByteBuffer.allocateDirect(w * h * 4)
        val row = ByteArray(w * 4)
        for (y in h - 1 downTo 0) { buf.position(y * w * 4); buf.get(row); flipped.put(row) }
        flipped.rewind()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(flipped) }
    }

    fun release() {
        chain?.free(); chain = null
        small?.free(); small = null
        skull?.free(); skull = null
        programs.values.forEach { GL.glDeleteProgram(it.id) }
        programs.clear()
        GL.glDeleteTextures(1, textTex, 0)
        GL.glDeleteVertexArrays(1, vao, 0)
    }

    private fun render(f: Frame, c: Chain, out: Int, withOverlay: Boolean) {
        GL.glBindVertexArray(vao[0])
        paint(f, f.from, c, c.scene)
        var picture = c.scene
        if (f.mix > 0f) {
            c.mixes = true
            paint(f, f.to, c, c.next)
            picture = c.mixed
            pass(program("transition"), picture.fbo[0], c.w, c.h) {
                bind(it, "uFrom", 0, c.scene.tex[0])
                bind(it, "uTo", 1, c.next.tex[0])
                it.set("uP", f.mix)
                GL.glUniform1i(it.loc("uKind"), f.morph.ordinal)
                it.set("uRand", f.morphSeed)
                it.set("uTime", f.time)
                GL.glUniform3fv(it.loc("uGlowCol"), 1, f.light, 0)
            }
        }
        if (f.moveNow[0] > 0f || f.moveNow[1] > 0f || f.moveWas[0] > 0f || f.moveWas[1] > 0f || f.lights > 0f || f.flip > 0f || f.ink > 0f) {
            val plain = picture
            picture = c.riff
            pass(program("riff"), picture.fbo[0], c.w, c.h) {
                bind(it, "uImg", 0, plain.tex[0])
                GL.glUniform2i(it.loc("uKind"), f.move[0], f.move[1])
                it.set("uNow", f.moveNow[0], f.moveNow[1])
                it.set("uWas", f.moveWas[0], f.moveWas[1])
                GL.glUniform4fv(it.loc("uRnd"), 1, f.moveSeed, 0)
                it.set("uBeat", f.beat)
                it.set("uTime", f.time)
                it.set("uTravel", f.travel)
                it.set("uKick", f.kick)
                it.set("uFlip", f.flip)
                it.set("uFlipRnd", f.flipSeed[0], f.flipSeed[1])
                it.set("uInk", f.ink)
                GL.glUniform1i(it.loc("uRig"), f.rig)
                it.set("uLights", f.lights)
                it.set("uRigRnd", f.rigSeed[0], f.rigSeed[1])
                GL.glUniform3fv(it.loc("uBg"), 1, f.colors, 0)
                GL.glUniform3fv(it.loc("uA"), 1, f.colors, 3)
                GL.glUniform3fv(it.loc("uB"), 1, f.colors, 6)
                GL.glUniform3fv(it.loc("uC"), 1, f.colors, 9)
            }
        }
        val shown = picture
        pass(program("shrink"), c.tiny.fbo[0], c.tiny.w, c.tiny.h) {
            bind(it, "uTex", 0, shown.tex[0])
            it.set("uStep", 1f / c.w, 1f / c.h)
        }
        pass(program("measure"), c.facts.fbo[0], 2, 1) { bind(it, "uTex", 0, c.tiny.tex[0]) }
        val prev = c.history[c.last]
        c.last = c.last xor 1
        val cur = c.history[c.last]
        pass(program("feedback"), cur.fbo[0], c.w, c.h) {
            bind(it, "uCur", 0, picture.tex[0])
            bind(it, "uPrev", 1, prev.tex[0])
            bind(it, "uFacts", 2, c.facts.tex[0])
            bind(it, "uSmall", 3, c.tiny.tex[0])
            it.set("uSmear", f.smear)
            it.set("uContrast", f.contrast)
            GL.glUniform3fv(it.loc("uBg"), 1, f.colors, 0)
            GL.glUniform3fv(it.loc("uA"), 1, f.colors, 3)
            GL.glUniform3fv(it.loc("uB"), 1, f.colors, 6)
            GL.glUniform3fv(it.loc("uC"), 1, f.colors, 9)
        }
        blur(cur, c.q1, 1f, 0f, 0.5f)
        blur(c.q1, c.q2, 0f, 1f, 0f)
        blur(c.q2, c.s1, 1f, 0f, 0f)
        blur(c.s1, c.s2, 0f, 1f, 0f)
        pass(program("final"), out, c.w, c.h) {
            bind(it, "uImg", 0, cur.tex[0])
            bind(it, "uBloomA", 1, c.q2.tex[0])
            bind(it, "uBloomB", 2, c.s2.tex[0])
            bind(it, "uText", 3, textTex[0])
            it.set("uGlitch", f.glitch)
            it.set("uGlow", f.glow)
            it.set("uContrast", f.contrast)
            it.set("uFlash", f.flash)
            it.set("uGrain", f.grain)
            it.set("uTime", f.time)
            it.set("uKick", f.kick)
            GL.glUniform3fv(it.loc("uC"), 1, f.light, 0)
            val text = withOverlay && textAspect > 0f
            it.set("uHasText", if (text) 1f else 0f)
            if (text) placeText(it, c.w, c.h)
            fillCode(if (withOverlay && overlay.timecode) f.time else -1f)
            GL.glUniform1iv(it.loc("uCode"), code.size, code, 0)
        }
    }

    private fun paint(f: Frame, l: Layer, c: Chain, out: Target) {
        if (l.fuse == Fuse.NONE) { paintScene(f, l, l.scene, l.seed, out); return }
        paintScene(f, l, l.scene, l.seed, c.spareA)
        paintScene(f, l, l.mate, l.mateSeed, c.spareB)
        pass(program("fuse"), out.fbo[0], out.w, out.h) {
            bind(it, "uFrom", 0, c.spareA.tex[0])
            bind(it, "uTo", 1, c.spareB.tex[0])
            GL.glUniform1i(it.loc("uKind"), l.fuse.ordinal)
            it.set("uRand", l.lensSeed[0])
            it.set("uBeat", f.beat)
            GL.glUniform3fv(it.loc("uGlowCol"), 1, l.colors, 9)
        }
    }

    /** False while the app is hidden: GL calls then do nothing at all. */
    fun hasContext() = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT

    /** Scenes this phone's graphics driver refused. They are drawn as [STAND_IN] instead. */
    val refused = HashSet<Scene>()

    private fun sceneProgram(scene: Scene): Program {
        if (scene !in refused) {
            try {
                return program(scene.id)
            } catch (e: IllegalStateException) {
                // With no context every shader fails, and that says nothing about this one
                if (!hasContext()) throw e
                Log.e("Reeldeck", "This phone cannot run ${scene.id}", e)
                refused.add(scene)
            }
        }
        return program(STAND_IN.id)
    }

    private fun paintScene(f: Frame, l: Layer, scene: Scene, seed: FloatArray, out: Target) {
        val p = sceneProgram(scene)
        // The skull is the one scene with a solid model behind it
        val drawn = if (scene == Scene.SKULL && scene !in refused) (skull ?: Skull(assets, ::link).also { skull = it }).draw(f, l, seed, minOf(out.w, out.h)) else 0
        GL.glBindVertexArray(vao[0])
        pass(p, out.fbo[0], out.w, out.h) {
            if (drawn != 0) bind(it, "uSkull", 0, drawn)
            it.set("uT", l.beats)
            it.set("uBeat", f.beat)
            it.set("uTravel", f.travel)
            it.set("uKick", f.kick)
            it.set("uBass", f.bass)
            it.set("uMid", f.mid)
            it.set("uHigh", f.high)
            it.set("uHat", f.hat)
            it.set("uEnergy", f.energy)
            it.set("uBuild", f.build)
            it.set("uDrop", f.drop)
            it.set("uZoom", f.zoom)
            it.set("uShake", f.shakeX, f.shakeY)
            GL.glUniform4fv(it.loc("uSeed"), 1, seed, 0)
            GL.glUniform1i(it.loc("uLens"), l.lens.ordinal)
            GL.glUniform1i(it.loc("uTone"), l.tone.ordinal)
            GL.glUniform2f(it.loc("uLensSeed"), l.lensSeed[0], l.lensSeed[1])
            GL.glUniform3fv(it.loc("uBg"), 1, l.colors, 0)
            GL.glUniform3fv(it.loc("uA"), 1, l.colors, 3)
            GL.glUniform3fv(it.loc("uB"), 1, l.colors, 6)
            GL.glUniform3fv(it.loc("uC"), 1, l.colors, 9)
        }
    }

    private fun placeText(p: Program, w: Int, h: Int) {
        val short = minOf(w, h).toFloat()
        if (overlay.corner) {
            var th = short * 0.050f
            var tw = th * textAspect
            if (tw > w * 0.5f) { tw = w * 0.5f; th = tw / textAspect }
            val m = short * 0.055f
            GL.glUniform4f(p.loc("uTextBox"), 1f - (m + tw / 2) / w, (m + th / 2) / h, tw / 2 / w, th / 2 / h)
            p.set("uTextAmt", 0.92f)
        } else {
            var tw = w * 0.84f
            var th = tw / textAspect
            if (th > h * 0.42f) { th = h * 0.42f; tw = th * textAspect }
            GL.glUniform4f(p.loc("uTextBox"), 0.5f, 0.5f, tw / 2 / w, th / 2 / h)
            p.set("uTextAmt", 0.17f)
        }
    }

    /** Glyph numbers for "MM:SS:FF 126 BPM"; see glyphRow in final.frag. */
    private fun fillCode(t: Float) {
        code.fill(-1)
        if (t < 0f) return
        val s = t.toInt()
        val ff = ((t - s) * 25).toInt().coerceIn(0, 24)
        var i = 0
        fun two(v: Int) { code[i++] = v / 10 % 10; code[i++] = v % 10 }
        two(s / 60); code[i++] = 10; two(s % 60); code[i++] = 10; two(ff)
        if (overlay.bpm > 0) {
            code[i++] = -2
            for (c in overlay.bpm.toString()) code[i++] = c - '0'
            code[i++] = -2; code[i++] = 12; code[i++] = 13; code[i] = 14
        }
    }

    private fun blur(from: Target, to: Target, dx: Float, dy: Float, threshold: Float) {
        pass(program("blur"), to.fbo[0], to.w, to.h) {
            bind(it, "uTex", 0, from.tex[0])
            it.set("uStep", dx / to.w, dy / to.h)
            it.set("uThreshold", threshold)
        }
    }

    private inline fun pass(p: Program, fbo: Int, w: Int, h: Int, setup: (Program) -> Unit) {
        GL.glUseProgram(p.id)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo)
        // Every pass covers the whole picture, so the chip need not fetch what was there before
        GL.glInvalidateFramebuffer(GL.GL_FRAMEBUFFER, 1, if (fbo == 0) WINDOW else TEXTURE, 0)
        GL.glViewport(0, 0, w, h)
        p.set("uRes", w.toFloat(), h.toFloat())
        setup(p)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
    }

    private fun bind(p: Program, name: String, unit: Int, tex: Int) {
        GL.glActiveTexture(GL.GL_TEXTURE0 + unit)
        GL.glBindTexture(GL.GL_TEXTURE_2D, tex)
        GL.glUniform1i(p.loc(name), unit)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    private fun program(name: String): Program = programs.getOrPut(name) {
        val isScene = Scene.byId(name) != null
        Program(link(name, VERTEX, "$HEAD${if (isScene) common else ""}${read("$name.frag")}"))
    }

    private fun link(name: String, vertex: String, fragment: String): Int {
        val vs = compile(name, GL.GL_VERTEX_SHADER, vertex)
        val fs = compile(name, GL.GL_FRAGMENT_SHADER, fragment)
        val id = GL.glCreateProgram()
        GL.glAttachShader(id, vs)
        GL.glAttachShader(id, fs)
        GL.glLinkProgram(id)
        val ok = IntArray(1)
        GL.glGetProgramiv(id, GL.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Could not link $name: ${GL.glGetProgramInfoLog(id)}" }
        GL.glDeleteShader(vs)
        GL.glDeleteShader(fs)
        return id
    }

    private fun compile(name: String, type: Int, src: String): Int {
        val s = GL.glCreateShader(type)
        GL.glShaderSource(s, src)
        GL.glCompileShader(s)
        val ok = IntArray(1)
        GL.glGetShaderiv(s, GL.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "Could not compile $name: ${GL.glGetShaderInfoLog(s)}" }
        return s
    }

    private fun read(file: String) = assets.open("visual/$file").bufferedReader().use { it.readText() }

    companion object {
        /** One of the simplest shaders in the app. */
        private val STAND_IN = Scene.DOTS
        private val WINDOW = intArrayOf(GL.GL_COLOR)
        private val TEXTURE = intArrayOf(GL.GL_COLOR_ATTACHMENT0)
        const val HEAD = "#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n"
        private const val VERTEX = "#version 300 es\nvoid main() {\n" +
            "  vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);\n" +
            "  gl_Position = vec4(p, 0.0, 1.0);\n}\n"

        internal fun smoothClamped() {
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        }
    }
}
