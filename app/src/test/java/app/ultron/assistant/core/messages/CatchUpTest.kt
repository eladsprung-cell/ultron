package app.ultron.assistant.core.messages

import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeChatMessageDao
import app.ultron.assistant.actions.ExtraActions
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.Summarizer
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.testContext
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatchUpTest {
    private val clock = LocalDateTime.of(2026, 12, 22, 10, 0)
    private val now = System.currentTimeMillis()
    private val dao = FakeChatMessageDao()
    private val brain = FakeBrain()
    private val catchUp = CatchUp(testContext(), dao, Summarizer(brain))
    private var at = 0L
    private fun message(sender: String, text: String, group: String = "Family") = ChatMessage(app = ChatApp.WHATSAPP, person = group, sender = sender, text = text, time = now - 60_000 + at++, incoming = true, read = false)
    private val chat = listOf(
        message("Dana", "good morning"), message("Avi", "Elad, can you bring the chairs?"), message("Noa", "Dinner tomorrow at 19:30"), message("Dana", "החלטנו על פיצה"), message("Avi", "haha"),
    )
    private fun points(text: String) = CatchUpRules.points(listOf(message("Avi", text)), listOf("Elad"), clock).map { it.kind }

    @Test fun `rules find what matters, in the right order`() {
        val found = CatchUpRules.points(chat, listOf("Elad"), clock)
        assertEquals(listOf(PointKind.TO_ME, PointKind.PLAN, PointKind.DECISION), found.map { it.kind })
        assertEquals(LocalDateTime.of(2026, 12, 23, 19, 30), found[1].time?.time)
        assertEquals(listOf(PointKind.TO_ME), points("אלעד אתה בא?"))
        assertEquals(listOf(PointKind.PLAN), points("נפגשים מחר אצל נועה, ניפגש בכניסה"))
        assertEquals(emptyList<PointKind>(), points("today was a nice day"))
        assertEquals(emptyList<PointKind>(), points("זה עלה 50 שקל"))
    }

    @Test fun `a summary keeps only what stands in real messages`() {
        val answer = "ME|2|Someone asks you to bring chairs\nPLAN|3|Dinner tomorrow at 19:30\nTOPIC|99|Something invented\nTOPIC|1|Noa is angry\nhello\nDECISION|4|Pizza was chosen"
        val points = CatchUp.read(answer, chat, clock)
        assertEquals(listOf("Someone asks you to bring chairs", "Dinner tomorrow at 19:30", "Pizza was chosen"), points.map { it.text })
        assertEquals(listOf("Avi"), points[0].senders)
    }

    @Test fun `the next question starts where the last one ended`() = runBlocking {
        chat.forEach { dao.add(it) }
        dao.add(message("Dana", "hi", "Dana"))
        val waiting = catchUp.waiting("family", now)
        assertEquals(5, waiting.values.single().size)
        val reports = catchUp.tell(waiting, listOf("Elad"), cloud = false, Language.ENGLISH, now, clock)
        assertTrue(brain.requests.isEmpty())
        val said = ExtraActions.describe(reports, hebrew = false)
        assertTrue(said, said.startsWith("Family: 5 messages since ") && said.contains("To you: Elad, can you bring the chairs? (Avi)") && said.contains("Some may be missing"))
        assertEquals("Asking again at once repeats it", 5, catchUp.waiting(null, now + 1_000).values.single().size)
        assertTrue(catchUp.waiting(null, now + 11 * 60_000).isEmpty())
    }

    @Test fun `with permission Gemini sums it up, and a bad answer falls back to the rules`() = runBlocking {
        chat.forEach { dao.add(it) }
        brain.script = { emit(BrainEvent.Text("TOPIC|1,5|Small talk")) }
        val good = catchUp.tell(catchUp.waiting(null, now), listOf("Elad"), cloud = true, Language.ENGLISH, now, clock).single()
        assertTrue(good.byCloud)
        assertEquals(listOf("Dana", "Avi"), good.points.single().senders)
        assertTrue("What people wrote is only data", brain.requests.single().actions.isEmpty())
        brain.script = { emit(BrainEvent.Text("I cannot do that")) }
        assertFalse(catchUp.tell(catchUp.waiting(null, now), listOf("Elad"), cloud = true, Language.ENGLISH, now, clock).single().byCloud)
    }
}
