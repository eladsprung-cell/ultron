package app.ultron.assistant.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.openSettings
import app.ultron.assistant.core.permission.CURRENT_STAGE
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle

@Composable
fun GuideScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val ui by viewModel.permissions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val openSecurity = { context.openSettings(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    val openAppInfo = {
        context.openSettings(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
        )
    }

    Page(R.string.settings_guide, onBack) {
        Hint(stringResource(R.string.guide_intro))
        if (ui.advancedProtection) AdvancedProtectionWarning()
        Step(R.string.guide_install_title, R.string.guide_install_body, stage = 0)
        Step(R.string.guide_blocker_title, R.string.guide_blocker_body, stage = 0) {
            BigButton(R.string.guide_open_security, onClick = openSecurity)
        }
        Step(R.string.guide_restricted_title, R.string.guide_restricted_body, stage = 2) {
            BigButton(R.string.guide_open_app_info, onClick = openAppInfo)
        }
        Step(R.string.guide_battery_title, R.string.guide_battery_body, stage = 2) {
            BigButton(R.string.guide_open_app_info, onClick = openAppInfo)
        }
        Step(R.string.guide_aap_title, R.string.guide_aap_body, stage = 0)
    }
}

@Composable
private fun Step(
    @StringRes title: Int,
    @StringRes body: Int,
    stage: Int,
    action: @Composable () -> Unit = {},
) = Panel {
    SectionTitle(title)
    Hint(
        if (stage <= CURRENT_STAGE) {
            stringResource(R.string.guide_when_now)
        } else {
            stringResource(R.string.guide_when_later, stage)
        },
    )
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
    action()
}
