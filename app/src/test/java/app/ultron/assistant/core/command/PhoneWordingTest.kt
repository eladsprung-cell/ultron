package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's settings, navigation, notes and short questions, in many everyday wordings. */
class PhoneWordingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)

    private fun check(ids: String, first: String, second: String = "", values: Map<String, Any> = emptyMap()) {
        val wrong = first.split("|").flatMap { a -> second.split("|").mapNotNull { b ->
            val text = "$a $b".trim(); val got = engine.parse(text, now).singleOrNull()
            if (got?.id in ids.split("/") && values.all { (key, value) -> got!!.arguments[key].toString().equals(value.toString(), ignoreCase = true) }) null else "$text -> ${got?.id} ${got?.arguments}"
        } }
        assertTrue("${wrong.size} wrong: ${wrong.take(10)}", wrong.isEmpty())
    }

    @Test fun connections() {
        val link = "open_connection/phone_switch/open_settings"
        check(link, "תפעיל|הפעל|תדליק|תפתח|תכבה|כבה|תסגור|תנתק", "את הוויי פיי|וויי פיי|את הבלוטוס|בלוטוס|את הנקודה החמה|הוטספוט|מצב טיסה|את מצב טיסה")
        check(link, "turn on|turn off|enable|disable|activate|kill", "wifi|bluetooth|the hotspot|airplane mode|mobile data")
    }

    @Test fun quiet() {
        check("ringer_mode", "תפעיל|שים|תשים את הטלפון על|תשים על", "מצב שקט"); check("ringer_mode", "תעבור לשקט|תשים את הטלפון על רטט|phone on silent|go silent|put my phone on silent|turn the ringer on|silent mode off")
        check("do_not_disturb", "תפעיל|תדליק|שים|תכבה|תבטל|תסגור", "נא לא להפריע|מצב נא לא להפריע"); check("do_not_disturb", "turn on|turn off|set|enable", "do not disturb|dnd")
    }

    @Test fun `short questions`() {
        check("battery_status", "כמה סוללה יש לי|כמה בטריה נשארה|מה הסוללה|תבדוק את הסוללה|הטלפון טוען|battery percentage|how is my battery|how much charge do i have")
        check("current_time", "מה השעה|איזה שעה|איזו שעה עכשיו|תגיד לי את השעה|יודע מה השעה|השעה בבקשה|current time|time please|do you know what time it is")
        check("current_date", "מה התאריך|איזה יום זה|באיזה יום אנחנו|מה התאריך של היום|tell me the date|which day is it|today's date")
        check("joke_tell", "ספר לי בדיחה|תספר משהו מצחיק|tell a joke|got any jokes"); check("translate", "איך אומרים באנגלית כלב|how to say dog in hebrew|say good morning in hebrew")
        check("messages_read/messages_missed", "קיבלתי הודעות|הודעות חדשות|check my messages|did i get any messages|איזה התראות יש לי"); check("notifications_dismiss", "תעיף את ההתראות|get rid of my notifications|delete my notifications")
        check("web_search", "תגגל|תחפש בגוגל|look up|search", "עוגת גבינה", mapOf("query" to "עוגת גבינה"))
    }

    @Test fun navigation() {
        check("navigate", "תנווט|תוביל אותי|קח אותי|איך מגיעים|איך אני מגיע|תתחיל ניווט|תפתח ניווט|ניווט|בוא ניסע|אני רוצה לנסוע", "לחיפה", mapOf("place" to "חיפה")); check("navigate/waze_home", "תנווט|תוביל אותי|קח אותי|איך מגיעים|תתחיל ניווט|ניווט", "הביתה")
        check("navigate", "navigate to|give me directions to|directions to|show me the way to|start navigation to|route to|guide me to|let's go to|i want to go to|how do i get to", "the airport", mapOf("place" to "the airport"))
        check("open_app", "go to", "whatsapp|instagram")
    }

    @Test fun notes() {
        check("memory_remember", "תזכור|תשמור", "שהקוד של השער ירוק", mapOf("text" to "הקוד של השער ירוק")); check("memory_remember/note_add", "תרשום פתק|פתק חדש|תיצור פתק|תשמור פתק", "לקנות מתנה", mapOf("text" to "לקנות מתנה"))
        check("memory_remember", "remember that|keep in mind that|don't forget that", "i like pizza", mapOf("text" to "i like pizza")); check("memory_remember/note_add", "take a note|new note|create a note|note to self", "buy a gift", mapOf("text" to "buy a gift"))
    }

    @Test fun `cancelling one thing and doing another`() {
        fun ids(text: String) = engine.parse(text, now).map { it.id }
        org.junit.Assert.assertEquals(listOf("timer_cancel", "music_pause"), ids("cancel the timer and stop the music")); org.junit.Assert.assertEquals(listOf("timer_cancel", "music_pause"), ids("תבטל את הטיימר ותעצור את המוזיקה"))
        check("alarm_cancel", "תבטל את השעון של שבע לא של שמונה"); check("volume_set", "תשים ווליום על 50 לא על 30", values = mapOf("percent" to 30.0))
        check("fun_pick", "what should i do today|מה לעשות היום", values = mapOf("what" to "todo")); check("ringtone_set", "תשנה צלצול|change my ringtone"); check("phone_switch", "תפעיל נתונים", values = mapOf("kind" to "mobile_data")); check("open_app", "show me my last photo")
    }
}
