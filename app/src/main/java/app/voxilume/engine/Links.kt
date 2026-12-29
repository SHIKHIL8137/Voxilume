package app.voxilume.engine

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioRecordingConfiguration
import android.util.Log

/** Tells who is recording, and whether from our route. */
@SuppressLint("PrivateApi")
internal object Links {
    private val system = Class.forName("android.media.AudioSystem")
    private val port = Class.forName("android.media.AudioPort")
    private val portConfig = Class.forName("android.media.AudioPortConfig")
    private var failed = false

    fun uid(c: AudioRecordingConfiguration) = c.hidden("getClientUid") as Int

    fun isOurs(c: AudioRecordingConfiguration, route: Route?): Boolean {
        if (route == null || c.isClientSilenced) return false
        val device = c.audioDevice ?: return feeds(route)
        return device.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX
    }

    /**
     * After a speaker switch Android names no input for the call app at all, although our audio is flowing. Then our input device has
     * a new id while the recording stays linked to the old one, so a link from an id that is no longer listed is ours too.
     * Real microphones are always listed.
     */
    private fun feeds(route: Route): Boolean = try {
        val others = raw("listAudioPorts").filterNot { it.javaClass.simpleName == "AudioDevicePort" && it.hidden("address") == route.address }
            .mapTo(HashSet(), ::id)
        raw("listAudioPatches").any { link ->
            (link.hidden("sources") as Array<*>).any { id(portConfig.hidden(it, "port")!!) !in others }
        }
    } catch (e: ReflectiveOperationException) {
        if (!failed) Log.w(TAG, "cannot read the audio links", e)
        failed = true
        false
    }

    private fun id(p: Any) = port.hidden(p, "id") as Int

    /** Android's own list; AudioManager's copy leaves out the ids that are no longer listed. */
    private fun raw(what: String): List<Any> =
        ArrayList<Any>().also { system.hidden(null, what, ArrayList::class.java to it, IntArray::class.java to IntArray(1)) }
}
