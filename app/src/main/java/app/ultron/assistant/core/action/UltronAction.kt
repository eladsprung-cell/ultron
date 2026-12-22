package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission

data class LocalizedText(val hebrew: String, val english: String)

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
    suspend fun execute(arguments: Map<String, Any>): ActionResult
}

sealed interface ActionResult {
    data class Done(val message: LocalizedText? = null) : ActionResult
    data class Failed(val reason: LocalizedText) : ActionResult
    data class UnknownAction(val id: String) : ActionResult
    data class InvalidArguments(val names: Set<String>) : ActionResult
    data class PermissionsMissing(val permissions: Set<AppPermission>) : ActionResult
    data object NoInternet : ActionResult
    data object UnlockRequired : ActionResult
    data object ConfirmationRequired : ActionResult
}
