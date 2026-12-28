package app.ultron.assistant.core.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class MisheardTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun one(text: String) = engine.parse(text, now).singleOrNull()

    @Test fun `misheard commands are still understood`() {
        val lines = javaClass.classLoader!!.getResource("misheard.txt")!!.readText().lines().filter { ": " in it && !it.startsWith("#") }
        assertTrue(lines.size > 15)
        val wrong = lines.flatMap { line -> line.substringAfter(": ").split(" | ").filter { one(it)?.id != line.substringBefore(": ") } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `names and messages stay as they were said`() {
        val sent = one("תשלח אודעה לדני שאני מאחר")!!.arguments
        assertEquals("דני", sent["contact"]); assertEquals("אני מאחר", sent["message"])
        assertEquals("7:00", one("תעיר אותי בשבה")!!.arguments["time"].toString().substringAfter("T0"))
        // The general correction asks first, and never invents a person either.
        val guess = engine.guess("תשלך הודעה לדני שאני מאחר", now)
        assertEquals("flashlight_on", engine.guess("trun on teh flashligt", now)?.call?.id)
        assertTrue(guess.toString(), guess == null || guess.call.id != "message_send" || guess.call.arguments["contact"] == "דני")
    }

    @Test fun `the name ends where the message begins`() {
        for ((text, who, words) in listOf(
            Triple("תכתוב הודעה לאבא אני אאחר בחצי שעה", "אבא", "אני אאחר בחצי שעה"), Triple("תשלח וואטסאפ לדני תגיד לו שאני בדרך", "דני", "אני בדרך"),
            Triple("תשלח הודעה לאמא של דני שאני מאחר", "אמא של דני", "אני מאחר"), Triple("תשלח הודעה לנועה לוי מתי את מגיעה", "נועה לוי", "מתי את מגיעה"),
            Triple("תגיד לדני בוואטסאפ שאני בדרך", "דני", "אני בדרך"), Triple("תשלח לדני כהן שאני בדרך", "דני כהן", "אני בדרך"),
            Triple("send a message to dani tell him i am late", "dani", "i am late"), Triple("tell dani on whatsapp i will be there at six", "dani", "i will be there at six"),
        )) { val sent = one(text)!!; assertEquals(text, listOf("message_send", who, words), listOf(sent.id, sent.arguments["contact"], sent.arguments["message"])) }
        assertTrue(one("תשלח לאמא תמונה")?.id != "message_send")
    }

    @Test fun `what is missing at home goes on the list, and nothing else does`() {
        for (said in listOf("אין חלב", "נגמר החלב", "there is no milk")) assertEquals(said, "list_add", one(said)?.id)
        for (said in listOf("אין אינטרנט", "אין בעיה", "אין מצב", "אין סיכוי", "נגמר לי הכוח", "there is no problem", "there is no internet")) assertTrue(said, one(said)?.id != "list_add")
        assertEquals("המזגן בסלון", one("תקרר את הסלון")?.arguments?.get("device")); assertEquals("הדוד", one("תחמם את המים")?.arguments?.get("device"))
        assertEquals("home_close", one("תוריד קצת את התריס")?.id)
    }

    @Test fun `several alarms and several things to buy`() {
        fun times(said: String) = engine.parse(said, now).also { calls -> assertTrue(said, calls.all { it.id == "alarm_set" }) }.map { it.arguments["time"].toString().takeLast(5) }
        for (said in listOf("set alarms at 7 and 7:30", "set two alarms at 7 and 7:30", "תשים שני שעונים בשבע ובשבע וחצי", "שעונים בשבע ושבע וחצי")) assertEquals(said, listOf("07:00", "07:30"), times(said))
        assertEquals(listOf("timer_cancel", "alarm_cancel"), engine.parse("cancel the timer and the alarm", now).map { it.id })
        for (said in listOf("תתקשר לאמא ותשים רמקול", "תתקשר לאמא על רמקול")) assertEquals(said, "אמא", one(said)?.arguments?.get("contact"))
        assertEquals(listOf("חלב", "ביצים", "לחם"), app.ultron.assistant.core.lists.splitItems("חלב ביצים ולחם")); assertEquals(listOf("milk", "eggs", "bread"), app.ultron.assistant.core.lists.splitItems("milk eggs and bread"))
        assertEquals("one thing", listOf("שוקולד חלב"), app.ultron.assistant.core.lists.splitItems("שוקולד חלב")); assertEquals(listOf("גבינה צהובה", "לחם"), app.ultron.assistant.core.lists.splitItems("גבינה צהובה ולחם"))
    }

    @Test fun `what makes sense is left alone`() {
        assertEquals("flashlight_off", one("turn off the flashlight")?.id)
        assertEquals("home_power", one("תדליק תנור")?.id)
        assertEquals("living room", one("turn on the living room")?.arguments?.get("device"))
        for (fine in listOf("remind me by Sunday", "what is the time", "תעיר אותי בשבע")) assertEquals(fine, Misheard.always(fine))
        assertNull(Misheard.fix("what is the time"))
    }
}
