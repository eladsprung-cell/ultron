package app.ultron.assistant.ui.phonetest

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.ui.nav.SettingsRoute
import app.ultron.assistant.R
import app.ultron.assistant.core.phonetest.PHONE_TESTS
import app.ultron.assistant.core.phonetest.PhoneTest
import app.ultron.assistant.core.phonetest.PhoneTestBook
import app.ultron.assistant.core.phonetest.PhoneTestReport
import app.ultron.assistant.core.phonetest.SelfCheck
import app.ultron.assistant.core.phonetest.SelfChecks
import app.ultron.assistant.core.phonetest.TestAnswer
import app.ultron.assistant.core.phonetest.TestResult
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class PhoneTestViewModel @Inject constructor(private val book: PhoneTestBook, private val selfChecks: SelfChecks, private val maker: PhoneTestReport) : ViewModel() {
    val results = book.results
    /** Null while the app is still checking. */
    val checks = MutableStateFlow<List<SelfCheck>?>(null)
    val report = MutableStateFlow<String?>(null)
    private var checking: Job? = null

    fun check() {
        if (checking?.isActive == true) return
        checking = viewModelScope.launch { checks.value = selfChecks.run() }
    }

    fun answer(test: PhoneTest, answer: TestAnswer, note: String) = book.answer(test.id, answer, note)
    fun startOver() = book.startOver()
    fun makeReport() { viewModelScope.launch { report.value = maker.text(checks.value ?: selfChecks.run()) } }
    fun closeReport() { report.value = null }
}

@Composable
fun PhoneTestScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: PhoneTestViewModel = hiltViewModel()) {
    val results by viewModel.results.collectAsStateWithLifecycle()
    val checks by viewModel.checks.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    var long by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    // The user leaves for each test, and something may have changed.
    LifecycleResumeEffect(viewModel) {
        viewModel.check()
        onPauseOrDispose { }
    }
    val tests = PHONE_TESTS.filter { it.long == long }
    val current = tests.find { it.id == chosen } ?: tests.firstOrNull { it.id !in results }

    Page(R.string.phone_test, onBack = { if (report != null) viewModel.closeReport() else onBack() }) {
        report?.let { Report(it, viewModel::closeReport); return@Page }
        Panel {
            val done = tests.count { it.id in results }
            Text(stringResource(if (long) R.string.phone_test_progress_long else R.string.phone_test_progress, done, tests.size), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator({ done.toFloat() / tests.size }, Modifier.fillMaxWidth())
            Hint(stringResource(R.string.phone_test_how))
            OutlinedButton({ open(SettingsRoute.HEARING_TEST) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.accuracy_open)) }
        }
        if (current != null) TestCard(current, results[current.id], open) { answer, note ->
            viewModel.answer(current, answer, note)
            chosen = null
        } else Panel { Text(stringResource(R.string.phone_test_done)) }
        BigButton(R.string.phone_test_copy, onClick = viewModel::makeReport)
        OutlinedButton({ long = !long; chosen = null }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(if (long) R.string.phone_test_short else R.string.phone_test_long)) }
        Checks(checks, open)
        Panel {
            SectionTitle(R.string.phone_test_all)
            val language = screenLanguage()
            tests.forEachIndexed { i, test ->
                Row(Modifier.fillMaxWidth().clickable { chosen = test.id }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${i + 1}. ${test.title.inLanguage(language)}", Modifier.weight(1f))
                    Hint(stringResource(results[test.id]?.answer.label()))
                }
            }
            if (results.isNotEmpty()) {
                if (asking) {
                    Text(stringResource(R.string.phone_test_again_sure))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton({ viewModel.startOver(); asking = false; chosen = null }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.yes)) }
                        TextButton({ asking = false }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.no)) }
                    }
                } else TextButton({ asking = true }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.phone_test_again)) }
            }
        }
    }
}

private fun TestAnswer?.label() = when (this) {
    TestAnswer.WORKS -> R.string.phone_test_works
    TestAnswer.BROKEN -> R.string.phone_test_broken
    TestAnswer.SKIPPED -> R.string.phone_test_skipped
    null -> R.string.phone_test_none
}

@Composable
private fun TestCard(test: PhoneTest, before: TestResult?, open: (String) -> Unit, answer: (TestAnswer, String) -> Unit) = Panel {
    val language = screenLanguage()
    var note by rememberSaveable(test.id) { mutableStateOf(before?.note.orEmpty()) }
    Text(test.title.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
    Text(test.todo.inLanguage(language))
    test.say?.let { Text("\"${it.inLanguage(language)}\"", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
    Hint(stringResource(R.string.phone_test_expect))
    Text(test.expect.inLanguage(language))
    test.route?.let { route -> OutlinedButton({ open(route) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.phone_test_open)) } }
    OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.phone_test_note)) }, maxLines = 4)
    Hint(stringResource(R.string.phone_test_note_hint))
    BigButton(R.string.phone_test_works) { answer(TestAnswer.WORKS, note) }
    OutlinedButton({ answer(TestAnswer.BROKEN, note) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.phone_test_broken)) }
    TextButton({ answer(TestAnswer.SKIPPED, note) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.phone_test_skip)) }
}

@Composable
private fun Checks(checks: List<SelfCheck>?, open: (String) -> Unit) = Panel {
    SectionTitle(R.string.phone_test_auto)
    if (checks == null) { Text(stringResource(R.string.phone_test_checking)); return@Panel }
    val language = screenLanguage()
    checks.sortedBy { it.good }.forEach { check ->
        val route = check.route.takeIf { !check.good }
        Row(Modifier.fillMaxWidth().then(if (route != null) Modifier.clickable { open(route) } else Modifier).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (check.good) "✓" else if (check.optional) "–" else "✗", color = MaterialTheme.colorScheme.run { if (check.good) onSurfaceVariant else primary }, style = MaterialTheme.typography.titleMedium)
            Column(Modifier.weight(1f)) {
                Text(check.title.inLanguage(language))
                Hint(check.note.inLanguage(language))
            }
        }
    }
}

@Composable
private fun Report(text: String, close: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(text) { copied = false }
    Text(stringResource(R.string.phone_test_report_how))
    BigButton(R.string.feedback_copy) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultron", text)); copied = true }
    if (copied) Text(stringResource(R.string.feedback_copied), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Panel { SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall) } }
    TextButton(close, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.close)) }
}
