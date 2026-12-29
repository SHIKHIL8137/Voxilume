package app.voxilume.control

import android.content.SharedPreferences
import android.media.AudioManager
import androidx.core.content.edit
import app.voxilume.engine.EXPOSED
import app.voxilume.engine.EngineState
import app.voxilume.engine.EngineState.*

/**
 * When the engine dies in a call with the changed voice, Android gives the call app the real mic back.
 * This mutes the phone's mic until the engine is back, the call ends or the owner wants their real voice.
 * Called from several threads.
 */
class MicGuard(
    muted: Boolean,
    private val inCall: () -> Boolean,
    private val on: () -> Boolean,
    private val save: (Boolean) -> Unit,
    private val setMute: (Boolean) -> Unit,
) {
    /** The mic is muted by us, or by the engine for its PROBLEM state. */
    @Volatile var muted = muted
        private set

    /** Null while there is no engine. */
    private var last: EngineState? = null

    init {
        onCallMode()
    }

    @Synchronized fun onState(state: EngineState, detail: String = "") {
        last = state
        when (state) {
            // The engine has muted the mic. Remember it, in case neither of us lives long enough to undo it.
            PROBLEM -> claim()
            CONNECTING -> if (detail != EXPOSED) unmute()
            CALL_CHANGED, CALL_NORMAL, READY -> unmute()
            PREVIEW_RECORDING, PREVIEW_PLAYING -> {}
        }
    }

    @Synchronized fun onEngineLost() {
        val changed = last == CONNECTING || last == CALL_CHANGED || last == PROBLEM
        last = null
        if (changed && on()) {
            claim()
            setMute(true)
            onCallMode() // the call may have ended just before, and then nobody would tell us again
        }
    }

    /** The phone entered or left call mode. A living engine undoes its own mute, so this is only for a lost one. */
    @Synchronized fun onCallMode() {
        if (last == null && !(inCall() && on())) unmute()
    }

    @Synchronized fun unmute() {
        if (!muted) return
        setMute(false)
        muted = false
        save(false)
    }

    /** Saved before muting: if we are killed in between, the next start still undoes it. */
    private fun claim() {
        if (muted) return
        muted = true
        save(true)
    }
}

private const val MUTED = "muted"

fun micGuard(audio: AudioManager, prefs: SharedPreferences, on: () -> Boolean) = MicGuard(
    muted = prefs.getBoolean(MUTED, false),
    // A second call that rings takes over the mode while the first one goes on.
    inCall = { audio.mode == AudioManager.MODE_IN_COMMUNICATION || audio.mode == AudioManager.MODE_RINGTONE },
    on = on,
    save = { prefs.edit(commit = true) { putBoolean(MUTED, it) } },
    setMute = { audio.isMicrophoneMute = it },
)
