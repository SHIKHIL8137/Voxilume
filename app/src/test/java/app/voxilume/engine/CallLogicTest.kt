package app.voxilume.engine

import app.voxilume.engine.Act.HANDOVER
import app.voxilume.engine.Act.MUTE
import app.voxilume.engine.Act.RELEASE
import app.voxilume.engine.Act.TAKE
import app.voxilume.engine.Act.UNMUTE
import app.voxilume.engine.EngineState.CALL_CHANGED
import app.voxilume.engine.EngineState.CALL_NORMAL
import app.voxilume.engine.EngineState.CONNECTING
import app.voxilume.engine.EngineState.PROBLEM
import app.voxilume.engine.EngineState.READY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLogicTest {
    private var logic = CallLogic()
    private var now = 10_000L

    /** One look at the phone, [after] ms later. By default a healthy call with the changed voice on. */
    private fun step(
        after: Long = 20, inCall: Boolean = true, on: Boolean = true, recording: Boolean = true, ours: Boolean = true,
        routeUp: Boolean = true, micDead: Boolean = false,
    ): List<Act> {
        now += after
        return logic.step(Seen(now, inCall, on, recording, ours, routeUp, micDead))
    }

    private fun connected() {
        assertEquals(listOf(TAKE), step(recording = false, ours = false, routeUp = false))
        step()
        assertEquals(CALL_CHANGED, logic.state)
    }

    /** From a healthy call until the engine gives up. Returns the times of the handovers. */
    private fun intoProblem(): List<Long> {
        val handovers = mutableListOf<Long>()
        repeat(500) {
            val acts = step(ours = false)
            if (acts == listOf(HANDOVER)) handovers += now
            if (acts == listOf(MUTE)) return handovers
        }
        throw AssertionError("never gave up")
    }

    private fun assertNothing(acts: List<Act>) = assertEquals(emptyList<Act>(), acts)

    @Test fun `call start takes the route, then connects, then is changed`() {
        assertEquals(listOf(TAKE), step(recording = false, ours = false, routeUp = false))
        assertEquals("the real mic is still in use", CALL_NORMAL, logic.state)
        assertNothing(step(recording = false, ours = false))
        assertEquals(CONNECTING, logic.state)
        assertNothing(step())
        assertEquals(CALL_CHANGED, logic.state)
    }

    @Test fun `the app is told nothing while a wanted route is not playing yet`() {
        step(recording = false, ours = false, routeUp = false)
        assertFalse(logic.mayTell(null))
        step(ours = false, routeUp = false)
        assertFalse(logic.mayTell(READY))
        step(ours = false)
        assertTrue(logic.mayTell(READY))
        step(on = false)
        assertTrue("off is worth telling", logic.mayTell(READY))
    }

    @Test fun `a changed voice that lost its route is not claimed any longer`() {
        connected()
        repeat(7) { step(ours = false, routeUp = false) }
        assertEquals(CALL_NORMAL, logic.state)
        assertTrue(logic.mayTell(CALL_CHANGED))
        assertTrue(logic.mayTell(CONNECTING))
    }

    @Test fun `exposed only while the app records from somewhere else`() {
        connected()
        assertFalse(logic.exposed)
        step(ours = false)
        assertTrue(logic.exposed)
        step(recording = false, ours = false)
        assertFalse(logic.exposed)
    }

    @Test fun `off during the call gives the real mic back, on takes it again`() {
        connected()
        assertEquals(listOf(RELEASE), step(on = false))
        assertEquals(CALL_NORMAL, logic.state)
        assertNothing(step(on = false, ours = false, routeUp = false))
        assertEquals(listOf(TAKE), step(ours = false, routeUp = false))
    }

    @Test fun `a short glitch is ignored, a real loss is repaired and never shown as changed`() {
        connected()
        step(ours = false)
        assertNothing(step(after = 90, ours = false))
        assertEquals(CALL_CHANGED, logic.state)
        assertEquals(listOf(HANDOVER), step(after = 30, ours = false))
        assertEquals(CONNECTING, logic.state)
        assertNothing(step())
        assertEquals(CALL_CHANGED, logic.state)
    }

    @Test fun `never two handovers within a second, but the loss is shown at once`() {
        connected()
        step(ours = false)
        assertEquals(listOf(HANDOVER), step(after = 120, ours = false))
        val first = now
        step(after = 200)
        while (now - first < 980) {
            assertNothing(step(ours = false))
            if (now - first > 340) assertEquals(CONNECTING, logic.state)
        }
        assertEquals(listOf(HANDOVER), step(ours = false))
    }

    @Test fun `taking over in the middle of a call gets a second before the first repair`() {
        step(on = false, ours = false, routeUp = false)
        assertEquals(listOf(TAKE), step(ours = false, routeUp = false))
        val taken = now
        while (now - taken < 980) assertNothing(step(ours = false))
        assertEquals(CONNECTING, logic.state)
        assertEquals(listOf(HANDOVER), step(ours = false))
    }

    @Test fun `the app's own mute button is not a fault`() {
        connected()
        repeat(3000) { assertNothing(step(recording = false, ours = false)) }
        assertEquals(CALL_CHANGED, logic.state)
        assertNothing(step())
    }

    @Test fun `two handovers without success mute the mic, about 2 seconds after the loss`() {
        connected()
        val lost = now
        val handovers = intoProblem()
        assertEquals(2, handovers.size)
        assertTrue("${now - lost} ms", now - lost <= 2300)
        assertEquals(PROBLEM, logic.state)
        assertNothing(step(after = 60_000, ours = false))
        assertEquals(PROBLEM, logic.state)
    }

    @Test fun `success between handovers starts the count again`() {
        connected()
        repeat(6) {
            step(after = 3000, ours = false)
            assertEquals(listOf(HANDOVER), step(after = 120, ours = false))
            assertNothing(step())
        }
        assertEquals(CALL_CHANGED, logic.state)
    }

    @Test fun `every way out of a problem unmutes`() {
        connected()
        intoProblem()
        assertEquals(listOf(UNMUTE, RELEASE), step(on = false, ours = false))
        assertEquals(CALL_NORMAL, logic.state)

        logic = CallLogic()
        connected()
        intoProblem()
        assertEquals(listOf(UNMUTE, RELEASE), step(inCall = false, ours = false))
        assertEquals(READY, logic.state)
        assertNothing(step(inCall = false, ours = false, routeUp = false))
    }

    @Test fun `retry unmutes only once the app is on the new route`() {
        connected()
        intoProblem()
        logic.retry()
        assertEquals(listOf(HANDOVER), step(ours = false))
        assertEquals(PROBLEM, logic.state)
        assertNothing(step(ours = false, routeUp = false))
        assertNothing(step(ours = false))
        assertEquals("still on the real mic", PROBLEM, logic.state)
        assertEquals(listOf(UNMUTE), step())
        assertEquals(CONNECTING, logic.state)
        assertNothing(step())
        assertEquals(CALL_CHANGED, logic.state)
        assertEquals("already unmuted", listOf(RELEASE), step(inCall = false))
    }

    @Test fun `retry also unmutes for an app that stops recording while muted, or it would never start again`() {
        connected()
        intoProblem()
        logic.retry()
        assertEquals(listOf(HANDOVER), step(recording = false, ours = false))
        assertEquals(listOf(UNMUTE), step(recording = false, ours = false))
    }

    @Test fun `a retry the app never follows stays muted all the time`() {
        connected()
        intoProblem()
        logic.retry()
        repeat(500) {
            assertFalse(UNMUTE in step(ours = false))
            assertEquals(PROBLEM, logic.state)
        }
    }

    @Test fun `a retry whose routes all fail stays muted and can still be left`() {
        connected()
        intoProblem()
        logic.retry()
        var handovers = 0
        repeat(500) { if (step(ours = false, routeUp = false) == listOf(HANDOVER)) handovers++ }
        assertEquals(2, handovers)
        assertEquals(PROBLEM, logic.state)
        assertEquals(listOf(UNMUTE, RELEASE), step(on = false, ours = false, routeUp = false))
    }

    @Test fun `a route that cannot be built is tried again and never called connecting`() {
        step(recording = false, ours = false, routeUp = false)
        var handovers = 0
        repeat(500) {
            if (step(recording = false, ours = false, routeUp = false) == listOf(HANDOVER)) handovers++
            if (logic.state != PROBLEM) assertEquals(CALL_NORMAL, logic.state)
        }
        assertEquals(2, handovers)
        assertEquals(PROBLEM, logic.state)
    }

    @Test fun `our own mic dead is a problem, and retry leaves it`() {
        connected()
        assertEquals(listOf(MUTE), step(micDead = true))
        assertEquals(PROBLEM, logic.state)
        logic.retry()
        assertEquals(listOf(HANDOVER), step(micDead = true))
        assertEquals(listOf(UNMUTE), step())
    }

    @Test fun `retry in a healthy call replaces the route and has to be confirmed again`() {
        connected()
        logic.retry()
        assertEquals(listOf(HANDOVER), step())
        assertEquals(CONNECTING, logic.state)
        step()
        assertEquals(CALL_CHANGED, logic.state)
    }

    @Test fun `outside calls nothing is held, even when on`() {
        logic.retry()
        repeat(100) { assertNothing(step(inCall = false, recording = false, ours = false, routeUp = false)) }
        assertEquals(READY, logic.state)
        connected()
        assertEquals(listOf(RELEASE), step(inCall = false, recording = false))
        assertEquals(READY, logic.state)
    }

    @Test fun `a mute left by an engine that was killed is undone`() {
        logic = CallLogic(muted = true)
        assertEquals(listOf(UNMUTE), step(inCall = false, recording = false, ours = false, routeUp = false))

        logic = CallLogic(muted = true)
        assertEquals(listOf(TAKE), step(recording = false, ours = false, routeUp = false))
        assertEquals(listOf(UNMUTE), step(recording = false, ours = false))
    }
}
