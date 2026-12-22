package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission
import javax.inject.Inject
import javax.inject.Singleton

/** What the registry needs to know about the phone before it runs an action. */
interface DeviceState {
    fun isGranted(permission: AppPermission): Boolean
    fun isOnline(): Boolean
    fun isLocked(): Boolean
    /** Shows Android's own unlock screen and waits. Ultron never sees the PIN. True only when the phone was really unlocked. */
    suspend fun unlock(): Boolean = false
}

/**
 * The single list of everything Ultron can do. Voice, chat, the cloud AI, routines and widgets
 * all go through [run], so the safety checks live here and cannot be skipped by a caller.
 */
@Singleton
class ActionRegistry @Inject constructor(
    actions: Set<@JvmSuppressWildcards UltronAction>,
    private val device: DeviceState,
    private val gate: Gate = OpenGate,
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

    val kids get() = gate.kids
    val kidsChat get() = gate.kidsChat

    /**
     * [byUser] is true only when the user's own words or finger chose this action. [unattended] is a
     * routine: nobody is there to unlock the phone, so it is never asked for. A grown-up made the
     * routine, so it also runs in Kids Mode.
     */
    suspend fun run(id: String, arguments: Map<String, Any> = emptyMap(), byUser: Boolean = false, unattended: Boolean = false): ActionResult {
        val action = byId[id] ?: return ActionResult.UnknownAction(id)
        val invalid = invalidArguments(action.definition, arguments)
        if (invalid.isNotEmpty()) return ActionResult.InvalidArguments(invalid)
        blockedBy(action.definition, unattended)?.let { return it }

        return when (val prepared = action.prepare(arguments)) {
            is Preparation.Rejected -> ActionResult.Failed(prepared.reason)
            is Preparation.NotUnderstood -> ActionResult.NotUnderstood(prepared.reason)
            is Preparation.Choose -> ActionResult.ChoiceRequired(PendingChoice(action, prepared.question, prepared.options))
            is Preparation.Ready -> if (action.definition.needsConfirmation && !prepared.harmless && !(byUser && prepared.clear)) {
                val question = prepared.question ?: action.definition.description
                ActionResult.ConfirmationRequired(PendingAction(action, prepared.arguments, question))
            } else {
                action.execute(prepared.arguments)
            }
        }
    }

    /** Call this only after the user said or tapped yes to [PendingAction.question]. */
    suspend fun confirm(pending: PendingAction): ActionResult =
        blockedBy(pending.action.definition) ?: pending.action.execute(pending.arguments)

    /**
     * Call this only with an option the user picked from [PendingChoice.options]. Picking who to call
     * from a list is a clear yes, so there is no second question.
     */
    suspend fun choose(pending: PendingChoice, choice: Choice): ActionResult {
        require(choice in pending.options)
        return blockedBy(pending.action.definition) ?: pending.action.execute(choice.arguments)
    }

    /** While it is locked, someone else may be holding the phone. */
    fun isLocked() = device.isLocked()

    /** An action that needs an unlocked phone asks for it here, and then the same action continues. */
    private suspend fun blockedBy(definition: ActionDefinition, unattended: Boolean = false): ActionResult? {
        if (!unattended && gate.blocks(definition.id)) return ActionResult.Failed(NotForKids)
        val missing = definition.requiredPermissions.filterNot(device::isGranted).toSet()
        return when {
            missing.isNotEmpty() -> ActionResult.PermissionsMissing(missing)
            definition.needsInternet && !device.isOnline() -> ActionResult.NoInternet
            definition.needsUnlock && device.isLocked() && (unattended || !device.unlock()) -> ActionResult.UnlockRequired
            else -> null
        }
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
        val NotForKids = LocalizedText("זה לא זמין במצב ילדים.", "This is not available in Kids Mode.")

        /** Letters, digits and underscores only, which is also safe as a cloud function name. */
        val ID_FORMAT = Regex("[a-z][a-z0-9_]{1,63}")
    }
}
