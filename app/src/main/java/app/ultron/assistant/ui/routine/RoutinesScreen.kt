package app.ultron.assistant.ui.routine

import androidx.activity.compose.BackHandler
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Proactive
import app.ultron.assistant.core.routine.Routine
import app.ultron.assistant.core.routine.RoutineRun
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.routine.Trigger
import app.ultron.assistant.core.routine.TriggerKind
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.settings.AssistantViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat as JavaDateFormat
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Date
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class RoutinesViewModel @Inject constructor(private val routines: Routines, private val book: PlaceBook, private val finder: PlaceFinder, private val permissions: PermissionManager) : ViewModel() {
    val all = routines.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val runs = routines.runs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val places = book.places
    /** Null, or whether the last search for a location worked. */
    val placeFound = MutableStateFlow<Boolean?>(null)

    fun wrongLine(steps: String) = routines.wrongLine(steps.lines().filter { it.isNotBlank() })
    fun save(routine: Routine) = viewModelScope.launch { routines.save(routine) }
    fun enable(routine: Routine, on: Boolean) = viewModelScope.launch { routines.enable(routine, on) }
    fun delete(routine: Routine) = viewModelScope.launch { routines.delete(routine.id) }
    fun test(routine: Routine) = viewModelScope.launch { routines.run(routine) }
    fun savePlace(name: String) = viewModelScope.launch {
        placeFound.value = null
        val here = finder.precise()
        placeFound.value = here != null
        if (here != null) { book.save(Place(name.trim(), here.latitude, here.longitude)); routines.arm() }
    }
    fun deletePlace(name: String) { book.delete(name); viewModelScope.launch { routines.arm() } }
    fun placeAllowed() = permissions.isGranted(AppPermission.LOCATION_ALWAYS)
}

@Composable
fun RoutinesScreen(onBack: () -> Unit, openPermissions: () -> Unit, viewModel: RoutinesViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val runs by viewModel.runs.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Routine?>(null) }
    var deleting by remember { mutableStateOf<Routine?>(null) }
    // The system Back closes the editor, like its own arrow, instead of leaving the whole screen.
    editing?.let { BackHandler { editing = null }; return Editor(it, viewModel, openPermissions) { editing = null } }
    Page(R.string.routines, onBack) {
        Hint(stringResource(R.string.routines_how))
        BigButton(R.string.routine_new) { editing = Routine(name = "", trigger = Trigger(TriggerKind.TIME, LocalTime.of(7, 0)).toJson(), steps = "") }
        if (all.isEmpty()) Hint(stringResource(R.string.routines_none))
        all.forEach { routine -> RoutinePanel(routine, runs.filter { it.routine == routine.id }, viewModel, { editing = routine }) { deleting = routine } }
        PlacesPanel(viewModel, openPermissions)
    }
    deleting?.let { routine -> ConfirmDialog(routine.name, stringResource(R.string.routine_delete), R.string.delete, { deleting = null }) { viewModel.delete(routine) } }
}

@Composable
private fun RoutinePanel(routine: Routine, runs: List<RoutineRun>, viewModel: RoutinesViewModel, edit: () -> Unit, delete: () -> Unit) = Panel {
    var history by remember { mutableStateOf(false) }
    Text(routine.on.describe().inLanguage(screenLanguage()), style = MaterialTheme.typography.titleMedium)
    routine.commands.forEach { Text("• $it") }
    SwitchRow(R.string.routine_on, null, routine.enabled) { viewModel.enable(routine, it) }
    FlowRow {
        TextButton({ viewModel.test(routine); history = true }) { Text(stringResource(R.string.routine_test)) }
        TextButton(edit) { Text(stringResource(R.string.edit)) }
        TextButton({ history = !history }) { Text(stringResource(R.string.routine_history)) }
        TextButton(delete) { Text(stringResource(R.string.delete)) }
    }
    if (history) {
        if (runs.isEmpty()) Hint(stringResource(R.string.routine_never))
        runs.take(10).forEach { run ->
            Hint(JavaDateFormat.getDateTimeInstance(JavaDateFormat.SHORT, JavaDateFormat.SHORT, screenLanguage().locale).format(Date(run.at)))
            Text(run.text, color = MaterialTheme.colorScheme.run { if (run.ok) onSurface else error })
        }
    }
}

