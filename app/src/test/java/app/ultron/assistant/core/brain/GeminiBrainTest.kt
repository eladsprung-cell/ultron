package app.ultron.assistant.core.brain

import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.core.action.ActionDefinition
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GeminiBrainTest {
    private val server = MockWebServer()
    private val settings = SettingsStore(FakePreferences())
    private lateinit var keys: ApiKeyStore
    private lateinit var brain: GeminiBrain

    @Before fun start() = runBlocking {
        server.start()
        keys = ApiKeyStore(testContext(), FakeSecretBox())
        keys.save("secret-key")
        settings.update { it.copy(model = "gemini-3.8-flash") }
        brain = GeminiBrain(keys, settings, server.url("/").toString().trimEnd('/'), app.ultron.assistant.core.control.RequestCounter(app.ultron.assistant.testContext())).also { it.retryMillis = 1 }
    }

    @After fun stop() = server.close()

    private val request = BrainRequest("Be nice", listOf(BrainTurn(true, "Hi")), listOf(ActionDefinition("wave", LocalizedText("נפנוף", "Waves"))))

    private fun json(code: Int, body: String) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun chunks(vararg parts: String) = json(200, parts.joinToString("") { """data: {"candidates":[{"content":{"parts":[$it]}}]}""" + "\r\n\r\n" })
    private fun models(vararg ids: String) = json(200, ids.joinToString(prefix = """{"models":[""", postfix = "]}") { """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}""" })

    private fun replies(act: suspend (String, Map<String, Any>) -> String = { _, _ -> "" }) = runBlocking { brain.reply(request, act).toList() }

    private fun errorOf(block: suspend () -> Unit): BrainError = runBlocking {
        try {
            block()
            fail("Expected an error")
            error("unreachable")
        } catch (e: BrainException) {
            e.error
        }
    }

    @Test fun `streams text and keeps the key out of the address`() {
        chunks("""{"text":"Hel"}""", """{"text":"hidden","thought":true}""", """{"text":"lo"}""")
        assertEquals(listOf(BrainEvent.Text("Hel"), BrainEvent.Text("lo")), replies())
        val sent = server.takeRequest()
        assertEquals("secret-key", sent.headers["x-goog-api-key"])
        assertFalse("secret-key" in sent.url.toString())
        assertEquals("/v1beta/models/gemini-3.8-flash:streamGenerateContent", sent.url.encodedPath)
    }

    private fun level() = server.takeRequest().body!!.utf8().let { sent ->
        assertFalse(sent, "ultron_fast" in sent)
        JSONObject(sent).optJSONObject("generationConfig")?.getJSONObject("thinkingConfig")?.getString("thinkingLevel")
    }

    @Test fun `everyday talk asks for little thinking, and only from models that know it`() = runBlocking {
        chunks("""{"text":"Hi"}"""); brain.reply(request.copy(fast = true)) { _, _ -> "" }.toList()
        assertEquals("LOW", level())
        chunks("""{"text":"Hi"}"""); replies()
        assertEquals(null, level())
        settings.update { it.copy(model = "gemini-2.0-flash") }
        chunks("""{"text":"Hi"}"""); brain.reply(request.copy(fast = true)) { _, _ -> "" }.toList()
        assertEquals(null, level())
    }

    @Test fun `a model that refuses the setting is asked again without it`() = runBlocking {
        json(400, """{"error":{"code":400,"message":"Thinking level is not supported for this model.","status":"INVALID_ARGUMENT"}}""")
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.Text("Hi")), brain.reply(request.copy(fast = true)) { _, _ -> "" }.toList())
        assertEquals(listOf("LOW", null), listOf(level(), level()))
    }

    @Test fun `getting ready sends no key and no words, and the question uses the same connection`() = runBlocking {
        json(404, ""); brain.prepare()
        val first = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("HEAD", first.method)
        assertEquals(null, first.headers["x-goog-api-key"])
        Thread.sleep(200)
        chunks("""{"text":"Hi"}"""); replies()
        assertEquals(first.connectionIndex, server.takeRequest().connectionIndex)
    }

    @Test fun `runs an action and returns its report with the signature`() {
        chunks("""{"functionCall":{"id":"c1","name":"wave","args":{"times":2}},"thoughtSignature":"sig"}""")
        chunks("""{"text":"Done"}""")
        val asked = mutableListOf<Pair<String, Map<String, Any>>>()
        assertEquals(listOf(BrainEvent.Text("Done")), replies { id, arguments -> asked += id to arguments; "waved" })
        assertEquals(listOf("wave" to mapOf<String, Any>("times" to 2)), asked)
        server.takeRequest()
        val contents = JSONObject(server.takeRequest().body!!.utf8()).getJSONArray("contents")
        assertEquals("sig", contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("thoughtSignature"))
        val response = contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
        assertEquals("c1", response.getString("id"))
        assertEquals("waved", response.getJSONObject("response").getString("result"))
    }

    @Test fun `an AI that never stops asking is stopped`() {
        repeat(8) { chunks("""{"functionCall":{"name":"wave"}}""") }
        replies()
        assertEquals(5, server.requestCount)
    }

    @Test fun `replaces a retired model and says so`() {
        json(404, """{"error":{"code":404,"message":"models/gemini-3.8-flash is not found"}}""")
        models("gemini-3.8-flash", "gemini-4-flash", "gemini-4-pro", "embedding-1")
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.ModelChanged("gemini-3.8-flash", "gemini-4-flash"), BrainEvent.Text("Hi")), replies())
        assertEquals("gemini-4-flash", runBlocking { settings.current().model })
    }

    @Test fun `names each problem`() {
        json(400, """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""")
        assertEquals(BrainError.WRONG_KEY, errorOf { brain.test("bad") })
        json(429, """{"error":{"code":429,"message":"Quota exceeded, limit: 20"}}""")
        models()
        assertEquals(BrainError.LIMIT, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        runBlocking { keys.save("another-key") } // Another key has limits of its own.
        json(400, """{"error":{"code":400,"message":"User location is not supported for the API use."}}""")
        assertEquals(BrainError.REGION, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        json(200, "data: {\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}\n\n")
        assertEquals(BrainError.BLOCKED, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        json(503, "busy")
        models()
        json(503, "busy")
        assertEquals(BrainError.SERVER, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        server.close()
        assertEquals(BrainError.OFFLINE, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        runBlocking { keys.delete() }
        assertEquals(BrainError.NO_KEY, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
    }

    private fun asked(count: Int) = List(count) { server.takeRequest().url.toString().substringAfterLast('/').substringBefore(':').substringBefore('?') }

    @Test fun `an overloaded model is asked again when there is no other`() {
        json(503, """{"error":{"code":503,"message":"The model is overloaded.","status":"UNAVAILABLE"}}""")
        models("gemini-3.8-flash", "gemini-4-carbon")
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.Text("Hi")), replies())
        assertEquals(listOf("gemini-3.8-flash", "models", "gemini-3.8-flash"), asked(3))
    }

    @Test fun `another model answers at once, and the next question does not wait for the overloaded one`() {
        json(503, "busy")
        models("gemini-3.8-flash", "gemini-3.5-flash-lite")
        repeat(2) { chunks("""{"text":"Hi"}""") }
        repeat(2) { assertEquals(listOf(BrainEvent.Text("Hi")), replies()) }
        assertEquals(listOf("gemini-3.8-flash", "models", "gemini-3.5-flash-lite", "gemini-3.5-flash-lite"), asked(4))
    }

    @Test fun `a short summary uses the small model and saves the free questions of the best one`() {
        models("gemini-3.8-flash", "gemini-3.5-flash-lite")
        chunks("""{"text":"Short"}""")
        assertEquals("Short", runBlocking { Summarizer(brain).summarize("a text", "Long", app.ultron.assistant.core.speech.Language.ENGLISH) })
        assertEquals(listOf("models", "gemini-3.5-flash-lite"), asked(2))
    }

    @Test fun `the phone picks the main sentences itself`() {
        val text = "The city opened a new train station near the old harbor on Monday. Weather was nice and people had some ice cream there too. The train station will serve forty trains every day, the city said. A dog was seen running around for a while in the sun. Residents of the harbor hope the train station brings more visitors to the city."
        val short = KeySentences.of(text, 2)!!
        assertTrue(short, short.startsWith("The city opened a new train station") && "ice cream" !in short && "dog" !in short)
        assertEquals(null, KeySentences.of("Too short."))
    }

    @Test fun `a model that stays overloaded is replaced for one answer only, and never by a paid one`() {
        json(503, "busy")
        models("gemini-3.8-flash", "gemini-4-carbon", "gemini-3.1-pro-preview", "gemini-3.5-flash-lite", "gemini-4-hydrogen")
        json(503, "busy")
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.Text("Hi")), replies())
        repeat(2) { server.takeRequest() }
        assertTrue("gemini-3.5-flash-lite:" in server.takeRequest().url.toString())
        assertTrue("gemini-4-hydrogen:" in server.takeRequest().url.toString())
        assertEquals("gemini-3.8-flash", runBlocking { settings.current().model })
    }

    @Test fun `when one free limit is used up, another free model answers`() {
        json(429, """{"error":{"code":429,"message":"Quota exceeded, limit: 20"}}""")
        models("gemini-3.8-flash", "gemini-3.5-flash-lite")
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.Text("Hi")), replies())
    }

    private fun dailyLimit() = json(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"You exceeded your current quota, please check your plan and billing details. For more information on this error, head to: https://aistudio.google.com/docs/rate-limits.","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"20"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"31s"}]}}""")

    @Test fun `a model whose daily limit is used up is not asked again today`() {
        dailyLimit()
        models("gemini-3.8-flash", "gemini-3.5-flash-lite")
        chunks("""{"text":"Hi"}""")
        replies()
        val before = server.requestCount
        chunks("""{"text":"Hi"}""")
        assertEquals(listOf(BrainEvent.Text("Hi")), replies())
        repeat(before) { server.takeRequest() }
        repeat(server.requestCount - before) { assertFalse("gemini-3.8-flash:" in server.takeRequest().url.toString()) }
    }

    @Test fun `the report says which limit was used up`() {
        app.ultron.assistant.core.ErrorLog.start(java.io.File(testContext().filesDir, "log2").apply { mkdirs() })
        dailyLimit()
        models("gemini-3.8-flash")
        assertEquals(BrainError.LIMIT, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        val line = app.ultron.assistant.core.ErrorLog.read().last()
        assertTrue(line, "gemini-3.8-flash" in line && "PerDay" in line && "20" in line)
    }

    @Test fun `a refused request is not repeated, and the reason is kept without private things`() {
        val folder = java.io.File(testContext().filesDir, "log").apply { mkdirs() }
        app.ultron.assistant.core.ErrorLog.start(folder)
        json(400, """{"error":{"code":400,"status":"INVALID_ARGUMENT","message":"Invalid value at 'tools[0]' for secret-key in projects/123456789: \"my private words\""}}""")
        assertEquals(BrainError.REJECTED, errorOf { brain.reply(request) { _, _ -> "" }.toList() })
        assertEquals(1, server.requestCount)
        val line = app.ultron.assistant.core.ErrorLog.read().last()
        assertTrue(line, "gemini 400 INVALID_ARGUMENT Invalid value at 'tools[0]'" in line)
        listOf("secret-key", "123456789", "private words").forEach { assertFalse(line, it in line) }
    }

    @Test fun `stopping closes a slow answer at once`() {
        server.enqueue(
            MockResponse.Builder().body("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Hi\"}]}}]}\n\n" + " ".repeat(10_000))
                .throttleBody(200, 5, TimeUnit.SECONDS).build(),
        )
        runBlocking { withTimeout(4_000) { assertEquals(BrainEvent.Text("Hi"), brain.reply(request) { _, _ -> "" }.first()) } }
    }

    @Test fun `prefers the newest stable Flash`() {
        val ids = listOf("gemini-4-pro", "gemini-4-flash-preview", "gemini-3.8-flash-lite", "gemini-3-flash", "gemini-3.8-flash", "gemini-3.8-flash-tts", "gemma-4", "gemini-4-hydrogen", "gemini-helium", "gemini-4-carbon", "gemini-4-live")
        assertEquals(
            listOf("gemini-3.8-flash", "gemini-3-flash", "gemini-3.8-flash-lite", "gemini-4-hydrogen", "gemini-helium", "gemini-4-flash-preview", "gemini-4-pro", "gemini-4-carbon"),
            rankModels(ids.map { BrainModel(it, it) }).map { it.id },
        )
    }

    @Test fun `the key is stored encrypted`() {
        val stored = testContext().getSharedPreferences("secrets", 0).all.values.joinToString()
        assertTrue(stored.isNotEmpty())
        assertFalse("secret-key" in stored)
    }
}
