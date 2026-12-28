package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every usual verb with every usual noun and time. A friend of the user asked for an alarm in words that nobody had written down. */
class ClockWordingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun said(text: String) = engine.parse(text, now).singleOrNull()?.let { "${it.id} ${it.arguments["time"]?.let { time -> if (time == "tomorrow") "2026-12-23" else time } ?: it.arguments["seconds"] ?: ""}".trim() }

    private fun check(verbs: String, things: List<String>, times: Map<String, String>) {
        val wrong = verbs.split("|").flatMap { verb -> things.flatMap { thing -> times.mapNotNull { (time, wanted) -> "$verb $thing $time".trim().let { text -> said(text).let { if (it == wanted) null else "$text -> $it" } } } } }
        assertTrue("${wrong.size} wrong: ${wrong.take(12)}", wrong.isEmpty())
    }

    @Test fun `an alarm in Hebrew`() = check(
        "שים|תשימי|כוון|תכוון|קבע|תקבעי|הפעל|תפעיל|תעשה|תיצור|הוסף|תוסיף|תפתח|הגדר|תגדיר|תזמן|תן|לשים|להגדיר|אתה יכול לשים|בבקשה תקבע", listOf("שעון מעורר", "לי שעון", "התראה", "לי אזעקה", "השכמה"),
        mapOf("למחר בשבע בבוקר" to "alarm_set 2026-12-23T07:00", "מחר לשבע" to "alarm_set 2026-12-23T07:00", "לעוד שעה" to "alarm_set 2026-12-22T11:00", "ל 7:30 בבוקר" to "alarm_set 2026-12-23T07:30"),
    )

    @Test fun `a timer and a reminder in Hebrew`() {
        val verbs = "שים|כוון|קבע|תקבעי|הפעל|תעשה|תיצור|תוסיף|תפתח|הגדר|תזמן|תריץ|תן|להפעיל"
        check(verbs, listOf("טיימר", "לי טיימר", "טיימר חדש"), mapOf("לחמש דקות" to "timer_start 300.0", "5 דקות" to "timer_start 300.0", "לביצים לחמש דקות" to "timer_start 300.0"))
        check(verbs, listOf("תזכורת", "לי תזכורת"), mapOf("לקנות חלב" to "reminder_set", "למחר בשמונה לקנות חלב" to "reminder_set 2026-12-23T08:00", "לקנות חלב מחר בשמונה" to "reminder_set 2026-12-23T08:00"))
    }

    @Test fun `an alarm is cancelled in every wording`() {
        check("תבטל|בטלי|תמחק|מחק|תכבה|כבה|תסיר|הסר|לבטל", listOf("את השעון המעורר", "שעון", "לי שעון מעורר", "את ההשכמה"), mapOf("" to "alarm_cancel", "של מחר" to "alarm_cancel 2026-12-23", "מחר בבוקר" to "alarm_cancel 2026-12-23", "של שבע" to "alarm_cancel 2026-12-22T19:00"))
        check("cancel|delete|remove|turn off|switch off|get rid of|disable", listOf("my alarm", "the alarm", "alarm", "the wake up call"), mapOf("" to "alarm_cancel", "for tomorrow" to "alarm_cancel 2026-12-23", "tomorrow morning" to "alarm_cancel 2026-12-23", "set for 7 am" to "alarm_cancel 2026-12-23T07:00"))
    }

    @Test fun `everything in English`() {
        val verbs = "set|start|create|make|add|give me|schedule|turn on|i need|i want|can you set|set me|set up|i'd like"
        check(verbs, listOf("an alarm", "a new alarm", "my alarm", "a wake up call"), mapOf("for 7 am" to "alarm_set 2026-12-23T07:00", "tomorrow at 7 am" to "alarm_set 2026-12-23T07:00", "for an hour from now" to "alarm_set 2026-12-22T11:00"))
        check(verbs, listOf("a timer", "a new timer", "another timer"), mapOf("for 5 minutes" to "timer_start 300.0", "of 5 minutes" to "timer_start 300.0", "for the eggs for 5 minutes" to "timer_start 300.0"))
        check(verbs, listOf("a reminder", "a new reminder"), mapOf("to buy milk" to "reminder_set", "for tomorrow at 8 to buy milk" to "reminder_set 2026-12-23T08:00"))
        assertEquals("eggs", engine.parse("start a new timer for the eggs for 5 minutes", now).single().arguments["name"])
    }

    @Test fun `what is no alarm stays what it is`() {
        for ((text, id) in listOf(
            "תוסיף שעון לרשימת הקניות" to "list_add", "add an alarm clock to my shopping list" to "list_add", "תפעיל שעון עצר" to "stopwatch_start", "schedule a meeting tomorrow at 10" to "calendar_add",
            "תזכיר לי לכוון את השעון" to "reminder_set", "stop the alarm" to "ring_stop",
        )) assertTrue("$text -> ${said(text)}", said(text)?.startsWith(id) == true)
        for (text in listOf("תכבה את האזעקה", "תכבה את השעון בסלון")) assertTrue("$text -> ${said(text)}", said(text)?.startsWith("alarm") != true)
    }
}
