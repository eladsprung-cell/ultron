package app.ultron.assistant.core.hub

import java.io.IOException
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/** Where TVs listen. Tests change them. */
open class TvPorts @Inject constructor() {
    open val samsung = 8002
    open val samsungInfo = 8001
    open val lg = 3001
    open val lgOld = 3000
    open val android = 6466
    open val androidPair = 6467
    open val wake = 9
}

/**
 * A TV makes its own certificate, so no authority can vouch for it. The one seen while the user paired is remembered,
 * and later no other one is accepted. That stops another device at home from pretending to be the TV.
 */
internal class KnownTv(private val known: String?) : X509TrustManager {
    @Volatile var certificate: X509Certificate? = null; private set
    val print get() = certificate?.let(::print)

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, type: String?) {
        val one = chain?.firstOrNull() ?: throw CertificateException("no certificate")
        if (known != null && known != print(one)) throw CertificateException("not the TV that was paired")
        certificate = one
    }
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = throw CertificateException("not a server")
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        fun print(one: X509Certificate): String = MessageDigest.getInstance("SHA-256").digest(one.encoded).joinToString("") { "%02x".format(it) }
    }
}

/** Ultron's own key for Google TV. The TV remembers it after the user typed the code. */
internal class Identity(val key: PrivateKey, val certificate: X509Certificate) {
    fun save(): String = Base64.getEncoder().run { encodeToString(key.encoded) + "." + encodeToString(certificate.encoded) }

    companion object {
        fun load(saved: String): Identity? = runCatching {
            val (key, certificate) = saved.split('.').map(Base64.getDecoder()::decode)
            Identity(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)), read(certificate))
        }.getOrNull()

        fun make(name: String): Identity {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val signing = der(0x30, der(6, byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 1, 1, 0x0B)), der(5))
            val who = der(0x30, der(0x31, der(0x30, der(6, byteArrayOf(0x55, 4, 3)), der(0x0C, name.toByteArray()))))
            val authority = der(0x30, der(6, byteArrayOf(0x55, 0x1D, 0x13)), der(4, der(0x30, der(1, byteArrayOf(-1)), der(2, byteArrayOf(0)))))
            val body = der(
                0x30, der(0xA0, der(2, byteArrayOf(2))), der(2, BigInteger.valueOf(System.currentTimeMillis()).toByteArray()), signing, who,
                der(0x30, der(0x17, "200101000000Z".toByteArray()), der(0x17, "491231235959Z".toByteArray())), who, pair.public.encoded, der(0xA3, der(0x30, authority)),
            )
            val signature = Signature.getInstance("SHA256withRSA").run { initSign(pair.private); update(body); sign() }
            return Identity(pair.private, read(der(0x30, body, signing, der(3, byteArrayOf(0), signature))))
        }

        private fun read(bytes: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as X509Certificate

        /** One block of a certificate: its kind, its length and what is inside. */
        private fun der(kind: Int, vararg inside: ByteArray): ByteArray {
            val all = inside.fold(ByteArray(0)) { sum, one -> sum + one }
            val length = if (all.size < 128) byteArrayOf(all.size.toByte()) else BigInteger.valueOf(all.size.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray().let { byteArrayOf((0x80 or it.size).toByte()) + it }
            return byteArrayOf(kind.toByte()) + length + all
        }
    }
}

/** Messages back and forth with a TV that speaks JSON. */
internal class TvTalk(private val socket: WebSocket, private val inbox: Channel<JSONObject>) {
    fun say(message: JSONObject) { socket.send(message.toString()) }
    /** Null when nothing came in time. */
    suspend fun hear(millis: Long): JSONObject? = withTimeoutOrNull(millis) { inbox.receive() }
}

/** An encrypted line with length-prefixed messages, for Google TV. Used from one thread at a time. */
internal class TvLine(private val socket: SSLSocket, val trust: KnownTv) {
    fun say(message: ByteArray) = socket.outputStream.run { write(Wire.number(message.size) + message); flush() }

