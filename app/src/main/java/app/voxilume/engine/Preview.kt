package app.voxilume.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import android.util.Log
import app.voxilume.voice.BLOCK
import app.voxilume.voice.RATE
import app.voxilume.voice.VoiceChain
import app.voxilume.voice.VoiceSettings
import kotlin.concurrent.thread

private const val SECONDS = 5
private const val ROUNDS = 12 // about a minute, then it stops by itself

/**
 * Records 5 seconds in memory, then plays them again and again, so that voices can be compared. The recording is gone afterwards. [changed] is called
 * after every change of [state].
 */
internal class Preview(
    private val context: Context, private val audio: AudioManager, voice: VoiceSettings, usual: Float, private val changed: () -> Unit,
) {
    val chain = VoiceChain(usual).apply { settings = voice }

    /** Null once it is over. */
    @Volatile var state: EngineState? = EngineState.PREVIEW_RECORDING
        private set
    @Volatile private var cancelled = false

    init {
        thread(name = "preview") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                val sound = ShortArray(SECONDS * RATE)
                val length = record(sound)
                if (length > 0 && !cancelled) {
                    state = EngineState.PREVIEW_PLAYING
                    changed()
                    play(sound, length)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "preview failed", e)
            }
            state = null
            changed()
        }
    }

    fun cancel() {
        cancelled = true
    }

    private fun record(sound: ShortArray): Int {
        val mic = Mic(context, audio)
        val block = ShortArray(BLOCK)
        val giveUp = SystemClock.elapsedRealtime() + 2 * SECONDS * 1000
        var length = 0
        try {
            while (length < sound.size && !cancelled && !mic.dead && SystemClock.elapsedRealtime() < giveUp) {
                if (mic.read(block)) {
                    block.copyInto(sound, length)
                    length += BLOCK
                } else {
                    Thread.sleep(5) // still opening
                }
            }
        } finally {
            mic.close()
        }
        return length
    }

    private fun play(sound: ShortArray, length: Int) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .build()
        try {
            track.play()
            val block = ShortArray(BLOCK)
            // The silence at the end pushes the last words out of the chain and the track.
            val end = (length + track.bufferSizeInFrames + (chain.delayMs + 100) * RATE / 1000) / BLOCK * BLOCK
            for (at in 0 until ROUNDS * end step BLOCK) {
                if (cancelled) break
                val from = at % end
                if (from < length) sound.copyInto(block, 0, from, from + BLOCK) else block.fill(0)
                chain.process(block)
                if (track.write(block, 0, BLOCK) < 0) break
            }
        } finally {
            track.release()
        }
    }
}
