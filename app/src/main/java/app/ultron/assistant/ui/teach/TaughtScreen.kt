package app.ultron.assistant.ui.teach

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.teach.StepKind
import app.ultron.assistant.core.teach.Taught
import app.ultron.assistant.core.teach.TaughtStep
import app.ultron.assistant.core.teach.TaughtTask
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.core.teach.Teacher
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.settings.ControlTestViewModel
import app.ultron.assistant.ui.settings.TestResultRow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
class TaughtViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context, private val taught: TaughtTasks, private val teacher: Teacher, private val tasks: AppTasks, private val device: DeviceState, settings: SettingsStore,
) : ViewModel() {
    val all = taught.all
    val teaching = teacher.state
    val on = settings.settings.map { it.teachTasks }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val open = MutableStateFlow<TaughtTask?>(null)
    val notice = MutableStateFlow<Int?>(null)

    init { taught.begin() }

    fun allowed() = device.isGranted(AppPermission.ACCESSIBILITY)
    fun appName(app: String) = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
    fun start() = teacher.start()
    fun forget() = teacher.cancel()
    fun save(task: TaughtTask) = viewModelScope.launch { taught.save(task); if (task.id == 0L) teacher.cancel(); open.value = null }
    fun delete(task: TaughtTask) = viewModelScope.launch { taught.delete(task.id); open.value = null }
    fun run(task: TaughtTask, parts: Map<String, String>) = tasks.runTaught(task, parts)
    fun again(task: TaughtTask, index: Int) { teacher.repair(task.id, index); notice.value = R.string.taught_again_how }

    fun export(task: TaughtTask, to: Uri) = viewModelScope.launch {
        notice.value = try {
            withContext(Dispatchers.IO) { (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException()).use { it.write(Taught.export(task).toByteArray()) } }
            R.string.taught_exported
        } catch (e: IOException) { ErrorLog.note("taught", e); R.string.taught_file_failed }
    }

    fun import(from: Uri) = viewModelScope.launch {
        val text = try {
            withContext(Dispatchers.IO) { (context.contentResolver.openInputStream(from) ?: throw IOException()).use { input ->
                // A file that is too big is not a task. Reading it whole could fill the memory.
                val room = ByteArray(MOST_BYTES)
                var size = 0
                while (size < room.size) { val more = input.read(room, size, room.size - size); if (more < 0) break; size += more }
                String(room, 0, size)
            } }
        } catch (e: IOException) { ErrorLog.note("taught", e); "" }
        val task = Taught.import(text)
        if (task == null) notice.value = R.string.taught_file_failed else open.value = task.copy(id = taught.save(task))
    }

    private companion object { const val MOST_BYTES = 200_000 }
}

@Composable
fun TaughtScreen(onBack: () -> Unit, viewModel: TaughtViewModel = hiltViewModel(), tests: ControlTestViewModel = hiltViewModel()) {
    val results by tests.results.collectAsStateWithLifecycle()
    val tasks by viewModel.all.collectAsStateWithLifecycle()
    val teaching by viewModel.teaching.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var sharing by remember { mutableStateOf<TaughtTask?>(null) }
    var starting by remember { mutableStateOf<TaughtTask?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::import) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to -> val task = sharing; sharing = null; if (to != null && task != null) viewModel.export(task, to) }
    fun run(task: TaughtTask) { if (task.parts.isEmpty()) viewModel.run(task, emptyMap()) else starting = task }

    val fresh = if (teaching.finished) TaughtTask(name = "", steps = Taught.write(teaching.steps)) else null
    val editing = open ?: fresh
    Page(R.string.taught_title, onBack) {
        notice?.let { Panel { Text(stringResource(it)) } }
        if (editing != null) {
            teaching.stopped?.takeIf { open == null }?.let { Panel { Text(it.inLanguage(screenLanguage())) } }
            StepEditor(editing, viewModel::appName, viewModel::save, { if (open != null) viewModel.open.value = null else viewModel.forget() }, { viewModel.again(editing, it) })
        } else {
            Panel {
                Text(stringResource(R.string.taught_what))
                Hint(stringResource(R.string.taught_privacy))
                if (viewModel.allowed()) BigButton(R.string.taught_start, enabled = viewModel.on.collectAsStateWithLifecycle().value) { viewModel.start() } else Hint(stringResource(R.string.taught_needs))
                if (teaching.recording) Hint(stringResource(R.string.taught_recording))
                OutlinedButton({ importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.taught_import)) }
            }
            if (tasks?.isEmpty() == true) Hint(stringResource(R.string.taught_none))
            tasks.orEmpty().forEach { task ->
                TaskPanel(task, { run(task) }, { viewModel.open.value = task }, { sharing = task }, { viewModel.delete(task) })
            }
            Panel {
                SectionTitle(R.string.taught_ideas)
                Hint(stringResource(R.string.taught_ideas_note))
            }
            tests.taught.forEachIndexed { i, task -> TestResultRow(i, i + ControlTestViewModel.TAUGHT, task, results.getValue(i + ControlTestViewModel.TAUGHT), tests) }
        }
    }
    sharing?.let { task ->
        val language = screenLanguage()
        AlertDialog(
            { sharing = null }, { TextButton({ exporter.launch("${task.name.filter(Char::isLetterOrDigit).ifEmpty { "task" }}.json") }) { Text(stringResource(R.string.taught_export)) } },
            dismissButton = { TextButton({ sharing = null }) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.taught_inside)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Hint(stringResource(R.string.taught_inside_note)); Taught.forSharing(task.list).forEachIndexed { i, step -> Text("${i + 1}. ${step.words(viewModel::appName).inLanguage(language)}") } } },
        )
    }
    starting?.let { task ->
        val values = remember(task.id) { mutableStateMapOf<String, String>() }
        AlertDialog(
            { starting = null }, { TextButton({ starting = null; viewModel.run(task, values.toMap()) }, enabled = task.parts.all { !values[it].isNullOrBlank() }) { Text(stringResource(R.string.taught_run)) } },
            dismissButton = { TextButton({ starting = null }) { Text(stringResource(R.string.close)) } }, title = { Text(task.name) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { task.parts.forEach { part -> OutlinedTextField(values[part].orEmpty(), { values[part] = it }, label = { Text(part) }, singleLine = true) } } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskPanel(task: TaughtTask, run: () -> Unit, edit: () -> Unit, share: () -> Unit, delete: () -> Unit) = Panel {
    SectionTitleText(task.name)
    Hint(stringResource(R.string.taught_count, task.list.size, task.worked, task.runs))
    if (!task.approved) Hint(stringResource(R.string.taught_not_approved))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (task.approved) OutlinedButton(run, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taught_run)) }
        OutlinedButton(edit, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (task.approved) R.string.taught_steps else R.string.taught_read)) }
        if (task.approved) OutlinedButton(share, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taught_share)) }
        OutlinedButton(delete, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
    }
}

