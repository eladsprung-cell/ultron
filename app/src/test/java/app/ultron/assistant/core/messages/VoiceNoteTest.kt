package app.ultron.assistant.core.messages

import app.ultron.assistant.core.dictation.Spot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Acts like the recorder of WhatsApp. The real one still has to be tried on a phone. */
private class PretendWhatsApp(val hebrew: Boolean = false, var title: String = "Dani") : RecorderScreen {
    enum class Mode { CLOSED, CHAT, RECORDING, PAUSED }
    var mode = Mode.CLOSED
    var sent = 0
    var deleted = 0
    var call = false
    var package_ = "com.whatsapp"
    var draft = ""
    var locks = true
    var renamed = false
    /** Other words for the same buttons, a microphone that only knows touches, and a time that is spoken. */
    var otherWords = false

    private fun name(english: String, he: String) = if (renamed) "" else if (hebrew) he else english
    private fun button(label: String, left: Int) = Spot("", label, true, true, left, 2100, left + 120, 2200)
    override fun app() = if (mode == Mode.CLOSED) "app.ultron.assistant" else package_
    override fun fieldText() = draft
    override fun inCall() = call
    override fun open(app: ChatApp, to: Recipient): Boolean { mode = Mode.CHAT; return true }

    private val mic get() = button(name("Voice message, double tap to record", "הודעה קולית, הקישו פעמיים להקלטה"), 940).copy(clickable = !otherWords)
    private val send get() = button(if (otherWords) name("Send voice message", "שליחת הודעה קולית") else name("Send", "שליחה"), 940)
    private val trash get() = button(if (otherWords) name("Delete recording", "מחיקת ההקלטה") else name("Delete", "מחיקה"), 20)
    private val pause get() = button(if (otherWords) name("Pause recording", "השהיית ההקלטה") else name("Pause", "השהיה"), 480)
    private val play get() = button(name("Play voice message", "הפעלה של הודעה קולית"), 200)
    private val timer get() = Spot("", if (otherWords) name("4 seconds", "4 שניות") else "0:04", false, true, 200, 2120, 300, 2180)

    override fun spots(): List<Spot> {
        val head = Spot("", title, true, true, 150, 80, 600, 160)
        return listOf(head) + when (mode) {
            Mode.CLOSED -> emptyList()
            Mode.CHAT -> listOf(mic)
            Mode.RECORDING -> listOf(trash, timer, pause, send)
            Mode.PAUSED -> listOf(trash, play, timer, send)
        }
    }

    override fun press(spot: Spot): Boolean {
        when (spot) {
            trash -> { deleted++; mode = Mode.CHAT }
            send -> { sent++; mode = Mode.CHAT }
            pause -> mode = Mode.PAUSED
            play -> Unit
            else -> error("Pressed something else: $spot")
        }
        return true
    }

