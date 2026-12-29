package app.voxilume.voice

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10
import kotlin.random.Random
import kotlin.random.asJavaRandom

class DenoiserTest {
    private val random = Random(1).asJavaRandom()

    private fun clean(x: FloatArray) = Denoiser().let { d -> x.through(d::process) }

    /** Words of 400 ms with 300 ms pauses. */
    private val speech = voice(10 * RATE).also { for (i in it.indices) if (i / BLOCK % 70 >= 40) it[i] = 0f }

    /** Speech against everything else, in dB. What the denoiser does to the voice counts as noise too. */
    private fun cleanness(x: FloatArray, delay: Int): Double {
        var both = 0.0; var own = 0.0; var all = 0.0
        for (i in 4 * RATE until x.size) {
            val s = speech[i - delay].toDouble()
            both += x[i] * s; own += s * s; all += x[i] * x[i].toDouble()
        }
        val kept = both * both / own
        return 10 * log10(kept / (all - kept))
    }

    @Test fun `noisy speech comes out cleaner`() {
        val word = rms(FloatArray(40 * BLOCK) { speech[4 * 70 * BLOCK + it] })
        val noisy = FloatArray(speech.size) { speech[it] + (random.nextGaussian() * word * 0.398).toFloat() } // 8 dB below the words
        val gained = cleanness(clean(noisy), Denoiser.DELAY) - cleanness(noisy, 0)
        println("$gained dB cleaner")
        assertTrue("only $gained dB cleaner", gained >= 6)
    }

    @Test fun `noise alone loses about 12 dB and no more`() {
        val noise = FloatArray(10 * RATE) { (random.nextGaussian() * 412).toFloat() }
        val lost = db(rms(noise)) - db(rms(clean(noise), 4 * RATE))
        assertTrue("lost $lost dB", lost in 9.0..12.1)
    }

    @Test fun `without noise the voice passes unchanged`() = assertTrue(cleanness(clean(speech), Denoiser.DELAY) > 30)
}
