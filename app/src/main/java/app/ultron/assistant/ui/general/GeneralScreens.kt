package app.ultron.assistant.ui.general

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.general.Abilities
import app.ultron.assistant.core.general.Ability
import app.ultron.assistant.core.general.PlannedStep
import app.ultron.assistant.core.general.Plans
import app.ultron.assistant.core.general.UnableList
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AbilitiesViewModel @Inject constructor(private val abilities: Abilities, private val plans: Plans, private val engine: ChatEngine) : ViewModel() {
    init { abilities.begin() }
    val all = abilities.all
    fun words(step: PlannedStep) = plans.words(step)
    /** Through the chat, because that is where questions are asked. */
    fun run(ability: Ability) = engine.send(ability.name)
    fun change(ability: Ability, name: String, steps: List<PlannedStep>) = viewModelScope.launch { abilities.save(name, steps, ability.id) }
    fun delete(ability: Ability) = viewModelScope.launch { abilities.delete(ability.id) }
}

@Composable
fun AbilitiesScreen(onBack: () -> Unit, openChat: () -> Unit, viewModel: AbilitiesViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    Page(R.string.abilities_title, onBack) {
        Panel { Text(stringResource(R.string.abilities_what)); Hint(stringResource(R.string.abilities_safe)) }
        if (all.isEmpty()) Hint(stringResource(R.string.abilities_none))
        all.forEach { ability ->
            if (editing == ability.id) AbilityEditor(ability, viewModel::words, { name, steps -> viewModel.change(ability, name, steps); editing = null }) { editing = null }
            else AbilityPanel(ability, viewModel::words, { viewModel.run(ability); openChat() }, { editing = ability.id }, { viewModel.delete(ability) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbilityPanel(ability: Ability, words: (PlannedStep) -> LocalizedText, run: () -> Unit, edit: () -> Unit, delete: () -> Unit) = Panel {
    val language = app.ultron.assistant.ui.lists.screenLanguage()
    Text(ability.name, style = MaterialTheme.typography.titleMedium)
    ability.list.forEachIndexed { i, step -> Text("${i + 1}. ${words(step).inLanguage(language)}") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(run, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taught_run)) }
        OutlinedButton(edit, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.abilities_edit)) }
        OutlinedButton(delete, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AbilityEditor(ability: Ability, words: (PlannedStep) -> LocalizedText, save: (String, List<PlannedStep>) -> Unit, cancel: () -> Unit) {
    val language = app.ultron.assistant.ui.lists.screenLanguage()
    var name by rememberSaveable(ability.id) { mutableStateOf(ability.name) }
    var kept by rememberSaveable(ability.id) { mutableStateOf(ability.list.indices.toList()) }
    Panel {
        OutlinedTextField(name, { name = it.take(Abilities.MOST_NAME) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.abilities_name)) }, singleLine = true)
        Hint(stringResource(R.string.abilities_change))
    }
    kept.forEachIndexed { place, index ->
        Panel {
            Text("${place + 1}. ${words(ability.list[index]).inLanguage(language)}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (place > 0) OutlinedButton({ kept = kept.toMutableList().also { it.add(place - 1, it.removeAt(place)) } }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taught_up)) }
                if (kept.size > 1) OutlinedButton({ kept = kept - index }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
    }
    BigButton(R.string.save, enabled = name.trim().length >= 2) { save(name, kept.map { ability.list[it] }) }
    OutlinedButton(cancel, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.close)) }
}

@HiltViewModel
class UnableViewModel @Inject constructor(private val unable: UnableList) : ViewModel() {
    val all = unable.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun delete(id: Long) = viewModelScope.launch { unable.delete(id) }
    fun deleteAll() = viewModelScope.launch { unable.deleteAll() }
}

@Composable
fun UnableScreen(onBack: () -> Unit, viewModel: UnableViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val hebrew = app.ultron.assistant.ui.lists.screenLanguage() == app.ultron.assistant.core.speech.Language.HEBREW
    Page(R.string.unable_title, onBack) {
        Panel { Text(stringResource(R.string.unable_what)) }
        if (all.isEmpty()) Hint(stringResource(R.string.unable_none)) else BigButton(R.string.unable_clear) { viewModel.deleteAll() }
        all.forEach { one ->
            Panel {
                Text(one.text, style = MaterialTheme.typography.titleMedium)
                Text(if (hebrew) one.hebrew else one.english)
                Hint(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(one.at)))
                OutlinedButton({ viewModel.delete(one.id) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
    }
}
