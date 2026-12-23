package app.ultron.assistant.core.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The widest way: Home Assistant already speaks to a very large number of brands. Uses its official REST and WebSocket APIs. */
@Singleton
class HomeAssistant @Inject constructor(private val net: HomeNet, private val store: HubStore) : HubRoute {
    override val source = HubSource.HOME_ASSISTANT
    private val signingIn = Mutex()
    private var access: String? = null
    private var accessUntil = 0L

    override fun connected() = store.now.homeAssistant != null
    private fun base() = store.now.homeAssistant ?: throw HubException(HubProblem.SIGN_IN)

    /** [code] comes from Home Assistant's own sign-in page. Ultron never sees the password. */
    suspend fun connect(address: String, client: String, code: String) {
        val reply = net.http("$address/auth/token", body = form("grant_type" to "authorization_code", "code" to code, "client_id" to client), type = FORM)
        if (reply.code != 200) throw HubException(HubProblem.SIGN_IN)
        val json = JSONObject(reply.text)
        store.keep(CLIENT, client)
        store.keep(REFRESH, json.getString("refresh_token"))
        remember(json)
        store.change { it.copy(homeAssistant = address) }
    }

    suspend fun disconnect() {
        val address = store.now.homeAssistant
        val token = store.secret(REFRESH)
        store.keep(REFRESH, null)
        store.keep(CLIENT, null)
        access = null
        store.change { it.copy(homeAssistant = null) }
        // Also tells the server that the token is over. If it is not reachable, the token is at least gone from the phone.
        if (address != null && token != null) runCatching { net.http("$address/auth/revoke", body = form("token" to token), type = FORM) }.onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it }
    }

    private fun remember(json: JSONObject) {
        access = json.getString("access_token")
        accessUntil = System.currentTimeMillis() + json.optLong("expires_in", 1_800) * 1_000 - 60_000
    }

    private suspend fun token(fresh: Boolean = false): String = signingIn.withLock {
        access?.takeIf { !fresh && System.currentTimeMillis() < accessUntil }?.let { return it }
        val refresh = store.secret(REFRESH) ?: throw HubException(HubProblem.SIGN_IN)
        val reply = net.http("${base()}/auth/token", body = form("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to store.secret(CLIENT).orEmpty()), type = FORM)
        if (reply.code in 400..403) throw HubException(HubProblem.SIGN_IN)
        if (reply.code != 200) throw HubException(HubProblem.UNREACHABLE)
        remember(JSONObject(reply.text))
        checkNotNull(access)
    }

    private suspend fun call(path: String, body: String? = null): Reply {
        var reply = net.http(base() + path, token(), body)
        if (reply.code == 401) reply = net.http(base() + path, token(fresh = true), body)
        return when (reply.code) {
            in 200..299 -> reply
            401 -> throw HubException(HubProblem.SIGN_IN)
            in 400..499 -> throw HubException(HubProblem.REFUSED)
            else -> throw HubException(HubProblem.UNREACHABLE)
        }
    }

    override suspend fun devices(): List<HubDevice> {
        val (states, areas, devices, entities, services) = net.ask(
            base(), token(), listOf("get_states", "config/area_registry/list", "config/device_registry/list", "config/entity_registry/list", "get_services"),
        )
        if (states !is JSONArray) throw HubException(HubProblem.REFUSED)
        return read(states, areas as? JSONArray, devices as? JSONArray, entities as? JSONArray, services as? JSONObject)
    }

    override suspend fun picture(device: HubDevice) = call("/api/camera_proxy/${device.address}").body

    override suspend fun run(device: HubDevice, order: Order) {
        val domain = device.address.substringBefore('.')
        val data = JSONObject().put("entity_id", device.address)
        val number = order.value.toDoubleOrNull()
        val service = when (order.feature) {
            Feature.POWER -> if (order.value == "on") "turn_on" else "turn_off"
            Feature.BRIGHTNESS -> "turn_on".also { data.put("brightness_pct", number) }
            Feature.COLOR -> "turn_on".also { data.put("rgb_color", JSONArray(rgb(order.value))) }
            Feature.TEMPERATURE -> "set_temperature".also { data.put("temperature", number) }
            Feature.MODE -> if (domain == "fan") "set_percentage".also { data.put("percentage", number) } else "set_hvac_mode".also { data.put("hvac_mode", order.value) }
            Feature.OPEN -> "${order.value}_$domain"
            Feature.POSITION -> "set_${domain}_position".also { data.put("position", number?.roundToInt()) }
            Feature.LOCK -> order.value
            Feature.ARM -> if (order.value == "disarm") "alarm_disarm" else "alarm_arm_away"
            Feature.PRESS -> if (domain == "button" || domain == "input_button") "press" else "turn_on"
            Feature.VOLUME -> "volume_set".also { data.put("volume_level", (number ?: 0.0) / 100) }
            Feature.STEP -> "volume_${order.value}"
            Feature.MUTE -> "volume_mute".also { data.put("is_volume_muted", order.value == "on") }
            Feature.CHANNEL -> "play_media".also { data.put("media_content_type", "channel").put("media_content_id", order.value) }
            // Home Assistant lists the TV's apps as sources, with the names the TV gives them.
            Feature.APP -> "select_source".also { data.put("source", device.options.find { it.lowercase().startsWith(TvApp.valueOf(order.value).lg) } ?: throw HubException(HubProblem.NO_APP)) }
            Feature.PLAY -> when (order.value) { "next" -> "media_next_track"; "pause" -> "media_pause"; else -> "media_play" }
            Feature.CLEAN -> when (order.value) { "dock" -> "return_to_base"; "pause" -> "pause"; else -> "start" }
            Feature.OPTION -> "select_option".also { data.put("option", order.value) }
            Feature.PICTURE -> throw HubException(HubProblem.UNSUPPORTED)
        }
        call("/api/services/$domain/$service", data.toString())
    }

    companion object {
        private const val REFRESH = "ha_refresh"
        private const val CLIENT = "ha_client"
        private const val FORM = "application/x-www-form-urlencoded"
        private fun form(vararg values: Pair<String, String>) = values.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        internal fun rgb(value: String) = value.removePrefix("#").chunked(2).map { it.toInt(16) }

        private val STATES = mapOf(
            "on" to LocalizedText("דולק", "On"), "off" to LocalizedText("כבוי", "Off"), "open" to LocalizedText("פתוח", "Open"), "closed" to LocalizedText("סגור", "Closed"),
            "opening" to LocalizedText("נפתח", "Opening"), "closing" to LocalizedText("נסגר", "Closing"), "locked" to LocalizedText("נעול", "Locked"), "unlocked" to LocalizedText("לא נעול", "Unlocked"),
            "jammed" to LocalizedText("תקוע", "Jammed"), "playing" to LocalizedText("מנגן", "Playing"), "paused" to LocalizedText("מושהה", "Paused"), "idle" to LocalizedText("ממתין", "Idle"),
            "standby" to LocalizedText("בהמתנה", "Standby"), "cool" to LocalizedText("קירור", "Cooling"), "heat" to LocalizedText("חימום", "Heating"), "auto" to LocalizedText("אוטומטי", "Automatic"),
            "heat_cool" to LocalizedText("חימום וקירור", "Heating and cooling"), "dry" to LocalizedText("ייבוש", "Drying"), "fan_only" to LocalizedText("מאוורר", "Fan only"),
            "cleaning" to LocalizedText("מנקה", "Cleaning"), "docked" to LocalizedText("בתחנה", "Docked"), "returning" to LocalizedText("חוזר לתחנה", "Returning"), "error" to LocalizedText("תקלה", "Error"),
            "disarmed" to LocalizedText("לא דרוכה", "Disarmed"), "armed_away" to LocalizedText("דרוכה", "Armed"), "armed_home" to LocalizedText("דרוכה, מצב בית", "Armed, home"),
            "armed_night" to LocalizedText("דרוכה, מצב לילה", "Armed, night"), "triggered" to LocalizedText("האזעקה פועלת!", "Alarm triggered!"), "home" to LocalizedText("בבית", "Home"), "not_home" to LocalizedText("לא בבית", "Away"),
            "unavailable" to LocalizedText("לא זמין", "Unavailable"), "unknown" to LocalizedText("לא ידוע", "Unknown"),
        )
        fun word(state: String) = STATES[state] ?: LocalizedText(state, state)

        /** For a sensor that is only on or off, the words depend on what it measures. */
        private fun binary(kind: String, on: Boolean): LocalizedText? = when (kind) {
            "door", "window", "opening", "garage_door" -> if (on) STATES["open"] else STATES["closed"]
            "motion", "occupancy", "presence" -> if (on) LocalizedText("יש תנועה", "Motion") else LocalizedText("אין תנועה", "Clear")
            "moisture" -> if (on) LocalizedText("רטוב", "Wet") else LocalizedText("יבש", "Dry")
            "smoke", "gas" -> if (on) LocalizedText("זוהה!", "Detected!") else LocalizedText("תקין", "Clear")
            else -> null
        }

        internal fun read(states: JSONArray, areas: JSONArray?, devices: JSONArray?, entities: JSONArray?, services: JSONObject?): List<HubDevice> {
            val rooms = areas.items().associate { it.getString("area_id") to it.optString("name") }
            val roomOfDevice = devices.items().associate { it.getString("id") to it.optString("area_id") }
            val registry = entities.items().associateBy { it.getString("entity_id") }
            return states.items().map { state ->
                val about = registry[state.getString("entity_id")]
                val room = about?.optString("area_id")?.let(rooms::get) ?: about?.optString("device_id")?.let(roomOfDevice::get)?.let(rooms::get)
                val technical = listOf("entity_category", "hidden_by").any { key -> about?.isNull(key) == false && about.optString(key).isNotEmpty() }
                device(state, room, technical, services)
            }
        }

        private fun device(state: JSONObject, room: String?, technical: Boolean, services: JSONObject?): HubDevice {
            val id = state.getString("entity_id")
            val domain = id.substringBefore('.')
            val now = state.optString("state")
            val more = state.optJSONObject("attributes") ?: JSONObject()
            val sort = more.optString("device_class")
            val can = more.optInt("supported_features")
            val gone = now == "unavailable"
            val on = when {
                gone || now == "unknown" -> null
                domain in SWITCHED || now == "on" || now == "off" -> now == "on"
                domain == "climate" || domain == "water_heater" -> now != "off"
                domain == "media_player" -> now !in setOf("off", "standby")
                else -> null
            }
            val features = mutableSetOf<Feature>()
            val values = mutableMapOf<Feature, String>()
            var options = emptyList<String>()
            var limit: LocalizedText? = null
            fun list(name: String) = more.optJSONArray(name)?.let { all -> (0 until all.length()).map(all::getString) }.orEmpty()
            val kind = when (domain) {
                "light" -> {
                    features += Feature.POWER
                    val modes = list("supported_color_modes")
                    if (modes.any { it != "onoff" }) features += Feature.BRIGHTNESS
                    if (modes.any { it in setOf("hs", "xy", "rgb", "rgbw", "rgbww") }) features += Feature.COLOR
                    more.optInt("brightness", -1).takeIf { it >= 0 }?.let { values[Feature.BRIGHTNESS] = (it / 2.55).roundToInt().toString() }
                    DeviceKind.LIGHT
                }
                "switch", "input_boolean", "humidifier", "siren", "automation", "remote" -> { features += Feature.POWER; if (BOILER.containsMatchIn(more.optString("friendly_name"))) DeviceKind.BOILER else if (domain == "switch") DeviceKind.PLUG else DeviceKind.OTHER }
                "fan" -> { features += Feature.POWER; DeviceKind.FAN }
                "climate", "water_heater" -> {
                    features += Feature.TEMPERATURE
                    if (domain == "water_heater") features += Feature.POWER
                    options = list("hvac_modes")
                    if (options.isNotEmpty()) { features += Feature.MODE; values[Feature.MODE] = now }
                    if ("off" in options) features += Feature.POWER
                    more.optDouble("temperature").takeIf { !it.isNaN() }?.let { values[Feature.TEMPERATURE] = short(it) }
                    if (domain == "climate") DeviceKind.CLIMATE else DeviceKind.BOILER
                }
                "cover", "valve" -> {
                    features += Feature.OPEN
                    if (can and 4 != 0) features += Feature.POSITION
                    more.optInt("current_position", -1).takeIf { it >= 0 }?.let { values[Feature.POSITION] = it.toString() }
                    if (sort in setOf("garage", "gate", "door")) DeviceKind.GATE else if (domain == "cover") DeviceKind.COVER else DeviceKind.OTHER
                }
                "lock" -> { if (more.isNull("code_format")) features += Feature.LOCK else limit = CODE; DeviceKind.LOCK }
                "alarm_control_panel" -> { if (more.isNull("code_format")) features += Feature.ARM else limit = CODE; DeviceKind.ALARM }
                "media_player" -> {
                    if (can and (128 or 256) != 0) features += Feature.POWER
                    if (can and 4 != 0) features += Feature.VOLUME
                    if (can and (4 or 1024) != 0) features += Feature.STEP
                    if (can and 8 != 0) { features += Feature.MUTE; if (more.has("is_volume_muted")) values[Feature.MUTE] = if (more.optBoolean("is_volume_muted")) "on" else "off" }
                    if (can and 512 != 0 && sort == "tv") features += Feature.CHANNEL
                    if (can and 2048 != 0) { options = list("source_list"); features += Feature.APP }
                    if (can and (1 or 16384) != 0) features += Feature.PLAY
                    more.optDouble("volume_level").takeIf { !it.isNaN() }?.let { values[Feature.VOLUME] = (it * 100).roundToInt().toString() }
                    DeviceKind.TV
                }
                "vacuum", "lawn_mower" -> { if (domain == "vacuum") features += Feature.CLEAN; DeviceKind.VACUUM }
                "camera" -> { features += Feature.PICTURE; DeviceKind.CAMERA }
                "scene", "script", "button", "input_button" -> { features += Feature.PRESS; DeviceKind.SCENE }
                "select", "input_select" -> { options = list("options"); features += Feature.OPTION; values[Feature.OPTION] = now; DeviceKind.OTHER }
                "sensor", "binary_sensor", "weather", "sun", "person", "device_tracker", "zone" -> DeviceKind.SENSOR
                else -> {
                    // A type that did not exist when this was written still gets an on and off switch, if its server has one.
                    val known = services?.optJSONObject(domain)
                    if (known?.has("turn_on") == true && known.has("turn_off")) features += Feature.POWER
                    DeviceKind.OTHER
                }
            }
            val unit = more.optString("unit_of_measurement")
            val status = when {
                gone -> word(now)
                domain == "binary_sensor" -> binary(sort, now == "on") ?: word(now)
                domain in setOf("scene", "script", "button", "input_button") -> LocalizedText("אפשר להפעיל", "Can be run")
                unit.isNotEmpty() -> LocalizedText("$now $unit", "$now $unit")
                else -> word(now)
            }
            val facts = buildList {
                more.optDouble("current_temperature").takeIf { !it.isNaN() }?.let { add(LocalizedText("עכשיו ${short(it)}°", "Now ${short(it)}°")) }
                more.optInt("battery_level", -1).takeIf { it >= 0 }?.let { add(LocalizedText("סוללה $it%", "Battery $it%")) }
                more.optString("media_title").takeIf { it.isNotEmpty() }?.let { add(LocalizedText(it, it)) }
            }
            return HubDevice(
                HubSource.HOME_ASSISTANT, id, more.optString("friendly_name").ifEmpty { id }, kind, room?.ifEmpty { null }, on, status,
                if (gone) emptySet() else features, values, options, facts, !gone, technical || domain in setOf("zone", "sun", "automation", "update", "event", "tts", "stt", "conversation"), limit,
            )
        }

        private fun short(value: Double) = if (value % 1 == 0.0) value.toInt().toString() else value.toString()
        private val SWITCHED = setOf("light", "switch", "fan", "input_boolean", "humidifier", "siren", "automation")
        private val BOILER = Regex("boiler|water heater|דוד|בוילר", RegexOption.IGNORE_CASE)
        private val CODE = LocalizedText("צריך קוד, ואולטרון לא מטפל בקודים. אפשר להשתמש באפליקציה של Home Assistant.", "It needs a code, and Ultron does not handle codes. Use the Home Assistant app.")
    }
}

/**
 * Opens Home Assistant's own sign-in page in the browser and waits for its answer on this phone only.
 * Home Assistant accepts an address on the same machine as the app's identity, so no registration is needed.
 */
class HomeAssistantSignIn @Inject constructor(@param:ApplicationContext private val context: Context, private val route: HomeAssistant, private val net: HomeNet) {
    suspend fun start(typed: String): Unit = withContext(Dispatchers.IO) {
        val address = clean(typed) ?: throw HubException(HubProblem.UNREACHABLE)
        // Checks that something answers there before the browser opens.
        net.http("$address/manifest.json")
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 1_000
            val client = "http://127.0.0.1:${server.localPort}/"
            val secret = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            val page = Uri.parse("$address/auth/authorize").buildUpon().appendQueryParameter("client_id", client).appendQueryParameter("redirect_uri", client).appendQueryParameter("state", secret).build()
            if (!context.launch(Intent(Intent.ACTION_VIEW, page))) throw HubException(HubProblem.UNREACHABLE)
            route.connect(address, client, waitForCode(server, secret))
        }
    }

    private suspend fun waitForCode(server: ServerSocket, secret: String): String = withContext(Dispatchers.IO) {
        val end = System.currentTimeMillis() + 5 * 60_000
        while (System.currentTimeMillis() < end) {
            ensureActive()
            val code = try {
                server.accept().use { visitor ->
                    visitor.soTimeout = 3_000
                    val line = visitor.getInputStream().bufferedReader().readLine().orEmpty()
                    val uri = Uri.parse("http://127.0.0.1" + line.split(' ').getOrElse(1) { "/" })
                    // Another app on the phone could knock here too. Only the page we opened knows the secret.
                    val good = uri.getQueryParameter("code")?.takeIf { uri.getQueryParameter("state") == secret }
                    val text = if (good != null) "Connected. Go back to Ultron. / מחובר. אפשר לחזור לאולטרון." else "Ultron"
                    val body = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><body style='background:#0B0709;color:#eee;font:20px sans-serif;padding:3em'>$text"
                    visitor.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray())
                    good
                }
            } catch (_: SocketTimeoutException) { null } catch (_: java.io.IOException) { null }
            if (code != null) return@withContext code
        }
        throw HubException(HubProblem.SIGN_IN)
    }

    companion object {
        /** "192.168.1.5" is enough. The usual port is added. */
        fun clean(typed: String): String? {
            val text = typed.trim().trimEnd('/')
            val full = if ("://" in text) text else "http://" + text + if (Regex(""":\d+$""").containsMatchIn(text)) "" else ":8123"
            return full.takeIf(::allowedAddress)
        }
    }
}
