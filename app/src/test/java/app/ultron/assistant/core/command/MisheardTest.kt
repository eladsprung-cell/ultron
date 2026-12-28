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

    @Test fun `what makes sense is left alone`() {
        assertEquals("flashlight_off", one("turn off the flashlight")?.id)
        assertEquals("home_power", one("תדליק תנור")?.id)
        assertEquals("living room", one("turn on the living room")?.arguments?.get("device"))
        for (fine in listOf("remind me by Sunday", "what is the time", "תעיר אותי בשבע")) assertEquals(fine, Misheard.always(fine))
        assertNull(Misheard.fix("what is the time"))
    }
}
