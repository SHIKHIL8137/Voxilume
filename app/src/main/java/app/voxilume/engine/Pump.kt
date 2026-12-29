package app.voxilume.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.os.Process
import android.util.Log
import app.voxilume.voice.BLOCK
import app.voxilume.voice.RATE
import app.voxilume.voice.VoiceChain
import app.voxilume.voice.VoiceSettings
import kotlin.concurrent.thread

/** Carries the owner's voice from the mic through the voice chain into the route, on its own thread, until [stop]. */
internal class Pump(context: Context, audio: AudioManager, voice: VoiceSettings, usual: Float, first: Route) {
    val chain = VoiceChain(usual).apply { settings = voice }
    val mic = Mic(context, audio)

    @Volatile var route = first
        private set
    @Volatile private var running = true

    private val worker = thread(name = "voice pump") {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val block = ShortArray(BLOCK)
        while (running) {
            mic.read(block)
            chain.process(block)
            if (!route.write(block)) Thread.sleep(10)
        }
    }

    val up get() = worker.isAlive && route.up

    /** [fresh] already plays, so Android moves the call app straight across and never to the real mic. */
    fun handOver(fresh: Route) {
        val old = route
        route = fresh
        old.close()
        if (mic.dead) mic.restart()
    }

    fun stop() {
        running = false
        route.close() // also ends a write that is waiting
        worker.join(1000)
        mic.close()
    }
}

/**
 * Reads all that is waiting and keeps the last block of it; returns how much of [block] is filled. After a stall the rest is too late:
 * played now, it would delay the voice until the end of the call.
 */
internal inline fun newest(block: ShortArray, spare: ShortArray, read: (ShortArray, Int, Int) -> Int): Int {
    var filled = 0
    while (true) {
        val got = read(spare, 0, spare.size)
        if (got <= 0) return filled
        val keep = minOf(filled, block.size - got)
        block.copyInto(block, 0, filled - keep, filled)
        spare.copyInto(block, keep, 0, got)
        filled = keep + got
    }
}

/** The phone's mic. Opening it is slow and never happens on the audio thread, which gets silence meanwhile. */
internal class Mic(private val context: Context, private val audio: AudioManager) {
    /** No setting gives sound. */
    @Volatile var dead = false
        private set

    @Volatile private var record: AudioRecord? = null
    @Volatile private var failed = 0 // settings in a row without sound
    private var source = 0
    private var closed = false

    // audio thread only
    private var stalled = false // the last block came up short: no more waiting for the first sample, the route needs its silence now
    private var silentBlocks = 0
    private val spare = ShortArray(BLOCK)

    init {
        restart()
    }

    fun restart() {
        dead = false
        failed = 0
        thread(name = "mic") { open() }
    }

    /** Fills the block, with silence where the mic has nothing. True if there was any sound. Never waits longer than 40 ms. */
    fun read(block: ShortArray): Boolean {
        val r = record
        var n = if (stalled && r != null) newest(block, spare) { to, at, size -> r.read(to, at, size, AudioRecord.READ_NON_BLOCKING) } else 0
        val patience = System.nanoTime() + 40_000_000
        while (r != null && n < BLOCK) {
            val got = r.read(block, n, BLOCK - n, AudioRecord.READ_NON_BLOCKING)
            if (got < 0) break
            n += got
            if (n < BLOCK) {
                if (stalled && n == 0 || System.nanoTime() >= patience) break
                Thread.sleep(2)
            }
        }
        stalled = n < BLOCK
        block.fill(0, n)

        val sound = block.any { it.toInt() != 0 }
        if (sound) {
            silentBlocks = 0
            failed = 0
        } else if (r != null && ++silentBlocks == SILENT_BLOCKS) {
            silentBlocks = 0
            thread(name = "mic") { next() }
        }
        return sound
    }

    @Synchronized fun close() {
        closed = true
        record?.release()
        record = null
    }

    @Synchronized private fun next() {
        if (closed || audio.isMicrophoneMute) return // a mute by the call app silences us too; that is no fault
        Log.i(TAG, "mic setting ${SOURCES[source]} gives no sound")
        skip()
        open()
    }

    @Synchronized private fun open() {
        val old = record
        record = null
        old?.release()
        while (!closed && failed < SOURCES.size) {
            try {
                record = start(SOURCES[source])
                Log.i(TAG, "mic open, setting ${SOURCES[source]}")
                return
            } catch (e: RuntimeException) {
                Log.w(TAG, "mic setting ${SOURCES[source]} failed", e)
                skip()
            }
        }
        dead = !closed
    }

    private fun skip() {
        failed++
        source = (source + 1) % SOURCES.size
    }

    @SuppressLint("MissingPermission") // the shell has it
    private fun start(source: Int): AudioRecord {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord.Builder().setContext(context).setAudioSource(source)
            .setPrivacySensitive(false) // otherwise Android silences the call app or us
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
            )
            .setBufferSizeInBytes(maxOf(min, 4 * BLOCK * Short.SIZE_BYTES)).build()
        r.startRecording()
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            r.release()
            error("the mic did not start")
        }
        return r
    }

    private companion object {
        /** VOICE_COMMUNICATION is all zeros for the shell on the iQOO Z9s, but is the better one where it works. */
        val SOURCES = intArrayOf(AudioSource.VOICE_RECOGNITION, AudioSource.VOICE_COMMUNICATION, AudioSource.MIC)
        const val SILENT_BLOCKS = 200 // 2 s
    }
}
