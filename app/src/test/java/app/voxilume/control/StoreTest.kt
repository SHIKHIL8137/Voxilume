package app.voxilume.control

import app.voxilume.voice.BUILT_IN
import app.voxilume.voice.Preset
import app.voxilume.voice.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreTest {
    private val mine = VoiceSettings(pitch = -3.5f, tone = 1f, robot = 0.25f, volume = 1.4f, radio = true, bright = -2f, breath = 0.3f, lively = 1.2f, shake = 0.1f, aim = 205f)

    @Test fun `everything survives saving`() {
        val saved = Saved(
            on = true, voice = mine, apps = setOf("com.whatsapp", "com.snapchat.android"), look = Look.DARK, popup = false, welcomed = true,
            mine = listOf(Preset("My voice, 2 = \"new\" | ü 😀", mine), Preset("Plain", VoiceSettings())),
        )
        assertEquals(saved, decode(saved.encode()))
        assertEquals(Saved(), decode(Saved().encode()))
        assertEquals(Saved(apps = emptySet()), decode(Saved(apps = emptySet()).encode()))
    }

    @Test fun `damaged or missing text gives the defaults`() {
        val good = Saved(on = true, voice = mine, mine = listOf(Preset("A", mine))).encode()
        val damaged = listOf(
            null, "", "hello", "on yes", "on true", "voice 1,2,3,4,0,0,0,1,0,0", "on true\nvoice 1,2,3", "on true\nvoice a,b,c,d,e,f,g,h,i,j",
            good.take(12), good.replace("mine -3.5", "mine x"),
        )
        for (text in damaged) assertEquals("for: $text", Saved(), decode(text))
    }

    @Test fun `an update keeps what version 1_0 saved`() {
        val old = "on true\nvoice -4.0,-2.0,0.0,1.0,0.0\napp com.instagram.android\nmine -6.0,0.0,0.0,1.0,1.0 Old man"
        val expected = Saved(
            on = true, voice = VoiceSettings(pitch = -4f, tone = -2f), apps = setOf("com.instagram.android"),
            mine = listOf(Preset("Old man", VoiceSettings(pitch = -6f, radio = true))),
        )
        assertEquals(expected, decode(old))
    }

    @Test fun `values out of range are repaired`() =
        assertEquals(VoiceSettings(pitch = 12f), decode("on true\nvoice 99,NaN,0,1,0,0,0,1,0,0").voice)

    @Test fun `blank and used names are refused`() {
        val saved = Saved().withPreset("Mine")!!
        for (name in listOf("", "  \n ", "Mine", "mINE", " Mine ", BUILT_IN[0].name, BUILT_IN[0].name.lowercase())) {
            assertNull("for: '$name'", saved.withPreset(name))
        }
    }

    @Test fun `a new voice keeps the current sliders and a tidy name`() {
        val saved = Saved(voice = mine).withPreset("  My\nnew   voice ")!!
        assertEquals(listOf(Preset("My new voice", mine)), saved.mine)
        assertEquals(saved, decode(saved.encode()))
    }

    @Test fun `saved voices without a name or with the same name are dropped`() {
        val text = Saved().encode() + "\nmine 1,0,0,1,0,0,0,1,0,0 A\nmine 2,0,0,1,0,0,0,1,0,0 a\nmine 3,0,0,1,0,0,0,1,0,0  "
        assertEquals(listOf(Preset("A", VoiceSettings(pitch = 1f))), decode(text).mine)
    }
}
