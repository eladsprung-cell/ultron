package app.ultron.assistant.core.command

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What people really say for things that need only the phone. Before, some of it worked only because Gemini understood it. */
class EverydayWordingTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 23, 10, 0)

    /** The meanings in the order that the chat tries them. A smart device that does not exist is skipped there too. */
    private fun understood(text: String): String? {
        val calls = engine.parse(text, now)
        if (calls.size > 1) return calls.joinToString { it.id }
        var call = calls.singleOrNull()
        val tried = mutableSetOf<String>()
        while (call != null) {
            if (!call.id.startsWith("home_")) return call.id
            tried += call.id
            call = engine.other(call, tried, now)
        }
        return engine.guess(text, now)?.takeIf { it.sure }?.call?.id
    }

    @Test fun `everyday sentences need no internet`() {
        val lines = javaClass.getResource("/offline_sentences.txt")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val wrong = lines.flatMap { line ->
            val (ids, said) = line.split(": ", limit = 2)
            said.split(" | ").map { it to understood(it) }.filter { it.second !in ids.split("/") }.map { "${it.first} -> ${it.second}, expected $ids" }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `every loose wording reaches its own action`() {
        val wrong = engine.loosePhrases.flatMap { phrase ->
            phrase.sentences.map { it.replace("{item:text}", "milk").replace("{topic:text}", "gravity").replace("{app:name}", "spotify").replace("{seconds:duration}", if (it.any { c -> c in 'א'..'ת' }) "5 דקות" else "5 minutes") }
                .filter { engine.parse(it, now).isEmpty() && engine.guess(it, now)?.call?.id != phrase.action }.map { "$it -> ${engine.guess(it, now)}, expected ${phrase.action}" }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `a slip of the finger is understood, and asked about`() {
        mapOf("turn on the flashligt" to "flashlight_on", "set a timre for 5 minutes" to "timer_start", "תדליק את הפנסס" to "flashlight_on", "volumee up" to "volume_up").forEach { (text, id) ->
            val guess = engine.guess(text, now)
            assertEquals(text, id, guess?.call?.id)
            assertEquals(text, false, guess?.sure)
        }
        assertNull(engine.guess("what is the capital of france and why is it so nice", now))
    }

    @Test fun `turning something off is no insult`() {
        for (text in listOf("flash off", "fan off", "freezer off", "Flashlight off")) assertEquals(text, false, app.ultron.assistant.core.persona.Curses.isInsult(text))
        for (text in listOf("fuck you", "f*** off", "fck you", "fuck off", "screw you")) assertEquals(text, true, app.ultron.assistant.core.persona.Curses.isInsult(text))
    }
}
