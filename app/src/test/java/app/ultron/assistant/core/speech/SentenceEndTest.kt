package app.ultron.assistant.core.speech

import app.ultron.assistant.FakeHearing
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.offline.Microphone
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.offline.LocalSpeech
import java.time.LocalDateTime
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SentenceEndTest {
    private val engine = CommandEngine()
    private fun after(text: String) = SentenceEnd.after(text, engine.parse(text, LocalDateTime.of(2026, 12, 22, 10, 0)))

    @Test fun `complete commands do not wait for silence`() =
        listOf("turn on the flashlight", "תדליק את הפנס", "skip this song", "דלג שיר", "skip", "what time is it", "מה השעה", "כמה סוללה יש לי", "pause the music", "cancel the timer", "volume up")
            .forEach { assertEquals(it, SentenceEnd.COMPLETE, after(it)) }

    @Test fun `commands that can go on wait a little longer`() =
        listOf("turn on the light", "תדליק את האור בסלון", "set a timer for 5 minutes", "wake me up at 7", "call mom", "open youtube").forEach { assertEquals(it, SentenceEnd.UNSURE, after(it)) }

    @Test fun `what is not finished gets all the silence that the user chose`() =
        listOf("remind me to buy milk", "תזכיר לי לקנות חלב", "text dan i am late", "תוסיף חלב לרשימה", "stop", "תבטל", "turn on the", "תדליק את", "set a timer", "remember that my car is red", "why is the sky blue", "turn on another").forEach { assertEquals(it, null, after(it)) }

    @Test fun `the phone's own recognizer ends early too`() = runBlocking {
        val hearing = FakeHearing().apply { languages += Language.HEBREW }
        var pieces = 0
        val microphone = object : Microphone { override fun sound() = flow { repeat(300) { pieces++; emit(ShortArray(1_600)) } } }
        suspend fun heard(enough: (suspend (String) -> Long?)?): Int {
            hearing.script = listOf(16_000 to "תדליק את הפנס"); pieces = 0
            assertEquals(SpeechEvent.Final("תדליק את הפנס"), LocalSpeech(hearing, microphone).listen(ListenOptions(SpeechLanguage.AUTO, Language.HEBREW, 5, enough = enough)).toList().last())
            return pieces
        }
        assertTrue(heard { after(it) } < heard(null) - 30)
    }
}
