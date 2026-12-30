package app.ultron.assistant.core.names

import app.ultron.assistant.core.phone.ContactNumber
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class)
class KnownPeopleTest {
    private val known = Known(mapOf("Dani Cohen" to 12, "Dani Levi" to 1, "מתן כהן" to 3, "Yossi" to 0), listOf("Spotify", "ביט"), 5)

    @Test fun `the usual one is chosen only when it is clear`() {
        assertEquals(listOf("Dani Cohen"), KnownPeople.usual(known, listOf("Dani Levi", "Dani Cohen")))
        assertEquals(listOf("Dani Cohen", "Dani Levi"), KnownPeople.usual(known.copy(people = mapOf("Dani Cohen" to 6, "Dani Levi" to 3)), listOf("Dani Levi", "Dani Cohen")))
        assertEquals(listOf("Yossi", "Dana"), KnownPeople.usual(known, listOf("Yossi", "Dana")))
    }

    @Test fun `each recognizer gets names in its own letters, the usual people first`() {
        assertEquals(listOf("Dani Cohen", "Dani", "Dani Levi", "Yossi", "Spotify"), KnownPeople.hints(known, hebrew = false))
        assertEquals(listOf("מתן כהן", "מתן", "ביט"), KnownPeople.hints(known, hebrew = true))
    }

    @Test fun `what was learned is read back as it was`() = assertEquals(known, KnownPeople.read(KnownPeople.write(known)))

    @Test fun `without learning everything stays as before`() = runBlocking {
        val people = object : Contacts { override suspend fun all() = listOf(ContactNumber("Dani Cohen", "1", "", true), ContactNumber("Dani Levi", "2", "", true)) }
        assertEquals(2, people.find("dani").size); assertTrue(people.find("shkedi").isEmpty())
    }
}
