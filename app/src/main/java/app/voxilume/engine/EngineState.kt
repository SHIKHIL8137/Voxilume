package app.voxilume.engine

/** Detail with CONNECTING: the call app still records from the real mic, so a mute has to stay. */
const val EXPOSED = "exposed"

enum class EngineState {
    READY,
    CALL_NORMAL,

    /** Our route is already playing, so the call app can no longer fall back to the real mic. */
    CONNECTING,
    CALL_CHANGED,
    PROBLEM,
    PREVIEW_RECORDING,
    PREVIEW_PLAYING,
}
