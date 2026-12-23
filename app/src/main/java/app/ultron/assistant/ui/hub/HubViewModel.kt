package app.ultron.assistant.ui.hub

import kotlinx.coroutines.CompletableDeferred
import app.ultron.assistant.core.hub.TvWait
import app.ultron.assistant.core.hub.TvBrand
import app.ultron.assistant.core.hub.Tv
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.control.LinkOpener
import app.ultron.assistant.core.hub.Found
import app.ultron.assistant.core.hub.HomeAssistantSignIn
import app.ultron.assistant.core.hub.HubDevice
import app.ultron.assistant.core.hub.HubException
import app.ultron.assistant.core.hub.HubScene
import app.ultron.assistant.core.hub.HubSource
import app.ultron.assistant.core.hub.Order
import app.ultron.assistant.core.hub.Outcome
import app.ultron.assistant.core.hub.SceneReport
import app.ultron.assistant.core.hub.SmartHub
import app.ultron.assistant.core.permission.AppPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HubUi(
    /** Keys of devices that are working on a command. */
    val busy: Set<String> = emptySet(), val outcome: Map<String, Outcome> = emptyMap(), val problems: Map<String, LocalizedText> = emptyMap(),
    val searching: Boolean = false, val found: List<Found>? = null, val connecting: HubSource? = null, val connectProblem: Pair<HubSource, LocalizedText?>? = null,
    val picture: ByteArray? = null, val pictureFailed: Boolean = false, val scene: SceneReport? = null, val missingApp: Boolean = false,
    /** While a TV is being connected: what it waits for. */
    val tvWait: TvWait? = null,
)

@HiltViewModel
class HubViewModel @Inject constructor(private val hub: SmartHub, private val signIn: HomeAssistantSignIn, private val links: LinkOpener, private val phone: DeviceState) : ViewModel() {
    val state = hub.state
    val config = hub.config
    val ui = MutableStateFlow(HubUi())
    private var connecting: Job? = null

    fun name(device: HubDevice) = hub.nameOf(device)
    fun change(change: (app.ultron.assistant.core.hub.HubConfig) -> app.ultron.assistant.core.hub.HubConfig) = hub.change(change)
    fun allowed() = phone.isGranted(AppPermission.LOCAL_NETWORK)
    fun refresh() = hub.refreshSoon()

    /** The screen asks first when [HubDevice.isSensitive]. */
    fun run(device: HubDevice, order: Order) {
        if (device.key in ui.value.busy) return
        ui.update { it.copy(busy = it.busy + device.key, outcome = it.outcome - device.key, problems = it.problems - device.key) }
        viewModelScope.launch {
            try {
                val outcome = hub.run(device, order)
                ui.update { it.copy(outcome = it.outcome + (device.key to outcome)) }
            } catch (problem: HubException) {
                ui.update { it.copy(problems = it.problems + (device.key to problem.problem.text)) }
            } finally {
                ui.update { it.copy(busy = it.busy - device.key) }
            }
        }
    }

    fun picture(device: HubDevice) = viewModelScope.launch {
        val picture = try { hub.picture(device) } catch (_: HubException) { null }
        ui.update { it.copy(picture = picture, pictureFailed = picture == null) }
    }

    fun search() = viewModelScope.launch {
        ui.update { it.copy(searching = true, found = null) }
        val found = hub.search()
        ui.update { it.copy(searching = false, found = found) }
    }

    fun connect(source: HubSource, address: String) {
        connecting?.cancel()
        connecting = viewModelScope.launch {
            ui.update { it.copy(connecting = source, connectProblem = null) }
            try {
                if (source == HubSource.HOME_ASSISTANT) { signIn.start(address); hub.refresh() }
                else if (!hub.addLocal(source, address)) ui.update { it.copy(connectProblem = source to null) }
            } catch (problem: HubException) {
                ui.update { it.copy(connectProblem = source to problem.problem.text) }
            } finally {
                ui.update { it.copy(connecting = null) }
            }
        }
    }

    private var code: CompletableDeferred<String>? = null
    fun typed(value: String) { code?.complete(value) }

    fun connectTv(brand: TvBrand, host: String, name: String? = null) {
        connecting?.cancel()
        connecting = viewModelScope.launch {
            ui.update { it.copy(connecting = HubSource.TV, connectProblem = null, tvWait = null) }
            try {
                hub.addTv(brand, host, name, { wait -> ui.update { it.copy(tvWait = wait) } }) { CompletableDeferred<String>().also { code = it }.await() }
            } catch (problem: HubException) {
                ui.update { it.copy(connectProblem = HubSource.TV to problem.problem.text) }
            } finally {
                ui.update { it.copy(connecting = null, tvWait = null) }
            }
        }
    }

    fun forget(tv: Tv) = viewModelScope.launch { hub.forgetTv(tv) }

    fun switch(source: HubSource, on: Boolean) = viewModelScope.launch {
        if (!on) return@launch hub.disconnect(source)
        hub.change { if (source == HubSource.DEMO) it.copy(demo = true) else it.copy(switcher = true) }
        hub.refresh()
    }

    fun disconnect(source: HubSource) = viewModelScope.launch { hub.disconnect(source) }
    fun openApp(app: String) = ui.update { it.copy(missingApp = !links.open("", listOf(app))) }
    fun runScene(scene: HubScene) = viewModelScope.launch { ui.update { it.copy(scene = null) }; val report = hub.runScene(scene); ui.update { it.copy(scene = report) } }
}
