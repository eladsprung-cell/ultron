package app.ultron.assistant.actions

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.handy.Sums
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
    private val registry = ActionRegistry(WonderActions(clock, treats).actions.toSet() + DayActions(clock).actions + KnowActions(clock, treats).actions, FakeDevice())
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

    @Test fun `small sums of the day`() = runTest {
        ask("when should I go to sleep to wake up at 7 am").second.let { assertTrue(it, "To wake up at 07:00, good times to go to sleep are 21:45, 23:15, 00:45" in it || "To wake up at 7:00, good times to go to sleep are 21:45, 23:15, 0:45" in it) }
        ask("אם אני הולך לישון עכשיו מתי כדאי לקום").first.let { assertTrue(it, "18:15, 19:45, 21:15" in it) }
        assertEquals("12 km/h on average, 5:00 minutes for a kilometer.", ask("I ran 5 km in 25 minutes").second)
        assertEquals("12 קמ\"ש בממוצע, 5:00 דקות לקילומטר.", ask("רצתי 5 קילומטר ב-25 דקות").first)
        assertEquals("About 36 minutes, at 5 km/h.", ask("how long does it take to walk 3 km").second)
        assertEquals("בערך שעתיים, במהירות 100 קמ\"ש.", ask("כמה זמן לוקח לנסוע 200 קילומטר במהירות 100 קמש").first)
        assertTrue(ask("כמה גרם יש בכוס קמח").first.startsWith("בערך 125 גרם קמח"))
        assertTrue(ask("how many grams are in 2 cups of sugar").second.startsWith("About 400 grams of sugar"))
        assertTrue(ask("כמה גרם יש בכפית מלח").first.startsWith("בערך 6 גרם מלח"))
        assertEquals("Up 25 percent.", ask("percent change from 80 to 100").second)
        assertEquals("ירידה של 20 אחוז.", ask("בכמה אחוזים ירד מ-100 ל-80").first)
        assertTrue(ask("what chinese year is it").second.startsWith("2026 is the year of the horse"))
        assertTrue(ask("what is the chinese zodiac for 2000").second.startsWith("2000 is the year of the dragon"))
        assertEquals("6 months and 4 days.", ask("how many months until july").second); assertEquals("6 חודשים ו-4 ימים.", ask("כמה חודשים עד יולי").first)
        assertEquals("August 13 2027.", ask("when is the next friday the 13th").second)
        // From Sunday the 27th to Thursday the 31st, without the 31st.
        assertTrue(ask("how many work days until december 31").second.startsWith("4 days"))
        for (said in listOf("challenge me", "עוגיית מזל", "tell me my fortune")) ask(said).let { (hebrew, english) -> assertTrue("$said: $hebrew $english", hebrew.any { it in 'א'..'ת' } && english.length > 10) }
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

    @Test fun `every Sunday is not every day`() {
        fun one(text: String) = engine.parse(text, now).single().arguments
        assertEquals("SUNDAY", one("תזכיר לי כל יום ראשון להוציא זבל")["days"]); assertEquals("2026-12-28T09:00", one("תזכיר לי כל יום ראשון להוציא זבל")["time"])
        assertEquals("SUNDAY", one("תעיר אותי כל יום ראשון בשבע")["days"]); assertEquals("MONDAY", one("remind me every monday at 9 to submit the report")["days"])
        assertTrue(one("תזכיר לי כל ערב לקחת כדור")["time"].toString().endsWith("T19:00")); assertEquals("לקחת כדור", one("תזכיר לי כל ערב לקחת כדור")["text"])
        assertEquals("2026-12-27T12:30", one("תזכיר לי עוד חצי שעה")["time"])
        assertEquals("תור לרופא", one("תקבע לי תור לרופא ב-5 בינואר בעשר")["title"])
        assertTrue(engine.parse("תוסיף חלב מחר", now).none { it.id == "calendar_add" })
    }

    @Test fun `what is no device, no person and no memory`() {
        for (text in listOf("shut up", "change your voice", "call back")) assertTrue(text, engine.parse(text, now).none { it.id.startsWith("home_") || it.id == "call_contact" })
        assertEquals("screen_read", engine.parse("תקרא לי את מה שכתוב", now).single().id)
        assertEquals(listOf("home_power" to "מזגן", "home_temperature" to "מזגן"), engine.parse("תדליק את המזגן על 24", now).map { it.id to it.arguments["device"].toString().removePrefix("ה") })
    }

    @Test fun `several days, months ahead and hours as a phone writes them`() {
        fun one(text: String) = engine.parse(text, now).single().arguments
        for (text in listOf("תעיר אותי בימי ראשון ושלישי בשבע", "wake me up on sunday and tuesday at 7")) { assertEquals(text, "SUNDAY,TUESDAY", one(text)["days"]); assertTrue(text, one(text)["time"].toString().endsWith("T07:00")) }
        assertEquals("THURSDAY", one("שעון מעורר לכל יום חמישי ב-6 וחצי")["days"])
        assertEquals("MONDAY,WEDNESDAY,FRIDAY", one("wake me up every monday, wednesday and friday at 6:30")["days"])
        assertTrue("days" !in one("wake me up on sunday at 7"))
        assertTrue(one("set an alarm for 6 45")["time"].toString().endsWith(":45"))
        assertEquals("2027-01-27", one("תזכיר לי בעוד חודש לבטל מנוי")["time"].toString().take(10)); assertEquals("2027-02-27", one("remind me in 2 months to renew")["time"].toString().take(10))
        assertEquals("2027-01-01", one("תזכיר לי בראשון לינואר לשלם")["time"].toString().take(10))
        assertEquals("2027-01-01T09:00", one("תזכיר לי בסוף השבוע לנקות")["time"]); assertEquals("לנקות", one("תזכיר לי בסוף השבוע לנקות")["text"])
        assertEquals("ללכת לרופא", one("תזכיר לי ביום שני הקרוב ללכת לרופא")["text"])
        assertEquals("לקנות מתנה לאמא", one("תזכיר לי בבקשה מחר לקנות מתנה לאמא")["text"])
        assertEquals(4_800.0, one("שים טיימר של שעה ועשרים")["seconds"])
    }

    @Test fun `a price with tax`() {
        assertEquals(234.0, Sums.value("200 פלוס 17 אחוז")!!, 0.001); assertEquals(217.0, Sums.value("200 plus 17")!!, 0.001)
    }

    @Test fun `a marked message is a message, and a question is not`() {
        val sent = engine.parse("תשלח לאמא \"אני בדרך\"", now).single()
        assertEquals("message_send", sent.id); assertEquals("אמא", sent.arguments["contact"]); assertEquals("אני בדרך", sent.arguments["message"])
        assertTrue(engine.parse("תגיד לי מה השעה כל שעה", now).none { it.id == "message_send" })
        assertEquals("flashlight_on", engine.parse("תדליק ת'פנס", now).single().id)
    }

    @Test fun `more work with numbers`() = runTest {
        assertEquals("4.", ask("round 3.7").second); assertEquals("3.", ask("תעגל 2.5").first)
        assertEquals("6.", ask("gcd of 12 and 18").second); assertEquals("12.", ask("lcm of 4 and 6").second); assertEquals("6.", ask("מה המחלק המשותף של 12 ו-18").first)
        assertEquals("9.", ask("מה המקסימום בין 5 ל-9").first); assertEquals("2.", ask("what is the smallest of 5, 2 and 9").second)
        assertEquals("0.5.", ask("sin of 30").second); assertEquals("2.", ask("לוג של 100").first); assertTrue("no value" in ask("tan of 90").second)
        assertEquals("3/4", ask("מה זה 0.75 בשבר").first)
        assertEquals("XIV = 14", ask("what is XIV").second)
        assertEquals("3, with 2 left over.", ask("what is the remainder of 17 divided by 5").second); assertEquals("The factors of 12: 1, 2, 3, 4, 6, 12.", ask("factors of 12").second)
        assertEquals("Yes, 12 times 12.", ask("is 144 a perfect square").second); assertTrue(ask("is 50 a perfect square").second.startsWith("No."))
        assertEquals("17:30.", ask("what time is 3 hours after 14:30").second); assertEquals("23:00, the day before.", ask("what time is 2 hours before 1 am").second)
        for (text in listOf("what is IIII", "what is a mix", "WhatsApp")) assertTrue(text, engine.parse(text, now).none { it.id == "number_work" })
    }

    @Test fun `distances between cities are right`() {
        fun far(from: String, to: String) = app.ultron.assistant.core.know.Cities.let { it.kilometers(it.find(from)!!, it.find(to)!!) }
        assertEquals(82.0, far("Haifa", "תל אביב"), 4.0)
        assertEquals(5_570.0, far("New York", "london?"), 20.0)
        assertEquals(3_280.0, far("תל אביב", "פריז"), 40.0)
        assertEquals(16_990.0, far("London", "Sydney"), 60.0)
    }

    @Test fun `national days keep away from Shabbat`() {
        fun day(name: String, from: String) = app.ultron.assistant.core.handy.Dates.holiday(name, java.time.LocalDate.parse(from))!!.second.toString()
        // As they were in Israel in 2023, 2024 and 2025.
        assertEquals(listOf("2023-04-26", "2024-05-14", "2025-05-01"), listOf("2023-01-01", "2024-01-01", "2025-01-01").map { day("יום העצמאות", it) })
        assertEquals(listOf("2023-04-25", "2024-05-13", "2025-04-30"), listOf("2023-01-01", "2024-01-01", "2025-01-01").map { day("Memorial Day", it) })
        assertEquals(listOf("2023-04-18", "2024-05-06", "2025-04-24"), listOf("2023-01-01", "2024-01-01", "2025-01-01").map { day("Holocaust Day", it) })
        assertEquals("2027-01-01", day("new year", "2026-12-27"))
    }
}
