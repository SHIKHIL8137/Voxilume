package app.voxilume.engine

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder.AudioSource
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import app.voxilume.voice.VoiceSettings
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.system.exitProcess

/** Calls flip out of call mode briefly while they connect. */
private const val CALL_GAP_MS = 1500L

/** Time for a chosen app to open its mic, before another app that records is taken for the call. */
private const val PATIENCE_MS = 3000L

/**
 * Only the app may use the engine; Shizuku, which shares our own uid, may end it. Binder's own questions stay open to all: Shizuku
 * asks for our name before it ends us, and an engine it cannot end would stay in the owner's calls after an uninstall.
 */
internal fun mayCall(code: Int, caller: Int, app: Int, own: Int) =
    caller == app || code !in IBinder.FIRST_CALL_TRANSACTION..IBinder.LAST_CALL_TRANSACTION ||
        code == IBinder.FIRST_CALL_TRANSACTION + 16777114 && caller == own

/**
 * Started by Shizuku with ADB-shell rights, and lives on when the app dies. Everything runs on one worker thread; binder calls only
 * leave work there, so the app never waits for a route.
 */
class EngineService(app: Context) : IEngine.Stub() {
    private val appUid = app.applicationInfo.uid
    private val context = try {
        shellContext()
    } catch (e: Exception) { // Shizuku would hide the reason
        Log.e(TAG, "no shell identity", e)
        throw e
    }
    private val audio = audioManager(context)

    /** Exists while the mic is muted by us. Android keeps a mute when its owner is killed, so the next engine has to know. */
    private val muteMark = File("/data/local/tmp/app.voxilume.muted")
    @Volatile private var muted = muteMark.exists()

    private val worker = Handler(HandlerThread("engine").apply { start() }.looper)
    private val lock = ReentrantLock()
    @Volatile private var closed = false
    private val tick = Runnable { lock.withLock { if (!closed) look() } }

    /** Shizuku does not end us when the app is uninstalled, and nothing with these rights may stay behind. */
    private val uninstalled = object : Runnable {
        override fun run() {
            if (context.packageManager.getPackagesForUid(appUid) == null) destroy()
            worker.postDelayed(this, 60_000)
        }
    }

    // Everything below belongs to the worker.
    private val logic = CallLogic(muted)
    private var uids: Set<Int>? = null // null until the app has said what the owner wants
    private var on = false
    private var voice = VoiceSettings()
    private var usual = 0f // the owner's pitch, kept from call to call
    private var listener: IEngineListener? = null
    private var sent: Report? = null
    private var pump: Pump? = null
    private var routeBuilt = false
    private var preview: Preview? = null
    private var lastCallMode = -CALL_GAP_MS
    private var callUid = 0
    private var callSince = 0L
    private var otherApp = false // the call belongs to an app that was not chosen

    private data class Report(val state: EngineState, val uid: Int, val detail: String)

    init {
        Runtime.getRuntime().addShutdownHook(thread(start = false) { shutDown() })
        audio.addOnModeChangedListener({ worker.post(it) }) { tick.run() }
        worker.post(tick)
        worker.postDelayed(uninstalled, 60_000)
        Log.i(TAG, "engine started, uid ${Process.myUid()}, app $appUid, mute left behind: $muted")
    }

