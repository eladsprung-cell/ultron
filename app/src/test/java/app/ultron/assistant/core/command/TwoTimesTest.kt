package app.ultron.assistant.core.command

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class TwoTimesTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun said(text: String) = engine.parse(text, now)

    @Test fun `two reminders, each with its own time and words`() {
        for ((text, wanted) in mapOf(
            "תזכיר לי בחמש להתקשר לדני ובשש לצאת" to listOf("2026-12-22T17:00" to "להתקשר לדני", "2026-12-22T18:00" to "לצאת"),
            "remind me at 5 to call dani and at 6 to leave" to listOf("2026-12-22T17:00" to "call dani", "2026-12-22T18:00" to "leave"),
            // The day was said once.
            "remind me tomorrow at 8 to pay and at 9 to call the bank" to listOf("2026-12-23T08:00" to "pay", "2026-12-23T09:00" to "call the bank"),
            "תזכיר לי מחר בשמונה לקחת מטריה ובתשע להתקשר לבנק" to listOf("2026-12-23T08:00" to "לקחת מטריה", "2026-12-23T09:00" to "להתקשר לבנק"),
            "תזכיר לי בחמש לקנות חלב ובקבוק מים" to listOf("2026-12-22T17:00" to "לקנות חלב ובקבוק מים"),
        )) assertEquals(text, wanted, said(text).map { it.arguments["time"] to it.arguments["text"] })
    }

    @Test fun `alarms for weekdays and for the weekend, and another timer`() {
        for (text in listOf("wake me at 7 on weekdays and 9 on weekends", "תעיר אותי בשבע בימי חול ובתשע בשבת")) assertEquals(text, listOf("alarm_set", "alarm_set"), said(text).map { it.id })
        for (text in listOf("set a timer for 5 minutes and another for 10", "שים טיימר לחמש דקות ועוד אחד לעשר דקות")) assertEquals(text, listOf(300.0, 600.0), said(text).map { it.arguments["seconds"] })
    }

    @Test fun `an event of several days`() {
        for ((text, wanted) in mapOf(
            "תוסיף ליומן חופשה מה1 בינואר עד ה5 בינואר" to listOf("חופשה", "2027-01-01", 5 * 1440.0), "תוסיף חופשה ליומן מ-1 עד 5 בינואר" to listOf("חופשה", "2027-01-01", 5 * 1440.0),
            "תוסיף ליומן מילואים מיום ראשון עד יום רביעי" to listOf("מילואים", "2026-12-27", 4 * 1440.0), "put vacation from january 1 to 5 in my calendar" to listOf("vacation", "2027-01-01", 5 * 1440.0),
            "תוסיף ליומן פגישה עם דני מחר משלוש עד ארבע" to listOf("פגישה עם דני", "2026-12-23T15:00", 60.0),
        )) said(text).single().let { assertEquals(text, listOf("calendar_add") + wanted, listOf(it.id, it.arguments["title"], it.arguments["time"], it.arguments["minutes"])) }
        assertEquals("calendar_add", said("add a vacation from january 1 to january 5").single().id)
    }
}
