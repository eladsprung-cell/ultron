package app.ultron.assistant.core.hub

import app.ultron.assistant.core.action.LocalizedText
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

enum class TvBrand(val label: LocalizedText) {
    SAMSUNG(LocalizedText("Samsung", "Samsung")), LG(LocalizedText("LG", "LG")), GOOGLE(LocalizedText("Google TV / Android TV", "Google TV / Android TV")),
}

/** A TV the user paired. [mac] is for waking it up, when the TV told it. What the TV gave us as a key is kept apart, encrypted. */
data class Tv(val brand: TvBrand, val host: String, val name: String, val mac: String? = null) { val key get() = "tv_${brand.name}_$host" }

/** The apps that can be opened on a TV, with the names each brand uses. */
enum class TvApp(val names: List<String>, val samsung: List<String>, val lg: String, val google: String) {
    YOUTUBE(listOf("youtube", "you tube", "יוטיוב"), listOf("111299001912", "9Ur5IzDKqV.TizenYouTube"), "youtube", "com.google.android.youtube.tv"),
    NETFLIX(listOf("netflix", "נטפליקס"), listOf("3201907018807", "11101200001"), "netflix", "com.netflix.ninja"),
    DISNEY(listOf("disney", "disney plus", "disney+", "דיסני", "דיסני פלוס"), listOf("3201901017640"), "disney", "com.disney.disneyplus"),
    PRIME(listOf("prime video", "amazon prime", "prime", "פריים וידאו", "אמזון פריים"), listOf("3201910019365", "3201512006785"), "prime video", "com.amazon.amazonvideo.livingroom"),
    SPOTIFY(listOf("spotify", "ספוטיפיי"), listOf("3201606009684"), "spotify", "com.spotify.tv.android");

    companion object { fun of(said: String) = said.lowercase().trim().let { name -> entries.find { name in it.names } } }
}

/** What the TV waits for while it is being paired. */
enum class TvWait { YES_ON_TV, CODE }

/** One brand of TV. */
internal interface TvRemote {
    suspend fun pair(tv: Tv, waits: (TvWait) -> Unit, code: suspend () -> String): Tv
    suspend fun read(tv: Tv): HubDevice
    suspend fun run(tv: Tv, order: Order)
}

private fun device(tv: Tv, on: Boolean?, features: Set<Feature>, values: Map<Feature, String> = emptyMap(), status: LocalizedText = onOff(on)) =
    HubDevice(HubSource.TV, "${tv.brand.name}|${tv.host}", tv.name, DeviceKind.TV, on = on, status = status, features = features, values = values)

private val COMMON = setOf(Feature.POWER, Feature.STEP, Feature.MUTE, Feature.CHANNEL, Feature.APP)

/** A TV that is off does not answer, but neither does one that was unplugged. So this is never called "off". */
private fun silent(tv: Tv) = device(tv, null, setOf(Feature.POWER), status = LocalizedText("לא עונה. אולי כבויה", "No answer. It may be off")).copy(
    limit = if (tv.mac == null) HubProblem.NO_WAKE.text else LocalizedText("הדלקה דרך הרשת עובדת רק אם הטלוויזיה תומכת בזה וזה מופעל בהגדרות שלה.", "Turning it on over the network works only if the TV supports that and it is on in its settings."),
)

/** All the TVs, whatever the brand. Nothing leaves the home network, and nothing runs while nobody asks. */
@Singleton
class TvRoute @Inject constructor(private val store: HubStore, private val wire: TvWire, ports: TvPorts) : HubRoute {
    override val source = HubSource.TV
    private val remotes: Map<TvBrand, TvRemote> = mapOf(TvBrand.SAMSUNG to Samsung(wire, store, ports), TvBrand.LG to Lg(wire, store, ports), TvBrand.GOOGLE to GoogleTv(wire, store, ports))
    override fun connected() = store.now.tvs.isNotEmpty()

    override suspend fun devices(): List<HubDevice> = coroutineScope {
        store.now.tvs.map { tv ->
            async {
                try { remotes.getValue(tv.brand).read(tv) } catch (problem: HubException) {
                    if (problem.problem == HubProblem.UNREACHABLE) silent(tv) else device(tv, null, emptySet(), status = LocalizedText("לא זמין", "Unavailable")).copy(reachable = false, limit = problem.problem.text)
                }
            }
        }.awaitAll()
    }

