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
)

/** One thing Ultron can do. Only [ActionRegistry] may call [execute], after its safety checks. */
interface UltronAction {
    val definition: ActionDefinition

    /** Works out exactly what would happen, so that a confirmation names the real target. */
    suspend fun prepare(arguments: Map<String, Any>): Preparation = Preparation.Ready(arguments)

    suspend fun execute(arguments: Map<String, Any>): ActionResult
}

sealed interface Preparation {
    data class Ready(val arguments: Map<String, Any>, val question: LocalizedText? = null) : Preparation
    data class Rejected(val reason: LocalizedText) : Preparation
}

/** A question for the user. Only [ActionRegistry] can create one, so nothing can fake a "yes". */
class PendingAction internal constructor(
    internal val action: UltronAction,
    internal val arguments: Map<String, Any>,
    val question: LocalizedText,
)

sealed interface ActionResult {
    /** [isPrivate] results are shown on the phone and never sent to the cloud AI. */
    data class Done(val message: LocalizedText? = null, val isPrivate: Boolean = false) : ActionResult
    data class Failed(val reason: LocalizedText) : ActionResult
    data class UnknownAction(val id: String) : ActionResult
    data class InvalidArguments(val names: Set<String>) : ActionResult
    data class PermissionsMissing(val permissions: Set<AppPermission>) : ActionResult
    data object NoInternet : ActionResult
    data object UnlockRequired : ActionResult
    data class ConfirmationRequired(val pending: PendingAction) : ActionResult
}
