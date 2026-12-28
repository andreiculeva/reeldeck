package io.github.andreiculeva.reeldeck.visual

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.andreiculeva.reeldeck.R
import io.github.andreiculeva.reeldeck.visual.engine.Blend
import io.github.andreiculeva.reeldeck.visual.engine.ColorMode
import io.github.andreiculeva.reeldeck.visual.engine.CutRate
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.Rates
import io.github.andreiculeva.reeldeck.visual.engine.Scene
import io.github.andreiculeva.reeldeck.visual.engine.TextPlace
import io.github.andreiculeva.reeldeck.visual.media.AudioDecoder
import io.github.andreiculeva.reeldeck.visual.media.Codec
import io.github.andreiculeva.reeldeck.visual.media.NotEnoughSpace
import io.github.andreiculeva.reeldeck.visual.media.TooShort
import io.github.andreiculeva.reeldeck.visual.media.Track
import io.github.andreiculeva.reeldeck.visual.media.TrackLoader
import io.github.andreiculeva.reeldeck.visual.media.WorkService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CancellationException

enum class Shape(val label: String, val w: Int, val h: Int) {
    WIDE("16:9", 16, 9), TALL("9:16", 9, 16), SQUARE("1:1", 1, 1), POST("4:5", 4, 5);

    val ratio get() = w / h.toFloat()

    /** Pixel size for a short side of [short], rounded to what encoders accept. */
    fun size(short: Int): Pair<Int, Int> {
        val long = short * maxOf(w, h) / minOf(w, h)
        val a = long / 2 * 2
        return if (w >= h) a to short else short to a
    }
}

/** Seconds of the track to use; 0 means all of it. */
enum class Part(val seconds: Int) { WHOLE(0), S60(60), S30(30), S15(15) }

/** [size] is where the file size slider stands, see [Rates]. */
data class Output(
    val shape: Shape = Shape.WIDE, val quality: Int = 1080, val fps: Int = 30, val part: Part = Part.WHOLE,
    val size: Float = Rates.usual, val codec: Codec = Codec.H265,
)

/** The one open project. Lives as long as the process, so rotation and backgrounding keep it. */
object Session {
    sealed class State {
        object Empty : State()
        class Loading(val loader: TrackLoader) : State()
        class Ready(val track: Track) : State()
        class Failed(val message: Int, val arg: Long = 0) : State()
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    var state: State = State.Empty
        private set
    var look = Look()
        private set
    var output = Output()
        private set
    var custom = Palette(Palette.CUSTOM, 0x050506, 0xFF5A36, 0x37D5D6, 0xFFFFFF)
        private set
    var clipStart = 0f
        private set
    var clipLength = 0f
        private set

    val onState = Signal()
    val onLook = Signal()

    val track: Track? get() = (state as? State.Ready)?.track

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        restore()
    }

    fun open(uri: Uri) {
        (state as? State.Loading)?.loader?.cancelled = true
        val loader = TrackLoader(app, uri)
        set(State.Loading(loader))
        WorkService.start(app)
        Thread({
            val next: State? = try {
                State.Ready(loader.load())
            } catch (_: CancellationException) {
                null
            } catch (e: NotEnoughSpace) {
                State.Failed(R.string.error_space, e.needMb)
            } catch (_: TooShort) {
                State.Failed(R.string.error_short)
            } catch (e: AudioDecoder.Unreadable) {
                Log.w("Reeldeck", "Cannot read $uri", e)
                State.Failed(if (e.message == "no audio") R.string.error_no_audio else R.string.error_open)
            } catch (e: Throwable) {
                Log.e("Reeldeck", "Loading failed", e)
                State.Failed(R.string.error_open)
            }
            main.post {
                if ((state as? State.Loading)?.loader === loader) {
                    set(next ?: State.Empty)
                    if (next is State.Ready) WorkService.loaded(app, next.track.title)
                }
            }
        }, "loader").start()
    }

    fun close() {
        (state as? State.Loading)?.loader?.cancelled = true
        set(State.Empty)
    }

    private fun set(s: State) {
        state = s
        if (s is State.Ready) placeClip()
        onState.fire()
    }

    fun setLook(l: Look) {
        if (l == look) return
        look = l
        save()
        onLook.fire()
    }

    fun setCustom(p: Palette) { custom = p; setLook(look.copy(palette = p)); save() }

    fun setOutput(o: Output) {
        val moved = o.part != output.part
        output = o
        save()
        if (moved) placeClip()
    }

    private fun placeClip() {
        val t = track ?: return
        val want = output.part.seconds.toFloat()
        if (want <= 0f || want >= t.pcm.duration) {
            clipStart = 0f
            clipLength = t.pcm.duration
        } else {
            clipLength = want
            clipStart = t.analysis.bestStart(want)
        }
    }

