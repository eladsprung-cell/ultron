package app.ultron.assistant.core.memory

import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.ActionParameter
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.ParameterType
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import javax.inject.Inject

private val NothingFound = LocalizedText("לא מצאתי דבר כזה בזיכרון.", "I could not find that in my memory.")

class RememberAction @Inject constructor(private val memories: MemoryRepository) : UltronAction {
    override val definition = ActionDefinition(
        id = "memory_remember",
        description = LocalizedText(
            "שמירת עובדה בזיכרון",
            "Saves a fact on the phone. Use only when the user asks to remember something.",
        ),
        parameters = listOf(
            ActionParameter("text", ParameterType.TEXT, LocalizedText("העובדה", "The fact, in the user's language and words")),
        ),
    )

    override suspend fun execute(arguments: Map<String, Any>): ActionResult {
        val text = (arguments["text"] as String).trim()
        return when {
            text.isEmpty() -> ActionResult.Failed(LocalizedText("לא הבנתי מה לזכור.", "I did not catch what to remember."))
            memories.remember(text) -> ActionResult.Done(LocalizedText("אזכור: $text", "I will remember: $text"))
            else -> ActionResult.Failed(
                LocalizedText(
                    "אני לא שומר סיסמאות או קודים. עדיף מנהל סיסמאות.",
                    "I do not store passwords or codes. A password manager is a safer place.",
                ),
            )
        }
    }
}

class RecallAction @Inject constructor(private val memories: MemoryRepository) : UltronAction {
    override val definition = ActionDefinition(
        id = "memory_list",
        description = LocalizedText(
            "מה אולטרון זוכר",
            "Shows the user what they asked to remember. The content is shown only on the phone.",
        ),
        parameters = listOf(
            ActionParameter("query", ParameterType.TEXT, LocalizedText("נושא", "Topic to look for"), required = false),
        ),
        needsUnlock = true,
    )

    override suspend fun execute(arguments: Map<String, Any>): ActionResult {
        val query = arguments["query"] as String?
        val found = memories.find(query)
        val list = found.joinToString("\n") { it.text }
        val message = when {
            found.isNotEmpty() -> LocalizedText("זה מה שאני זוכר:\n$list", "This is what I remember:\n$list")
            query.isNullOrBlank() -> LocalizedText("עדיין לא ביקשת ממני לזכור דבר.", "You have not asked me to remember anything yet.")
            else -> NothingFound
        }
        return ActionResult.Done(message, isPrivate = true)
    }
}

class ForgetAction @Inject constructor(private val memories: MemoryRepository) : UltronAction {
    override val definition = ActionDefinition(
        id = "memory_forget",
        description = LocalizedText(
            "מחיקת עובדה מהזיכרון",
            "Deletes one remembered fact. Without a query, the newest one.",
        ),
        parameters = listOf(
            ActionParameter("query", ParameterType.TEXT, LocalizedText("מה לשכוח", "What to forget"), required = false),
        ),
        needsUnlock = true,
        needsConfirmation = true,
    )

    override suspend fun prepare(arguments: Map<String, Any>): Preparation {
        val memory = memories.find(arguments["query"] as String?).firstOrNull() ?: return Preparation.Rejected(NothingFound)
        return Preparation.Ready(
            mapOf("id" to memory.id),
            LocalizedText("לשכוח את זה? \"${memory.text}\"", "Forget this? \"${memory.text}\""),
        )
    }

    override suspend fun execute(arguments: Map<String, Any>): ActionResult =
        if (memories.forget(arguments["id"] as Long)) {
            ActionResult.Done(LocalizedText("שכחתי.", "Forgotten."))
        } else {
            ActionResult.Failed(NothingFound)
        }
}
