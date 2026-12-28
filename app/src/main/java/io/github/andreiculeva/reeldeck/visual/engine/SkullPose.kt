package io.github.andreiculeva.reeldeck.visual.engine

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** How the skull is turned and lit at one instant. */
class SkullPose private constructor(val yaw: Float, val pitch: Float, val roll: Float, val jaw: Float, val inside: Float, val lights: Array<FloatArray>) {
    /** Turns the skull's space into the viewer's, column by column. */
    fun matrix(m: FloatArray) {
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch); val cr = cos(roll); val sr = sin(roll)
        // roll * pitch * yaw
        val a = floatArrayOf(cy, 0f, sy, sp * sy, cp, -sp * cy, -cp * sy, sp, cp * cy)
        for (c in 0..2) {
            m[c * 3] = cr * a[c] - sr * a[3 + c]
            m[c * 3 + 1] = sr * a[c] + cr * a[3 + c]
            m[c * 3 + 2] = a[6 + c]
        }
    }

    companion object {
        private fun ease(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
        private fun hash(i: Int, k: Int): Float { val h = (i * 374761393 + k * 668265263).let { (it xor (it ushr 13)) * 1274126177 }; return ((h xor (h ushr 16)) and 0xFFFF) / 65535f }

        fun of(f: Frame, seed: FloatArray): SkullPose {
            // It looks somewhere new every two beats and nods on every kick
            val at = (f.beat + 0.2f) / 2f
            val step = floor(at).toInt()
            val g = ease((at - step) / 0.45f)
            val salt = (seed[0] * 9999).toInt()
            fun turn(k: Int, amount: Float) = ((hash(step - 1 + salt, k) - 0.5f) * (1f - g) + (hash(step + salt, k) - 0.5f) * g) * 2f * amount
            val yaw = turn(1, 0.95f) + 0.10f * sin(f.time * 1.1f)
            val pitch = 0.05f + turn(2, 0.16f) + 0.17f * f.kick
            val roll = turn(3, 0.16f)
            val jaw = 0.02f + 0.36f * f.kick + 0.10f * f.mid
            val sweep = f.time * 1.7f + seed[2] * 6f
            // A hard, nearly white lamp shows the bone; two coloured ones cut in from the sides. x, y, z, colour, power, share of white
            return SkullPose(
                yaw, pitch, roll, jaw, 0.03f + 1.3f * f.drop + 0.12f * f.kick,
                arrayOf(
                    floatArrayOf(-0.75f + 0.55f * sin(sweep), 0.95f, 0.60f, 3f, 0.62f + 0.45f * f.kick, 0.80f),
                    floatArrayOf(1.15f, -0.20f + 0.45f * sin(sweep * 0.9f + 1f), -0.10f, 6f, 1.15f + 0.7f * f.bass, 0.04f),
                    floatArrayOf(-1.15f, 0.1f + 0.4f * cos(sweep * 0.8f), -0.25f + turn(5, 0.2f), 3f, 1.05f + 0.8f * f.hat, 0.04f),
                ),
            )
        }
    }
}
