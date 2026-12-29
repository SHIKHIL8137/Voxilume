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

class VoiceChainTest {
    private val random = Random(1).asJavaRandom()

    private fun any() = if (random.nextInt(4) == 0) VoiceSettings() else VoiceSettings(
        random.nextFloat() * 24 - 12, random.nextFloat() * 12 - 6, random.nextFloat(), random.nextFloat() * 2, random.nextBoolean(),
        random.nextFloat() * 12 - 6, random.nextFloat(), random.nextFloat() * 2, random.nextFloat(), random.nextFloat() * 400,
    )

    private fun VoiceChain.run(x: FloatArray, before: (Int) -> Unit = {}): FloatArray {
        val out = FloatArray(x.size)
        for (at in 0..x.size - BLOCK step BLOCK) {
            before(at / BLOCK)
            val block = ShortArray(BLOCK) { x[at + it].coerceIn(-32768f, 32767f).toInt().toShort() }
            process(block)
            for (i in block.indices) out[at + i] = block[i].toFloat()
        }
        return out
    }

    /** Words of 400 ms with 300 ms pauses, words at [level] dB. */
    private fun speech(seconds: Int, level: Int) = voice(seconds * RATE).also {
        for (i in it.indices) it[i] = if (i / BLOCK % 70 < 40) it[i] * 10f.pow((level + 20) / 20f) else 0f
    }

    private fun loudness(x: FloatArray, delay: Int, blocks: IntRange): Double {
        val from = x.size / 2 / BLOCK / 70 * 70
        val picked = (from until x.size / BLOCK - 5).filter { it % 70 in blocks }
        return db(sqrt(picked.sumOf { rms(x, it * BLOCK + delay, (it + 1) * BLOCK + delay).pow(2) } / picked.size))
    }

    @Test fun `an impulse arrives after the promised delay`() {
        for (v in listOf(VoiceSettings()) + BUILT_IN.map { it.voice }) for (at in listOf(3200, 3295)) {
            val chain = VoiceChain().apply { settings = v }
            assertTrue("${chain.delayMs} ms", chain.delayMs <= 45)
            val out = chain.run(FloatArray(RATE).also { it[at] = 20000f })
            val arrived = out.indices.maxBy { abs(out[it]) } - at
            assertTrue("$v arrives after $arrived samples", arrived in 1..45 * RATE / 1000)
            if (v == VoiceSettings()) assertEquals(chain.delayMs * RATE / 1000.0, arrived.toDouble(), 16.0)
        }
    }

    @Test fun `neutral settings only make the voice clearer`() {
        val said = speech(10, -20)
        val x = Effects().let { e -> said.copyOf().through { e.process(it, VoiceSettings()) } }
        val chain = VoiceChain()
        val out = chain.run(said)
        val delay = chain.delayMs * RATE / 1000
        var both = 0.0; var a = 0.0; var b = 0.0
        for (i in 5 * RATE until x.size) {
            both += out[i] * x[i - delay].toDouble(); a += out[i] * out[i].toDouble(); b += x[i - delay] * x[i - delay].toDouble()
        }
        assertTrue("correlation ${both / sqrt(a * b)}", both / sqrt(a * b) > 0.99)
    }

    @Test fun `quiet speech in a noisy room comes out loud and clean in every voice`() {
        val x = speech(14, -30)
        for (i in x.indices) x[i] += (random.nextGaussian() * 412).toFloat() // -38 dB
        for (p in BUILT_IN + Preset("Plain", VoiceSettings())) {
            val chain = VoiceChain().apply { settings = p.voice }
            val out = chain.run(x)
            val word = loudness(out, chain.delayMs * 16, 10..39)
            val pause = loudness(out, chain.delayMs * 16, 60..67) // a pulse of the next word may come half a period early
            println("${p.name}: words $word dB, pauses $pause dB")
            assertEquals(p.name, -16.0, word, 3.0)
            assertTrue("${p.name}: words $word dB, pauses $pause dB", word - pause > 20)
        }
    }

    /** What the effects do to a tone, in dB. */
    private fun gain(hz: Int, bright: Float = 0f): Double {
        val x = FloatArray(RATE) { (3277 * sin(2 * PI * hz * it / RATE)).toFloat() }
        val y = Effects().let { e -> x.through { e.process(it, VoiceSettings(bright = bright)) } }
        return db(rms(y, RATE / 2)) - db(rms(x, RATE / 2))
    }

