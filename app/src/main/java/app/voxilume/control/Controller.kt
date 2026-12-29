package app.voxilume.control

import android.annotation.SuppressLint
import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
import app.voxilume.engine.EngineState
import app.voxilume.engine.IEngine
import app.voxilume.engine.IEngineListener
import app.voxilume.engine.Test
import app.voxilume.engine.startCommand
import app.voxilume.phone.Debugging
import app.voxilume.phone.NotPaired
import app.voxilume.phone.Pairing
import app.voxilume.phone.UnknownWifi
import app.voxilume.voice.VoiceSettings
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue

private const val SAVED = "saved"
private const val PAIRED = "paired"
private const val ENGINE_WAIT_MS = 2500L
private const val VOICE_EVERY_MS = 50L
private const val START_MS = 12_000L // an engine that needs longer has a problem
private const val TRIES = 3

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

    /** Starting the engine and pairing take seconds, one after the other. */
    private val slow = Executors.newSingleThreadExecutor()
    private val debugging = Debugging(context, prefs)
    private val codes = LinkedBlockingQueue<String>()

    @Volatile private var link: Link? = null
    private val startedAt = SystemClock.elapsedRealtime()
    private val wifi = mutableSetOf<Network>()
    private var busy = false // the phone's debugging service is in use
    private var tries = 0
    private var met = false // an engine has found us since our start
    private var badWifi = false // Android has asked the owner about this Wi-Fi
    private val askAgain = Runnable {
        if (link != null || busy) return@Runnable
        _state.update { it.copy(starting = false) }
        refresh(quietly = true)
    }

    private val configure = Runnable {
        val saved = _state.value.saved
        tell { it.configure(uidsOf(context, saved.apps), saved.on, saved.voice.toArray()) }
    }

    init {
        showMuted()
        audio.addOnModeChangedListener(context.mainExecutor) {
            guard.onCallMode()
            showMuted()
            if (link == null && it == AudioManager.MODE_NORMAL) refresh(quietly = true)
        }
        context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = onWifi { wifi += network }
                override fun onLost(network: Network) = onWifi { wifi -= network }
            },
            main,
        )
        debugging.onSwitchedOn(main) { if (!busy && link == null) refresh() }
        refresh()
        main.postDelayed({ refresh() }, ENGINE_WAIT_MS)
    }

    private fun onWifi(change: () -> Unit) {
        change()
        badWifi = false
        refresh()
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

    /** Looks at the setup again and starts the engine if possible. Safe to repeat. [quietly]: an own retry, of which there are few. */
    fun refresh(quietly: Boolean = false) {
        if (!quietly) tries = 0
        // A running engine finds us a moment after our start. Until then, neither start a second one nor ask the owner for anything.
        val early = SystemClock.elapsedRealtime() - startedAt < ENGINE_WAIT_MS
        // A new engine would end one that works in this call but has not found us.
        val unsure = !met && audio.mode != AudioManager.MODE_NORMAL
        val need = if (link == null && !early) engineNeed() else null
        _state.update { it.copy(needs = findNeeds(context, need, it.saved.popup), starting = it.starting && need == null && (early || !unsure)) }
        when {
            link != null -> worker.post(configure) // a chosen app may have been installed since
            need == null && !early && !unsure && !busy && tries < TRIES -> start()
        }
    }

    private fun engineNeed(): Need? = when {
        !debugging.developer -> Need.DEVELOPER
        wifi.isEmpty() -> Need.WIFI
        !prefs.getBoolean(PAIRED, false) -> Need.PAIR
        !debugging.wireless && (badWifi || !debugging.maySwitch) -> Need.DEBUGGING
        else -> null
    }

    private fun start() {
        tries++
        busy = true
        _state.update { it.copy(starting = true) }
        slow.execute {
            val failure = runCatching { debugging.run(startCommand(context.applicationInfo.sourceDir)) { link == null } }.exceptionOrNull()
            if (failure is NotPaired) prefs.edit { putBoolean(PAIRED, false) }
            if (failure != null) Log.w(TAG, "The phone did not start the engine", failure)
            main.post {
                busy = false
                badWifi = failure is UnknownWifi
                main.removeCallbacks(askAgain)
                main.postDelayed(askAgain, if (failure == null) START_MS else 30_000)
                if (failure != null && link == null) {
                    _state.update { it.copy(starting = false, needs = findNeeds(context, engineNeed(), it.saved.popup)) }
                }
            }
        }
    }

    /** Pairs Voxilume with the phone. The owner's codes come in through [giveCode]; [say] tells how it goes. */
    fun pair(say: (Pairing) -> Unit) {
        if (busy) return // at it already
        busy = true
        _state.update { it.copy(pairing = true) }
        codes.clear()
        slow.execute {
            val result = runCatching { debugging.pair(codes) { step -> main.post { say(step) } } }.onFailure { Log.w(TAG, "Pairing failed", it) }
            val paired = result.getOrDefault(false)
            if (paired) prefs.edit { putBoolean(PAIRED, true) }
            main.post {
                busy = false
                _state.update { it.copy(pairing = false) }
                say(if (paired) Pairing.DONE else Pairing.GIVEN_UP)
                if (paired) {
                    tries = 0
                    start()
                }
            }
        }
    }

    fun giveCode(code: String) {
        codes += code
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

    /** The engine has found us. It says so again whenever we come to life. */
    internal fun connected(binder: IBinder) {
        if (link?.engine?.asBinder() == binder) return
        link?.binderDied()
        val new = Link(IEngine.Stub.asInterface(binder))
        link = new
        met = true
        try {
            binder.linkToDeath(new, 0)
        } catch (_: RemoteException) {
            return new.binderDied()
        }
        worker.post(configure)
        worker.post { tell { it.listen(new) } }
        if (!busy) slow.execute(debugging::switchOff) // left on when the app was closed in the middle of a start
        refresh()
    }

    /** One life of the engine. Called on binder threads, so that a dead engine mutes the mic without waiting for the screen. */
    private inner class Link(val engine: IEngine) : IEngineListener.Stub(), IBinder.DeathRecipient {
        private var dead = false
        private val since = SystemClock.elapsedRealtime()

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
            // A crashed engine comes back by itself, and faster than that. One that never lives long is not started without end.
            val short = SystemClock.elapsedRealtime() - since < 60_000
            main.postDelayed({ refresh(quietly = short) }, 4000)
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
