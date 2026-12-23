package app.ultron.assistant.core.chat

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.data.Conversation
import app.ultron.assistant.core.data.Message
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Looks for an earlier chat on this phone, of the person who is talking now. */
class PastTalks @Inject constructor(private val chats: ChatRepository) {
    data class Talk(val conversation: Conversation, val messages: List<Message>) { val day: LocalDate get() = day(messages.lastOrNull()?.createdAt ?: conversation.updatedAt) }

    /** The newest first. Chats that only had commands are no talk. [except] is the chat that is open now. */
    suspend fun find(topic: String?, day: LocalDate?, except: Long?): List<Talk> {
        val wanted = topic?.let { text -> words(text).filter { it.length > 1 && it !in SMALL } }.orEmpty()
        return chats.search("").first().filter { it.id != except }.sortedByDescending { it.updatedAt }.take(MOST).map { Talk(it, talk(chats.messagesNow(it.id)).filter { message -> day == null || day(message.createdAt) == day }) }
            .filter { it.messages.any(Message::fromUser) }
            .filter { talk -> wanted.isEmpty() || wanted.any { word -> talk.messages.any { word.removePrefix("ה") in it.text.lowercase() } } }
    }

    /** What both sides really said. Commands stay out, and also everything that must not leave the phone. */
    private fun talk(all: List<Message>) = all.filter { !it.localOnly && it.error == null && it.text.isNotBlank() }

    companion object {
        private const val MOST = 60
        private val SMALL = setOf("the", "about", "our", "talk", "chat", "על", "של", "את", "עם", "השיחה", "מה")
        internal fun day(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        private fun short(text: String, most: Int) = text.replace(Regex("\\s+"), " ").trim().let { if (it.length <= most) it else it.take(most).substringBeforeLast(' ') + "…" }
        /** What it was about: the user's first question. */
        fun topic(talk: Talk) = short(talk.messages.first(Message::fromUser).text, 70)

        /** One sentence, made on the phone. Only this goes to the AI, never the old chat itself. */
        fun summary(talk: Talk): LocalizedText {
            val asked = talk.messages.filter(Message::fromUser); val answer = talk.messages.lastOrNull { !it.fromUser }?.text?.let { short(it.substringBefore('\n').split(Regex("(?<=[.!?]) ")).first(), 140) }
            val first = short(asked.first().text, 90); val last = short(asked.last().text, 90)
            return LocalizedText(
                "דיברנו על \"$first\"" + (if (last != first) ", ובסוף על \"$last\"" else "") + (if (answer == null) "." else ". אמרתי: \"$answer\"") + " מאיפה ממשיכים?",
                "We talked about \"$first\"" + (if (last != first) ", and at the end about \"$last\"" else "") + (if (answer == null) "." else ". I said: \"$answer\"") + " Where do we go on?",
            )
        }
    }
}