    override suspend fun run(device: HubDevice, order: Order) {
        val tv = store.now.tvs.find { "${it.brand.name}|${it.host}" == device.address } ?: throw HubException(HubProblem.UNREACHABLE)
        val wake = order == Order(Feature.POWER, "on")
        try {
            remotes.getValue(tv.brand).run(tv, order)
        } catch (problem: HubException) {
            if (!wake || problem.problem != HubProblem.UNREACHABLE) throw problem
            wire.wake(tv.mac ?: throw HubException(HubProblem.NO_WAKE))
        }
    }

    suspend fun pair(brand: TvBrand, host: String, name: String?, waits: (TvWait) -> Unit, code: suspend () -> String) {
        val new = remotes.getValue(brand).pair(Tv(brand, host.trim(), name ?: "${brand.label.english.substringBefore(" /")} TV".replace("TV TV", "TV")), waits, code)
        store.change { it.copy(tvs = it.tvs.filter { old -> old.key != new.key } + new) }
    }

    fun forget(tv: Tv) {
        store.keep(tv.key, null); store.keep("${tv.key}_print", null)
        store.change { it.copy(tvs = it.tvs - tv) }
    }

    suspend fun find(): List<Found> = coroutineScope {
        wire.find().map { (brand, host) -> async { Found(HubSource.TV, (remotes.getValue(brand) as? Samsung)?.nameOf(host) ?: "${brand.label.english} TV", "${brand.name}|$host") } }.awaitAll()
    }
}

/** Samsung since 2016: its "remote control" channel. The TV asks "allow?" once and gives a key. */
internal class Samsung(private val wire: TvWire, private val store: HubStore, private val ports: TvPorts) : TvRemote {
    private suspend fun about(host: String): JSONObject {
        val reply = wire.http(host, ports.samsungInfo, "/api/v2/")
        return runCatching { JSONObject(reply.text).getJSONObject("device") }.getOrNull() ?: throw HubException(HubProblem.REFUSED)
    }
    suspend fun nameOf(host: String) = runCatching { about(host).optString("name").removePrefix("[TV] ").ifBlank { null } }.getOrNull()

