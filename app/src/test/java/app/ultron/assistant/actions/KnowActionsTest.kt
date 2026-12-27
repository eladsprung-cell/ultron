package app.ultron.assistant.actions

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.core.action.ActionCall
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.chat.FollowUps
import app.ultron.assistant.core.handy.Sums
import app.ultron.assistant.core.know.Countries
import app.ultron.assistant.core.know.Facts
import app.ultron.assistant.core.know.Fun
import app.ultron.assistant.core.know.WrittenNumbers
import app.ultron.assistant.core.schedule.Now
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Currency
import java.util.TimeZone
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class KnowActionsTest {
    private val before = TimeZone.getDefault()
    private val zone = ZoneId.of("Asia/Jerusalem").also { TimeZone.setDefault(TimeZone.getTimeZone(it)) }
    @After fun back() = TimeZone.setDefault(before)
    private val clock = object : Now { override fun millis() = LocalDateTime.of(2026, 12, 27, 12, 0).atZone(zone).toInstant().toEpochMilli() }
    private val treats = Fun()
    private val registry = ActionRegistry(KnowActions(clock, treats).actions.toSet(), FakeDevice())
    private suspend fun both(id: String, vararg values: Pair<String, Any>) = when (val result = registry.run(id, mapOf(*values))) {
        is ActionResult.Done -> result.message!!.let { it.hebrew to it.english }
        is ActionResult.Failed -> result.reason.let { it.hebrew to it.english }
        else -> result.toString() to result.toString()
    }
    private fun named(action: String) = Regex("-> what=(\\w+)").findAll(javaClass.classLoader!!.getResource("commands/know.txt")!!.readText().substringAfter("[$action]").substringBefore("\n[")).map { it.groupValues[1] }.toSet()

    @Test fun `every country is complete and found by its own names`() {
        assertEquals(Countries.all.size, Countries.all.map { it.code }.toSet().size)
        assertTrue(Countries.all.size > 185)
        Countries.all.forEach { one ->
            assertTrue(one.code, one.name.english.length > 2 && one.name.english != one.code && one.name.hebrew.any { it in 'א'..'ת' } && one.capital.hebrew.any { it in 'א'..'ת' })
            assertNotNull(one.code, Currency.getInstance(one.currency))
            assertEquals(one.code, Countries.find(one.name.english)?.code)
            assertEquals(one.code, Countries.find(one.name.hebrew)?.code)
            assertEquals(one.code, Countries.ofCapital(one.capital.english)?.code)
            assertEquals(one.code, Countries.ofCapital(one.capital.hebrew)?.code)
        }
        for ((said, code) in listOf("England" to "GB", "the USA" to "US", "ארה\"ב" to "US", "הולנד" to "NL", "תורכיה" to "TR", "איחוד האמירויות" to "AE", "Czech Republic" to "CZ", "ירדן" to "JO")) assertEquals(said, code, Countries.find(said)?.code)
        assertNull(Countries.find("Atlantis"))
    }

    @Test fun `countries`() = runTest {
        assertEquals("בירת צרפת היא פריז." to "The capital of France is Paris.", both("country_fact", "place" to "France", "what" to "capital"))
        assertTrue(both("country_fact", "place" to "South Africa", "what" to "capital").second.contains("Cape Town"))
        assertTrue(both("country_fact", "place" to "יפן", "what" to "currency").second.contains("JPY"))
        assertTrue(both("country_fact", "place" to "Brazil", "what" to "language").second.contains("Portuguese"))
        val two = both("country_compare", "first" to "France", "second" to "ספרד")
        assertTrue(two.toString(), two.second.startsWith("France is larger") && "More people live in France" in two.second && "68.6 million" !in two.first)
        assertTrue(both("country_fact", "place" to "איטליה", "what" to "area").first.startsWith("השטח של איטליה הוא בערך 301,000"))
        assertEquals("every two weeks" to "כל 3 ימים", app.ultron.assistant.core.speech.Say.every(14 * 86_400L).english to app.ultron.assistant.core.speech.Say.every(3 * 86_400L).hebrew)
        assertEquals("The dialing code of Israel is +972.", both("country_fact", "place" to "ישראל", "what" to "dialing").second)
        assertEquals("Paris is the capital of France.", both("capital_of", "city" to "פריז").second)
        assertTrue(registry.run("country_fact", mapOf("place" to "Atlantis", "what" to "capital")) is ActionResult.NotUnderstood)
    }

    @Test fun `dates and numbers`() = runTest {
        assertEquals("February has 28 days, and 29 in a leap year. This year, 2026: 28.", both("month_days", "month" to "פברואר").second)
        assertEquals("April has 30 days.", both("month_days", "month" to "April").second)
        assertEquals("Yes, 2028 is a leap year, with 366 days.", both("leap_year", "year" to 2028.0).second)
        assertTrue(both("leap_year").second.endsWith("2028."))
        assertTrue(both("days_between", "from" to "2026-05-01", "to" to "2026-06-15").second.endsWith(": 45 days."))
        assertTrue(both("age_from_year", "year" to 1990.0).second.startsWith("35 or 36"))
        assertTrue(both("star_sign", "date" to "2027-05-05").second.contains("Taurus"))
        assertEquals("4 days are left in 2026.", both("year_left").second)
        // Israel: the Friday before the last Sunday of March.
        both("clock_change").second.let { assertTrue(it, it.startsWith("Summer time starts on Friday") && it.contains("26") && it.contains("2027")) }
        assertEquals("1999 = MCMXCIX", both("number_write", "number" to 1999.0, "how" to "roman").second)
        assertEquals("50 = 110010", both("number_write", "number" to 50.0, "how" to "binary").second)
        assertNull(WrittenNumbers.roman(4000))
        assertEquals(12.0, Sums.value("the square root of 144")!!, 0.0)
        assertEquals(5.0, Sums.value("שורש של 9 ועוד 2")!!, 0.0)
    }

    @Test fun `everything that the phrases name has an answer`() = runTest {
        assertEquals(Facts.all.keys, named("general_fact"))
        assertTrue(both("element_fact", "name" to "זהב").second.contains("Au"))
        assertTrue(both("element_fact", "name" to "Fe").second.startsWith("Iron"))
        for (what in named("small_talk")) assertTrue(what, registry.run("small_talk", mapOf("what" to what)) is ActionResult.Done)
    }

    @Test fun `jokes do not repeat before all were told, and a riddle has an answer`() = runTest {
        for (language in listOf("he", "en")) assertTrue(treats.all("joke $language").size >= 15)
        val count = treats.all("joke en").size
        assertEquals(count, List(count) { treats.joke().english }.toSet().size)
        assertTrue(registry.run("riddle_answer") is ActionResult.NotUnderstood)
        both("riddle_tell")
        val answer = treats.open!!.answer.english
        assertEquals(answer, both("riddle_answer").second)
        assertTrue(registry.run("riddle_answer") is ActionResult.NotUnderstood)
    }

    @Test fun `another one repeats a joke or a throw, and nothing else`() {
        for (id in listOf("joke_tell", "dice_roll")) for (said in listOf("another one", "עוד אחת", "עוד", "one more please", "again"))
            assertEquals(said, listOf(ActionCall(id, emptyMap())), FollowUps.read(said, ActionCall(id, emptyMap())))
        assertEquals(null, FollowUps.read("another one", ActionCall("message_send", mapOf("contact" to "dan", "message" to "hi"))))
        assertEquals(null, FollowUps.read("another one", ActionCall("list_clear", emptyMap())))
    }

    @Test fun `the answer to what should I write becomes the message`() {
        val open = ActionCall("message_send", mapOf("contact" to "אמא"))
        assertEquals(listOf(ActionCall("message_send", mapOf("contact" to "אמא", "message" to "אני בדרך"))), FollowUps.read("אני בדרך", open))
        assertEquals(emptyList<ActionCall>(), FollowUps.read("תבטל את זה", open))
    }
}
