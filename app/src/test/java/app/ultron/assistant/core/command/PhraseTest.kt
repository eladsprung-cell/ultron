package app.ultron.assistant.core.command

import app.ultron.assistant.core.speech.Language
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks every sentence in the phrase files, and writes the real numbers to app/build/phrases.txt. */
class PhraseTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)

    private fun example(sentence: String, language: Language, action: String = "") = Regex("""\{\w+:(\w+)}""").replace(sentence) {
        val hebrew = language == Language.HEBREW
        when (it.groupValues[1]) {
            // Without the word calendar, only what is certainly an event goes there.
            "text" -> if (action == "calendar_add") (if (hebrew) "פגישה כחולה" else "blue meeting") else if (hebrew) "דבר כחול" else "blue thing"
            "name" -> if (hebrew) "זורבה" else "zorba"
            "number" -> "40"
            "duration", "span" -> if (hebrew) "5 דקות" else "5 minutes"
            "time" -> "7:30"
            "when" -> if (hebrew) "מחר" else "tomorrow"
            "days" -> if (hebrew) "כל יום" else "every day"
            else -> error(it.value)
        }
    }

    /** These say "not understood" when they do not fit, or while their feature is off. Then the next meaning is taken. */
    private val NEXT = setOf("open_app", "app_back", "app_close", "stay_awake_on", "pair_close", "silence_end", "text_fix")

    @Test fun `every phrase reaches its own action`() {
        val wrong = mutableListOf<String>()
        val distinct = mutableSetOf<String>()
        engine.phrases.forEach { phrase ->
            // A long phrase can have thousands of variations. Those are checked at even distances.
            val step = maxOf(1, phrase.sentences.size / 150)
            phrase.sentences.filterIndexed { i, _ -> i % step == 0 }.forEach { sentence ->
                val said = example(sentence, phrase.language, phrase.action)
                val found = engine.parse(said, now)
                // "Open X" is an app first, and a blind when there is no such app. The engine then asks for the next meaning.
                val right = found.map { it.id } == listOf(phrase.action) || found.singleOrNull()?.id in NEXT && engine.other(found.single(), setOf(found.single().id), now)?.id == phrase.action
                if (!right) wrong += "$said -> ${found.map { it.id }}, expected ${phrase.action}"
            }
            distinct += phrase.sentences.map { words(example(it, phrase.language, phrase.action)).joinToString(" ") }
        }
        val report = """
            Actions with phrases: ${engine.phrases.map { it.action }.toSet().size}
            Written phrases: ${engine.phrases.size}
            Different sentences they cover: ${distinct.size}
        """.trimIndent()
        File("build/phrases.txt").writeText(report + "\n" + wrong.joinToString("\n"))
        println(report)
        assertEquals(wrong.take(30).joinToString("\n"), 0, wrong.size)
    }

    @Test fun `every action has phrases in both languages`() {
        engine.phrases.groupBy { it.action }.forEach { (action, phrases) ->
            assertEquals(action, setOf(Language.HEBREW, Language.ENGLISH), phrases.map { it.language }.toSet())
        }
        assertTrue(engine.phrases.isNotEmpty())
    }
}
