package app.ultron.assistant.ui.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.phone.openSettings
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionStatus
import app.ultron.assistant.core.update.UpdateError
import app.ultron.assistant.core.update.UpdateState
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SwitchRow

@Composable
fun UpdatesScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel(), assistant: AssistantViewModel = hiltViewModel()) {
    val settings by assistant.settings.collectAsStateWithLifecycle()
    val state by viewModel.update.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }

    Page(R.string.settings_updates, onBack) {
        Panel {
            Hint(stringResource(R.string.update_installed))
            Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.headlineSmall)
        }
        when (val current = state) {
            UpdateState.NotChecked -> Unit
            UpdateState.Checking -> Message(stringResource(R.string.update_checking))
            UpdateState.UpToDate -> Message(stringResource(R.string.update_latest))
            is UpdateState.Failed -> Message(stringResource(current.error.message()), isError = true)
            is UpdateState.Available -> {
                val size = Formatter.formatShortFileSize(context, current.release.sizeBytes)
                Message(stringResource(R.string.update_available, current.release.version.toString(), size))
                BigButton(R.string.update_download) { viewModel.download(current.release) }
            }
            is UpdateState.Downloading -> {
                Message(stringResource(R.string.update_downloading, (current.progress * 100).toInt()))
                LinearProgressIndicator({ current.progress }, Modifier.fillMaxWidth())
            }
            is UpdateState.ReadyToInstall -> {
                Message(stringResource(R.string.update_ready, current.release.version.toString()))
                if (permissions.statuses[AppPermission.INSTALL_UPDATES] == PermissionStatus.ON) {
                    BigButton(R.string.update_install) { context.launch(viewModel.installIntent(current.apk)) }
                } else {
                    Hint(stringResource(R.string.update_allow_first))
                    BigButton(R.string.open_settings) {
                        context.openSettings(viewModel.settingsIntent(AppPermission.INSTALL_UPDATES))
                    }
                }
            }
        }
        if (state is UpdateState.UpToDate || state is UpdateState.Failed || state is UpdateState.NotChecked) {
            BigButton(R.string.update_check, onClick = viewModel::checkForUpdate)
        }
        Panel { SwitchRow(R.string.update_news_switch, R.string.update_news_note, settings.updateNews) { on -> assistant.change { it.copy(extras = it.extras.copy(updateNews = on)) } } }
        Hint(stringResource(R.string.update_note))
    }
}

@Composable
private fun Message(text: String, isError: Boolean = false) = Text(
    text,
    color = MaterialTheme.colorScheme.run { if (isError) error else onSurface },
    style = MaterialTheme.typography.bodyLarge,
)

@StringRes
private fun UpdateError.message() = when (this) {
    UpdateError.OFFLINE -> R.string.update_err_offline
    UpdateError.NO_RELEASE -> R.string.update_err_none
    UpdateError.RATE_LIMIT -> R.string.update_err_limit
    UpdateError.SERVER -> R.string.update_err_server
    UpdateError.DAMAGED_FILE -> R.string.update_err_damaged
}
