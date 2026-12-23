package app.ultron.assistant.ui.looks

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.persona.OwnPersona
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.theme.LocalLook
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class OwnPersonaViewModel @Inject constructor(private val settings: SettingsStore, @param:ApplicationContext private val context: Context) : ViewModel() {
    val now = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val draft = MutableStateFlow(OwnPersona(""))
    val notice = MutableStateFlow<Int?>(null)

    fun use(name: String?) = viewModelScope.launch { settings.update { it.copy(ownPersona = name) } }
    /** The same name replaces. A sixth one is not saved. */
    fun save(one: OwnPersona) = viewModelScope.launch {
        // Read again as if it came from a file, so that the same limits hold.
        val clean = OwnPersona.read(one.write()) ?: return@launch
        val others = OwnPersona.all(settings.current().ownPersonas).filterNot { it.name.equals(clean.name, true) }
        if (others.size >= OwnPersona.MOST) { notice.value = R.string.persona_full; return@launch }
        settings.update { it.copy(ownPersonas = OwnPersona.lines(others + clean), ownPersona = clean.name) }
        draft.value = clean; notice.value = R.string.persona_saved
    }
    fun delete(one: OwnPersona) = viewModelScope.launch { settings.update { now -> now.copy(ownPersonas = OwnPersona.lines(OwnPersona.all(now.ownPersonas).filterNot { it.name == one.name }), ownPersona = now.ownPersona.takeIf { it != one.name }) } }
    fun open(from: Uri) = viewModelScope.launch {
        val one = OwnPersona.read(SmallFiles.open(context, from, OwnPersona.MOST_LETTERS))
        if (one != null) draft.value = one
        notice.value = if (one == null) R.string.persona_bad else R.string.persona_opened
    }
    suspend fun file(one: OwnPersona) = SmallFiles.share(context, one.name, "ultronpersonality", one.write())
}

/** Up to five personalities of the user's own. */
@Composable
fun OwnPersonaScreen(onBack: () -> Unit, viewModel: OwnPersonaViewModel = hiltViewModel()) {
    val settings by viewModel.now.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::open) }
    fun change(edit: (OwnPersona) -> OwnPersona) { viewModel.notice.value = null; viewModel.draft.value = edit(draft) }

    Page(R.string.persona_title, onBack) {
        CompositionLocalProvider(LocalLook provides LocalLook.current.let { look -> draft.color?.let { look.copy(theme = (look.theme ?: CoreTheme()).copy(color = it), festive = null) } ?: look }) { UltronCore(CoreState.SPEAKING, Modifier.align(Alignment.CenterHorizontally), 170.dp) }
        notice?.let { Text(stringResource(it)) }
        OwnPersona.all(settings?.ownPersonas.orEmpty()).forEach { one ->
            Panel {
                Text(one.name, style = MaterialTheme.typography.titleMedium)
                if (one.about.isNotBlank()) Hint(one.about)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val on = settings?.ownPersona == one.name
                    OutlinedButton({ viewModel.use(if (on) null else one.name) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (on) R.string.persona_stop else R.string.looks_use)) }
                    OutlinedButton({ viewModel.notice.value = null; viewModel.draft.value = one }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.persona_edit)) }
                    OutlinedButton({ scope.launch { viewModel.file(one)?.let(context::startActivity) } }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.looks_share)) }
                    OutlinedButton({ viewModel.delete(one) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
                }
            }
        }
        Panel {
            OutlinedTextField(draft.name, { text -> change { it.copy(name = text.take(30)) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.persona_name)) }, singleLine = true)
            OutlinedTextField(draft.about, { text -> change { it.copy(about = text.take(300)) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.persona_about)) }, minLines = 2)
            var phrases by remember(draft.name.isEmpty(), notice) { mutableStateOf(draft.phrases.joinToString("\n")) }
            OutlinedTextField(phrases, { text -> phrases = text.take(400); change { it.copy(phrases = text.lines().map(String::trim).filter(String::isNotEmpty).take(OwnPersona.MOST_PHRASES)) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.persona_phrases)) }, minLines = 2)
            SectionTitle(R.string.persona_formal)
            Three(listOf(R.string.persona_formal_0, R.string.persona_middle, R.string.persona_formal_2), draft.formal) { value -> change { it.copy(formal = value) } }
            SectionTitle(R.string.persona_funny)
            Three(listOf(R.string.persona_funny_0, R.string.persona_funny_1, R.string.persona_funny_2), draft.funny) { value -> change { it.copy(funny = value) } }
            SectionTitle(R.string.looks_color)
            Swatches(COLORS, draft.color) { value -> change { it.copy(color = value) } }
            TextButton({ change { it.copy(color = null) } }, Modifier.heightIn(min = 48.dp), enabled = draft.color != null) { Text(stringResource(R.string.persona_no_color)) }
            BigButton(R.string.looks_save, enabled = draft.name.isNotBlank()) { viewModel.save(draft) }
            OutlinedButton({ opener.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.persona_open)) }
            Hint(stringResource(R.string.persona_note))
        }
    }
}

@Composable
private fun Three(names: List<Int>, chosen: Int, pick: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { names.forEachIndexed { i, name -> FilterChip(chosen == i, { pick(i) }, { Text(stringResource(name)) }, Modifier.heightIn(min = 48.dp)) } }
