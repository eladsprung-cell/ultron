package app.ultron.assistant.core.friends

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The answers are written like the examples in ntfy's own documentation. The real server is not called. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [32], application = android.app.Application::class)
class NtfyNetTest {
    private val server = MockWebServer().apply { start() }
    private val net = NtfyNet(server.url("/").toString().removeSuffix("/"))
    private val open = """{"id":"SLiKI64DOt","time":1635528757,"event":"open","topic":"a,b"}"""
    private val message = """{"id":"hwQ2YpKdmg","time":1635528741,"expires":1635571941,"event":"message","topic":"a","message":"locked"}"""

    @Test fun `sends without Google's service and says when the limit is used up`() = runBlocking {
        server.enqueue(MockResponse(body = message)); server.enqueue(MockResponse(code = 429)); server.enqueue(MockResponse(code = 500))
        net.put("a", "locked")
        server.takeRequest().let { assertEquals("POST", it.method); assertEquals("/a", it.url.encodedPath); assertEquals("no", it.headers["Firebase"]); assertEquals("locked", it.body?.utf8()) }
        assertThrows(TooManyMessages::class.java) { runBlocking { net.put("a", "x") } }
        assertThrows(java.io.IOException::class.java) { runBlocking { net.put("a", "x") } }
        Unit
    }

    @Test fun `reads only messages`() = runBlocking {
        server.enqueue(MockResponse(body = "$open\n$message\nnonsense\n"))
        assertEquals(listOf(Parcel("hwQ2YpKdmg", 1635528741, "a", "locked")), net.fetch(listOf("a", "b"), "10"))
        assertEquals("/a,b/json?poll=1&since=10", server.takeRequest().target)
        assertNull(NtfyNet.read(open))
    }

    @Test fun `a connection that waits can be ended at once`() = runBlocking {
        server.enqueue(MockResponse.Builder().body("$open\n$message\n" + " ".repeat(5_000)).throttleBody((open.length + message.length + 2).toLong(), 30, TimeUnit.SECONDS).build())
        val got = mutableListOf<Parcel>()
        val job = launch(Dispatchers.Default) { net.listen(listOf("a"), "1") { got += it } }
        withTimeout(10_000) { while (got.isEmpty()) delay(20) }
        withTimeout(3_000) { job.cancelAndJoin() }
        assertEquals("locked", got.single().body)
    }
}
