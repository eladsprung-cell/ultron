package app.ultron.assistant.core.action

/** What a sentence means: which action to run, and with what. */
data class ActionCall(val id: String, val arguments: Map<String, Any> = emptyMap())
