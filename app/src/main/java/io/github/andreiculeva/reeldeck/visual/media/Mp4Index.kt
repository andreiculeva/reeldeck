package io.github.andreiculeva.reeldeck.visual.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Where each packet of the picture, or of the sound, sits in an MP4 file. Android's own reader fetches packets one by
 * one from another process, which took more than a third of the time when making videos smaller.
 *
 * Packets are in the order in which they are decoded. [times] are when they are shown, in
 * microseconds, and [keys] are the packets a decoder can begin with.
 */
class Mp4Index private constructor(private val offsets: LongArray, private val sizes: IntArray, val times: LongArray, val keys: IntArray, private val sound: Boolean) {
    val count get() = sizes.size
    val largest = sizes.max()

    /** Reads packet [i] into [to], the way decoders want it, and returns its size. */
    fun read(file: FileChannel, i: Int, to: ByteBuffer): Int {
        val n = sizes[i]
        to.clear()
        to.order(ByteOrder.BIG_ENDIAN)   // codecs hand out buffers in the order of the phone
        require(n <= to.capacity()) { "Packet $i is too large" }
        to.limit(n)
        var at = offsets[i]
        while (to.hasRemaining()) {
            val r = file.read(to, at)
            check(r > 0) { "The file ends within packet $i" }
            at += r
        }
        to.position(0)
        if (sound) return n
        // Files store the length of each piece in front of it; decoders look for a start code instead
        var p = 0
        while (p < n) {
            check(p + 4 <= n) { "Packet $i is damaged" }
            val length = to.getInt(p)
            check(length in 1..(n - p - 4)) { "Packet $i is damaged" }
            to.putInt(p, 1)
            p += 4 + length
        }
        to.position(0)
        return n
    }

    /** The last packet at or before [us] that a decoder can begin with. */
    fun keyAt(us: Long): Int {
        var lo = 0
        var hi = keys.size - 1
        while (lo < hi) { val m = (lo + hi + 1) / 2; if (times[keys[m]] <= us) lo = m else hi = m - 1 }
        return keys[lo]
    }

    private class Box(val type: String, val from: Int, val to: Int)

