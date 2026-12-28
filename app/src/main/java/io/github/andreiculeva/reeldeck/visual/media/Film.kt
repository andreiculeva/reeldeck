package io.github.andreiculeva.reeldeck.visual.media

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** What a player has to know about a track before the first packet. [setup] is what Android calls csd. */
class TrackSetup(val mime: String, val width: Int, val height: Int, val rate: Int, val channels: Int, val bitrate: Int, val setup: List<ByteArray>, val full: Boolean = false) {
    fun same(o: TrackSetup) = mime == o.mime && width == o.width && height == o.height && rate == o.rate && channels == o.channels &&
        setup.size == o.setup.size && setup.indices.all { setup[it].contentEquals(o.setup[it]) }
}

/**
 * An MP4 file that can be left at any time and continued later, even if the app was killed. Android's
 * own muxer keeps everything it knows in memory, so its files are lost when the app goes down.
 *
 * The packets go straight into [file]. What they are goes into [notes], a small file next to the
 * app's settings. Only what came before the last [commit] counts when it is opened again.
 * Track 0 is the picture, 1 the sound.
 */
class Film(private val file: FileChannel, notes: File) : Closeable {
    private class Track {
        var setup: TrackSetup? = null
        var count = 0
        var sizes = IntArray(4096)
        var times = LongArray(4096)
        var keys = IntArray(256)
        var keyCount = 0
        // Neighbours in the file, which players find through one entry
        var chunkAt = LongArray(256)
        var chunkFirst = IntArray(256)
        var chunks = 0

        fun add(size: Int, us: Long, key: Boolean, at: Long, fresh: Boolean) {
            if (count == sizes.size) { sizes = sizes.copyOf(count * 2); times = times.copyOf(count * 2) }
            if (key) { if (keyCount == keys.size) keys = keys.copyOf(keyCount * 2); keys[keyCount++] = count }
            if (fresh) {
                if (chunks == chunkAt.size) { chunkAt = chunkAt.copyOf(chunks * 2); chunkFirst = chunkFirst.copyOf(chunks * 2) }
                chunkAt[chunks] = at
                chunkFirst[chunks++] = count
            }
            sizes[count] = size
            times[count++] = us
        }

        /** Packets in chunk [c]. */
        fun inside(c: Int) = (if (c + 1 < chunks) chunkFirst[c + 1] else count) - chunkFirst[c]
    }

    private val tracks = arrayOf(Track(), Track())
    private val log = RandomAccessFile(notes, "rw")
    private var pending = ByteBuffer.allocate(1 shl 16)
    private var at = 0L
    private var lastTrack = -1

    /** How many parts are safely in the file, and whatever the last [commit] left with them. */
    var parts = 0
        private set
    /** Free for whoever writes the film: how it was cut, for example. */
    var plan: LongArray = LongArray(0)
        private set

    /** Turned by this many degrees when it is played. */
    var rotation = 0

    init {
        if (!reopen()) reset()
    }

    /** Starts from nothing. */
    fun reset() {
        for (i in tracks.indices) tracks[i] = Track()
        parts = 0
        plan = LongArray(0)
        lastTrack = -1
        pending.clear()
        log.setLength(0)
        log.seek(0)
        log.writeInt(MAGIC)
        file.truncate(0)
        val b = ByteBuffer.allocate(HEAD)
        b.putInt(28).put("ftyp".toByteArray()).put("isom".toByteArray()).putInt(0x200).put("isomiso2mp41".toByteArray())
        b.putInt(1).put("mdat".toByteArray()).putLong(16)
        b.flip()
        at = 0
        put(b)
    }

    val bytes get() = at
    fun known(track: Int) = tracks[track].setup != null
    fun setup(track: Int) = tracks[track].setup
    fun count(track: Int) = tracks[track].count
    /** Bytes of one track so far. */
    fun weight(track: Int) = tracks[track].let { t -> var n = 0L; for (i in 0 until t.count) n += t.sizes[i]; n }
    /** When the last packet of a track is shown, or -1. */
    fun last(track: Int) = tracks[track].let { if (it.count == 0) -1L else it.times[it.count - 1] }

    fun plan(p: LongArray) { note(3 + 1 + 4 + p.size * 8) { put(PLAN); putInt(p.size); p.forEach { putLong(it) } }; plan = p }

