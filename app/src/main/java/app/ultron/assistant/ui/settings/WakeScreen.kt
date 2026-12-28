package app.ultron.assistant.ui.settings

import app.ultron.assistant.core.wake.Wake
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.phone.openSettings
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.wake.assistantSettings
import app.ultron.assistant.core.wake.label
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import kotlin.math.roundToInt

@Composable
fun WakeScreen(onBack: () -> Unit, openPermissions: () -> Unit, openOwn: () -> Unit = {}, viewModel: WakeViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.wake.status.collectAsStateWithLifecycle()
    var missing by remember { mutableStateOf(viewModel.missing()) }
    var assistant by remember { mutableStateOf(viewModel.isAssistant()) }
    LifecycleResumeEffect(viewModel) {
        missing = viewModel.missing()
        assistant = viewModel.isAssistant()
        onPauseOrDispose { }
    }
    val microphone = AppPermission.MICROPHONE !in missing

    Page(R.string.settings_wake, onBack) {
        Panel {
            SwitchRow(R.string.wake_switch, R.string.wake_switch_note, settings.wakeOn && microphone) { if (microphone || !it) viewModel.switch(it) else openPermissions() }
            if (settings.wakeOn) {
                val paused = status.paused
                Text(
                    stringResource(if (!status.running) R.string.wake_not_running else if (paused != null) paused.label else R.string.wake_listening),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!status.running && microphone) OutlinedButton({ viewModel.switch(true) }) { Text(stringResource(R.string.timer_start)) }
                Hint(stringResource(R.string.wake_count, status.wokeToday))
            }
            if (missing.isNotEmpty()) {
                Hint(stringResource(R.string.wake_missing))
                missing.forEach { Hint("• " + stringResource(it.title)) }
                BigButton(R.string.open_permissions, onClick = openPermissions)
            }
        }
        AlwaysOn(assistant)
        if (assistant && status.running && !viewModel.wake.hasNotification) Panel { SectionTitle(R.string.wake_note_title); Text(stringResource(R.string.wake_note_none)) }
        else PermanentNotification()
        Phrases(viewModel)
        Panel { SectionTitle(R.string.ownwake_title); app.ultron.assistant.core.wake.OwnWord.name(settings.ownWake)?.let { Text(it) }; BigButton(R.string.ownwake_open, onClick = openOwn) }
        TestPanel(viewModel, microphone)
        Panel {
            SectionTitle(R.string.wake_when)
            SwitchRow(R.string.wake_sound, null, settings.wakeSound) { on -> viewModel.change { it.copy(wakeSound = on) } }
            SwitchRow(R.string.wake_vibration, null, settings.wakeVibration) { on -> viewModel.change { it.copy(wakeVibration = on) } }
        }
        Panel {
            SectionTitle(R.string.wake_battery_title)
            SwitchRow(R.string.wake_only_charging, null, settings.wakeOnlyCharging) { on -> viewModel.change { it.copy(wakeOnlyCharging = on) } }
            LabelledSlider(
                if (settings.wakeMinBattery == 0) stringResource(R.string.wake_battery_any) else stringResource(R.string.wake_battery_min, settings.wakeMinBattery),
                settings.wakeMinBattery.toFloat(), 0f..50f, steps = 9,
            ) { value -> viewModel.change { it.copy(wakeMinBattery = value.roundToInt()) } }
            val quiet = settings.quietFrom != settings.quietTo
            SwitchRow(R.string.wake_quiet, null, quiet) { on -> viewModel.change { if (on) it.copy(quietFrom = 23, quietTo = 7) else it.copy(quietFrom = 0, quietTo = 0) } }
            if (quiet) {
                LabelledSlider(stringResource(R.string.wake_quiet_from, settings.quietFrom), settings.quietFrom.toFloat(), 0f..23f, steps = 22) { value ->
                    if (value.roundToInt() != settings.quietTo) viewModel.change { it.copy(quietFrom = value.roundToInt()) }
                }
                LabelledSlider(stringResource(R.string.wake_quiet_to, settings.quietTo), settings.quietTo.toFloat(), 0f..23f, steps = 22) { value ->
                    if (value.roundToInt() != settings.quietFrom) viewModel.change { it.copy(quietTo = value.roundToInt()) }
                }
            }
        }
    }
}

