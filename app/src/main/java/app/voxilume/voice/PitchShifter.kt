package app.voxilume.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cuts the voice into grains of two pitch periods and lays them down again: closer together for a higher pitch,
 * squeezed or stretched for the tone. Positions count samples in [heard], whose end is now.
 */
internal class PitchShifter(usual: Float = 0f) {
    private class Grain {
        var at = 0f // middle, where it is laid down
        var from = 0f // middle, where it was cut
        var left = 0f
        var right = 0f
        var rate = 1f
        var gain = 0f
        var hiss = false
    }

    private val heard = FloatArray(SIZE)
    private val low = FloatArray(SIZE) // without the higher resonances, which confuse the pitch
    private val lowPass = Biquad(900f, high = false)
    private val alike = FloatArray(LONGEST + 2)
    private val made = FloatArray(BLOCK)
    private val grains = Array(64) { Grain() } // more than ever sound at once: high voice, highest pitch
    private var slot = 0
    private var next = NOW.toFloat() // middle of the next grain
    private var mark = 0f // the pulse used last
    private var marked = false
    private var period = 0f // 0 for unvoiced sound
    private var odd = 0f
    /** The period this speaker comes back to, 0 while unknown. Learned in the first second, then followed slowly. */
    var usual = usual
        private set
    private var learned = if (usual == 0f) 0 else SETTLED // blocks
    private var tremble = 0f // 0..1, one round
    private var wet = 0f

    fun process(b: FloatArray, v: VoiceSettings) {
        heard.copyInto(heard, 0, BLOCK, SIZE)
        low.copyInto(low, 0, BLOCK, SIZE)
        for (i in b.indices) {
            heard[SIZE - BLOCK + i] = b[i]
            low[SIZE - BLOCK + i] = lowPass.next(b[i])
        }
        for (g in grains) {
            g.at -= BLOCK
            g.from -= BLOCK
        }
        next -= BLOCK
        mark -= BLOCK
        listen()

        if (period > 0) {
            learned = min(learned + 1, SETTLED)
            usual += (period - usual) / learned
        }
        val aimed = if (v.aim > 0 && usual > 0) 12 * log2(v.aim * usual / RATE) else 0f
        tremble = (tremble + TREMBLE * BLOCK / RATE) % 1f
        val moved = if (period > 0) (usual / period).pow(v.lively - 1).coerceIn(0.7f, 1.4f) else 1f
        val shaken = 1 + 0.03f * v.shake * sin(2 * PI.toFloat() * tremble)
        val up = 2f.pow((v.pitch + aimed).coerceIn(-16f, 22f) / 12) * (moved * shaken).pow(1 - v.robot)
        // Between men and women the throat differs by about 3 semitones where the pitch differs by 10, and on to small children.
        val throat = 2f.pow((v.tone + 0.3f * aimed.coerceIn(-12f, 20f)).coerceIn(-6f, 8f) / 12)
        // "S" and "sh" are made at the teeth and differ much less between people than the vowels.
        val rate = if (period > 0) throat else sqrt(throat)
        val half = if (period > 0) period / rate else HISS
        while (next - half < NOW + BLOCK) lay(half, up, rate, v.robot)
        made.fill(0f)
        for (g in grains) add(g)
        val goal = if (v.pitch == 0f && v.tone == 0f && v.robot == 0f && v.lively == 1f && v.shake == 0f && v.aim == 0f) -1f else 1f
        for (i in b.indices) {
            wet = (wet + goal / BLOCK).coerceIn(0f, 1f)
            b[i] = heard[NOW + i] + (made[i] - heard[NOW + i]) * wet
        }
    }

    private fun lay(half: Float, up: Float, rate: Float, robot: Float) {
        val g = grains[slot++ and 63]
        g.at = next
        g.rate = rate
        g.left = min(half, next - NOW)
        g.right = half
        if (period > 0) {
            val spacing = period.pow(1 - robot) * MONOTONE.pow(robot) / up
            follow(next + DELAY - 3 - period * abs(1 - 1 / rate)) // later pulses are not heard in time for this grain
            g.from = mark
            g.gain = sqrt(spacing * rate / period) // keeps the loudness
            g.hiss = false
            next += spacing
        } else {
            g.from = next
            g.gain = 1f
            g.hiss = rate != 1f
            next += HISS
        }
        marked = period > 0
    }