    companion object {
        /** Null for any file that is built in a way this does not know. */
        fun read(file: FileChannel, sound: Boolean = false): Mp4Index? = try { parse(file, sound) } catch (_: Exception) { null }

        private fun parse(file: FileChannel, sound: Boolean): Mp4Index? {
            val end = file.size()
            var at = 0L
            var moov: ByteBuffer? = null
            while (at + 8 <= end) {
                val head = bytes(file, at, minOf(16L, end - at).toInt())
                var size = head.getInt(0).toLong() and 0xFFFFFFFFL
                val type = type(head, 4)
                var skip = 8
                if (size == 1L) { size = head.getLong(8); skip = 16 } else if (size == 0L) size = end - at
                if (size < skip) return null
                if (type == "moof") return null
                if (type == "moov") {
                    if (size > 300_000_000L) return null
                    moov = bytes(file, at + skip, (size - skip).toInt())
                }
                at += size
            }
            val b = moov ?: return null
            for (trak in boxes(b, 0, b.limit())) if (trak.type == "trak") {
                val mdia = boxes(b, trak).first { it.type == "mdia" }
                val inside = boxes(b, mdia)
                val hdlr = inside.first { it.type == "hdlr" }
                if (type(b, hdlr.from + 8) == if (sound) "soun" else "vide") return track(b, inside, end, sound)
            }
            return null
        }

        private fun track(b: ByteBuffer, mdia: List<Box>, end: Long, sound: Boolean): Mp4Index? {
            val mdhd = mdia.first { it.type == "mdhd" }
            val scale = (b.getInt(mdhd.from + if (b.get(mdhd.from).toInt() == 1) 20 else 12).toLong() and 0xFFFFFFFFL)
            val stbl = boxes(b, boxes(b, mdia.first { it.type == "minf" }).first { it.type == "stbl" })
            fun box(t: String) = stbl.firstOrNull { it.type == t }

            // One kind of picture, with four bytes for the length of each piece
            val stsd = box("stsd")!!
            if (b.getInt(stsd.from + 4) != 1) return null
            val entry = boxes(b, stsd.from + 8, stsd.to).first()
            if (sound) { if (entry.type != "mp4a") return null }
            else {
                if (entry.type !in listOf("avc1", "avc3", "hvc1", "hev1")) return null
                val setup = boxes(b, entry.from + 78, entry.to).first { it.type == "avcC" || it.type == "hvcC" }
                if (b.get(setup.from + if (setup.type == "avcC") 4 else 21).toInt() and 3 != 3) return null
            }

            val stsz = box("stsz") ?: return null
            val same = b.getInt(stsz.from + 4)
            val n = b.getInt(stsz.from + 8)
            if (n <= 0 || n > 20_000_000 || same == 0 && n > (stsz.to - stsz.from - 12) / 4) return null
            val sizes = IntArray(n) { if (same != 0) same else b.getInt(stsz.from + 12 + it * 4) }

            // Packets lie in chunks: the position of each chunk, and how many packets are in it
            val wide = box("co64")
            val chunks = wide ?: box("stco") ?: return null
            val chunkCount = b.getInt(chunks.from + 4)
            fun chunk(i: Int) = if (wide != null) b.getLong(chunks.from + 8 + i * 8) else b.getInt(chunks.from + 8 + i * 4).toLong() and 0xFFFFFFFFL
            val stsc = box("stsc")!!
            val runs = b.getInt(stsc.from + 4)
            val offsets = LongArray(n)
            var i = 0
            for (r in 0 until runs) {
                val first = b.getInt(stsc.from + 8 + r * 12) - 1
                val each = b.getInt(stsc.from + 12 + r * 12)
                val next = if (r + 1 < runs) b.getInt(stsc.from + 8 + (r + 1) * 12) - 1 else chunkCount
                for (c in first until next) {
                    var o = chunk(c)
                    for (k in 0 until each) {
                        if (i == n) break
                        offsets[i] = o
                        if (sizes[i] <= 0 || o + sizes[i] > end) return null
                        o += sizes[i]
                        i++
                    }
                }
            }
            if (i != n) return null

            val times = LongArray(n)
            val stts = box("stts")!!
            i = 0
            var t = 0L
            for (r in 0 until b.getInt(stts.from + 4)) {
                val step = b.getInt(stts.from + 12 + r * 8).toLong() and 0xFFFFFFFFL
                repeat(b.getInt(stts.from + 8 + r * 8)) { if (i < n) times[i++] = t; t += step }
            }
            if (i != n) return null
            box("ctts")?.let { c ->
                i = 0
                for (r in 0 until b.getInt(c.from + 4)) {
                    val later = b.getInt(c.from + 12 + r * 8)
                    repeat(b.getInt(c.from + 8 + r * 8)) { if (i < n) times[i++] += later.toLong() }
                }
            }
            for (k in 0 until n) times[k] = Math.floorDiv(times[k] * 1_000_000L, scale)

            val stss = box("stss")
            val keys = if (stss == null) IntArray(n) { it } else IntArray(b.getInt(stss.from + 4)) { b.getInt(stss.from + 8 + it * 4) - 1 }
            if (keys.isEmpty() || keys[0] != 0) return null
            return Mp4Index(offsets, sizes, times, keys, sound)
        }

        private fun bytes(file: FileChannel, at: Long, n: Int): ByteBuffer {
            val b = ByteBuffer.allocate(n)
            var p = at
            while (b.hasRemaining()) { val r = file.read(b, p); check(r > 0); p += r }
            b.flip()
            return b
        }

        private fun type(b: ByteBuffer, at: Int) = String(CharArray(4) { (b.get(at + it).toInt() and 255).toChar() })

        private fun boxes(b: ByteBuffer, inside: Box) = boxes(b, inside.from, inside.to)

        private fun boxes(b: ByteBuffer, from: Int, to: Int): List<Box> {
            val out = ArrayList<Box>()
            var at = from
            while (at + 8 <= to) {
                val size = b.getInt(at)
                check(size >= 8 && at + size <= to) { "A box does not fit" }
                out.add(Box(type(b, at + 4), at + 8, at + size))
                at += size
            }
            return out
        }
    }
}