    fun setClip(start: Float, length: Float) {
        val t = track ?: return
        clipLength = length.coerceIn(minOf(2f, t.pcm.duration), t.pcm.duration)
        clipStart = start.coerceIn(0f, t.pcm.duration - clipLength)
    }

    // ---- saved settings --------------------------------------------------------------------

    private fun prefs() = app.getSharedPreferences("visuals", Context.MODE_PRIVATE)

    private fun save() {
        val j = look.toJson().put("custom", custom.json())
            .put("shape", output.shape.name)
            .put("quality", output.quality)
            .put("fps", output.fps)
            .put("part", output.part.name)
            .put("size", output.size.toDouble())
            .put("codec", output.codec.name)
        prefs().edit().putString("v2", j.toString()).apply()
    }

    private fun restore() {
        val s = prefs().getString("v2", null) ?: return
        runCatching {
            val j = JSONObject(s)
            custom = j.getJSONArray("custom").palette()
            val fx = j.getJSONArray("fx")
            fun f(i: Int) = fx.getDouble(i).toFloat().coerceIn(0f, 1f)
            val scenes = j.getJSONArray("scenes").let { a -> (0 until a.length()).mapNotNull { Scene.byId(a.getString(it)) }.toSet() }
            val fresh = Look()
            // Settings from before these existed: keep what was picked by hand, take the new effects
            val old = !j.has("chaos")
            look = if (old) fresh.copy(
                scenes = scenes.ifEmpty { Scene.entries.toSet() },
                palette = if (j.getString("palette") == Palette.CUSTOM) custom else Palette.byId(j.getString("palette")) ?: Palette.mix,
                timecode = j.getBoolean("timecode"), text = j.getString("text"), textPlace = TextPlace.valueOf(j.getString("textPlace")), seed = j.getLong("seed"),
            ) else lookFrom(j)
            output = Output(Shape.valueOf(j.getString("shape")), j.getInt("quality"), j.getInt("fps"), Part.valueOf(j.getString("part")),
                j.optDouble("size", Rates.usual.toDouble()).toFloat().coerceIn(0f, 1f), if (j.optString("codec") == Codec.H264.name) Codec.H264 else Codec.H265)
        }.onFailure { Log.w("Reeldeck", "Saved settings were unreadable", it) }
    }
}

private fun Palette.json() = JSONArray(listOf(bg, main, second, light))
private fun JSONArray.palette() = Palette(Palette.CUSTOM, getInt(0), getInt(1), getInt(2), getInt(3))

/** Everything about a look. The colours of a custom palette are stored with it. */
internal fun Look.toJson(): JSONObject = JSONObject()
    .put("scenes", JSONArray(scenes.map { it.id }))
    .put("palette", palette.id)
    .put("custom", palette.json())
    .put("colorMode", colorMode.name)
    .put("cutRate", cutRate.name)
    .put("blend", blend.name)
    .put("variety", variety.toDouble())
    .put("chaos", chaos.toDouble())
    .put("lights", lights.toDouble())
    .put("contrast", contrast.toDouble())
    .put("fx", JSONArray(listOf(glitch, smear, glow, punch, flash, grain).map { it.toDouble() }))
    .put("timecode", timecode)
    .put("text", text)
    .put("textPlace", textPlace.name)
    .put("seed", seed)

internal fun lookFrom(j: JSONObject): Look {
    val fx = j.getJSONArray("fx")
    fun f(i: Int) = fx.getDouble(i).toFloat().coerceIn(0f, 1f)
    fun g(name: String) = j.getDouble(name).toFloat().coerceIn(0f, 1f)
    val scenes = j.getJSONArray("scenes").let { a -> (0 until a.length()).mapNotNull { Scene.byId(a.getString(it)) }.toSet() }
    return Look(
        scenes = scenes.ifEmpty { Scene.entries.toSet() },
        palette = if (j.getString("palette") == Palette.CUSTOM) j.getJSONArray("custom").palette() else Palette.byId(j.getString("palette")) ?: Palette.mix,
        colorMode = ColorMode.valueOf(j.getString("colorMode")),
        cutRate = CutRate.valueOf(j.getString("cutRate")),
        blend = Blend.valueOf(j.getString("blend")),
        variety = g("variety"), chaos = g("chaos"), lights = g("lights"), contrast = g("contrast"),
        glitch = f(0), smear = f(1), glow = f(2), punch = f(3), flash = f(4), grain = f(5),
        timecode = j.getBoolean("timecode"),
        text = j.getString("text"),
        textPlace = TextPlace.valueOf(j.getString("textPlace")),
        seed = j.getLong("seed"),
    )
}
