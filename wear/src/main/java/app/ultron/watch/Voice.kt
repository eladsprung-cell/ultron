package app.ultron.watch

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The watch's own voice. It starts only when the first answer is read aloud. */
class Voice(private val context: Context) {
    private val talking = MutableStateFlow(false)
    private val without = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = talking
    /** The watch has no voice for the language of the last answer. */
    val missing: StateFlow<Boolean> = without
    private var engine: TextToSpeech? = null
    private var ready = false
    private var next: Pair<String, Boolean>? = null

    fun say(text: String, hebrew: Boolean) {
        next = text to hebrew
        if (ready) return speak()
        if (engine == null) engine = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) { ready = true; speak() } else without.value = true }
    }

    private fun speak() {
        val voice = engine ?: return
        val (text, hebrew) = next ?: return
        next = null
        without.value = voice.setLanguage(if (hebrew) Locale.forLanguageTag("he-IL") else Locale.US) < TextToSpeech.LANG_AVAILABLE
        if (without.value) return
        voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { talking.value = true }
            override fun onDone(id: String?) { talking.value = false }
            @Deprecated("Android still calls it") override fun onError(id: String?) { talking.value = false }
            override fun onStop(id: String?, interrupted: Boolean) { talking.value = false }
        })
        voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer")
    }

    fun stop() {
        next = null
        engine?.stop()
        talking.value = false
    }

    fun close() { engine?.shutdown(); engine = null; ready = false }
}
