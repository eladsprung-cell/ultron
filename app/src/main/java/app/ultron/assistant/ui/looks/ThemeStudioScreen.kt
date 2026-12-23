package app.ultron.assistant.ui.looks

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.looks.CoreShape
import app.ultron.assistant.core.looks.CoreTheme
import app.ultron.assistant.core.looks.LookState
import app.ultron.assistant.core.looks.Readable
import app.ultron.assistant.core.looks.StateLook
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.rgb
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ThemeStudioViewModel @Inject constructor(private val settings: SettingsStore, @param:ApplicationContext private val context: Context) : ViewModel() {
    val saved = settings.settings.map { all -> all.coreLooks.mapNotNull(CoreTheme::read).sortedBy { it.name } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val used = settings.settings.map { CoreTheme.read(it.coreLook) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val draft = MutableStateFlow(CoreTheme())
    val notice = MutableStateFlow<Int?>(null)

    init { viewModelScope.launch { CoreTheme.read(settings.current().coreLook)?.let { draft.value = it } } }

    fun use(theme: CoreTheme?) { theme?.let { draft.value = it }; viewModelScope.launch { settings.update { it.copy(coreLook = theme?.write()) }; notice.value = if (theme == null) R.string.looks_default_on else R.string.looks_on } }
    private fun without(all: Set<String>, name: String) = all.filterNot { CoreTheme.read(it)?.name == name }.toSet()
    /** The same name replaces. */
    fun save(theme: CoreTheme) = viewModelScope.launch {
        settings.update { it.copy(coreLooks = (without(it.coreLooks, theme.name) + theme.write()).toList().takeLast(MOST).toSet(), coreLook = theme.write()) }
        draft.value = theme; notice.value = R.string.looks_saved
    }
    fun delete(theme: CoreTheme) = viewModelScope.launch { settings.update { it.copy(coreLooks = without(it.coreLooks, theme.name)) } }

    fun open(from: Uri) = viewModelScope.launch {
        val text = try {
            // Only the first letters are read, because a real look is small.
            withContext(Dispatchers.IO) { (context.contentResolver.openInputStream(from) ?: throw IOException()).use { String(it.readNBytes(CoreTheme.MOST_LETTERS + 1)) } }
        } catch (e: IOException) { ErrorLog.note("look", e); "" } catch (e: SecurityException) { ErrorLog.note("look", e); "" }
        val theme = CoreTheme.read(text)
        if (theme != null) draft.value = theme
        notice.value = if (theme == null) R.string.looks_bad else R.string.looks_opened
    }

    suspend fun file(theme: CoreTheme): Intent? = try {
        val uri = withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "looks").apply { mkdirs() }, theme.name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().ifEmpty { "look" } + ".ultronlook")
            file.writeText(theme.write())
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }
        Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: IOException) { ErrorLog.note("look", e); notice.value = R.string.looks_bad; null } catch (e: IllegalArgumentException) { ErrorLog.note("look", e); notice.value = R.string.looks_bad; null }

    private companion object { const val MOST = 30 }
}

private class Swatch(val color: Int, hebrew: String, english: String) { val name = LocalizedText(hebrew, english) }
private val COLORS = listOf(
    Swatch(0xE5322D, "אדום", "Red"), Swatch(0xFF6A3D, "כתום", "Orange"), Swatch(0xE59A1C, "ענבר", "Amber"), Swatch(0xC9C22B, "צהוב", "Yellow"), Swatch(0x3FA65A, "ירוק", "Green"), Swatch(0x1FB5A8, "טורקיז", "Teal"),
    Swatch(0x2F9BFF, "תכלת", "Sky blue"), Swatch(0x3B5BFF, "כחול", "Blue"), Swatch(0x8A4DFF, "סגול", "Purple"), Swatch(0xD0104C, "ארגמן", "Crimson"), Swatch(0xF25CA2, "ורוד", "Pink"), Swatch(0xD9DDE2, "לבן", "White"),
)
private val METALS = listOf(Swatch(0xC9CDD2, "כסף", "Silver"), Swatch(0xE2C36B, "זהב", "Gold"), Swatch(0xD49A78, "נחושת", "Copper"), Swatch(0x8D949C, "פלדה", "Steel"), Swatch(0xF3F1F1, "לבן", "White"))