    @Test fun `consonants stand out and the body of the voice stays`() {
        assertEquals(5.0, gain(2600), 1.0)
        for (hz in listOf(150, 300, 500)) assertEquals("$hz Hz", 0.0, gain(hz), 1.0)
        assertTrue("${gain(7000)} dB of hiss", gain(7000) < 1)
    }

    @Test fun `brightness changes the high sounds only`() {
        for (b in listOf(-6f, 6f)) {
            assertEquals(b.toDouble(), gain(6000, b) - gain(6000), 1.5)
            assertEquals(0.0, gain(500, b) - gain(500), 0.5)
        }
    }

    @Test fun `breath is heard in words and never in pauses`() {
        val x = speech(6, -20)
        val y = Effects().let { e -> x.through { e.process(it, VoiceSettings(breath = 1f)) } }
        val added = FloatArray(x.size) { y[it] - x[it] }
        val words = (0 until 8).map { db(rms(added, (it * 70 + 10) * BLOCK, (it * 70 + 39) * BLOCK)) }
        val pauses = (0 until 8).map { db(rms(added, (it * 70 + 45) * BLOCK, (it * 70 + 69) * BLOCK)) }
        assertTrue("words $words", words.all { it in -32.0..-22.0 })
        assertTrue("pauses $pauses", pauses.all { it < -75 })
    }

    @Test fun `silence stays silence`() {
        for (p in BUILT_IN) assertTrue(VoiceChain().apply { settings = p.voice }.run(FloatArray(3 * RATE)).all { it == 0f })
        val after = VoiceChain().run(speech(5, -20) + FloatArray(2 * RATE))
        assertTrue(after.drop(6 * RATE).all { it == 0f })
    }

    @Test fun `full scale input never exceeds the limit`() {
        val square = FloatArray(3 * RATE) { if (it / 40 % 2 == 0) 32767f else -32768f }
        for (p in BUILT_IN) {
            val out = VoiceChain().apply { settings = p.voice.copy(volume = 2f) }.run(square)
            assertTrue(out.all { abs(it) <= 29000 })
            assertTrue("${p.name} is not silent", rms(out) > 3000)
        }
    }

    @Test fun `2000 sudden changes do not click`() {
        val sine = FloatArray(2000 * BLOCK) { (3277 * sqrt(2.0) * sin(2 * PI * 200 * it / RATE)).toFloat() }
        fun FloatArray.jump() = (1 until size).maxOf { abs(this[it] - this[it - 1]) }
        fun smooth() = any().copy(breath = 0f) // breath is noise: large steps are its nature
        val chain = VoiceChain()
        val whole = chain.run(sine) { chain.settings = smooth() }.jump()
        assertTrue("jump of $whole", whole < 6000)
        val shifter = PitchShifter() // again without the denoiser, which takes a steady tone for noise
        val effects = Effects()
        val changing = sine.through { b -> smooth().let { shifter.process(b, it); effects.process(b, it) } }.jump()
        assertTrue("jump of $changing", changing < 6000)
        println("largest jump $whole and $changing")
    }

    @Test fun `every pitch of voice survives every setting`() {
        val x = voice(20 * RATE) { t -> 60 + 380 * abs(sin(t * 3)) }
        val shifter = PitchShifter()
        assertTrue(x.through { shifter.process(it, any()) }.all { abs(it) < 100000 })
    }

    @Test fun `bad settings are repaired`() {
        val chain = VoiceChain().apply { settings = VoiceSettings(Float.NaN, Float.NaN, Float.NaN, Float.NaN) }
        assertEquals(VoiceSettings(), chain.settings)
    }

    @Test fun `fast enough`() {
        val x = speech(10, -20)
        for (p in BUILT_IN) {
            val chain = VoiceChain().apply { settings = p.voice }
            val start = System.nanoTime()
            chain.run(x)
            val ms = (System.nanoTime() - start) / 1_000_000
            println("10 s of ${p.name} took $ms ms, delay ${chain.delayMs} ms")
            assertTrue("${p.name} took $ms ms", ms < 1000)
        }
    }
}
