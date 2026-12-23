package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.ultron.assistant.core.handy.KeptDate
import app.ultron.assistant.core.handy.KeptDates
import app.ultron.assistant.core.persona.CallName
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.quick.Feel
import app.ultron.assistant.ui.quick.Haptics
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DatesViewModel @Inject constructor(private val dates: KeptDates, private val store: SettingsStore, private val haptics: Haptics) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val all = store.settings.map { KeptDates.read(it.keptDates) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(one: KeptDate) { viewModelScope.launch { dates.save(one) } }
    fun remove(one: KeptDate) { viewModelScope.launch { dates.remove(one.name) } }
    fun change(edit: (UltronSettings) -> UltronSettings) { viewModelScope.launch { store.update(edit) } }
    fun feel(one: Feel) = haptics.sample(one)
}

/** The dates that come back every year. */
@Composable
fun DatesScreen(onBack: () -> Unit, viewModel: DatesViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val language = screenLanguage()
    val today = java.time.LocalDate.now()
    Page(R.string.dates_title, onBack) {
        Hint(stringResource(R.string.dates_how))
        if (all.isEmpty()) Text(stringResource(R.string.dates_none))
        all.sortedBy { it.next(today) }.forEach { one ->
            Panel {
                Text(one.name, style = MaterialTheme.typography.titleMedium)
                Text(KeptDates.shown(one, today).inLanguage(language))
                SwitchRow(R.string.dates_remind, null, one.remind) { on -> viewModel.save(one.copy(remind = on)) }
                SwitchRow(R.string.dates_count, R.string.dates_count_note, one.count) { on -> viewModel.save(one.copy(count = on)); if (on) viewModel.change { it.copy(countdownsOn = true) } }
                TextButton({ viewModel.remove(one) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.dates_delete)) }
            }
        }
    }
}

/** The name for the user, and another one for each personality. A field that is not a name is not kept. */
@Composable
fun CallNameFields(viewModel: DatesViewModel = hiltViewModel()) {
    val now by viewModel.settings.collectAsStateWithLifecycle()
    val language = screenLanguage()
    val own = CallName.read(now.personaNames)
    NameField(stringResource(R.string.callname_all), now.callName) { name -> viewModel.change { it.copy(callName = name) } }
    Personality.entries.forEach { one -> NameField(one.title.inLanguage(language), own[one.name].orEmpty()) { name -> viewModel.change { it.copy(personaNames = CallName.write(CallName.read(it.personaNames).let { all -> if (name.isEmpty()) all - one.name else all + (one.name to name) })) } } }
}

@Composable
internal fun NameField(label: String, kept: String, save: (String) -> Unit) {
    var text by remember(kept) { mutableStateOf(kept) }
    val name = if (text.isBlank()) "" else CallName.fit(text)
    OutlinedTextField(text, { text = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = name == null, supportingText = if (name == null) { { Text(stringResource(R.string.callname_bad)) } } else null)
    if (name != null && name != kept) TextButton({ save(name) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.save)) }
}

/** For a parent: what Ultron may call each child. */
@Composable
fun KidNames(kids: List<Pair<Int, String>>, viewModel: DatesViewModel = hiltViewModel()) {
    val now by viewModel.settings.collectAsStateWithLifecycle()
    if (!now.callNames || kids.isEmpty()) return
    SectionTitle(R.string.callname_kids)
    Hint(stringResource(R.string.callname_kids_note))
    val names = CallName.read(now.kidNames)
    kids.forEach { (id, name) -> NameField(name, names["$id"].orEmpty()) { new -> viewModel.change { it.copy(kidNames = CallName.write(CallName.read(it.kidNames).let { all -> if (new.isEmpty()) all - "$id" else all + ("$id" to new) })) } } }
}

/** Lets the user feel each vibration. */
@Composable
fun FeelButtons(viewModel: DatesViewModel = hiltViewModel()) {
    listOf(Feel.LISTENING to R.string.haptics_listen, Feel.FINISHED to R.string.haptics_done, Feel.NEEDS_YES to R.string.haptics_yes, Feel.FAILED to R.string.haptics_fail).forEach { (feel, name) ->
        TextButton({ viewModel.feel(feel) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(name)) }
    }
}
