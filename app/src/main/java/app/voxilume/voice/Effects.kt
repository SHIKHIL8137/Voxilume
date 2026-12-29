package app.voxilume.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.math.withSign

/** Second-order filter, 12 dB per octave. */
internal class Biquad(hz: Float, high: Boolean) {
    private val c = cos(2 * PI * hz / RATE).toFloat()
    private val alpha = (sin(2 * PI * hz / RATE) / sqrt(2.0)).toFloat()
    private val b0 = (if (high) 1 + c else 1 - c) / 2 / (1 + alpha)
    private val b1 = if (high) -2 * b0 else 2 * b0
    private val a1 = -2 * c / (1 + alpha)
    private val a2 = (1 - alpha) / (1 + alpha)
    private var s1 = 0f
    private var s2 = 0f

    fun next(x: Float): Float {
        val y = b0 * x + s1
        s1 = b1 * x - a1 * y + s2
        s2 = b0 * x - a2 * y
        return y
    }
}

/** Leaves everything up to [knee] alone and bends the rest so that it never passes [top]. */
internal fun limit(x: Float, knee: Float, top: Float) =
    if (abs(x) <= knee) x else (knee + (top - knee) * tanh((abs(x) - knee) / (top - knee))).withSign(x)

/** Robot ring, clear consonants, brightness, breath, radio, volume and the final limit. Every amount glides over one block. */
internal class Effects {
    private val lows = arrayOf(Biquad(300f, high = true), Biquad(300f, high = true))
    private val highs = arrayOf(Biquad(3400f, high = false), Biquad(3400f, high = false))
    private val sharp = Biquad(2500f, high = true)
    private val air = Biquad(2000f, high = true)
    private val clear = arrayOf(Biquad(1500f, high = true), Biquad(4500f, high = false)) // where consonants are told apart
    private var seed = 1
    private var level = 0f // of the voice over about 6 ms, so the breath stops with the word
    private var robot = 0f
    private var bright = 0f
    private var breath = 0f
    private var radio = 0f
    private var volume = 1f
    private var turn = 0f

    fun process(b: FloatArray, v: VoiceSettings) {
        val robotStep = (v.robot - robot) / BLOCK
        val extra = 10f.pow(v.bright / 20) - 1
        val brightStep = (extra - bright) / BLOCK
        val breathStep = (v.breath - breath) / BLOCK
        val radioStep = ((if (v.radio) 1f else 0f) - radio) / BLOCK
        val volumeStep = (v.volume - volume) / BLOCK
        for (i in b.indices) {
            robot += robotStep
            bright += brightStep
            breath += breathStep
            radio += radioStep
            volume += volumeStep
            turn = (turn + RING / RATE) % 1f
            var x = b[i] * (1 - robot + robot * (0.6f + 1.13f * sin(2 * PI.toFloat() * turn))) // same loudness
            x += CLEAR * clear[1].next(clear[0].next(x))
            level += (abs(x) - level) * 0.01f
            seed = seed * 1664525 + 1013904223
            x += bright * sharp.next(x) + 1.2f * breath * level * air.next(seed / 2147483648f)
            var r = x
            for (f in lows) r = f.next(r)
            r = limit(1.4f * r, 3000f, 12000f)
            for (f in highs) r = f.next(r)
            x += (r - x) * radio
            b[i] = limit(x * volume, 20000f, 29000f)
        }
        robot = v.robot // no rounding left over
        bright = extra
        breath = v.breath
        radio = if (v.radio) 1f else 0f
        volume = v.volume
    }

    private companion object {
        const val RING = 55f // half the robot's pitch, so both stay in tune
        const val CLEAR = 0.8f // +5 dB at 2.6 kHz
    }
}
