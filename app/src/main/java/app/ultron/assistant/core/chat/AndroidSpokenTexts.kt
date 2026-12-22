package app.ultron.assistant.core.chat

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.speech.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidSpokenTexts @Inject constructor(@param:ApplicationContext private val context: Context) : SpokenTexts {
    override val screenLanguage: Language
        get() = Language.of(AppCompatDelegate.getApplicationLocales()[0]?.language)
            ?: Language.of(context.resources.configuration.locales[0].language)
            ?: Language.ENGLISH

    override fun error(error: BrainError, language: Language) = text(error.message(), language)

    override fun result(result: ActionResult, language: Language): String = when (result) {
        is ActionResult.Done -> result.message?.inLanguage(language) ?: text(R.string.action_done, language)
        is ActionResult.Failed -> result.reason.inLanguage(language)
        is ActionResult.NotUnderstood -> result.reason.inLanguage(language)
        is ActionResult.PermissionsMissing ->
            text(R.string.action_permission, language, result.permissions.joinToString { text(it.title, language) })
        ActionResult.NoInternet -> text(R.string.action_offline, language)
        ActionResult.UnlockRequired -> text(R.string.action_locked, language)
        is ActionResult.UnknownAction, is ActionResult.InvalidArguments, is ActionResult.ConfirmationRequired,
        is ActionResult.ChoiceRequired ->
            text(R.string.action_unclear, language)
    }

    private fun text(@StringRes id: Int, language: Language, vararg arguments: Any): String {
        val configuration = Configuration(context.resources.configuration).apply { setLocale(language.locale) }
        return context.createConfigurationContext(configuration).getString(id, *arguments)
    }
}

@StringRes
fun BrainError.message() = when (this) {
    BrainError.NO_KEY -> R.string.brain_err_no_key
    BrainError.WRONG_KEY -> R.string.brain_err_wrong_key
    BrainError.LIMIT -> R.string.brain_err_limit
    BrainError.OFFLINE -> R.string.brain_err_offline
    BrainError.REGION -> R.string.brain_err_region
    BrainError.BLOCKED -> R.string.brain_err_blocked
    BrainError.NO_MODEL -> R.string.brain_err_no_model
    BrainError.SERVER -> R.string.brain_err_server
    BrainError.REJECTED -> R.string.brain_err_rejected
    BrainError.EMPTY -> R.string.brain_err_empty
    BrainError.LIVE_INFO -> R.string.brain_err_live
    BrainError.PHONE_MODEL -> R.string.brain_err_phone
    BrainError.NO_TRANSLATION -> R.string.brain_err_translation
}
