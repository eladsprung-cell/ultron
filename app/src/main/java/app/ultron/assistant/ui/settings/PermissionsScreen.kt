package app.ultron.assistant.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.openSettings
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionStatus
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle

@Composable
fun PermissionsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val ui by viewModel.permissions.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }
    val (later, now) = ui.statuses.entries.partition { it.value == PermissionStatus.NOT_NEEDED_YET }

    Page(R.string.permissions, onBack) {
        Hint(stringResource(R.string.permissions_intro))
        if (ui.advancedProtection) AdvancedProtectionWarning()
        SectionTitle(R.string.permissions_now)
        now.forEach { (permission, status) ->
            AskPermission(permission, status, viewModel)
        }
        SectionTitle(R.string.permissions_later)
        Hint(stringResource(R.string.permissions_later_note))
        later.forEach { (permission, status) -> PermissionPanel(permission, status) }
    }
}

@Composable
fun AdvancedProtectionWarning() = Panel {
    Text(stringResource(R.string.aap_warning), color = MaterialTheme.colorScheme.error)
}

/** A permission with its reason, and the button that asks for it. */
@Composable
internal fun AskPermission(permission: AppPermission, status: PermissionStatus, viewModel: SettingsViewModel) = PermissionPanel(permission, status) {
    val context = LocalContext.current
    val openSettings = { context.openSettings(viewModel.settingsIntent(permission)) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { results ->
        viewModel.refreshPermissions()
        // Android stops showing its dialog after two refusals. Then only settings help.
        if (results.values.any { !it } && !(permission == AppPermission.PHOTOS && results.values.any { it })) openSettings()
    }
    if (status == PermissionStatus.OFF && permission.runtime.isNotEmpty()) {
        BigButton(R.string.allow) { ask.launch(permission.runtime.toTypedArray()) }
    } else {
        BigButton(R.string.open_settings, onClick = openSettings)
    }
}

@Composable
private fun PermissionPanel(
    permission: AppPermission,
    status: PermissionStatus,
    action: @Composable () -> Unit = {},
) = Panel {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(permission.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(
            when (status) {
                PermissionStatus.ON -> stringResource(R.string.status_on)
                PermissionStatus.OFF -> stringResource(R.string.status_off)
                PermissionStatus.NOT_NEEDED_YET -> stringResource(R.string.coming_stage, permission.stage)
            },
            color = MaterialTheme.colorScheme.run { if (status == PermissionStatus.ON) primary else onSurfaceVariant },
            style = MaterialTheme.typography.labelLarge,
        )
    }
    Hint(stringResource(permission.reason))
    action()
}