@Composable
private fun PlacesPanel(viewModel: RoutinesViewModel, openPermissions: () -> Unit) = Panel {
    val places by viewModel.places.collectAsStateWithLifecycle()
    val found by viewModel.placeFound.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answer -> if (answer.values.any { it }) viewModel.savePlace(name) }
    SectionTitle(R.string.places)
    Hint(stringResource(R.string.places_how))
    places.forEach { place ->
        Column {
            Text(place.name)
            TextButton({ viewModel.deletePlace(place.name) }) { Text(stringResource(R.string.places_delete, place.name)) }
        }
    }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.places_name)) }, singleLine = true)
    BigButton(R.string.places_save, enabled = name.isNotBlank()) { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    found?.let { Text(stringResource(if (it) R.string.places_saved else R.string.places_not_found)) }
    if (places.isNotEmpty() && !viewModel.placeAllowed()) { Text(stringResource(R.string.places_always), color = MaterialTheme.colorScheme.error); TextButton(openPermissions) { Text(stringResource(R.string.permissions)) } }
}

@SuppressLint("MissingPermission")
private fun paired(context: Context): List<String> = if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) emptyList()
else context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().mapNotNull { it.alias ?: it.name }.distinct().sorted()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(routine: Routine, viewModel: RoutinesViewModel, openPermissions: () -> Unit, close: () -> Unit) {
    val language = screenLanguage()
    val context = LocalContext.current
    val start = remember { routine.on }
    var kind by remember { mutableStateOf(start.kind) }
    val time = rememberTimePickerState(start.time?.hour ?: 7, start.time?.minute ?: 0, DateFormat.is24HourFormat(context))
    var days by remember { mutableStateOf(start.days) }
    var level by remember { mutableStateOf(start.level) }
    var name by remember { mutableStateOf(start.name) }
    var steps by remember { mutableStateOf(routine.steps) }
    var devices by remember { mutableStateOf(paired(context)) }
    var reading by remember { mutableStateOf(false) }
    val places by viewModel.places.collectAsStateWithLifecycle()
    val bluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { devices = paired(context) }
    val trigger = Trigger(kind, LocalTime.of(time.hour, time.minute).takeIf { kind == TriggerKind.TIME }, days, level, name, once = start.once)
    val wrong = if (steps.isBlank()) null else viewModel.wrongLine(steps)
    val ready = steps.isNotBlank() && wrong == null && when (kind) { TriggerKind.TIME -> days.isNotEmpty(); TriggerKind.CONNECTED, TriggerKind.DISCONNECTED, TriggerKind.ARRIVE, TriggerKind.LEAVE -> name.isNotBlank(); else -> true }
    Page(R.string.routine_new, close) {
        Panel {
            SectionTitle(R.string.routine_when)
            Column(Modifier.selectableGroup()) {
                KINDS.forEach { (one, label) -> ChoiceRow(stringResource(label), kind == one) { kind = one; name = "" } }
            }
            when (kind) {
                TriggerKind.TIME -> {
                    TimeInput(time)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.sortedBy { it.value % 7 }.forEach { day -> FilterChip(day in days, { days = if (day in days) days - day else days + day }, { Text(day.getDisplayName(TextStyle.SHORT, language.locale)) }) }
                    }
                }
                TriggerKind.BATTERY -> {
                    val text = trigger.describe().inLanguage(language)
                    Text(text)
                    Slider(level.toFloat(), { level = it.roundToInt() }, Modifier.semantics { contentDescription = text }, valueRange = 5f..95f)
                }
                TriggerKind.CONNECTED, TriggerKind.DISCONNECTED -> if (devices.isEmpty()) {
                    Hint(stringResource(R.string.routine_no_devices))
                    BigButton(R.string.routine_find_devices) { bluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                } else devices.forEach { ChoiceRow(it, name == it) { name = it } }
                TriggerKind.ARRIVE, TriggerKind.LEAVE -> {
                    if (places.isEmpty()) Hint(stringResource(R.string.routine_no_places))
                    places.forEach { ChoiceRow(it.name, name == it.name) { name = it.name } }
                    if (!viewModel.placeAllowed()) { Text(stringResource(R.string.places_always), color = MaterialTheme.colorScheme.error); TextButton(openPermissions) { Text(stringResource(R.string.permissions)) } }
                }
                else -> Hint(stringResource(R.string.routine_power))
            }
        }
        Panel {
            SectionTitle(R.string.routine_what)
            Hint(stringResource(R.string.routine_what_how))
            OutlinedTextField(steps, { steps = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.routine_commands)) }, minLines = 3, isError = wrong != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
            if (wrong != null) Text(stringResource(R.string.routine_wrong, wrong), color = MaterialTheme.colorScheme.error)
            Hint(stringResource(R.string.routine_safe))
        }
        BigButton(R.string.save, enabled = ready) { reading = true }
    }
    if (reading) {
        val lines = steps.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val moment = trigger.describe().inLanguage(language)
        ConfirmDialog(stringResource(R.string.routine_confirm), "$moment:\n" + lines.joinToString("\n") { "• $it" }, R.string.save, { reading = false }) {
            viewModel.save(routine.copy(name = "$moment: ${lines.joinToString(", ")}".take(60), trigger = trigger.toJson(), steps = lines.joinToString("\n")))
            close()
        }
    }
}

