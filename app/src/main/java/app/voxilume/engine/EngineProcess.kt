package app.voxilume.engine

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.pm.PackageManager.NameNotFoundException
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.system.Os
import android.util.Log
import java.io.File
import kotlin.system.exitProcess

private const val APP = "app.voxilume"
private const val NAME = "$APP:engine"
private const val MAIN = "$APP.engine.EngineProcess"

/** The app's [app.voxilume.control.EngineDoor], and the name of our binder in what it gets. */
const val DOOR = "$APP.engine"
const val ENGINE = "engine"

private const val ACTIVE = 1 shl 3 // ActivityManager.UID_OBSERVER_ACTIVE
private const val CHECK_MS = 60_000L

/**
 * What the ADB shell runs to start the engine. [apk]: where Android keeps the app. The engine does not end with the connection; the
 * second at the end is for that, because the phone ends everything that has not left the connection by then. A crashed engine comes
 * back by itself, up to 5 times: in a call there may be no Wi-Fi to start it from the app.
 */
fun startCommand(apk: String) =
    "export CLASSPATH='$apk'; setsid sh -c 'n=0; until app_process /system/bin --nice-name=$NAME $MAIN || [ $((n+=1)) -ge 5 ]; " +
        "do sleep 0.2; done' </dev/null >/dev/null 2>&1 & sleep 1"

/** The process with ADB-shell rights. It lives on when the app dies, finds the app again, and goes when the app is updated or removed. */
object EngineProcess {
    private val apk = System.getenv("CLASSPATH")

    @Suppress("DEPRECATION") // prepareMainLooper: Android calls it for apps, but this process is none
    @JvmStatic fun main(args: Array<String>) {
        endOthers()
        Looper.prepareMainLooper()
        try {
            run(shellContext())
        } catch (e: Exception) { // nobody sees what this process prints
            Log.e(TAG, "the engine could not start", e)
            exitProcess(1)
        }
        Looper.loop()
    }

    private fun run(context: Context) {
        val uid = context.packageManager.getPackageUid(APP, 0)
        val engine = EngineService(context, uid)
        val main = Handler(Looper.getMainLooper())
        val meet = Runnable { if (isCurrent(context, uid)) offer(context, engine) }
        main.post(meet)
        watch(context, uid) { main.post(meet) }
        main.postDelayed(object : Runnable {
            override fun run() {
                isCurrent(context, uid)
                main.postDelayed(this, CHECK_MS)
            }
        }, CHECK_MS)
    }

    /** Nothing with these rights may stay behind without its app, and an updated app needs its own engine. */
    private fun isCurrent(context: Context, uid: Int): Boolean {
        val app = try {
            context.packageManager.getApplicationInfo(APP, 0)
        } catch (_: NameNotFoundException) {
            null
        }
        if (app?.uid != uid) exitProcess(0)
        if (app.sourceDir == apk) return true
        Log.i(TAG, "the app was updated")
        Runtime.getRuntime().exec(arrayOf("sh", "-c", startCommand(app.sourceDir))) // it ends us first
        return false
    }

    /** Older engines and the shells that would start them again. A mute they leave behind is taken over. */
    private fun endOthers() {
        val own = setOf(Process.myPid(), Os.getppid())
        File("/proc").list().orEmpty().mapNotNull(String::toIntOrNull).filter { it !in own }.sorted().forEach { pid ->
            val command = runCatching { File("/proc/$pid/cmdline").readText() }.getOrDefault("")
            if (command.startsWith(NAME) || "nice-name=$NAME" in command) Process.killProcess(pid)
        }
    }

    /** Hands our binder to the app. This would start the app, so it is only done when the app runs. */
    @SuppressLint("PrivateApi")
    private fun offer(context: Context, engine: IBinder) {
        val manager = manager()
        val token = Binder()
        try {
            val holder = manager.hidden(
                "getContentProviderExternal", String::class.java to DOOR, Int::class.java to 0, IBinder::class.java to token,
                String::class.java to null,
            ) ?: return
            holder.javaClass.getField("provider").get(holder)!!.hidden(
                "call", AttributionSource::class.java to context.attributionSource, String::class.java to DOOR, String::class.java to ENGINE,
                String::class.java to null, Bundle::class.java to Bundle().apply { putBinder(ENGINE, engine) },
            )
            manager.hidden("removeContentProviderExternalAsUser", String::class.java to DOOR, IBinder::class.java to token, Int::class.java to 0)
        } catch (e: ReflectiveOperationException) { // the app may die at any moment
            Log.w(TAG, "the app did not take the engine", e)
        }
    }

    /** Calls [then] each time a process of the app comes to life. */
    @SuppressLint("PrivateApi")
    private fun watch(context: Context, uid: Int, then: () -> Unit) {
        val name = "android.app.IUidObserver"
        val ear = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
                data.enforceInterface(name)
                if (data.readInt() == uid) then() // asked for one kind of news only, and it starts with the uid
                return true
            }
        }
        val observer = Class.forName("$name\$Stub").hidden(null, "asInterface", IBinder::class.java to ear)
        manager().hidden(
            "registerUidObserver", Class.forName(name) to observer, Int::class.java to ACTIVE, Int::class.java to -1,
            String::class.java to context.packageName,
        )
    }

    private fun manager() = android.app.ActivityManager::class.java.hidden(null, "getService")!!
}
