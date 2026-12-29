package app.voxilume.control

import android.content.Context
import androidx.annotation.StringRes
import app.voxilume.R
import app.voxilume.engine.EngineState

data class UiState(
    val saved: Saved = Saved(),
    val needs: List<Need> = emptyList(),
    /** Null: not connected. */
    val engine: EngineState? = null,
    /** Not connected yet, but on its way. */
    val starting: Boolean = false,
    /** Between "Start" in the pairing step and the end of it. */
    val pairing: Boolean = false,
    val callApp: String? = null,
    /** The call is in an app the owner chose, so the switch has an effect on it. */
    val chosenCall: Boolean = false,
    /** A short reason code from the engine. */
    val detail: String = "",
    /** The mic is muted because the engine died or has a problem. */
    val muted: Boolean = false,
)

/** What the app, the notification and the tile say. [short] is for the tile. */
enum class Status(@StringRes val text: Int, @StringRes val short: Int) {
    SETUP(R.string.status_setup, R.string.short_setup),
    STARTING(R.string.status_starting, R.string.short_starting),
    OFFLINE(R.string.status_offline, R.string.short_offline),
    READY(R.string.status_ready, R.string.short_ready),
    CALL_NORMAL(R.string.status_call_normal, R.string.short_call_normal),
    CONNECTING(R.string.status_connecting, R.string.short_connecting),
    CALL_CHANGED(R.string.status_call_changed, R.string.short_call_changed),
    PROBLEM(R.string.status_problem, R.string.short_problem),
    PREVIEW_RECORDING(R.string.status_recording, R.string.short_recording),
    PREVIEW_PLAYING(R.string.status_playing, R.string.short_playing),
}

val UiState.status: Status
    get() = when (engine) {
        null -> when {
            muted -> Status.PROBLEM
            needs.any { it in ENGINE_NEEDS } -> Status.SETUP
            starting -> Status.STARTING
            else -> Status.OFFLINE
        }
        EngineState.READY -> Status.READY
        EngineState.CALL_NORMAL -> Status.CALL_NORMAL
        EngineState.CONNECTING -> Status.CONNECTING
        EngineState.CALL_CHANGED -> Status.CALL_CHANGED
        EngineState.PROBLEM -> Status.PROBLEM
        EngineState.PREVIEW_RECORDING -> Status.PREVIEW_RECORDING
        EngineState.PREVIEW_PLAYING -> Status.PREVIEW_PLAYING
    }

val IN_CALL = setOf(EngineState.CALL_NORMAL, EngineState.CONNECTING, EngineState.CALL_CHANGED, EngineState.PROBLEM)

/** Only where the switch has an effect, or where the owner has to know that nobody hears them. */
val UiState.wantsPopup get() = saved.popup && (chosenCall && engine in IN_CALL || status == Status.PROBLEM)

fun UiState.statusText(context: Context): String =
    context.getString(status.text, callApp ?: context.getString(R.string.some_app))
