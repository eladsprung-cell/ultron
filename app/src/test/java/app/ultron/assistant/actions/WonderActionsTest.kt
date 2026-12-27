package app.ultron.assistant.actions

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.know.Fun
import app.ultron.assistant.core.know.WordPlay
import app.ultron.assistant.core.schedule.Now
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class WonderActionsTest {
    private val before = TimeZone.getDefault()
    private val zone = ZoneId.of("Asia/Jerusalem").also { TimeZone.setDefault(TimeZone.getTimeZone(it)) }
    @After fun back() = TimeZone.setDefault(before)
    private val now = LocalDateTime.of(2026, 12, 27, 12, 0)
    private val clock = object : Now { override fun millis() = now.atZone(zone).toInstant().toEpochMilli() }
    private val treats = Fun()
    private val registry = ActionRegistry(WonderActions(clock, treats).actions.toSet() + KnowActions(clock, treats).actions, FakeDevice())
    private val engine = CommandEngine()

    /** What Ultron answers to a sentence, in Hebrew and in English. */
    private suspend fun ask(sentence: String): Pair<String, String> {
        val call = engine.parse(sentence, now).single()
        return when (val result = registry.run(call.id, call.arguments)) {
            is ActionResult.Done -> result.message!!.let { it.hebrew to it.english }
            is ActionResult.Failed -> result.reason.let { it.hebrew to it.english }
            else -> "$call" to "$result"
        }
    }

    @Test fun `times`() = runTest {
        assertEquals("It will be 15:00.", ask("what time will it be in 3 hours").second)
        assertEquals("6 hours.", ask("how long until 6 pm").second)
        assertEquals("שעתיים ו-30 דקות.", ask("כמה זמן עד 14:30").first)
        assertEquals("720 minutes.", ask("how many minutes until midnight").second)
        assertEquals("8 hours.", ask("how many hours between 9 am and 5 pm").second)
        assertEquals("8 hours.", ask("how many hours between 9 and 5").second)
        assertEquals("8 שעות.", ask("כמה שעות יש בין 9 ל-17").first)
        assertEquals("9 hours.", ask("how long is it from 10 pm to 7 am").second)
        assertEquals("Israel is 7 hours ahead of New York.", ask("what is the time difference between Israel and New York").second)
        assertEquals("16 years, which is 6082 days.", ask("how old am I if I was born on May 3 2010").second)
        assertEquals("השנה היא 2026.", ask("איזו שנה עכשיו").first)
        assertTrue(ask("what month is it").second.contains("December"))
        assertTrue(ask("איזה חודש עכשיו").first, ask("איזה חודש עכשיו").first.contains("דצמבר"))
        assertTrue(ask("what season is it").second.contains("winter"))
    }

    @Test fun `numbers`() = runTest {
        assertEquals("The average is 7.", ask("what is the average of 5, 7 and 9").second)
        assertEquals("הממוצע הוא 7.", ask("מה הממוצע של 5 7 ו-9").first)
        assertEquals("Yes, 97 is a prime number.", ask("is 97 a prime number").second)
        assertEquals("No. 91 is 7 times 13.", ask("is 91 prime").second)
        assertEquals("5 factorial is 120.", ask("5 factorial").second)
        assertEquals("30.", ask("כמה זה שליש מ-90").first)
        assertEquals("25 percent.", ask("what percent is 20 of 80").second)
        assertTrue(ask("כמה זה 100 ועוד מע\"מ").first.startsWith("עם מע\"מ: 118."))
        assertTrue(ask("118 shekels without vat").second.startsWith("Before VAT: 100."))
        assertEquals("5, 4, 3, 2, 1.", ask("count down from 5").second)
    }

    @Test fun `words`() = runTest {
        assertTrue(ask("מה הגימטריה של שלום").first.endsWith("376."))
        assertEquals("sos in Morse code: ... --- ...", ask("how do you say sos in morse code").second)
        assertEquals("olleh.", ask("reverse the word hello").second)
        assertEquals("7 אותיות.", ask("כמה אותיות יש במילה אולטרון").first)
        assertEquals("cold.", ask("what is the opposite of hot").second)
        assertEquals("קר.", ask("מה ההפך של חם").first)
        assertEquals("Moo!", ask("what sound does a cow make").second)
        assertNull(WordPlay.morse("a#b")); assertNull(WordPlay.gematria("hello"))
        assertTrue(registry.run("opposite_of", mapOf("word" to "table")) is ActionResult.NotUnderstood)
    }

    @Test fun `luck, teams and countries`() = runTest {
        for (what in listOf("proverb", "twister", "rather", "ask", "meal", "todo", "pet", "magic")) assertTrue(what, registry.run("fun_pick", mapOf("what" to what)) is ActionResult.Done)
        ask("תחלק אותנו לשתי קבוצות דני נועה רון מאיה").first.let { said -> listOf("דני", "נועה", "רון", "מאיה", "קבוצה 1", "קבוצה 2").forEach { assertTrue(said, it in said) } }
        ask("split us into 2 teams Dan Mia Tom Noa").second.let { said -> listOf("Dan", "Mia", "Tom", "Noa", "Team 2").forEach { assertTrue(said, it in said) } }
        assertTrue(ask("which countries are in South America").second.contains("Brazil"))
        assertTrue(ask("flag of brazil").second.endsWith("\uD83C\uDDE7\uD83C\uDDF7"))
        assertEquals("France is in Europe.", ask("where is France").second)
    }

    /** Each of these was once read as something else. */
    @Test fun `sentences that were read wrong`() {
        fun one(said: String) = engine.parse(said, now).single()
        assertEquals("fun_pick", one("תן לי שם לכלב").id)
        assertEquals(mapOf("title" to "פגישה", "time" to "2026-12-28T17:00"), one("תקבע לי פגישה מחר בחמש").arguments)
        assertEquals(mapOf("title" to "ארוחת ערב", "time" to "2027-01-01T20:00"), one("תוסיף ליומן ארוחת ערב ביום שישי בשמונה").arguments)
        assertEquals("memory_remember", one("you can call me boss").id)
        assertEquals("ringer_mode", one("תוריד משקט").id)
        assertEquals("אבא", one("תתקשר לאבא ברמקול").arguments["contact"])
        assertEquals("maps_search", one("where is the nearest pharmacy").id)
        assertEquals("message_send", one("text mom I'm on my way").id)
        assertEquals("message_send", one("תשלח לדני שאני בדרך").id)
    }

    @Test fun `which number is bigger`() = runTest {
        assertEquals("0.9 is bigger than 0.11.", ask("which is bigger 0.9 or 0.11").second)
        assertEquals("0.5 גדול מ-0.3333333333.", registry.run("number_compare", mapOf("first" to "1/3", "second" to "0.5")).let { (it as ActionResult.Done).message!!.hebrew })
        // Two cities are no numbers: somebody else may know.
        assertTrue(registry.run("number_compare", mapOf("first" to "Haifa", "second" to "Eilat")) is ActionResult.NotUnderstood)
        assertEquals("125000", engine.parse("כמה זה מיליון חלקי 8", now).single().let { app.ultron.assistant.core.handy.Sums.show(app.ultron.assistant.core.handy.Sums.value(it.arguments["expression"].toString())!!) })
        assertTrue("a phone number is no sum", engine.parse("050-1234567", now).none { it.id == "calculate" }); assertTrue(engine.parse("12/4", now).none { it.id == "calculate" })
    }

    @Test fun `next week, the 15th, and two alarms`() {
        fun times(text: String) = engine.parse(text, now).map { it.arguments["time"] }
        // It is Sunday, December 27.
        assertEquals(listOf("2027-01-03T09:00"), times("תזכיר לי שבוע הבא לקבוע תור"))
        assertEquals(listOf("2027-01-05T10:00"), times("תזכיר לי ביום שלישי בשבוע הבא בעשר לקנות מתנה"))
        assertEquals(listOf("2027-01-15T09:00"), times("remind me on the 15th to pay rent"))
        assertEquals(listOf("2027-01-31T09:00"), engine.parse("remind me on the 31st to pay rent", LocalDateTime.of(2027, 1, 30, 9, 0)).map { it.arguments["time"] })
        assertEquals(listOf("2026-12-28T07:00", "2026-12-28T07:30"), times("wake me up at 7 and 7:30"))
        assertEquals(listOf("2026-12-28T07:00", "2026-12-28T08:00"), times("שים שעון מעורר ל7 בבוקר ול8 בבוקר"))
        assertEquals("in the morning", listOf("2026-12-28T08:00"), times("אני רוצה לקום בשמונה"))
    }

    @Test fun `free hours of a day`() {
        val day = now.toLocalDate(); fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute)
        val busy = listOf(at(14) to at(15), at(9) to at(10, 30), at(10) to at(11))
        assertEquals(listOf(at(8) to at(9), at(11) to at(14), at(15) to at(22)), gaps(busy, day.atStartOfDay(), day))
        assertEquals("only what is left of today", listOf(at(13) to at(14), at(15) to at(22)), gaps(busy, at(13), day))
        assertEquals(emptyList<Any>(), gaps(listOf(at(7) to at(23)), day.atStartOfDay(), day))
    }
}
