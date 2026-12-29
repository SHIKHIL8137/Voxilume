package app.voxilume.control

import android.annotation.SuppressLint
import android.app.Activity
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import app.voxilume.BuildConfig
import app.voxilume.engine.EngineState
import app.voxilume.engine.IEngine
import app.voxilume.engine.IEngineListener
import app.voxilume.engine.Test
import app.voxilume.voice.VoiceSettings
import rikka.shizuku.Shizuku

private const val SAVED = "saved"
private const val SHIZUKU_WAIT_MS = 1500L
private const val VOICE_EVERY_MS = 50L
private const val START_MS = 12_000L // an engine that needs longer has a problem

fun Context.voicePrefs() = getSharedPreferences("voice", Context.MODE_PRIVATE)!!

/** The settings and the connection to the engine. Its functions are for the main thread. */
class Controller private constructor(private val context: Context) {
    private val prefs = context.voicePrefs()
    private val _state = MutableStateFlow(UiState(decode(prefs.getString(SAVED, null)), starting = true))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val audio = context.getSystemService(AudioManager::class.java)
    private val guard = micGuard(audio, prefs, on = { _state.value.saved.on })

    private val main = Handler(Looper.getMainLooper())

    /** Calls to the engine wait here, so a slow engine never freezes the screen. */
    private val worker = Handler(HandlerThread("engine-calls").apply { start() }.looper)

    @Volatile private var link: Link? = null
    private var linkedAt = 0L
    private val startedAt = SystemClock.elapsedRealtime()
    private val startTooLong = Runnable { _state.update { it.copy(starting = false) } }
    private val askAgain = Runnable { if (link == null) refresh(quietly = true) }

    private val configure = Runnable {
        val saved = _state.value.saved
        tell { it.configure(uidsOf(context, saved.apps), saved.on, saved.voice.toArray()) }
    }

