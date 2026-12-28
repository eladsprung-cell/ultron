package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MixedTest {
    private fun calls(said: String) = CommandEngine().parse(said, LocalDateTime.of(2026, 12, 22, 10, 0))

    @Test fun `both languages in one command`() {
        for ((said, id) in listOf(
            "set שעון מעורר לשבע" to "alarm_set", "תפעיל alarm ל7" to "alarm_set", "תשים timer ל5 דקות" to "timer_start", "turn on הפנס" to "flashlight_on", "turn off הפנס" to "flashlight_off",
            "תפתח את ה-settings" to "open_settings", "remind me לקנות חלב" to "reminder_set", "play עומר אדם" to "music_search", "תפתח spotify" to "open_app",
        )) assertEquals(said, listOf(id), calls(said).map { it.id })
    }

    @Test fun `the words of a message and of a list stay as they were said`() {
        assertEquals("timer", calls("תוסיף timer לרשימה").single().arguments["item"])
        assertTrue(calls("תשלח לדני הודעה set a timer").none { it.id == "timer_start" })
        assertNull(Mixed.hebrew("set a timer")); assertNull(Mixed.hebrew("תפעיל טיימר")); assertNull(Mixed.hebrew("אני אוהב pizza"))
    }

    @Test fun `out of milk is for the list, and out of time is not`() {
        assertEquals("milk", calls("we ran out of milk").single().arguments["item"])
        for (said in listOf("i ran out of time", "i'm out of the office", "we are out of battery", "what's my phone number", "close all apps")) assertTrue(said, calls(said).none { it.id in setOf("list_add", "contact_number", "home_close") })
    }
}
