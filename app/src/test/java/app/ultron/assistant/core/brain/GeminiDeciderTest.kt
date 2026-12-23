package app.ultron.assistant.core.brain

import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.core.security.ApiKeyStore
import app.ultron.assistant.testContext
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The request looks as in aistudio.google.com/docs/decisions-api, checked on 2026-12-23. */
@RunWith(RobolectricTestRunner::class)
class GeminiDeciderTest {
    private val server = MockWebServer()
    private lateinit var decider: GeminiDecider
    private val questions = mapOf("next" to Decision("What now?", mapOf("tap_1" to "Tap Search", "back" to "Go back")), "finished" to Decision("Is it done?"))

    @Before fun start() {
        server.start()
        val keys = ApiKeyStore(testContext(), FakeSecretBox()).also { runBlocking { it.save("secret-key") } }
        decider = GeminiDecider(keys, server.url("/").toString().trimEnd('/'), RequestCounter(testContext()))
    }
    @After fun stop() = server.close()
    private fun answer(code: Int, body: String) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun decide() = runBlocking { decider.decide("Your code is 482913", questions) }

    @Test fun `asks in Google's format, without codes, and reads the answer`() {
        answer(200, """{"answers":{"next":{"choice":"tap_1","confidence":0.9},"finished":{"noul":0.1,"confidence":0.8}}}""")
        val decided = decide()!!
        assertEquals("tap_1", decided.getValue("next").choice)
        assertEquals(0.1, decided.getValue("finished").yes, 0.001)
        val sent = server.takeRequest()
        assertEquals("/v1beta/decisions", sent.url.encodedPath)
        assertEquals("secret-key", sent.headers["x-goog-api-key"])
        val body = sent.body!!.utf8()
        assertFalse("482913" in body)
        JSONObject(body).getJSONObject("questions").let { asked ->
            assertEquals("choice", asked.getJSONObject("next").getString("type"))
            assertEquals("Tap Search", asked.getJSONObject("next").getJSONObject("criteria").getString("tap_1"))
            assertEquals("noul", asked.getJSONObject("finished").getString("type"))
        }
    }

    @Test fun `an answer that was not offered does not count`() {
        answer(200, """{"answers":{"next":{"choice":"tap_99","confidence":1.0}}}""")
        assertNull(decide()!!["next"])
    }

    @Test fun `after a limit it rests, and the normal AI works`() {
        answer(429, """{"error":{"status":"RESOURCE_EXHAUSTED","message":"quota"}}""")
        assertNull(decide()); assertNull(decide())
        assertEquals(1, server.requestCount)
    }
}
