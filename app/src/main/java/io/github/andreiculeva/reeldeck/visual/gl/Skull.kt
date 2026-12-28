package io.github.andreiculeva.reeldeck.visual.gl

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import io.github.andreiculeva.reeldeck.visual.engine.Frame
import io.github.andreiculeva.reeldeck.visual.engine.Layer
import io.github.andreiculeva.reeldeck.visual.engine.SkullPose
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * The skull: a detailed mesh with a jaw that opens, drawn into a square picture of its own that
 * skull.frag then places. The file holds the vertex and index counts, the jaw's hinge, the
 * vertices as described in bone.vert, and the triangles.
 */
internal class Skull(assets: AssetManager, link: (String, String, String) -> Int) {
    private val program = link("bone", VisualEngine.HEAD + read(assets, "bone.vert"), VisualEngine.HEAD + read(assets, "bone.frag"))
    private val vao = IntArray(1)
    private val buffers = IntArray(2)
    private val bone = IntArray(1)
    private val indices: Int
    private val hinge = FloatArray(3)
    private var size = 0
    private val picture = IntArray(1)
    private val frames = IntArray(2)
    private val stores = IntArray(2)
    private val turn = FloatArray(9)

    init {
        val raw = assets.open("models/skull.bin").use { it.readBytes() }
        val b = ByteBuffer.allocateDirect(raw.size).order(ByteOrder.nativeOrder()).put(raw)
        b.position(0)
        val vertices = b.int
        indices = b.int
        for (i in 0..2) hinge[i] = b.float
        val start = b.position()
        GL.glGenVertexArrays(1, vao, 0)
        GL.glBindVertexArray(vao[0])
        GL.glGenBuffers(2, buffers, 0)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[0])
        GL.glBufferData(GL.GL_ARRAY_BUFFER, vertices * STRIDE, b, GL.GL_STATIC_DRAW)
        GL.glVertexAttribPointer(0, 4, GL.GL_SHORT, true, STRIDE, 0)
        GL.glVertexAttribPointer(1, 4, GL.GL_SHORT, true, STRIDE, 8)
        for (i in 0..2) GL.glVertexAttribPointer(2 + i, 4, GL.GL_BYTE, true, STRIDE, 16 + i * 4)
        for (i in 0..4) GL.glEnableVertexAttribArray(i)
        b.position(start + vertices * STRIDE)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, indices * 2, b, GL.GL_STATIC_DRAW)
        GL.glBindVertexArray(0)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, 0)

        GL.glGenTextures(1, bone, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bone[0])
        val tile = assets.open("models/bone.jpg").use { BitmapFactory.decodeStream(it) }
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, tile, 0)
        tile.recycle()
        GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
    }

    private fun resize(n: Int) {
        if (n == size) return
        forget()
        size = n
        GL.glGenTextures(1, picture, 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, picture[0])
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, LEVELS, GL.GL_RGBA8, n, n)
        VisualEngine.smoothClamped()
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
        GL.glGenFramebuffers(2, frames, 0)
        GL.glGenRenderbuffers(2, stores, 0)
        // Drawn with four samples per pixel, then resolved into the texture
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, frames[0])
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, stores[0])
        GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, 4, GL.GL_RGBA8, n, n)
        GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_RENDERBUFFER, stores[0])
        GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, stores[1])
        GL.glRenderbufferStorageMultisample(GL.GL_RENDERBUFFER, 4, GL.GL_DEPTH_COMPONENT24, n, n)
        GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, stores[1])
        check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE) { "Skull buffer $n incomplete" }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, frames[1])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, picture[0], 0)
        check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE) { "Skull picture $n incomplete" }
    }

    private fun at(name: String) = GL.glGetUniformLocation(program, name)

    /** A light from the viewer's space, turned into the skull's and handed over with its colour. */
    private fun light(i: Int, x: Float, y: Float, z: Float, colors: FloatArray, from: Int, power: Float, white: Float) {
        val n = 1f / sqrt(x * x + y * y + z * z)
        val t = turn
        GL.glUniform3f(at("uL$i"), (t[0] * x + t[1] * y + t[2] * z) * n, (t[3] * x + t[4] * y + t[5] * z) * n, (t[6] * x + t[7] * y + t[8] * z) * n)
        fun c(k: Int) = power * (colors[from + k] * (1f - white) + colors[9 + k] * white)
        GL.glUniform3f(at("uC$i"), c(0), c(1), c(2))
    }

    /** Draws the skull as it looks in [f] and returns the texture. */
    fun draw(f: Frame, l: Layer, seed: FloatArray, short: Int): Int {
        resize((short * 5 / 4).coerceIn(128, 1800))
        val pose = SkullPose.of(f, seed)
        pose.matrix(turn)
        GL.glUseProgram(program)
        GL.glBindVertexArray(vao[0])
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, frames[0])
        GL.glViewport(0, 0, size, size)
        GL.glClearColor(0f, 0f, 0f, 0f)
        GL.glClearDepthf(1f)
        GL.glDepthMask(true)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDepthFunc(GL.GL_LESS)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bone[0])
        GL.glUniform1i(at("uBone"), 0)
        GL.glUniformMatrix3fv(at("uTurn"), 1, false, turn, 0)
        GL.glUniform1f(at("uJaw"), pose.jaw)
        GL.glUniform1f(at("uScale"), 0.66f)
        GL.glUniform3fv(at("uHinge"), 1, hinge, 0)
        // The camera sits at (0, 0, 4.4) in the viewer's space
        GL.glUniform3f(at("uEye"), turn[2] * 4.4f, turn[5] * 4.4f, turn[8] * 4.4f)
        for (i in 0..2) pose.lights[i].let { light(i, it[0], it[1], it[2], l.colors, it[3].toInt(), it[4], it[5]) }
        GL.glUniform3f(at("uInside"), l.colors[3] * pose.inside, l.colors[4] * pose.inside, l.colors[5] * pose.inside)
        GL.glDrawElements(GL.GL_TRIANGLES, indices, GL.GL_UNSIGNED_SHORT, 0)
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glBindFramebuffer(GL.GL_READ_FRAMEBUFFER, frames[0])
        GL.glBindFramebuffer(GL.GL_DRAW_FRAMEBUFFER, frames[1])
        GL.glBlitFramebuffer(0, 0, size, size, 0, 0, size, size, GL.GL_COLOR_BUFFER_BIT, GL.GL_NEAREST)
        GL.glInvalidateFramebuffer(GL.GL_READ_FRAMEBUFFER, 2, intArrayOf(GL.GL_COLOR_ATTACHMENT0, GL.GL_DEPTH_ATTACHMENT), 0)
        GL.glBindVertexArray(0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, picture[0])
        GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
        return picture[0]
    }

    private fun forget() {
        if (size == 0) return
        GL.glDeleteTextures(1, picture, 0)
        GL.glDeleteFramebuffers(2, frames, 0)
        GL.glDeleteRenderbuffers(2, stores, 0)
        size = 0
    }

    fun free() {
        forget()
        GL.glDeleteTextures(1, bone, 0)
        GL.glDeleteBuffers(2, buffers, 0)
        GL.glDeleteVertexArrays(1, vao, 0)
        GL.glDeleteProgram(program)
    }

    private fun read(assets: AssetManager, name: String) = assets.open("visual/$name").bufferedReader().use { it.readText() }

    private companion object {
        const val STRIDE = 28
        const val LEVELS = 5
    }
}
