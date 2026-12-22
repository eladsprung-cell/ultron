package app.ultron.assistant.core.speech

import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.offline.Microphone
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.wake.AudioFeed
import app.ultron.assistant.testContext
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BothLanguagesTest {
    private val voice = ShortArray(1_600) { if (it % 40 < 20) 4_000 else -4_000 }
    private var loud = true
    private val microphone = object : Microphone {
        override fun sound() = flow { while (true) { emit(ShortArray(1_600)); emit(if (loud) voice else ShortArray(1_600)); delay(1) } }
    }
    private val both = BothLanguages(testContext(), microphone, CommandEngine()).also { it.sdk = 36 }
    private val asked = mutableListOf<SpeechLanguage>()

    /** A recognizer that writes the same sound differently in each language. */
    private fun hears(english: String?, hebrew: String?, refuse: Boolean = false): (ListenOptions) -> Flow<SpeechEvent> = { options ->
        flow {
            asked += options.language
            if (refuse) options.feed?.apply { refused = true; close() } else assertTrue(options.feed!!.sound().first().isNotEmpty())
            delay(30)
            val text = if (options.language == SpeechLanguage.HEBREW) hebrew else english
            emit(if (text == null) SpeechEvent.Failed(SpeechError.NOTHING_HEARD) else SpeechEvent.Final(text))
        }
    }
    private fun listen(one: (ListenOptions) -> Flow<SpeechEvent>, feed: AudioFeed? = null) = runBlocking { both.listen(ListenOptions(SpeechLanguage.AUTO, Language.ENGLISH, 2, feed), one).toList() }
    private fun said(english: String?, hebrew: String?) = (listen(hears(english, hebrew)).single() as SpeechEvent.Final).text

    @Test fun `Hebrew on a phone with English screens, from the user's report`() {
        assertEquals("מה השעה", said("masha", "מה השעה"))
        // The next sentence starts in Hebrew, and a command needs no second look.
        asked.clear()
        assertEquals("תדליק את הפנס", said("tadlik at a pan", "תדליק את הפנס"))
        assertEquals(listOf(SpeechLanguage.HEBREW), asked)
    }

    @Test fun `questions keep the language they were asked in`() {
        val questions = listOf(
            "why is the sky blue" to "וואי איז דה סקיי בלו", "who was Albert Einstein" to "הו וואז אלברט איינשטיין", "tell me a story about a dragon" to "טל מי א סטורי אבאוט א דרגון",
            "llama her shamayim who leem" to "למה השמיים כחולים", "me hi albert einstein" to "מי היה אלברט איינשטיין", "the support lee sip or al yam" to "תספר לי סיפור על הים",
        )
        // The language of the sentence before must not decide.
        repeat(2) { questions.forEachIndexed { i, (english, hebrew) -> assertEquals(if (i < 3) english else hebrew, said(english, hebrew)) } }
    }

    @Test fun `words that one language cannot hear at all are found in the other`() = assertEquals("למה השמיים כחולים", said(null, "למה השמיים כחולים"))

    @Test fun `silence is not checked twice`() {
        loud = false
        assertEquals(listOf(SpeechEvent.Failed(SpeechError.NOTHING_HEARD)), listen(hears(null, "משהו")))
        assertEquals(1, asked.size)
    }

    @Test fun `the sound from the wake word is heard twice too`() {
        val feed = AudioFeed(List(20) { voice })
        assertEquals(listOf(SpeechEvent.Final("מה השעה")), listen(hears("masha", "מה השעה"), feed))
    }

    @Test fun `a recognizer that takes no sound still works`() {
        assertEquals(listOf(SpeechEvent.Final("masha")), listen(hears("masha", "מה השעה", refuse = true)))
        asked.clear()
        assertEquals(listOf(SpeechEvent.Final("hello")), listen({ options -> flow { asked += options.language; assertEquals(null, options.feed); emit(SpeechEvent.Final("hello")) } }))
        assertEquals(listOf(SpeechLanguage.AUTO), asked)
    }

    @Test fun `a recognizer that never answers the second time does not hold up the answer for long`() {
        var times = 0
        val began = System.nanoTime()
        assertEquals(listOf(SpeechEvent.Final("masha")), listen({ flow { if (times++ > 0) awaitCancellation(); delay(30); emit(SpeechEvent.Final("masha")) } }))
        assertTrue(System.nanoTime() - began < 8_000_000_000)
    }

    @Test fun `only a loud sound counts as speech`() {
        assertTrue(someoneSpoke(List(10) { if (it > 5) voice else ShortArray(1_600) }))
        assertFalse(someoneSpoke(List(10) { ShortArray(1_600) { 40 } }))
    }
}
