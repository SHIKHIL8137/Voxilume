package app.voxilume.voice

const val RATE = 16000
const val BLOCK = 160

data class VoiceSettings(
    /** Semitones, -12..12. */
    val pitch: Float = 0f,
    /** Semitones, -6..6. Negative is thicker. */
    val tone: Float = 0f,
    /** 0..1 */
    val robot: Float = 0f,
    /** 0..2 */
    val volume: Float = 1f,
    val radio: Boolean = false,
    /** Decibels above 2.5 kHz, -6..6. Young voices are brighter, old ones duller. */
    val bright: Float = 0f,
    /** Air in the voice, 0..1 */
    val breath: Float = 0f,
    /** How much the pitch moves while speaking, 0..2. 1 is as spoken. */
    val lively: Float = 1f,
    /** The tremble of an old voice, 0..1 */
    val shake: Float = 0f,
    /** Usual pitch in Hz to bring any speaker to, with a tone to match; [pitch] and [tone] then come on top. 0 for none. */
    val aim: Float = 0f,
) {
    fun safe() = VoiceSettings(
        pitch.within(-12f, 12f, 0f), tone.within(-6f, 6f, 0f), robot.within(0f, 1f, 0f), volume.within(0f, 2f, 1f), radio,
        bright.within(-6f, 6f, 0f), breath.within(0f, 1f, 0f), lively.within(0f, 2f, 1f), shake.within(0f, 1f, 0f),
        aim.within(0f, 400f, 0f),
    )

    fun toArray() = floatArrayOf(pitch, tone, robot, volume, if (radio) 1f else 0f, bright, breath, lively, shake, aim)

    companion object {
        fun from(a: FloatArray) =
            if (a.size == 10) VoiceSettings(a[0], a[1], a[2], a[3], a[4] > 0.5f, a[5], a[6], a[7], a[8], a[9]).safe() else VoiceSettings()

        private fun Float.within(min: Float, max: Float, default: Float) = if (isNaN()) default else coerceIn(min, max)
    }
}

data class Preset(val name: String, val voice: VoiceSettings)

/**
 * All but the last two are people. Those with an aim come out alike for every speaker, the others stay close to the speaker's own voice.
 */
val BUILT_IN = listOf(
    Preset("Younger", VoiceSettings(pitch = 3f, tone = 1.5f, bright = 2f, lively = 1.2f)),
    Preset("Woman", VoiceSettings(aim = 205f, bright = 1.5f, breath = 0.2f, lively = 1.1f)),
    Preset("Man", VoiceSettings(aim = 110f, lively = 0.9f)),
    Preset("Young woman", VoiceSettings(aim = 230f, bright = 1f, breath = 0.1f, lively = 1.2f)),
    Preset("Young man", VoiceSettings(aim = 135f, bright = 1.5f, lively = 1.15f)),
    Preset("Child", VoiceSettings(aim = 265f, tone = 1f, breath = 0.1f, lively = 1.2f)),
    Preset("Baby", VoiceSettings(aim = 320f, tone = 2f, breath = 0.15f, lively = 1.3f)),
    Preset("Old woman", VoiceSettings(aim = 180f, tone = -0.5f, bright = -3f, breath = 0.3f, lively = 0.85f, shake = 0.5f)),
    Preset("Older", VoiceSettings(pitch = -1f, tone = -1f, bright = -4f, breath = 0.35f, lively = 0.8f, shake = 0.6f)),
    Preset("Soft", VoiceSettings(pitch = 1f, tone = 0.5f, bright = -2f, breath = 0.45f, lively = 0.9f)),
    Preset("Deep", VoiceSettings(aim = 85f, tone = -1f, bright = -1f)),
    Preset("Robot", VoiceSettings(robot = 1f)),
    Preset("Radio", VoiceSettings(radio = true)),
)
