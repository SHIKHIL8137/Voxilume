package app.voxilume.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import app.voxilume.voice.RATE

/** Smallest buffer without dropouts on the iQOO Z9s. */
private const val BUFFER_MS = 40

/**
 * Replaces the microphone of the given apps, from construction until [close]. It only holds while sound keeps coming, silence
 * included: Android stops a track that runs dry, and with it the route, and the apps get the real mic back.
 */
@SuppressLint("PrivateApi")
internal class Route(context: Context, uids: Set<Int>) {
    private val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
    private val policy: Any
    private val track: AudioTrack

    /** The name of our input device in Android's lists. */
    val address: String

    @Volatile private var dead = false

    val up get() = !dead && track.playState == AudioTrack.PLAYSTATE_PLAYING

    init {
        val ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val int = Int::class.java

        // By app, not by kind of mic: our own capture must never be fed back into itself, and apps change their mic setting in a call.
        val rule = builder(ruleClass)
        rule.hidden("setTargetMixRole", int to ruleClass.getField("MIX_ROLE_INJECTOR").getInt(null))
        val matchUid = ruleClass.getField("RULE_MATCH_UID").getInt(null)
        for (uid in uids) rule.hidden("addMixRule", int to matchUid, Any::class.java to uid)

        val format = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val mixBuilder = builder(mixClass, ruleClass to rule.hidden("build"))
        mixBuilder.hidden("setFormat", AudioFormat::class.java to format)
        mixBuilder.hidden("setRouteFlags", int to mixClass.getField("ROUTE_FLAG_LOOP_BACK").getInt(null))
        val mix = mixBuilder.hidden("build")!!

        val policyBuilder = builder(policyClass, Context::class.java to context)
        policyBuilder.hidden("addMix", mixClass to mix)
        policy = policyBuilder.hidden("build")!!
        val refused = AudioManager::class.java.hidden(null, "registerAudioPolicyStatic", policyClass to policy)
        check(refused == 0) { "the phone refused the route ($refused)" }

        var made: AudioTrack? = null
        try {
            address = mix.hidden("getRegistration") as String
            // shortcut: only the way proven on Android 16, add a hand-built track if Android 17 refuses this one
            made = policy.hidden("createAudioTrackSource", mixClass to mix) as AudioTrack?
            check(made?.state == AudioTrack.STATE_INITIALIZED) { "the route has no track" }
            track = made
            track.setBufferSizeInFrames(BUFFER_MS * RATE / 1000)
            track.play()
        } catch (e: Exception) {
            made?.release()
            unregister()
            throw e
        }
    }

    /** Waits until the block fits. False if nothing was taken. */
    fun write(block: ShortArray): Boolean {
        val taken = try {
            track.write(block, 0, block.size)
        } catch (_: IllegalStateException) { // closed by a handover
            -1
        }
        if (taken < 0) dead = true
        return taken > 0
    }

    fun close() {
        track.release()
        unregister()
    }

    private fun unregister() {
        try {
            AudioManager::class.java.hidden(null, "unregisterAudioPolicyAsyncStatic", policyClass to policy)
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "could not unregister the route", e)
        }
    }

    private fun builder(of: Class<*>, vararg args: Pair<Class<*>, Any?>): Any =
        Class.forName(of.name + "\$Builder").getDeclaredConstructor(*args.map { it.first }.toTypedArray()).apply { isAccessible = true }
            .newInstance(*args.map { it.second }.toTypedArray())
}
