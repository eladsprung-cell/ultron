package app.ultron.assistant.ui.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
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
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.messages.CatchUp
import app.ultron.assistant.core.messages.CatchUpPoint
import app.ultron.assistant.core.messages.GroupReport
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CatchUpViewModel @Inject constructor(catchUp: CatchUp, private val registry: ActionRegistry, private val texts: SpokenTexts) : ViewModel() {
    val reports = catchUp.reports
    val notice = MutableStateFlow<String?>(null)
    val question = MutableStateFlow<PendingAction?>(null)

    fun run(id: String, arguments: Map<String, Any>) { viewModelScope.launch { show(registry.run(id, arguments, byUser = true)) } }
    fun answer(yes: Boolean) {
        val pending = question.value ?: return
        question.value = null
        if (yes) viewModelScope.launch { show(registry.confirm(pending)) }
    }
    private fun show(result: ActionResult) { if (result is ActionResult.ConfirmationRequired) question.value = result.pending else notice.value = texts.result(result, texts.screenLanguage) }
}

/** The details behind "what did I miss in the group": each point opens the real messages. */
@Composable
fun CatchUpScreen(onBack: () -> Unit, viewModel: CatchUpViewModel = hiltViewModel()) {
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var replying by remember { mutableStateOf<GroupReport?>(null) }
    Page(R.string.catch_up_title, onBack) {
        Hint(stringResource(R.string.catch_up_limits))
        notice?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary) }
        if (reports.isEmpty()) Hint(stringResource(R.string.catch_up_empty))
        reports.forEach { report ->
            Panel {
                Text(report.group, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Hint(stringResource(R.string.catch_up_count, report.messages.size, clock(report.messages.first().time)))
                Hint(stringResource(if (report.byCloud) R.string.catch_up_by_cloud else R.string.catch_up_by_rules))
                report.points.forEach { Point(it, viewModel) }
                Originals(report, stringResource(R.string.catch_up_all))
                OutlinedButton({ replying = report }, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.catch_up_reply)) }
            }
        }
    }
    replying?.let { report ->
        ReplyDialog(report.group, { replying = null }) { text -> replying = null; viewModel.run("message_reply", mapOf("contact" to report.group, "message" to text)) }
    }
    question?.let { pending ->
        androidx.compose.material3.AlertDialog(
            { viewModel.answer(false) }, title = { Text(pending.question.inLanguage(language)) },
            confirmButton = { TextButton({ viewModel.answer(true) }) { Text(stringResource(R.string.yes)) } }, dismissButton = { TextButton({ viewModel.answer(false) }) { Text(stringResource(R.string.no)) } },
        )
    }
}

@Composable
private fun clock(time: Long) = androidx.compose.ui.platform.LocalContext.current.let { context ->
    android.text.format.DateUtils.formatDateTime(context, time, android.text.format.DateUtils.FORMAT_SHOW_TIME or if (android.text.format.DateUtils.isToday(time)) 0 else android.text.format.DateUtils.FORMAT_SHOW_DATE)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Point(point: CatchUpPoint, viewModel: CatchUpViewModel) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val language = screenLanguage()
    var open by rememberSaveable(point.text) { mutableStateOf(false) }
    TextButton({ open = !open }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Text(LocalizedText(point.kind.hebrew, point.kind.english).inLanguage(language), style = MaterialTheme.typography.labelLarge)
            Text(point.text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
            Hint(point.senders.take(3).joinToString(", "))
        }
    }
    if (open) point.messages.forEach { Original(it) }
    point.time?.let { time ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ viewModel.run("reminder_set", mapOf("text" to point.text.take(120), "time" to time.time.withNano(0).toString())) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.catch_up_remind)) }
            OutlinedButton({ viewModel.run("calendar_add", mapOf("title" to point.text.take(80), "time" to (if (time.onlyDay) time.time.toLocalDate() else time.time.withNano(0)).toString())) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.catch_up_calendar)) }
        }
    }
}

@Composable
private fun Originals(report: GroupReport, label: String) {
    var open by rememberSaveable(report.group) { mutableStateOf(false) }
    TextButton({ open = !open }, Modifier.heightIn(min = 48.dp)) { Text(label) }
    if (open) report.messages.takeLast(100).forEach { Original(it) }
}

@Composable
private fun Original(message: app.ultron.assistant.core.messages.ChatMessage) = Column {
    Hint("${message.sender} · ${clock(message.time)}")
    Text(message.text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
}

@Composable
private fun ReplyDialog(group: String, close: () -> Unit, send: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        close, title = { Text(stringResource(R.string.catch_up_reply_to, group)) },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)) },
        confirmButton = { TextButton({ send(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.chat_send)) } }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
    )
}
