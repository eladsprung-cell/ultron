package app.ultron.assistant.core.brain

import app.ultron.assistant.core.action.ActionDefinition
import kotlinx.coroutines.flow.Flow

enum class BrainError { NO_KEY, WRONG_KEY, LIMIT, OFFLINE, REGION, BLOCKED, NO_MODEL, SERVER, REJECTED, EMPTY, LIVE_INFO, PHONE_MODEL, NO_TRANSLATION }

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
    /** For work that a small model on the phone cannot do well. */
    val needsCloud: Boolean = false,
    /** For children. Google does not allow its cloud AI for people under 18. */
    val onlyPhone: Boolean = false,
    /** The language that the user chose for every answer, or null for the language of the question. */
    val answerIn: app.ultron.assistant.core.speech.Language? = null,
    /** A short summary. A small, fast model is good enough, and it does not use up the few free questions of the best one. */
    val quick: Boolean = false,
    /** Everyday talk. The cloud should think only a little before it answers, because the user is waiting. */
    val fast: Boolean = false,
    /** How to talk, for the model on the phone. The cloud gets it inside the instructions. */
    val manner: String = "",
)

sealed interface BrainEvent {
    data class Text(val text: String) : BrainEvent
    /** Which brain answers. Comes before the text. */
    data class Answering(val onPhone: Boolean) : BrainEvent
    /** The chosen model stopped being available, so another one was picked. */
    data class ModelChanged(val from: String, val to: String) : BrainEvent
}

/** An AI: Gemini in the cloud, or a small model on the phone. */
interface Brain {
    /** False when it cannot be used at all, such as with no key. */
    val ready: Boolean

    /** False when only the small model on the phone can answer. */
    val cloudReady: Boolean get() = ready
    val phoneReady: Boolean get() = false

    /** Throws [BrainException] when [key] does not work. */
    suspend fun test(key: String)

    /** Models this key can use for chat, the recommended one first. */
    suspend fun models(): List<BrainModel>

    /** The user started to talk, so a question may come. Opens the way to the server. Sends nothing about the user. */
    fun prepare() = Unit

    /**
     * Streams an answer and throws [BrainException] on failure. When the AI wants an action, it can
     * only ask through [act], which returns a short report for it.
     */
    fun reply(request: BrainRequest, act: suspend (id: String, arguments: Map<String, Any>) -> String): Flow<BrainEvent>
}