    private suspend fun <T> open(tv: Tv, millis: Long, block: suspend (TvTalk, String?) -> T): T {
        val trust = KnownTv(store.secret("${tv.key}_print"))
        val token = store.secret(tv.key)?.let { "&token=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        val name = URLEncoder.encode(Base64.getEncoder().encodeToString("Ultron".toByteArray()), "UTF-8")
        return wire.talk(tv.host, ports.samsung, "/api/v2/channels/samsung.remote.control?name=$name$token", trust) { talk ->
            val end = System.nanoTime() + millis * 1_000_000
            while (true) {
                val message = talk.hear((end - System.nanoTime()) / 1_000_000) ?: throw HubException(HubProblem.NO_YES)
                when (message.optString("event")) {
                    "ms.channel.connect" -> {
                        message.optJSONObject("data")?.optString("token")?.takeIf { it.isNotEmpty() && it != "null" }?.let { store.keep(tv.key, it) }
                        return@talk block(talk, trust.print)
                    }
                    "ms.channel.unauthorized", "ms.channel.timeOut" -> throw HubException(HubProblem.NO_YES)
                }
            }
            @Suppress("UNREACHABLE_CODE") error("never")
        }
    }

    override suspend fun pair(tv: Tv, waits: (TvWait) -> Unit, code: suspend () -> String): Tv {
        val about = about(tv.host)
        store.keep(tv.key, null); store.keep("${tv.key}_print", null)
        waits(TvWait.YES_ON_TV)
        val print = open(tv, 60_000) { _, print -> print }
        // Without a key the TV would ask again every time.
        if (store.secret(tv.key) == null) throw HubException(HubProblem.NO_YES)
        store.keep("${tv.key}_print", print)
        return tv.copy(name = about.optString("name").removePrefix("[TV] ").ifBlank { tv.name }, mac = about.optString("wifiMac").takeIf { it.count { c -> c == ':' } == 5 })
    }

    private fun power(about: JSONObject) = when (about.optString("PowerState")) { "on" -> true; "standby" -> false; else -> null }

    override suspend fun read(tv: Tv): HubDevice {
        if (store.secret(tv.key) == null) throw HubException(HubProblem.PAIR_AGAIN)
        return device(tv, power(about(tv.host)), COMMON + Feature.PLAY)
    }

    override suspend fun run(tv: Tv, order: Order) {
        if (store.secret(tv.key) == null) throw HubException(HubProblem.PAIR_AGAIN)
        if (order.feature == Feature.APP) return app(tv, order.value)
        val keys = when (order.feature) {
            Feature.POWER -> {
                val about = about(tv.host)
                val on = power(about)
                val wanted = order.value != "off"
                // The key only switches between on and off, so it is not pressed when nothing has to change, or when it is not clear.
                if (on == wanted) return
                if (on == null && wanted) throw HubException(HubProblem.UNREACHABLE)
                if (about.optString("FrameTVSupport") == "true" && !wanted) return open(tv, 5_000) { talk, _ -> talk.say(key("KEY_POWER", "Press")); delay(3_000); talk.say(key("KEY_POWER", "Release")); delay(300) }
                listOf("KEY_POWER")
            }
            Feature.STEP -> List(3) { if (order.value == "up") "KEY_VOLUP" else "KEY_VOLDOWN" }
            Feature.MUTE -> listOf("KEY_MUTE")
            Feature.CHANNEL -> when (order.value) { "up" -> listOf("KEY_CHUP"); "down" -> listOf("KEY_CHDOWN"); else -> order.value.map { "KEY_$it" } + "KEY_ENTER" }
            Feature.PLAY -> when (order.value) { "play" -> listOf("KEY_PLAY"); "pause" -> listOf("KEY_PAUSE"); else -> listOf("KEY_FF") }
            else -> throw HubException(HubProblem.UNSUPPORTED)
        }
        open(tv, 5_000) { talk, _ -> keys.forEach { talk.say(key(it, "Click")); delay(250) } }
    }

    private fun key(name: String, how: String) = JSONObject().put("method", "ms.remote.control").put("params", JSONObject().put("Cmd", how).put("DataOfCmd", name).put("Option", "false").put("TypeOfRemote", "SendRemoteKey"))

    private suspend fun app(tv: Tv, name: String) {
        for (id in TvApp.valueOf(name).samsung) if (wire.http(tv.host, ports.samsungInfo, "/api/v2/applications/$id", post = true).code in 200..299) return
        throw HubException(HubProblem.NO_APP)
    }
}

/** LG with webOS. The TV asks "allow?" once and gives a key. */
internal class Lg(private val wire: TvWire, private val store: HubStore, private val ports: TvPorts) : TvRemote {
    private class Session(private val talk: TvTalk) {
        private var count = 0
        /** Null when the TV said no. */
        suspend fun ask(what: String, with: JSONObject = JSONObject()): JSONObject? {
            val id = "ultron_${++count}"
            talk.say(JSONObject().put("id", id).put("type", "request").put("uri", "ssap://$what").put("payload", with))
            while (true) {
                val answer = talk.hear(4_000) ?: throw HubException(HubProblem.UNREACHABLE)
                if (answer.optString("id") != id) continue
                val body = answer.optJSONObject("payload") ?: JSONObject()
                return body.takeIf { answer.optString("type") != "error" && it.optBoolean("returnValue", true) }
            }
        }
        suspend fun order(what: String, with: JSONObject = JSONObject()) { ask(what, with) ?: throw HubException(HubProblem.REFUSED) }
    }

    private suspend fun <T> open(tv: Tv, waits: ((TvWait) -> Unit)? = null, block: suspend (Session) -> T): T {
        val known = store.secret(tv.key)
        if (known == null && waits == null) throw HubException(HubProblem.PAIR_AGAIN)
        suspend fun begin(talk: TvTalk): T {
            talk.say(JSONObject().put("type", "register").put("id", "register_0").put("payload", JSONObject().put("forcePairing", false).put("pairingType", "PROMPT").put("client-key", known).put(
                "manifest", JSONObject().put("manifestVersion", 1).put("appVersion", "1.1").put("permissions", JSONArray(ALLOW)),
            )))
            var asked = false
            while (true) {
                val answer = talk.hear(if (asked) 60_000 else 5_000) ?: throw HubException(if (asked) HubProblem.NO_YES else HubProblem.UNREACHABLE)
                when (answer.optString("type")) {
                    "registered" -> { answer.optJSONObject("payload")?.optString("client-key")?.takeIf { it.isNotEmpty() }?.let { store.keep(tv.key, it) }; return block(Session(talk)) }
                    // A TV that forgot us asks again. That may only happen while the user is pairing.
                    "response" -> { (waits ?: throw HubException(HubProblem.PAIR_AGAIN))(TvWait.YES_ON_TV); asked = true }
                    "error" -> throw HubException(if (waits == null) HubProblem.PAIR_AGAIN else HubProblem.NO_YES)
                }
            }
        }
        // Whether this TV has encryption was seen while pairing. A TV that had it is never spoken to without it again.
        val print = store.secret("${tv.key}_print")
        if (print == PLAIN) return wire.talk(tv.host, ports.lgOld, "/", null, ::begin)
        val trust = KnownTv(print)
        try {
            return wire.talk(tv.host, ports.lg, "/", trust, ::begin).also { if (waits != null) store.keep("${tv.key}_print", trust.print) }
        } catch (problem: HubException) {
            if (waits == null || problem.problem != HubProblem.UNREACHABLE || trust.print != null) throw problem
            return wire.talk(tv.host, ports.lgOld, "/", null, ::begin).also { store.keep("${tv.key}_print", PLAIN) }
        }
    }