@Composable
private fun SectionTitleText(text: String) = Text(text, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)

/** Every step in plain words. Nothing is saved until the user says so. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepEditor(task: TaughtTask, appName: (String) -> String, save: (TaughtTask) -> Unit, cancel: () -> Unit, again: (Int) -> Unit) {
    val language = screenLanguage()
    var name by rememberSaveable(task.id) { mutableStateOf(task.name) }
    var saved by rememberSaveable(task.id, task.steps) { mutableStateOf(task.steps) }
    val steps = Taught.read(saved)
    fun change(new: List<TaughtStep>) { saved = Taught.write(new) }
    Panel {
        if (!task.approved) Text(stringResource(R.string.taught_foreign))
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.taught_name)) }, singleLine = true)
        Hint(stringResource(R.string.taught_name_note))
        TaughtTasks.shortcut(steps)?.let { Text(it.inLanguage(language)) }
        if (steps.isEmpty()) Text(stringResource(R.string.taught_empty))
    }
    steps.forEachIndexed { index, step ->
        Panel {
            Text("${index + 1}. ${step.words(appName).inLanguage(language)}")
            if (step.kind == StepKind.TYPE || step.kind == StepKind.TAP) {
                // "Dani" may be Dani every time, or somebody else each time.
                var asking by rememberSaveable(index, step.part) { mutableStateOf(step.part) }
                Hint(stringResource(if (step.part.isEmpty()) R.string.taught_same else R.string.taught_changes))
                OutlinedTextField(asking, { asking = it.filter { c -> c.isLetterOrDigit() || c == ' ' }.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.taught_part)) }, singleLine = true)
                if (asking.trim() != step.part) TextButton({ change(steps.mapIndexed { i, it -> if (i == index) it.copy(part = asking.trim()) else it }) }) { Text(stringResource(R.string.save)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton({ change(steps.toMutableList().also { it.add(index - 1, it.removeAt(index)) }) }, enabled = index > 0) { Text(stringResource(R.string.taught_up)) }
                TextButton({ change(steps.toMutableList().also { it.add(index + 1, it.removeAt(index)) }) }, enabled = index < steps.lastIndex) { Text(stringResource(R.string.taught_down)) }
                TextButton({ change(steps.toMutableList().also { it.add(index + 1, TaughtStep(StepKind.WAIT, seconds = 2)) }) }) { Text(stringResource(R.string.taught_wait)) }
                if (task.id != 0L && step.kind == StepKind.TAP) TextButton({ again(index) }) { Text(stringResource(R.string.taught_again)) }
                TextButton({ change(steps.filterIndexed { i, _ -> i != index }) }) { Text(stringResource(R.string.delete)) }
            }
        }
    }
    Panel {
        BigButton(if (task.approved) R.string.save else R.string.taught_approve, enabled = name.isNotBlank() && steps.isNotEmpty()) { save(task.copy(name = name.replace(",", " ").trim(), steps = saved, approved = true)) }
        OutlinedButton(cancel, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.cancel)) }
    }
}
