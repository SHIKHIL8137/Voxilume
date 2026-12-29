package app.voxilume.engine

/** Detail with CONNECTING: the call app still records from the real mic, so a mute has to stay. */
const val EXPOSED = "exposed"

/** Details with READY: there is a test recording to play, or nobody was heard on it. */
const val RECORDED = "recorded"
const val UNHEARD = "unheard"

/** What the owner can do with the test recording. */
enum class Test { RECORD, PLAY, STOP, FORGET }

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
