package app.ultron.assistant.core.chat

import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeChatDao
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeMemoryDao
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.memory.ForgetAction
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.memory.RecallAction
import app.ultron.assistant.core.memory.RememberAction
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.VoiceInterrupt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEngineTest {
    private val dao = FakeChatDao()
    private val brain = FakeBrain()
    private val ears = FakeEars()
    private val speaker = FakeSpeaker()
    private val memories = MemoryRepository(FakeMemoryDao())
    private val settings = SettingsStore(FakePreferences())
    private val scope = TestScope(UnconfinedTestDispatcher())

    private val texts = object : SpokenTexts {
        override val screenLanguage = Language.ENGLISH
        override fun error(error: BrainError, language: Language) = error.name
        override fun result(result: ActionResult, language: Language) = when (result) {
            is ActionResult.Done -> result.message!!.inLanguage(language)
            is ActionResult.Failed -> result.reason.inLanguage(language)
            else -> result.toString()
        }
    }

    private val engine = ChatEngine(
        ChatRepository(dao), brain,
        ActionRegistry(setOf(RememberAction(memories), RecallAction(memories), ForgetAction(memories)), FakeDevice()),
        memories, settings, ears, speaker,
        object : VoiceInterrupt { override suspend fun awaitVoice(): Boolean = awaitCancellation() },
        texts, scope,
    )

    private fun test(block: suspend TestScope.() -> Unit) = scope.runTest { block() }
    private fun said(vararg texts: String) = assertEquals(texts.toList(), dao.saved.value.map { it.text })

    @Test fun `answers and saves both sides`() = test {
        engine.send("Hi")
        advanceUntilIdle()
        said("Hi", "Hello there.")
        assertEquals("Hi", brain.requests.single().turns.single().text)
        assertEquals(emptyList<String>(), speaker.said) // Typed, so not read aloud.
        assertFalse(engine.state.value.thinking)
    }

    @Test fun `memory works without the cloud, and its content never reaches it`() = test {
        engine.send("Remember that my locker is blue")
        advanceUntilIdle()
        engine.send("What do you remember?")
        advanceUntilIdle()
        assertTrue(brain.requests.isEmpty())
        assertTrue("my locker is blue" in dao.saved.value.last().text)
        engine.send("Hi")
        advanceUntilIdle()
        assertFalse("blue" in brain.requests.single().toString())
    }

    @Test fun `the cloud cannot read a private result`() = test {
        memories.remember("my locker is blue")
        var report = ""
        brain.script = { act ->
            report = act("memory_list", emptyMap())
            emit(BrainEvent.Text("Here you go."))
        }
        engine.send("List my facts")
        advanceUntilIdle()
        assertFalse("blue" in report)
        assertTrue(dao.saved.value.any { "blue" in it.text && it.localOnly })
    }

    @Test fun `memories are shared only when the user allows it`() = test {
        memories.remember("my locker is blue")
        settings.update { it.copy(shareMemories = true) }
        engine.send("Hi")
        advanceUntilIdle()
        assertTrue("my locker is blue" in brain.requests.single().instructions)
    }

    @Test fun `forgetting waits for a yes`() = test {
        memories.remember("my locker is blue")
        engine.send("Forget my locker")
        advanceUntilIdle()
        assertNotNull(engine.state.value.question)
        engine.send("no")
        advanceUntilIdle()
        assertEquals(1, memories.allNow().size)
        engine.send("Forget my locker")
        advanceUntilIdle()
        engine.send("yes")
        advanceUntilIdle()
        assertEquals(0, memories.allNow().size)
        assertNull(engine.state.value.question)
    }

    @Test fun `any other message is not a yes`() = test {
        memories.remember("my locker is blue")
        engine.send("Forget my locker")
        advanceUntilIdle()
        engine.send("What is the weather like on Mars?")
        advanceUntilIdle()
        assertEquals(1, memories.allNow().size)
        assertNull(engine.state.value.question)
        assertEquals(1, brain.requests.size)
    }

    @Test fun `the cloud cannot confirm its own action`() = test {
        memories.remember("my locker is blue")
        brain.script = { act -> emit(BrainEvent.Text(act("memory_forget", mapOf("query" to "locker")))) }
        engine.send("Clean up")
        advanceUntilIdle()
        assertEquals(1, memories.allNow().size)
        engine.answerQuestion(false)
        advanceUntilIdle()
        assertEquals(1, memories.allNow().size)
        assertEquals("The user said no. Nothing was done.", dao.saved.value.last().text)
    }

    @Test fun `stop keeps the part that arrived`() = test {
        brain.script = { emit(BrainEvent.Text("Once upon")); awaitCancellation() }
        engine.send("Tell a story")
        testScheduler.advanceTimeBy(1_000)
        assertEquals("Once upon", engine.state.value.answer)
        engine.stop()
        advanceUntilIdle()
        said("Tell a story", "Once upon")
        assertNull(engine.state.value.answer)
    }

    @Test fun `retry replaces a failed answer`() = test {
        brain.script = { throw BrainException(BrainError.OFFLINE) }
        engine.send("Hi")
        advanceUntilIdle()
        assertEquals("OFFLINE", dao.saved.value.last().error)
        assertTrue(engine.state.value.failed)
        brain.script = { emit(BrainEvent.Text("Back again")) }
        engine.retry()
        advanceUntilIdle()
        said("Hi", "Back again")
    }

    @Test fun `spoken questions get spoken answers, sentence by sentence`() = test {
        brain.script = { emit(BrainEvent.Text("One. Two")); emit(BrainEvent.Text(" more.")) }
        ears.next = flowOf(SpeechEvent.Ready, SpeechEvent.Partial("Count"), SpeechEvent.Final("Count"))
        engine.listen()
        advanceUntilIdle()
        assertEquals(listOf("One.", "Two more."), speaker.said)
        assertFalse(engine.state.value.listening)
    }

    @Test fun `saying stop does nothing else`() = test {
        ears.next = flowOf(SpeechEvent.Cancelled)
        engine.listen()
        advanceUntilIdle()
        assertTrue(dao.saved.value.isEmpty())
    }

    @Test fun `a spoken confirmation listens for the answer`() = test {
        memories.remember("המפתח במגירה")
        ears.next = flowOf(SpeechEvent.Final("כן"))
        engine.send("תשכח את המפתח", spoken = true)
        advanceUntilIdle()
        assertEquals(1, ears.asked)
        assertEquals(0, memories.allNow().size)
        assertEquals(listOf("לשכוח את זה? \"המפתח במגירה\"", "שכחתי."), speaker.said)
    }

    @Test fun `a password in a memory request is not kept in the history`() = test {
        engine.send("תזכור שהסיסמה שלי היא 1234")
        advanceUntilIdle()
        assertFalse(dao.saved.value.any { "1234" in it.text })
        assertFalse(dao.conversations.value.any { "1234" in it.title })
    }

    @Test fun `only a short clear answer is a yes or a no`() {
        listOf("yes", "Yes!", "כן", "כן.").forEach { assertEquals(it, true, parseYesNo(it)) }
        listOf("no", "לא", "Cancel", "תבטלי").forEach { assertEquals(it, false, parseYesNo(it)) }
        listOf("yes but not that", "maybe", "כן ולא").forEach { assertNull(it, parseYesNo(it)) }
    }
}
