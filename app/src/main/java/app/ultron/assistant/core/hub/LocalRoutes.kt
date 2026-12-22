package app.ultron.assistant.core.hub

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.language.AppLanguage
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun watts(value: Double) = LocalizedText("${value.roundToInt()} ואט עכשיו", "${value.roundToInt()} W now")
internal fun energy(wattHours: Double) = "%.1f".format(java.util.Locale.US, wattHours / 1000).let { LocalizedText("$it קילוואט-שעה בסך הכול", "$it kWh in total") }

/** Devices with an open address on the home Wi-Fi. A device that does not answer stays on the list, marked as not available. */
abstract class LocalRoute(protected val net: HomeNet, private val store: HubStore) : HubRoute {
    override fun connected() = mine().isNotEmpty()
    private fun mine() = store.now.local.filter { it.source == source }.map { it.address }

    protected abstract suspend fun read(base: String): List<HubDevice>

    override suspend fun devices(): List<HubDevice> = coroutineScope {
        mine().map { base ->
            async {
                try { read(base) } catch (problem: HubException) { listOf(missing(base, problem.problem)) } catch (_: JSONException) { listOf(missing(base, HubProblem.REFUSED)) }
            }
        }.awaitAll().flatten()
    }

    private fun missing(base: String, problem: HubProblem) =
        HubDevice(source, base, "${source.label.english} ${base.substringAfter("://")}", DeviceKind.OTHER, status = LocalizedText("לא זמין", "Unavailable"), reachable = false, limit = problem.text)

    protected suspend fun json(address: String, body: String? = null): JSONObject {
        val reply = net.http(address, body = body)
        if (reply.code == 401) throw HubException(HubProblem.PASSWORD)
        if (reply.code !in 200..299) throw HubException(HubProblem.REFUSED)
        return JSONObject(reply.text)
    }

    /** True when the address really belongs to this brand. */
    suspend fun check(base: String): Boolean = runCatching { read(base).isNotEmpty() }.getOrDefault(false)
}

@Singleton
class Shelly @Inject constructor(net: HomeNet, store: HubStore) : LocalRoute(net, store) {
    override val source = HubSource.SHELLY

    override suspend fun read(base: String): List<HubDevice> {
        val about = json("$base/shelly")
        if (about.optBoolean("auth_en") || about.optBoolean("auth")) throw HubException(HubProblem.PASSWORD)
        return if (about.optInt("gen") >= 2) newer(base) else older(base)
    }

    private suspend fun newer(base: String): List<HubDevice> {
        val status = json("$base/rpc/Shelly.GetStatus")
        val names = json("$base/rpc/Shelly.GetConfig")
        val main = names.optJSONObject("sys")?.optJSONObject("device")?.let { text(it, "name") } ?: "Shelly"
        val parts = status.keys().asSequence().filter { it.substringBefore(':') in PARTS }.toList()
        return parts.map { part ->
            val now = status.getJSONObject(part)
            val name = names.optJSONObject(part)?.let { text(it, "name") } ?: if (parts.size == 1) main else "$main ${part.substringAfter(':').toInt() + 1}"
            val facts = buildList {
                if (now.has("apower")) add(watts(now.optDouble("apower")))
                now.optJSONObject("aenergy")?.let { add(energy(it.optDouble("total"))) }
            }
            when (part.substringBefore(':')) {
                "cover" -> cover(base, part, name, now.optString("state"), if (now.optBoolean("pos_control")) now.optInt("current_pos") else null, facts)
                "switch" -> now.optBoolean("output").let { on -> HubDevice(source, "$base|$part", name, DeviceKind.PLUG, on = on, status = onOff(on), features = setOf(Feature.POWER), facts = facts) }
                "temperature" -> reading(base, part, "$main °", "${now.opt("tC")} °C")
                "humidity" -> reading(base, part, "$main %", "${now.opt("rh")}%")
                else -> now.optBoolean("output").let { on ->
                    HubDevice(source, "$base|$part", name, DeviceKind.LIGHT, on = on, status = onOff(on), features = setOf(Feature.POWER, Feature.BRIGHTNESS) + if (now.has("rgb")) setOf(Feature.COLOR) else emptySet(),
                        values = mapOf(Feature.BRIGHTNESS to now.optDouble("brightness", 0.0).roundToInt().toString()), facts = facts)
                }
            }
        }
    }

