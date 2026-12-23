package app.ultron.assistant.core.speech

import android.content.Context
import android.net.Uri
import app.ultron.assistant.core.ErrorLog
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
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

/** A voice that the user trained from recordings, made by tools/voice/pack.py. English only: docs/MY_VOICE.md says why. It works without internet. */
@Singleton
class OwnVoice @Inject constructor(@ApplicationContext context: Context) {
    enum class Opened { DONE, NOT_A_VOICE, NO_CONSENT, TOO_BIG, NO_ROOM, SILENT }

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
                if (read(fresh) == null || !NEEDED.all { File(fresh, it).length() > 0 }) return@withLock Opened.NOT_A_VOICE
                val about = JSONObject(File(fresh, "voice.json").readText())
                if (about.optString("language") != "en") return@withLock Opened.NOT_A_VOICE
                if (!about.optBoolean("consent")) return@withLock Opened.NO_CONSENT
                trying.createNewFile()
                val voice = try { load(fresh) } catch (_: RuntimeException) { null }
                val works = voice != null && voice.generate("Hello, I am Ultron.", 0, 1f).samples.any { it > 0.01f || it < -0.01f }
                voice?.release()
                trying.delete()
                if (!works) return@withLock Opened.SILENT
                loaded?.release(); loaded = null
                folder.deleteRecursively()
                if (!fresh.renameTo(folder)) return@withLock Opened.NO_ROOM
                mutable.value = read(folder)
                Opened.DONE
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

    private fun load(from: File) = OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
        vits = OfflineTtsVitsModelConfig(model = "$from/model.onnx", tokens = "$from/tokens.txt", dataDir = "$from/espeak-ng-data"), numThreads = 2,
    )))

    /** Gives the sound in pieces while it is made. [more] returns false to stop. Returns false when nothing could be said. */
    suspend fun say(text: String, rate: Float, begin: (Int) -> Unit, more: (ShortArray) -> Boolean): Boolean = withContext(Dispatchers.Default) {
        lock.withLock {
            if (mutable.value == null) return@withLock false
            val voice = loaded ?: try { trying.createNewFile(); load(folder).also { loaded = it } } catch (_: RuntimeException) { return@withLock false } finally { trying.delete() }
            begin(voice.sampleRate())
            var said = false
            voice.generateWithCallback(text, 0, rate.coerceIn(0.4f, 2.5f)) { sound ->
                said = true
                if (more(ShortArray(sound.size) { i -> (sound[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() })) 1 else 0
            }
            said
        }
    }

    companion object {
        /** The name in the list of voices and in the settings. */
        const val ID = "ultron-own-voice"
        private const val MOST = 260_000_000L
        private val NEEDED = listOf("model.onnx", "tokens.txt", "voice.json", "espeak-ng-data/phondata", "espeak-ng-data/phontab", "espeak-ng-data/phonindex", "espeak-ng-data/en_dict")
        private val NAME = Regex("""(?:model\.onnx|tokens\.txt|voice\.json|espeak-ng-data/(?:lang/[a-z]{2,4}/)?[A-Za-z0-9_-]{1,40})""")
    }
}
