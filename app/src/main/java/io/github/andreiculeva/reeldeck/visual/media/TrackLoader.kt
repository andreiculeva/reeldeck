package io.github.andreiculeva.reeldeck.visual.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import io.github.andreiculeva.reeldeck.visual.engine.Analysis
import io.github.andreiculeva.reeldeck.visual.engine.Analyzer
import java.io.File
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.max

/** A loaded song: its samples on disk, what the analyser heard, and a drawing of its shape. */
class Track(val uri: Uri, val title: String, val pcm: Pcm, val analysis: Analysis, val wave: FloatArray)

class NotEnoughSpace(val needMb: Long) : Exception()
class TooShort : Exception()

/** Decodes and analyses a track. Run it on a background thread. */
class TrackLoader(private val context: Context, private val uri: Uri) {
    @Volatile var cancelled = false

    /** Loudness bars found so far, 0..1, for drawing while loading. */
    val wave = FloatArray(BARS)
    @Volatile var progress = 0f
        private set

    fun load(): Track {
        // The phone's decoders live in a process of their own, which Android sometimes restarts
        for (attempt in 1..2) {
            try {
                return read()
            } catch (e: MediaCodec.CodecException) {
                Log.w("Reeldeck", "The decoder stopped at ${(progress * 100).toInt()} %, attempt $attempt", e)
                wave.fill(0f)
                progress = 0f
                Thread.sleep(600)
            }
        }
        return read()
    }

    private fun read(): Track {
        // Kept for as long as an unfinished video needs it, even if the app is closed in between
        val dir = Shelf.sounds(context)
        dir.listFiles()?.forEach { if (!Shelf.needs(it)) it.delete() }
        val file = File(dir, "track-${System.nanoTime()}.pcm")
        val began = System.nanoTime()
        var analyzer: Analyzer? = null
        try {
            AudioDecoder(context, uri).use { d ->
                val expected = d.durationUs / 1e6
                val need = (expected * 48000 * 4).toLong()
                if (need > 0 && dir.usableSpace < need + 200_000_000L) throw NotEnoughSpace((need + 200_000_000L - dir.usableSpace) / 1_000_000L)
                PcmWriter(file).use { w ->
                    while (true) {
                        if (cancelled) throw CancellationException()
                        val n = d.next()
                        if (n < 0) break
                        val m = w.write(d.samples, n, d.channels, d.sampleRate)
                        val a = analyzer ?: Analyzer(w.rate).also { analyzer = it }
                        a.push(w.mono, m)
                        if (expected > 0) {
                            progress = (w.frames / (expected * w.rate)).toFloat().coerceIn(0f, 1f)
                            var peak = 0f
                            for (i in 0 until m) peak = max(peak, abs(w.mono[i]))
                            val bar = (progress * (BARS - 1)).toInt()
                            wave[bar] = max(wave[bar], peak)
                        }
                    }
                    val pcm = w.finish()
                    if (pcm.duration < 2f) throw TooShort()
                    val heard = System.nanoTime()
                    val analysis = analyzer!!.finish()
                    analysis.travel // worked out here, off the main thread
                    Log.i("Reeldeck", "Heard ${pcm.duration.toInt()} s of music in ${(heard - began) / 1_000_000} ms, found the beat in ${(System.nanoTime() - heard) / 1_000_000} ms")
                    return Track(uri, title(), pcm, analysis, shape(analysis))
                }
            }
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally {
            analyzer?.close()
        }
    }

    private fun shape(a: Analysis): FloatArray {
        val out = FloatArray(BARS)
        val c = a.loudness
        for (i in out.indices) {
            val lo = (i.toLong() * c.size / BARS).toInt()
            val hi = max(lo + 1, ((i + 1L) * c.size / BARS).toInt())
            var top = 0f
            var sum = 0f
            for (k in lo until minOf(hi, c.size)) { top = max(top, c[k]); sum += c[k] }
            out[i] = 0.45f * top + 0.55f * sum / (hi - lo)
        }
        return out
    }

    private fun title(): String {
        val r = MediaMetadataRetriever()
        val tagged = runCatching {
            r.setDataSource(context, uri)
            val t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            val a = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            if (t.isEmpty()) "" else if (a.isEmpty()) t else "$a - $t"
        }.getOrDefault("")
        runCatching { r.release() }
        if (tagged.isNotEmpty()) return tagged
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        return name.substringAfterLast('/').substringBeforeLast('.').ifEmpty { "Track" }
    }

    companion object { const val BARS = 600 }
}