    // ---- called by the app, and destroy by Shizuku, which has our own uid

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        val caller = getCallingUid()
        if (!mayCall(code, caller, appUid, Process.myUid())) throw SecurityException("not for uid $caller")
        return super.onTransact(code, data, reply, flags)
    }

    override fun configure(uids: IntArray?, on: Boolean, voice: FloatArray?) = work {
        val before = this.voice
        this.voice = VoiceSettings.from(voice ?: floatArrayOf())
        pump?.chain?.settings = this.voice
        preview?.let {
            it.chain.settings = this.voice
            if (this.voice != before) it.play()
        }

        val chosen = uids?.toSet().orEmpty()
        if (chosen == this.uids && on == this.on) return@work
        Log.i(TAG, "changed voice ${if (on) "on" else "off"} for $chosen")
        if (chosen != this.uids) logic.retry() // a route is made for fixed apps
        this.uids = chosen
        this.on = on
        look()
    }

    override fun listen(listener: IEngineListener?) = work {
        this.listener = listener
        try {
            listener?.asBinder()?.linkToDeath({ work { forget() } }, 0) // nobody could delete the test recording any more
        } catch (_: RemoteException) {
            forget()
        }
        sent = null
        report()
    }

    override fun retry() = work {
        if (logic.state == EngineState.PROBLEM) {
            logic.retry()
            look()
        }
    }

    override fun test(what: Int) = work {
        val free = logic.state == EngineState.READY && audio.mode == AudioManager.MODE_NORMAL
        when (Test.entries.getOrNull(what)) {
            Test.RECORD -> if (free) {
                forget()
                preview = Preview(context, audio, voice, usual) { worker.post(tick) }
            }
            Test.PLAY -> preview?.play()
            Test.STOP -> preview?.stop()
            Test.FORGET -> forget()
            null -> {}
        }
        look()
    }

    private fun forget() {
        preview?.forget()
        preview = null
    }

    override fun destroy() = exitProcess(0) // runs shutDown

    private fun work(job: () -> Unit) {
        worker.post { lock.withLock { if (!closed) job() } }
    }

    // ---- worker

    private fun look() {
        worker.removeCallbacks(tick)
        val inCall = inCall()
        if (inCall) worker.postDelayed(tick, if (on) 20 else 500) // otherwise the mode listener wakes us
        preview?.let { if (it.state == null && it.detail.isEmpty()) preview = null }
        // Until the app has told us, "off" would be a guess, and it could end a mute that protects the owner.
        if (inCall && uids == null) return

        do {
            val acts = logic.step(seen(inCall))
            acts.forEach(::act)
        } while (acts.isNotEmpty())
        // Any app may undo a mute, and the mic button of the call app does.
        if (muted && !audio.isMicrophoneMute) audio.isMicrophoneMute = true
        report()
    }

    private fun inCall(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val mode = audio.mode
        val before = now - lastCallMode < CALL_GAP_MS
        // A second call that rings takes over the mode while the first one goes on.
        if (mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE && before) lastCallMode = now
        if (mode != AudioManager.MODE_NORMAL) forget()
        return now - lastCallMode < CALL_GAP_MS
    }

    private fun seen(inCall: Boolean): Seen {
        val chosen = uids.orEmpty()
        val all = if (inCall) audio.activeRecordingConfigurations else emptyList()
        val (mine, others) = all.partition { Links.uid(it) in chosen }
        val leak = mine.firstOrNull { !Links.isOurs(it, pump?.route) }
        val now = SystemClock.elapsedRealtime()
        if (!inCall) callSince = now
        // Many apps listen in the background. One is the call if it uses the call setting, or records while no chosen app ever did.
        val other = if (callUid in chosen) null else others.firstOrNull {
            Links.uid(it) != Process.myUid() && (it.clientAudioSource == AudioSource.VOICE_COMMUNICATION || Links.uid(it) == callUid ||
                now - callSince > PATIENCE_MS && it.clientAudioSource in PLAIN_MIC)
        }
        val caller = leak ?: mine.firstOrNull() ?: other
        if (caller != null) {
            callUid = Links.uid(caller)
            otherApp = mine.isEmpty()
        }
        if (!inCall) {
            callUid = 0
            otherApp = false
        }
        return Seen(
            now, inCall, on && chosen.isNotEmpty() && !otherApp,
            appRecording = mine.isNotEmpty(), ours = mine.isNotEmpty() && leak == null && pump?.up == true,
            routeUp = routeBuilt && pump?.up == true, micDead = pump?.mic?.dead == true,
        )
    }

    private fun act(act: Act) {
        Log.i(TAG, "$act")
        when (act) {
            Act.TAKE, Act.HANDOVER -> takeRoute()
            Act.RELEASE -> releaseRoute()
            Act.MUTE -> mute()
            Act.UNMUTE -> unmute()
        }
    }

    private fun takeRoute() {
        val fresh = try {
            Route(context, uids.orEmpty())
        } catch (e: Exception) {
            Log.w(TAG, "no route", e)
            null
        }
        routeBuilt = fresh != null
        if (fresh == null) return // an old route that still plays is better than none
        pump?.handOver(fresh) ?: run { pump = Pump(context, audio, voice, usual, fresh) }
    }

    private fun releaseRoute() {
        pump?.stop()
        pump?.let { usual = it.chain.usual }
        pump = null
    }

    private fun mute() {
        muted = true
        try {
            muteMark.createNewFile()
        } catch (e: IOException) { // only a killed engine would miss it
            Log.w(TAG, "no mute mark", e)
        }
        audio.isMicrophoneMute = true
    }

    private fun unmute() {
        audio.isMicrophoneMute = false
        muted = false
        muteMark.delete()
    }

    private fun report() {
        if (!logic.mayTell(sent?.state)) return
        val state = preview?.state ?: logic.state
        val detail = when (state) {
            EngineState.PROBLEM -> if (pump?.mic?.dead == true) "mic" else "route"
            EngineState.CONNECTING -> if (logic.exposed) EXPOSED else ""
            EngineState.READY -> preview?.detail.orEmpty()
            else -> ""
        }
        val now = Report(state, callUid, detail)
        if (now == sent) return
        sent = now
        Log.i(TAG, "$now")
        try {
            listener?.onState(now.state.ordinal, now.uid, now.detail)
        } catch (_: RemoteException) { // the app is gone; the call goes on without it
            listener = null
        }
    }

    // ---- the end

    /** Android removes our route when we die, but not our mute, so this waits for the worker only for a moment. */
    private fun shutDown() {
        closed = true
        lock.tryLock(1, TimeUnit.SECONDS)
        try {
            preview?.forget()
            releaseRoute()
        } finally {
            if (muted) unmute() // last, so that the app has the least time to wait before it mutes again
        }
    }

    private companion object {
        val PLAIN_MIC = setOf(AudioSource.DEFAULT, AudioSource.MIC, AudioSource.CAMCORDER)
    }
}