    private val engine = Shizuku.UserServiceArgs(ComponentName(context.packageName, "app.voxilume.engine.EngineService"))
        .daemon(true).processNameSuffix("engine").debuggable(BuildConfig.DEBUG)
        // Shizuku keeps an old engine running until this number changes, so it has to change with every install.
        .version((context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime / 1000).toInt())

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) = connected(binder)

        override fun onServiceDisconnected(name: ComponentName) {
            link?.binderDied()
            // Shizuku forgets this connection right after this call, so ask again only then.
            // An engine that dies soon after its start has to wait for the slower retry in binderDied.
            if (SystemClock.elapsedRealtime() - linkedAt > 10_000) main.post { refresh() }
        }
    }

    init {
        showMuted()
        audio.addOnModeChangedListener(context.mainExecutor) {
            guard.onCallMode()
            showMuted()
        }
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { refresh() }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
        main.postDelayed({ refresh() }, SHIZUKU_WAIT_MS)
    }

    fun setOn(on: Boolean) {
        change { it.copy(on = on) }
        if (!on) {
            guard.unmute()
            showMuted()
        }
    }

    /** For every step of a slider. Follow it with [saveVoice] when the finger is lifted. */
    fun setVoice(v: VoiceSettings) {
        val voice = v.safe()
        if (voice == _state.value.saved.voice) return
        _state.update { it.copy(saved = it.saved.copy(voice = voice)) }
        // One waiting call is enough: it reads the settings when it runs, so the last step is always sent.
        if (!worker.hasCallbacks(configure)) worker.postDelayed(configure, VOICE_EVERY_MS)
    }

    fun saveVoice() = save()

    fun setApp(packageName: String, on: Boolean) {
        change { it.copy(apps = if (on) it.apps + packageName else it.apps - packageName) }
        worker.post { link?.let { now -> tell { it.listen(now) } } } // reports again, for a call that is on in this very app
    }

    fun setPopup(on: Boolean) {
        change { it.copy(popup = on) }
        refresh()
    }

    fun welcomed() = change { it.copy(welcomed = true) }

    /** Android keeps this too, and uses it from the very first picture of the next start. */
    fun setLook(look: Look) {
        change { it.copy(look = look) }
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (look) {
                Look.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                Look.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Look.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    fun savePreset(name: String): Boolean {
        val saved = _state.value.saved.withPreset(name) ?: return false
        _state.update { it.copy(saved = saved) }
        save()
        return true
    }

    fun deletePreset(name: String) {
        _state.update { ui -> ui.copy(saved = ui.saved.copy(mine = ui.saved.mine.filter { it.name != name })) }
        save()
    }

    fun appNames(): List<String> = namesOf(context, _state.value.saved.apps)

    /** Slow: not for the main thread. */
    fun callingApps(): List<AppInfo> = findCallingApps(context)

    fun fix(need: Need, activity: Activity) = fixNeed(need, activity)

    /** Looks at the setup again and connects if possible. Safe to repeat. [quietly]: an endless retry is no news for the owner. */
    fun refresh(quietly: Boolean = false) {
        // Shizuku reports to us a moment after our start. Until then, do not ask the owner to start it.
        val early = SystemClock.elapsedRealtime() - startedAt < SHIZUKU_WAIT_MS
        val needs = findNeeds(context, _state.value.saved.popup).filterNot { early && it == Need.START_SHIZUKU }
        _state.update { it.copy(needs = needs) }
        when {
            link != null -> worker.post(configure) // a chosen app may have been installed since
            Shizuku.pingBinder() && needs.none { it in SHIZUKU_NEEDS } -> {
                if (!quietly) _state.update { it.copy(starting = true) }
                main.removeCallbacks(startTooLong)
                main.postDelayed(startTooLong, START_MS)
                runCatching { Shizuku.bindUserService(engine, connection) }.onFailure {
                    Log.w(TAG, "Shizuku refused the engine", it)
                    startTooLong.run()
                }
                // Shizuku does not tell when an engine fails to start, and takes no new request for 30 seconds.
                main.removeCallbacks(askAgain)
                main.postDelayed(askAgain, 31_000)
            }
        }
    }

    fun retry() {
        if (link == null) refresh() else worker.post { tell { it.retry() } }
    }

    fun useRealVoice() = setOn(false)

    fun test(what: Test) {
        worker.post { tell { it.test(what.ordinal) } }
    }

    private fun change(edit: (Saved) -> Saved) {
        _state.update { it.copy(saved = edit(it.saved)) }
        save()
        worker.post(configure)
    }

    private fun save() = prefs.edit { putString(SAVED, _state.value.saved.encode()) }

    private fun showMuted() = _state.update { it.copy(muted = guard.muted) }

    /** On the worker thread. A dead engine is dealt with in [Link.binderDied]. */
    private fun tell(what: (IEngine) -> Unit) {
        val engine = link?.engine ?: return
        runCatching { what(engine) }.onFailure { Log.w(TAG, "The engine did not take a call", it) }
    }

    private fun connected(binder: IBinder) {
        if (link?.engine?.asBinder() == binder) return // Shizuku answers repeated requests too
        link?.binderDied()
        val new = Link(IEngine.Stub.asInterface(binder))
        link = new
        linkedAt = SystemClock.elapsedRealtime()
        try {
            binder.linkToDeath(new, 0)
        } catch (_: RemoteException) {
            return new.binderDied()
        }
        worker.post(configure)
        worker.post { tell { it.listen(new) } }
    }

    /** One life of the engine. Called on binder threads, so that a dead engine mutes the mic without waiting for the screen. */
    private inner class Link(val engine: IEngine) : IEngineListener.Stub(), IBinder.DeathRecipient {
        private var dead = false

        @Synchronized override fun onState(state: Int, uid: Int, detail: String?) {
            val now = EngineState.entries.getOrNull(state)
            if (dead || now == null) return
            guard.onState(now, detail.orEmpty())
            val apps = _state.value.saved.apps
            val app = if (uid == 0) null else labelOf(context, uid, apps)
            val chosen = uid != 0 && uid in uidsOf(context, apps)
            _state.update { it.copy(engine = now, starting = false, callApp = app, chosenCall = chosen, detail = detail.orEmpty(), muted = guard.muted) }
        }

        @Synchronized override fun binderDied() {
            if (dead) return
            dead = true
            guard.onEngineLost()
            if (link === this) link = null
            _state.update { it.copy(engine = null, callApp = null, chosenCall = false, detail = "", muted = guard.muted) }
            main.postDelayed({ refresh() }, 2000)
        }
    }

    companion object {
        private const val TAG = "Voice"
        @SuppressLint("StaticFieldLeak") // holds the application context, which lives as long as the process
        private var instance: Controller? = null

        @Synchronized fun get(context: Context): Controller =
            instance ?: Controller(context.applicationContext).also { instance = it }
    }
}
