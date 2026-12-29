package app.voxilume.voice

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Brings speech to a steady call volume, keeps pauses quiet and never lets a peak clip. */
internal class Leveler {
    private val quietest = FloatArray(4) { 1e9f } // of each of the last four seconds
    private var smooth = 0f
    private var floor = 0f
    private var speech = 0f
    private var gain = 1f
    private var used = 1f
    private var sinceSpeech = 0
    private var blocks = 0
    private var awake = 0

    fun process(b: FloatArray) {
        var sum = 0f
        var peak = 1f
        for (v in b) {
            sum += v * v
            peak = max(peak, abs(v))
        }
        val rms = sqrt(sum / b.size)
        if (rms > 10 && ++awake > 50) { // a closed mic and its half-second fade-in say nothing about the room
            smooth = if (smooth == 0f) rms else smooth + (rms - smooth) * 0.2f
            val second = blocks / 100 % 4
            if (blocks++ % 100 == 0) quietest[second] = 1e9f
            quietest[second] = min(quietest[second], smooth)
            // shortcut: a voice held for 4 s without a gap counts as noise, upgrade together with the denoiser.
            floor = min(min(quietest[0], quietest[1]), min(quietest[2], quietest[3]))
        }
        val awakeAndLoud = blocks > 30 && rms > 60
        if (awakeAndLoud && smooth > 3 * floor) {
            speech = if (speech == 0f) rms else speech + (rms - speech) * (if (rms > speech) 0.1f else 0.02f)
            gain += (min(MAX_GAIN, TARGET / speech) - gain) * 0.05f
        }
        // One loud block is enough to open up, or the first sounds of a word get lost.
        if (awakeAndLoud && max(rms, smooth) > 3 * floor) sinceSpeech = 0 else sinceSpeech++
        val want = if (sinceSpeech > 12) gain * PAUSE else gain
        val cap = PEAK / peak
        val from = min(used, cap)
        val to = min(used + (want - used) * (if (want > used) 0.8f else 0.3f), cap)
        for (i in b.indices) b[i] *= from + (to - from) * i / b.size
        used = to
    }

    private companion object {
        const val TARGET = 3277f // -20 dB
        const val MAX_GAIN = 5.6f // +15 dB
        const val PEAK = 29000f // -1 dB
        const val PAUSE = 0.3f // -10 dB between words, so the gain does not lift the hiss
    }
}