/** A design screen for the core. Everything is shown at once in the picture above. */
@Composable
fun ThemeStudioScreen(onBack: () -> Unit, viewModel: ThemeStudioViewModel = hiltViewModel()) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val used by viewModel.used.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var state by rememberSaveable { mutableStateOf(CoreState.IDLE) }
    var sharing by androidx.compose.runtime.remember { mutableStateOf<CoreTheme?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val language = screenLanguage()
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::open) }
    androidx.compose.runtime.LaunchedEffect(sharing) { sharing?.let { theme -> viewModel.file(theme)?.let { context.startActivity(Intent.createChooser(it, null)) }; sharing = null } }
    fun change(edit: (CoreTheme) -> CoreTheme) { viewModel.notice.value = null; viewModel.draft.value = edit(draft) }

    Page(R.string.looks_title, onBack) {
        CompositionLocalProvider(LocalLook provides LocalLook.current.copy(theme = draft, festive = null)) { UltronCore(state, Modifier.align(Alignment.CenterHorizontally), 230.dp) }
        notice?.let { Text(stringResource(it)) }
        Panel {
            SectionTitle(R.string.looks_shape)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CoreShape.entries.forEach { shape -> FilterChip(draft.shape == shape, { change { it.copy(shape = shape) } }, { Text(shape.title.inLanguage(language)) }, Modifier.heightIn(min = 48.dp)) } }
            SectionTitle(R.string.looks_color)
            Swatches(COLORS, draft.color) { color -> change { it.copy(color = color) } }
            SectionTitle(R.string.looks_metal)
            Swatches(METALS, draft.metal) { color -> change { it.copy(metal = color) } }
            Amount(R.string.looks_glow, draft.glow, 0f..2f) { value -> change { it.copy(glow = value) } }
            Amount(R.string.looks_speed, draft.speed, 0.3f..2.5f) { value -> change { it.copy(speed = value) } }
            Amount(R.string.looks_particles, draft.particles.toFloat(), 0f..CoreTheme.MOST_PARTICLES.toFloat()) { value -> change { it.copy(particles = value.toInt()) } }
        }
        Panel {
            SectionTitle(R.string.looks_states)
            Hint(stringResource(R.string.looks_states_note))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CoreState.entries.forEach { one -> FilterChip(state == one, { state = one }, { Text(stringResource(one.label)) }, Modifier.heightIn(min = 48.dp)) } }
            val key = LookState.valueOf(state.name)
            val own = draft.state(key)
            fun set(look: StateLook) = change { it.copy(states = if (look == StateLook()) it.states - key else it.states + (key to look)) }
            Swatches(COLORS, own.color) { color -> set(own.copy(color = color)) }
            TextButton({ set(own.copy(color = null)) }, Modifier.heightIn(min = 48.dp), enabled = own.color != null) { Text(stringResource(R.string.looks_state_same)) }
            Amount(R.string.looks_glow, own.glow, 0f..2f) { set(own.copy(glow = it)) }
            Amount(R.string.looks_speed, own.speed, 0.3f..2.5f) { set(own.copy(speed = it)) }
        }
        Panel {
            var name by rememberSaveable(draft.name) { mutableStateOf(draft.name) }
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.looks_name)) }, singleLine = true)
            BigButton(R.string.looks_save, enabled = name.isNotBlank()) { viewModel.save(draft.copy(name = name.trim())) }
            OutlinedButton({ opener.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.looks_open)) }
            OutlinedButton({ viewModel.use(null) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = used != null) { Text(stringResource(R.string.looks_default)) }
            Hint(stringResource(R.string.looks_note))
        }
        saved.forEach { theme ->
            Panel {
                Text(theme.name, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ viewModel.use(theme) }, Modifier.heightIn(min = 48.dp), enabled = used != theme) { Text(stringResource(R.string.looks_use)) }
                    OutlinedButton({ sharing = theme }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.looks_share)) }
                    OutlinedButton({ viewModel.delete(theme) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}

@Composable
private fun Swatches(all: List<Swatch>, chosen: Int?, pick: (Int) -> Unit) {
    val language = screenLanguage()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { swatch ->
            val on = swatch.color == chosen
            Box(Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { pick(swatch.color) }.semantics { contentDescription = swatch.name.inLanguage(language) }.border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface, CircleShape), Alignment.Center) {
                Box(Modifier.size(34.dp).background(rgb(Readable.bright(swatch.color)), CircleShape))
            }
        }
    }
}

@Composable
private fun Amount(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
    val name = stringResource(label)
    Text(name)
    Row { Slider(value, change, Modifier.semantics { contentDescription = name }, valueRange = range) }
}
