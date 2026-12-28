package app.ultron.assistant.core.phone

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** A steady click. Android may silence it when Ultron is not on the screen. */
interface Metronome {
    /** Starts, or changes the speed. False when the phone gives no sound. */
    fun start(beats: Int): Boolean
    /** Beeps through a whole training. False when the phone gives no sound. */
    fun train(plan: Intervals): Boolean
    /** False when nothing was clicking. */
    fun stop(): Boolean

    companion object {
        const val MINUTES = 5
        const val RATE = 22_050
        val SPEEDS = 30..240

        /** One beat: a short click, and silence until the next one. It is played again and again, so the beat cannot drift. */
        fun beat(beats: Int): ShortArray = ShortArray(RATE * 60 / beats) { i ->
            if (i < RATE / 20) (sin(2 * PI * 1_200 * i / RATE) * exp(-i / (RATE / 100.0)) * 26_000).toInt().toShort() else 0
        }
    }
}

@Singleton
class AndroidMetronome @Inject constructor() : Metronome {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var track: AudioTrack? = null
    private var end: Job? = null
    private var training: Pair<Job, AudioTrack>? = null

    @Synchronized override fun start(beats: Int): Boolean {
        stop()
        val samples = Metronome.beat(beats)
        val new = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Metronome.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(samples.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        }.getOrNull() ?: return false
        val plays = runCatching {
            new.write(samples, 0, samples.size)
            new.setLoopPoints(0, samples.size, -1)
            new.play()
        }.isSuccess
        if (!plays) { new.release(); return false }
        track = new
        end = scope.launch { delay(Metronome.MINUTES * 60_000L); stop() }
        return true
    }

    @Synchronized override fun train(plan: Intervals): Boolean {
        stop()
        val new = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Metronome.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Metronome.RATE * 2).setTransferMode(AudioTrack.MODE_STREAM).build().also { it.play() }
        }.getOrNull() ?: return false
        val plays = scope.launch(Dispatchers.IO) {
            val sounds = Intervals.Sound.entries.associateWith { it.samples(Metronome.RATE) }
            try {
                // A full second waits here until the phone has played the one before it. That keeps the time.
                for (sound in plan.sounds()) { ensureActive(); if (new.write(sounds.getValue(sound), 0, Metronome.RATE) < Metronome.RATE) break }
                delay(1_200)
            } finally { runCatching { new.pause() }; new.release() }
        }
        training = plays to new
        return true
    }

    @Synchronized override fun stop(): Boolean {
        end?.cancel(); end = null
        // A pause ends the write that is waiting, and it is quiet at once.
        training?.let { (plays, sound) -> training = null; if (plays.isActive) { plays.cancel(); runCatching { sound.pause() }; return true } }
        val old = track ?: return false
        track = null
        runCatching { old.pause() }
        old.release()
        return true
    }
}
