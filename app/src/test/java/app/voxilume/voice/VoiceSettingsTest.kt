package app.voxilume.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSettingsTest {
    @Test fun `survives the trip to the engine`() {
        for (p in BUILT_IN) assertEquals(p.voice, VoiceSettings.from(p.voice.toArray()))
    }

    @Test fun `wrong size gives the plain voice`() = assertEquals(VoiceSettings(), VoiceSettings.from(floatArrayOf()))

    @Test fun `out of range and NaN are repaired`() =
        assertEquals(VoiceSettings(volume = 2f), VoiceSettings(pitch = Float.NaN, volume = 9f).safe())
}
