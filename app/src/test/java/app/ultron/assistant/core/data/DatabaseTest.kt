package app.ultron.assistant.core.data

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.ultron.assistant.core.chat.ChatRepository
import app.ultron.assistant.testContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private val database = Room.inMemoryDatabaseBuilder<UltronDatabase>(testContext()).setDriver(AndroidSQLiteDriver()).build()
    private val chats = ChatRepository(database.chats())

    @After fun close() = database.close()

    private suspend fun chat(text: String) = chats.start(text).also { chats.add(it, true, text) }

    @Test fun `search finds plain text only`() = runBlocking {
        chat("מבצע של 50% היום")
        chat("50 cents")
        suspend fun found(query: String) = chats.search(query).first().map { it.title }
        assertEquals(listOf("מבצע של 50% היום"), found("50%"))
        assertEquals(listOf("50 cents"), found("CENTS"))
        assertEquals(emptyList<String>(), found("5_"))
        assertEquals(2, found("").size)
    }

    @Test fun `deleting a chat deletes its messages`() = runBlocking {
        val id = chat("hello")
        chats.delete(id)
        assertEquals(emptyList<Any>(), chats.messagesNow(id))
    }
}