    private suspend fun older(base: String): List<HubDevice> {
        val status = json("$base/status")
        val names = json("$base/settings")
        val main = text(names, "name") ?: "Shelly"
        fun name(list: String, i: Int, size: Int) = names.optJSONArray(list)?.optJSONObject(i)?.let { text(it, "name") } ?: if (size == 1) main else "$main ${i + 1}"
        val rollers = status.optJSONArray("rollers").items()
        val power = status.optJSONArray("meters").items()
        if (rollers.isNotEmpty()) return rollers.mapIndexed { i, now ->
            val state = when (now.optString("state")) { "open" -> "open"; "close" -> "closed"; else -> "stopped" }
            cover(base, "roller:$i", name("rollers", i, rollers.size), state, now.optInt("current_pos", -1).takeIf { it in 0..100 && now.optBoolean("positioning") }, emptyList())
        }
        fun all(list: String, part: String, kind: DeviceKind) = status.optJSONArray(list).items().let { found ->
            found.mapIndexed { i, now ->
                val on = now.optBoolean("ison")
                val dims = now.has("brightness")
                HubDevice(source, "$base|$part:$i", name(list, i, found.size), kind, on = on, status = onOff(on), features = if (dims) setOf(Feature.POWER, Feature.BRIGHTNESS) else setOf(Feature.POWER),
                    values = if (dims) mapOf(Feature.BRIGHTNESS to now.optInt("brightness").toString()) else emptyMap(), facts = power.getOrNull(i)?.let { listOf(watts(it.optDouble("power", 0.0))) }.orEmpty())
            }
        }
        return all("relays", "relay", DeviceKind.PLUG) + all("lights", "light", DeviceKind.LIGHT)
    }

    private fun text(from: JSONObject, name: String) = if (from.isNull(name)) null else from.optString(name).ifBlank { null }
    private fun reading(base: String, part: String, name: String, value: String) = HubDevice(source, "$base|$part", name, DeviceKind.SENSOR, status = LocalizedText(value, value))
    private fun cover(base: String, part: String, name: String, state: String, position: Int?, facts: List<LocalizedText>) = HubDevice(
        source, "$base|$part", name, DeviceKind.COVER, status = if (state == "stopped") position?.let { LocalizedText("פתוח $it%", "$it% open") } ?: LocalizedText("עצר באמצע", "Stopped") else HomeAssistant.word(state),
        features = setOf(Feature.OPEN) + if (position != null) setOf(Feature.POSITION) else emptySet(), values = position?.let { mapOf(Feature.POSITION to it.toString()) }.orEmpty(), facts = facts,
    )

    override suspend fun run(device: HubDevice, order: Order) {
        val (base, part) = device.address.split('|').also { if (it.size != 2) throw HubException(HubProblem.UNREACHABLE) }
        val (type, id) = part.split(':')
        val on = order.value == "on"
        val path = when (type) {
            "switch" -> "rpc/Switch.Set?id=$id&on=$on"
            "cover" -> when {
                order.feature == Feature.POSITION -> "rpc/Cover.GoToPosition?id=$id&pos=${order.value}"
                order.value == "open" -> "rpc/Cover.Open?id=$id"
                order.value == "close" -> "rpc/Cover.Close?id=$id"
                else -> "rpc/Cover.Stop?id=$id"
            }
            "relay" -> "relay/$id?turn=${order.value}"
            "roller" -> "roller/$id?go=" + if (order.feature == Feature.POSITION) "to_pos&roller_pos=${order.value}" else order.value
            else -> {
                val method = mapOf("light" to "Light", "rgb" to "RGB", "rgbw" to "RGBW", "cct" to "CCT").getValue(type)
                val older = device.address.contains("|light") && json("$base/shelly").optInt("gen") < 2
                when {
                    order.feature == Feature.BRIGHTNESS -> if (older) "light/$id?turn=on&brightness=${order.value}" else "rpc/$method.Set?id=$id&on=true&brightness=${order.value}"
                    order.feature == Feature.COLOR -> "rpc/$method.Set?id=$id&on=true&rgb=[${HomeAssistant.rgb(order.value).joinToString(",")}]"
                    older -> "light/$id?turn=${order.value}"
                    else -> "rpc/$method.Set?id=$id&on=$on"
                }
            }
        }
        val reply = net.http("$base/$path")
        if (reply.code == 401) throw HubException(HubProblem.PASSWORD)
        if (reply.code !in 200..299) throw HubException(HubProblem.REFUSED)
    }

    private companion object { val PARTS = setOf("switch", "cover", "light", "rgb", "rgbw", "cct", "temperature", "humidity") }
}

@Singleton
class Wled @Inject constructor(net: HomeNet, store: HubStore) : LocalRoute(net, store) {
    override val source = HubSource.WLED

    override suspend fun read(base: String): List<HubDevice> {
        val all = json("$base/json")
        val state = all.getJSONObject("state")
        val on = state.getBoolean("on")
        return listOf(HubDevice(
            source, base, all.getJSONObject("info").optString("name").ifBlank { "WLED" }, DeviceKind.LIGHT, on = on, status = onOff(on),
            features = setOf(Feature.POWER, Feature.BRIGHTNESS, Feature.COLOR), values = mapOf(Feature.BRIGHTNESS to (state.optInt("bri") / 2.55).roundToInt().toString()),
        ))
    }

    override suspend fun run(device: HubDevice, order: Order) {
        val body = when (order.feature) {
            Feature.POWER -> JSONObject().put("on", order.value == "on")
            Feature.BRIGHTNESS -> JSONObject().put("on", true).put("bri", (order.value.toDouble() * 2.55).roundToInt().coerceIn(1, 255))
            Feature.COLOR -> JSONObject().put("on", true).put("seg", JSONArray().put(JSONObject().put("fx", 0).put("col", JSONArray().put(JSONArray(HomeAssistant.rgb(order.value))))))
            else -> throw HubException(HubProblem.UNSUPPORTED)
        }
        json("${device.address}/json/state", body.toString())
    }
}

/** Made-up devices for trying the hub without hardware. They are labelled as a demo everywhere. */
@Singleton
class DemoHome @Inject constructor(private val store: HubStore) : HubRoute {
    override val source = HubSource.DEMO
    override fun connected() = store.now.demo
    private var changed = mapOf<String, HubDevice>()

