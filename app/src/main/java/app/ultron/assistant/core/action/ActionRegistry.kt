package app.ultron.assistant.core.action

import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.permission.AppPermission
import kotlin.coroutines.cancellation.CancellationException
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

/** Gets told what every action came to. It only watches, and nothing waits for its opinion. */
interface Diary { suspend fun wrote(definition: ActionDefinition, arguments: Map<String, Any>, result: ActionResult, asked: Boolean, unattended: Boolean) }
object NoDiary : Diary { override suspend fun wrote(definition: ActionDefinition, arguments: Map<String, Any>, result: ActionResult, asked: Boolean, unattended: Boolean) = Unit }

/**
 * The single list of everything Ultron can do. Voice, chat, the cloud AI, routines and widgets
 * all go through [run], so the safety checks live here and cannot be skipped by a caller.
 */
@Singleton
class ActionRegistry @Inject constructor(
    actions: Set<@JvmSuppressWildcards UltronAction>,
    private val device: DeviceState,
    private val gate: Gate = OpenGate,
    private val driving: app.ultron.assistant.core.drive.DrivingState = app.ultron.assistant.core.drive.DrivingState(),
    private val diary: Diary = NoDiary,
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
     * routine, so it also runs in Kids Mode. [alwaysConfirm] asks even when prepare calls the case
     * harmless, for a command that the user did not say themselves, such as a routine's suggestion.
     */
    suspend fun run(id: String, arguments: Map<String, Any> = emptyMap(), byUser: Boolean = false, unattended: Boolean = false, alwaysConfirm: Boolean = false): ActionResult {
        val action = byId[id] ?: return ActionResult.UnknownAction(id)
        val invalid = invalidArguments(action.definition, arguments)
        if (invalid.isNotEmpty()) return ActionResult.InvalidArguments(invalid)
        blockedBy(action.definition, unattended)?.let { return action.told(arguments, it, false, unattended) }

        val prepared = safely(id, { return it }) { action.prepare(arguments) }
        return when (prepared) {
            is Preparation.Rejected -> action.told(arguments, ActionResult.Failed(prepared.reason), false, unattended)
            is Preparation.NotUnderstood -> ActionResult.NotUnderstood(prepared.reason)
            is Preparation.Choose -> ActionResult.ChoiceRequired(PendingChoice(action, prepared.question, prepared.options))
            is Preparation.Ready -> if (action.definition.needsConfirmation && (alwaysConfirm || !prepared.harmless) && !(byUser && prepared.clear)) {
                val question = prepared.question ?: action.definition.description
                ActionResult.ConfirmationRequired(PendingAction(action, prepared.arguments, question))
            } else {
                action.told(prepared.arguments, action.runSafely(prepared.arguments), false, unattended)
            }
        }
    }

    /**
     * What [run] would do with these values, without doing anything. For a list of several steps that gets one question.
     * The result still has to go through [confirm], after a yes when it [Preview.Ready.asks].
     */
    suspend fun preview(id: String, arguments: Map<String, Any>): Preview {
        val action = byId[id] ?: return Preview.Not(ActionResult.UnknownAction(id))
        val invalid = invalidArguments(action.definition, arguments)
        if (invalid.isNotEmpty()) return Preview.Not(ActionResult.InvalidArguments(invalid))
        blockedBy(action.definition)?.let { return Preview.Not(it) }
        val asks = action.definition.needsConfirmation
        return when (val prepared = safely(id, { return Preview.Not(it) }) { action.prepare(arguments) }) {
            is Preparation.Rejected -> Preview.Not(ActionResult.Failed(prepared.reason))
            is Preparation.NotUnderstood -> Preview.Not(ActionResult.NotUnderstood(prepared.reason))
            is Preparation.Choose -> Preview.Choose(PendingChoice(action, prepared.question, prepared.options), asks)
            is Preparation.Ready -> Preview.Ready(PendingAction(action, prepared.arguments, prepared.question ?: action.definition.description), asks && !prepared.harmless)
        }
    }

    /** The option the user picked, still waiting for [confirm]. */
    fun picked(pending: PendingChoice, choice: Choice): PendingAction {
        require(choice in pending.options)
        return PendingAction(pending.action, choice.arguments, choice.label)
    }

    /** A diary that breaks must not break the action. */
    private suspend fun UltronAction.told(arguments: Map<String, Any>, result: ActionResult, asked: Boolean, unattended: Boolean = false): ActionResult {
        if (result !is ActionResult.NotUnderstood) safely("diary", { }) { diary.wrote(definition, arguments, result, asked, unattended) }
        return result
    }

    private suspend fun UltronAction.runSafely(arguments: Map<String, Any>): ActionResult = safely(definition.id, { it }) { execute(arguments) }

    /** One action that breaks, for example because a phone does something unusual, must not close the whole app. */
    private inline fun <T> safely(id: String, broken: (ActionResult) -> T, block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ErrorLog.note("action $id", e)
        broken(ActionResult.Failed(Broken))
    }

    /** Call this only after the user said or tapped yes to [PendingAction.question]. */
    suspend fun confirm(pending: PendingAction): ActionResult =
        pending.action.told(pending.arguments, blockedBy(pending.action.definition) ?: pending.action.runSafely(pending.arguments), asked = true)

    /**
     * Call this only with an option the user picked from [PendingChoice.options]. Picking who to call
     * from a list is a clear yes, so there is no second question.
     */
    suspend fun choose(pending: PendingChoice, choice: Choice): ActionResult {
        require(choice in pending.options)
        return pending.action.told(choice.arguments, blockedBy(pending.action.definition) ?: pending.action.runSafely(choice.arguments), asked = true)
    }

    /** While it is locked, someone else may be holding the phone. */
    fun isLocked() = device.isLocked()

    fun isOnline() = device.isOnline()

    /** An action that needs an unlocked phone asks for it here, and then the same action continues. */
    private suspend fun blockedBy(definition: ActionDefinition, unattended: Boolean = false): ActionResult? {
        if (!unattended && gate.blocks(definition.id)) return ActionResult.Failed(NotForKids)
        if (driving.blocks(definition.id)) return ActionResult.Failed(NotWhileDriving)
        val missing = definition.requiredPermissions.filterNot(device::isGranted).toSet()
        return when {
            missing.isNotEmpty() -> ActionResult.PermissionsMissing(missing)
            definition.needsInternet && !device.isOnline() -> ActionResult.NoInternet
            definition.needsUnlock && device.isLocked() && !gate.openWhileLocked(definition.id) && (unattended || !device.unlock()) -> ActionResult.UnlockRequired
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

    companion object {
        private val NotWhileDriving = LocalizedText("לא בזמן נהיגה. אפשר להגיד: תכבה את מצב נהיגה.", "Not while driving. You can say: turn off driving mode.")
        private val NotForKids = LocalizedText("זה לא זמין במצב ילדים.", "This is not available in Kids Mode.")

        val Broken = LocalizedText("משהו השתבש, ולא הצלחתי לעשות את זה.", "Something went wrong and I could not do it.")

        /** Letters, digits and underscores only, which is also safe as a cloud function name. */
        private val ID_FORMAT = Regex("[a-z][a-z0-9_]{1,63}")
    }
}
