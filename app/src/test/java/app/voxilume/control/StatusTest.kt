package app.voxilume.control

import app.voxilume.engine.EngineState
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusTest {
    private val needs = listOf(emptyList(), listOf(Need.ALLOW_ALERTS), listOf(Need.START_SHIZUKU))

    @Test fun `changed voice is claimed only when the engine says so`() {
        for (engine in EngineState.entries + null) for (muted in listOf(true, false)) for (need in needs) for (on in listOf(true, false)) {
            val ui = UiState(Saved(on = on), need, engine, muted = muted)
            assertEquals("$ui", engine == EngineState.CALL_CHANGED, ui.status == Status.CALL_CHANGED)
        }
    }

    @Test fun `without an engine it says what is wrong`() {
        assertEquals(Status.PROBLEM, UiState(needs = listOf(Need.START_SHIZUKU), muted = true).status)
        assertEquals(Status.SETUP, UiState(needs = listOf(Need.START_SHIZUKU)).status)
        assertEquals(Status.OFFLINE, UiState(needs = listOf(Need.ALLOW_ALERTS)).status)
        assertEquals(Status.OFFLINE, UiState().status)
        assertEquals(Status.STARTING, UiState(starting = true).status)
        assertEquals(Status.PROBLEM, UiState(starting = true, muted = true).status)
    }

    @Test fun `the pop-up shows only in calls it can change, and always when nobody hears the owner`() {
        for (engine in EngineState.entries + null) for (chosen in listOf(true, false)) for (muted in listOf(true, false)) {
            val ui = UiState(engine = engine, chosenCall = chosen, muted = muted)
            val problem = engine == EngineState.PROBLEM || engine == null && muted
            assertEquals("$ui", problem || chosen && engine in IN_CALL, ui.wantsPopup)
            assertEquals("$ui", false, ui.copy(saved = Saved(popup = false)).wantsPopup)
        }
        assertEquals(false, UiState(engine = EngineState.READY, chosenCall = true).wantsPopup)
        assertEquals(false, UiState(engine = EngineState.PREVIEW_PLAYING, chosenCall = true).wantsPopup)
    }
}
