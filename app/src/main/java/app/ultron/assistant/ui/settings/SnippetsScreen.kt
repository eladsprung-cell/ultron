package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.dictation.Snippet
import app.ultron.assistant.core.dictation.Snippets
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.names.UsualApps
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SnippetsViewModel @Inject constructor(private val snippets: Snippets, private val usual: UsualApps) : ViewModel() {
    val all = snippets.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val people = usual.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(name: String, text: String, before: String?, saved: () -> Unit) { viewModelScope.launch { if (snippets.save(name, text, before)) saved() } }
    fun remove(name: String) { viewModelScope.launch { snippets.remove(name) } }
    fun choose(name: String, app: ChatApp?) { viewModelScope.launch { usual.choose(name, app) } }
    fun forget(name: String) { viewModelScope.launch { usual.forget(name) } }
}

/** The texts that are written by voice. */
@Composable
fun SnippetsScreen(onBack: () -> Unit, viewModel: SnippetsViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    Page(R.string.snippets_title, onBack) {
        Hint(stringResource(R.string.snippets_how))
        Panel { SectionTitle(R.string.snippets_new); SnippetFields(null, viewModel) }
        all.forEach { one -> key(one.name) { Panel { SnippetFields(one, viewModel) } } }
    }
}

@Composable
private fun SnippetFields(kept: Snippet?, viewModel: SnippetsViewModel) {
    var name by remember(kept) { mutableStateOf(kept?.name.orEmpty()) }
    var text by remember(kept) { mutableStateOf(kept?.text.orEmpty()) }
    val secret = (name.isNotBlank() || text.isNotBlank()) && Snippets.isSecret(name, text)
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.snippets_name)) }, singleLine = true)
    OutlinedTextField(
        text, { text = it.take(1_000) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.snippets_text)) }, isError = secret,
        supportingText = if (secret) { { Text(stringResource(R.string.snippets_secret)) } } else null,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton({ viewModel.save(name, text, kept?.name) { if (kept == null) { name = ""; text = "" } } }, Modifier.heightIn(min = 48.dp), enabled = !secret && name.isNotBlank() && text.isNotBlank() && (name != kept?.name || text != kept.text)) { Text(stringResource(R.string.save)) }
        if (kept != null) TextButton({ viewModel.remove(kept.name) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.snippets_delete)) }
    }
}

/** With which app each person is written to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsualAppsScreen(onBack: () -> Unit, viewModel: SnippetsViewModel = hiltViewModel()) {
    val people by viewModel.people.collectAsStateWithLifecycle()
    val hebrew = screenLanguage() == Language.HEBREW
    Page(R.string.usual_title, onBack) {
        Hint(stringResource(R.string.usual_how))
        if (people.isEmpty()) Text(stringResource(R.string.usual_none))
        people.sortedBy { it.name }.forEach { one ->
            Panel {
                Text(one.name, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(one.fixed == null, { viewModel.choose(one.name, null) }, { Text(stringResource(R.string.usual_learned)) })
                    ChatApp.entries.forEach { app -> FilterChip(one.fixed == app, { viewModel.choose(one.name, app) }, { Text(if (hebrew) app.hebrew else app.english) }) }
                }
                if (one.fixed == null) Hint(one.app?.let { stringResource(R.string.usual_now, if (hebrew) it.hebrew else it.english) } ?: stringResource(R.string.usual_unknown))
                TextButton({ viewModel.forget(one.name) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.usual_forget)) }
            }
        }
    }
}
