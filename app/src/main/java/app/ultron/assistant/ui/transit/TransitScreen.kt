package app.ultron.assistant.ui.transit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.PendingChoice
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.transit.LeaveAlerts
import app.ultron.assistant.core.transit.MyBus
import app.ultron.assistant.core.transit.RideAlarm
import app.ultron.assistant.core.transit.TimetableStore
import app.ultron.assistant.core.transit.TransitProblem
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TransitAnswer(val busy: Boolean = false, val text: LocalizedText? = null, val location: Boolean = false, val choice: PendingChoice? = null)

/** Every button here uses the same actions as the voice. */
@HiltViewModel
class TransitViewModel @Inject constructor(private val registry: ActionRegistry, private val store: TimetableStore, private val settings: SettingsStore, alerts: LeaveAlerts, ride: RideAlarm) : ViewModel() {
    val answer = MutableStateFlow(TransitAnswer())
    val saved = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val leave = alerts.alert
    val riding = ride.state
    val info = store.info

    private fun show(result: ActionResult) {
        answer.value = when (result) {
            is ActionResult.Done -> TransitAnswer(text = result.message)
            is ActionResult.Failed -> TransitAnswer(text = result.reason)
            is ActionResult.NotUnderstood -> TransitAnswer(text = result.reason)
            is ActionResult.ChoiceRequired -> TransitAnswer(text = result.pending.question, choice = result.pending)
            is ActionResult.PermissionsMissing -> TransitAnswer(location = true)
            else -> TransitAnswer()
        }
    }
    fun run(action: String, arguments: Map<String, Any> = emptyMap()) = viewModelScope.launch { answer.value = TransitAnswer(busy = true); show(registry.run(action, arguments, byUser = true)) }
    fun choose(pending: PendingChoice, choice: Choice) = viewModelScope.launch { answer.value = TransitAnswer(busy = true); show(registry.choose(pending, choice)) }
    fun change(edit: (UltronSettings) -> UltronSettings) = viewModelScope.launch { settings.update(edit) }
    fun refresh() = viewModelScope.launch {
        answer.value = TransitAnswer(busy = true)
        answer.value = try { store.table(refresh = true); TransitAnswer() } catch (problem: TransitProblem) { TransitAnswer(text = problem.text) }
    }
}

@Composable
fun TransitScreen(onBack: () -> Unit, viewModel: TransitViewModel = hiltViewModel()) {
    val answer by viewModel.answer.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val leave by viewModel.leave.collectAsStateWithLifecycle()
    val riding by viewModel.riding.collectAsStateWithLifecycle()
    val info by viewModel.info.collectAsStateWithLifecycle()
    val language = screenLanguage()
    val clock = DateTimeFormatter.ofPattern("HH:mm")
    var line by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    val ready = saved.transit && !answer.busy

    Page(R.string.transit_title, onBack) {
        riding?.let { ride ->
            Panel {
                SectionTitle(R.string.transit_riding)
                Text(ride.stop.inLanguage(language))
                Text(ride.meters?.let { stringResource(R.string.ride_meters, if (it < 1_000) stringResource(R.string.ride_m, it) else stringResource(R.string.ride_km, it / 1_000f)) } ?: stringResource(R.string.transit_searching))
                Hint(stringResource(R.string.ride_can_miss))
                BigButton(R.string.ring_stop) { viewModel.run("ride_alarm_cancel") }
            }
        }
        leave?.let { alert ->
            Panel {
                SectionTitle(R.string.transit_leave)
                Text(stringResource(R.string.transit_leave_at, alert.told.format(clock), alert.title.inLanguage(language)))
                Hint(stringResource(R.string.transit_leave_note))
                BigButton(R.string.transit_cancel) { viewModel.run("leave_alert_cancel") }
            }
        }
        if (answer.busy || answer.text != null || answer.location) Panel {
            Text(when { answer.busy -> stringResource(R.string.transit_busy); answer.location -> stringResource(R.string.transit_location); else -> answer.text!!.inLanguage(language) })
            answer.choice?.let { pending -> pending.options.forEach { option -> OutlinedButton({ viewModel.choose(pending, option) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(option.label.inLanguage(language)) } } }
        }
        Panel {
            Text(stringResource(R.string.transit_what))
            if (!saved.transit) Hint(stringResource(R.string.transit_off))
            BigButton(R.string.transit_near, enabled = ready) { viewModel.run("bus_next") }
            MyBus.of(saved.myBus)?.let { bus ->
                Hint(stringResource(R.string.transit_my, bus.line, bus.towards))
                BigButton(R.string.transit_my_when, enabled = ready) { viewModel.run("my_bus") }
                BigButton(R.string.transit_my_leave, enabled = ready) { viewModel.run("leave_alert", mapOf("line" to "my")) }
            }
            OutlinedTextField(line, { line = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.transit_line)) }, singleLine = true)
            BigButton(R.string.transit_line_when, enabled = ready && line.isNotBlank()) { viewModel.run("bus_next", mapOf("line" to line)) }
            BigButton(R.string.transit_my_save, enabled = ready && line.isNotBlank()) { viewModel.run("my_bus_save", mapOf("line" to line)) }
        }
        Panel {
            SectionTitle(R.string.transit_trip)
            OutlinedTextField(goal, { goal = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.transit_to)) }, singleLine = true)
            BigButton(R.string.transit_plan, enabled = ready && goal.isNotBlank()) { viewModel.run("trip_plan", mapOf("to" to goal)) }
            BigButton(R.string.transit_trip_leave, enabled = ready && goal.isNotBlank()) { viewModel.run("leave_alert", mapOf("to" to goal)) }
            BigButton(R.string.transit_wake, enabled = ready && goal.isNotBlank()) { viewModel.run("ride_alarm", mapOf("stop" to goal)) }
            BigButton(R.string.transit_maps, enabled = goal.isNotBlank()) { viewModel.run("directions_mode", mapOf("place" to goal, "mode" to "transit")) }
            Hint(stringResource(R.string.transit_trip_note))
        }
        Panel {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(stringResource(R.string.transit_spare, saved.transitSpare), Modifier.weight(1f))
                OutlinedButton({ viewModel.change { it.copy(transitSpare = (it.transitSpare - 1).coerceAtLeast(0)) } }, enabled = saved.transitSpare > 0) { Text("−") }
                OutlinedButton({ viewModel.change { it.copy(transitSpare = (it.transitSpare + 1).coerceAtMost(30)) } }, enabled = saved.transitSpare < 30) { Text("+") }
            }
            SwitchRow(R.string.transit_live, R.string.transit_live_note, saved.transitLive) { on -> viewModel.change { it.copy(transitLive = on) } }
            info?.let { Hint(stringResource(R.string.transit_table, it.from.format(DATE), it.until.format(DATE))) }
            BigButton(R.string.transit_refresh, enabled = ready) { viewModel.refresh() }
            Hint(stringResource(R.string.transit_sources))
        }
    }
}

private val DATE = DateTimeFormatter.ofPattern("d.M.yyyy")
