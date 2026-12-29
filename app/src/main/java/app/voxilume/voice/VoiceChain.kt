package app.voxilume.voice

/**
 * The whole voice change: clean, level, change. One audio thread calls [process]; any thread may set [settings].
 * Give it the [usual] of an earlier chain, so it knows the speaker from the first word.
 */
class VoiceChain(usual: Float = 0f) {
    @Volatile var settings = VoiceSettings()
        set(value) { field = value.safe() }

    val delayMs = (Denoiser.DELAY + PitchShifter.DELAY) * 1000 / RATE

    private val rumble = Biquad(60f, high = true)
    private val denoiser = Denoiser()
    private val leveler = Leveler()
    private val shifter = PitchShifter(usual)
    val usual get() = shifter.usual
    private val effects = Effects()
    private val x = FloatArray(BLOCK)

    /** Changes [BLOCK] samples in place. */
    fun process(block: ShortArray) {
        val v = settings
        for (i in x.indices) x[i] = rumble.next(block[i].toFloat())
        denoiser.process(x)
        leveler.process(x)
        shifter.process(x, v)
        effects.process(x, v)
        for (i in x.indices) block[i] = x[i].toInt().toShort()
    }
}
