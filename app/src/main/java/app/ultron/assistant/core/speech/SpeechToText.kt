package app.ultron.assistant.core.speech

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.ultron.assistant.core.settings.SpeechLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

enum class SpeechError { NO_PERMISSION, NOT_AVAILABLE, NOTHING_HEARD, OFFLINE, LANGUAGE_MISSING, BUSY, FAILED }

sealed interface SpeechEvent {
    data object Ready : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent
    /** The user said only "Stop" / "עצור". */
    data object Cancelled : SpeechEvent
    data class Failed(val error: SpeechError) : SpeechEvent
}

data class ListenOptions(val language: SpeechLanguage, val fallback: Language, val silenceSeconds: Int)

/** Turns speech into text. Stage 10 adds an offline engine beside the Android one. */
interface SpeechToText {
    /** Listens once. Cancelling the collector releases the microphone. */
    fun listen(options: ListenOptions): Flow<SpeechEvent>
}

private val STOP_WORDS = setOf("stop", "עצור", "עצרי", "תעצור", "תעצרי", "עצרו")

internal fun isStopWord(text: String) = text.lowercase().filter { it.isLetter() || it == ' ' }.trim() in STOP_WORDS

/** One way to ask the recognizer. Later entries are tried when the phone rejects earlier ones. */
internal data class Attempt(val tag: String, val switchLanguages: Boolean)

internal fun attempts(options: ListenOptions, sdk: Int = Build.VERSION.SDK_INT): List<Attempt> {
    val language = when (options.language) {
        SpeechLanguage.HEBREW -> Language.HEBREW
        SpeechLanguage.ENGLISH -> Language.ENGLISH
        SpeechLanguage.AUTO -> options.fallback
    }
    // Some recognizers know Hebrew only by its old code.
    val tags = if (language == Language.HEBREW) listOf("he-IL", "iw-IL") else listOf(language.tag)
    val switching = options.language == SpeechLanguage.AUTO && sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    return (if (switching) listOf(Attempt(tags.first(), true)) else emptyList()) + tags.map { Attempt(it, false) }
}

@Singleton
class AndroidSpeechToText @Inject constructor(@param:ApplicationContext private val context: Context) : SpeechToText {

    override fun listen(options: ListenOptions): Flow<SpeechEvent> = callbackFlow {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            trySend(SpeechEvent.Failed(SpeechError.NO_PERMISSION))
            close()
            awaitClose()
            return@callbackFlow
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            trySend(SpeechEvent.Failed(SpeechError.NOT_AVAILABLE))
            close()
            awaitClose()
            return@callbackFlow
        }

        val waiting = attempts(options).toMutableList()
        var recognizer: SpeechRecognizer? = null
        var heard = ""
        var silence: Job? = null

        fun finish(event: SpeechEvent) {
            trySend(event)
            close()
        }

        // The recognizer decides by itself when speech ended, and may ignore our setting. This timer
        // makes a shorter setting always work.
        fun restartSilenceTimer() {
            silence?.cancel()
            silence = launch {
                delay(options.silenceSeconds * 1_000L)
                recognizer?.stopListening()
                delay(RESULT_WAIT_MILLIS)
                finish(if (heard.isBlank()) SpeechEvent.Failed(SpeechError.NOTHING_HEARD) else SpeechEvent.Final(heard))
            }
        }

        fun start() {
            val attempt = waiting.removeAt(0)
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { trySend(SpeechEvent.Ready) }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onPartialResults(results: Bundle?) {
                        val text = results.bestText()
                        if (text.isBlank() || text == heard) return
                        heard = text
                        trySend(SpeechEvent.Partial(text))
                        restartSilenceTimer()
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results.bestText().ifBlank { heard }
                        finish(
                            when {
                                text.isBlank() -> SpeechEvent.Failed(SpeechError.NOTHING_HEARD)
                                isStopWord(text) -> SpeechEvent.Cancelled
                                else -> SpeechEvent.Final(text)
                            },
                        )
                    }

                    override fun onError(error: Int) {
                        val languageProblem = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                        when {
                            heard.isNotBlank() -> finish(SpeechEvent.Final(heard))
                            languageProblem && waiting.isNotEmpty() -> start()
                            else -> finish(SpeechEvent.Failed(error.toSpeechError()))
                        }
                    }
                })
                startListening(intent(attempt, options))
            }
        }

        start()
        awaitClose {
            silence?.cancel()
            recognizer?.destroy()
        }
    }.flowOn(Dispatchers.Main)

    private fun intent(attempt: Attempt, options: ListenOptions) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, attempt.tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, options.silenceSeconds * 1_000)
            if (attempt.switchLanguages && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val both = arrayListOf(Language.HEBREW.tag, Language.ENGLISH.tag)
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, both)
                putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, both)
            }
        }

    private fun Bundle?.bestText() =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()

    private fun Int.toSpeechError() = when (this) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechError.NO_PERMISSION
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechError.NOTHING_HEARD
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SpeechError.OFFLINE
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechError.LANGUAGE_MISSING
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> SpeechError.BUSY
        else -> SpeechError.FAILED
    }

    private companion object {
        const val RESULT_WAIT_MILLIS = 2_500L
    }
}
