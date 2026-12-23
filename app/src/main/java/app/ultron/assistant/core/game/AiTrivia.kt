package app.ultron.assistant.core.game

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Brain
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.speech.Language
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull

/** A few new questions with one request. They can be wrong, so each of them says that the AI made it. */
class AiTrivia @Inject constructor(private val brain: Brain) {
    suspend fun make(count: Int, language: Language): List<Trivia> {
        if (!brain.cloudReady) return emptyList()
        val name = if (language == Language.HEBREW) "Hebrew" else "English"
        val instructions = "You write trivia questions in $name for a family. Only well-known facts that do not change with time, each with one short answer. " +
            "Write exactly $count lines and nothing else. Each line: question | answer | another accepted spelling. No numbering, no markdown."
        val answer = StringBuilder()
        return try {
            withTimeoutOrNull(WAIT_MILLIS) {
                brain.reply(BrainRequest(instructions, listOf(BrainTurn(true, "Write $count questions about different subjects.")), emptyList(), needsCloud = true)) { _, _ -> "Not possible here." }
                    .collect { if (it is BrainEvent.Text) answer.append(it.text) }
            }
            read(answer.toString()).take(count)
        } catch (_: BrainException) {
            emptyList()
        }
    }

    internal companion object {
        const val WAIT_MILLIS = 12_000L
        fun read(text: String): List<Trivia> = text.lines().mapNotNull { line ->
            val parts = line.split('|').map { it.trim().trim('*', '-', ' ') }.filter { it.isNotEmpty() }
            if (parts.size < 2 || parts[0].length !in 8..200 || parts.drop(1).any { it.length > 60 }) return@mapNotNull null
            Trivia(LocalizedText(parts[0], parts[0]), parts.drop(1), parts.drop(1), ai = true)
        }
    }
}
