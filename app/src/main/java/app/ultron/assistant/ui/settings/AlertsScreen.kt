package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.dictation.isMoneyApp
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AlertsViewModel @Inject constructor(private val apps: AppFinder) : ViewModel() {
    suspend fun installed() = apps.installed().filterNot { isMoneyApp(it.packageName) }.sortedBy { it.name.lowercase() }
}

@Composable
fun AlertsScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), list: AlertsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apps by produceState(emptyList<AppEntry>()) { value = list.installed() }
    Page(R.string.settings_alerts, onBack) {
        Panel {
            SwitchRow(R.string.alerts_cloud, R.string.alerts_cloud_note, settings.alertsToCloud == true) { on -> viewModel.change { it.copy(alertsToCloud = on) } }
        }
        Panel {
            Text(stringResource(R.string.alerts_hidden))
        }
        Panel {
            SectionTitle(R.string.alerts_apps)
            Hint(stringResource(R.string.alerts_apps_note))
            apps.forEach { app ->
                val on = app.packageName !in settings.mutedApps
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch) { allow ->
                        viewModel.change { it.copy(mutedApps = if (allow) it.mutedApps - app.packageName else it.mutedApps + app.packageName) }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app.name, Modifier.weight(1f))
                    Switch(on, onCheckedChange = null)
                }
            }
        }
    }
}
