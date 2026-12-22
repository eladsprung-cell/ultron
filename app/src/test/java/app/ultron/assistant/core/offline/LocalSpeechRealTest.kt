package app.ultron.assistant.core.offline

import app.ultron.assistant.core.speech.Language
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The real models with recordings of real people. It runs only where the large files are:
 * ULTRON_NATIVE is the folder of sherpa-onnx's desktop library, and ULTRON_ASR has the folders he and en,
 * each with the model, sound.wav (16 kHz, 16 bits) and text.txt.
 */
class LocalSpeechRealTest {
    @Test fun `the app's own setup understands Hebrew and English`() {
        val root = System.getenv("ULTRON_ASR")
        assumeTrue(root != null)
        for ((language, name) in listOf(Language.HEBREW to "he", Language.ENGLISH to "en")) {
            val folder = File(root!!, name)
            val recognizer = OnlineRecognizer(config = SherpaHearing.config(folder, language))
            val bytes = File(folder, "sound.wav").readBytes()
            val shorts = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().let { b -> ShortArray(b.remaining()).also(b::get) }
            val stream = SherpaHearing.stream(recognizer)
            shorts.toList().chunked(1_600).forEach { piece -> stream.add(FloatArray(piece.size) { piece[it] / 32_768f }) }
            val heard = stream.finish()
            val right = File(folder, "text.txt").readText()
            println("$name: $heard")
            assertTrue(heard, wrongWords(right, heard) * 4 <= right.split(' ').size)
            recognizer.release()
        }
    }
}