    /** Null when nothing came in time. */
    fun hear(millis: Int): ByteArray? {
        socket.soTimeout = millis.coerceAtLeast(1)
        val input = socket.inputStream
        val first = try { input.read() } catch (_: SocketTimeoutException) { return null }
        socket.soTimeout = 4_000
        var next = first
        var size = 0
        var shift = 0
        while (true) {
            if (next < 0) throw IOException("closed")
            size = size or ((next and 0x7F) shl shift)
            if (next and 0x80 == 0) break
            shift += 7
            if (shift > 21) throw IOException("strange length")
            next = input.read()
        }
        val message = ByteArray(size)
        var at = 0
        while (at < size) input.read(message, at, size - at).also { if (it < 0) throw IOException("closed"); at += it }
        return message
    }
}

/** The network side of the TVs. Only addresses inside the home. */
class TvWire @Inject constructor(private val ports: TvPorts) {
    private val plain by lazy { OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).followRedirects(false).build() }

    private fun home(host: String) { if (!host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) || !allowedAddress("http://$host")) throw HubException(HubProblem.UNREACHABLE) }

    suspend fun http(host: String, port: Int, path: String, post: Boolean = false): Reply = withContext(Dispatchers.IO) {
        home(host)
        val request = Request.Builder().url("http://$host:$port$path")
        if (post) request.post(ByteArray(0).toRequestBody())
        try { plain.newCall(request.build()).execute().use { Reply(it.code, it.body.bytes()) } } catch (_: IOException) { throw HubException(HubProblem.UNREACHABLE) }
    }

    private fun secure(trust: KnownTv, own: Identity? = null): SSLContext = SSLContext.getInstance("TLS").apply {
        val keys = own?.let {
            val store = KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("ultron", it.key, CharArray(0), arrayOf(it.certificate)) }
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }.keyManagers
        }
        init(keys, arrayOf(trust), null)
    }

    /** [trust] is null for old TVs without encryption. */
    internal suspend fun <T> talk(host: String, port: Int, path: String, trust: KnownTv?, block: suspend (TvTalk) -> T): T {
        home(host)
        val client = plain.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).apply {
            // The name in a TV's own certificate is never its address. What counts is that it is the certificate that was checked.
            if (trust != null) sslSocketFactory(secure(trust).socketFactory, trust).hostnameVerifier { _, session -> (session.peerCertificates.firstOrNull() as? X509Certificate)?.let(KnownTv::print) == trust.print }
        }.build()
        val inbox = Channel<JSONObject>(Channel.UNLIMITED)
        val opened = Channel<Unit>(1)
        fun end(problem: HubProblem) { inbox.close(HubException(problem)); opened.close(HubException(problem)) }
        val socket = client.newWebSocket(Request.Builder().url("${if (trust == null) "http" else "https"}://$host:$port$path").build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.trySend(Unit) }
            override fun onMessage(webSocket: WebSocket, text: String) { runCatching { JSONObject(text) }.onSuccess { inbox.trySend(it) } }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = end(problem(t))
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); end(HubProblem.UNREACHABLE) }
        })
        try {
            withTimeoutOrNull(6_000) { opened.receive() } ?: throw HubException(HubProblem.UNREACHABLE)
            return block(TvTalk(socket, inbox)).also { socket.close(1000, null) }
        } finally {
            socket.cancel()
            client.connectionPool.evictAll()
        }
    }

    internal suspend fun <T> line(host: String, port: Int, own: Identity, trust: KnownTv, block: suspend (TvLine) -> T): T = withContext(Dispatchers.IO) {
        home(host)
        try {
            Socket().use { raw ->
                raw.connect(InetSocketAddress(host, port), 3_000)
                raw.soTimeout = 5_000
                (secure(trust, own).socketFactory.createSocket(raw, host, port, true) as SSLSocket).use { socket ->
                    socket.startHandshake()
                    block(TvLine(socket, trust))
                }
            }
        } catch (error: IOException) {
            throw HubException(problem(error))
        }
    }

    /** A TV that says no to our key, or that is not the TV we know, has to be paired again. */
    private fun problem(error: Throwable) = if (error is SSLException) HubProblem.PAIR_AGAIN else HubProblem.UNREACHABLE

    /** The usual wake-up packet: six times FF, then the TV's number sixteen times. A TV that sleeps deeply ignores it. */
    suspend fun wake(mac: String) = withContext(Dispatchers.IO) {
        val number = mac.split(':', '-').mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
        if (number.size != 6) throw HubException(HubProblem.NO_WAKE)
        val packet = ByteArray(6) { -1 } + (1..16).fold(ByteArray(0)) { sum, _ -> sum + number }
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                repeat(3) { targets().forEach { runCatching { socket.send(DatagramPacket(packet, packet.size, it, ports.wake)) } } }
            }
        } catch (_: IOException) {
            throw HubException(HubProblem.UNREACHABLE)
        }
    }

    private fun targets(): List<InetAddress> = listOf(InetAddress.getByName("255.255.255.255")) + runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }
    }.getOrDefault(emptyList())

    /** Asks "which TVs are here?" the way Samsung and LG answer. */
    suspend fun find(): List<Pair<TvBrand, String>> = withContext(Dispatchers.IO) {
        val found = linkedSetOf<Pair<TvBrand, String>>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 400
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) {
                    SEARCHES.keys.forEach { what ->
                        val question = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $what\r\n\r\n".toByteArray()
                        socket.send(DatagramPacket(question, question.size, group, 1900))
                    }
                }
                val end = System.nanoTime() + 3_500_000_000
                while (System.nanoTime() < end) {
                    val packet = DatagramPacket(ByteArray(2048), 2048)
                    try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                    val text = String(packet.data, 0, packet.length)
                    val brand = SEARCHES.entries.find { it.key in text }?.value ?: continue
                    packet.address.hostAddress?.let { found += brand to it }
                }
            }
        }
        found.toList()
    }

    private companion object {
        val SEARCHES = mapOf("urn:samsung.com:device:RemoteControlReceiver:1" to TvBrand.SAMSUNG, "urn:lge-com:service:webos-second-screen:1" to TvBrand.LG)
    }
}

