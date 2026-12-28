package app.ultron.assistant.core.action

/** What Kids Mode allows. The registry asks before every action, so no button or voice command can go around it. */
interface Gate {
    val kids: Boolean get() = false
    /** Whether a child may chat with the model on the phone. The cloud is never used for children. */
    val kidsChat: Boolean get() = false
    fun blocks(id: String): Boolean = false
    /** The user allowed this answer on a locked phone. */
    suspend fun openWhileLocked(id: String): Boolean = false
    fun blocksApp(packageName: String): Boolean = false
}

object OpenGate : Gate
