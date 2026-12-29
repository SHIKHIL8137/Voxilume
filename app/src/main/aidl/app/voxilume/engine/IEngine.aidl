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
    /** what is a Test ordinal. Once there is a recording, every new voice given to configure plays it too. */
    void test(int what) = 4;
}
