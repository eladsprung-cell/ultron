package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.dictation.isMoneyApp
import app.ultron.assistant.core.helper.HelperMemory
import app.ultron.assistant.core.helper.OfferKind
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.nav.SettingsRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class HelperViewModel @Inject constructor(private val apps: AppFinder, private val memory: HelperMemory, private val device: DeviceState) : ViewModel() {
    val numbers = memory.numbers
    suspend fun installed() = apps.installed().filterNot { isMoneyApp(it.packageName) }.sortedWith(compareBy({ !OfferRules.isChat(it.packageName) }, { it.name.lowercase() }))
    fun allowed() = device.isGranted(AppPermission.ACCESSIBILITY) && device.isGranted(AppPermission.NOTIFICATIONS)
    fun forgetHabits() = memory.forgetHabits()
    fun refresh() = memory.count { it }
}

@Composable
fun HelperScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: AssistantViewModel = hiltViewModel(), helper: HelperViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val numbers by helper.numbers.collectAsStateWithLifecycle()
    val apps by produceState(emptyList<AppEntry>()) { value = helper.installed() }
    var allowed by remember { mutableStateOf(helper.allowed()) }
    var returned by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { allowed = helper.allowed(); helper.refresh(); onPauseOrDispose {} }
    Page(R.string.helper_title, onBack) {
        Panel {
            Text(stringResource(R.string.helper_what))
            Hint(stringResource(R.string.helper_privacy))
        }
        Panel {
            if (allowed || settings.helperOn) SwitchRow(R.string.helper_switch, R.string.helper_switch_note, settings.helperOn) { on -> viewModel.change { it.copy(helperOn = on) } }
            else {
                Hint(stringResource(R.string.helper_needs))
                BigButton(R.string.helper_permissions) { open(SettingsRoute.PERMISSIONS) }
            }
        }
        if (settings.helperOn) {
            Panel {
                SectionTitle(R.string.helper_kinds)
                Hint(stringResource(R.string.helper_kinds_note))
                OfferKind.entries.forEach { kind -> NameSwitch(kind.label.inLanguage(screenLanguage()), kind.name !in settings.helperOff) { on -> viewModel.change { it.copy(extras = it.extras.copy(helperOff = if (on) it.helperOff - kind.name else it.helperOff + kind.name)) } } }
            }
            Panel {
                SectionTitle(R.string.helper_today)
                Text(stringResource(R.string.helper_numbers, numbers.screens, numbers.average, numbers.shown, numbers.accepted))
                NumberSlider(stringResource(R.string.helper_per_hour, settings.helperPerHour), settings.helperPerHour, 1..20) { new -> viewModel.change { it.copy(helperPerHour = new) } }
                BigButton(R.string.helper_again, enabled = !returned) { helper.forgetHabits(); returned = true }
                Hint(stringResource(R.string.helper_again_note))
            }
            Panel {
                SectionTitle(R.string.helper_auto)
                Hint(stringResource(R.string.helper_auto_note))
                Text(stringResource(R.string.helper_used, numbers.automatic, settings.helperBudget))
                NumberSlider(stringResource(R.string.helper_budget, settings.helperBudget), settings.helperBudget, 0..50) { new -> viewModel.change { it.copy(helperBudget = new) } }
                apps.filter { OfferRules.isChat(it.packageName) }.forEach { app -> AppSwitch(app, app.packageName in settings.helperCloudApps) { on -> viewModel.change { it.copy(helperCloudApps = if (on) it.helperCloudApps + app.packageName else it.helperCloudApps - app.packageName) } } }
            }
            Panel {
                SectionTitle(R.string.helper_apps)
                Hint(stringResource(R.string.helper_apps_note))
                apps.forEach { app -> AppSwitch(app, app.packageName !in settings.helperSkipped) { on -> viewModel.change { it.copy(helperSkipped = if (on) it.helperSkipped - app.packageName else it.helperSkipped + app.packageName) } } }
            }
        }
    }
}

@Composable
private fun NumberSlider(label: String, value: Int, range: IntRange, save: (Int) -> Unit) {
    var now by remember(value) { mutableIntStateOf(value) }
    Text(label)
    Slider(now.toFloat(), { now = it.roundToInt() }, Modifier.semantics { contentDescription = label }, valueRange = range.first.toFloat()..range.last.toFloat(), onValueChangeFinished = { save(now) })
}

@Composable
private fun AppSwitch(app: AppEntry, on: Boolean, change: (Boolean) -> Unit) = NameSwitch(app.name, on, change)

@Composable
private fun NameSwitch(name: String, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f))
    Switch(on, onCheckedChange = null)
}
