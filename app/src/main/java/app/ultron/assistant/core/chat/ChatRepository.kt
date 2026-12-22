package app.ultron.assistant.core.chat

import kotlinx.coroutines.flow.flatMapLatest
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.data.ChatDao
import app.ultron.assistant.core.data.Conversation
import app.ultron.assistant.core.data.Message
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class ChatRepository @Inject constructor(private val dao: ChatDao, private val profile: CurrentProfile = CurrentProfile()) {
    fun messages(conversationId: Long): Flow<List<Message>> = dao.messages(conversationId)
    suspend fun messagesNow(conversationId: Long) = dao.messagesNow(conversationId)

    /** Conversations with [query] somewhere in their messages. An empty query finds all of them. */
    fun search(query: String): Flow<List<Conversation>> {
        val escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return profile.id.flatMapLatest { dao.search("%$escaped%", it) }
    }

    suspend fun start(firstMessage: String): Long =
        dao.add(Conversation(title = firstMessage.lineSequence().first().take(60), updatedAt = now(), profile = profile.id.value))

    suspend fun add(
        conversationId: Long,
        fromUser: Boolean,
        text: String,
        localOnly: Boolean = false,
        error: String? = null,
        onPhone: Boolean? = null,
    ): Long {
        dao.touch(conversationId, now())
        return dao.add(Message(0, conversationId, fromUser, text, now(), localOnly, error, onPhone))
    }

    suspend fun shareWithCloud(messageId: Long) = dao.shareWithCloud(messageId)
    suspend fun deleteAfter(conversationId: Long, messageId: Long) = dao.deleteAfter(conversationId, messageId)
    suspend fun delete(conversationId: Long) = dao.delete(conversationId)

    private fun now() = System.currentTimeMillis()
}
