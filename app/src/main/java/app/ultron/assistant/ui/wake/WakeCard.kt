package app.ultron.assistant.ui.wake

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.chat.MissingHearing
import app.ultron.assistant.ui.chat.message
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.lists.screenLanguage
import kotlinx.coroutines.delay

private const val READING_MILLIS = 2_500L
private const val CHOOSING_MILLIS = 12_000L

internal fun ChatState.isIdle(speaking: Boolean) = !listening && !thinking && !working && !speaking && answer == null && question == null

internal fun ChatState.core(speaking: Boolean) = when {
    listening -> CoreState.LISTENING
    thinking -> CoreState.THINKING
    speaking -> CoreState.SPEAKING
    working && question == null -> CoreState.THINKING
    failed || speechError != null -> CoreState.ERROR
    else -> CoreState.IDLE
}

/** The glowing core with what was heard and answered. Closes itself shortly after everything is done. */
@Composable
fun WakeCard(engine: ChatEngine, onClose: () -> Unit) {
    val state by engine.state.collectAsStateWithLifecycle()
    val speaking by engine.speaking.collectAsStateWithLifecycle()
    val idle = state.isIdle(speaking)
    LaunchedEffect(idle, state.missingHearing) {
        if (idle) {
            // A button needs time to be read and pressed.
            delay(if (state.missingHearing.isEmpty()) READING_MILLIS else CHOOSING_MILLIS)
            onClose()
        }
    }
    WakeContent(state, speaking, engine::answerQuestion, { if (idle) engine.listen() else engine.stop() }, engine::fetchHearing, { app.ultron.assistant.ui.core.Subtitles(engine.spoken, state.replyIsPrivate) }) {
        engine.stop()
        onClose()
    }
}

@Composable
internal fun WakeContent(state: ChatState, speaking: Boolean, answer: (Int?) -> Unit, tapCore: () -> Unit = {}, fetch: (Language) -> Unit = {}, subtitles: @Composable () -> Unit = {}, close: () -> Unit) = Surface(
    Modifier.padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
    shape = RoundedCornerShape(32.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    contentColor = MaterialTheme.colorScheme.onSurface,
) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        UltronCore(
            state.core(speaking),
            Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(if (state.isIdle(speaking)) R.string.chat_speak else R.string.chat_stop), role = Role.Button, onClick = tapCore),
            150.dp,
        )
        subtitles()
        val question = state.question
        val language = screenLanguage()
        val text = question?.text?.inLanguage(language) ?: state.answer ?: state.speechError?.let { stringResource(it.message()) }
            ?: state.reply ?: state.heard.ifBlank { stringResource(R.string.core_listening) }
        Text(
            text,
            Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
        )
        state.situation?.takeIf { question == null && state.reply != null }?.let {
            Text("${it.title.inLanguage(language)}: ${it.does.inLanguage(language)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        }
        if (question != null && question.options.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { BigButton(R.string.yes) { answer(0) } }
                Box(Modifier.weight(1f)) { BigButton(R.string.no) { answer(null) } }
            }
        }
        if (question == null) MissingHearing(state, fetch)
        question?.options?.forEachIndexed { i, option ->
            OutlinedButton({ answer(i) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("${i + 1}. ${option.inLanguage(language)}") }
        }
        TextButton(close, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.close)) }
    }
}

/** The small window that a tap on the chat widget opens, because a widget cannot have a text field. */
@Composable
internal fun TypeCard(send: (String) -> Unit, close: () -> Unit) = Surface(
    Modifier.padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun go() { if (text.isNotBlank()) send(text) }
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text(stringResource(R.string.widget_type)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { go() }), maxLines = 4,
        )
        BigButton(R.string.chat_send, enabled = text.isNotBlank(), onClick = ::go)
        TextButton(close, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.close)) }
    }
}
