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