    fun setup(track: Int, s: TrackSetup) {
        tracks[track].setup?.let { check(it.same(s)) { "This does not fit what is already there" }; return }
        tracks[track].setup = s
        val mime = s.mime.toByteArray()
        note(64 + mime.size + s.setup.sumOf { it.size + 4 }) {
            put(SETUP); put(track.toByte()); putInt(mime.size); put(mime)
            putInt(s.width); putInt(s.height); putInt(s.rate); putInt(s.channels); putInt(s.bitrate); put(if (s.full) 1 else 0)
            putInt(s.setup.size); s.setup.forEach { putInt(it.size); put(it) }
        }
    }

    private var lengths = ByteBuffer.allocate(0)

    /** Adds what lies between the position and the limit of [data]. */
    fun packet(track: Int, data: ByteBuffer, us: Long, key: Boolean) {
        val b = if (track == 0) pieces(data) else data
        val size = b.remaining()
        if (size == 0) return
        val where = at
        put(b)
        added(track, size, us, key, where)
        note(14) { put((track or (if (key) 2 else 0)).toByte()); putInt(size); putLong(us) }
    }

    private fun added(track: Int, size: Int, us: Long, key: Boolean, where: Long) {
        val t = tracks[track]
        t.add(size, us, key, where, lastTrack != track || t.count - t.chunkFirst[t.chunks - 1] >= 60)
        lastTrack = track
    }

    /** From now on everything up to here is kept, whatever happens. */
    fun commit(parts: Int) {
        this.parts = parts
        file.force(false)
        note(5) { put(COMMIT); putInt(parts) }
        flush()
        log.fd.sync()
    }

    private fun note(room: Int, write: ByteBuffer.() -> Unit) {
        if (pending.remaining() < room) flush()
        if (pending.capacity() < room) pending = ByteBuffer.allocate(room * 2)
        pending.write()
    }

    private fun flush() { log.write(pending.array(), 0, pending.position()); pending.clear() }

    private fun put(b: ByteBuffer) { while (b.hasRemaining()) at += file.write(b, at) }

    /** Encoders put a start code in front of each piece of a picture; files store its length instead. */
    private fun pieces(data: ByteBuffer): ByteBuffer {
        val n = data.remaining()
        val from = data.position()
        if (lengths.capacity() < n + 4096) lengths = ByteBuffer.allocate(n * 3 / 2 + 4096)
        val out = lengths
        out.clear()
        val a: ByteArray
        val base: Int
        if (data.hasArray()) { a = data.array(); base = data.arrayOffset() + from } else { a = ByteArray(n); data.duplicate().get(a); base = 0 }
        val end = base + n
        var start = -1
        var i = base
        fun close(to: Int) {
            var e = to
            while (e > start && a[e - 1].toInt() == 0) e--
            if (e > start) { if (out.remaining() < e - start + 4) error("Too many pieces"); out.putInt(e - start); out.put(a, start, e - start) }
        }
        while (i + 2 < end) {
            val c = a[i + 2].toInt()
            if (c > 1 || c < 0) i += 3
            else if (c == 1) { if (a[i].toInt() == 0 && a[i + 1].toInt() == 0) { if (start >= 0) close(i); start = i + 3 }; i += 3 }
            else i++
        }
        check(start >= 0) { "This packet has no start code" }
        close(end)
        out.flip()
        return out
    }

    // ---- opening it again --------------------------------------------------------------------

    private fun reopen(): Boolean {
        val n = log.length()
        if (n < 4 || n > 200_000_000L) return false
        val b = ByteBuffer.allocate(n.toInt())
        log.seek(0)
        log.readFully(b.array())
        if (b.getInt() != MAGIC) return false
        try {
            // First find the last commit, then take in what comes before it
            var end = 0
            while (b.hasRemaining()) { val c = step(b, null) ?: break; if (c) end = b.position() }
            if (end == 0) return false
            b.position(4).limit(end)
            at = HEAD.toLong()
            while (b.hasRemaining()) step(b, this)
            if (file.size() < at) return false
            file.truncate(at)
            log.setLength(end.toLong())
            log.seek(end.toLong())
            return parts > 0
        } catch (_: RuntimeException) {
            return false
        }
    }

