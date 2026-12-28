package app.ultron.assistant.core.hub

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.di.MainScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class HubState(
    val devices: Map<HubSource, List<HubDevice>> = emptyMap(), val problems: Map<HubSource, HubProblem> = emptyMap(), val loading: Boolean = false, val time: Long = 0,
) { val all get() = devices.values.flatten() }

/** [CONFIRMED]: the device itself reported the new state. [SENT]: it accepted the command, but did not report it yet. */
enum class Outcome { CONFIRMED, SENT }

/** [group] is true for "the living room lights", where all of them are meant. */
data class Match(val devices: List<HubDevice>, val group: Boolean)

data class SceneReport(val done: List<String>, val failed: List<Pair<String, HubProblem>>, val skipped: List<String>)

/** One place for all smart devices, whatever the brand. */
@Singleton
class SmartHub @Inject constructor(
    private val store: HubStore, private val homeAssistant: HomeAssistant, private val switcher: Switcher, private val shelly: Shelly, private val wled: Wled, private val tvs: TvRoute, private val demo: DemoHome, private val net: HomeNet,
    @param:MainScope private val scope: CoroutineScope,
) {
    private val routes: List<HubRoute> = listOf(homeAssistant, switcher, shelly, wled, tvs, demo)
    private val mutable = MutableStateFlow(HubState())
    val state: StateFlow<HubState> = mutable
    val config get() = store.config
    private val reading = Mutex()

    fun anyConnected() = routes.any { it.connected() }
    fun nameOf(device: HubDevice) = store.now.nicknames[device.key] ?: device.name
    fun refreshSoon() { scope.launch { refresh() } }

    suspend fun refresh() = reading.withLock {
        mutable.update { state -> state.copy(loading = true, devices = state.devices.filterKeys { source -> routes.any { it.source == source && it.connected() } }, problems = emptyMap()) }
        try {
            coroutineScope { routes.filter { it.connected() }.map { async { read(it) } }.awaitAll() }
        } finally {
            mutable.update { it.copy(loading = false, time = System.currentTimeMillis()) }
        }
    }

    private suspend fun read(route: HubRoute) {
        try {
            val found = route.devices()
            mutable.update { it.copy(devices = it.devices + (route.source to found), problems = it.problems - route.source) }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (error: Exception) {
            // One device with a strange answer must not stop the others from being read.
            val problem = error as? HubException ?: HubException(HubProblem.REFUSED)
            // The old state may be wrong now. Every device says so, instead of showing an old "on" or "off".
            mutable.update { state ->
                val stale = state.devices[route.source].orEmpty().map { it.copy(on = null, status = LocalizedText("לא זמין", "Unavailable"), features = emptySet(), reachable = false) }
                state.copy(devices = state.devices + (route.source to stale), problems = state.problems + (route.source to problem.problem))
            }
        }
    }

    /** The devices as they are now. A voice command does not use a list that is older than a minute. */
    suspend fun fresh(): List<HubDevice> {
        if (System.currentTimeMillis() - state.value.time > 60_000) refresh()
        return state.value.all
    }

    suspend fun run(device: HubDevice, order: Order): Outcome {
        if (!device.reachable) throw HubException(HubProblem.UNREACHABLE)
        if (order.feature !in device.features) throw HubException(HubProblem.UNSUPPORTED)
        val route = routes.first { it.source == device.source }
        route.run(device, order)
        // Nobody reports these, so there is nothing to wait for.
        if (order.feature in SILENT || order.feature == Feature.MUTE && Feature.MUTE !in device.values) return Outcome.SENT
        repeat(3) { round ->
            delay(if (round == 0) 400 else 1_000)
            read(route)
            val now = state.value.devices[device.source]?.find { it.key == device.key }
            if (now != null && now.reachable && now.shows(order)) return Outcome.CONFIRMED
        }
        return Outcome.SENT
    }

    suspend fun picture(device: HubDevice): ByteArray? = routes.first { it.source == device.source }.picture(device)

    /** If one device fails, the others still run. A scene never opens a door or a gate, and never turns an alarm off. */
    suspend fun runScene(scene: HubScene): SceneReport = coroutineScope {
        val devices = fresh().associateBy { it.key }
        val steps = scene.steps.map { it to devices[it.device] }
        val (skipped, allowed) = steps.partition { (step, device) -> device != null && device.isSensitive(step.order) }
        val results = allowed.map { (step, device) ->
            async {
                if (device == null) return@async step.device.substringAfter(':') to HubProblem.UNREACHABLE
                nameOf(device) to try { run(device, step.order); null } catch (problem: HubException) { problem.problem }
            }
        }.awaitAll()
        SceneReport(results.filter { it.second == null }.map { it.first }, results.mapNotNull { (name, problem) -> problem?.let { name to it } }, skipped.mapNotNull { it.second?.let(::nameOf) })
    }

    private val AND = Regex("""\s+and\s+(?:the\s+)?|\s+ו(?:את )?(?=[א-ת]{2})""", RegexOption.IGNORE_CASE)

    /** Finds "living room lights", "האור בסלון", a nickname, or "all the lights". */
    suspend fun find(query: String, feature: Feature?): Match {
        val devices = fresh().filter { !it.minor && (feature == null || feature in it.features || !it.reachable) }
        fun names(device: HubDevice) = listOfNotNull(nameOf(device), device.name, device.room?.let { "$it ${device.name}" }, device.room?.let { "${device.name} $it" })
        val wanted = simple(query)
        devices.filter { device -> names(device).any { simple(it) == wanted } }.let { if (it.isNotEmpty()) return Match(it, false) }

        // "The TV and the lights": every part has to be found, and to leave no question.
        val parts = AND.split(query.trim()).filter { it.isNotBlank() }
        if (parts.size in 2..4) {
            // "האור בסלון ובמטבח": the light in the kitchen, and not everything in the kitchen.
            val thing = parts[0].substringBefore(" ב", "")
            // "The lights in the kitchen and the living room", unless the second part is a thing by itself.
            val things = Regex("""(.+?) in (?:the )?.+""", RegexOption.IGNORE_CASE).matchEntire(parts[0])?.groupValues?.get(1)
            val found = parts.mapIndexed { i, part ->
                if (i > 0 && thing.isNotEmpty() && part.startsWith("ב") && ' ' !in part) find("$thing $part", feature)
                else if (i > 0 && things != null) find("$things in the ${part.removePrefix("in ").removePrefix("the ")}", feature).takeIf { it.devices.isNotEmpty() } ?: find(part, feature)
                else find(part, feature)
            }
            if (found.all { it.group || it.devices.size == 1 } && found.none { it.devices.isEmpty() }) return Match(found.flatMap { it.devices }.distinctBy { it.key }, true)
        }

        val words = wanted.split(' ').filter { it.isNotEmpty() }
        for (kind in DeviceKind.entries) for ((many, sayings) in listOf(true to kind.many, false to kind.one)) for (saying in sayings.sortedByDescending { it.length }) {
            val spoken = saying.split(' ')
            val at = (0..words.size - spoken.size).firstOrNull { words.subList(it, it + spoken.size) == spoken } ?: continue
            val rest = (words.take(at) + words.drop(at + spoken.size)).filter { it !in FILL }
            val ofKind = devices.filter { it.kind == kind }
            if (ofKind.isEmpty()) continue
            if (rest.isEmpty()) return Match(ofKind, many)
            val place = rest.joinToString(" ")
            val room = ofKind.filter { device -> device.room?.let { sameRoom(place, it) } == true }
            if (room.isNotEmpty()) return Match(room, many || kind == DeviceKind.LIGHT)
        }
        return Match(NameMatcher.find(wanted, devices, ::names), false)
    }

    private fun sameRoom(said: String, room: String): Boolean {
        val name = simple(room)
        // "בסלון" is "in the living room" in one word.
        return listOf(said, said.removePrefix("ב"), said.removePrefix("של ")).any { it == name || NameMatcher.similarity(it, name) > 0.85 }
    }

    /** TVs answer to two different questions, so both are asked at once. */
    suspend fun search(): List<Found> = coroutineScope {
        val others = async { net.find().map { if (it.source == HubSource.TV) it.copy(address = "${TvBrand.GOOGLE.name}|${it.address.substringAfter("://").substringBefore(':')}") else it } }
        (tvs.find() + others.await()).distinctBy { it.source to it.address }
    }

    suspend fun addTv(brand: TvBrand, host: String, name: String?, waits: (TvWait) -> Unit, code: suspend () -> String) { tvs.pair(brand, host, name, waits, code); refresh() }
    suspend fun forgetTv(tv: Tv) { tvs.forget(tv); refresh() }

    /** Returns false when nothing of this brand answers at the address. */
    suspend fun addLocal(source: HubSource, typed: String): Boolean {
        val text = typed.trim().trimEnd('/')
        val address = (if ("://" in text) text else "http://$text").removeSuffix(":80").takeIf(::allowedAddress) ?: return false
        val route = if (source == HubSource.SHELLY) shelly else wled
        if (!route.check(address)) return false
        store.change { it.copy(local = (it.local + LocalDevice(source, address)).distinct()) }
        refresh()
        return true
    }

    fun change(change: (HubConfig) -> HubConfig) = store.change(change)

    suspend fun disconnect(source: HubSource) {
        if (source == HubSource.HOME_ASSISTANT) homeAssistant.disconnect()
        store.change { now ->
            when (source) {
                HubSource.SWITCHER -> now.copy(switcher = false)
                HubSource.DEMO -> now.copy(demo = false)
                else -> now.copy(local = now.local.filter { it.source != source })
            }
        }
        refresh()
    }

    private fun HubDevice.shows(order: Order): Boolean = when (order.feature) {
        Feature.POWER -> on == (order.value != "off")
        Feature.BRIGHTNESS, Feature.TEMPERATURE, Feature.VOLUME, Feature.POSITION -> {
            val now = values[order.feature]?.toDoubleOrNull()
            val wanted = order.value.toDoubleOrNull()
            now != null && wanted != null && abs(now - wanted) <= 1.5
        }
        Feature.MODE, Feature.OPTION, Feature.MUTE -> values[order.feature] == order.value
        Feature.LOCK -> status.english == if (order.value == "lock") "Locked" else "Unlocked"
        Feature.ARM -> if (order.value == "arm") status.english.startsWith("Armed") else status.english == "Disarmed"
        Feature.OPEN -> order.value != "stop" && (status.english == if (order.value == "open") "Open" else "Closed")
        else -> false
    }

    private fun simple(text: String) = text.lowercase().replace(Regex("""[^\p{L}\p{N} ]"""), "").trim().split(Regex("""\s+"""))
        .filter { it !in SKIP }.joinToString(" ") { word -> if (word.length > 3 && word[0] == 'ה') word.drop(1) else word }

    private companion object {
        val SILENT = setOf(Feature.STEP, Feature.CHANNEL, Feature.APP)
        val SKIP = setOf("the", "my", "את", "please", "בבקשה", "a", "an")
        val FILL = setOf("in", "at", "of", "all", "every", "כל", "של", "on")
    }
}
