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
import kotlin.math.abs

private const val SECONDS = 5
private const val ROUNDS = 3 // after the last change; then it is quiet until the next one
private const val PAUSE = 40 // blocks between two rounds; pushes the last words out of the chain and the track

/**
 * Records 5 seconds in memory and plays them through the voice chain, again and again while the owner changes the voice, so that
 * every change is heard at once. [changed] is called after every change of [state]. The commands are for one thread.
 */
internal class Preview(
    private val context: Context, private val audio: AudioManager, voice: VoiceSettings, usual: Float, private val changed: () -> Unit,
) {
    val chain = VoiceChain(usual).apply { settings = voice }

    /** Null while it is quiet. */
    @Volatile var state: EngineState? = EngineState.PREVIEW_RECORDING
        private set
    @Volatile private var sound = ShortArray(0)
    @Volatile private var unheard = false
    @Volatile private var cancelled = false
    private var left = 0 // blocks to play until it is quiet

    /** What there is to play. Empty: nothing, and nothing to say about it. */
    val detail get() = if (sound.isNotEmpty()) RECORDED else if (unheard) UNHEARD else ""

    init {
        start {
            val all = ShortArray(SECONDS * RATE)
            val spoken = trim(all, record(all))
            synchronized(this) { // a recording that was deleted meanwhile must not come back
                if (!cancelled) {
                    sound = spoken
                    unheard = spoken.isEmpty()
                }
                state = null
            }
            play()
        }
    }

    /** Starts, or goes on for some more rounds. */
    @Synchronized fun play() {
        if (sound.isEmpty() || state == EngineState.PREVIEW_RECORDING) return
        left = ROUNDS * (sound.size / BLOCK + PAUSE)
        cancelled = false
        if (state == EngineState.PREVIEW_PLAYING) return
        state = EngineState.PREVIEW_PLAYING
        start(::loop)
    }

    /** Ends a recording for good, but keeps one that is only being played. */
    fun stop() {
        cancelled = true
    }

    @Synchronized fun forget() {
        cancelled = true
        sound = ShortArray(0)
    }

    private fun start(job: () -> Unit) = thread(name = "preview") {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        try {
            job()
        } catch (e: RuntimeException) {
            Log.w(TAG, "preview failed", e)
            state = null
        }
        changed()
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

    /** In one step with [play], so that a change in the very last moment is not lost. */
    @Synchronized private fun goOn(): Boolean {
        val on = !cancelled && left-- > 0
        if (!on) state = null
        return on
    }

    private fun loop() {
        changed()
        val sound = sound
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
            var at = 0
            while (goOn()) {
                if (at < sound.size) sound.copyInto(block, 0, at, at + BLOCK) else block.fill(0)
                at = (at + BLOCK) % (sound.size + PAUSE * BLOCK)
                chain.process(block)
                if (track.write(block, 0, BLOCK) < 0) cancelled = true
            }
        } finally {
            track.release()
        }
    }
}

/** The part of the first [length] samples with speech in it, in whole blocks, so that a change is heard at once. Empty when nobody spoke. */
internal fun trim(sound: ShortArray, length: Int): ShortArray {
    val peaks = IntArray(length / BLOCK) { b -> (b * BLOCK until (b + 1) * BLOCK).maxOf { abs(sound[it].toInt()) } }
    val loudest = peaks.maxOrNull() ?: 0
    if (loudest < 150) return ShortArray(0)
    val first = (peaks.indexOfFirst { it > loudest / 8 } - 10).coerceAtLeast(0)
    val last = (peaks.indexOfLast { it > loudest / 8 } + 20).coerceAtMost(peaks.size)
    return sound.copyOfRange(first * BLOCK, last * BLOCK)
}
