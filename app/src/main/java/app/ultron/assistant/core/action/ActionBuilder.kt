package app.ultron.assistant.core.action

import app.ultron.assistant.core.permission.AppPermission

/** The values given to an action, with their types already checked by the registry. */
class Arguments(val values: Map<String, Any>) {
    fun text(name: String): String = values.getValue(name) as String
    fun textOrNull(name: String): String? = (values[name] as String?)?.takeIf { it.isNotBlank() }
    fun number(name: String): Double = (values.getValue(name) as Number).toDouble()
    fun numberOrNull(name: String): Double? = (values[name] as Number?)?.toDouble()
    fun flag(name: String): Boolean = values.getValue(name) as Boolean
    operator fun plus(more: Pair<String, Any>) = values + more
}

fun text(name: String, hebrew: String, english: String, required: Boolean = true) =
    ActionParameter(name, ParameterType.TEXT, LocalizedText(hebrew, english), required)
fun number(name: String, hebrew: String, english: String, required: Boolean = true) =
    ActionParameter(name, ParameterType.NUMBER, LocalizedText(hebrew, english), required)
fun flag(name: String, hebrew: String, english: String, required: Boolean = true) =
    ActionParameter(name, ParameterType.BOOLEAN, LocalizedText(hebrew, english), required)

fun done(hebrew: String, english: String): ActionResult = ActionResult.Done(LocalizedText(hebrew, english))
fun failed(hebrew: String, english: String): ActionResult = ActionResult.Failed(LocalizedText(hebrew, english))
fun rejected(hebrew: String, english: String): Preparation = Preparation.Rejected(LocalizedText(hebrew, english))

/** Describes one action in a few lines. Everything else about it is handled by [ActionRegistry]. */
@Suppress("LongParameterList")
fun action(
    id: String,
    hebrew: String,
    english: String,
    vararg parameters: ActionParameter,
    permissions: Set<AppPermission> = emptySet(),
    internet: Boolean = false,
    unlock: Boolean = false,
    confirm: Boolean = false,
    lockChoice: Boolean = false,
    prepare: (suspend (Arguments) -> Preparation)? = null,
    run: suspend (Arguments) -> ActionResult,
): UltronAction = object : UltronAction {
    override val definition =
        ActionDefinition(id, LocalizedText(hebrew, english), parameters.toList(), permissions, internet, unlock, confirm, lockChoice)

    override suspend fun prepare(arguments: Map<String, Any>) =
        prepare?.invoke(Arguments(arguments)) ?: Preparation.Ready(arguments)

    override suspend fun execute(arguments: Map<String, Any>) = run(Arguments(arguments))
}

/** A group of related actions. */
interface ActionGroup { val actions: List<UltronAction> }
