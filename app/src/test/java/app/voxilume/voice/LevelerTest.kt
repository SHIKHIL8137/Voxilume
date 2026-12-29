package app.voxilume.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.random.asJavaRandom

class LevelerTest {
    private val random = Random(1).asJavaRandom()

    @Test fun `speech comes out at -20 dB with quiet pauses and no clipping`() {
        for (level in listOf(-34, -20, -4)) {
            val leveler = Leveler()
            var start = 0.0
            var word = 0.0
            var pause = 0.0
            for (k in 0 until 1400) {
                val at = k % 70 // words of 400 ms with 300 ms pauses over steady hiss
                val block = FloatArray(BLOCK) { i ->
                    val s = if (at < 40) 32768 * 10.0.pow(level / 20.0) * sqrt(2.0) * sin(2 * PI * 200 * (k * BLOCK + i) / RATE) else 0.0
                    (s + random.nextGaussian() * 104).coerceIn(-32768.0, 32767.0).toFloat()
                }
                leveler.process(block)
                assertTrue(block.all { abs(it) <= 29000 })
                if (k >= 700 && at in 2..4) start += rms(block).pow(2) / 30
                if (k >= 700 && at in 10..39) word += rms(block).pow(2) / 300
                if (k >= 700 && at >= 65) pause += rms(block).pow(2) / 50
            }
            assertEquals("speech at $level dB", -20.0, db(sqrt(word)), 3.0)
            assertEquals("start of words at $level dB", -20.0, db(sqrt(start)), 3.0)
            assertTrue("pauses after speech at $level dB: ${db(sqrt(pause))} dB", db(sqrt(pause)) < -44)
        }
    }

    @Test fun `noise alone is never raised`() {
        for (level in listOf(-28, -38, -50)) {
            val leveler = Leveler()
            for (k in 0 until 1500) { // the mic opens after 2 s
                val block = FloatArray(BLOCK) { if (k < 200) 0f else (random.nextGaussian() * 32768 * 10.0.pow(level / 20.0)).toFloat() }
                val before = rms(block)
                leveler.process(block)
                assertTrue("noise at $level dB was raised", rms(block) <= before * 1.01)
            }
        }
    }
}
