package app.ultron.assistant.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow

/** The 20 real tasks. What happened is written down only when the user taps it. */
@HiltViewModel
class ControlTestViewModel @Inject constructor(@ApplicationContext context: Context, private val engine: ChatEngine, counter: RequestCounter) : ViewModel() {
    private val file = context.getSharedPreferences("app_tests", Context.MODE_PRIVATE)
    val tasks = read("app_tests.txt")
    /** Tasks to teach. Their results stand after those of the others. */
    val taught = read("taught_tests.txt")
    private fun read(name: String): List<LocalizedText> = checkNotNull(javaClass.classLoader?.getResource(name)).readText().lines()
        .filter { '|' in it }.map { LocalizedText(it.substringAfter('|').trim(), it.substringBefore('|').trim()) }
    /** For each task one letter for every try: + worked, - failed. */
    val results = MutableStateFlow((tasks.indices + taught.indices.map { it + TAUGHT }).associateWith { file.getString("$it", "").orEmpty() })
    val requests = counter.today

    fun start(sentence: String) = engine.send(sentence, spoken = true)

    fun record(task: Int, worked: Boolean) = save(task, (results.value.getValue(task) + if (worked) "+" else "-").take(TRIES))
    fun undo(task: Int) = save(task, results.value.getValue(task).dropLast(1))
    private fun save(task: Int, text: String) {
        file.edit { putString("$task", text) }
        results.value += task to text
    }

    companion object { const val TRIES = 5; const val TAUGHT = 100 }
}

@Composable
fun ControlScreen(onBack: () -> Unit, openTests: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), tests: ControlTestViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val requests by tests.requests.collectAsStateWithLifecycle()
    Page(R.string.settings_control, onBack) {
        Panel {
            SectionTitle(R.string.control_how)
            Text(stringResource(R.string.control_intro))
        }
        Panel {
            SwitchRow(R.string.control_text, R.string.control_text_note, settings.screenToCloud == true) { on -> viewModel.change { it.copy(screenToCloud = on) } }
            SwitchRow(R.string.control_pictures, R.string.control_pictures_note, settings.screenshotsAllowed) { on -> viewModel.change { it.copy(screenshotsAllowed = on) } }
        }
        Panel { Text(stringResource(R.string.control_requests, requests)) }
        Panel {
            SectionTitle(R.string.control_never)
            Text(stringResource(R.string.control_never_text))
        }
        OutlinedButton(openTests, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.control_tests)) }
    }
}

@Composable
fun ControlTestScreen(onBack: () -> Unit, viewModel: ControlTestViewModel = hiltViewModel()) {
    val all by viewModel.results.collectAsStateWithLifecycle()
    val results = all.filterKeys { it < ControlTestViewModel.TAUGHT }
    val language = screenLanguage()
    val tries = results.values.sumOf { it.length }
    val worked = results.values.sumOf { all -> all.count { it == '+' } }
    Page(R.string.control_tests, onBack) {
        Panel {
            Text(stringResource(R.string.tests_intro))
            Text(
                if (tries == 0) stringResource(R.string.tests_none) else stringResource(R.string.tests_result, worked, tries, viewModel.tasks.size * ControlTestViewModel.TRIES),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        viewModel.tasks.forEachIndexed { i, task ->
            TestResultRow(i, i, task, results.getValue(i), viewModel) { Button({ viewModel.start(task.inLanguage(language)) }) { Text(stringResource(R.string.tests_start)) } }
        }
    }
}

/** One task, and what happened each time. Nothing is written down before the user taps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestResultRow(number: Int, key: Int, task: LocalizedText, done: String, viewModel: ControlTestViewModel, start: @Composable () -> Unit = {}) = Panel {
    Text("${number + 1}. ${task.inLanguage(screenLanguage())}", style = MaterialTheme.typography.titleMedium)
    Hint(stringResource(R.string.tests_tries, done.count { it == '+' }, done.length))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        start()
        if (done.length < ControlTestViewModel.TRIES) {
            OutlinedButton({ viewModel.record(key, true) }) { Text(stringResource(R.string.tests_worked)) }
            OutlinedButton({ viewModel.record(key, false) }) { Text(stringResource(R.string.tests_failed)) }
        }
    }
    if (done.isNotEmpty()) OutlinedButton({ viewModel.undo(key) }) { Text(stringResource(R.string.tests_undo)) }
}
