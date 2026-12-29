package app.voxilume.phone

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.core.content.edit
import java.io.IOException
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.RSAKeyGenParameterSpec
import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private const val TAG = "Voice"
private const val WIRELESS = "adb_wifi_enabled"
private const val PAIRING = "_adb-tls-pairing._tcp"
private const val CONNECTION = "_adb-tls-connect._tcp"
private const val KEY = "debugging"

/** How the pairing goes, for the owner. */
enum class Pairing { ASK, CLOSED, CHECKING, WRONG, DONE, GIVEN_UP }

/** Android turned wireless debugging off again and asks the owner whether this Wi-Fi may be used for it. */
internal class UnknownWifi : IOException("this Wi-Fi is not allowed yet")

/** The phone's developer settings and what we do with them. Everything that takes time is for a thread of its own. */
internal class Debugging(private val context: Context, private val prefs: SharedPreferences) {
    private val settings = context.contentResolver
    private val adb by lazy { Adb(key(), certificate()) }

    /** Newer Android versions let only the owner switch, or the shell. */
    @Volatile private var refused = false

    /** Wireless debugging is on because of us, so we have to turn it off again. Kept, because the app may be closed in between. */
    private var ours: Boolean
        get() = prefs.getBoolean("debuggingIsOurs", false)
        set(value) = prefs.edit { putBoolean("debuggingIsOurs", value) }

    private val allowed get() = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    private val usb get() = isOn(Settings.Global.ADB_ENABLED)
    val developer get() = isOn(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
    val wireless get() = isOn(WIRELESS)
    val maySwitch get() = allowed && !refused

    private fun isOn(name: String) = Settings.Global.getInt(settings, name, 0) == 1

    /** Calls [then] when wireless debugging or the developer options are turned on, by whomever. */
    fun onSwitchedOn(handler: Handler, then: () -> Unit) = listOf(WIRELESS, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED).forEach { name ->
        settings.registerContentObserver(Settings.Global.getUriFor(name), false, object : ContentObserver(handler) {
            override fun onChange(self: Boolean) = if (isOn(name)) then() else Unit
        })
    }

    /**
     * Waits for the phone's pairing window, then for the code in it from [codes], as often as needed. False when no window was
     * opened for 5 minutes. [say] tells how it goes.
     */
    fun pair(codes: BlockingQueue<String>, say: (Pairing) -> Unit): Boolean {
        while (true) {
            val port = find(PAIRING, 300) { false } ?: return false
            say(Pairing.ASK)
            var code: String? = null
            while (code == null && isOpen(port)) code = codes.poll(500, TimeUnit.MILLISECONDS)
            if (code == null) {
                say(Pairing.CLOSED)
                continue
            }
            say(Pairing.CHECKING)
            try {
                adb.pair(port, code)
                ours = true // the owner turned it on for us
                return true
            } catch (e: IOException) {
                Log.w(TAG, "Not paired", e)
                say(Pairing.WRONG)
                for (i in 1..20) if (isOpen(port)) Thread.sleep(250) // Android closes this window now
            }
        }
    }

    /**
     * Runs [command] as the ADB shell, if it is still [wanted] when the connection is there. Wireless debugging is on only as long as
     * this takes, unless the owner has it on. The first time, Voxilume also gets the permission to switch it by itself.
     */
    fun run(command: String, wanted: () -> Boolean) {
        if (!wireless) {
            ours = true
            switch(true)
        }
        try {
            // The second one is Android's "Disable adb authorization timeout": without it the phone forgets us 7 days after the pairing.
            if (!allowed) tell("pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}; settings put global adb_allowed_connection_time 0")
            if (!usb) {
                // Without USB debugging, Android ends its debugging service together with the wireless one, and our engine with it.
                try {
                    tell("settings put global ${Settings.Global.ADB_ENABLED} 1")
                } catch (e: IOException) { // it restarts, and may do so before it has answered
                    Log.i(TAG, "USB debugging: ${e.message}")
                }
                Thread.sleep(2000)
            }
            if (wanted()) tell(command)
        } finally {
            if (usb && wireless) switchOff() // if it is off, the owner may be about to allow it for us
        }
    }

    /** Only if it was us who turned it on. */
    fun switchOff() {
        if (!ours || !wireless) return
        try {
            if (maySwitch) switch(false) else tell("settings put global $WIRELESS 0")
        } catch (e: IOException) { // the shell's way cuts its own connection, so this says little
            Log.i(TAG, "Wireless debugging: ${e.message}")
        }
        Thread.sleep(200)
        ours = wireless
    }

    private fun tell(command: String) {
        val said = try {
            adb.run(port(), command)
        } catch (e: NotPaired) { // or it is just restarting
            Thread.sleep(2000)
            adb.run(port(), command)
        }
        if (said.isNotBlank()) Log.w(TAG, "The phone says: ${said.trim()}")
    }

    private fun port() = find(CONNECTION, 10) { !wireless } ?: throw if (wireless) IOException("wireless debugging does not answer") else UnknownWifi()

    private fun switch(on: Boolean) = try {
        Settings.Global.putInt(settings, WIRELESS, if (on) 1 else 0)
        Unit
    } catch (e: SecurityException) {
        refused = allowed
        throw IOException("only the owner can switch it", e)
    }

    /** The phone announces the services on the Wi-Fi, each time with another port. Other phones do the same, so only our own address counts. */
    @Suppress("DEPRECATION") // the newer way needs Android 14
    private fun find(service: String, seconds: Int, stop: () -> Boolean): Int? {
        val nsd = context.getSystemService(NsdManager::class.java)
        val seen = LinkedBlockingQueue<NsdServiceInfo>()
        val ports = LinkedBlockingQueue<Int>()
        val search = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) = resolve(info)
            override fun onStartDiscoveryFailed(type: String, error: Int) { Log.w(TAG, "No search for $type: $error") }
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit

            fun resolve(info: NsdServiceInfo) = nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) { seen += info } // busy with another one
                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (NetworkInterface.getByInetAddress(info.host) == null) return
                    if (isOpen(info.port)) ports += info.port else seen += info // a closed window is remembered for a while
                }
            })
        }
        nsd.discoverServices(service, NsdManager.PROTOCOL_DNS_SD, search)
        try {
            repeat(seconds * 2) {
                if (stop()) return null
                ports.poll(500, TimeUnit.MILLISECONDS)?.let { return it }
                seen.poll()?.let(search::resolve)
            }
            return null
        } finally {
            try {
                nsd.stopServiceDiscovery(search)
            } catch (_: IllegalArgumentException) { // it never started
            }
        }
    }

    private fun isOpen(port: Int) = runCatching { ServerSocket(port, 1, InetAddress.getLoopbackAddress()).close() }.isFailure

    // ---- our key: made on this phone, and nobody can take it out of the key store, not even we

    private val store by lazy {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.also { if (!it.containsAlias(KEY)) make() }
    }

    private fun key() = store.getKey(KEY, null) as PrivateKey
    private fun certificate() = store.getCertificate(KEY) as X509Certificate

    private fun make() {
        val spec = KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
            // The TLS library does the padding itself and only wants the raw RSA step.
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(false)
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
    }
}
