package app.voxilume.engine;

oneway interface IEngineListener {
    /** state is an EngineState ordinal; uid is the calling app, 0 for none; detail is a short reason code. */
    void onState(int state, int uid, String detail);
}
