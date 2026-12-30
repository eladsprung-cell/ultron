package app.ultron.assistant.core.speech

import android.content.Context
import android.net.Uri
import app.ultron.assistant.core.ErrorLog
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The user's own voice. English only: docs/MY_VOICE.md says why. It works without internet. There are two kinds of files:
 * a voice that was trained for hours (tools/voice/pack.py), and one that follows a short recording inside the file (tools/voice/copy_voice.py).
 */
@Singleton
class OwnVoice @Inject constructor(@ApplicationContext context: Context) {
    enum class Opened { DONE, SLOW, NOT_A_VOICE, TOO_BIG, NO_ROOM, SILENT }

    private val folder = File(context.filesDir, "own_voice")
    private val fresh = File(context.filesDir, "own_voice_new")
    /** Stands there while the voice is being loaded. A file that closed the whole app is not tried again. */
    private val trying = File(context.filesDir, "own_voice_trying")
    private val content = context.contentResolver
    private val lock = Mutex()
    private var loaded: OfflineTts? = null
    private val mutable = MutableStateFlow(read(folder))
    /** The name of the voice, or null without one. */
    val name: StateFlow<String?> = mutable

    /** Such a voice has no speed of its own, and a new start in the middle of a sentence can swallow a word. So the player sets the speed, and it gets whole texts. */
    val follows: Boolean get() = copied(folder)

    init {
        // Everything here is a file of Ultron's own, so nothing of the user's is lost: the packed voice is still where it came from.
        if (trying.exists()) { ErrorLog.note("own voice: could not be loaded"); trying.delete(); folder.deleteRecursively(); mutable.value = null }
        fresh.deleteRecursively()
    }

    private fun read(from: File): String? = runCatching { JSONObject(File(from, "voice.json").readText()).takeIf { it.optInt("ultron_voice") == 1 }?.optString("name")?.filterNot(Char::isISOControl)?.trim()?.take(30)?.ifEmpty { null } }.getOrNull()

    suspend fun open(uri: Uri): Opened = withContext(Dispatchers.IO) {
        lock.withLock {
            fresh.deleteRecursively()
            try {
                val problem = unpack(uri)
                if (problem != null) return@withLock problem
                if (read(fresh) == null || !(if (copied(fresh)) COPIED else NEEDED).all { File(fresh, it).length() > 0 }) return@withLock Opened.NOT_A_VOICE
                val about = JSONObject(File(fresh, "voice.json").readText())
                if (about.optString("language") != "en") return@withLock Opened.NOT_A_VOICE
                trying.createNewFile()
                val voice = try { load(fresh) } catch (_: RuntimeException) { null }
                val began = System.nanoTime()
                val sound = voice?.let { speak(it, fresh, "Hello, I am Ultron. This is a short test.", 1f, Pieces { 1 }) }
                val took = (System.nanoTime() - began) / 1e9
                val works = sound != null && sound.samples.any { it > 0.01f || it < -0.01f }
                voice?.release()
                trying.delete()
                if (!works) return@withLock Opened.SILENT
                loaded?.release(); loaded = null
                folder.deleteRecursively()
                if (!fresh.renameTo(folder)) return@withLock Opened.NO_ROOM
                mutable.value = read(folder)
                // Slower than it speaks means gaps between the words.
                if (took > sound.samples.size.toDouble() / sound.sampleRate) Opened.SLOW else Opened.DONE
            } catch (_: IOException) { Opened.NO_ROOM } finally { fresh.deleteRecursively() }
        }
    }

