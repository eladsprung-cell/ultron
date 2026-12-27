package app.ultron.assistant.actions

import app.ultron.assistant.FakeDevice
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.know.Fun
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandbookActionsTest {
    private suspend fun ask(sentence: String, now: LocalDateTime = LocalDateTime.of(2026, 12, 27, 10, 0)): Pair<String, String> {
        val registry = ActionRegistry(HandbookActions { now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.actions.toSet(), FakeDevice())
        val call = CommandEngine().parse(sentence, now).single()
        return when (val result = registry.run(call.id, call.arguments)) {
            is ActionResult.Done -> result.message!!.let { it.hebrew to it.english }
            is ActionResult.Failed -> result.reason.let { it.hebrew to it.english }
            else -> "$result" to "$result"
        }
    }

    @Test fun `seasons and the weekend are counted from today`() = runTest {
        assertEquals("Summer starts in 176 days, around June 21.", ask("how many days until summer").second)
        assertEquals("הקיץ מתחיל בעוד 176 ימים, בערך ב-21.6.", ask("כמה ימים עד הקיץ").first)
        assertEquals("Winter starts in 359 days, around December 21.", ask("when does winter start").second)
        // December 27, 2026 is a Sunday.
        assertEquals("Friday is in 5 days.", ask("how long until the weekend").second)
        assertEquals("יום שישי מחר.", ask("כמה זמן עד סוף השבוע", LocalDateTime.of(2026, 12, 31, 9, 0)).first)
        assertEquals("It is the weekend now.", ask("how long until the weekend", LocalDateTime.of(2027, 1, 2, 9, 0)).second)
    }

    @Test fun `heights and areas`() = runTest {
        for (sentence in listOf("convert 5 feet 10 to cm", "how tall is 5 foot 10 in cm", "5 feet 10 inches to cm", "כמה זה 5 פיט ו-10 אינץ' בס\"מ")) {
            val call = CommandEngine().parse(sentence, LocalDateTime.of(2026, 12, 27, 10, 0)).single()
            assertEquals(sentence, "unit_convert", call.id); assertEquals(sentence, 5 + 10 / 12.0, call.arguments["amount"] as Double, 0.001)
        }
        assertEquals("The area is 78.54 square units.", ask("area of a circle with radius 5").second)
        assertEquals("השטח הוא 12, ביחידות מרובעות.", ask("מה השטח של מלבן 3 על 4").first)
        assertEquals("The area is 6 square units.", ask("area of a triangle with a base of 3 and a height of 4").second)
    }

    @Test fun `calories only for foods that are known`() = runTest {
        assertEquals("A medium apple, 182 grams: about 95 calories.", ask("how many calories in an apple").second)
        assertEquals("בננה בינונית, 118 גרם: בערך 105 קלוריות.", ask("כמה קלוריות יש בבננה").first)
        assertTrue("NotUnderstood" in ask("how many calories in a unicorn").second)
    }

    @Test fun `populations come from the table, in round numbers`() {
        fun people(name: String) = app.ultron.assistant.core.know.Handbook.people(app.ultron.assistant.core.know.Countries.find(name)!!)
        assertEquals("1.45 billion", people("India")!!.english); assertEquals("37 million", people("Poland")!!.english)
        assertEquals("10 מיליון", people("ישראל")!!.hebrew); assertTrue("thousand" in people("Malta")!!.english)
        assertEquals(null, people("Taiwan"))
    }

    @Test fun `every food can be read, and no word means two foods`() {
        val foods = app.ultron.assistant.core.know.Handbook.foods; val words = foods.flatMap { it.words }
        assertEquals(50, foods.size); assertEquals(words.size, words.toSet().size); assertTrue(foods.all { it.calories in 10..600 })
    }

    @Test fun `a deck has 52 different cards`() = runTest {
        assertEquals(52, HandbookActions.DECK.map { it.english }.toSet().size); assertEquals(52, HandbookActions.DECK.map { it.hebrew }.toSet().size)
        assertEquals(5, ask("draw 5 cards").second.split(", ").toSet().size)
    }

    @Test fun `every kind of fun has lines in both languages`() {
        for (kind in listOf("workout", "tease", "word")) Fun().pick(kind)!!.let { assertTrue(it.hebrew.any { c -> c in 'א'..'ת' }); assertTrue(it.english.first().isUpperCase()) }
    }
}
