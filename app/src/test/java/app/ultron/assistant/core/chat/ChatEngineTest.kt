package app.ultron.assistant.core.chat

import app.ultron.assistant.FakeBrain
import app.ultron.assistant.FakeChatDao
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakeEars
import app.ultron.assistant.FakeMemoryDao
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSpeaker
import app.ultron.assistant.FakeListDao
import app.ultron.assistant.actions.ListActions
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.command.ActionPicker
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.memory.ForgetAction
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.memory.RecallAction
import app.ultron.assistant.core.memory.RememberAction
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Ringing
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.VoiceInterrupt
import app.ultron.assistant.core.wake.AudioFeed
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [32], application = android.app.Application::class)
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
            is ActionResult.NotUnderstood -> result.reason.inLanguage(language)
            is ActionResult.PermissionsMissing -> "needs permission"
            else -> result.toString()
        }
    }

    private val device = FakeDevice()
    private val called = mutableListOf<String>()
    private val lists = Lists(FakeListDao())
    private val call = action(
        "call_contact", "שיחה", "Calls", text("contact", "שם", "Name"), permissions = setOf(AppPermission.PHONE), confirm = true,
        prepare = { arguments ->
            when (val name = arguments.text("contact").lowercase()) {
                "dani" -> Preparation.Choose(LocalizedText("למי?", "Who?"), listOf("Dani Cohen", "Dani Levi").map { Choice(it, mapOf("contact" to it)) })
                "home" -> Preparation.Ready(arguments.values, LocalizedText("להתקשר?", "Call home?"))
                else -> Preparation.NotUnderstood(LocalizedText("אין $name", "No $name"))
            }
        },
    ) { called += it.text("contact"); done("מתקשר.", "Calling ${it.text("contact")}.") }

    private val searched = mutableListOf<String>()
    private val search = action("web_search", "חיפוש", "Search", text("query", "מה", "What")) { searched += it.text("query"); done("חיפשתי.", "Here it is.") }
    private var stopped = 0
    private val stopNow = action("stop_now", "עצירה", "Stops") { stopped++; done("בסדר.", "All right.") }
    /** "I finished my homework" is asked of the habits first, and this one is none. */
    private val habit = action("practice_done", "הרגל", "Habit", text("name", "שם", "Name")) { ActionResult.NotUnderstood(LocalizedText("אין הרגל כזה.", "There is no such habit.")) }
    private val registry = ActionRegistry(
        setOf(habit, stopNow, search, RememberAction(memories), RecallAction(memories), ForgetAction(memories), call) + ListActions(lists, androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()).actions, device,
    )
    private val commands = CommandEngine().apply { thinking = kotlinx.coroutines.Dispatchers.Unconfined }
    private val ringing = Ringing()

    private val game = app.ultron.assistant.core.game.GameHost(object : app.ultron.assistant.core.game.GameHost.Seen { override fun all() = emptySet<String>(); override fun set(keys: Set<String>) = Unit }, kotlin.random.Random(1)) { 0 }
    private val engine = ChatEngine(
        ChatRepository(dao), brain, commands, ActionPicker(commands, registry), registry,
        memories, settings, ears, speaker,
        object : VoiceInterrupt { override suspend fun awaitVoice(): Boolean = awaitCancellation() },
        texts, ringing, scope, game = game,
    )

    /** Talking on is off here, because the microphone of these tests says the same sentence again and again. */
    private fun test(block: suspend TestScope.() -> Unit) = scope.runTest { settings.update { it.copy(followUpSeconds = 0) }; block() }
    private fun said(vararg texts: String) = assertEquals(texts.toList(), dao.saved.value.map { it.text })

    @Test fun `answers and saves both sides`() = test {
        engine.send("Who was Newton")
        advanceUntilIdle()
        said("Who was Newton", "Hello there.")
        assertEquals("Who was Newton", brain.requests.single().turns.single().text)
        assertEquals(emptyList<String>(), speaker.said) // Typed, so not read aloud.
        assertFalse(engine.state.value.thinking)
    }

    @Test fun `a phone command still works when the free limit is used up`() = test {
        brain.script = { throw BrainException(BrainError.LIMIT) }
        engine.send("add milk")
        advanceUntilIdle()
        assertEquals("Added to the shopping list: milk.", dao.saved.value.last().text)
        assertFalse(engine.state.value.failed)
        // A question is no command, and the AI may already have done something.
        engine.send("who was Newton")
        advanceUntilIdle()
        assertEquals("LIMIT", dao.saved.value.last().error)
        brain.script = { act -> act("list_add", mapOf("item" to "eggs", "list" to "shopping")); throw BrainException(BrainError.LIMIT) }
        engine.send("add eggs")
        advanceUntilIdle()
        assertEquals("LIMIT", dao.saved.value.last().error)
    }

    @Test fun `what Gemini understood twice is done by the phone, until it was wrong`() = test {
        lists.add("shopping", "milk")
        val words = "what are we short of these days"
        brain.script = { act -> act("list_read", mapOf("list" to "shopping")); emit(BrainEvent.Text("There.")) }
        repeat(2) { engine.send(words); advanceUntilIdle() }
        assertEquals(2, brain.requests.size)
        // The third time works without Gemini.
        engine.send("What are we short of these days?"); advanceUntilIdle()
        assertEquals(2, brain.requests.size)
        assertTrue(engine.state.value.reply.orEmpty(), "milk" in engine.state.value.reply.orEmpty())
        engine.send("that's not what I meant"); advanceUntilIdle()
        assertEquals(2, brain.requests.size)
        assertEquals(ChatEngine.Forgotten.english, engine.state.value.reply)
        engine.send(words); advanceUntilIdle()
        assertEquals(3, brain.requests.size)
        // Switched off, nothing is learned or used.
        engine.send(words); advanceUntilIdle()
        settings.update { it.copy(learnWords = false) }
        engine.send(words); advanceUntilIdle()
        assertEquals(5, brain.requests.size)
    }

    @Test fun `a finished task is ticked, and talk about finishing is only talk`() = test {
        lists.add("tasks", "לסיים שיעורי בית")
        engine.send("סיימתי שיעורי בית"); advanceUntilIdle()
        assertTrue(lists.itemsOf("tasks").single().done)
        lists.add("tasks", "homework")
        engine.send("I finished my homework"); advanceUntilIdle()
        assertTrue(lists.itemsOf("tasks").all { it.done })
        brain.script = { emit(BrainEvent.Text("בתיאבון.")) }
        engine.send("סיימתי לאכול"); advanceUntilIdle()
        assertEquals(1, brain.requests.size)
        assertEquals("בתיאבון.", engine.state.value.reply)
    }

    @Test fun `an answer to a question of Gemini, a call and two actions teach nothing`() = test {
        brain.script = { act -> act("list_read", mapOf("list" to "shopping")); emit(BrainEvent.Text("Anything else?")) }
        engine.send("hello my good friend there"); advanceUntilIdle()
        brain.script = { act -> act("list_read", mapOf("list" to "shopping")); act("list_read", mapOf("list" to "tasks")); emit(BrainEvent.Text("There.")) }
        repeat(2) { engine.send("read me the whole lot"); advanceUntilIdle() }
        brain.script = { act -> act("web_search", mapOf("query" to "cats")); emit(BrainEvent.Text("There.")) }
        repeat(2) { engine.send("cats would be nice now"); advanceUntilIdle() }
        assertTrue(app.ultron.assistant.core.chat.Learned.read(settings.current().learned).none { it.known })
    }

    @Test fun `a follow-up needs no wake word, and ends quietly`() = test {
        settings.update { it.copy(followUpSeconds = 8) }
        val said = ArrayDeque(listOf(SpeechEvent.Final("Who was Newton"), SpeechEvent.Final("And Einstein"), SpeechEvent.Failed(app.ultron.assistant.core.speech.SpeechError.NOTHING_HEARD)))
        ears.next = kotlinx.coroutines.flow.flow { emit(said.removeFirst()) }
        engine.listen()
        advanceUntilIdle()
        assertEquals(3, ears.asked)
        assertEquals(listOf("Who was Newton", "And Einstein"), dao.saved.value.filter { it.fromUser }.map { it.text })
        assertNull(engine.state.value.speechError)
        assertFalse(engine.state.value.working || engine.state.value.listening)
    }

    @Test fun `a game goes on without the wake word, stays on the phone, and leaves commands alone`() = test {
        game.start(app.ultron.assistant.core.game.GameKind.TRIVIA, app.ultron.assistant.core.game.Level.FAMILY, emptyList(), each = 2)
        val said = ArrayDeque(listOf(SpeechEvent.Final("bananas"), SpeechEvent.Final("add milk to the shopping list"), SpeechEvent.Final("no idea")))
        ears.next = kotlinx.coroutines.flow.flow { emit(said.removeFirst()) }
        engine.listen() // Follow-up talk is off in the settings, and a game still listens.
        advanceUntilIdle()
        assertTrue(brain.requests.isEmpty())
        assertEquals(1, dao.saved.value.count { "Added to the shopping list: milk" in it.text })
        assertTrue(dao.saved.value.all { it.localOnly })
        assertTrue(said.isEmpty())
        assertFalse(game.active)
        assertEquals(3, ears.asked)
    }

    @Test fun `players may think for long, and in the end he says that he stopped listening`() = test {
        game.start(app.ultron.assistant.core.game.GameKind.TRIVIA, app.ultron.assistant.core.game.Level.FAMILY, listOf("Dani", "Noa"), each = 1)
        val quiet = SpeechEvent.Failed(app.ultron.assistant.core.speech.SpeechError.NOTHING_HEARD)
        val said = ArrayDeque(listOf(SpeechEvent.Final("bananas"), quiet, quiet, SpeechEvent.Final("no idea")))
        ears.next = kotlinx.coroutines.flow.flow { emit(said.removeFirst()) }
        engine.listen()
        advanceUntilIdle()
        assertFalse("Both answers were heard", game.active)
        game.start(app.ultron.assistant.core.game.GameKind.TRIVIA, app.ultron.assistant.core.game.Level.FAMILY, emptyList(), each = 2)
        var first = true
        ears.next = kotlinx.coroutines.flow.flow { emit(if (first) SpeechEvent.Final("bananas") else quiet); first = false }
        val before = ears.asked
        engine.listen()
        advanceUntilIdle()
        assertEquals("It does not listen forever", 7, ears.asked - before)
        assertTrue(game.active)
        assertTrue(engine.state.value.reply!!, "stopped listening" in engine.state.value.reply!!)
    }

    @Test fun `words in the wrong language are asked for once more, and never reach the AI`() = test {
        val said = ArrayDeque(listOf(SpeechEvent.Failed(app.ultron.assistant.core.speech.SpeechError.SAY_AGAIN, next = app.ultron.assistant.core.speech.Language.HEBREW), SpeechEvent.Final("מי היה ניוטון")))
        ears.next = kotlinx.coroutines.flow.flow { emit(said.removeFirst()) }
        engine.listen()
        advanceUntilIdle()
        assertEquals(2, ears.asked)
        assertEquals("לא הבנתי. אפשר לומר שוב, בעברית?", speaker.said.first())
        assertEquals(1, brain.requests.size)
        assertEquals(listOf("מי היה ניוטון"), dao.saved.value.filter { it.fromUser }.map { it.text })
    }

    @Test fun `thanks ends the conversation`() = test {
        settings.update { it.copy(followUpSeconds = 8) }
        val said = ArrayDeque(listOf("Who was Newton", "תודה"))
        ears.next = kotlinx.coroutines.flow.flow { emit(SpeechEvent.Final(said.removeFirst())) }
        engine.listen()
        advanceUntilIdle()
        assertEquals(1, brain.requests.size)
        assertEquals(2, ears.asked)
    }

    @Test fun `no follow-up after a typed message, a silent kind of command, or when it is off`() = test {
        settings.update { it.copy(followUpSeconds = 0) }
        ears.next = flowOf(SpeechEvent.Final("Who was Newton"))
        engine.listen()
        advanceUntilIdle()
        assertEquals(1, ears.asked)
        settings.update { it.copy(followUpSeconds = 8, speakTypedReplies = true) }
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertEquals(1, ears.asked)
        ears.next = flowOf(SpeechEvent.Final("Remember that my locker is blue"))
        engine.listen()
        advanceUntilIdle()
        assertEquals(2, ears.asked)
    }

    @Test fun `speech that is not for Ultron ends the talk quietly`() = test {
        val said = ArrayDeque(listOf("Who was Newton", "the minister said yesterday that the talks will continue"))
        settings.update { it.copy(followUpSeconds = 8) }
        ears.next = kotlinx.coroutines.flow.flow { emit(SpeechEvent.Final(said.removeFirst())) }
        engine.listen()
        advanceUntilIdle()
        assertEquals(1, brain.requests.size)
        assertEquals(listOf("Who was Newton"), dao.saved.value.filter { it.fromUser }.map { it.text })
        assertEquals(2, ears.asked)
    }

    @Test fun `cancel that takes the last thing off the list, and asks nothing of the cloud`() = test {
        engine.send("add milk to the shopping list")
        advanceUntilIdle()
        engine.send("cancel that")
        runCurrent()
        assertNotNull(engine.state.value.question) // Deleting asks first, also here.
        engine.send("yes")
        advanceUntilIdle()
        assertEquals(dao.saved.value.last().text, 0, lists.names().sumOf { lists.itemsOf(it).size })
        assertTrue(brain.requests.isEmpty())
    }

    @Test fun `what has no text on the screen becomes a task that looks at the screen`() = test {
        val tasks = mutableListOf<String>()
        val withScreen = ActionRegistry(
            setOf(
                action("screen_tap", "נגיעה", "Taps", text("name", "שם", "Name"), prepare = { Preparation.NotUnderstood(LocalizedText("אין", "Not here")) }) { done("נגעתי.", "Tapped.") },
                action("app_task", "משימה", "Does a task", text("task", "משימה", "Task")) { tasks += it.text("task"); done("על זה.", "On it.") },
            ),
            device,
        )
        val engine = ChatEngine(
            ChatRepository(dao), brain, commands, ActionPicker(commands, withScreen), withScreen, memories, settings, ears, speaker,
            object : VoiceInterrupt { override suspend fun awaitVoice(): Boolean = awaitCancellation() }, texts, ringing, scope,
        )
        engine.send("תלחץ על הסרטון באמצע המסך")
        advanceUntilIdle()
        assertEquals(listOf("תלחץ על הסרטון באמצע המסך"), tasks)
        assertTrue(brain.requests.isEmpty())
    }

    @Test fun `an insult gets an answer on the phone, and breaks nothing`() = test {
        engine.send("fuck you")
        advanceUntilIdle()
        assertTrue(brain.requests.isEmpty())
        assertEquals(2, dao.saved.value.size)
    }

    @Test fun `curses from the cloud are removed unless they are allowed`() = test {
        brain.script = { emit(BrainEvent.Text("That is fucking great.")) }
        settings.update { it.copy(personality = app.ultron.assistant.core.persona.Personality.VILLAIN) }
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertEquals("That is great.", dao.saved.value.last().text)
        settings.update { it.copy(strongLanguage = true) }
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertEquals("That is fucking great.", dao.saved.value.last().text)
        device.locked = true
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertEquals("That is great.", dao.saved.value.last().text)
    }

    @Test fun `trouble ends the act`() = test {
        settings.update { it.copy(personality = app.ultron.assistant.core.persona.Personality.VILLAIN, strongLanguage = true) }
        engine.send("my dad died")
        advanceUntilIdle()
        assertFalse("villain" in brain.requests.single().instructions)
        assertTrue("warm" in brain.requests.single().instructions)
    }

    @Test fun `memory works without the cloud, and its content never reaches it`() = test {
        engine.send("Remember that my locker is blue")
        advanceUntilIdle()
        engine.send("What do you remember?")
        advanceUntilIdle()
        assertTrue(brain.requests.isEmpty())
        assertTrue("my locker is blue" in dao.saved.value.last().text)
        engine.send("Who was Newton")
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
        engine.send("Who was Newton")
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
        engine.answerQuestion(null)
        advanceUntilIdle()
        assertEquals(1, memories.allNow().size)
        assertEquals("The user said no. Nothing was done.", dao.saved.value.last().text)
    }

    @Test fun `stop keeps the part that arrived`() = test {
        brain.script = { emit(BrainEvent.Text("Once upon")); awaitCancellation() }
        engine.send("Write a poem")
        testScheduler.advanceTimeBy(1_000)
        assertEquals("Once upon", engine.state.value.answer)
        engine.stop()
        advanceUntilIdle()
        said("Write a poem", "Once upon")
        assertNull(engine.state.value.answer)
    }

    @Test fun `retry replaces a failed answer`() = test {
        brain.script = { throw BrainException(BrainError.OFFLINE) }
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertEquals("OFFLINE", dao.saved.value.last().error)
        assertTrue(engine.state.value.failed)
        brain.script = { emit(BrainEvent.Text("Back again")) }
        engine.retry()
        advanceUntilIdle()
        said("Who was Newton", "Back again")
    }

    @Test fun `a question without an answer can be searched or asked again by voice`() = test {
        brain.script = { throw BrainException(BrainError.LIMIT) }
        engine.send("Who was Newton")
        advanceUntilIdle()
        engine.send("ok, search it")
        advanceUntilIdle()
        assertEquals(listOf("Who was Newton"), searched)
        // Now nothing waits for an answer, so the same words are an ordinary sentence.
        brain.script = { emit(BrainEvent.Text("What?")) }
        engine.send("search it")
        advanceUntilIdle()
        assertEquals(1, searched.size)
        brain.script = { throw BrainException(BrainError.SERVER) }
        engine.send("מי היה ניוטון")
        advanceUntilIdle()
        brain.script = { emit(BrainEvent.Text("פיזיקאי.")) }
        engine.send("תנסה שוב")
        advanceUntilIdle()
        assertEquals(listOf("מי היה ניוטון", "פיזיקאי."), dao.saved.value.takeLast(2).map { it.text })
        listOf("תחפש את זה", "תחפשי באינטרנט", "חפש בגוגל", "google it", "search online", "look it up").forEach { assertEquals(it, FollowUps.Instead.SEARCH, FollowUps.instead(it)) }
        listOf("search for a red car", "תחפש מתכון לפיצה", "again and again").forEach { assertNull(it, FollowUps.instead(it)) }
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

    @Test fun `several commands in one message all run`() = test {
        engine.send("add milk to the shopping list and add bread to the shopping list")
        advanceUntilIdle()
        assertEquals(listOf("milk", "bread"), lists.itemsOf(Lists.SHOPPING).map { it.text })
        assertTrue(brain.requests.isEmpty())
    }

    @Test fun `a call waits for a yes`() = test {
        engine.send("call home")
        advanceUntilIdle()
        assertTrue(called.isEmpty())
        engine.send("yes")
        advanceUntilIdle()
        assertEquals(listOf("home"), called)
    }

    @Test fun `one of two contacts is chosen by number, by name or by touch`() = test {
        listOf<() -> Unit>({ engine.send("the second") }, { engine.send("Levi") }, { engine.answerQuestion(1) }).forEach { answer ->
            engine.send("call Dani")
            advanceUntilIdle()
            assertEquals(2, engine.state.value.question?.options?.size)
            answer()
            advanceUntilIdle()
        }
        assertEquals(List(3) { "Dani Levi" }, called)
        engine.send("call Dani")
        advanceUntilIdle()
        engine.send("no")
        advanceUntilIdle()
        assertEquals(3, called.size)
    }

    @Test fun `an unclear choice calls nobody`() = test {
        engine.send("call Dani")
        advanceUntilIdle()
        engine.send("Dani")
        advanceUntilIdle()
        assertTrue(called.isEmpty())
    }

    @Test fun `a sentence that only looks like a command goes to the cloud when there is one`() = test {
        engine.send("call the whole thing art")
        advanceUntilIdle()
        assertEquals("call the whole thing art", brain.requests.single().turns.last().text)
        brain.ready = false
        engine.send("call Zorba")
        advanceUntilIdle()
        assertEquals("No zorba", dao.saved.value.last().text)
        assertEquals(1, brain.requests.size)
    }

    @Test fun `a missing permission is explained and can be opened`() = test {
        device.granted = false
        engine.send("call home")
        advanceUntilIdle()
        assertEquals(setOf(AppPermission.PHONE), engine.state.value.missing)
        assertEquals("needs permission", dao.saved.value.last().text)
        device.granted = true
        engine.send("Who was Newton")
        advanceUntilIdle()
        assertTrue(engine.state.value.missing.isEmpty())
    }

    @Test fun `stop alone is not sent as a message`() = test {
        engine.send("stop")
        advanceUntilIdle()
        assertTrue(dao.saved.value.isEmpty())
    }

    @Test fun `stop alone stops the music, but not when it was meant for Ultron`() = test {
        engine.send("stop")
        advanceUntilIdle()
        assertEquals(1, stopped)
        brain.script = { emit(BrainEvent.Text("A long story.")); kotlinx.coroutines.awaitCancellation() }
        engine.send("Tell me about the sea")
        testScheduler.advanceTimeBy(1_000)
        engine.send("תעצור")
        advanceUntilIdle()
        assertEquals(1, stopped)
    }

    @Test fun `on a locked phone the AI does not get the earlier chat`() = test {
        brain.script = { emit(BrainEvent.Text("Fine.")) }
        engine.send("My plan for the summer is a secret trip", spoken = false)
        advanceUntilIdle()
        device.locked = true
        engine.send("Where will I be in July?", spoken = false)
        advanceUntilIdle()
        assertEquals(listOf("Where will I be in July?"), brain.requests.last().turns.map { it.text })
    }

    @Test fun `the wake word is not part of the command, and the sound is closed`() = test {
        val feed = AudioFeed(emptyList())
        ears.next = flowOf(SpeechEvent.Final("Hey Ultron, add milk to the shopping list"))
        engine.listen(feed)
        advanceUntilIdle()
        assertEquals("milk", lists.itemsOf(Lists.SHOPPING).single().text)
        assertFalse(feed.open)
        assertNotNull(engine.state.value.reply)
    }

    @Test fun `a song changes without a word, and a cut off answer makes the next ones brief`() = test {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val modes = app.ultron.assistant.core.situation.Situations(context, settings, app.ultron.assistant.FakeCalendar(), device, app.ultron.assistant.FakeEarbuds()).apply { time = { java.time.LocalDateTime.of(2026, 12, 28, 12, 0) }; playing = { false } }
        val songs = ActionRegistry(setOf(action("music_next", "הבא", "Next song") { done("השיר הבא.", "Next song.") }), device)
        val engine = ChatEngine(
            ChatRepository(dao), brain, commands, ActionPicker(commands, songs), songs, memories, settings, ears, speaker,
            object : VoiceInterrupt { override suspend fun awaitVoice(): Boolean = awaitCancellation() }, texts, ringing, scope, situations = modes,
        )
        settings.update { it.copy(speakTypedReplies = true, autoModes = true) }
        engine.send("next song")
        advanceUntilIdle()
        assertTrue(engine.state.value.reply!!.endsWith("Next song."))
        assertTrue(speaker.said.isEmpty())
        engine.stop() // He was not speaking, so this is no hurry.
        speaker.speaking.value = true
        engine.stop(); assertFalse(modes.brief())
        engine.stop(); assertTrue(modes.brief())
        speaker.speaking.value = false
        engine.send("What is the meaning of life?")
        advanceUntilIdle()
        assertTrue("in a hurry" in brain.requests.last().instructions)
    }

    @Test fun `hard questions get time to think`() {
        fun hard(text: String) = ThinkHard.asked(app.ultron.assistant.core.brain.BrainTurn(true, text))
        listOf("תחשוב טוב ותגיד לי מה עדיף", "Solve this equation", "think hard about it", "a".repeat(301)).forEach { assertTrue(it, hard(it)) }
        listOf("מי היה ראש הממשלה הראשון?", "What is a black hole?", "מה אתה חושב על פיצה?").forEach { assertFalse(it, hard(it)) }
    }
}
