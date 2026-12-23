package app.ultron.assistant.core.offline

import app.ultron.assistant.FakeHearing
import app.ultron.assistant.FakePhoneModel
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.brain.BrainEvent
import app.ultron.assistant.core.brain.BrainException
import app.ultron.assistant.core.brain.BrainRequest
import app.ultron.assistant.core.brain.BrainTurn
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.testContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class OfflineTest {
    private val server = MockWebServer()
    private val content = ByteArray(700_000) { (it * 31).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    private val store by lazy { ModelStore(testContext()) }

    @Before fun start() { runCatching { androidx.work.WorkManager.initialize(testContext(), androidx.work.Configuration.Builder().build()) }; File(testContext().noBackupFilesDir, "models").deleteRecursively(); server.start() }
    @After fun stop() = server.close()

    private fun model(hash: String? = sha, use: ModelUse = ModelUse.CHAT) =
        OfflineModel("m", use, "M", LocalizedText("", ""), "", "", listOf(ModelFile("model.litertlm", listOf(server.url("/m").toString()), content.size.toLong(), hash))).also { store.models = listOf(it) }

    @Test fun `a download goes on where it stopped, and is checked`() = runBlocking {
        val ranges = mutableListOf<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.headers["Range"].also { ranges += it }
                val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                val body = Buffer().write(content, from, content.size - from)
                val reply = MockResponse.Builder().code(if (range == null) 200 else 206).body(body)
                return if (range == null) reply.onResponseBody(SocketEffect.CloseSocket()).build() else reply.build()
            }
        }
        val model = model()
        try { store.fetch("m"); fail("The connection was cut") } catch (_: IOException) { }
        val arrived = (store.state.value["m"] as ModelState.Waiting).done
        assertTrue("$arrived", arrived in 1 until content.size)
        store.fetch("m")
        assertEquals(ModelState.Ready, store.state.value["m"])
        assertEquals(listOf(null, "bytes=$arrived-"), ranges)
        assertTrue(File(store.folder(model), "model.litertlm").readBytes().contentEquals(content))
        store.delete(model)
        assertEquals(ModelState.None, store.state.value["m"])
    }

    @Test fun `a damaged or missing file is never used`() = runBlocking {
        model("0".repeat(64))
        server.enqueue(MockResponse.Builder().body(Buffer().write(content)).build())
        store.fetch("m")
        assertEquals(ModelState.Failed(ModelProblem.DAMAGED), store.state.value["m"])
        assertEquals(null, store.ready(ModelUse.CHAT))
        server.enqueue(MockResponse.Builder().code(404).build())
        store.fetch("m")
        assertEquals(ModelState.Failed(ModelProblem.MISSING), store.state.value["m"])
        // Without a known hash, the publisher's own hash is used. Without that, the file is not trusted.
        model(null)
        server.enqueue(MockResponse.Builder().code(302).setHeader("Location", server.url("/cdn")).setHeader("X-Linked-Etag", "\"$sha\"").build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(content)).build())
        store.fetch("m")
        assertEquals(ModelState.Ready, store.state.value["m"])
    }

    @Test fun `a compressed file is unpacked, and a damaged one is not used`() = runBlocking {
        val packed = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(content) } }.toByteArray()
        val model = model().let { it.copy(files = listOf(it.files.single().copy(size = packed.size.toLong(), whole = content.size.toLong()))) }.also { store.models = listOf(it) }
        for (bad in listOf("no gzip at all".toByteArray(), packed.copyOf(packed.size / 2))) {
            server.enqueue(MockResponse.Builder().body(Buffer().write(bad)).build())
            store.fetch("m")
            assertEquals(ModelState.Failed(ModelProblem.DAMAGED), store.state.value["m"])
        }
        server.enqueue(MockResponse.Builder().body(Buffer().write(packed)).build())
        store.fetch("m")
        assertEquals(ModelState.Ready, store.state.value["m"])
        assertEquals(listOf("model.litertlm"), store.folder(model).list()!!.toList())
        assertTrue(File(store.folder(model), "model.litertlm").readBytes().contentEquals(content))
    }

    @Test fun `only small files are offered`() {
        assertEquals("hear_he_4", hearingModel(Language.HEBREW).id)
        assertEquals("hear_en_small", hearingModel(Language.ENGLISH).id)
        assertTrue(Language.entries.all { hearingModel(it).size < 50_000_000 })
    }

    @Test fun `long speech is heard in parts, and nothing is lost`() {
        // Each second is one loud number and a quiet tenth. The pretend model writes down the loud numbers.
        val rate = 16_000
        var most = 0
        val hearing = WholeHearing { sound ->
            most = maxOf(most, sound.size)
            sound.toList().chunked(100).map { (it.max() * 1000 + 0.5f).toInt() }.fold(listOf<Int>()) { all, now -> if (all.lastOrNull() == now) all else all + now }.filter { it > 0 }.joinToString(" ")
        }
        repeat(60) { second -> repeat(10) { tenth -> hearing.add(FloatArray(rate / 10) { if (tenth == 9) 0f else (second + 1) / 1000f }) } }
        assertEquals((1..60).joinToString(" "), hearing.finish())
        assertTrue(most <= 21 * rate)
        assertEquals("", hearing.finish())
    }

    // ---- listening

    private val hearing = FakeHearing().apply { languages += Language.HEBREW }
    private fun quiet(seconds: Int) = object : Microphone { override fun sound() = flow { repeat(seconds * 10) { emit(ShortArray(1_600)) } } }
    private fun options(continuous: Boolean = false) = ListenOptions(SpeechLanguage.AUTO, Language.HEBREW, 2, continuous = continuous)

    @Test fun `a sentence ends after the silence that the user chose`() = runBlocking {
        hearing.script = listOf(16_000 to "תדליק", 24_000 to "את הפנס")
        val events = LocalSpeech(hearing, quiet(30)).listen(options()).toList()
        assertEquals(listOf(SpeechEvent.Ready, SpeechEvent.Partial("תדליק"), SpeechEvent.Partial("תדליק את הפנס"), SpeechEvent.Final("תדליק את הפנס")), events)
        hearing.script = listOf(16_000 to "עצור")
        assertEquals(SpeechEvent.Cancelled, LocalSpeech(hearing, quiet(30)).listen(options()).toList().last())
        hearing.script = emptyList()
        assertEquals(SpeechEvent.Failed(SpeechError.NOTHING_HEARD), LocalSpeech(hearing, quiet(30)).listen(options()).toList().last())
        assertEquals(listOf(SpeechEvent.Failed(SpeechError.NOT_AVAILABLE)), LocalSpeech(FakeHearing(), quiet(1)).listen(options()).toList())
    }

    @Test fun `dictation gives one text after each pause`() = runBlocking {
        hearing.script = listOf(8_000 to "שלום", 80_000 to "מה שלומך")
        val finals = LocalSpeech(hearing, quiet(20)).listen(options(continuous = true)).toList().filterIsInstance<SpeechEvent.Final>()
        assertEquals(listOf("שלום", "מה שלומך"), finals.map { it.text })
    }

    @Test fun `words are compared fairly`() {
        assertEquals(0, wrongWords("Turn on the flashlight", "turn on the flashlight."))
        assertEquals(2, wrongWords("תשים טיימר לעשר דקות", "תשים לעשר דקות בבקשה"))
        assertEquals(Comparison(2, null, 50), Comparison.of(listOf(Heard("אחת שתיים", null, "אחת שתיים"), Heard("אחת שתיים", "", ""))))
        TEST_SENTENCES.values.forEach { assertEquals(20, it.toSet().size) }
    }

    // ---- chat

    private val phone = FakePhoneModel()
    private var translated: (String) -> app.ultron.assistant.core.translate.Translated = { app.ultron.assistant.core.translate.Translated.Text(it) }
    private val translator = object : app.ultron.assistant.core.translate.Translator {
        override suspend fun translate(text: String, from: Language, to: Language) = translated("$to: $text")
    }
    private fun ask(text: String) = BrainRequest("", listOf(BrainTurn(true, text)), emptyList())
    private fun brain(): LocalBrain {
        val model = model()
        File(store.folder(model), "model.litertlm").apply { parentFile!!.mkdirs(); writeBytes(content) }
        val again = ModelStore(testContext()).also { it.models = listOf(model) }
        server.enqueue(MockResponse.Builder().code(416).build())
        runBlocking { again.fetch("m") }
        return LocalBrain(again, phone, translator)
    }
    private suspend fun LocalBrain.text(question: String) = reply(ask(question)) { _, _ -> error("The phone model must not run actions") }.toList()

    @Test fun `the phone answers simple chat, without its thoughts`() = runBlocking {
        phone.answer = listOf("<thi", "nk>secret</th", "ink>", "Hel", "lo")
        val events = brain().text("How are you?")
        assertEquals(BrainEvent.Answering(true), events.first())
        assertEquals("Hello", events.filterIsInstance<BrainEvent.Text>().joinToString("") { it.text })
    }

    @Test fun `a Hebrew question is answered through English`() = runBlocking {
        val events = brain().text("כמה רגליים יש לעכביש?")
        assertEquals("ENGLISH: כמה רגליים יש לעכביש?", phone.asked.single().single().text)
        assertEquals("HEBREW: Hello", events.filterIsInstance<BrainEvent.Text>().single().text)
    }

    @Test fun `without the language files it says so, and does not invent an answer`() = runBlocking {
        translated = { app.ultron.assistant.core.translate.Translated.NoModel }
        val brain = brain()
        try { brain.text("כמה רגליים יש לעכביש?"); fail() } catch (e: BrainException) { assertEquals(BrainError.NO_TRANSLATION, e.error) }
        assertTrue(phone.asked.isEmpty())
        assertEquals("Hello", brain.text("How are you?").filterIsInstance<BrainEvent.Text>().joinToString("") { it.text })
    }

    @Test fun `it never guesses live information`() = runBlocking {
        val brain = brain()
        for (question in listOf("What's the weather in Haifa?", "מה מזג האוויר?", "מה שער הדולר", "who won the game", "מה החדשות", "כמה עולה אייפון")) {
            try { brain.text(question); fail(question) } catch (e: BrainException) { assertEquals(question, BrainError.LIVE_INFO, e.error) }
        }
        assertEquals(0, phone.opened)
        listOf("ספר לי בדיחה", "Tell me about the sea", "מה זה פוטוסינתזה?", "I feel sad").forEach { assertFalse(it, LocalBrain.needsLiveInfo(it)) }
    }

    @Test fun `too little memory is told, and does not crash`() = runBlocking {
        phone.fails = true
        try { brain().text("hi"); fail() } catch (e: BrainException) { assertEquals(BrainError.PHONE_MODEL, e.error) }
    }

    @Test fun `the test sentences that are commands are understood as commands`() {
        val engine = CommandEngine()
        assertEquals(listOf("flashlight_on", "timer_start", "open_camera", "home_power"), listOf(0, 1, 5, 9).map { engine.parse(TEST_SENTENCES.getValue(Language.HEBREW)[it]).single().id })
    }
}
