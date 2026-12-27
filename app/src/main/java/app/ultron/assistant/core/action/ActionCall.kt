package app.ultron.assistant.core.action

/** What a sentence means: which action to run, and with what. */
data class ActionCall(val id: String, val arguments: Map<String, Any> = emptyMap()) {
    /** The words it was understood from. Not part of what makes two calls equal. */
    var said: String = ""

    /** A reminder without a time, which only makes sense inside something that says when. */
    val isOpenReminder get() = id == "reminder_set" && "time" !in arguments
}