    /** Moves [mark] to the pulse nearest to [next], but not past [limit]. */
    private fun follow(limit: Float) {
        if (!marked) {
            mark = next
            mark += offCentre()
            if (mark > limit) mark -= period
        }
        while (mark + period <= limit && mark + 1.5f * period < SIZE && abs(mark + period - next) < abs(mark - next)) {
            mark += period
            mark += 0.05f * offCentre() // a slow pull: following each pulse exactly would make the voice rough
        }
    }

    /** How far the energy of the period around [mark] lies from it. Near 0 when it has no clear centre. */
    private fun offCentre(): Float {
        var x = 0f
        var y = 0f
        var all = 1f
        val turn = 2 * PI.toFloat() / period
        val from = (mark - period / 2).toInt()
        for (i in from until min(SIZE, from + period.toInt())) {
            val e = heard[i] * heard[i]
            x += e * cos((i - mark) * turn)
            y += e * sin((i - mark) * turn)
            all += e
        }
        return atan2(y, x) / turn * min(1f, 2 * hypot(x, y) / all)
    }

    private fun add(g: Grain) {
        for (j in max(NOW, ceil(g.at - g.left).toInt()) until min(NOW + BLOCK, ceil(g.at + g.right).toInt())) {
            val o = j - g.at
            val w = if (o < 0) 1 + o / g.left else 1 - o / g.right
            val fade = w * w * (3 - 2 * w)
            // Squeezed hiss no longer matches its neighbour, so their powers must add up, not their waves.
            made[j - NOW] += g.gain * (if (g.hiss) sqrt(fade) else fade) * read(g.from + o * g.rate)
        }
    }

    // shortcut: no filter before squeezing, so a raised tone folds sounds above 5.6 kHz back, upgrade if "s" gets harsh.
    private fun read(at: Float): Float {
        val i = floor(at).toInt()
        val f = at - i
        val a = heard[i - 1]
        val b = heard[i]
        val c = heard[i + 1]
        val d = heard[i + 2]
        return b + 0.5f * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)))
    }

    /** Finds [period]: the shortest shift at which the last 20 ms repeat almost as well as at any other. */
    private fun listen() {
        var own = 1f
        for (i in SIZE - WINDOW until SIZE step 2) own += low[i] * low[i]
        var most = 0f
        for (lag in SHORTEST - 1..LONGEST + 1) {
            var both = 0f
            var other = 1f
            for (i in SIZE - WINDOW until SIZE step 2) {
                val s = low[i - lag]
                both += low[i] * s
                other += s * s
            }
            alike[lag] = both / sqrt(own * other)
            if (lag in SHORTEST..LONGEST) most = max(most, alike[lag])
        }
        var found = 0f
        if (most > (if (period > 0) 0.5f else 0.7f) && own > 900f * WINDOW / 2) {
            for (lag in SHORTEST..LONGEST) {
                val l = alike[lag - 1]
                val c = alike[lag]
                val r = alike[lag + 1]
                if (c >= 0.9f * most && c >= l && c >= r) {
                    found = lag + (l - r) / 2 / (l - 2 * c + r - 1e-9f)
                    break
                }
            }
        }
        // One reading far from the last is a mistake more often than a jump, so wait for a second one.
        if (found > 0 && period > 0 && !near(found, period) && !near(found, odd)) odd = found
        else {
            period = found
            odd = 0f
        }
    }

    private fun near(a: Float, b: Float) = abs(a - b) < 0.2f * b

    companion object {
        const val DELAY = 240
        private const val SIZE = 1000
        private const val NOW = SIZE - BLOCK - DELAY // first sample to play in this block
        private const val WINDOW = 320
        private const val SHORTEST = RATE / 400
        private const val LONGEST = RATE / 70 + 1
        private const val HISS = 80f // 5 ms
        private const val SETTLED = 200 // 2 s of voice
        private const val TREMBLE = 5.5f // Hz
        private const val MONOTONE = 145f // 110 Hz
    }
}
