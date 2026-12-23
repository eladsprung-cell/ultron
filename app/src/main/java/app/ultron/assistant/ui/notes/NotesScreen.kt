package app.ultron.assistant.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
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
import app.ultron.assistant.core.names.Relation
import app.ultron.assistant.core.names.Relatives
import app.ultron.assistant.core.notes.Note
import app.ultron.assistant.core.notes.Notes
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NotesViewModel @Inject constructor(private val notes: Notes, private val relatives: Relatives) : ViewModel() {
    val all = notes.notes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val diary = notes.diary.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val people = relatives.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    fun add(text: String, topic: String) = viewModelScope.launch { notes.add(text, topic.ifBlank { null }) }
    fun move(note: Note, topic: String) = viewModelScope.launch { notes.move(note, topic) }
    fun rename(from: String, to: String) = viewModelScope.launch { notes.rename(from, notes.find(to) ?: to) }
    fun delete(note: Note) = viewModelScope.launch { notes.delete(note) }
    fun save(relation: Relation, name: String) = viewModelScope.launch { if (name.isBlank()) relatives.forget(relation) else relatives.save(relation, name) }
}

@Composable
private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(if (screenLanguage() == Language.HEBREW) Locale.forLanguageTag("he-IL") else Locale.UK))

/** The ideas of the user, by topic. */
@Composable
fun NotesScreen(onBack: () -> Unit, viewModel: NotesViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var under by rememberSaveable { mutableStateOf("") }
    val topics = all.map { it.topic }.filter(String::isNotEmpty).distinct()
    // The topic may have been renamed or emptied.
    val chosen = topic?.takeIf { it in topics }
    Page(R.string.notes_title, onBack) {
        Panel {
            OutlinedTextField(text, { text = it.take(Notes.LONGEST) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notes_text)) }, minLines = 2)
            OutlinedTextField(under, { under = it.take(Notes.LONGEST_TOPIC) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notes_topic)) }, singleLine = true)
            BigButton(R.string.notes_add, enabled = text.isNotBlank()) { viewModel.add(text, under); text = "" }
        }
        if (topics.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            topics.forEach { one -> FilterChip(chosen == one, { topic = one.takeIf { chosen != one } }, { Text(one) }, Modifier.heightIn(min = 48.dp)) }
        }
        if (chosen != null) Panel {
            var name by rememberSaveable(chosen) { mutableStateOf(chosen) }
            OutlinedTextField(name, { name = it.take(Notes.LONGEST_TOPIC) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notes_rename)) }, singleLine = true)
            OutlinedButton({ viewModel.rename(chosen, name) }, Modifier.heightIn(min = 48.dp), enabled = name.isNotBlank() && name != chosen) { Text(stringResource(R.string.looks_save)) }
        }
        if (all.isEmpty()) Hint(stringResource(R.string.notes_empty))
        all.filter { chosen == null || it.topic == chosen }.forEach { note ->
            Panel {
                Text(note.text)
                Hint(listOf(note.topic, day(note.at)).filter(String::isNotEmpty).joinToString(" · "))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (under.isNotBlank() && under != note.topic) OutlinedButton({ viewModel.move(note, under) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.notes_move, under)) }
                    OutlinedButton({ viewModel.delete(note) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}

/** What Ultron wrote about his days. */
@Composable
fun DiaryScreen(onBack: () -> Unit, viewModel: NotesViewModel = hiltViewModel()) {
    val pages by viewModel.diary.collectAsStateWithLifecycle()
    Page(R.string.diary_title, onBack) {
        if (pages.isEmpty()) Hint(stringResource(R.string.diary_empty))
        pages.forEach { page ->
            Panel {
                Text(day(page.at), style = MaterialTheme.typography.titleMedium)
                Text(page.text)
                OutlinedButton({ viewModel.delete(page) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
    }
}

/** Who is the brother, the boss and so on. */
@Composable
fun RelativesScreen(onBack: () -> Unit, viewModel: NotesViewModel = hiltViewModel()) {
    val people by viewModel.people.collectAsStateWithLifecycle()
    var relation by rememberSaveable { mutableStateOf(Relation.BROTHER) }
    var name by rememberSaveable(relation, people[relation]) { mutableStateOf(people[relation].orEmpty()) }
    val hebrew = screenLanguage() == Language.HEBREW
    fun title(one: Relation) = if (hebrew) one.hebrew else one.english.replaceFirstChar(Char::uppercase)
    Page(R.string.who_title, onBack) {
        people.forEach { (one, contact) ->
            Panel {
                Text(title(one), style = MaterialTheme.typography.titleMedium)
                Text(contact)
                OutlinedButton({ viewModel.save(one, "") }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
            }
        }
        Panel {
            Hint(stringResource(R.string.who_edit))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Relation.entries.forEach { one -> FilterChip(relation == one, { relation = one }, { Text(title(one)) }, Modifier.heightIn(min = 48.dp)) } }
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.who_name)) }, singleLine = true)
            BigButton(R.string.looks_save, enabled = name.isNotBlank()) { viewModel.save(relation, name) }
        }
    }
}