    override suspend fun pair(tv: Tv, waits: (TvWait) -> Unit, code: suspend () -> String): Tv {
        store.keep(tv.key, null); store.keep("${tv.key}_print", null)
        return open(tv, waits) { session ->
            if (store.secret(tv.key) == null) throw HubException(HubProblem.NO_YES)
            val cards = session.ask("com.webos.service.connectionmanager/getinfo")
            val macs = listOf("wiredInfo", "wifiInfo").mapNotNull { cards?.optJSONObject(it)?.optString("macAddress")?.takeIf { mac -> mac.count { c -> c == ':' } == 5 } }
            val model = session.ask("system/getSystemInfo")?.optString("modelName").orEmpty()
            tv.copy(name = if (model.isBlank()) tv.name else "LG $model", mac = macs.lastOrNull())
        }
    }

    private suspend fun power(session: Session): Boolean? {
        val state = session.ask("com.webos.service.tvpower/power/getPowerState")
            // Older TVs do not have this question. An app in front means that the TV is on.
            ?: return session.ask("com.webos.applicationManager/getForegroundAppInfo")?.let { it.optString("appId").isNotEmpty() }
        val leaving = state.optString("processing").lowercase().let { "power off" in it || "standby" in it || "suspend" in it }
        return state.optString("state") !in setOf("", "Power Off", "Suspend", "Active Standby") && !leaving
    }

    override suspend fun read(tv: Tv): HubDevice = open(tv) { session ->
        val on = power(session)
        val sound = session.ask("audio/getVolume")?.let { it.optJSONObject("volumeStatus") ?: it }
        val level = sound?.optInt("volume", -1)?.takeIf { it in 0..100 }
        val muted = sound?.let { if (it.has("muteStatus")) it.optBoolean("muteStatus") else if (it.has("muted")) it.optBoolean("muted") else null }
        device(tv, on, COMMON + Feature.PLAY + if (level != null) setOf(Feature.VOLUME) else emptySet(), buildMap {
            if (level != null) put(Feature.VOLUME, level.toString())
            if (muted != null) put(Feature.MUTE, if (muted) "on" else "off")
        })
    }

    override suspend fun run(tv: Tv, order: Order) = open(tv) { session ->
        when (order.feature) {
            Feature.POWER -> if (order.value == "off") { if (power(session) != false) session.order("system/turnOff") } else if (power(session) != true) throw HubException(HubProblem.UNREACHABLE)
            Feature.VOLUME -> session.order("audio/setVolume", JSONObject().put("volume", order.value.toInt()))
            Feature.STEP -> repeat(3) { session.order(if (order.value == "up") "audio/volumeUp" else "audio/volumeDown"); delay(150) }
            Feature.MUTE -> session.order("audio/setMute", JSONObject().put("mute", order.value == "on"))
            Feature.PLAY -> session.order("media.controls/" + when (order.value) { "play" -> "play"; "pause" -> "pause"; else -> "fastForward" })
            Feature.CHANNEL -> when (order.value) {
                "up" -> session.order("tv/channelUp")
                "down" -> session.order("tv/channelDown")
                else -> {
                    val channel = session.ask("tv/getChannelList")?.optJSONArray("channelList").items().find { it.optString("channelNumber") == order.value } ?: throw HubException(HubProblem.NO_CHANNEL)
                    session.order("tv/openChannel", JSONObject().put("channelId", channel.optString("channelId")))
                }
            }
            Feature.APP -> {
                val wanted = TvApp.valueOf(order.value).lg
                val apps = session.ask("com.webos.applicationManager/listLaunchPoints")?.optJSONArray("launchPoints").items()
                val app = apps.filter { it.optString("title").lowercase().startsWith(wanted) }.minByOrNull { it.optString("title").length } ?: throw HubException(HubProblem.NO_APP)
                session.order("system.launcher/launch", JSONObject().put("id", app.optString("id")))
            }
            else -> throw HubException(HubProblem.UNSUPPORTED)
        }
    }

