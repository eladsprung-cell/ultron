package app.ultron.assistant.core.chat

import app.ultron.assistant.*
import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.command.ActionPicker
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Ringing
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.VoiceInterrupt
import app.ultron.assistant.core.watch.WatchLink
import app.ultron.assistant.core.watch.WatchVoice
import app.ultron.watchlink.FromWatch
import app.ultron.watchlink.Phase
import app.ultron.watchlink.ToWatch
import app.ultron.watchlink.WatchLine
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A whole conversation from the watch: the real engine and registry, and a watch made of messages. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [32], application = android.app.Application::class)
class WatchLinkTest {
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val settings = SettingsStore(FakePreferences())
    private val speaker = FakeSpeaker()
    private val ears = FakeEars()
    private val device = FakeDevice()
    private val called = mutableListOf<String>()
    private var kids = false
    private val registry = ActionRegistry(
        setOf(
            action("call_contact", "שיחה", "Calls", text("contact", "שם", "Name"), confirm = true, prepare = { said ->
                if (said.text("contact").lowercase() == "dani") Preparation.Choose(LocalizedText("למי?", "Who?"), listOf("Dani Cohen", "Dani Levi").map { Choice(it, mapOf("contact" to it)) })
                // A clear sentence needs no question on the phone.
                else Preparation.Ready(said.values, LocalizedText("להתקשר?", "Call?"), harmless = said.text("contact") == "home")
            }) { called += it.text("contact"); done("מתקשר.", "Calling.") },
            action("web_search", "חיפוש", "Search", text("query", "מה", "What")) { ActionResult.Done(LocalizedText("הסוד", "The secret"), isPrivate = true) },
        ),
        device, object : Gate { override val kids get() = this@WatchLinkTest.kids },
    )
    private val texts = object : SpokenTexts {
        override val screenLanguage = Language.ENGLISH
        override fun error(error: BrainError, language: Language) = error.name
        override fun result(result: ActionResult, language: Language) = (result as? ActionResult.Done)?.message?.inLanguage(language) ?: result.toString()
    }
    private val commands = CommandEngine().apply { thinking = kotlinx.coroutines.Dispatchers.Unconfined }
    private val engine = ChatEngine(
        ChatRepository(FakeChatDao()), FakeBrain(), commands, ActionPicker(commands, registry), registry, MemoryRepository(FakeMemoryDao()), settings, ears, speaker,
        object : VoiceInterrupt { override suspend fun awaitVoice(): Boolean = awaitCancellation() }, texts, Ringing(), scope,
    )
    private val net = FakeWatchNet()
    private var phoneShown = 0
    private val link = WatchLink(engine, registry, settings, speaker, texts, net, { phoneShown++ }, scope)

    private fun test(block: suspend TestScope.() -> Unit) = scope.runTest { settings.update { it.copy(watchOn = true) }; block() }
    private suspend fun TestScope.say(text: String, sure: Boolean = true, id: Long = 1, node: String = "watch") { launch { link.receive(node, WatchLine.SAY, FromWatch(id, text, sure).bytes()) }; advanceTimeBy(5_000) }
    private suspend fun TestScope.answer(option: Int, sure: Boolean = true, node: String = "watch", question: Int = last.question) { launch { link.receive(node, WatchLine.ANSWER, FromWatch(1, sure = sure, question = question, option = option).bytes()) }; advanceTimeBy(5_000) }
    private val last get() = net.sent.last().second

    @Test fun `a question gets its answer on the watch and nobody listens on the phone`() = test {
        settings.update { it.copy(speakTypedReplies = true) }
        say("Who was Newton")
        assertEquals("watch", net.sent.last().first)
        assertEquals(Phase.THINKING, net.sent.first().second.phase)
        assertEquals("Hello there.", last.text)
        assertEquals(Phase.DONE, last.phase)
        assertTrue(last.aloud)
        assertEquals(emptyList<String>(), speaker.said)
        assertEquals(0, ears.asked)
    }

    @Test fun `the phone reads the answer once when the user chose that`() = test {
        settings.update { it.copy(watchVoice = WatchVoice.PHONE) }
        say("Who was Newton")
        assertEquals(listOf("Hello there."), speaker.said)
        assertFalse(last.aloud)
    }

