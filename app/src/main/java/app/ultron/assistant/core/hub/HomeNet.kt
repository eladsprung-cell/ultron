package app.ultron.assistant.core.hub

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

class Reply(val code: Int, val body: ByteArray) { val text get() = String(body) }
data class Found(val source: HubSource, val name: String, val address: String)
class Datagram(val from: String, val bytes: ByteArray)

/** Talks to devices in the home. Everything that touches the network is here, so tests can replace it. */
interface HomeNet {
    /** With [body] it is a POST. */
    suspend fun http(address: String, token: String? = null, body: String? = null, type: String = "application/json"): Reply
    /** Signs in to Home Assistant's socket, asks every question and returns the answers in order. Null where it said no. */
    suspend fun ask(address: String, token: String, questions: List<String>): List<Any?>
    suspend fun find(): List<Found>
    /** Listens to the messages that Switcher devices send by themselves every few seconds. */
    suspend fun listen(ports: List<Int>, millis: Long): List<Datagram>
    /** Sends the first packet, then whatever [next] makes of each answer, until it returns null. */
    suspend fun talk(host: String, port: Int, first: ByteArray, next: (ByteArray) -> ByteArray?)
}

/** Without encryption only inside the home. A password or a token must never cross the internet in the open. */
fun allowedAddress(address: String): Boolean {
    val url = address.toHttpUrlOrNull() ?: return false
    if (url.isHttps) return true
    val host = url.host
    if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa") || '.' !in host && ':' !in host) return true
    // Only for hosts that are already numbers, so this never asks a name server.
    if (!host.matches(Regex("""[\d.]+|[0-9a-f:]+"""))) return false
    val number = InetAddress.getByName(host)
    return number.isSiteLocalAddress || number.isLoopbackAddress || number.isLinkLocalAddress || host.startsWith("fd") || host.startsWith("fc")
}

class AndroidHomeNet @Inject constructor(@param:ApplicationContext private val context: Context) : HomeNet {
    private val client by lazy {
        // No redirects: a device must not be able to send the token to another place.
        OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).followRedirects(false).build()
    }

    override suspend fun http(address: String, token: String?, body: String?, type: String): Reply = withContext(Dispatchers.IO) {
        if (!allowedAddress(address)) throw HubException(HubProblem.UNREACHABLE)
        val request = Request.Builder().url(address)
        if (token != null) request.header("Authorization", "Bearer $token")
        if (body != null) request.post(body.toRequestBody(type.toMediaType()))
        try {
            client.newCall(request.build()).execute().use { Reply(it.code, it.body.bytes()) }
        } catch (_: IOException) {
            throw HubException(HubProblem.UNREACHABLE)
        }
    }

    override suspend fun ask(address: String, token: String, questions: List<String>): List<Any?> {
        if (!allowedAddress(address)) throw HubException(HubProblem.UNREACHABLE)
        val answers = arrayOfNulls<Any?>(questions.size)
        val end = CompletableDeferred<HubProblem?>()
        var left = questions.size
        val socket = client.newWebSocket(Request.Builder().url("$address/api/websocket").build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (message.optString("type")) {
                    "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token).toString())
                    "auth_invalid" -> end.complete(HubProblem.SIGN_IN)
                    "auth_ok" -> questions.forEachIndexed { i, type -> webSocket.send(JSONObject().put("id", i + 1).put("type", type).toString()) }
                    "result" -> {
                        val place = message.optInt("id") - 1
                        if (place in answers.indices && message.optBoolean("success")) answers[place] = message.opt("result")
                        if (--left == 0) end.complete(null)
                    }
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { end.complete(HubProblem.UNREACHABLE) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { end.complete(HubProblem.UNREACHABLE) }
        })
        try {
            withTimeoutOrNull(15_000) { end.await()?.let { throw HubException(it) }; true } ?: throw HubException(HubProblem.UNREACHABLE)
        } finally {
            socket.cancel()
        }
        return answers.toList()
    }

    override suspend fun find(): List<Found> = coroutineScope {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return@coroutineScope emptyList()
        // One type after the other shares the resolver, which handles a single question at a time on older phones.
        val seen = SERVICES.map { (type, source) -> async { source to browse(nsd, type) } }.awaitAll()
        seen.flatMap { (source, services) -> services.mapNotNull { service -> resolve(nsd, service)?.let { Found(source, service.serviceName, it) } } }.distinctBy { it.source to it.address }
    }

    private suspend fun browse(nsd: NsdManager, type: String): List<NsdServiceInfo> {
        val found = java.util.concurrent.CopyOnWriteArrayList<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) { found += service }
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        if (runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.isFailure) return emptyList()
        try { delay(4_000) } finally { runCatching { nsd.stopServiceDiscovery(listener) } }
        return found
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, service: NsdServiceInfo): String? = withTimeoutOrNull(3_000) {
        suspendCancellableCoroutine { waiting ->
            nsd.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) { if (waiting.isActive) waiting.resume(null) }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress?.takeIf { ':' !in it }
                    if (waiting.isActive) waiting.resume(host?.let { "http://$it:${info.port}" })
                }
            })
        }
    }

    override suspend fun listen(ports: List<Int>, millis: Long): List<Datagram> = coroutineScope {
        // Phones ignore messages for everyone unless an app asks for them.
        val lock = context.getSystemService(WifiManager::class.java)?.createMulticastLock("ultron")
        runCatching { lock?.acquire() }
        try {
            ports.map { port -> async(Dispatchers.IO) { receive(port, millis) } }.awaitAll().flatten()
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }

    private fun receive(port: Int, millis: Long): List<Datagram> = runCatching {
        val found = mutableListOf<Datagram>()
        MulticastSocket(null).use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            socket.soTimeout = 500
            val wifi = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { runCatching { it.isUp && it.supportsMulticast() && it.name.startsWith("wlan") }.getOrDefault(false) }
            wifi.forEach { runCatching { socket.joinGroup(InetSocketAddress(SWITCHER_GROUP, port), it) } }
            val end = System.nanoTime() + millis * 1_000_000
            while (System.nanoTime() < end) {
                val packet = DatagramPacket(ByteArray(1024), 1024)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                found += Datagram(packet.address.hostAddress.orEmpty(), packet.data.copyOf(packet.length))
            }
        }
        found
    }.getOrDefault(emptyList())

    override suspend fun talk(host: String, port: Int, first: ByteArray, next: (ByteArray) -> ByteArray?): Unit = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 4_000)
                socket.soTimeout = 4_000
                var packet: ByteArray? = first
                while (packet != null) {
                    socket.getOutputStream().write(packet)
                    val answer = ByteArray(1024)
                    val size = socket.getInputStream().read(answer)
                    if (size <= 0) throw HubException(HubProblem.REFUSED)
                    packet = next(answer.copyOf(size))
                }
            }
        } catch (_: IOException) {
            throw HubException(HubProblem.UNREACHABLE)
        }
    }

    private companion object {
        val SERVICES = listOf("_home-assistant._tcp" to HubSource.HOME_ASSISTANT, "_shelly._tcp" to HubSource.SHELLY, "_wled._tcp" to HubSource.WLED, "_androidtvremote2._tcp" to HubSource.TV)
        const val SWITCHER_GROUP = "239.145.145.145"
    }
}
