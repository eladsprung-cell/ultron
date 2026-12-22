package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission
import javax.inject.Inject
import javax.inject.Singleton

/** What the registry needs to know about the phone before it runs an action. */
interface DeviceState {
    fun isGranted(permission: AppPermission): Boolean
    fun isOnline(): Boolean
    fun isLocked(): Boolean
}

/**
 * The single list of everything Ultron can do. Voice, chat, the cloud AI, routines and widgets
 * all go through [run], so the safety checks live here and cannot be skipped by a caller.
 */
@Singleton
class ActionRegistry @Inject constructor(
    actions: Set<@JvmSuppressWildcards UltronAction>,
    private val device: DeviceState,
) {
    private val byId: Map<String, UltronAction>

    init {
        actions.forEach { validate(it.definition) }
        val duplicates = actions.groupingBy { it.definition.id }.eachCount().filterValues { it > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate action IDs: $duplicates" }
        byId = actions.associateBy { it.definition.id }
    }

    val definitions: List<ActionDefinition> = byId.values.map { it.definition }.sortedBy { it.id }

    fun find(id: String): ActionDefinition? = byId[id]?.definition

    /** [userConfirmed] may be true only after the user said or tapped yes to this exact action. */
    suspend fun run(
        id: String,
        arguments: Map<String, Any> = emptyMap(),
        userConfirmed: Boolean = false,
    ): ActionResult {
        val action = byId[id] ?: return ActionResult.UnknownAction(id)
        val definition = action.definition

        val invalid = invalidArguments(definition, arguments)
        if (invalid.isNotEmpty()) return ActionResult.InvalidArguments(invalid)

        val missing = definition.requiredPermissions.filterNot(device::isGranted).toSet()
        if (missing.isNotEmpty()) return ActionResult.PermissionsMissing(missing)

        if (definition.needsInternet && !device.isOnline()) return ActionResult.NoInternet
        if (definition.needsUnlock && device.isLocked()) return ActionResult.UnlockRequired
        if (definition.needsConfirmation && !userConfirmed) return ActionResult.ConfirmationRequired

        return action.execute(arguments)
    }

    private fun invalidArguments(definition: ActionDefinition, arguments: Map<String, Any>): Set<String> {
        val known = definition.parameters.associateBy { it.name }
        val unknown = arguments.keys - known.keys
        val wrong = definition.parameters.filter { parameter ->
            when (val value = arguments[parameter.name]) {
                null -> parameter.required
                else -> !parameter.type.accepts(value)
            }
        }
        return unknown + wrong.map { it.name }
    }

    private fun ParameterType.accepts(value: Any) = when (this) {
        ParameterType.TEXT -> value is String
        ParameterType.NUMBER -> value is Number
        ParameterType.BOOLEAN -> value is Boolean
    }

    private fun validate(definition: ActionDefinition) {
        require(ID_FORMAT.matches(definition.id)) { "Bad action ID: '${definition.id}'" }
        requireText(definition.id, definition.description)
        definition.parameters.forEach { requireText("${definition.id}.${it.name}", it.description) }
        val names = definition.parameters.map { it.name }
        require(names.size == names.toSet().size) { "Duplicate parameters in ${definition.id}" }
    }

    private fun requireText(owner: String, text: LocalizedText) {
        require(text.hebrew.isNotBlank() && text.english.isNotBlank()) {
            "$owner needs a Hebrew and an English description"
        }
    }

    private companion object {
        /** Letters, digits and underscores only, which is also safe as a cloud function name. */
        val ID_FORMAT = Regex("[a-z][a-z0-9_]{1,63}")
    }
}
