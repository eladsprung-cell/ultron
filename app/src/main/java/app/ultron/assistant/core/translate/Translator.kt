package app.ultron.assistant.core.translate

import app.ultron.assistant.core.speech.Language
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Translated {
    data class Text(val text: String) : Translated
    /** The language files are not on the phone yet, and could not be downloaded now. */
    data object NoModel : Translated
    data object Failed : Translated
}

interface Translator { suspend fun translate(text: String, from: Language, to: Language): Translated }

/** Google's ML Kit. It is free and translates on the phone, so what is said does not leave it. Needs the internet once, for the language files. */
@Singleton
class PhoneTranslator @Inject constructor() : Translator {
    // Used from several threads at once (offline chat and model downloads).
    private val ready = java.util.concurrent.ConcurrentHashMap<Pair<Language, Language>, com.google.mlkit.nl.translate.Translator>()
    private fun Language.code() = if (this == Language.HEBREW) TranslateLanguage.HEBREW else TranslateLanguage.ENGLISH

    override suspend fun translate(text: String, from: Language, to: Language): Translated {
        if (from == to) return Translated.Text(text)
        val engine = ready.computeIfAbsent(from to to) { Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from.code()).setTargetLanguage(to.code()).build()) }
        withTimeoutOrNull(120_000) { engine.downloadModelIfNeeded(DownloadConditions.Builder().build()).result() }?.getOrNull() ?: return Translated.NoModel
        return withTimeoutOrNull(20_000) { engine.translate(text).result() }?.getOrNull()?.let { Translated.Text(it as String) } ?: Translated.Failed
    }

    private suspend fun Task<*>.result(): Result<Any> = suspendCancellableCoroutine { waiting ->
        addOnCompleteListener { if (waiting.isActive) waiting.resume(if (it.isSuccessful) Result.success(it.result ?: Unit) else Result.failure(it.exception ?: IllegalStateException())) }
    }
}