    private companion object {
        const val PLAIN = "plain"
        val ALLOW = listOf(
            "LAUNCH", "CONTROL_AUDIO", "CONTROL_POWER", "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV", "READ_POWER_STATE", "READ_INSTALLED_APPS", "READ_RUNNING_APPS",
            "READ_CURRENT_CHANNEL", "READ_TV_CHANNEL_LIST", "READ_NETWORK_STATE",
        )
    }
}

/** Google TV and Android TV: the remote control of Google's own phone app. The TV shows a code once. */
internal class GoogleTv(private val wire: TvWire, private val store: HubStore, private val ports: TvPorts) : TvRemote {
    private fun identity(): Identity? = store.secret("google_tv")?.let(Identity::load)

    override suspend fun pair(tv: Tv, waits: (TvWait) -> Unit, code: suspend () -> String): Tv {
        val own = identity() ?: Identity.make("Ultron").also { store.keep("google_tv", it.save()) }
        val trust = KnownTv(null)
        wire.line(tv.host, ports.androidPair, own, trust) { line ->
            fun ask(message: ByteArray, wanted: Int) {
                line.say(HEAD + message)
                val answer = line.hear(10_000)?.let(Wire::read) ?: throw HubException(HubProblem.UNREACHABLE)
                if (answer[2] != 200) throw HubException(if (answer[2] == 402) HubProblem.WRONG_CODE else HubProblem.REFUSED)
                if (wanted !in answer) throw HubException(HubProblem.REFUSED)
            }
            val encoding = Wire.number(1, 3) + Wire.number(2, 6)
            ask(Wire.bytes(10, Wire.text(1, "atvremote") + Wire.text(2, "Ultron")), 11)
            ask(Wire.bytes(20, Wire.bytes(1, encoding) + Wire.number(3, 1)), 20)
            ask(Wire.bytes(30, Wire.bytes(1, encoding) + Wire.number(2, 1)), 31)
            waits(TvWait.CODE)
            ask(Wire.bytes(40, Wire.bytes(1, secret(own, trust, code()))), 41)
        }
        store.keep(tv.key, "paired"); store.keep("${tv.key}_print", trust.print)
        return try { connect(tv) { _, now -> tv.copy(name = now.model.ifBlank { tv.name }) } } catch (_: HubException) { tv }
    }

    /** Proves that both sides see the same keys and the same code. The first two signs of the code let us notice a typing mistake. */
    private fun secret(own: Identity, trust: KnownTv, typed: String): ByteArray {
        val code = typed.trim().filterNot { it == ' ' || it == '-' }
        if (!code.matches(Regex("[0-9a-fA-F]{6}"))) throw HubException(HubProblem.WRONG_CODE)
        val signs = code.chunked(2).map { it.toInt(16).toByte() }
        return MessageDigest.getInstance("SHA-256").run {
            for (certificate in listOf(own.certificate, trust.certificate)) {
                val key = certificate?.publicKey as? RSAPublicKey ?: throw HubException(HubProblem.REFUSED)
                for (number in listOf(key.modulus, key.publicExponent)) update(number.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it })
            }
            update(signs[1]); update(signs[2]); digest()
        }.also { if (it[0] != signs[0]) throw HubException(HubProblem.WRONG_CODE) }
    }

    private class Now(var on: Boolean? = null, var level: Int = 0, var most: Int = 0, var muted: Boolean? = null, var model: String = "", var features: Int = 0)

    private suspend fun <T> connect(tv: Tv, block: suspend (Remote, Now) -> T): T {
        val own = identity()
        val print = store.secret("${tv.key}_print")
        if (own == null || print == null) throw HubException(HubProblem.PAIR_AGAIN)
        return wire.line(tv.host, ports.android, own, KnownTv(print)) { line ->
            val remote = Remote(line)
            // The TV asks what we can do, then tells what is going on. The volume comes last, and not from every TV.
            remote.hear(3_000) { it.on != null && it.most > 0 }
            if (remote.now.on == null) throw HubException(HubProblem.UNREACHABLE)
            block(remote, remote.now)
        }
    }

