package app.ultron.watch

import app.ultron.watchlink.FromWatch
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch
import app.ultron.watchlink.WatchLine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionTest {
    private class Line : PhoneLine {
        val sent = mutableListOf<Pair<String, FromWatch>>()
        override val news = MutableSharedFlow<ToWatch>()
        var reply: suspend (String) -> ToWatch? = { ToWatch(0, Phase.READY) }
        // Through bytes, as in real life.
        override suspend fun ask(path: String, words: FromWatch): ToWatch? { sent += path to FromWatch.read(words.bytes())!!; return reply(path) }
        suspend fun tell(state: ToWatch) = news.emit(ToWatch.read(state.bytes())!!)
    }

    private val line = Line()
    private var worn = true
    private var number = 0L

    private fun talk(block: suspend Session.() -> Unit) = runTest(UnconfinedTestDispatcher()) { Session(line, { worn }, backgroundScope) { ++number }.block() }
    private val question = ToWatch(1, Phase.ASKING, "להתקשר?", hebrew = true, question = 7, options = listOf("דני כהן", "דני לוי"))

    @Test fun `words go to the phone and the answer comes back`() = talk {
        say(" תדליק פנס ")
        assertEquals(WatchLine.SAY to FromWatch(1, "תדליק פנס", sure = true), line.sent.single())
        line.tell(ToWatch(1, Phase.DONE, "הפנס דולק.", hebrew = true))
        assertEquals("הפנס דולק.", (screen.value as Screen.From).phone.text)
        forget()
        assertEquals(Screen.Idle, screen.value)
        // Words that come after it was forgotten do not appear again.
        line.tell(ToWatch(1, Phase.DONE, "הפנס דולק."))
        assertEquals(Screen.Idle, screen.value)
    }

    @Test fun `an answer takes the number of the question`() = talk {
        say("x"); line.tell(question); answer(1)
        assertEquals(WatchLine.ANSWER to FromWatch(1, sure = true, question = 7, option = 1), line.sent.last())
        line.tell(question); answer(null)
        assertEquals(FromWatch.NO, line.sent.last().second.option)
    }

    @Test fun `a watch that was taken off meanwhile cannot say yes`() = talk {
        say("x"); line.tell(question)
        worn = false
        answer(0)
        assertEquals(WatchLine.SAY, line.sent.last().first)
        assertTrue((screen.value as Screen.From).phone.hidden)
        assertEquals("", (screen.value as Screen.From).phone.text)
    }

    @Test fun `no phone, a phone that is off, and an answer that never comes`() = talk {
        line.reply = { null }
        say("x")
        assertEquals(Screen.NoPhone, screen.value)
        line.reply = { ToWatch(0, Phase.OFF) }
        say("x")
        assertEquals(Phase.OFF, (screen.value as Screen.From).phone.phase)
        val end = CompletableDeferred<ToWatch?>(); line.reply = { end.await() }
        say("x"); line.tell(ToWatch(3, Phase.THINKING)); end.complete(null)
        assertEquals(Screen.TooLate, screen.value)
    }

    @Test fun `looking away closes an open question, but not one on the phone`() = talk {
        say("x"); line.tell(question); leave()
        assertEquals(WatchLine.STOP, line.sent.last().first)
        say("x"); line.tell(ToWatch(2, Phase.ASKING, hidden = true)); leave()
        assertEquals(WatchLine.SAY, line.sent.last().first)
    }

    @Test fun `nonsense is no message`() {
        assertNull(ToWatch.read("{}".toByteArray())); assertNull(ToWatch.read(ByteArray(0))); assertNull(FromWatch.read("x".toByteArray()))
        assertEquals(WatchLine.MAX_TEXT, ToWatch.read(ToWatch(1, Phase.DONE, "a".repeat(9000)).bytes())!!.text.length)
    }
}
