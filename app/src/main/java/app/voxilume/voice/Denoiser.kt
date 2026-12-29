package app.voxilume.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Turns down each frequency band by up to 12 dB while it holds little more than the room's steady noise. */
internal class Denoiser {
    private val window = FloatArray(LENGTH) { sin(PI * (it + 0.5) / LENGTH).toFloat() }
    private val frame = FloatArray(LENGTH)
    private val tail = FloatArray(LENGTH)
    private val re = FloatArray(FFT)
    private val im = FloatArray(FFT)
    private val cosine = FloatArray(FFT / 2) { cos(2 * PI * it / FFT).toFloat() }
    private val sine = FloatArray(FFT / 2) { sin(2 * PI * it / FFT).toFloat() }
    private val level = FloatArray(BANDS)
    private val noise = FloatArray(BANDS) // 0 until known
    private val before = FloatArray(BANDS) // speech to noise in the last frame, after cleaning
    private val quietest = Array(4) { FloatArray(BANDS) { Float.MAX_VALUE } } // of each of the last four seconds
    private var awake = 0
    private var learned = 0

    fun process(block: FloatArray) {
        for (at in 0 until BLOCK step HOP) hop(block, at)
    }

    private fun hop(b: FloatArray, at: Int) {
        frame.copyInto(frame, 0, HOP, LENGTH)
        b.copyInto(frame, LENGTH - HOP, at, at + HOP)
        re.fill(0f)
        im.fill(0f)
        var energy = 0f
        for (i in 0 until LENGTH) {
            re[i] = frame[i] * window[i]
            energy += frame[i] * frame[i]
        }
        fft(1)
        // A closed mic and its half-second fade-in say nothing about the room.
        if (energy > 100f * LENGTH && ++awake > SECOND / 2) learn()
        for (k in 0 until BANDS) {
            val g = gain(k)
            re[k] *= g
            im[k] *= g
            if (k in 1 until FFT / 2) {
                re[FFT - k] *= g
                im[FFT - k] *= g
            }
        }
        fft(-1)
        for (i in 0 until LENGTH) tail[i] += re[i] * window[i] / (FFT * 1.5f) // the squared windows add up to 1.5
        tail.copyInto(b, at, 0, HOP)
        tail.copyInto(tail, 0, HOP, LENGTH)
        tail.fill(0f, LENGTH - HOP)
    }

    private fun power(k: Int): Float {
        val i = if (k < 0) 1 else if (k > FFT / 2) FFT / 2 - 1 else k
        return re[i] * re[i] + im[i] * im[i]
    }

    // shortcut: a sound held for 4 s without a gap counts as noise, upgrade if long steady notes must survive.
    private fun learn() {
        val low = quietest[learned / SECOND % 4]
        if (learned % SECOND == 0) low.fill(Float.MAX_VALUE)
        for (k in 0 until BANDS) {
            val p = (power(k - 1) + power(k) + power(k + 1)) / 3
            level[k] = if (learned == 0) p else level[k] + (p - level[k]) * 0.2f
            low[k] = min(low[k], level[k])
            // The quietest moment of steady noise lies this far below its average.
            noise[k] = 2.3f * min(min(quietest[0][k], quietest[1][k]), min(quietest[2][k], quietest[3][k]))
        }
        learned++
    }

    private fun gain(k: Int): Float {
        if (noise[k] == 0f) return 1f
        val now = power(k) / noise[k]
        // Mostly the last frame's answer: single noisy bins would otherwise chirp.
        val speech = 0.95f * before[k] + 0.05f * max(0f, now - 1)
        val g = max(LEAST, speech / (1 + speech))
        before[k] = g * g * now
        return g
    }

    private fun fft(direction: Int) {
        var j = 0
        for (i in 1 until FFT) {
            var bit = FFT / 2
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val r = re[i]; re[i] = re[j]; re[j] = r
                val m = im[i]; im[i] = im[j]; im[j] = m
            }
        }
        var half = 1
        while (half < FFT) {
            for (k in 0 until half) {
                val c = cosine[k * (FFT / 2 / half)]
                val s = -direction * sine[k * (FFT / 2 / half)]
                for (i in k until FFT step 2 * half) {
                    val r = re[i + half] * c - im[i + half] * s
                    val m = re[i + half] * s + im[i + half] * c
                    re[i + half] = re[i] - r
                    im[i + half] = im[i] - m
                    re[i] += r
                    im[i] += m
                }
            }
            half *= 2
        }
    }

    companion object {
        private const val FFT = 256
        private const val BANDS = FFT / 2 + 1
        private const val HOP = BLOCK / 2
        private const val LENGTH = 3 * HOP // ends exactly with the block, so nothing waits for the next one
        private const val SECOND = RATE / HOP
        private const val LEAST = 0.2512f // -12 dB
        const val DELAY = LENGTH - HOP
    }
}
