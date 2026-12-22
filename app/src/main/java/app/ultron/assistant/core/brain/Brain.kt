package app.ultron.assistant.core.brain

import app.ultron.assistant.core.action.ActionDefinition
import kotlinx.coroutines.flow.Flow

enum class BrainError { NO_KEY, WRONG_KEY, LIMIT, OFFLINE, REGION, BLOCKED, NO_MODEL, SERVER, EMPTY }

class BrainException(val error: BrainError, cause: Throwable? = null) : Exception(error.name, cause)

data class BrainModel(val id: String, val name: String)

/** [picture] is a JPEG that goes along with the text. */
class BrainTurn(val fromUser: Boolean, val text: String, val picture: ByteArray? = null) {
    override fun toString() = "BrainTurn(fromUser=$fromUser, text=$text)"
}

data class BrainRequest(
    val instructions: String,
    val turns: List<BrainTurn>,
    val actions: List<ActionDefinition>,
)

sealed interface BrainEvent {
    data class Text(val text: String) : BrainEvent
    /** The chosen model stopped being available, so another one was picked. */
    data class ModelChanged(val from: String, val to: String) : BrainEvent
}

/** A cloud AI service. Gemini is the first one. */
interface Brain {
    /** False when it cannot be used at all, such as with no key. */
    val ready: Boolean

    /** Throws [BrainException] when [key] does not work. */
    suspend fun test(key: String)

    /** Models this key can use for chat, the recommended one first. */
    suspend fun models(): List<BrainModel>

    /**
     * Streams an answer and throws [BrainException] on failure. When the AI wants an action, it can
     * only ask through [act], which returns a short report for it.
     */
    fun reply(request: BrainRequest, act: suspend (id: String, arguments: Map<String, Any>) -> String): Flow<BrainEvent>
}