    private class Remote(private val line: TvLine) {
        val now = Now()

        fun hear(millis: Long, enough: (Now) -> Boolean = { false }) {
            val end = System.nanoTime() + millis * 1_000_000
            while (!enough(now)) {
                // Once the TV said whether it is on, the rest gets only a moment.
                val left = ((end - System.nanoTime()) / 1_000_000).toInt().let { if (now.on != null) minOf(it, 700) else it }
                if (left <= 0) return
                take(Wire.read(line.hear(left) ?: return) ?: continue)
            }
        }

        private fun take(message: Map<Int, Any>) {
            fun part(field: Int) = (message[field] as? ByteArray)?.let(Wire::read)
            part(1)?.let { configure ->
                now.features = USED and (configure[1] as? Int ?: 0)
                now.model = (configure[2] as? ByteArray)?.let(Wire::read)?.let { listOf(it[2], it[1]).joinToString(" ") { name -> (name as? ByteArray)?.decodeToString().orEmpty() }.trim() }.orEmpty()
                line.say(Wire.bytes(1, Wire.number(1, now.features) + Wire.bytes(2, Wire.number(3, 1) + Wire.text(4, "1") + Wire.text(5, "atvremote") + Wire.text(6, "1.0.0"))))
            }
            if (2 in message) line.say(Wire.bytes(2, Wire.number(1, now.features)))
            part(8)?.let { line.say(Wire.bytes(9, Wire.number(1, it[1] as? Int ?: 0))) }
            part(40)?.let { now.on = it[1] == 1 }
            part(50)?.let { now.most = it[6] as? Int ?: 0; now.level = it[7] as? Int ?: 0; now.muted = it[8] == 1 }
        }

        fun press(key: Int) = line.say(Wire.bytes(10, Wire.number(1, key) + Wire.number(2, 3)))
        fun open(app: String) = line.say(Wire.bytes(90, Wire.text(1, "market://launch?id=$app")))
    }

    override suspend fun read(tv: Tv): HubDevice = connect(tv) { _, now ->
        device(tv, now.on, COMMON + Feature.PLAY + if (now.most > 0) setOf(Feature.VOLUME) else emptySet(), buildMap {
            if (now.most > 0) put(Feature.VOLUME, (now.level * 100.0 / now.most).roundToInt().toString())
            now.muted?.let { put(Feature.MUTE, if (it) "on" else "off") }
        })
    }

    override suspend fun run(tv: Tv, order: Order) = connect(tv) { remote, now ->
        when (order.feature) {
            // This key only switches between on and off.
            Feature.POWER -> if (now.on != (order.value != "off")) remote.press(26)
            Feature.VOLUME -> {
                if (now.most <= 0) throw HubException(HubProblem.UNSUPPORTED)
                // There is no "set the volume to", so the keys are pressed as often as needed.
                val steps = (order.value.toInt() * now.most / 100.0).roundToInt() - now.level
                repeat(abs(steps).coerceAtMost(100)) { remote.press(if (steps > 0) 24 else 25); delay(40) }
            }
            Feature.STEP -> repeat(3) { remote.press(if (order.value == "up") 24 else 25); delay(40) }
            Feature.MUTE -> if (now.muted == null || now.muted != (order.value == "on")) remote.press(164)
            Feature.CHANNEL -> when (order.value) { "up" -> remote.press(166); "down" -> remote.press(167); else -> { order.value.forEach { remote.press(7 + it.digitToInt()); delay(150) }; remote.press(23) } }
            Feature.PLAY -> remote.press(when (order.value) { "play" -> 126; "pause" -> 127; else -> 87 })
            Feature.APP -> remote.open(TvApp.valueOf(order.value).google)
            else -> throw HubException(HubProblem.UNSUPPORTED)
        }
        // Stays for a moment, so that the TV takes the last key before the line closes.
        remote.hear(500)
    }

    private companion object {
        val HEAD = Wire.number(1, 2) + Wire.number(2, 200)
        /** Answering "are you there", keys, power, volume and opening apps. */
        const val USED = 1 or 2 or 32 or 64 or 512
    }
}
