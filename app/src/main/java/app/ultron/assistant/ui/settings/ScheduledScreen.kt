package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import app.ultron.assistant.core.routine.IfThen
import app.ultron.assistant.core.routine.IfThens
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Messages that wait for their time. A change goes through the registry, so it needs a new yes to the exact words. */
@HiltViewModel
class ScheduledViewModel @Inject constructor(private val rules: IfThens, private val actions: ActionRegistry) : ViewModel() {
    val all = rules.all.map { all -> all.filter { it.scheduled && rules.live(it) } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val question = MutableStateFlow<PendingAction?>(null)
    val message = MutableStateFlow<LocalizedText?>(null)

    fun cancel(rule: IfThen) = viewModelScope.launch { rules.cancel(rule) }
    fun change(rule: IfThen, text: String, time: String) = viewModelScope.launch {
        val values = mapOf("contact" to rule.toName, "number" to rule.toNumber, "app" to rule.app, "message" to text.trim(), "at" to time, "replaces" to rule.id.toDouble()).filterValues { it != "" }
        show(actions.run("message_schedule", values, byUser = true, alwaysConfirm = true))
    }
    fun answer(yes: Boolean) = viewModelScope.launch { val asked = question.value ?: return@launch; question.value = null; if (yes) show(actions.confirm(asked)) }
    private fun show(result: ActionResult) {
        when (result) {
            is ActionResult.ConfirmationRequired -> { message.value = null; question.value = result.pending }
            is ActionResult.Done -> message.value = result.message
            is ActionResult.Failed -> message.value = result.reason
            is ActionResult.NotUnderstood -> message.value = result.reason
            else -> message.value = LocalizedText("זה לא הסתדר. ההודעה הקודמת נשארה.", "That did not work. The earlier message stays.")
        }
    }
}

@Composable
fun ScheduledScreen(onBack: () -> Unit, viewModel: ScheduledViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val language = screenLanguage()
    Page(R.string.sendlater_title, onBack) {
        Hint(stringResource(R.string.sendlater_how))
        message?.let { Text(it.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary) }
        question?.let { asked ->
            Panel {
                Text(asked.question.inLanguage(language), Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.titleMedium)
                BigButton(R.string.yes) { viewModel.answer(true) }
                OutlinedButton({ viewModel.answer(false) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.no)) }
            }
        }
        if (all.isEmpty()) Hint(stringResource(R.string.sendlater_none))
        all.forEach { rule ->
            key(rule.id) {
                Panel {
                    var text by rememberSaveable { mutableStateOf(rule.text) }
                    var time by rememberSaveable { mutableStateOf(IfThen.at(rule.time).withSecond(0).withNano(0).toString().replace('T', ' ')) }
                    val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                    Text(rule.words().inLanguage(language), style = MaterialTheme.typography.bodyLarge)
                    OutlinedTextField(text, { text = it.take(1_000) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.sendlater_text)) }, textStyle = style)
                    OutlinedTextField(time, { time = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.sendlater_time)) }, textStyle = style, singleLine = true)
                    BigButton(R.string.sendlater_change, enabled = text.isNotBlank() && time.isNotBlank() && question == null) { viewModel.change(rule, text, time) }
                    OutlinedButton({ viewModel.cancel(rule) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.sendlater_cancel)) }
                }
            }
        }
    }
}