private val KINDS = listOf(
    TriggerKind.TIME to R.string.routine_time, TriggerKind.CHARGING to R.string.routine_charging, TriggerKind.UNPLUGGED to R.string.routine_unplugged, TriggerKind.BATTERY to R.string.routine_battery,
    TriggerKind.CONNECTED to R.string.routine_connected, TriggerKind.DISCONNECTED to R.string.routine_disconnected, TriggerKind.ARRIVE to R.string.routine_arrive, TriggerKind.LEAVE to R.string.routine_leave,
)

@HiltViewModel
class ProactiveViewModel @Inject constructor(private val proactive: Proactive) : ViewModel() { fun look() = viewModelScope.launch { proactive.look() } }

@Composable
fun ProactiveScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), alerts: ProactiveViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Page(R.string.proactive, { alerts.look(); onBack() }) {
        Panel {
            Hint(stringResource(R.string.proactive_how))
            SwitchRow(R.string.proactive_meetings, R.string.proactive_calendar, settings.alertMeetings) { on -> viewModel.change { it.copy(alertMeetings = on) } }
            val before = stringResource(R.string.proactive_minutes, settings.meetingMinutes)
            Text(before)
            Slider(settings.meetingMinutes.toFloat(), { value -> viewModel.change { it.copy(meetingMinutes = value.roundToInt()) } }, Modifier.semantics { contentDescription = before }, valueRange = 5f..60f, steps = 10)
            SwitchRow(R.string.proactive_flights, R.string.proactive_flights_note, settings.alertFlights) { on -> viewModel.change { it.copy(alertFlights = on) } }
            SwitchRow(R.string.proactive_battery, R.string.proactive_battery_note, settings.alertBattery) { on -> viewModel.change { it.copy(alertBattery = on) } }
            val low = stringResource(R.string.proactive_level, settings.batteryLevel)
            Text(low)
            Slider(settings.batteryLevel.toFloat(), { value -> viewModel.change { it.copy(batteryLevel = value.roundToInt()) } }, Modifier.semantics { contentDescription = low }, valueRange = 5f..50f, steps = 8)
        }
        Panel { SwitchRow(R.string.proactive_aloud, R.string.proactive_aloud_note, settings.alertsAloud) { on -> viewModel.change { it.copy(alertsAloud = on) } } }
    }
}
