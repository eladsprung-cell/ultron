package app.ultron.assistant.core.speech

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.wake.AudioFeed
import app.ultron.assistant.core.wake.SAMPLE_RATE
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
    /** [missing] are the languages that need a small download before they work without internet. */
    data class Failed(val error: SpeechError, val missing: List<Language> = emptyList()) : SpeechEvent
}

data class ListenOptions(val language: SpeechLanguage, val fallback: Language, val silenceSeconds: Int, val feed: AudioFeed? = null,
    /** For dictation: gives one result after each pause, for as long as the recognizer agrees to go on. */
    val continuous: Boolean = false,
    /** How long to wait for the first word. Null is the usual time. */
    val waitSeconds: Int? = null,
    /** Without internet: which of the phone's recognizers to ask. Null when there is internet. */
    val offline: app.ultron.assistant.core.offline.OfflineEar? = null,
)

/** Turns speech into text. Stage 10 adds an offline engine beside the Android one. */
interface SpeechToText {
    /** Listens once. Cancelling the collector releases the microphone. */
    fun listen(options: ListenOptions): Flow<SpeechEvent>
}

private val STOP_WORDS = setOf("stop", "עצור", "עצרי", "תעצור", "תעצרי", "עצרו", "חלאס", "די", "enough")

/** Politely ends a conversation that goes on by itself. */
private val GOODBYES = setOf("thanks", "thank you", "no thanks", "no thank you", "thats all", "that is all", "bye", "goodbye", "never mind", "nevermind", "תודה", "תודה רבה", "לא תודה", "זהו", "זה הכל", "זה הכול", "ביי", "להתראות", "לא משנה")

internal fun isGoodbye(text: String) = text.lowercase().filter { it.isLetter() || it == ' ' }.trim() in GOODBYES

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
        var retried = false
        var silence: Job? = null
        var audio: ParcelFileDescriptor? = null
        // Older phones cannot take our sound, so the recognizer opens the microphone itself.
        var feed = options.feed?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }
        if (feed == null) options.feed?.close()

        fun finish(event: SpeechEvent) {
            trySend(event)
            close()
        }

        // "Stop" alone cancels on every way the listening can end, not only in onResults.
        fun ended(text: String) = if (!options.continuous && isStopWord(text)) SpeechEvent.Cancelled else SpeechEvent.Final(text)

        // The recognizer decides by itself when speech ended, and may ignore our setting. This timer
        // makes a shorter setting always work.
        fun restartSilenceTimer() {
            silence?.cancel()
            silence = launch {
                delay(if (options.continuous) CONTINUOUS_WAIT_MILLIS else options.silenceSeconds * 1_000L)
                feed?.close()
                recognizer?.stopListening()
                delay(RESULT_WAIT_MILLIS)
                finish(if (heard.isBlank()) SpeechEvent.Failed(SpeechError.NOTHING_HEARD) else ended(heard))
            }
        }

        fun start() {
            val attempt = waiting.first()
            recognizer?.destroy()
            audio?.close()
            audio = feed?.read()
            val onDevice = options.offline == app.ultron.assistant.core.offline.OfflineEar.ON_DEVICE && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            recognizer = (if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { trySend(SpeechEvent.Ready) }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = VoiceLevel.heard(rmsdB)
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

                    override fun onSegmentResults(results: Bundle) {
                        val text = results.bestText().ifBlank { heard }
                        heard = ""
                        silence?.cancel()
                        if (text.isNotBlank()) trySend(SpeechEvent.Final(text))
                    }

                    override fun onEndOfSegmentedSession() {
                        // Words still waiting as a partial were already written live into the field. Keep them.
                        if (heard.isNotBlank()) trySend(SpeechEvent.Final(heard))
                        close()
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results.bestText().ifBlank { heard }
                        finish(
                            when {
                                text.isBlank() -> SpeechEvent.Failed(SpeechError.NOTHING_HEARD)
                                !options.continuous && isStopWord(text) -> SpeechEvent.Cancelled
                                else -> SpeechEvent.Final(text)
                            },
                        )
                    }

                    override fun onError(error: Int) {
                        val languageProblem = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                        when {
                            heard.isNotBlank() -> finish(ended(heard))
                            // Not every recognizer accepts sound from an app. The user can still talk to it directly.
                            feed != null && error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                feed?.refused = true
                                feed?.close()
                                feed = null
                                start()
                            }
                            // The phone's speech service sometimes drops the connection, often after an update. Asking again helps.
                            !retried && error in PASSING -> {
                                retried = true
                                launch {
                                    delay(RETRY_MILLIS)
                                    start()
                                }
                            }
                            languageProblem && waiting.size > 1 -> {
                                waiting.removeAt(0)
                                start()
                            }
                            else -> finish(SpeechEvent.Failed(error.toSpeechError()))
                        }
                    }
                })
                startListening(intent(attempt, options, audio))
            }
        }

        start()
        // A recognizer that reads from an app may never notice that nobody speaks.
        val nobody = launch {
            if (options.continuous) return@launch
            delay(options.waitSeconds?.let { it * 1_000L } ?: (NOBODY_MILLIS + options.silenceSeconds * 1_000L))
            if (heard.isBlank()) finish(SpeechEvent.Failed(SpeechError.NOTHING_HEARD))
        }
        awaitClose {
            nobody.cancel()
            VoiceLevel.quiet()
            silence?.cancel()
            feed?.close()
            audio?.close()
            recognizer?.destroy()
        }
    }.flowOn(Dispatchers.Main)

    private fun intent(attempt: Attempt, options: ListenOptions, audio: ParcelFileDescriptor?) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, attempt.tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (options.offline != null) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, if (options.continuous) PAUSE_MILLIS else options.silenceSeconds * 1_000)
            // Curses arrive as they were said. Android hides them with stars unless asked not to.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) putExtra(RecognizerIntent.EXTRA_MASK_OFFENSIVE_WORDS, false)
            if (options.continuous && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
            }
            if (audio != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            }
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
        const val RETRY_MILLIS = 400L
        val PASSING = setOf(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT)
        const val NOBODY_MILLIS = 6_000L
        const val PAUSE_MILLIS = 900
        const val CONTINUOUS_WAIT_MILLIS = 4_000L
    }
}
