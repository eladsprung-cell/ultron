package app.ultron.assistant.ui.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.command.examples
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Capability(val name: LocalizedText, val examples: Map<Language, List<String>>)

@HiltViewModel
class CapabilitiesViewModel @Inject constructor(private val registry: ActionRegistry, private val engine: CommandEngine) : ViewModel() {
    suspend fun all(): List<Capability> = withContext(Dispatchers.Default) {
        // Only the AI calls this one, to say why something is impossible.
        registry.definitions.filter { it.id != "cannot_do" }.map { action ->
            Capability(action.description, Language.entries.associateWith { engine.examples(action.id, it) })
        }
    }
}

/** Built from the registry itself, so it always lists exactly what works. */
@Composable
fun CapabilitiesScreen(onBack: () -> Unit, viewModel: CapabilitiesViewModel = hiltViewModel()) {
    val all by produceState(emptyList<Capability>()) { value = viewModel.all() }
    var query by rememberSaveable { mutableStateOf("") }
    val language = screenLanguage()
    val shown = all.filter { one ->
        query.isBlank() || (listOf(one.name.hebrew, one.name.english) + one.examples.values.flatten()).any { query.trim() in it }
    }
    Page(R.string.capabilities_title, onBack) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.capabilities_search)) }, singleLine = true)
        Hint(stringResource(R.string.capabilities_count, shown.size))
        shown.forEach { one ->
            Panel {
                Text(one.name.inLanguage(language).substringBefore(". "), style = MaterialTheme.typography.titleMedium)
                one.examples.getValue(language).forEach { Hint("\"$it\"") }
            }
        }
    }
}
