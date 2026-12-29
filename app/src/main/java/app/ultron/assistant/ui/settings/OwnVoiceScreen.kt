package app.ultron.assistant.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.OwnVoice
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SwitchRow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class OwnVoiceViewModel @Inject constructor(private val voice: OwnVoice, private val store: SettingsStore, private val speaker: Speaker) : ViewModel() {
    val name = voice.name
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val busy = MutableStateFlow(false)
    val result = MutableStateFlow<OwnVoice.Opened?>(null)

    fun open(from: Uri) { if (busy.value) return; busy.value = true; result.value = null; viewModelScope.launch {
        try { result.value = voice.open(from).also { if (it == OwnVoice.Opened.DONE || it == OwnVoice.Opened.SLOW) use(true) } } finally { busy.value = false }
    } }
    fun use(on: Boolean) { viewModelScope.launch {
        store.update { it.copy(englishVoice = if (on) OwnVoice.ID else null) }
        speaker.stop(); speaker.say("Hello. This is how I sound now.")
    } }
    fun delete() { viewModelScope.launch { speaker.stop(); store.update { if (it.englishVoice == OwnVoice.ID) it.copy(englishVoice = null) else it }; voice.delete(); result.value = null } }
}

@Composable
fun OwnVoiceScreen(onBack: () -> Unit, viewModel: OwnVoiceViewModel = hiltViewModel()) {
    val name by viewModel.name.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::open) }
    Page(R.string.ownvoice_title, onBack) {
        Panel {
            Text(stringResource(R.string.ownvoice_note))
            Hint(stringResource(R.string.ownvoice_limited))
            Hint(stringResource(R.string.ownvoice_consent))
            BigButton(R.string.ownvoice_open, enabled = !busy) { opener.launch(arrayOf("application/zip", "application/octet-stream")) }
            if (busy) Text(stringResource(R.string.ownvoice_busy))
            result?.let { Text(stringResource(when (it) {
                OwnVoice.Opened.DONE -> R.string.ownvoice_done; OwnVoice.Opened.SLOW -> R.string.ownvoice_slow; OwnVoice.Opened.NOT_A_VOICE -> R.string.ownvoice_bad
                OwnVoice.Opened.TOO_BIG -> R.string.ownvoice_big; OwnVoice.Opened.NO_ROOM -> R.string.ownvoice_room; OwnVoice.Opened.SILENT -> R.string.ownvoice_silent
            })) }
        }
        name?.let { who ->
            Panel {
                Text(stringResource(R.string.ownvoice_here, who))
                SwitchRow(R.string.ownvoice_use, R.string.ownvoice_use_note, settings.englishVoice == OwnVoice.ID, onChange = viewModel::use)
                BigButton(R.string.ownvoice_delete) { asking = true }
            }
        }
    }
    if (asking) ConfirmDialog(stringResource(R.string.ownvoice_delete), stringResource(R.string.ownvoice_delete_ask), R.string.ownvoice_delete, { asking = false }) { viewModel.delete(); asking = false }
}
