package app.ultron.assistant.core.wake

import dagger.hilt.android.qualifiers.ApplicationContext
import android.media.audiofx.AcousticEchoCanceler
import android.media.AudioManager
import android.content.Context
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Sound for the speech recognizer, starting a moment before the wake word ended, so that the first
 * word of a command is not lost. It lives in memory only and is never saved.
 */
class AudioFeed(start: List<ShortArray>) {
    private val queue = ArrayBlockingQueue<ShortArray>(200)
    @Volatile var open = true
        private set

    /** The last seconds, only in memory, to tell who is speaking. */
    private val kept = java.util.concurrent.ConcurrentLinkedDeque<ShortArray>()
    fun heard(): List<ShortArray> = kept.toList()

    init { start.forEach(::keep) }

    fun add(chunk: ShortArray) { if (open) { keep(chunk.copyOf()); app.ultron.assistant.core.speech.Whisper.heard(chunk) } }
    private fun keep(chunk: ShortArray) = synchronized(queue) { queue.offer(chunk); kept += chunk; if (kept.size > 200) kept.pollFirst(); Unit }
    fun close() { open = false }

    /** The recognizer did not take this sound, and opened the microphone itself. */
    @Volatile var refused = false

    /** The same sound for a recognizer inside the app. */
    fun sound(): Flow<ShortArray> = flow {
        while (open || queue.isNotEmpty()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive() // Without new sound, nothing else notices that the listener stopped.
            emit(queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue)
        }
    }.flowOn(Dispatchers.IO)

    /** Grows with every reader, so that an earlier one stops and takes nothing from the next. */
    @Volatile private var reader = 0
    /** Everything from the start once more, for a recognizer that failed. */
    fun again() { reader++; synchronized(queue) { queue.clear(); kept.forEach(queue::offer) } }

    /** The end that the recognizer reads: 16 kHz, one channel, 16 bits. */
    fun read(): ParcelFileDescriptor {
        val (reading, writing) = ParcelFileDescriptor.createPipe()
        val mine = ++reader
        thread(name = "wake-feed") {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writing).use { out ->
                    while (mine == reader && (open || queue.isNotEmpty())) {
                        val chunk = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                        val bytes = ByteArray(chunk.size * 2)
                        chunk.forEachIndexed { i, sample ->
                            bytes[i * 2] = sample.toByte()
                            bytes[i * 2 + 1] = (sample.toInt() shr 8).toByte()
                        }
                        out.write(bytes)
                    }
                }
            } catch (_: IOException) {
                // The recognizer stopped reading. That is a normal end.
            }
            if (mine == reader) open = false
        }
        return reading
    }
}

/** What the listener tells whoever started it. Everything is called on the listening thread. */
interface WakeEvents {
    /** The score of each phrase, 0 to 1, for every 80 milliseconds with sound. */
    fun onScores(scores: Map<WakePhrase, Float>) = Unit
    fun onWake(phrase: WakePhrase, feed: AudioFeed)
    /** Another app took the microphone, or gave it back. */
    fun onSilenced(silenced: Boolean) = Unit
}

/** Listens for wake words, all of it on the phone. Nothing is saved or sent. */
class WakeListener @Inject constructor(@param:ApplicationContext private val context: Context, private val phrases: WakePhrases, private val own: OwnWord) {

    /** Goes on until it is cancelled or [keepGoing] says no. Returns false when the microphone cannot be opened. */
    @SuppressLint("MissingPermission") // Whoever starts it checks.
    suspend fun listen(chosen: Set<String>, sensitivity: Float, events: WakeEvents, /** The phrase that the user recorded, from the settings. */ ownWake: String = "", keepGoing: () -> Boolean = { true }): Boolean = withContext(Dispatchers.IO) {
        val models = phrases.all.value.filter { it.id in chosen }.map<WakePhrase, WakeScorer>(phrases::load) + listOfNotNull(own.model(ownWake))
        val mine = phrases.all.value.filter { it.id in chosen }
        val music = ExtraEar(mine, { one -> one.withMusic?.let { WakeDecision.threshold(sensitivity, it) } }, phrases::loadForMusic)
        val noise = ExtraEar(mine, { it.inNoise }, phrases::loadForNoise)
        val steady = SteadyNoise()
        val features = phrases.features()
        var microphone: AudioRecord? = null
        var feed: AudioFeed? = null
        var echo: AcousticEchoCanceler? = null
        val audio = context.getSystemService(AudioManager::class.java)
        try {
            val size = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            microphone = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(size, CHUNK * 2 * 8),
            )
            if (microphone.state != AudioRecord.STATE_INITIALIZED) return@withContext false
            microphone.startRecording()
            if (microphone.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext false

            val decisions = models.associateWith { WakeDecision(WakeDecision.threshold(sensitivity, it.info.stricter)) }
            val recent = ArrayDeque<ShortArray>()
            var silenced = false
            var checkedAt = 0L
            val chunk = ShortArray(CHUNK)
            while (keepGoing()) {
                currentCoroutineContext().ensureActive()
                var filled = 0
                while (filled < CHUNK) {
                    val count = microphone.read(chunk, filled, CHUNK - filled)
                    if (count <= 0) return@withContext false
                    filled += count
                }
                val now = SystemClock.elapsedRealtime()
                if (now - checkedAt > 1_000) {
                    checkedAt = now
                    // Takes the phone's own music out of the sound. Without music it stays off, so that nothing else changes.
                    music.needed = audio.isMusicActive
                    if (music.needed) app.ultron.assistant.core.situation.Ambient.music()
                    // Not while the phone plays something: then the noise may be its own sound.
                    noise.needed = steady.add(features.roomLevel) && !music.needed
                    features.neverWait = noise.needed
                    if (steady.level > 0 && !music.needed) app.ultron.assistant.core.situation.Ambient.heard(steady.level)
                    if (music.needed != (echo?.enabled == true)) {
                        if (echo == null && AcousticEchoCanceler.isAvailable()) echo = AcousticEchoCanceler.create(microphone.audioSessionId)
                        echo?.enabled = music.needed
                    }
                    val quiet = microphone.activeRecordingConfiguration?.isClientSilenced == true
                    if (quiet != silenced) {
                        silenced = quiet
                        features.reset()
                        events.onSilenced(quiet)
                    }
                }
                val sending = feed
                if (sending != null) {
                    if (sending.open) {
                        sending.add(chunk)
                        continue
                    }
                    feed = null
                    features.reset()
                }
                recent += chunk.copyOf()
                if (recent.size > KEPT) recent.removeFirst()
                val heard = features.add(chunk) ?: continue
                val scores = models.associateWith { it.score(heard) }
                events.onScores(scores.mapKeys { it.key.info })
                val extra = music.woke(heard) ?: noise.woke(heard)
                val woke = scores.filter { (model, score) -> decisions.getValue(model).add(score) }.maxByOrNull { it.value }?.key?.info ?: extra ?: continue
                feed = AudioFeed(recent.toList()).also { events.onWake(woke, it) }
                recent.clear()
            }
            true
        } finally {
            feed?.close()
            echo?.release()
            microphone?.release()
            models.forEach(WakeScorer::close)
            music.close()
            noise.close()
            features.close()
        }
    }

    private companion object {
        /** Half a second. */
        const val KEPT = 6
    }
}
