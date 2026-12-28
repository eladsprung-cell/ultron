package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lights, music, weather and the calendar, with every everyday verb. */
class DailyWordingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun call(text: String) = engine.parse(text, now).singleOrNull()

    private fun check(ids: String, verbs: String, things: String, ends: String = "", values: Map<String, Any> = emptyMap()) {
        val wrong = verbs.split("|").flatMap { verb -> things.split("|").flatMap { thing -> ends.split("|").mapNotNull { end ->
            val text = listOf(verb, thing, end).filter { it.isNotEmpty() }.joinToString(" "); val got = call(text)
            if (got?.id in ids.split("/") && values.all { (key, value) -> got!!.arguments[key].toString().startsWith(value.toString(), ignoreCase = true) }) null else "$text -> ${got?.id} ${got?.arguments}"
        } } }
        assertTrue("${wrong.size} wrong: ${wrong.take(10)}", wrong.isEmpty())
    }

    @Test fun lights() {
        check("home_power", "תדליק|תפעיל|הדלק|תאיר|שים|תפתח", "את האור|את המנורה|את המזגן", "בסלון||בבקשה", mapOf("on" to true)); check("home_power", "תכבה|תסגור|סגור|תפסיק", "את האור|את המנורה|את המזגן", "בסלון||בבקשה", mapOf("on" to false))
        check("home_power", "turn on|put on|light up|start", "the light|the lamp|the fan", "in the kitchen||please", mapOf("on" to true)); check("home_power", "turn off|shut off|kill|stop", "the light|the lamp|the fan", "in the kitchen||please", mapOf("on" to false))
        check("home_temperature", "תשים|תקבע|תוריד|תעביר", "את המזגן", "על 22|ל22|ל 22 מעלות", mapOf("degrees" to 22)); check("home_temperature", "set|put|turn|change", "the ac|the air conditioner", "to 22|to 22 degrees", mapOf("degrees" to 22))
        check("home_open", "תפתח|תרים|תעלה", "את התריס|את הווילון", "בסלון|"); check("home_open", "open|raise|pull up", "the blinds|the curtain", "in the kitchen|"); check("home_close", "close|shut|pull down", "the blinds|the curtain")
        // No app has the name "the door", and then the home is asked.
        val door = call("תסגור את הדלת")!!; assertEquals("home_close", if (door.id == "app_close") engine.other(door, setOf("app_close"))?.id else door.id)
    }

    /** A level, a color, a mode or a time is never swallowed by the name of the light. */
    @Test fun `levels and colors of lights`() {
        check("home_brightness", "תשים|תנמיך|תדליק", "את האור בסלון|את האור", "על 50 אחוז|על 50|ל50 אחוז", mapOf("percent" to 50)); check("home_brightness", "put|set|dim|turn", "the light in the kitchen|the lights", "to 30 percent|to 30", mapOf("percent" to 30))
        check("home_color", "תשים|תצבע|תשנה|תדליק", "את האור בסלון|את האור", "בכחול|לכחול", mapOf("color" to "כחול")); check("home_color", "turn|change|set", "the lights in the kitchen|the light", "to blue", mapOf("color" to "blue"))
        assertEquals("on, and 23 degrees", listOf("home_power", "home_temperature"), engine.parse("תפעיל את המזגן בסלון על 23", now).map { it.id })
        check("home_temperature", "תשים|תעביר", "את המזגן בסלון", "על 23|ל23 מעלות", mapOf("degrees" to 23, "device" to "המזגן בסלון")); check("home_mode", "תשים|תפעיל", "את המזגן בסלון|את המזגן", "על קירור", mapOf("mode" to "cool"))
        check("home_position", "תפתח|תעלה|תוריד", "את התריס בסלון|את התריס", "ל50 אחוז", mapOf("percent" to 50)); check("home_power", "תדליק|תפעיל", "את האור", "בחצר|בחדר האדום")
        for (said in listOf("start the fan in the kitchen in 10 minutes", "stop the fan in the bedroom at 10", "תפעיל את המזגן בסלון בעוד עשר דקות")) assertTrue("$said is not for now", call(said)?.id != "home_power")
    }

    @Test fun `a lamp can be closed later`() {
        check("later_add", "תסגור|תכבה", "את האור בסלון|את המזגן|את התריס", "בעוד 5 דקות"); check("sleep_timer_set", "תסגור", "את יוטיוב", "בעוד 5 דקות")
    }

    @Test fun brightness() {
        check("brightness_up", "תגביר|תעלה|תרים", "את הבהירות|את בהירות המסך|את התאורה של המסך", "|קצת"); check("brightness_down", "תנמיך|תוריד|תחליש", "את הבהירות|את בהירות המסך|את התאורה של המסך", "|קצת")
        check("brightness_set", "תשים|תקבע|תכוון|תרים", "את הבהירות|את בהירות המסך|את הבהירות של המסך", "על 50|ל50 אחוז|לחצי", mapOf("percent" to 50)); check("brightness_set", "set|change|turn|put", "the brightness|the screen brightness", "to maximum", mapOf("percent" to 100))
        check("brightness_down", "lower|dim|reduce", "the brightness|the screen brightness", "|a bit")
    }

    @Test fun music() {
        check("music_play", "תנגן|השמע|תשמיע לי|שים|תפעיל", "מוזיקה|קצת מוזיקה|שיר", "|בבקשה"); check("music_play", "play|play me|put on|listen to|i want to hear", "music|some music|a song", "|please")
        check("music_search", "תנגן|השמע|תשמיע לי", "את עידן רייכל|שיר של עידן רייכל", "|בבקשה", mapOf("query" to "עידן רייכל"))
        check("music_next", "תעביר|תחליף|דלג|תדלג", "שיר|לשיר הבא|את השיר"); check("music_next", "change|skip|next", "song|track"); check("music_pause", "תעצור|תכבה|תשהה", "את המוזיקה|מוזיקה"); check("music_pause", "pause|stop|hold", "the music|this song")
        check("news", "תשמיע לי|תקריא לי", "את החדשות"); check("news", "i want to hear|listen to", "the news")
    }

    @Test fun weather() {
        val he = "מה מזג האוויר|מה התחזית|מה הטמפרטורה|כמה מעלות|איזה מזג אוויר יהיה|יהיה חם|ירד גשם|צפוי גשם|תגיד לי מה מזג האוויר"; val en = "what's the weather|what's the forecast|what's the temperature|will it rain|is it going to rain|how hot is it|forecast|tell me the weather"
        check("weather", he, "מחר|היום|בסוף השבוע"); check("weather", he, "מחר בחיפה", "", mapOf("city" to "חיפה")); check("weather", en, "tomorrow|today|this weekend"); check("weather", en, "in tel aviv", "", mapOf("city" to "tel aviv"))
        for (said in listOf("מה הטמפרטורה בסלון", "כמה חם בחדר שינה", "what's the temperature in the living room")) assertEquals(said, "home_status", call(said)?.id)
    }

    @Test fun calendar() {
        check("calendar_add", "תקבע|תרשום|תזמן|תוסיף", "פגישה עם דני|לי פגישה עם דני", "מחר בעשר|ביומן מחר בעשר", mapOf("title" to "פגישה עם דני", "time" to "2026-12-23T10:00"))
        check("calendar_add", "תקבע|תרשום", "פגישה", "מחר בעשר|ביומן מחר בעשר", mapOf("title" to "פגישה", "time" to "2026-12-23T10:00"))
        for ((thing, name) in listOf("a meeting with dan" to "Meeting with dan", "a meeting" to "Meeting", "an appointment" to "Appointment", "a meeting about the budget" to "Meeting about the budget"))
            check("calendar_add", "schedule|add|set up|create|book|put|make", thing, "tomorrow at 10|for tomorrow at 10|in my calendar tomorrow at 10", mapOf("title" to name, "time" to "2026-12-23T10:00"))
        check("calendar_read", "מה ביומן|מה קורה ביומן|תקריא את היומן|מה התוכניות שלי|יש לי פגישות", "מחר|ביום ראשון"); check("calendar_read", "do i have any meetings|what are my plans|read my calendar|what's my schedule|any meetings", "tomorrow|on sunday")
    }
}
