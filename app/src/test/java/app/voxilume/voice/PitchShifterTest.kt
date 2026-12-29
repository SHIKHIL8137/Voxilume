package app.voxilume.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.random.asJavaRandom

class PitchShifterTest {
    private val voice = voice(3 * RATE)

    private fun shift(x: FloatArray, v: VoiceSettings) = PitchShifter().let { p -> x.through { p.process(it, v) } }

    @Test fun `the test reads the resonance it was given`() = assertEquals(700.0, resonanceOf(voice), 20.0)

    @Test fun `pitch moves and the resonance stays`() {
        for ((semitones, hz) in listOf(-4f to 95.2, 5f to 160.2)) {
            val out = shift(voice, VoiceSettings(pitch = semitones))
            assertEquals(hz, pitchOf(out, RATE), hz * 0.03)
            assertEquals(resonanceOf(voice), resonanceOf(out), resonanceOf(voice) * 0.08)
        }
    }

    @Test fun `tone moves the resonance and the pitch stays`() {
        val out = shift(voice, VoiceSettings(tone = -2f))
        assertEquals(120.0, pitchOf(out, RATE), 120 * 0.03)
        assertEquals(0.89, resonanceOf(out) / resonanceOf(voice), 0.89 * 0.08)
    }

    @Test fun `neutral settings only delay`() {
        val out = shift(voice, VoiceSettings())
        for (i in PitchShifter.DELAY until out.size) assertEquals(voice[i - PitchShifter.DELAY], out[i], 0f)
    }

    @Test fun `a sliding voice never jumps an octave`() {
        val x = voice(4 * RATE) { t -> 95.0 + 110 * t / 4 } // 95 to 205 Hz
        for (semitones in listOf(-4f, 5f)) {
            val out = shift(x, VoiceSettings(pitch = semitones, tone = semitones / 2))
            for (at in RATE / 2 until x.size - 2000 step 320) {
                val hz = (95 + 110 * (at + 435 - PitchShifter.DELAY) / (4.0 * RATE)) * 2.0.pow(semitones / 12.0)
                assertEquals("at $at", hz, pitchOf(out, at), hz * 0.05)
            }
        }
    }

    @Test fun `hiss stays hiss`() {
        val random = Random(1).asJavaRandom()
        val hiss = FloatArray(4 * RATE) { (random.nextGaussian() * 1000).toFloat() }
        for (v in BUILT_IN.filter { it.voice.robot == 0f && !it.voice.radio }) {
            val out = shift(hiss, v.voice)
            assertEquals(0.0, db(rms(out, RATE)) - db(rms(hiss, RATE)), 1.5)
            for (lag in 40..600) { // any steady buzz would show as a repeat
                var sum = 0.0
                for (i in RATE until out.size - 600) sum += out[i] * out[i + lag].toDouble()
                assertTrue("${v.name} buzzes at lag $lag", abs(sum / (out.size - 600 - RATE)) < 0.1 * rms(out, RATE).pow(2))
            }
        }
    }

    @Test fun `a voice with an aim comes out alike for every speaker`() {
        for (own in listOf(90.0, 105.0, 130.0, 210.0)) for (aim in listOf(320f, 265f, 205f, 110f)) {
            val out = shift(voice(4 * RATE) { own }, VoiceSettings(aim = aim))
            assertEquals("$own to $aim", aim.toDouble(), pitchOf(out, 3 * RATE), aim * 0.03)
            val soon = shift(voice(RATE) { own }, VoiceSettings(aim = aim))
            assertEquals("$own to $aim after a quarter second", aim.toDouble(), pitchOf(soon, RATE / 4), aim * 0.05)
        }
        val man = shift(voice(4 * RATE) { 115.0 }, VoiceSettings(aim = 205f)) // the resonance follows the pitch, but less
        assertEquals(1.19, resonanceOf(man) / resonanceOf(voice), 0.08)
    }

    @Test fun `s and sh move half as far as the vowels`() {
        val random = Random(1).asJavaRandom()
        val hiss = FloatArray(2 * RATE) { (random.nextGaussian() * 1000).toFloat() }
        for (low in List(2) { Biquad(2000f, high = false) }) for (i in hiss.indices) hiss[i] = low.next(hiss[i])
        fun FloatArray.turns() = (RATE until size - 1).count { this[it] > 0 != this[it + 1] > 0 }.toDouble() // follows the height of a hiss
        assertEquals(2.0.pow(3 / 12.0), shift(hiss, VoiceSettings(tone = 6f)).turns() / hiss.turns(), 0.05)
    }