    /** Reads one note. Returns true for a commit and null if the note is not all there. */
    private fun step(b: ByteBuffer, to: Film?): Boolean? {
        val kind = b.get()
        fun enough(n: Int) = n >= 0 && b.remaining() >= n
        when (kind) {
            in 0..3 -> {
                if (!enough(12)) return null
                val size = b.getInt()
                val us = b.getLong()
                if (to != null) { to.added(kind.toInt() and 1, size, us, kind.toInt() and 2 != 0, to.at); to.at += size }
            }
            COMMIT -> { if (!enough(4)) return null; val p = b.getInt(); if (to != null) to.parts = p; return true }
            PLAN -> {
                if (!enough(4)) return null
                val n = b.getInt()
                if (!enough(n * 8)) return null
                val p = LongArray(n) { b.getLong() }
                if (to != null) to.plan = p
            }
            SETUP -> {
                fun bytes(): ByteArray? { if (!enough(4)) return null; val n = b.getInt(); return if (enough(n)) ByteArray(n).also { b.get(it) } else null }
                if (!enough(1)) return null
                val track = b.get().toInt()
                val mime = String(bytes() ?: return null)
                if (!enough(25)) return null
                val x = IntArray(5) { b.getInt() }
                val full = b.get().toInt() == 1
                val all = (0 until b.getInt()).map { bytes() ?: return null }
                if (to != null) to.tracks[track].setup = TrackSetup(mime, x[0], x[1], x[2], x[3], x[4], all, full)
            }
            else -> return null
        }
        return false
    }

    // ---- the end -----------------------------------------------------------------------------

    /** Writes the table of contents. After this the file is a finished video. */
    fun finish() {
        val used = tracks.filter { it.count > 0 && it.setup != null }
        check(tracks[0].count > 0) { "There is no picture" }
        file.truncate(at)
        val end = at
        val made = Moov(tracks, used, rotation).build()
        put(made)
        val b = ByteBuffer.allocate(8)
        b.putLong(end - 28)
        b.flip()
        file.write(b, 36)
        file.force(true)
    }

    override fun close() { runCatching { log.close() } }

    private class Moov(private val tracks: Array<Track>, private val used: List<Track>, private val rotation: Int) {
        private var b = ByteBuffer.allocate(4096 + used.sumOf { it.count * 20 + it.chunks * 20 + it.keyCount * 4 + 4096 })
        private val made = System.currentTimeMillis() / 1000 + 2_082_844_800L

        private inline fun box(type: String, inside: () -> Unit) {
            val from = b.position()
            b.putInt(0).put(type.toByteArray(Charsets.ISO_8859_1))
            inside()
            b.putInt(from, b.position() - from)
        }

        private fun matrix(turn: Int) {
            val one = 0x10000
            val m = when (turn) { 90 -> intArrayOf(0, one, -one, 0); 180 -> intArrayOf(-one, 0, 0, -one); 270 -> intArrayOf(0, -one, one, 0); else -> intArrayOf(one, 0, 0, one) }
            b.putInt(m[0]).putInt(m[1]).putInt(0).putInt(m[2]).putInt(m[3]).putInt(0).putInt(0).putInt(0).putInt(0x40000000)
        }

        private fun scale(t: Track) = if (t === tracks[0]) 90_000 else t.setup!!.rate

        /** Decoding times, how much later each packet is shown, and the length of the last one. */
        private inner class Times(val t: Track) {
            val rate = scale(t).toLong()
            val at = LongArray(t.count)
            val later: IntArray?
            /** Where the first picture sits on the track's own clock. */
            val lead: Long
            val length: Long
            /** How long the last packet is shown. */
            val last: Long
            val start: Long

            init {
                for (i in 0 until t.count) at[i] = Math.floorDiv(t.times[i] * rate + 500_000L, 1_000_000L)
                val first = at.min()
                start = first
                if (t !== tracks[0]) for (i in 1 until t.count) {
                    // Packets of sound all have the same length, but their times were rounded on the way here
                    val even = at[i - 1] + 1024
                    if (Math.abs(at[i] - even) <= rate / 500 + 2) at[i] = even
                }
                for (i in at.indices) at[i] -= first
                val inOrder = (1 until at.size).all { at[it] > at[it - 1] }
                if (inOrder) { later = null; lead = 0 } else {
                    val sorted = at.copyOf().also { it.sort() }
                    val wait = at.indices.maxOf { sorted[it] - at[it] }
                    later = IntArray(at.size) { (at[it] + wait - sorted[it]).toInt() }
                    lead = wait
                    sorted.copyInto(at)
                }
                val typical = if (t !== tracks[0]) 1024L else if (at.size > 1) maxOf(1L, (at.last() - at[0]) / (at.size - 1)) else rate / 30
                length = at.last() - at[0] + typical
                last = typical
            }
        }

