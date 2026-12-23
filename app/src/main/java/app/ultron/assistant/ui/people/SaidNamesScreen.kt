package app.ultron.assistant.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.names.SaidNames
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SaidNamesViewModel @Inject constructor(private val names: SaidNames, private val speaker: Speaker) : ViewModel() {
    val all = names.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun play(said: String) { speaker.stop(); speaker.say(said) }
    fun save(name: String, said: String) = viewModelScope.launch { names.save(name, said) }
    fun forget(name: String) = viewModelScope.launch { names.forget(name) }
}

/** How Ultron says the names of people. */
@Composable
fun SaidNamesScreen(onBack: () -> Unit, viewModel: SaidNamesViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var said by rememberSaveable { mutableStateOf("") }
    Page(R.string.names_title, onBack) {
        Panel {
            Hint(stringResource(R.string.names_note))
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.names_name)) }, singleLine = true)
            OutlinedTextField(said, { said = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.names_said)) }, singleLine = true)
            OutlinedButton({ viewModel.play(said) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = said.isNotBlank()) { Text(stringResource(R.string.names_play)) }
            BigButton(R.string.names_save, enabled = name.isNotBlank() && said.isNotBlank()) { viewModel.save(name, said); name = ""; said = "" }
        }
        all.forEach { one ->
            Panel {
                Text(one.name, style = MaterialTheme.typography.titleMedium)
                Text(one.said)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ viewModel.play(one.said) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.names_play)) }
                    OutlinedButton({ name = one.name; said = one.said }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.persona_edit)) }
                    OutlinedButton({ viewModel.forget(one.name) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}
