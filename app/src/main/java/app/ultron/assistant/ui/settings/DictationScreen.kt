package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DictationViewModel @Inject constructor(private val store: SettingsStore, private val permissions: PermissionManager) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UltronSettings())
    fun missing() = listOf(AppPermission.ACCESSIBILITY, AppPermission.MICROPHONE).filterNot(permissions::isGranted)
    fun button(on: Boolean) { viewModelScope.launch { store.update { it.copy(dictationButton = on) } } }
}

@Composable
fun DictationScreen(onBack: () -> Unit, openPermissions: () -> Unit, viewModel: DictationViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var missing by remember { mutableStateOf(viewModel.missing()) }
    LifecycleResumeEffect(viewModel) {
        missing = viewModel.missing()
        onPauseOrDispose { }
    }
    Page(R.string.dictation, onBack) {
        Panel {
            Text(stringResource(R.string.dictation_intro))
            if (missing.isNotEmpty()) {
                Hint(stringResource(R.string.wake_missing))
                missing.forEach { Hint("• " + stringResource(it.title)) }
                BigButton(R.string.open_permissions, onClick = openPermissions)
            }
            SwitchRow(R.string.dictation_button, R.string.dictation_button_note, settings.dictationButton, viewModel::button)
        }
        Panel {
            SectionTitle(R.string.dictation_words_title)
            Text(stringResource(R.string.dictation_words))
            Hint(stringResource(R.string.dictation_words_note))
        }
        Panel {
            var text by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.dictation_try)) }, minLines = 3)
        }
    }
}
