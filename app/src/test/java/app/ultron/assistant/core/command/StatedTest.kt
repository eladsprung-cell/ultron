package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatedTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun read(said: String) = engine.parse(said, now).joinToString { "${it.id} ${it.arguments["title"]} ${it.arguments["time"]}${if (it.arguments["stated"] == true) " asks" else ""}" }

    @Test fun `an appointment that is only mentioned is asked about`() {
        for ((said, wanted) in mapOf(
            "יש לי תור לרופא שיניים ביום שלישי בארבע וחצי" to "calendar_add תור לרופא שיניים 2026-12-29T16:30 asks",
            "יש לי מחר תור לרופא בשמונה" to "calendar_add תור לרופא 2026-12-23T08:00 asks",
            "קבעתי עם דני מחר בעשר" to "calendar_add פגישה עם דני 2026-12-23T10:00 asks",
            "i have a dentist appointment on tuesday at 4:30" to "calendar_add Dentist appointment 2026-12-29T16:30 asks",
            // Asked for in so many words.
            "קבעתי עם דני מחר בעשר תכניס ליומן" to "calendar_add פגישה עם דני 2026-12-23T10:00",
            "i'm meeting dani tomorrow at 10 add it to my calendar" to "calendar_add Meeting with dani 2026-12-23T10:00",
            "תרשום ביומן יום הולדת לאמא ב-5 בינואר" to "calendar_add יום הולדת לאמא 2027-01-05",
        )) assertEquals(said, wanted, read(said))
    }

    @Test fun `other talk is no appointment`() {
        for (said in listOf("יש לי פגישה", "i have a meeting", "יש לי מבחן ביום ראשון", "יש לי אח בן עשר", "i have 2 brothers", "יש לי שאלה מחר", "i have a test"))
            assertTrue(said, engine.parse(said, now).none { it.id == "calendar_add" })
        // With a wish after it, the wish counts.
        assertEquals("reminder_set", engine.parse("יש לי מחר תור לרופא בשמונה תזכיר לי", now).single().id)
        assertEquals("alarm_set", engine.parse("i have a flight on sunday at 6 am wake me up at 3", now).single().id)
    }
}
