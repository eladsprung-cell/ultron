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
    private val both = BothLanguages(testContext(), microphone, CommandEngine()).also { it.sdk = 36; it.hebrewPhone = false }
    private var mayAsk = true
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
    private fun listen(one: (ListenOptions) -> Flow<SpeechEvent>, feed: AudioFeed? = null) = runBlocking { both.listen(ListenOptions(SpeechLanguage.AUTO, Language.ENGLISH, 2, feed, mayAskAgain = mayAsk), one).toList() }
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
        // Twice, because once can be a slow moment.
        repeat(2) { assertTrue(listen(hears("why is it so", "וואי איז", refuse = true)).single() is SpeechEvent.Final) }
        asked.clear()
        assertEquals(listOf(SpeechEvent.Final("hello")), listen({ options -> flow { asked += options.language; assertEquals(null, options.feed); emit(SpeechEvent.Final("hello")) } }))
        assertEquals(listOf(SpeechLanguage.AUTO), asked)
    }

    @Test fun `a recognizer that never answers the second time does not hold up the answer for long`() {
        var times = 0
        val began = System.nanoTime()
        assertEquals(listOf(SpeechEvent.Failed(SpeechError.SAY_AGAIN, next = Language.HEBREW)), listen({ flow { if (times++ > 0) awaitCancellation(); delay(30); emit(SpeechEvent.Final("masha")) } }))
        assertTrue(System.nanoTime() - began < 8_000_000_000)
    }

    @Test fun `only a loud sound counts as speech`() {
        assertTrue(someoneSpoke(List(10) { if (it > 5) voice else ShortArray(1_600) }))
        assertFalse(someoneSpoke(List(10) { ShortArray(1_600) { 40 } }))
    }

    @Test fun `one hiccup does not switch Hebrew off, from a friend's report`() {
        listen(hears("why is it so", "וואי איז", refuse = true))
        assertEquals("תשים שעון מעורר לשבע", said("tasim shaon", "תשים שעון מעורר לשבע"))
    }

    @Test fun `without a second look he asks once to say it again, in the other language`() {
        repeat(2) { listen(hears("why is it so", "וואי איז", refuse = true)) }
        val alone = { options: ListenOptions -> flow { asked += options.language; emit(SpeechEvent.Final(if (options.fallback == Language.HEBREW) "תדליק את הפנס" else "tadlik at pan")) } }
        assertEquals(listOf(SpeechEvent.Failed(SpeechError.SAY_AGAIN, next = Language.HEBREW)), listen(alone))
        assertEquals(listOf(SpeechEvent.Final("תדליק את הפנס")), listen(alone))
        assertEquals(listOf(SpeechEvent.Final("תדליק את הפנס")), listen(alone))
    }

    @Test fun `a name that he does not know is asked about only once`() {
        repeat(2) { listen(hears("why is it so", "וואי איז", refuse = true)) }
        val name = { _: ListenOptions -> flow<SpeechEvent> { emit(SpeechEvent.Final("Albert Einstein")) } }
        mayAsk = false // It answers a question of Ultron's.
        assertEquals(listOf(SpeechEvent.Final("Albert Einstein")), listen(name))
        mayAsk = true
        assertTrue(listen(name).single() is SpeechEvent.Failed)
        assertEquals(listOf(SpeechEvent.Final("Albert Einstein")), listen(name))
    }

    @Test fun `a phone with Hebrew starts in Hebrew, also with English screens`() {
        assertEquals(Language.ENGLISH, both.first(Language.ENGLISH))
        both.hebrewPhone = true
        assertEquals(Language.HEBREW, both.first(Language.ENGLISH))
    }

    @Test fun `only a real refusal opens the microphone`() {
        fun after(error: Int, retried: Boolean = false, otherCode: Boolean = false) = afterError(error, ownSound = true, retried, otherCode)
        listOf(android.speech.SpeechRecognizer.ERROR_NETWORK, android.speech.SpeechRecognizer.ERROR_SERVER, android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY).forEach { assertEquals(AfterError.RETRY, after(it)) }
        assertEquals(AfterError.FAIL, after(android.speech.SpeechRecognizer.ERROR_NETWORK, retried = true))
        assertEquals(AfterError.OTHER_CODE, after(android.speech.SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, otherCode = true))
        assertEquals(AfterError.MICROPHONE, after(android.speech.SpeechRecognizer.ERROR_AUDIO))
        assertEquals(AfterError.FAIL, after(android.speech.SpeechRecognizer.ERROR_NO_MATCH))
    }

    @Test fun `a recognizer that failed gets the whole sound again`() {
        val feed = AudioFeed(List(3) { shortArrayOf(it.toShort()) }).also { it.close() }
        fun read() = runBlocking { feed.sound().toList().size }
        assertEquals(3, read()); assertEquals(0, read()); feed.again(); assertEquals(3, read())
    }
}