    @Test fun `a lively voice moves more and a flat one less`() {
        val x = voice(6 * RATE) { t -> 120 * 2.0.pow(sin(2 * PI * t) * 2 / 12) } // two semitones up and down, once a second
        fun movement(v: VoiceSettings) = shift(x, v).let { out ->
            val hz = (3 * RATE until 5 * RATE step 320).map { pitchOf(out, it) }
            12 * log2(hz.max() / hz.min())
        }
        assertEquals(4.0, movement(VoiceSettings(pitch = 0.5f)), 0.4)
        assertEquals(6.0, movement(VoiceSettings(lively = 1.5f)), 0.8)
        assertEquals(2.0, movement(VoiceSettings(lively = 0.5f)), 0.6)
    }

    @Test fun `an old voice trembles around its pitch`() {
        val out = shift(voice, VoiceSettings(shake = 1f))
        val hz = (RATE until 2 * RATE step 160).map { pitchOf(out, it) }
        assertEquals(120.0, hz.average(), 2.0)
        assertEquals(0.06, (hz.max() - hz.min()) / 120, 0.025)
    }

    @Test fun `robot is a steady monotone`() {
        val x = voice(4 * RATE) { t -> 95.0 + 110 * t / 4 }
        val out = shift(x, VoiceSettings(robot = 1f))
        val first = pitchOf(out, RATE)
        for (at in RATE until x.size - 2000 step 1600) assertEquals(first, pitchOf(out, at), first * 0.03)
    }
}

/** Pulses through resonances at 700, 1200 and 2600 Hz, at -20 dB. */
internal fun voice(samples: Int, hz: (Double) -> Double = { 120.0 }): FloatArray {
    val x = DoubleArray(samples)
    var t = 5.0
    while (t < samples - 1) {
        val i = t.toInt()
        x[i] += 1 - (t - i)
        x[i + 1] += t - i
        t += RATE / hz(t / RATE)
    }
    for ((f, width) in listOf(700 to 90, 1200 to 110, 2600 to 160)) {
        val r = exp(-PI * width / RATE)
        for (i in 2 until samples) x[i] += 2 * r * cos(2 * PI * f / RATE) * x[i - 1] - r * r * x[i - 2]
    }
    val level = sqrt(x.sumOf { it * it } / samples)
    return FloatArray(samples) { (x[it] / level * 3277).toFloat() }
}

internal fun FloatArray.through(process: (FloatArray) -> Unit): FloatArray {
    val out = FloatArray(size)
    for (at in 0..size - BLOCK step BLOCK) copyOfRange(at, at + BLOCK).also(process).copyInto(out, at)
    return out
}

internal fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Double {
    var sum = 0.0
    for (i in from until to) sum += x[i] * x[i].toDouble()
    return sqrt(sum / (to - from))
}

internal fun db(rms: Double) = 20 * kotlin.math.log10(rms / 32768)

/** Shortest repeat of the 40 ms from [at], in Hz. */
private fun pitchOf(x: FloatArray, at: Int): Double {
    val alike = DoubleArray(301) { lag ->
        var both = 0.0; var a = 1e-9; var b = 1e-9
        for (i in at until at + 640) {
            both += x[i] * x[i + lag].toDouble(); a += x[i] * x[i].toDouble(); b += x[i + lag] * x[i + lag].toDouble()
        }
        both / sqrt(a * b)
    }
    val most = (30..299).maxOf { alike[it] }
    val lag = (31..299).first { alike[it] > 0.92 * most && alike[it] >= alike[it - 1] && alike[it] >= alike[it + 1] }
    val (l, c, r) = listOf(alike[lag - 1], alike[lag], alike[lag + 1])
    return RATE / (lag + (l - r) / 2 / (l - 2 * c + r))
}

/** Strongest peak of an all-pole fit, in Hz: harmonics alone are too far apart to show a resonance. */
private fun resonanceOf(x: FloatArray): Double {
    val order = 12
    val r = DoubleArray(order + 1) { lag -> (RATE until x.size - lag).sumOf { x[it] * x[it + lag].toDouble() } }
    var a = DoubleArray(order + 1).also { it[0] = 1.0 }
    var error = r[0]
    for (i in 1..order) {
        val k = -(0 until i).sumOf { a[it] * r[i - it] } / error
        a = DoubleArray(order + 1) { if (it <= i) a[it] + k * a[i - it] else 0.0 }
        error *= 1 - k * k
    }
    return (200..4000 step 5).minBy { f ->
        val w = 2 * PI * f / RATE
        a.indices.sumOf { a[it] * cos(w * it) }.pow(2) + a.indices.sumOf { a[it] * sin(w * it) }.pow(2)
    }.toDouble()
}