    /** Null when everything arrived. Only names that a voice has are written, and never outside the folder. */
    private fun unpack(uri: Uri): Opened? {
        val raw = try { content.openInputStream(uri) } catch (_: Exception) { null } ?: return Opened.NOT_A_VOICE
        var left = MOST; var files = 0
        ZipInputStream(raw.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (!NAME.matches(entry.name) || ++files > 200) return Opened.NOT_A_VOICE
                val target = File(fresh, entry.name)
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val part = ByteArray(64 * 1024)
                    while (true) { val count = zip.read(part); if (count < 0) break; left -= count; if (left < 0) return Opened.TOO_BIG; out.write(part, 0, count) }
                }
            }
        }
        return if (files == 0) Opened.NOT_A_VOICE else null
    }

    suspend fun delete() = withContext(Dispatchers.IO) { lock.withLock { loaded?.release(); loaded = null; folder.deleteRecursively(); mutable.value = null } }

    /** A voice that follows a short recording, and not one that was trained. */
    private fun copied(from: File) = runCatching { JSONObject(File(from, "voice.json").readText()).optString("kind") == "copied" }.getOrDefault(false)

    private fun load(from: File) = if (copied(from)) OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
        pocket = OfflineTtsPocketModelConfig(
            lmFlow = "$from/lm_flow.int8.onnx", lmMain = "$from/lm_main.int8.onnx", encoder = "$from/encoder.onnx", decoder = "$from/decoder.int8.onnx",
            textConditioner = "$from/text_conditioner.onnx", vocabJson = "$from/vocab.json", tokenScoresJson = "$from/token_scores.json",
        ), numThreads = 4,
    ))) else OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
        vits = OfflineTtsVitsModelConfig(model = "$from/model.onnx", tokens = "$from/tokens.txt", dataDir = "$from/espeak-ng-data"), numThreads = 2,
    )))

    private fun speak(voice: OfflineTts, from: File, text: String, rate: Float, piece: Pieces): GeneratedAudio {
        if (!copied(from)) return voice.generateWithCallback(text, 0, rate, piece)
        val sound = readWav(File(from, "reference.wav").readBytes()) ?: throw IOException("reference")
        // The same seed each time: the voice changes less from one sentence to the next.
        return voice.generateWithConfigAndCallback(text, GenerationConfig(
            speed = rate, referenceAudio = FloatArray(sound.samples.size) { sound.samples[it] / 32_768f }, referenceSampleRate = sound.sampleRate, numSteps = 5,
            extra = mapOf("max_reference_audio_len" to "30", "seed" to "4", "temperature" to "0.7"),
        ), piece)
    }

    /** Gives the sound in pieces while it is made. [more] returns false to stop. Returns false when nothing could be said. */
    suspend fun say(text: String, rate: Float, begin: (Int) -> Unit, more: (ShortArray) -> Boolean): Boolean = withContext(Dispatchers.Default) {
        lock.withLock {
            if (mutable.value == null) return@withLock false
            val voice = loaded ?: try { trying.createNewFile(); load(folder).also { loaded = it } } catch (_: RuntimeException) { return@withLock false } finally { trying.delete() }
            begin(voice.sampleRate())
            var said = false
            speak(voice, folder, text, rate.coerceIn(0.4f, 2.5f), Pieces { sound ->
                said = true
                if (more(ShortArray(sound.size) { i -> (sound[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() })) 1 else 0
            })
            said
        }
    }

    /**
     * sherpa-onnx looks for a method "invoke" that takes the sound itself. A lambda of today's Kotlin has only the one that takes any object,
     * and then Android closes the whole app in the middle of the first word. So this has to be a class with a name, and never a lambda.
     */
    private class Pieces(private val take: (FloatArray) -> Int) : (FloatArray) -> Int { override fun invoke(samples: FloatArray): Int = take(samples) }

    companion object {
        /** The name in the list of voices and in the settings. */
        const val ID = "ultron-own-voice"
        private const val MOST = 260_000_000L
        private val NEEDED = listOf("model.onnx", "tokens.txt", "voice.json", "espeak-ng-data/phondata", "espeak-ng-data/phontab", "espeak-ng-data/phonindex", "espeak-ng-data/en_dict")
        private val COPIED = listOf("voice.json", "reference.wav", "lm_flow.int8.onnx", "lm_main.int8.onnx", "encoder.onnx", "decoder.int8.onnx", "text_conditioner.onnx", "vocab.json", "token_scores.json")
        private val NAME = Regex("""(?:model\.onnx|tokens\.txt|voice\.json|reference\.wav|(?:lm_flow|lm_main|decoder)\.int8\.onnx|encoder\.onnx|text_conditioner\.onnx|vocab\.json|token_scores\.json|LICENSE|espeak-ng-data/(?:lang/[a-z]{2,4}/)?[A-Za-z0-9_-]{1,40})""")
    }
}
