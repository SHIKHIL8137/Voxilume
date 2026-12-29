package app.voxilume

import android.annotation.SuppressLint
import android.app.Activity
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Behaves like a calling app and calls nobody: enters call mode, records the call mic and logs what it hears.
 *   adb shell am start -n app.voxilume/.FakeCall --ei seconds 30 --ei source 7 --ei speaker 5
 * "speaker" switches the speaker on or off every so many seconds, as a person does in a call.
 * "input" is where Android says the sound comes from: 25 is our route, 15 is the real mic.
 */
class FakeCall : Activity() {
    @Volatile private var run = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val audio = getSystemService(AudioManager::class.java)
        if (audio.mode != AudioManager.MODE_NORMAL) {
            Log.w(TAG, "REFUSED: a real call is on (mode ${audio.mode})")
            return finish()
        }
        val seconds = intent.getIntExtra("seconds", 20)
        val source = intent.getIntExtra("source", MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        val every = intent.getIntExtra("speaker", 0)
        thread(name = "fakecall") {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            try {
                record(source, seconds, every, audio)
            } catch (e: Exception) {
                Log.e(TAG, "failed", e)
            } finally {
                audio.clearCommunicationDevice()
                audio.mode = AudioManager.MODE_NORMAL
                Log.i(TAG, "call over, mic muted=${audio.isMicrophoneMute}")
                runOnUiThread { finish() }
            }
        }
    }

    @SuppressLint("MissingPermission") // granted over adb
    private fun record(source: Int, seconds: Int, every: Int, audio: AudioManager) {
        val mic = AudioRecord.Builder().setAudioSource(source).setAudioFormat(
            AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
        ).build()
        try {
            mic.startRecording()
            val b = ShortArray(1600)
            Log.i(TAG, "call on, source $source")
            repeat(seconds * 10) { i ->
                if (!run) return
                if (every > 0 && i > 0 && i % (every * 10) == 0) switchSpeaker(audio)
                val n = mic.read(b, 0, b.size)
                var sum = 0.0
                for (i in 0 until n) sum += b[i].toDouble() * b[i]
                val db = if (sum == 0.0) -99 else (20 * log10(sqrt(sum / n) / 32768)).toInt()
                Log.i(TAG, "$db dB input=${mic.routedDevice?.type} muted=${audio.isMicrophoneMute}")
            }
        } finally {
            mic.release()
        }
    }

    private fun switchSpeaker(audio: AudioManager) {
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val on = audio.communicationDevice?.type != speaker
        if (on) audio.setCommunicationDevice(audio.availableCommunicationDevices.first { it.type == speaker })
        else audio.clearCommunicationDevice()
        Log.i(TAG, "speaker ${if (on) "on" else "off"}")
    }

    override fun onDestroy() {
        run = false
        super.onDestroy()
    }

    private companion object {
        const val TAG = "FakeCall"
    }
}
