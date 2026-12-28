package io.github.andreiculeva.reeldeck.visual

import io.github.andreiculeva.reeldeck.visual.media.Film
import io.github.andreiculeva.reeldeck.visual.media.Mp4Index
import io.github.andreiculeva.reeldeck.visual.media.TrackSetup
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FilmTest {
    private val start = byteArrayOf(0, 0, 0, 1)
    private val setup = TrackSetup("video/avc", 1280, 720, 0, 0, 0, listOf(start + byteArrayOf(103, 100, 0, 31, 1, 2, 3), start + byteArrayOf(104, 1, 2)))
    private val sound = TrackSetup("audio/mp4a-latm", 0, 0, 44100, 2, 128000, listOf(byteArrayOf(18, 16)))

    /** A made-up packet: one or two pieces, sometimes with the short kind of start code. */
    private fun picture(k: Int): ByteArray {
        val r = Random(k)
        fun piece() = ByteArray(1 + r.nextInt(3000)) { (1 + r.nextInt(255)).toByte() }
        return if (k % 3 == 0) start + piece() + byteArrayOf(0, 0, 1) + piece() else start + piece()
    }

    private fun packet(k: Int) = Random(-k - 1).let { r -> ByteArray(1 + r.nextInt(400)) { r.nextInt().toByte() } }

    private val parts = 12
    private val each = 30

    /** Writes the film, but breaks off during part [until]. Returns false if it did. */
    private fun write(file: File, notes: File, until: Int): Boolean {
        FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch ->
            Film(ch, notes).use { f ->
                if (f.parts == 0) { f.plan(longArrayOf(1, 2, 3)); f.setup(1, sound) }
                assertContentEquals(longArrayOf(1, 2, 3), f.plan)
                var s = f.count(1)
                fun hear(us: Long) { while (s < parts * each * 1000 / 700 && s * 23_220L <= us) { f.packet(1, ByteBuffer.wrap(packet(s)), s * 23_220L, true); s++ } }
                for (p in f.parts until parts) {
                    f.setup(0, setup)
                    for (i in p * each until (p + 1) * each) {
                        if (p == until && i % each == 17) return false
                        hear(i * 33_333L + 500_000)
                        f.packet(0, ByteBuffer.wrap(picture(i)), i * 33_333L, i % each == 0)
                    }
                    f.commit(p + 1)
                }
                hear(Long.MAX_VALUE)
                f.finish()
                return true
            }
        }
    }

    private fun check(file: File) = FileChannel.open(file.toPath()).use { ch ->
        val v = assertNotNull(Mp4Index.read(ch))
        assertEquals(parts * each, v.count)
        assertContentEquals(IntArray(parts) { it * each }, v.keys)
        val b = ByteBuffer.allocate(20_000)
        for (i in 0 until v.count) {
            assertTrue(kotlin.math.abs(v.times[i] - i * 33_333L) <= 12)
            val n = v.read(ch, i, b)
            // Every piece comes back with the long start code
            val want = String(picture(i), Charsets.ISO_8859_1).replace("\u0000\u0000\u0000\u0001", "|").replace("\u0000\u0000\u0001", "|")
            assertEquals(want, String(b.array(), 0, n, Charsets.ISO_8859_1).replace("\u0000\u0000\u0000\u0001", "|"))
        }
        val a = assertNotNull(Mp4Index.read(ch, true))
        for (i in 0 until a.count) { val n = a.read(ch, i, b); assertContentEquals(packet(i), b.array().copyOf(n)) }
        a.count
    }

    @Test fun `a film that breaks off again and again ends up the same`() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val whole = File(dir, "a.mp4")
        assertTrue(write(whole, File(dir, "a"), -1))
        val broken = File(dir, "b.mp4")
        val notes = File(dir, "b")
        for (until in listOf(0, 1, 1, 4, 5, 11)) {
            assertEquals(false, write(broken, notes, until))
            // Whatever was on its way when the app went down is only half there
            RandomAccessFile(broken, "rw").use { it.seek(it.length()); it.write(ByteArray(777) { 9 }) }
            RandomAccessFile(notes, "rw").use { it.seek(it.length()); it.write(byteArrayOf(2, 0, 0, 1)) }
        }
        assertTrue(write(broken, notes, -1))
        assertEquals(check(whole), check(broken))
        assertEquals(whole.length(), broken.length())
        dir.deleteRecursively()
    }

    @Test fun `what is there can be closed early`() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val file = File(dir, "a.mp4")
        write(file, File(dir, "a"), 3)
        FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch -> Film(ch, File(dir, "a")).use { assertEquals(3, it.parts); it.finish() } }
        FileChannel.open(file.toPath()).use { assertEquals(3 * each, assertNotNull(Mp4Index.read(it)).count) }
        dir.deleteRecursively()
    }

    @Test fun `notes without their film are not trusted`() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val file = File(dir, "a.mp4")
        write(file, File(dir, "a"), 3)
        RandomAccessFile(file, "rw").use { it.setLength(100) }
        FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch -> Film(ch, File(dir, "a")).use { assertEquals(0, it.parts) } }
        dir.deleteRecursively()
    }
}
