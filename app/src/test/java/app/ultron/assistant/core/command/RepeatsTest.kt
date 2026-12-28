package app.ultron.assistant.core.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RepeatsTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun one(text: String) = engine.parse(text, now).single()
    private fun missing(text: String): List<String> = one(text).let { call ->
        val days = call.arguments["days"].toString().split(',')
        listOf("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY") - days.toSet()
    }

    @Test fun `every day except some`() {
        for ((said, without) in mapOf(
            "תעיר אותי בשבע כל בוקר חוץ משבת" to listOf("SATURDAY"), "כל בוקר בשבע תעיר אותי חוץ משבת" to listOf("SATURDAY"),
            "תעיר אותי כל יום בשבע חוץ מיום שלישי" to listOf("TUESDAY"), "תעיר אותי כל יום בשבע חוץ משישי ושבת" to listOf("FRIDAY", "SATURDAY"),
            "wake me every morning at 7 except saturday" to listOf("SATURDAY"), "wake me up every day at 7 except tuesday" to listOf("TUESDAY"),
            "wake me up every day at 7 except friday and saturday" to listOf("FRIDAY", "SATURDAY"),
        )) {
            assertEquals(said, "alarm_set", one(said).id)
            assertEquals(said, without, missing(said))
            assertEquals(said, "07:00", one(said).arguments["time"].toString().takeLast(5))
        }
        val evening = one("כל ערב בתשע חוץ משישי תזכיר לי לנעול את הדלת")
        assertEquals("21:00", evening.arguments["time"].toString().takeLast(5)); assertEquals("לנעול את הדלת", evening.arguments["text"])
    }

    @Test fun `a day before a date`() {
        fun day(said: String) = one(said).also { assertEquals(said, "reminder_set", it.id) }.let { it.arguments["time"].toString().take(10) to it.arguments["text"] }
        assertEquals("2027-05-13" to "לקנות מתנה", day("תזכיר לי יום לפני 14 במאי לקנות מתנה"))
        assertEquals("2027-05-12" to "buy a present", day("remind me two days before may 14 to buy a present"))
        // Passover of 2027 is on April 22.
        assertEquals("2027-04-15" to "לקנות מצות", day("תזכיר לי שבוע לפני פסח לקנות מצות"))
        assertEquals("event_alert", one("תזכיר לי יום לפני הפגישה עם דני").id)
        assertEquals("event_alert", one("remind me a day before my meeting").id)
    }

    @Test fun `the same day of every month`() {
        for ((said, day) in mapOf("תזכיר לי כל חודש ב-10 לשלם ועד בית" to 10.0, "remind me every month on the 10th to pay the rent" to 10.0, "remind me on the first of the month to pay" to 1.0)) {
            assertEquals(said, "reminder_months", one(said).id); assertEquals(said, day, one(said).arguments["day"])
        }
    }

    @Test fun `weeks until a month, and the time somewhere else`() {
        for (said in listOf("כמה שבועות עד יולי", "how many months until july")) assertEquals(said, "time_left", one(said).id)
        assertEquals("לונדון", one("מה השעה בלונדון כשפה שמונה").arguments["city"])
        assertEquals("time_here", one("אם עכשיו 5 בניו יורק מה השעה פה").id)
        for (short in listOf("asap", "LOL", "GPS")) assertFalse(short, engine.parse("מה זה אומר $short", now).any { it.id == "translate" })
        assertFalse(engine.parse("מה זה netflix", now).any { it.id == "translate" })
        assertEquals("translate", one("מה זה אומר procrastinate").id); assertEquals("currency", one("תמירי לי 50 יורו לשקלים").id)
    }

    @Test fun `other words with every or except stay as they are`() {
        for (said in listOf("call everyone except dani", "תזכיר לי לקנות הכול חוץ מחלב", "remind me to buy everything except milk", "תזכיר לי להתקשר לפני שבת")) assertEquals(said, said, Repeats.plain(said, now))
    }
}
