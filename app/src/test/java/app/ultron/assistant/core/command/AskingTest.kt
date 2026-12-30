package app.ultron.assistant.core.command

import app.ultron.assistant.core.lists.splitItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AskingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)

    @Test fun `asking someone is a message in the second person`() {
        for ((said, sent) in mapOf(
            "ask dani if he's coming tonight" to ("dani" to "are you coming tonight?"), "ask my wife what she needs from the store" to ("wife" to "what do you need from the store?"),
            "ask mom when she is coming home" to ("mom" to "when are you coming home?"), "ask dad if he can pick me up" to ("dad" to "can you pick me up?"),
            "ask dani what time he will be here" to ("dani" to "what time will you be here?"), "message dani asking if he is free tomorrow" to ("dani" to "are you free tomorrow?"),
            "ask mom when dinner is" to ("mom" to "when dinner is?"),
            "תשאל את דני אם הוא בא הערב" to ("דני" to "אתה בא הערב?"), "תשאל את אמא מה היא צריכה מהסופר" to ("אמא" to "מה את צריכה מהסופר?"),
            "תשאל את דני אם הוא יבוא מחר" to ("דני" to "תבוא מחר?"), "תשאל את דנה אם היא תבוא מחר" to ("דנה" to "תבואי מחר?"), "תשאל את דנה אם היא תלך" to ("דנה" to "תלכי?"),
            "תשאל את דנה אם היא קנתה חלב" to ("דנה" to "קנית חלב?"), "תשאל את דני מה שלומו" to ("דני" to "מה שלומך?"), "תשאל את דני אם יש לו זמן" to ("דני" to "יש לך זמן?"),
            "תשלח לדני הודעה ותשאל אותו אם הוא בא" to ("דני" to "אתה בא?"),
        )) {
            val call = engine.parse(said, now).single()
            assertEquals(said, "message_send", call.id); assertEquals(said, sent, call.arguments["contact"] to call.arguments["message"])
        }
    }

    @Test fun `what is told about the receiver is said to him`() {
        for ((said, sent) in mapOf(
            "תשלח למתן סמיט בוואצפ שהוא תותח" to ("מתן סמיט" to "אתה תותח"), "תשלח למתן סמיט בוואטסאפ שהוא תותח" to ("מתן סמיט" to "אתה תותח"),
            "תגיד לדני שהוא צריך לבוא" to ("דני" to "אתה צריך לבוא"), "תכתוב לדנה שהיא צודקת" to ("דנה" to "את צודקת"), "תגיד לדני שהוא לא בא" to ("דני" to "אתה לא בא"),
            "תגיד לדני שהוא לא יבוא" to ("דני" to "לא תבוא"), "תגיד לדני שהוא ניצח" to ("דני" to "ניצחת"), "תגיד לדנה שהיא תמיד מאחרת" to ("דנה" to "את תמיד מאחרת"), "תגיד לדני שהוא שכח את התיק שלו" to ("דני" to "שכחת את התיק שלך"),
            "tell dani that he is late" to ("dani" to "you are late"), "tell dani that he's the best" to ("dani" to "you are the best"), "tell dani that he won" to ("dani" to "you won"),
            "tell dani that he needs to bring his bag" to ("dani" to "you need to bring your bag"), "tell anna that she always wins" to ("anna" to "you always win"),
            // Somebody else, two people, or words that were not told on.
            "תגיד לאמא שהוא מאחר" to ("אמא" to "הוא מאחר"), "תגיד לאבא שהיא מאחרת" to ("אבא" to "היא מאחרת"), "tell mom that he is late" to ("mom" to "he is late"),
            "תגיד לדני שאני מאחר" to ("דני" to "אני מאחר"), "tell dani that i am late" to ("dani" to "i am late"), "tell dani that he likes her" to ("dani" to "he likes her"),
        )) {
            val call = engine.parse(said, now).single()
            assertEquals(said, "message_send", call.id); assertEquals(said, sent, call.arguments["contact"] to call.arguments["message"])
        }
    }

    @Test fun `every spelling of WhatsApp is WhatsApp`() {
        for (name in listOf("וואצפ", "וואצאפ", "ווצאפ", "ווטסאפ", "וואטסאפ", "וואטסאף", "ווטצאפ", "ואטסאפ")) {
            val call = engine.parse("תשלח לדני ב$name שאני מאחר", now).single()
            assertEquals(name, listOf("message_send", "דני", "אני מאחר", "whatsapp"), listOf(call.id, call.arguments["contact"], call.arguments["message"], call.arguments["app"]))
        }
    }

    @Test fun `what is not certain is left alone`() {
        for (said in listOf("ask dani if he bought milk", "ask dani if she likes him", "תשאל את דני אם הוא ראה אותה", "ask gemini what is love", "תשאל את ג'ימיני מה זה אהבה", "ask me a riddle", "תשאל אותי חידה"))
            assertTrue(said, engine.parse(said, now).none { it.id == "message_send" })
    }

    @Test fun `a list goes to someone, and not the word list`() {
        for (said in listOf("תשלח לאמא את רשימת הקניות", "תשלח את הרשימה לאמא")) engine.parse(said, now).single().let { assertEquals(said, "list_send", it.id); assertEquals(said, "אמא", it.arguments["contact"]) }
        for (said in listOf("share the shopping list with mom", "send mom the shopping list")) engine.parse(said, now).single().let { assertEquals(said, "list_send", it.id); assertEquals(said, "mom", it.arguments["contact"]) }
        assertEquals(listOf("חלב", "שתי ביצים", "לחם"), splitItems("חלב שתי ביצים ולחם")); assertEquals(listOf("milk", "two eggs", "bread"), splitItems("milk two eggs and bread"))
    }
}
