package app.ultron.assistant.ui.drive

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.calls.CallerMode
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.drive.Driving
import app.ultron.assistant.ui.settings.AssistantViewModel
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.wake.WakeActivity
import app.ultron.assistant.ui.wake.core
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DrivingViewModel @Inject constructor(private val driving: Driving, val engine: ChatEngine) : ViewModel() {
    fun stop() = driving.stop()
    fun start() = driving.start(car = false)
}

/** Large and simple. One place to tap, and everything else is done by voice. */
@Composable
fun DrivingScreen(onBack: () -> Unit, viewModel: DrivingViewModel = hiltViewModel()) {
    val state by viewModel.engine.state.collectAsStateWithLifecycle()
    val speaking by viewModel.engine.speaking.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(stringResource(R.string.driving_title), style = MaterialTheme.typography.headlineMedium)
        val talk = stringResource(R.string.tile_talk)
        UltronCore(state.core(speaking), Modifier.clickable(onClickLabel = talk, role = Role.Button) { viewModel.engine.listen() }, size = 260.dp)
        Text(state.question?.let { state.reply } ?: state.reply ?: stringResource(R.string.driving_tap), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (state.question != null) {
            Button({ viewModel.engine.answerQuestion(0) }, Modifier.fillMaxWidth().heightIn(min = 88.dp)) { Text(stringResource(R.string.yes), style = MaterialTheme.typography.headlineMedium) }
            OutlinedButton({ viewModel.engine.answerQuestion(null) }, Modifier.fillMaxWidth().heightIn(min = 88.dp)) { Text(stringResource(R.string.no), style = MaterialTheme.typography.headlineMedium) }
        }
        OutlinedButton({ viewModel.stop(); onBack() }, Modifier.fillMaxWidth().heightIn(min = 88.dp)) { Text(stringResource(R.string.driving_stop), style = MaterialTheme.typography.headlineSmall) }
    }
}

@SuppressLint("MissingPermission")
private fun paired(context: Context): List<String> = if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) emptyList()
else context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().mapNotNull { it.alias ?: it.name }.distinct().sorted()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrivingSettingsScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: AssistantViewModel = hiltViewModel(), drive: DrivingViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Page(R.string.driving_title, onBack) {
        Panel {
            SwitchRow(R.string.driving_title, R.string.driving_note, settings.driving) { on -> viewModel.change { it.copy(driving = on) } }
            Hint(stringResource(R.string.driving_never))
            BigButton(R.string.driving_open, enabled = settings.driving) { drive.start(); open("driving") }
        }
        SectionTitle(R.string.driving_people)
        Panel {
            Hint(stringResource(R.string.driving_people_note))
            var name by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.driving_person)) }, singleLine = true)
            if (name.isNotBlank()) BigButton(R.string.driving_add) { val one = name.trim(); viewModel.change { it.copy(drivingPeople = it.drivingPeople + one) }; name = "" }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                settings.drivingPeople.sorted().forEach { one -> FilterChip(true, { viewModel.change { it.copy(drivingPeople = it.drivingPeople - one) } }, { Text("$one ✕") }) }
            }
        }
        SectionTitle(R.string.driving_car)
        Panel {
            Hint(stringResource(R.string.driving_car_note))
            val devices = remember { paired(context) }
            if (devices.isEmpty()) { Hint(stringResource(R.string.driving_no_devices)); BigButton(R.string.permissions) { open(app.ultron.assistant.ui.nav.SettingsRoute.PERMISSIONS) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (devices + settings.cars).distinct().forEach { one -> FilterChip(one in settings.cars, { viewModel.change { it.copy(cars = if (one in it.cars) it.cars - one else it.cars + one) } }, { Text(one) }) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallerScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Page(R.string.caller_title, onBack) {
        Panel {
            Text(stringResource(R.string.caller_what))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(CallerMode.OFF to R.string.caller_off, CallerMode.HEADPHONES to R.string.caller_headphones, CallerMode.ALWAYS to R.string.caller_always)
                    .forEach { (mode, label) -> FilterChip(settings.callerMode == mode, { viewModel.change { it.copy(callerMode = mode) } }, { Text(stringResource(label)) }) }
            }
        }
        Panel {
            SwitchRow(R.string.caller_locked, R.string.caller_locked_note, settings.callerLocked) { on -> viewModel.change { it.copy(callerLocked = on) } }
            SwitchRow(R.string.caller_numbers, null, settings.callerNumbers) { on -> viewModel.change { it.copy(callerNumbers = on) } }
        }
        Panel { Hint(stringResource(R.string.caller_quiet)); Hint(stringResource(R.string.caller_needs)); BigButton(R.string.permissions) { open(app.ultron.assistant.ui.nav.SettingsRoute.PERMISSIONS) } }
    }
}

private fun sideKey(context: Context) = ComponentName(context, "app.ultron.assistant.ui.wake.TalkActivity")

@Composable
fun SideKeyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(context.packageManager.getComponentEnabledSetting(sideKey(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) }
    Page(R.string.side_title, onBack) {
        Panel {
            SwitchRow(R.string.side_switch, R.string.side_note, on) {
                context.packageManager.setComponentEnabledSetting(sideKey(context), if (it) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                on = it
            }
        }
        Panel {
            Text(stringResource(R.string.side_steps))
            BigButton(R.string.side_open, enabled = on) { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            BigButton(R.string.side_try, enabled = on) { context.startActivity(WakeActivity.intent(context, WakeActivity.LISTEN)) }
            Hint(stringResource(R.string.side_limited))
        }
    }
}
