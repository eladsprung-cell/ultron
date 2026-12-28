package app.ultron.assistant.core.wake

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class WakePhrase(val id: String, val name: String, val builtIn: Boolean, /** Added to the threshold, for a model that wakes too easily, or less than 0 for one that misses. */ val stricter: Float = 0f,
    /** The same for the second model, which was trained with music and helps only while the phone plays some. Null when there is none. */ val withMusic: Float? = null,
    /** The limit of the third model, which was trained with water and other steady noise. It is the same for every sensitivity. */ val inNoise: Float? = null)

/** The wake word models that came with the app, and those the user added. */
@Singleton
class WakePhrases @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val folder = File(context.filesDir, "wake")
    private val mutable = MutableStateFlow(BUILT_IN + added())
    val all: StateFlow<List<WakePhrase>> = mutable

    private fun added() = folder.listFiles { file -> file.extension == "onnx" }.orEmpty().sortedBy { it.name }.map { file ->
        WakePhrase(file.nameWithoutExtension, File(folder, "${file.nameWithoutExtension}.name").takeIf(File::exists)?.readText() ?: file.nameWithoutExtension, false)
    }

    fun features() = WakeFeatures(asset("mel.onnx"), asset("embedding.onnx"))

    fun load(phrase: WakePhrase) = WakeModel(phrase, if (phrase.builtIn) asset("${phrase.id}.onnx") else File(folder, "${phrase.id}.onnx").readBytes())

    /** The second model of a phrase, for music. */
    fun loadForMusic(phrase: WakePhrase) = WakeModel(phrase, asset("${phrase.id}_music.onnx"))
    fun loadForNoise(phrase: WakePhrase) = WakeModel(phrase, asset("${phrase.id}_noise.onnx"))

    private fun asset(name: String) = context.assets.open("wake/$name").use { it.readBytes() }

    /** Adds a model file the user picked. Returns null when the file is not a wake word model. */
    suspend fun add(source: Uri): WakePhrase? = withContext(Dispatchers.IO) {
        val fileName = context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "wake.onnx"
        val bytes = context.contentResolver.openInputStream(source)?.use { input ->
            // Stops early, so a huge file cannot fill the memory. (readNBytes needs Android 13.)
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(16_384)
            while (out.size() <= LARGEST) {
                val read = input.read(part)
                if (read < 0) break
                out.write(part, 0, read)
            }
            out.toByteArray()
        } ?: return@withContext null
        if (bytes.size > LARGEST) return@withContext null
        val name = WakeModel.check(bytes, fileName) ?: return@withContext null
        val phrase = WakePhrase("added-${System.currentTimeMillis()}", name, false)
        folder.mkdirs()
        File(folder, "${phrase.id}.name").writeText(name)
        File(folder, "${phrase.id}.onnx").writeBytes(bytes)
        mutable.value = BUILT_IN + added()
        phrase
    }

    fun delete(phrase: WakePhrase) {
        if (phrase.builtIn) return
        File(folder, "${phrase.id}.onnx").delete()
        File(folder, "${phrase.id}.name").delete()
        mutable.value = BUILT_IN + added()
    }

    companion object {
        private const val LARGEST = 10_000_000
        val BUILT_IN = listOf(WakePhrase("hey_ultron", "Hey Ultron", true, stricter = -0.15f, withMusic = 0.55f, inNoise = 0.93f), WakePhrase("hey_ultron_he", "היי אולטרון", true, withMusic = 0.6f, inNoise = 0.95f))
    }
}
