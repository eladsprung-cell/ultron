package app.ultron.assistant.core.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Notices that the user started to talk while Ultron is speaking. */
interface VoiceInterrupt {
    /** Returns true once a voice is heard. Nothing is recorded, and nothing is sent anywhere. */
    suspend fun awaitVoice(): Boolean
}

/** Decides from loudness alone. The first half second teaches it how loud Ultron's own echo is. */
internal class InterruptDetector(private val framesPerSecond: Int = 50) {
    private var frames = 0
    private var echo = 0.0
    private var loudFrames = 0

    fun hears(level: Double): Boolean {
        frames++
        if (frames <= framesPerSecond / 2) {
            echo = maxOf(echo, level)
            return false
        }
        loudFrames = if (level > maxOf(echo * 2.5, 900.0)) loudFrames + 1 else 0
        return loudFrames >= framesPerSecond * 3 / 10
    }
}

class MicrophoneInterrupt @Inject constructor(@param:ApplicationContext private val context: Context) : VoiceInterrupt {
    @SuppressLint("MissingPermission") // Checked in the first line.
    override suspend fun awaitVoice(): Boolean = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@withContext false
        // Without echo cancellation Ultron would hear himself and stop.
        if (!AcousticEchoCanceler.isAvailable()) return@withContext false
        val smallest = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (smallest <= 0) return@withContext false
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(smallest, FRAME * 4),
        )
        val canceler = AcousticEchoCanceler.create(recorder.audioSessionId)
        val suppressor = if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId) else null
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED || canceler == null) return@withContext false
            canceler.enabled = true
            suppressor?.enabled = true
            recorder.startRecording()
            val detector = InterruptDetector()
            val frame = ShortArray(FRAME)
            while (currentCoroutineContext().isActive) {
                val count = recorder.read(frame, 0, FRAME)
                if (count <= 0) return@withContext false
                val level = sqrt((0 until count).sumOf { frame[it].toDouble() * frame[it] } / count)
                if (detector.hears(level)) return@withContext true
            }
            false
        } finally {
            canceler?.release()
            suppressor?.release()
            recorder.release()
        }
    }

    private companion object {
        const val RATE = 16_000
        const val FRAME = RATE / 50
    }
}
