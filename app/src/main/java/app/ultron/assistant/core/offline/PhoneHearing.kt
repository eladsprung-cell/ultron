package app.ultron.assistant.core.offline

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How to ask the phone's recognizer to work without internet. */
enum class OfflineEar { USUAL, ON_DEVICE }

/** [installed] works now. [offered] can be downloaded by the phone's own speech service. */
data class PhoneLanguages(val installed: Map<Language, OfflineEar>, val offered: Map<Language, OfflineEar>)

/** What the phone's own recognizer can hear without internet. */
interface PhoneHearing {
    /** Null when the phone does not tell. Android has this question since version 13. */
    suspend fun languages(): PhoneLanguages?
    /** Asks the phone's speech service to download a language. It may ask the user first. */
    suspend fun download(language: Language)
}

@Singleton
class AndroidPhoneHearing @Inject constructor(@param:ApplicationContext private val context: Context) : PhoneHearing {
    /** The phone is not asked again for every sentence. */
    @Volatile private var known: PhoneLanguages? = null
    @Volatile private var knownAt = 0L

    override suspend fun languages(): PhoneLanguages? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        known?.takeIf { System.nanoTime() - knownAt < KEEP_NANOS }?.let { return it }
        val answers = OfflineEar.entries.mapNotNull { ear -> ask(ear)?.let { ear to it } }
        if (answers.isEmpty()) return null
        fun which(list: (RecognitionSupport) -> List<String>) = buildMap {
            for ((ear, support) in answers) list(support).mapNotNull { Language.of(it) }.forEach { putIfAbsent(it, ear) }
        }
        return PhoneLanguages(which { it.installedOnDeviceLanguages }, which { it.supportedOnDeviceLanguages }).also { known = it; knownAt = System.nanoTime() }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun ask(ear: OfflineEar): RecognitionSupport? = withContext(Dispatchers.Main) {
        val recognizer = recognizer(ear) ?: return@withContext null
        try {
            val answer = CompletableDeferred<RecognitionSupport?>()
            recognizer.checkRecognitionSupport(request(null), context.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) { answer.complete(support) }
                override fun onError(error: Int) { answer.complete(null) }
            })
            withTimeoutOrNull(ANSWER_MILLIS) { answer.await() }
        } catch (problem: RuntimeException) {
            if (problem is kotlinx.coroutines.CancellationException) throw problem
            ErrorLog.note("speech languages", problem)
            null
        } finally {
            recognizer.destroy()
        }
    }

    override suspend fun download(language: Language) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val ear = languages()?.offered?.get(language) ?: return
        withContext(Dispatchers.Main) {
            val recognizer = recognizer(ear) ?: return@withContext
            try {
                recognizer.triggerModelDownload(request(language))
                known = null
                kotlinx.coroutines.delay(ANSWER_MILLIS) // The request must arrive before the connection closes.
            } catch (problem: RuntimeException) {
                if (problem is kotlinx.coroutines.CancellationException) throw problem
                ErrorLog.note("speech download", problem)
            } finally {
                recognizer.destroy()
            }
        }
    }

    private fun recognizer(ear: OfflineEar): SpeechRecognizer? = when {
        ear == OfflineEar.USUAL -> if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else -> null
    }

    private fun request(language: Language?) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        language?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it.tag) }
    }

    private companion object { const val ANSWER_MILLIS = 1_500L; const val KEEP_NANOS = 120_000_000_000L }
}
