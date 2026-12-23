package app.ultron.assistant.ui.general

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.PendingAction
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.command.Phrases
import app.ultron.assistant.core.command.Shortcut
import app.ultron.assistant.core.general.Abilities
import app.ultron.assistant.core.general.Ability
import app.ultron.assistant.core.general.PlannedStep
import app.ultron.assistant.core.general.Plans
import app.ultron.assistant.core.general.UnableList
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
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

@HiltViewModel
class PhrasesViewModel @Inject constructor(private val phrases: Phrases, private val registry: ActionRegistry, private val texts: SpokenTexts) : ViewModel() {
    init { phrases.begin() }
    val shortcuts = phrases.shortcuts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val missed = phrases.missed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val question = MutableStateFlow<PendingAction?>(null)
    val message = MutableStateFlow<String?>(null)
    /** An edited one is asked about again, like a new one. */
    private var editing: Shortcut? = null

    fun teach(said: String, means: String, old: Shortcut? = null) = viewModelScope.launch {
        editing = old
        when (val result = registry.run("shortcut_create", mapOf("said" to said, "means" to means), byUser = true)) {
            is ActionResult.ConfirmationRequired -> { message.value = null; question.value = result.pending }
            else -> message.value = texts.result(result, texts.screenLanguage)
        }
    }
    fun answer(yes: Boolean) = viewModelScope.launch {
        val asked = question.value ?: return@launch
        question.value = null
        if (!yes) return@launch
        val result = registry.confirm(asked)
        message.value = texts.result(result, texts.screenLanguage)
        // Other words for the same thing: the old ones stop working.
        if (result is ActionResult.Done) editing?.let { old -> if (Phrases.plain(old.said) != Phrases.plain(asked.arguments["said"].toString())) phrases.delete(old.id) }
    }
    fun delete(id: Long) = viewModelScope.launch { phrases.delete(id) }
    fun forget(id: Long) = viewModelScope.launch { phrases.forget(id) }
    fun forgetAll() = viewModelScope.launch { phrases.forgetAll() }
}

@Composable
fun PhrasesScreen(onBack: () -> Unit, viewModel: PhrasesViewModel = hiltViewModel()) {
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val missed by viewModel.missed.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val language = app.ultron.assistant.ui.lists.screenLanguage()
    question?.let { asked ->
        AlertDialog(
            onDismissRequest = { viewModel.answer(false) }, text = { Text(asked.question.inLanguage(language)) },
            confirmButton = { TextButton({ viewModel.answer(true) }) { Text(stringResource(R.string.save)) } }, dismissButton = { TextButton({ viewModel.answer(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Page(R.string.phrases_title, onBack) {
        Panel { Text(stringResource(R.string.phrases_what)); Hint(stringResource(R.string.phrases_safe)) }
        Panel { Teach("", "") { said, means -> viewModel.teach(said, means) } }
        message?.let { Text(it) }
        shortcuts.forEach { one -> Panel { androidx.compose.runtime.key(one.id, one.said, one.means) { Teach(one.said, one.means, { viewModel.delete(one.id) }) { said, means -> viewModel.teach(said, means, one) } } } }
        SectionTitle(R.string.phrases_missed)
        if (missed.isEmpty()) Hint(stringResource(R.string.phrases_missed_none)) else OutlinedButton(viewModel::forgetAll, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.unable_clear)) }
        missed.forEach { one ->
            Panel {
                Hint(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(one.at)))
                androidx.compose.runtime.key(one.id) { Teach(one.text, "", { viewModel.forget(one.id) }) { said, means -> viewModel.teach(said, means) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Teach(before: String, meant: String, delete: (() -> Unit)? = null, save: (String, String) -> Unit) {
    var said by rememberSaveable { mutableStateOf(before) }
    var means by rememberSaveable { mutableStateOf(meant) }
    OutlinedTextField(said, { said = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.phrases_said)) }, singleLine = true)
    OutlinedTextField(means, { means = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.phrases_means)) }, singleLine = true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (said.isNotBlank() && means.isNotBlank() && (said != before || means != meant)) OutlinedButton({ save(said, means) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.save)) }
        delete?.let { OutlinedButton(it, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) } }
    }
}
