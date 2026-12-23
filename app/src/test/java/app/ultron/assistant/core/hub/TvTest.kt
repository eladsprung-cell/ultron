package app.ultron.assistant.core.hub

import app.ultron.assistant.FakeSecretBox
import app.ultron.assistant.testContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Pretend TVs that speak the real protocols over real connections. No real TV was here. */
@RunWith(RobolectricTestRunner::class)
class TvTest {
    private val open = mutableListOf<AutoCloseable>()
    private val store by lazy { HubStore(testContext(), FakeSecretBox()) }

    @Before fun clean() { for (file in listOf("hub", "secrets")) testContext().getSharedPreferences(file, 0).edit().clear().commit() }
    @After fun close() = open.forEach { runCatching { it.close() } }

    private fun context(own: Identity, trust: X509TrustManager? = null): SSLContext = SSLContext.getInstance("TLS").apply {
        val keys = KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("tv", own.key, CharArray(0), arrayOf(own.certificate)) }
        init(KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, CharArray(0)) }.keyManagers, trust?.let { arrayOf(it) }, null)
    }
    private fun server(own: Identity?, answer: (RecordedRequest) -> MockResponse) = MockWebServer().apply {
        if (own != null) useHttps(context(own).socketFactory)
        dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = answer(request) }
        start(); open += AutoCloseable { close() }
    }
    private fun socket(message: (WebSocket, JSONObject) -> Unit, start: (WebSocket) -> Unit = {}) = MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) = start(webSocket)
        override fun onMessage(webSocket: WebSocket, text: String) = message(webSocket, JSONObject(text))
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
    }).build()
    private fun problem(block: suspend () -> Unit): HubProblem? = runBlocking { try { block(); null } catch (problem: HubException) { problem.problem } }
    private suspend fun TvRoute.add(brand: TvBrand, code: String = "") = mutableListOf<TvWait>().also { waits -> pair(brand, "127.0.0.1", null, { waits += it }) { code } }
    private fun TvRoute.now() = runBlocking { devices() }.single()
    private fun TvRoute.order(feature: Feature, value: String) = runBlocking { run(now(), Order(feature, value)) }

    // Samsung

    private inner class PretendSamsung(own: Identity, val allows: Boolean = true) {
        var state = "on"
        val keys = CopyOnWriteArrayList<String>()
        val apps = CopyOnWriteArrayList<String>()
        val paths = CopyOnWriteArrayList<String>()
        val remote = server(own) { request ->
            paths += request.target
            socket({ _, message ->
                val order = message.getJSONObject("params")
                keys += order.getString("DataOfCmd")
                if (order.getString("DataOfCmd") == "KEY_POWER") state = if (state == "on") "standby" else "on"
            }) { tv ->
                val known = "token=key-77" in request.target
                tv.send(if (allows || known) """{"event":"ms.channel.connect","data":{"id":"1"${if (known) "" else ""","token":"key-77""""}}}""" else """{"event":"ms.channel.unauthorized"}""")
            }
        }
        val info = server(null) { request ->
            when {
                request.target == "/api/v2/" -> MockResponse(body = """{"device":{"name":"[TV] Living room","wifiMac":"a0:b1:c2:d3:e4:f5","PowerState":"$state","FrameTVSupport":"false"}}""")
                request.method == "POST" && request.target.endsWith("/3201907018807") -> MockResponse(body = "{\"ok\":true}").also { apps += request.target }
                else -> MockResponse(code = 404)
            }
        }
        val ports = object : TvPorts() { override val samsung = remote.port; override val samsungInfo = info.port }
        fun route() = TvRoute(store, TvWire(ports), ports)
    }

    @Test fun `Samsung - one yes, then keys, power and apps`(): Unit = runBlocking {
        val tv = PretendSamsung(Identity.make("tv")); val route = tv.route()
        assertEquals(listOf(TvWait.YES_ON_TV), route.add(TvBrand.SAMSUNG))
        assertEquals(listOf(Tv(TvBrand.SAMSUNG, "127.0.0.1", "Living room", "a0:b1:c2:d3:e4:f5")), store.now.tvs)
        assertFalse("the key is not in the settings", "key-77" in store.now.toJson().toString())
        assertEquals(true, route.now().on)
        assertFalse("Samsung does not tell the volume", Feature.VOLUME in route.now().features)
        route.order(Feature.CHANNEL, "12"); route.order(Feature.MUTE, "on")
        assertEquals(listOf("KEY_1", "KEY_2", "KEY_ENTER", "KEY_MUTE"), tv.keys); tv.keys.clear()
        route.order(Feature.POWER, "on"); assertTrue("it is already on, and the key would turn it off", tv.keys.isEmpty())
        route.order(Feature.POWER, "off"); assertEquals(listOf("KEY_POWER"), tv.keys); assertEquals(false, route.now().on)
        route.order(Feature.APP, "NETFLIX"); assertEquals(1, tv.apps.size)
        assertEquals(HubProblem.NO_APP, problem { route.order(Feature.APP, "DISNEY") })
        assertTrue(tv.paths.drop(1).all { "token=key-77" in it })
        // The settings survive a restart, without the key.
        assertEquals(store.now.tvs, HubStore(testContext(), FakeSecretBox()).now.tvs)
        route.forget(store.now.tvs.single()); assertNull(store.secret("tv_SAMSUNG_127.0.0.1")); assertFalse(route.connected())
    }

    @Test fun `no yes on the TV means no connection`() {
        val tv = PretendSamsung(Identity.make("tv"), allows = false)
        assertEquals(HubProblem.NO_YES, problem { tv.route().add(TvBrand.SAMSUNG) }); assertTrue(store.now.tvs.isEmpty())
    }

    @Test fun `another device that pretends to be the TV gets nothing`(): Unit = runBlocking {
        val first = PretendSamsung(Identity.make("tv")); first.route().add(TvBrand.SAMSUNG)
        val thief = PretendSamsung(Identity.make("tv"))
        assertEquals(HubProblem.PAIR_AGAIN, problem { thief.route().order(Feature.MUTE, "on") })
        assertTrue("it never saw the key", thief.paths.isEmpty() && thief.keys.isEmpty())
    }

    @Test fun `only addresses at home`() {
        val route = TvRoute(store, TvWire(TvPorts()), TvPorts())
        for (host in listOf("8.8.8.8", "example.com", "192.168.1.5@evil.com", "")) assertEquals(host, HubProblem.UNREACHABLE, problem { route.pair(TvBrand.SAMSUNG, host, null, {}) { "" } })
    }

    @Test fun `a silent TV is never called off, and can be woken`(): Unit = runBlocking {
        val ear = DatagramSocket(0).apply { soTimeout = 3_000 }; open += ear
        val nobody = java.net.ServerSocket(0).use { it.localPort }
        val ports = object : TvPorts() { override val samsung = nobody; override val samsungInfo = nobody; override val wake = ear.localPort }
        store.keep("tv_SAMSUNG_127.0.0.1", "key")
        store.change { it.copy(tvs = listOf(Tv(TvBrand.SAMSUNG, "127.0.0.1", "TV", "a0:b1:c2:d3:e4:f5"))) }
        val route = TvRoute(store, TvWire(ports), ports)
        assertNull(route.now().on); assertEquals("No answer. It may be off", route.now().status.english); assertEquals(setOf(Feature.POWER), route.now().features)
        route.order(Feature.POWER, "on")
        val packet = DatagramPacket(ByteArray(200), 200)
        // A computer without a network has nobody to send it to.
        if (runCatching { ear.receive(packet) }.isSuccess) {
            assertEquals(102, packet.length)
            assertEquals("ffffffffffff" + "a0b1c2d3e4f5".repeat(16), packet.data.copyOf(102).joinToString("") { "%02x".format(it) })
        } else println("the wake-up packet did not come back on this computer")
        assertEquals(HubProblem.UNREACHABLE, problem { route.order(Feature.POWER, "off") })
        store.change { it.copy(tvs = it.tvs.map { tv -> tv.copy(mac = null) }) }
        assertEquals(HubProblem.NO_WAKE, problem { route.order(Feature.POWER, "on") })
    }

    // LG

    private inner class PretendLg(own: Identity?) {
        var on = true; var volume = 12; var muted = false; var app = ""; var channel = ""
        val asked = CopyOnWriteArrayList<JSONObject>()
        val server = server(own) {
            socket({ tv, message ->
                val id = message.getString("id"); val with = message.optJSONObject("payload") ?: JSONObject()
                fun say(body: String) = tv.send("""{"type":"response","id":"$id","payload":$body}""")
                if (message.getString("type") == "register") {
                    asked += message
                    if (with.optString("client-key") != "lg-key") say("""{"pairingType":"PROMPT","returnValue":true}""")
                    tv.send("""{"type":"registered","id":"$id","payload":{"client-key":"lg-key"}}""")
                } else when (message.getString("uri").removePrefix("ssap://")) {
                    "com.webos.service.connectionmanager/getinfo" -> say("""{"returnValue":true,"wifiInfo":{"macAddress":"01:02:03:04:05:06"}}""")
                    "system/getSystemInfo" -> say("""{"returnValue":true,"modelName":"OLED55"}""")
                    "com.webos.service.tvpower/power/getPowerState" -> say("""{"returnValue":true,"state":"${if (on) "Active" else "Active Standby"}"}""")
                    "audio/getVolume" -> say("""{"returnValue":true,"volumeStatus":{"volume":$volume,"muteStatus":$muted}}""")
                    "audio/setVolume" -> { volume = with.getInt("volume"); say("""{"returnValue":true}""") }
                    "audio/setMute" -> { muted = with.getBoolean("mute"); say("""{"returnValue":true}""") }
                    "system/turnOff" -> { on = false; say("""{"returnValue":true}""") }
                    "tv/getChannelList" -> say(JSONObject().put("returnValue", true).put("channelList", JSONArray("""[{"channelNumber":"11","channelId":"a_11"},{"channelNumber":"12","channelId":"a_12"}]""")).toString())
                    "tv/openChannel" -> { channel = with.getString("channelId"); say("""{"returnValue":true}""") }
                    "com.webos.applicationManager/listLaunchPoints" -> say("""{"returnValue":true,"launchPoints":[{"id":"youtube.music","title":"YouTube Music"},{"id":"youtube.leanback.v4","title":"YouTube"}]}""")
                    "system.launcher/launch" -> { app = with.getString("id"); say("""{"returnValue":true}""") }
                    else -> tv.send("""{"type":"error","id":"$id","error":"404 no such service"}""")
                }
            })
        }
        private val shut = java.net.ServerSocket(0).use { it.localPort }
        val ports = object : TvPorts() { override val lg = if (own != null) server.port else shut; override val lgOld = if (own == null) server.port else shut }
        fun route() = TvRoute(store, TvWire(ports), ports)
    }

    @Test fun `LG - volume, mute, channel, app and off`(): Unit = runBlocking {
        val tv = PretendLg(Identity.make("tv")); val route = tv.route()
        assertEquals(listOf(TvWait.YES_ON_TV), route.add(TvBrand.LG))
        assertEquals(Tv(TvBrand.LG, "127.0.0.1", "LG OLED55", "01:02:03:04:05:06"), store.now.tvs.single())
        assertEquals("12", route.now().values[Feature.VOLUME])
        route.order(Feature.VOLUME, "30"); assertEquals(30, tv.volume); assertEquals("30", route.now().values[Feature.VOLUME])
        route.order(Feature.MUTE, "on"); assertEquals("on", route.now().values[Feature.MUTE])
        route.order(Feature.CHANNEL, "12"); assertEquals("a_12", tv.channel)
        assertEquals(HubProblem.NO_CHANNEL, problem { route.order(Feature.CHANNEL, "99") })
        route.order(Feature.APP, "YOUTUBE"); assertEquals("the app itself, not YouTube Music", "youtube.leanback.v4", tv.app)
        assertEquals(HubProblem.NO_APP, problem { route.order(Feature.APP, "NETFLIX") })
        route.order(Feature.POWER, "off"); assertEquals(false, route.now().on)
        assertTrue("later connections use the key", tv.asked.drop(1).all { it.getJSONObject("payload").getString("client-key") == "lg-key" })
        // A TV that forgot the key does not get a question on its screen just because somebody looked.
        store.keep("tv_LG_127.0.0.1", "old")
        assertEquals(HubProblem.PAIR_AGAIN.text, route.now().limit)
    }

    @Test fun `an old LG without encryption works too`(): Unit = runBlocking { PretendLg(null).route().run { add(TvBrand.LG); assertEquals(true, now().on) } }

    // Google TV

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private inner class PretendGoogle(val own: Identity) {
        val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        @Volatile var on = true; @Volatile var level = 20
        val got = CopyOnWriteArrayList<String>()
        var paired: X509Certificate? = null

        private fun listen(each: (SSLSocket, TvLine) -> Unit): Int {
            val server = context(own, anyone).serverSocketFactory.createServerSocket(0) as SSLServerSocket
            server.needClientAuth = true; open += server
            thread(isDaemon = true) { while (true) { val one = runCatching { server.accept() as SSLSocket }.getOrNull() ?: break; runCatching { one.use { each(it, TvLine(it, KnownTv(null))) } } } }
            return server.localPort
        }
        private fun number(certificate: X509Certificate) = (certificate.publicKey as RSAPublicKey).let { key -> listOf(key.modulus, key.publicExponent).map { it.toByteArray().dropWhile { one -> one == 0.toByte() }.toByteArray() } }
        private fun secret(client: X509Certificate, end: ByteArray) = MessageDigest.getInstance("SHA-256").run { (number(client) + number(own.certificate)).forEach(::update); update(end); digest() }

        lateinit var code: String
        val pairing = listen { socket, line ->
            val client = socket.session.peerCertificates[0] as X509Certificate
            val secret = secret(client, byteArrayOf(0x3C, 0x4D)); code = "%02X3C4D".format(secret[0])
            for (answer in listOf("080210c8015a00", "080210c801a2010408031006", "080210c801fa0100")) { got += hex(line.hear(4_000)!!); line.say(bytes(answer)) }
            val message = line.hear(8_000)!!; got += hex(message)
            val right = hex(message) == "080210c801c202220a20" + hex(secret)
            if (right) paired = client
            line.say(bytes(if (right) "080210c801ca020208010a" else "0802109203").let { if (right) bytes("080210c801ca0200") else it })
        }
        val remote = listen { socket, line ->
            if (socket.session.peerCertificates[0] != paired) return@listen
            line.say(bytes("0a1308ff04120e0a064252415649411204536f6e79")); got += hex(line.hear(4_000)!!)
            line.say(bytes("120308ff04")); got += hex(line.hear(4_000)!!)
            line.say(bytes(if (on) "c202020801" else "c2020208" + "00"))
            fun volume() = line.say(Wire.bytes(50, Wire.number(1, 1) + Wire.text(3, "TV") + Wire.number(6, 50) + Wire.number(7, level)))
            volume(); line.say(bytes("420308ac02"))
            while (true) {
                val message = line.hear(3_000) ?: break
                got += hex(message)
                val key = (Wire.read(message)!![10] as? ByteArray)?.let(Wire::read)?.get(1)
                when (key) { 24 -> { level++; volume() }; 25 -> { level--; volume() }; 26 -> on = !on }
            }
        }
        val ports = object : TvPorts() { override val androidPair = pairing; override val android = remote }
        fun route() = TvRoute(store, TvWire(ports), ports)
    }

    /** The hex texts were made with the message files of the open library androidtvremote2 0.3.3. */
    @Test fun `Google TV - the code, then volume, power and apps`(): Unit = runBlocking {
        val tv = PretendGoogle(Identity.make("tv")); val route = tv.route()
        assertEquals(HubProblem.WRONG_CODE, problem { route.add(TvBrand.GOOGLE, "hello!") })
        assertEquals("a typing mistake", HubProblem.WRONG_CODE, problem { route.pair(TvBrand.GOOGLE, "127.0.0.1", null, {}) { tv.code.dropLast(1) + "0" } })
        assertTrue(store.now.tvs.isEmpty()); tv.got.clear()
        val waits = mutableListOf<TvWait>()
        route.pair(TvBrand.GOOGLE, "127.0.0.1", null, { waits += it }) { tv.code.lowercase() }
        assertEquals(listOf(TvWait.CODE), waits); assertEquals("Sony BRAVIA", store.now.tvs.single().name)
        assertEquals(listOf("080210c80152130a0961747672656d6f74651206556c74726f6e", "080210c801a201080a04080310061801", "080210c801f201080a04080310061001"), tv.got.take(3))
        assertTrue(tv.got.toString(), "0a1c08e304121718012201312a0961747672656d6f74653205312e302e30" in tv.got && "120308e304" in tv.got)
        assertEquals("40", route.now().values[Feature.VOLUME]); assertEquals(true, route.now().on)
        route.order(Feature.VOLUME, "50"); assertEquals(25, tv.level); assertEquals("50", route.now().values[Feature.VOLUME])
        assertTrue("answers 'are you there'", "4a0308ac02" in tv.got)
        route.order(Feature.POWER, "on"); assertEquals("already on", true, route.now().on)
        route.order(Feature.POWER, "off"); assertTrue("5204081a1003" in tv.got); assertEquals(false, route.now().on)
        route.order(Feature.APP, "YOUTUBE"); assertTrue(tv.got.any { it.startsWith("d205") && hex("com.google.android.youtube.tv".toByteArray()) in it })
        // The same key again after a restart.
        assertEquals(store.secret("google_tv"), Identity.load(store.secret("google_tv")!!)!!.save())
    }

    @Test fun `damaged messages do no harm`() {
        val random = java.util.Random(7)
        repeat(20_000) { Wire.read(ByteArray(random.nextInt(40)).also(random::nextBytes)) }
        assertNull(Wire.read(bytes("0aff01"))); assertEquals(300, Wire.read(bytes("08ac02"))!![1])
        assertEquals("d205190a1768747470733a2f2f7777772e796f75747562652e636f6d", hex(Wire.bytes(90, Wire.text(1, "https://www.youtube.com"))))
    }
}