    @Test fun `a yes on the wrist counts`() = test {
        say("call mom")
        assertEquals(Phase.ASKING, last.phase)
        assertEquals("Call?", last.text)
        assertEquals(0, phoneShown)
        answer(0)
        assertEquals(listOf("mom"), called)
        assertEquals("Calling.", last.text)
    }

    @Test fun `a spoken yes on the wrist counts, and a no needs no proof`() = test {
        say("call mom"); say("yes", id = 2)
        assertEquals(listOf("mom"), called)
        say("call dad", id = 3); answer(FromWatch.NO, sure = false)
        assertEquals(listOf("mom"), called)
        assertEquals(Phase.DONE, last.phase)
    }

    @Test fun `without proof the question is only on the phone`() = test {
        say("call mom", sure = false)
        assertTrue(last.hidden)
        assertEquals("", last.text)
        assertEquals(1, phoneShown)
        answer(0, sure = false)
        say("yes", sure = false, id = 2)
        assertEquals(emptyList<String>(), called)
        // A new command can be answered on the phone.
        say("call mom", sure = false, id = 3)
        engine.answerQuestion(0); advanceUntilIdle()
        assertEquals(listOf("mom"), called)
    }

    @Test fun `without proof even a clear command asks`() = test {
        say("call home", sure = false)
        assertEquals(emptyList<String>(), called)
        assertEquals(Phase.ASKING, last.phase)
        engine.stop(); advanceUntilIdle()
        say("call home", id = 2)
        assertEquals(listOf("home"), called)
    }

    @Test fun `a taken off watch cannot say yes to a question it showed`() = test {
        say("call mom"); answer(0, sure = false)
        assertEquals(emptyList<String>(), called)
        // It is still open, so it can be answered on the phone.
        org.junit.Assert.assertNotNull(engine.state.value.question)
        engine.stop()
    }

    @Test fun `another watch and an old question do not count`() = test {
        say("call mom")
        val old = last.question
        answer(0, node = "other"); answer(0, question = old + 1); answer(7)
        assertEquals(emptyList<String>(), called)
        engine.stop()
    }

    @Test fun `a list is chosen on the watch`() = test {
        say("call dani")
        assertEquals(listOf("Dani Cohen", "Dani Levi"), last.options)
        answer(1)
        assertEquals(listOf("Dani Levi"), called)
    }

    @Test fun `private answers need proof`() = test {
        say("search the web for x", sure = false)
        assertEquals(Triple(Phase.DONE, "", true), Triple(last.phase, last.text, last.hidden))
        say("search the web for x", id = 2)
        assertEquals("The secret", last.text)
    }

    @Test fun `the watch never sees what is asked on the phone`() = test {
        say("Who was Newton"); val before = net.sent.size
        engine.send("call mom"); advanceTimeBy(5_000)
        assertEquals(before, net.sent.size)
        // Not even as an answer to the question of the phone.
        say("yes", id = 2)
        assertEquals(emptyList<String>(), called)
        // And a question of the watch is dropped when the phone goes on.
        say("call dad", id = 3); engine.send("Who was Newton"); advanceTimeBy(5_000)
        assertEquals(Phase.READY, last.phase)
        assertFalse(net.sent.any { it.second.id == 3L && it.second.text == "Hello there." })
    }

    @Test fun `stop on the watch ends it`() = test {
        say("call mom")
        link.receive("watch", WatchLine.STOP, FromWatch(1).bytes()); advanceUntilIdle()
        assertEquals(Phase.DONE, last.phase)
        assertFalse(engine.state.value.working)
        assertEquals(null, engine.state.value.question)
    }

    @Test fun `off by default, and off for children`() = test {
        settings.update { it.copy(watchOn = false) }
        assertEquals(Phase.OFF, ToWatch.read(link.receive("watch", WatchLine.SAY, FromWatch(1, "Who was Newton", true).bytes()))?.phase)
        settings.update { it.copy(watchOn = true) }; kids = true
        assertEquals(Phase.KIDS, ToWatch.read(link.receive("watch", WatchLine.HELLO, FromWatch(1).bytes()))?.phase)
        assertEquals(emptyList<Any>(), net.sent)
        kids = false
        assertEquals(Phase.READY, ToWatch.read(link.receive("watch", WatchLine.HELLO, FromWatch(1).bytes()))?.phase)
        link.receive("watch", WatchLine.SAY, "nonsense".toByteArray())
        assertEquals(emptyList<Any>(), net.sent)
    }
}
