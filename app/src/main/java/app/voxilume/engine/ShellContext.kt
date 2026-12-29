package app.voxilume.engine

import android.annotation.SuppressLint
import android.app.Application
import android.app.Instrumentation
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.os.Process

const val TAG = "VoiceEngine"

private const val SHELL = "com.android.shell"

/** Calls a method that is not in the public SDK. [target] is null for a static one. */
internal fun Class<*>.hidden(target: Any?, name: String, vararg args: Pair<Class<*>, Any?>): Any? =
    getDeclaredMethod(name, *args.map { it.first }.toTypedArray()).apply { isAccessible = true }
        .invoke(target, *args.map { it.second }.toTypedArray())

internal fun Any.hidden(name: String, vararg args: Pair<Class<*>, Any?>): Any? = javaClass.hidden(this, name, *args)

/** Our process runs as the ADB shell, so Android only accepts it under the shell's name, not under the app's. */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
internal fun shellContext(): Context {
    val threads = Class.forName("android.app.ActivityThread")
    val thread = threads.hidden(null, "currentActivityThread")!! // made by Shizuku; a second one would break the process
    val shell = object : ContextWrapper(thread.hidden("getSystemContext") as Context) {
        override fun getPackageName() = SHELL
        override fun getOpPackageName() = SHELL
        override fun getApplicationContext() = this
        override fun getDeviceId() = 0
        override fun getAttributionSource() = AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build()
    }
    // vivo's audio classes and AudioTrack take our identity from ActivityThread.currentApplication(), which Shizuku set to the app.
    threads.getDeclaredField("mInitialApplication").apply { isAccessible = true }
        .set(thread, Instrumentation.newApplication(Application::class.java, shell))
    return shell
}

/** getSystemService would answer with the system's own AudioManager, which has the wrong name. */
@SuppressLint("DiscouragedPrivateApi")
internal fun audioManager(shell: Context): AudioManager =
    AudioManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(shell)