        fun build(): ByteBuffer {
            val all = used.map { Times(it) }
            val zero = all.minOf { it.start * 1_000_000L / it.rate }
            val whole = all.maxOf { ((it.start * 1_000_000L / it.rate - zero) + it.length * 1_000_000L / it.rate) / 1000 }
            box("moov") {
                box("mvhd") {
                    b.putInt(0x01000000).putLong(made).putLong(made).putInt(1000).putLong(whole)
                    b.putInt(0x10000).putShort(0x100).putShort(0).putLong(0)
                    matrix(0)
                    repeat(6) { b.putInt(0) }
                    b.putInt(used.size + 1)
                }
                for ((k, x) in all.withIndex()) track(k + 1, x, (x.start * 1_000_000L / x.rate - zero) / 1000)
            }
            b.flip()
            return b
        }

        private fun track(id: Int, x: Times, wait: Long) = box("trak") {
            val t = x.t
            val s = t.setup!!
            val video = t === tracks[0]
            val ms = x.length * 1000 / x.rate
            box("tkhd") {
                b.putInt(0x01000007).putLong(made).putLong(made).putInt(id).putInt(0).putLong(ms + wait).putLong(0)
                b.putShort(0).putShort(0).putShort(if (video) 0 else 0x100).putShort(0)
                matrix(if (video) rotation else 0)
                b.putInt(if (video) s.width shl 16 else 0).putInt(if (video) s.height shl 16 else 0)
            }
            if (wait > 0 || x.lead > 0) box("edts") {
                box("elst") {
                    b.putInt(0x01000000).putInt(if (wait > 0) 2 else 1)
                    if (wait > 0) b.putLong(wait).putLong(-1).putInt(0x10000)
                    b.putLong(ms).putLong(x.lead).putInt(0x10000)
                }
            }
            box("mdia") {
                box("mdhd") { b.putInt(0x01000000).putLong(made).putLong(made).putInt(x.rate.toInt()).putLong(x.length).putShort(0x55C4).putShort(0) }
                box("hdlr") { b.putInt(0).putInt(0).put((if (video) "vide" else "soun").toByteArray()).putInt(0).putInt(0).putInt(0).put((if (video) "Picture\u0000" else "Sound\u0000").toByteArray()) }
                box("minf") {
                    if (video) box("vmhd") { b.putInt(1).putLong(0) } else box("smhd") { b.putLong(0) }
                    box("dinf") { box("dref") { b.putInt(0).putInt(1); box("url ") { b.putInt(1) } } }
                    box("stbl") {
                        box("stsd") { b.putInt(0).putInt(1); if (video) picture(s) else sound(s) }
                        box("stts") {
                            val from = b.position()
                            b.putInt(0).putInt(0)
                            var n = 0
                            var run = 0
                            var step = -1L
                            for (i in 0 until t.count) {
                                val d = if (i + 1 < t.count) x.at[i + 1] - x.at[i] else x.last
                                if (d == step) run++ else { if (run > 0) { b.putInt(run).putInt(step.toInt()); n++ }; step = d; run = 1 }
                            }
                            b.putInt(run).putInt(step.toInt())
                            b.putInt(from + 4, n + 1)
                        }
                        x.later?.let { later ->
                            box("ctts") { b.putInt(0).putInt(later.size); later.forEach { b.putInt(1).putInt(it) } }
                        }
                        if (video) box("stss") { b.putInt(0).putInt(t.keyCount); for (i in 0 until t.keyCount) b.putInt(t.keys[i] + 1) }
                        box("stsc") {
                            val from = b.position()
                            b.putInt(0).putInt(0)
                            var n = 0
                            var before = -1
                            for (c in 0 until t.chunks) { val k = t.inside(c); if (k != before) { b.putInt(c + 1).putInt(k).putInt(1); n++; before = k } }
                            b.putInt(from + 4, n)
                        }
                        box("stsz") { b.putInt(0).putInt(0).putInt(t.count); for (i in 0 until t.count) b.putInt(t.sizes[i]) }
                        if (t.chunkAt[t.chunks - 1] > 0xFFFFFFFFL) box("co64") { b.putInt(0).putInt(t.chunks); for (c in 0 until t.chunks) b.putLong(t.chunkAt[c]) }
                        else box("stco") { b.putInt(0).putInt(t.chunks); for (c in 0 until t.chunks) b.putInt(t.chunkAt[c].toInt()) }
                    }
                }
            }
        }

