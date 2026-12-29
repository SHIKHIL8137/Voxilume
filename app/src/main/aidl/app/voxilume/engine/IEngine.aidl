package app.voxilume.engine;

import app.voxilume.engine.IEngineListener;

interface IEngine {
    /** Shizuku calls this number to end the process. */
    void destroy() = 16777114;
    /** Everything the engine needs. Safe to repeat; takes effect at once, also in a call. */
    void configure(in int[] uids, boolean on, in float[] voice) = 1;
    /** Answers at once with the current state. */
    void listen(IEngineListener listener) = 2;
    /** Leave PROBLEM and try again. */
    void retry() = 3;
    /** True: record 5 seconds, then play them through the voice chain again and again. False: stop that. */
    void preview(boolean on) = 4;
}