    override suspend fun holdAndLock(spot: Spot, locked: () -> Boolean): Boolean {
        assertEquals(mic, spot)
        if (locks) mode = Mode.RECORDING
        return locked()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNoteTest {
    private val dani = Recipient("Dani", "+972501234567")
    private val said = mutableListOf<String>()
    private var last = NoteState()

    private fun TestScope.start(phone: PretendWhatsApp, words: String?, answers: Channel<NoteAnswer>) =
        async { VoiceNoteFlow(phone, { said += it }, { null }) { last = it }.run(ChatApp.WHATSAPP, dani, words, answers) }

    @Test fun `the user records, hears it and sends, in both languages`() = runTest {
        for (hebrew in listOf(false, true)) {
            val phone = PretendWhatsApp(hebrew)
            val answers = Channel<NoteAnswer>(4)
            val done = start(phone, null, answers)
            advanceTimeBy(3_000)
            assertEquals(NoteStep.RECORDING, last.step)
            answers.send(NoteAnswer.FINISH)
            advanceTimeBy(3_000)
            assertEquals(NoteStep.DECIDE, last.step)
            assertEquals(0, phone.sent)
            answers.send(NoteAnswer.SEND)
            assertTrue(done.await())
            assertEquals(1, phone.sent)
        }
    }

    @Test fun `it knows the buttons by other words too`() = runTest {
        for (hebrew in listOf(false, true)) {
            val phone = PretendWhatsApp(hebrew).apply { otherWords = true }
            val answers = Channel<NoteAnswer>(4)
            val done = start(phone, null, answers)
            advanceTimeBy(3_000)
            assertEquals("hebrew=$hebrew ${last.problem}", NoteStep.RECORDING, last.step)
            answers.send(NoteAnswer.FINISH)
            advanceTimeBy(3_000)
            answers.send(NoteAnswer.SEND)
            assertTrue(done.await())
            assertEquals(1, phone.sent)
        }
    }

    @Test fun `ultron says the words, then the user says them instead`() = runTest {
        val phone = PretendWhatsApp()
        val answers = Channel<NoteAnswer>(4)
        val done = start(phone, "On my way", answers)
        advanceTimeBy(5_000)
        assertEquals(listOf("On my way"), said)
        answers.send(NoteAnswer.AGAIN)
        advanceTimeBy(5_000)
        assertEquals(1, phone.deleted)
        assertEquals(NoteStep.RECORDING, last.step)
        assertTrue(last.speakYourself)
        answers.send(NoteAnswer.FINISH)
        advanceTimeBy(3_000)
        answers.send(NoteAnswer.SEND)
        assertTrue(done.await())
        assertEquals(1, said.size)
    }

    @Test fun `cancel deletes and sends nothing`() = runTest {
        val phone = PretendWhatsApp()
        val answers = Channel<NoteAnswer>(4)
        val done = start(phone, "Hi", answers)
        advanceTimeBy(5_000)
        answers.send(NoteAnswer.CANCEL)
        assertFalse(done.await())
        assertEquals(0, phone.sent)
        assertEquals(1, phone.deleted)
        assertNull(last.problem)
    }

    @Test fun `a wrong chat is never recorded`() = runTest {
        val phone = PretendWhatsApp(title = "Boss")
        assertFalse(start(phone, "Hi", Channel(4)).await())
        assertEquals(NoteProblem.WRONG_CHAT, last.problem)
        assertEquals(0, phone.sent + phone.deleted)
        assertTrue(said.isEmpty())
    }

    @Test fun `a phone call or leaving the app stops it without sending`() = runTest {
        for (event in listOf<PretendWhatsApp.() -> Unit>({ call = true }, { package_ = "com.android.systemui" })) {
            val phone = PretendWhatsApp()
            val done = start(phone, null, Channel(4))
            advanceTimeBy(3_000)
            phone.event()
            assertFalse(done.await())
            assertEquals(0, phone.sent)
            assertTrue(last.problem == NoteProblem.CALL || last.problem == NoteProblem.LEFT_APP)
        }
    }

    @Test fun `a changed whatsapp or a recording that does not lock sends nothing`() = runTest {
        for (phone in listOf(PretendWhatsApp().apply { renamed = true }, PretendWhatsApp().apply { locks = false }, PretendWhatsApp().apply { draft = "half a message" })) {
            assertFalse(start(phone, "Hi", Channel(4)).await())
            assertEquals(0, phone.sent)
            assertTrue(last.problem == NoteProblem.NO_BUTTON || last.problem == NoteProblem.NOT_RECORDING)
        }
    }

    @Test fun `closing the panel deletes the recording`() = runTest {
        val phone = PretendWhatsApp()
        val job = launch { VoiceNoteFlow(phone, {}, { null }) { last = it }.run(ChatApp.WHATSAPP, dani, null, Channel(4)) }
        advanceTimeBy(3_000)
        job.cancelAndJoin()
        assertEquals(1, phone.deleted)
        assertEquals(0, phone.sent)
    }

    @Test fun `only exact words answer`() {
        assertEquals(NoteAnswer.SEND, noteAnswer("תשלח"))
        assertEquals(NoteAnswer.SEND, noteAnswer("Send it."))
        assertEquals(NoteAnswer.CANCEL, noteAnswer("אל תשלחי"))
        assertEquals(NoteAnswer.CANCEL, noteAnswer("Don't send"))
        assertNull(noteAnswer("I will send it tomorrow"))
        assertNull(noteAnswer("תשלח לי את הקובץ"))
    }
}