    private fun start(hebrew: Boolean): List<HubDevice> {
        fun say(h: String, e: String) = if (hebrew) h else e
        val living = say("סלון", "Living room")
        val bedroom = say("חדר שינה", "Bedroom")
        val door = say("כניסה", "Entrance")
        fun make(id: String, name: String, kind: DeviceKind, room: String?, status: LocalizedText, features: Set<Feature>, on: Boolean? = null, values: Map<Feature, String> = emptyMap(), options: List<String> = emptyList(), facts: List<LocalizedText> = emptyList()) =
            HubDevice(source, id, name, kind, room, on, status, features, values, options, facts)
        return listOf(
            make("lamp", say("אור ראשי", "Main light"), DeviceKind.LIGHT, living, onOff(true), setOf(Feature.POWER, Feature.BRIGHTNESS, Feature.COLOR), true, mapOf(Feature.BRIGHTNESS to "80")),
            make("corner", say("מנורה פינתית", "Corner lamp"), DeviceKind.LIGHT, living, onOff(false), setOf(Feature.POWER), false),
            make("tv", say("טלוויזיה", "TV"), DeviceKind.TV, living, onOff(false), setOf(Feature.POWER, Feature.VOLUME, Feature.PLAY), false, mapOf(Feature.VOLUME to "30")),
            make("blind", say("תריס", "Blind"), DeviceKind.COVER, living, HomeAssistant.word("open"), setOf(Feature.OPEN, Feature.POSITION), values = mapOf(Feature.POSITION to "100")),
            make("ac", say("מזגן", "Air conditioner"), DeviceKind.CLIMATE, bedroom, HomeAssistant.word("cool"), setOf(Feature.POWER, Feature.TEMPERATURE, Feature.MODE), true, mapOf(Feature.TEMPERATURE to "24", Feature.MODE to "cool"), listOf("off", "cool", "heat", "fan_only"), listOf(LocalizedText("עכשיו 26°", "Now 26°"))),
            make("bed", say("אור במיטה", "Bed light"), DeviceKind.LIGHT, bedroom, onOff(false), setOf(Feature.POWER), false),
            make("broken", say("מנורה שלא עונה", "Lamp that never answers"), DeviceKind.LIGHT, bedroom, onOff(null), setOf(Feature.POWER)),
            make("boiler", say("דוד", "Water heater"), DeviceKind.BOILER, null, onOff(false), setOf(Feature.POWER), false, facts = listOf(watts(0.0))),
            make("lock", say("דלת הכניסה", "Front door"), DeviceKind.LOCK, door, HomeAssistant.word("locked"), setOf(Feature.LOCK)),
            make("alarm", say("אזעקה", "Alarm"), DeviceKind.ALARM, door, HomeAssistant.word("armed_away"), setOf(Feature.ARM)),
            make("window", say("חלון המטבח", "Kitchen window"), DeviceKind.SENSOR, say("מטבח", "Kitchen"), HomeAssistant.word("open"), emptySet()),
            make("strange", say("מכשיר מסוג חדש", "New kind of device"), DeviceKind.OTHER, null, LocalizedText("מצב 7", "Mode 7"), setOf(Feature.POWER)),
        )
    }

    override suspend fun devices() = start(AppLanguage.current() == AppLanguage.HEBREW).map { fresh -> changed[fresh.address]?.copy(name = fresh.name, room = fresh.room) ?: fresh }

    override suspend fun run(device: HubDevice, order: Order) {
        if (device.address == "broken") throw HubException(HubProblem.UNREACHABLE)
        val new = when (order.feature) {
            Feature.POWER -> (order.value != "off").let { on -> device.copy(on = on, status = onOff(on), facts = if (device.kind == DeviceKind.BOILER) listOf(watts(if (on) 2_400.0 else 0.0)) else device.facts) }
            Feature.BRIGHTNESS -> device.copy(on = true, status = onOff(true), values = device.values + (order.feature to order.value))
            Feature.OPEN -> if (order.value == "stop") device else device.copy(status = HomeAssistant.word(if (order.value == "open") "open" else "closed"), values = mapOf(Feature.POSITION to if (order.value == "open") "100" else "0"))
            Feature.LOCK -> device.copy(status = HomeAssistant.word("${order.value}ed"))
            Feature.ARM -> device.copy(status = HomeAssistant.word(if (order.value == "arm") "armed_away" else "disarmed"))
            Feature.MODE -> device.copy(on = order.value != "off", status = HomeAssistant.word(order.value), values = device.values + (order.feature to order.value))
            else -> device.copy(values = device.values + (order.feature to order.value))
        }
        changed = changed + (device.address to new)
    }
}
