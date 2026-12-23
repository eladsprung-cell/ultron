package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.offline.Microphone
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Learned
import app.ultron.assistant.core.wake.OwnWord
import app.ultron.assistant.core.wake.SAMPLE_RATE
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

@HiltViewModel
class OwnWakeViewModel @Inject constructor(private val own: OwnWord, private val microphone: Microphone, private val permissions: PermissionManager, private val wake: Wake, settings: SettingsStore) : ViewModel() {
    val saved = settings.settings.map { OwnWord.name(it.ownWake) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** Only in memory, until the phrase is learned or the page is closed. */
    private val words = mutableListOf<ShortArray>()
    val count = MutableStateFlow(0)
    val recording = MutableStateFlow(false)
    val learning = MutableStateFlow(false)
    val notice = MutableStateFlow<Int?>(null)

    fun record() {
        if (recording.value || learning.value) return
        if (!permissions.isGranted(AppPermission.MICROPHONE)) { notice.value = R.string.ownwake_microphone; return }
        recording.value = true; notice.value = null
        viewModelScope.launch {
            wake.testing.value = true
            try {
                delay(400) // The wake word needs a moment to let go of the microphone.
                val sound = ArrayList<ShortArray>(); var length = 0
                microphone.sound().takeWhile { length < SAMPLE_RATE * SECONDS }.collect { sound += it; length += it.size }
                val word = own.cut(ShortArray(length).also { all -> var at = 0; sound.forEach { it.copyInto(all, at); at += it.size } })
                if (word == null) notice.value = R.string.ownwake_unclear else { words += word; count.value = words.size }
            } catch (_: SecurityException) { notice.value = R.string.ownwake_microphone } catch (_: IllegalStateException) { notice.value = R.string.ownwake_microphone } finally {
                recording.value = false; wake.testing.value = false
            }
        }
    }
    fun again() { words.clear(); count.value = 0; notice.value = null }
    fun learn(name: String) = viewModelScope.launch {
        learning.value = true
        try {
            val result = own.learn(name, words.toList())
            notice.value = when (result) { Learned.DONE -> R.string.ownwake_done; Learned.UNCLEAR -> R.string.ownwake_unclear; Learned.TOO_COMMON -> R.string.ownwake_common }
            words.clear(); count.value = 0
        } finally { learning.value = false }
    }
    fun forget() = viewModelScope.launch { own.forget(); notice.value = null }
    override fun onCleared() { words.clear(); wake.testing.value = false }
    private companion object { const val SECONDS = 3 }
}

/** The user says a phrase of their own six times, and Ultron wakes to it as well. */
@Composable
fun OwnWakeScreen(onBack: () -> Unit, viewModel: OwnWakeViewModel = hiltViewModel()) {
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val count by viewModel.count.collectAsStateWithLifecycle()
    val recording by viewModel.recording.collectAsStateWithLifecycle()
    val learning by viewModel.learning.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    Page(R.string.ownwake_title, onBack) {
        Hint(stringResource(R.string.ownwake_note))
        saved?.let { phrase -> Panel { Text(phrase, style = MaterialTheme.typography.titleMedium); Hint(stringResource(R.string.ownwake_on)); BigButton(R.string.delete) { viewModel.forget() } } }
        Panel {
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.ownwake_name)) }, singleLine = true)
            Text(stringResource(R.string.ownwake_count, count, OwnWord.RECORDINGS))
            if (recording || learning) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(if (learning) R.string.ownwake_learning else R.string.ownwake_say), style = MaterialTheme.typography.titleMedium) }
            if (count < OwnWord.RECORDINGS) BigButton(R.string.ownwake_record, enabled = name.isNotBlank() && !recording && !learning) { viewModel.record() }
            else BigButton(R.string.ownwake_learn, enabled = name.isNotBlank() && !learning) { viewModel.learn(name) }
            if (count > 0) BigButton(R.string.ownwake_again, enabled = !recording && !learning) { viewModel.again() }
            notice?.let { Text(stringResource(it)) }
        }
        Hint(stringResource(R.string.ownwake_limits))
    }
}