/** Only the phone's assistant may turn the microphone on again without a tap. Android has no other way for ordinary apps. */
@Composable
internal fun AlwaysOn(assistant: Boolean) = Panel {
    val context = LocalContext.current
    SectionTitle(R.string.wake_assistant_title)
    Text(stringResource(if (assistant) R.string.wake_assistant_on else R.string.wake_assistant_off))
    if (!assistant) {
        BigButton(R.string.wake_control_open) { context.openSettings(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        Hint(stringResource(R.string.wake_assistant_note))
        BigButton(R.string.wake_assistant_open) { if (!context.launch(assistantSettings())) context.openSettings(android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
    }
}

/** Android demands this notification while an app that is not the assistant listens, and only the user can switch it off. */
@Composable
private fun PermanentNotification() = Panel {
    val context = LocalContext.current
    var hidden by remember { mutableStateOf(Wake.isNotificationHidden(context)) }
    LifecycleResumeEffect(Unit) { hidden = Wake.isNotificationHidden(context); onPauseOrDispose { } }
    SectionTitle(R.string.wake_note_title)
    Text(stringResource(if (hidden) R.string.wake_note_hidden else R.string.wake_note_how))
    OutlinedButton({
        // The channel exists only after the first time that Ultron listened.
        Wake.channel(context, context)
        context.openSettings(android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, Wake.CHANNEL))
    }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.wake_note_open)) }
}

@Composable
private fun LabelledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Text(label)
    Slider(value, onChange, Modifier.semantics { contentDescription = label }, valueRange = range, steps = steps)
}

@Composable
private fun Phrases(viewModel: WakeViewModel) = Panel {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val phrases by viewModel.all.collectAsStateWithLifecycle()
    val bad by viewModel.badFile.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { file -> file?.let(viewModel::import) }
    SectionTitle(R.string.wake_phrases)
    phrases.forEach { phrase ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            val on = phrase.id in settings.wakePhrases
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).toggleable(on, role = Role.Checkbox) { viewModel.select(phrase, it) },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, null)
                Text(phrase.name, style = MaterialTheme.typography.bodyLarge)
            }
            if (!phrase.builtIn) IconButton({ viewModel.delete(phrase) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
        }
    }
    OutlinedButton({ pick.launch("*/*") }, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.wake_import)) }
    if (bad) Text(stringResource(R.string.wake_import_bad), color = MaterialTheme.colorScheme.error)
    Hint(stringResource(R.string.wake_import_note))
}

@Composable
internal fun TestPanel(viewModel: WakeViewModel, microphone: Boolean) = Panel {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val phrases by viewModel.all.collectAsStateWithLifecycle()
    val test by viewModel.test.collectAsStateWithLifecycle()
    SectionTitle(R.string.wake_test_title)
    LabelledSlider(stringResource(R.string.wake_sensitivity, (settings.wakeSensitivity * 100).roundToInt()), settings.wakeSensitivity, 0f..1f, steps = 9) { value ->
        viewModel.change { it.copy(wakeSensitivity = value) }
    }
    Hint(stringResource(R.string.wake_sensitivity_note))
    BigButton(if (test.running) R.string.wake_test_stop else R.string.wake_test_start, enabled = microphone, onClick = viewModel::toggleTest)
    if (test.noMicrophone) Text(stringResource(R.string.wake_paused_microphone), color = MaterialTheme.colorScheme.error)
    if (test.running) {
        (phrases.filter { it.id in settings.wakePhrases } + listOfNotNull(app.ultron.assistant.core.wake.OwnWord.name(settings.ownWake)?.let { app.ultron.assistant.core.wake.WakePhrase(app.ultron.assistant.core.wake.OwnWord.ID, it, false) })).forEach { phrase ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(phrase.name)
                Text(stringResource(R.string.wake_test_count, test.woke[phrase.id] ?: 0))
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                LinearProgressIndicator({ test.scores[phrase.id] ?: 0f }, Modifier.fillMaxWidth().semantics { contentDescription = phrase.name })
            }
        }
    }
}
