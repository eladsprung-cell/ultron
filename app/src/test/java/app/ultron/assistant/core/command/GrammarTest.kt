package app.ultron.assistant.core.command

import app.ultron.assistant.core.speech.Language
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** The fast grammar must understand everything exactly like the simple one that writes out every sentence. */
class GrammarTest {
    private val phrases = CommandEngine().phrases
    private val fast = Grammar(phrases)
    private val simple = WrittenOutGrammar(phrases)
    private val now = LocalDateTime.of(2026, 12, 23, 10, 0)

    private fun fill(sentence: String, language: Language, long: Boolean) = Regex("""\{\w+:(\w+)\}""").replace(sentence) {
        val hebrew = language == Language.HEBREW
        when (SlotType.valueOf(it.groupValues[1].uppercase())) {
            SlotType.NUMBER -> if (long) "25" else "7"
            SlotType.DURATION, SlotType.SPAN -> if (hebrew) "5 דקות" else "5 minutes"
            SlotType.TIME -> "7:30"
            SlotType.DAYS -> if (hebrew) "כל יום" else "every day"
            SlotType.WHEN -> if (hebrew) "מחר ב-8:00" else "tomorrow at 8:00"
            SlotType.TEXT, SlotType.NAME -> if (hebrew) (if (long) "דני של הבית" else "דני") else if (long) "the red house on time" else "dani"
        }
    }

    private fun compare(text: String) = assertEquals(text, simple.match(text, now), fast.match(text, now))

    @Test fun `every sentence is understood the same way`() {
        phrases.forEachIndexed { n, phrase -> phrase.sentences.forEachIndexed { i, sentence -> compare(fill(sentence, phrase.language, (i + n) % 2 == 0)) } }
    }

    @Test fun `mixed and broken sentences are understood the same way`() {
        val random = java.util.Random(7)
        val some = phrases.map { phrase -> fill(phrase.sentences.let { it[random.nextInt(it.size)] }, phrase.language, random.nextBoolean()) }
        repeat(6_000) {
            val one = some[random.nextInt(some.size)].split(' ').toMutableList()
            val other = some[random.nextInt(some.size)].split(' ')
            when (random.nextInt(4)) {
                0 -> one.removeAt(random.nextInt(one.size))
                1 -> one.add(random.nextInt(one.size + 1), other[random.nextInt(other.size)])
                2 -> one.addAll(other)
                else -> one[random.nextInt(one.size)] = other[random.nextInt(other.size)]
            }
            if (one.size in 1..14) compare(one.joinToString(" "))
        }
    }
}
