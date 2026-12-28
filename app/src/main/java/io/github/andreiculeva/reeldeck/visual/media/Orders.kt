package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.net.Uri
import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Hits
import io.github.andreiculeva.reeldeck.visual.engine.Section
import io.github.andreiculeva.reeldeck.visual.engine.SectionType
import io.github.andreiculeva.reeldeck.visual.lookFrom
import io.github.andreiculeva.reeldeck.visual.toJson
import io.github.andreiculeva.reeldeck.visual.ui.Kit
import io.github.andreiculeva.reeldeck.visual.ui.TextArt
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

/** Writes down what a video is to be made of, and turns that into work again, today or after a restart. */
internal object Orders {
    /** Analyses that need not be read back from disk because they were just made. */
    private val fresh = HashMap<String, Analysis>()

    fun compress(v: VideoFile, codec: Codec, bitrate: Int, width: Int, height: Int) = Shelf.Item(UUID.randomUUID().toString(), true, v.name.ifBlank { "Video" }, JSONObject()
        .put("uri", v.uri.toString()).put("bytes", v.bytes).put("seconds", v.seconds.toDouble()).put("width", v.width).put("height", v.height).put("fps", v.fps).put("soundRate", v.soundRate)
        .put("codec", codec.name).put("bitrate", bitrate).put("toWidth", width).put("toHeight", height))

    fun export(s: ExportSpec) = Shelf.Item(UUID.randomUUID().toString(), false, s.title, JSONObject()
        .put("pcm", s.pcm.file.path).put("rate", s.pcm.rate).put("frames", s.pcm.frames).put("look", s.look.toJson())
        .put("start", s.start.toDouble()).put("length", s.length.toDouble()).put("width", s.width).put("height", s.height).put("fps", s.fps)
        .put("codec", s.codec.name).put("bitrate", s.bitrate).put("soundRate", s.soundRate)).also { synchronized(fresh) { fresh[it.id] = s.analysis } }

    /** How long the finished video will be, in seconds. */
    fun seconds(i: Shelf.Item) = (if (i.compress) i.spec.getDouble("seconds") else i.spec.getDouble("length")).toFloat()
    /** The size of the original, or 0. */
    fun before(i: Shelf.Item) = if (i.compress) i.spec.getLong("bytes") else 0L
    fun size(i: Shelf.Item) = if (i.compress) i.spec.getInt("toWidth") to i.spec.getInt("toHeight") else i.spec.getInt("width") to i.spec.getInt("height")
    /** The video this is made from, if there is one. */
    fun source(i: Shelf.Item): Uri? = if (i.compress) Uri.parse(i.spec.getString("uri")) else null

    /** On a background thread. */
    fun job(c: Context, i: Shelf.Item, suffix: String): Job {
        val j = i.spec
        if (i.compress) return Compressor(c, i, VideoFile(
            Uri.parse(j.getString("uri")), i.title, j.getLong("bytes"), j.getDouble("seconds").toFloat(), j.getInt("width"), j.getInt("height"), j.getInt("fps"), j.getInt("soundRate"),
        ), Codec.valueOf(j.getString("codec")), j.getInt("bitrate"), j.getInt("toWidth"), j.getInt("toHeight"), suffix)
        Kit.init(c)
        val pcm = File(j.getString("pcm"))
        if (!pcm.exists()) throw SourceGone()
        val file = Shelf.heard(i)
        val made = synchronized(fresh) { fresh.remove(i.id) }
        val analysis = if (made != null) made.also { if (!file.exists()) write(it, file) } else read(file)
        val look = lookFrom(j.getJSONObject("look"))
        return VideoExporter(c, i, ExportSpec(
            Pcm(pcm, j.getInt("rate"), j.getLong("frames")), analysis, look, TextArt.overlay(look, analysis.bpm), j.getDouble("start").toFloat(), j.getDouble("length").toFloat(),
            j.getInt("width"), j.getInt("height"), j.getInt("fps"), i.title, Codec.valueOf(j.getString("codec")), j.getInt("bitrate"), j.getInt("soundRate"),
        ))
    }

    fun write(a: Analysis, to: File) {
        val tmp = File(to.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered(1 shl 18)).use { o ->
            fun floats(x: FloatArray) { o.writeInt(x.size); for (v in x) o.writeFloat(v) }
            o.writeInt(1)
            o.writeFloat(a.duration); o.writeFloat(a.rate); o.writeFloat(a.bpm)
            o.writeInt(a.sections.size)
            for (s in a.sections) { o.writeInt(s.type.ordinal); o.writeInt(s.fromBeat); o.writeInt(s.toBeat); o.writeFloat(s.strength) }
            for (x in listOf(a.beats, a.kicks.times, a.kicks.strengths, a.hats.times, a.hats.strengths, a.low, a.mid, a.high, a.energy, a.loudness)) floats(x)
        }
        check(tmp.renameTo(to))
    }

    fun read(from: File): Analysis {
        if (!from.exists()) throw SourceGone()
        DataInputStream(from.inputStream().buffered(1 shl 18)).use { i ->
            fun floats() = FloatArray(i.readInt()) { _ -> i.readFloat() }
            check(i.readInt() == 1)
            val duration = i.readFloat(); val rate = i.readFloat(); val bpm = i.readFloat()
            val sections = List(i.readInt()) { Section(SectionType.entries[i.readInt()], i.readInt(), i.readInt(), i.readFloat()) }
            val x = List(10) { floats() }
            return Analysis(duration, rate, bpm, x[0], sections, Hits(x[1], x[2]), Hits(x[3], x[4]), x[5], x[6], x[7], x[8], x[9])
        }
    }
}

/** What the video was to be made from is not there any more. */
internal class SourceGone : Exception()
