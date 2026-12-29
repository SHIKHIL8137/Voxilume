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

/** One look at the phone. Times are in milliseconds. */
data class Seen(
    val now: Long,
    val inCall: Boolean,
    /** The changed voice is wanted in this call. */
    val on: Boolean,
    val appRecording: Boolean,
    /** The call app records from our route and nothing else. */
    val ours: Boolean,
    val routeUp: Boolean,
    /** Every setting for our own mic was tried and none gives sound. */
    val micDead: Boolean = false,
)

enum class Act { TAKE, RELEASE, HANDOVER, MUTE, UNMUTE }

/** Decides what to do in a call. Carry out the acts in order, then look again at once: the state is only settled when no acts come back. */
class CallLogic(private var muted: Boolean = false) {
    var state = READY
        private set

    private var held = false

    /** The call app records, but not from our route: the other person would hear the real voice, unless the mic is muted. */
    var exposed = false
        private set

    /**
     * False while the changed voice is wanted but no route plays yet: "normal voice" would then end a mute that protects the owner.
     * An app that was [last] told that our voice is on its way has no mute left, and has to hear that it is gone.
     */
    fun mayTell(last: EngineState?) = !(held && state == CALL_NORMAL) || last == CALL_CHANGED || last == CONNECTING

    private var again = false
    private var stuck = false
    private var repairs = 0
    private var lostAt: Long? = null
    private var repairedAt: Long? = null

    /** Set until the call app is on our route for the first time: moving over in the middle of a call takes about half a second. */
    private var takenAt: Long? = null

    /** Leaves PROBLEM. In a healthy call it replaces the route, which then has to be confirmed again. */
    fun retry() {
        again = held
    }

    fun step(s: Seen): List<Act> {
        exposed = s.appRecording && !s.ours
        if (!s.inCall || !s.on) return leave(if (s.inCall) CALL_NORMAL else READY)
        if (!held) {
            held = true
            takenAt = s.now
            state = if (muted) PROBLEM else CALL_NORMAL
            return listOf(TAKE)
        }
        if (again) {
            again = false
            stuck = false
            repairs = 0
            lostAt = null
            if (!muted) state = CONNECTING
            return repair(s.now)
        }
        if (stuck) return emptyList()
        if (muted && s.routeUp && !exposed) {
            muted = false
            state = CONNECTING
            return listOf(UNMUTE)
        }

        // An app that stops recording has only used its own mute button.
        val lost = !s.ours && (s.appRecording || !s.routeUp)
        lostAt = if (lost) lostAt ?: s.now else null
        val lostLong = lostAt.let { it != null && s.now - it >= GLITCH_MS }

        if (s.ours) {
            repairs = 0
            takenAt = null
        }
        state = when {
            muted -> PROBLEM
            s.ours -> CALL_CHANGED
            state == CALL_CHANGED && !lostLong -> CALL_CHANGED
            s.routeUp -> CONNECTING
            else -> CALL_NORMAL
        }

        if (s.micDead) return giveUp()
        if (!lostLong || recent(repairedAt, s.now) || s.routeUp && recent(takenAt, s.now)) return emptyList()
        return if (repairs == MAX_REPAIRS) giveUp() else repair(s.now)
    }

    private fun recent(time: Long?, now: Long) = time != null && now - time < SETTLE_MS

    private fun repair(now: Long): List<Act> {
        repairs++
        repairedAt = now
        return listOf(HANDOVER)
    }

    private fun giveUp(): List<Act> {
        stuck = true
        state = PROBLEM
        if (muted) return emptyList()
        muted = true
        return listOf(MUTE)
    }

    private fun leave(next: EngineState): List<Act> {
        val acts = listOfNotNull(UNMUTE.takeIf { muted }, RELEASE.takeIf { held })
        state = next
        muted = false
        held = false
        again = false
        stuck = false
        repairs = 0
        lostAt = null
        repairedAt = null
        takenAt = null
        return acts
    }

    private companion object {
        /** Single wrong readings happen, and Android itself needs a moment when the user taps Speaker. */
        const val GLITCH_MS = 100
        /** Real calls came back within 0.7 s of a repair. Longer would let the real voice be heard longer when repairs fail. */
        const val SETTLE_MS = 1000
        const val MAX_REPAIRS = 2
    }
}
