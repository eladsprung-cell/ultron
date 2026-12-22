package app.ultron.assistant.core.memory

import app.ultron.assistant.FakeMemoryDao
import app.ultron.assistant.core.action.ActionCall
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTest {
    private fun remember(text: String) = ActionCall("memory_remember", mapOf("text" to text))
    private fun list(query: String? = null) = ActionCall("memory_list", listOfNotNull(query?.let { "query" to it }).toMap())
    private fun forget(query: String? = null) = ActionCall("memory_forget", listOfNotNull(query?.let { "query" to it }).toMap())

    @Test fun `understands male, female and English requests`() {
        mapOf(
            "תזכור שהמפתח במגירה" to remember("המפתח במגירה"),
            "אולטרון, תזכרי שהמפתח במגירה." to remember("המפתח במגירה"),
            "תזכור: שלומי אוהב שוקולד" to remember("שלומי אוהב שוקולד"),
            "Ultron, remember that my car is on level 3" to remember("my car is on level 3"),
            "Remember the key is in the drawer" to remember("the key is in the drawer"),
            "מה אתה זוכר?" to list(),
            "מה את זוכרת עליי" to list(),
            "מה אתה זוכר על המפתח?" to list("המפתח"),
            "What do you remember about my car?" to list("my car"),
            "תשכחי מזה" to forget(),
            "תשכח את המפתח" to forget("המפתח"),
            "forget that" to forget(),
            "Forget about my car" to forget("my car"),
        ).forEach { (said, meaning) -> assertEquals(said, meaning, MemoryCommandParser.parse(said)) }
    }

    @Test fun `leaves other sentences to the chat`() {
        listOf("תזכור מתי נפגשנו?", "Remember when we met?", "מה השעה", "I always forget names", "אני זוכר הכול")
            .forEach { assertNull(it, MemoryCommandParser.parse(it)) }
    }

    @Test fun `never saves passwords or codes`() = runTest {
        val memories = MemoryRepository(FakeMemoryDao())
        listOf("the wifi password is 1234", "הסיסמה שלי היא 1234", "הפין הוא 1234", "my PIN is 99", "קוד האימות 5512, קוד אימות")
            .forEach { assertFalse(it, memories.remember(it)) }
        assertEquals(emptyList<Any>(), memories.allNow())
        assertTrue(memories.remember("הפינה של הספרים בסלון"))
    }

    @Test fun `finds Hebrew words with attached letters`() = runTest {
        val memories = MemoryRepository(FakeMemoryDao())
        memories.remember("המפתח במגירה")
        memories.remember("הרכב בקומה 3")
        assertEquals(listOf("המפתח במגירה"), memories.find("מפתח").map { it.text })
        assertEquals(listOf("הרכב בקומה 3"), memories.find("הרכב שלי").map { it.text })
        assertEquals(emptyList<Any>(), memories.find("אופניים"))
        assertEquals(2, memories.find(null).size)
    }
}