        private fun picture(s: TrackSetup) {
            val hevc = s.mime == "video/hevc"
            box(if (hevc) "hvc1" else "avc1") {
                b.putInt(0).putShort(0).putShort(1).putInt(0).putInt(0).putInt(0).putInt(0)
                b.putShort(s.width.toShort()).putShort(s.height.toShort()).putInt(0x480000).putInt(0x480000).putInt(0).putShort(1)
                b.put(ByteArray(32)).putShort(24).putShort(-1)
                val nals = s.setup.flatMap { split(it) }
                if (hevc) box("hvcC") { hevc(nals) } else box("avcC") { avc(nals) }
                box("colr") { b.put("nclx".toByteArray()).putShort(1).putShort(1).putShort(1).put(if (s.full) 0x80.toByte() else 0) }
            }
        }

        private fun avc(nals: List<ByteArray>) {
            val sps = nals.filter { it[0].toInt() and 31 == 7 }
            val pps = nals.filter { it[0].toInt() and 31 == 8 }
            check(sps.isNotEmpty() && pps.isNotEmpty()) { "The encoder did not describe its picture" }
            b.put(1).put(sps[0], 1, 3).put(-1).put((0xE0 or sps.size).toByte())
            sps.forEach { b.putShort(it.size.toShort()).put(it) }
            b.put(pps.size.toByte())
            pps.forEach { b.putShort(it.size.toShort()).put(it) }
            if ((sps[0][1].toInt() and 255) in listOf(100, 110, 122, 144)) b.put(0xFD.toByte()).put(0xF8.toByte()).put(0xF8.toByte()).put(0)
        }

        private fun hevc(nals: List<ByteArray>) {
            fun kind(n: ByteArray) = n[0].toInt() shr 1 and 63
            val groups = listOf(32, 33, 34).map { k -> k to nals.filter { kind(it) == k } }
            check(groups.all { it.second.isNotEmpty() }) { "The encoder did not describe its picture" }
            // The description starts after two bytes of header; a 3 after two zeros only keeps start codes apart
            val sps = clean(groups[1].second[0])
            val first = sps[2].toInt()
            b.put(1).put(sps, 3, 12)
            b.putShort(0xF000.toShort()).put(0xFC.toByte()).put(0xFD.toByte()).put(0xF8.toByte()).put(0xF8.toByte()).putShort(0)
            val layers = (first shr 1 and 7) + 1
            b.put((layers shl 3 or (first and 1 shl 2) or 3).toByte()).put(3)
            for ((k, list) in groups) { b.put((0x80 or k).toByte()).putShort(list.size.toShort()); list.forEach { b.putShort(it.size.toShort()).put(it) } }
        }

        private fun sound(s: TrackSetup) = box("mp4a") {
            b.putInt(0).putShort(0).putShort(1).putLong(0).putShort(s.channels.toShort()).putShort(16).putInt(0).putInt(if (s.rate < 65536) s.rate shl 16 else 0)
            box("esds") {
                val c = s.setup[0]
                b.putInt(0)
                b.put(3).put((23 + c.size).toByte()).putShort(0).put(0)
                b.put(4).put((15 + c.size).toByte()).put(0x40).put(0x15).put(0).putShort(0x1800).putInt(s.bitrate).putInt(s.bitrate)
                b.put(5).put(c.size.toByte()).put(c)
                b.put(6).put(1).put(2)
            }
        }

        private fun split(a: ByteArray): List<ByteArray> {
            val starts = ArrayList<Int>()
            for (i in 0 until a.size - 2) if (a[i].toInt() == 0 && a[i + 1].toInt() == 0 && a[i + 2].toInt() == 1) starts.add(i + 3)
            return starts.mapIndexed { k, from ->
                var to = if (k + 1 < starts.size) starts[k + 1] - 3 else a.size
                while (to > from && a[to - 1].toInt() == 0) to--
                a.copyOfRange(from, to)
            }.filter { it.isNotEmpty() }
        }

        private fun clean(a: ByteArray): ByteArray {
            val out = ArrayList<Byte>(a.size)
            var zeros = 0
            for (x in a) { if (zeros >= 2 && x.toInt() == 3) { zeros = 0; continue }; out.add(x); zeros = if (x.toInt() == 0) zeros + 1 else 0 }
            return out.toByteArray()
        }
    }

    private companion object {
        const val MAGIC = 0x44464C31
        const val HEAD = 44
        const val COMMIT: Byte = 10
        const val SETUP: Byte = 11
        const val PLAN: Byte = 12
    }
}
