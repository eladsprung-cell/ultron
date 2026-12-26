package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.speech.Language

data class LocalizedText(val hebrew: String, val english: String) {
    fun inLanguage(language: Language) = if (language == Language.HEBREW) hebrew else english
}

enum class ParameterType { TEXT, NUMBER, BOOLEAN }

data class ActionParameter(
    val name: String,
    val type: ParameterType,
    val description: LocalizedText,
    val required: Boolean = true,
)

data class ActionDefinition(
    val id: String,
    val description: LocalizedText,
    val parameters: List<ActionParameter> = emptyList(),
    val requiredPermissions: Set<AppPermission> = emptySet(),
    val needsInternet: Boolean = false,
    val needsUnlock: Boolean = false,
    val needsConfirmation: Boolean = false,
    /** While the phone is locked, the user's choice in Settings decides how much is told. */
    val lockChoice: Boolean = false,
)

/** One thing Ultron can do. Only [ActionRegistry] may call [execute], after its safety checks. */
interface UltronAction {
    val definition: ActionDefinition

    /** Works out exactly what would happen, so that a confirmation names the real target. */
    suspend fun prepare(arguments: Map<String, Any>): Preparation = Preparation.Ready(arguments)

    suspend fun execute(arguments: Map<String, Any>): ActionResult
}

/** [question] is the full question once this one was picked, for a list of several steps. */
data class Choice(val label: LocalizedText, val arguments: Map<String, Any>, val question: LocalizedText? = null) {
    constructor(label: String, arguments: Map<String, Any>, question: LocalizedText? = null) : this(LocalizedText(label, label), arguments, question)
}

sealed interface Preparation {
    /** [clear] means that the user's own words leave no doubt. It counts only for their voice or typing, never for the AI. */
    /** [harmless] means that this case never needs a yes, whoever asked. Only the code of the action decides that. */
    data class Ready(
        val arguments: Map<String, Any>, val question: LocalizedText? = null, val clear: Boolean = false, val harmless: Boolean = false,
    ) : Preparation
    data class Rejected(val reason: LocalizedText) : Preparation
    /** Several things fit, such as two contacts called Dani. The user picks one. */
    data class Choose(val question: LocalizedText, val options: List<Choice>) : Preparation
    /** The sentence fits this action, but what it names does not exist. It probably means something else. */
    data class NotUnderstood(val reason: LocalizedText) : Preparation
}

/** A question for the user. Only [ActionRegistry] can create one, so nothing can fake a "yes". */
class PendingAction internal constructor(
    internal val action: UltronAction,
    internal val arguments: Map<String, Any>,
    val question: LocalizedText,
)

/** Like [PendingAction], for a question with several answers. */
class PendingChoice internal constructor(
    internal val action: UltronAction,
    val question: LocalizedText,
    val options: List<Choice>,
)

/** What would happen, before anything does. */
sealed interface Preview {
    data class Ready(val pending: PendingAction, val asks: Boolean) : Preview
    data class Choose(val pending: PendingChoice, val asks: Boolean) : Preview
    data class Not(val result: ActionResult) : Preview
}

sealed interface ActionResult {
    /** [isPrivate] results are shown on the phone and never sent to the cloud AI. A [shared] one becomes a part of the talk with it. [at] is the moment it is about, when a choice may have changed the one that was said. */
    data class Done(val message: LocalizedText? = null, val isPrivate: Boolean = false, val shared: Boolean = false, val at: java.time.LocalDateTime? = null) : ActionResult
    data class Failed(val reason: LocalizedText) : ActionResult
    data class UnknownAction(val id: String) : ActionResult
    data class InvalidArguments(val names: Set<String>) : ActionResult
    data class PermissionsMissing(val permissions: Set<AppPermission>) : ActionResult
    data object NoInternet : ActionResult
    data object UnlockRequired : ActionResult
    data class ConfirmationRequired(val pending: PendingAction) : ActionResult
    data class ChoiceRequired(val pending: PendingChoice) : ActionResult
    data class NotUnderstood(val reason: LocalizedText) : ActionResult
}
