package app.voxilume.control

import app.voxilume.engine.EXPOSED
import app.voxilume.engine.EngineState
import app.voxilume.engine.EngineState.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicGuardTest {
    private var inCall = true
    private var on = true
    private var phoneMuted = false
    private var saved = false
    private val order = mutableListOf<String>()

    private fun guard() = MicGuard(
        saved, { inCall }, { on },
        save = { saved = it; order += "save $it" },
        setMute = { phoneMuted = it; order += "mute $it" },
    )

    private fun engineDiedIn(state: EngineState) = guard().apply { onState(state); onEngineLost() }

    private fun assertUndone(guard: MicGuard) {
        assertFalse("phone still muted", phoneMuted)
        assertFalse("flag still saved", saved)
        assertFalse(guard.muted)
    }

    @Test fun `engine dies in a changed call - mic is muted`() {
        for (state in listOf(CONNECTING, CALL_CHANGED)) {
            phoneMuted = false; saved = false
            assertTrue(engineDiedIn(state).muted)
            assertTrue(phoneMuted)
            assertTrue(saved)
        }
    }

    @Test fun `the next good engine state unmutes`() {
        for (state in listOf(CONNECTING, CALL_CHANGED, CALL_NORMAL, READY)) {
            val guard = engineDiedIn(CALL_CHANGED)
            guard.onState(state)
            assertUndone(guard)
        }
    }

    @Test fun `a new engine unmutes only once the call app has left the real mic`() {
        val guard = engineDiedIn(CALL_CHANGED)
        guard.onState(CONNECTING, EXPOSED)
        assertTrue(phoneMuted)
        guard.onState(CONNECTING, "")
        assertUndone(guard)
    }

    @Test fun `a new engine in PROBLEM does not unmute`() {
        engineDiedIn(CALL_CHANGED).onState(PROBLEM)
        assertTrue(phoneMuted)
    }

    @Test fun `the end of the call unmutes`() {
        val guard = engineDiedIn(CALL_CHANGED)
        guard.onCallMode()
        assertTrue("still in the call", phoneMuted)
        inCall = false
        guard.onCallMode()
        assertUndone(guard)
    }

    @Test fun `use my real voice unmutes`() {
        val guard = engineDiedIn(CALL_CHANGED)
        on = false
        guard.unmute()
        assertUndone(guard)
    }

    @Test fun `engine dies with the voice off - no mute`() {
        engineDiedIn(CALL_NORMAL)
        assertFalse(phoneMuted)
        on = false // switched off, but the engine died before it could say so
        engineDiedIn(CALL_CHANGED)
        assertEquals("not even for a moment: some call apps stop recording then", emptyList<String>(), order)
    }

    @Test fun `engine dies outside a call - no mute`() {
        for (state in listOf(READY, PREVIEW_RECORDING, PREVIEW_PLAYING)) engineDiedIn(state)
        assertFalse(phoneMuted)
    }

    @Test fun `call ended just before the engine died - not left muted`() {
        inCall = false
        assertUndone(engineDiedIn(CALL_CHANGED))
    }

    @Test fun `engine dies in PROBLEM - its mute is taken over and undone`() {
        phoneMuted = true // by the engine
        val guard = engineDiedIn(PROBLEM)
        assertTrue(phoneMuted)
        inCall = false
        guard.onCallMode()
        assertUndone(guard)
    }

    @Test fun `real voice in PROBLEM unmutes even if the engine does not`() {
        phoneMuted = true // by the engine
        val guard = guard().apply { onState(PROBLEM) }
        guard.unmute()
        assertUndone(guard)
    }

    @Test fun `while the engine lives in PROBLEM a short mode change does not unmute`() {
        phoneMuted = true // by the engine
        val guard = guard().apply { onState(PROBLEM) }
        inCall = false
        guard.onCallMode()
        assertTrue(phoneMuted)
    }

    @Test fun `restarted app undoes a saved mute at once when no call is on`() {
        saved = true; phoneMuted = true; inCall = false
        assertUndone(guard())
    }

    @Test fun `restarted app undoes a saved mute at once when the voice is off`() {
        saved = true; phoneMuted = true; on = false
        assertUndone(guard())
    }

    @Test fun `restarted app in the same call undoes it on every path`() {
        val paths = listOf<(MicGuard) -> Unit>(
            { it.onState(CONNECTING) }, { it.unmute() }, { inCall = false; it.onCallMode() },
        )
        for (path in paths) {
            saved = true; phoneMuted = true; inCall = true
            val guard = guard()
            assertTrue(phoneMuted)
            path(guard)
            assertUndone(guard)
        }
    }

    @Test fun `the flag is saved before muting and cleared after unmuting`() {
        engineDiedIn(CALL_CHANGED).unmute()
        assertEquals(listOf("save true", "mute true", "mute false", "save false"), order)
    }

    @Test fun `a mute that is not ours is left alone`() {
        phoneMuted = true
        val guard = guard()
        for (state in listOf(READY, CALL_NORMAL, CONNECTING, CALL_CHANGED)) guard.onState(state)
        inCall = false
        guard.onCallMode()
        guard.unmute()
        assertTrue(phoneMuted)
    }
}
