package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The commands that are used most, with every everyday verb and noun. */
class CommonWordingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun call(text: String) = engine.parse(text, now).singleOrNull()

    private fun check(id: String, verbs: String, things: String, ends: String = "", values: Map<String, Any> = emptyMap()) {
        val wrong = verbs.split("|").flatMap { verb -> things.split("|").flatMap { thing -> ends.split("|").mapNotNull { end ->
            val text = "$verb $thing $end".trim(); val got = call(text)
            if (got?.id == id && values.all { (key, value) -> got.arguments[key] == value }) null else "$text -> ${got?.id} ${got?.arguments}"
        } } }
        assertTrue("${wrong.size} wrong: ${wrong.take(10)}", wrong.isEmpty())
    }

    @Test fun flashlight() {
        check("flashlight_on", "תדליק|הדלק|תפעיל|תפתח|תאיר|להדליק|שים|תדליק לי", "פנס|את הפנס|את הפנס בטלפון|את האור של הטלפון|את הפלאש", "|בבקשה|עכשיו")
        check("flashlight_off", "תכבה|כבי|לכבות|תסגור|תפסיק", "את הפנס|את האור בטלפון|את הפנס של הפלאפון")
        check("flashlight_on", "turn on|put on|enable|light up|open|start", "the flashlight|my torch|the phone light|the light on my phone", "|please")
        check("flashlight_off", "turn off|shut off|disable|kill", "the flashlight|the torch|the phone light")
        assertEquals("the lights of the house are no flashlight", "home_power", call("תדליק את האור")?.id); assertEquals("home_power", call("turn on the light")?.id)
    }

    @Test fun calls() {
        check("call_contact", "תתקשר|תתקשר בבקשה|חייג|תצלצל|להתקשר|תעשה שיחה|תרים טלפון", "לדני|אל דני", "|עכשיו|בבקשה|ברמקול", mapOf("contact" to "דני"))
        check("call_contact", "call|phone|ring|dial|give a call to|place a call to|can you call|i need to call", "dan", "|now|please|on speaker", mapOf("contact" to "dan"))
        for (said in listOf("call dan on speaker", "place a call to dan on speaker", "תתקשר לדני ברמקול", "תעשה שיחה לדני ברמקול")) assertEquals(said, true, call(said)?.arguments?.get("speaker"))
        assertTrue("a call of tomorrow is not made today", call("i need to call the plumber tomorrow")?.id != "call_contact")
    }

    @Test fun messages() {
        check("message_send", "תשלח הודעה|תשלח סמס|תשלח אס אם אס|תשלח מסר|תרשום הודעה|תסמס|תגיד|תמסור", "לאמא", "שאני מאחר|אני מאחר", mapOf("contact" to "אמא", "message" to "אני מאחר"))
        check("message_send", "send a message to|send a text to|shoot a text to|drop a message to|text|tell|write to", "mom", "i'm late|that i'm late", mapOf("contact" to "mom", "message" to "i'm late"))
        assertEquals("update_check", call("תעדכן את האפליקציה שלך")?.id)
    }

    @Test fun lists() {
        check("list_add", "תוסיף|תוסיף לי|שים|שים לי|תכתוב|לרשום|תכניס", "חלב", "לרשימה|לרשימת הקניות|ברשימה|לקניות|לרשימה שלי", mapOf("item" to "חלב", "list" to "shopping"))
        check("list_add", "add|put|write|include|throw|jot down", "milk", "to the list|to my shopping list|on the grocery list", mapOf("item" to "milk", "list" to "shopping"))
    }

    @Test fun volume() {
        check("volume_up", "תגביר|תעלה|תרים|הגבר|תגביר לי", "את הווליום|את הקול|את הצליל|ווליום|את המוזיקה", "|קצת|בבקשה")
        check("volume_down", "תנמיך|תוריד|הורד|תחליש", "את הווליום|את הקול|את הצליל|ווליום|את המוזיקה", "|קצת|בבקשה")
        check("volume_set", "תשים|תעביר|תעלה|תוריד|תקבע|תכוון|תגביר", "את הווליום|ווליום|את הקול", "על 50|ל50|ל 50 אחוז|על חמישים אחוז|לחצי", mapOf("percent" to 50.0))
        check("volume_up", "turn up|raise|boost|crank up", "the volume|the sound|the music", "|a bit|please"); check("volume_down", "turn down|lower|reduce", "the volume|the sound|the music", "|a bit|please")
        check("volume_set", "set|turn|put|change|make", "the volume|the sound", "to maximum", mapOf("percent" to 100.0))
        assertEquals("home_open", call("תרים את התריס")?.id); assertEquals("home_temperature", call("תוריד את המזגן ל22")?.id)
    }

    @Test fun apps() {
        check("open_app", "תפתח|תפעיל|תעלה|תריץ|תיכנס ל|כנס ל", "וואטסאפ", "|בבקשה", mapOf("app" to "וואטסאפ"))
        check("open_app", "open|open up|launch|bring up|pull up|show me|switch to|go to|load", "whatsapp|the whatsapp app", "|please", mapOf("app" to "whatsapp"))
    }
}