/** The few parts of Google's message format that a remote control needs. */
internal object Wire {
    fun number(value: Int): ByteArray = buildList { var left = value; while (left ushr 7 != 0) { add(((left and 0x7F) or 0x80).toByte()); left = left ushr 7 }; add(left.toByte()) }.toByteArray()
    fun number(field: Int, value: Int) = number(field shl 3) + number(value)
    fun bytes(field: Int, value: ByteArray) = number((field shl 3) or 2) + number(value.size) + value
    fun text(field: Int, value: String) = bytes(field, value.toByteArray())

    /** What is in a message, by field: Int or ByteArray. The last one counts. Null when it is damaged. */
    fun read(message: ByteArray): Map<Int, Any>? {
        val fields = mutableMapOf<Int, Any>()
        var at = 0
        fun next(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val one = message.getOrNull(at++) ?: throw IOException()
                value = value or ((one.toLong() and 0x7F) shl shift)
                if (one >= 0) return value
                shift += 7
                if (shift > 63) throw IOException()
            }
        }
        return try {
            while (at < message.size) {
                val key = next().toInt()
                when (key and 7) {
                    0 -> fields[key ushr 3] = next().toInt()
                    1 -> at += 8
                    5 -> at += 4
                    2 -> { val size = next().toInt(); if (size < 0 || size > message.size - at) throw IOException(); fields[key ushr 3] = message.copyOfRange(at, at + size); at += size }
                    else -> throw IOException()
                }
            }
            fields
        } catch (_: IOException) { null }
    }
}
