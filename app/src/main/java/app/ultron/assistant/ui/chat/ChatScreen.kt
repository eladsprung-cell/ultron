package app.ultron.assistant.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.brain.BrainError
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.chat.Question
import app.ultron.assistant.core.chat.message
import app.ultron.assistant.core.data.Message
import app.ultron.assistant.core.offline.hearingModel
import app.ultron.assistant.core.offline.megabytes
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.phone.openSettings
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.core.corePlay
import app.ultron.assistant.ui.lists.screenLanguage

@Composable
fun ChatScreen(openHistory: () -> Unit, openPermissions: () -> Unit, openCamera: () -> Unit, open: (String) -> Unit = {}, viewModel: ChatViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speaking by viewModel.speaking.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val looks by viewModel.looks.collectAsStateWithLifecycle()
    val hud by viewModel.hud.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Listening without the permission shows the explanation, so typing always stays possible.
    val askForMicrophone = rememberLauncherForActivityResult(RequestPermission()) { viewModel.listen() }
    val listen = {
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.listen() else askForMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }
    val busy = state.listening || state.thinking || state.answer != null || speaking
    // While Ultron speaks, a tap interrupts him and starts to listen.
    val tapCore = { if (busy && !speaking) viewModel.stop() else listen() }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopRow(openHistory) { viewModel.open(null) }
        if (messages.isEmpty() && state.answer == null) {
            if (app.ultron.assistant.ui.theme.LocalLook.current.big) BigHome(viewModel::send, open) { Core(state.core(speaking), 200, tapCore) } else if (hud) Hud(viewModel.desk, viewModel::send, open) { Core(state.core(speaking), 170, tapCore) } else Welcome(state.core(speaking), tapCore)
        } else {
            Conversation(messages, state.answer, busy, viewModel::retry, viewModel::search.takeIf { viewModel.canSearch }) { id -> state.cards[id]?.let { card -> val timers by viewModel.timers.collectAsStateWithLifecycle(); AnswerCardView(card, timers, open) } }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Core(state.core(speaking), 96, tapCore)
            }
        }
        app.ultron.assistant.ui.core.Subtitles(viewModel.spoken, state.replyIsPrivate, Modifier.padding(horizontal = 16.dp))
        Notices(state, viewModel::clearNotices)
        MissingHearing(state, viewModel::fetchHearing)
        val advice by viewModel.notificationAdvice.collectAsStateWithLifecycle()
        if (advice && !app.ultron.assistant.core.wake.isDefaultAssistant(androidx.compose.ui.platform.LocalContext.current)) NotificationAdvice(viewModel::closeAdvice)
        state.question?.let { QuestionCard(it, viewModel::answerQuestion) }
        if (state.missing.isNotEmpty()) Box(Modifier.padding(horizontal = 16.dp)) { BigButton(R.string.open_permissions, onClick = openPermissions) }
        InputRow(busy, viewModel::send, viewModel::stop, listen, openCamera.takeIf { looks })
    }
}

private fun ChatState.core(speaking: Boolean) = when {
    listening -> CoreState.LISTENING
    speaking -> CoreState.SPEAKING
    thinking || answer != null -> CoreState.THINKING
    failed || speechError != null -> CoreState.ERROR
    else -> CoreState.IDLE
}

@Composable
private fun TopRow(openHistory: () -> Unit, startNew: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
) {
    IconButton(openHistory) { Icon(painterResource(R.drawable.ic_history), stringResource(R.string.chat_history)) }
    IconButton(startNew) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.chat_new)) }
}

@Composable
private fun Core(state: CoreState, size: Int, onTap: () -> Unit) = UltronCore(
    state,
    Modifier.clip(CircleShape).corePlay(stringResource(if (state == CoreState.IDLE) R.string.chat_speak else R.string.chat_stop), onTap),
    size.dp,
)

@Composable
private fun ColumnScope.Welcome(core: CoreState, tapCore: () -> Unit) = Column(
    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Core(core, 220, tapCore)
    Text(stringResource(R.string.chat_hello), style = MaterialTheme.typography.headlineMedium)
    Text(
        stringResource(R.string.chat_hello_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ColumnScope.Conversation(messages: List<Message>, answer: String?, busy: Boolean, retry: () -> Unit, search: (() -> Unit)?, card: @Composable (Long) -> Unit) {
    val list = rememberLazyListState()
    // Follow new text, unless the user scrolled up to read.
    LaunchedEffect(messages.size, answer) {
        val last = list.layoutInfo.totalItemsCount - 1
        val seen = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (last >= 0 && (answer == null || seen >= last - 1)) list.scrollToItem(last, Int.MAX_VALUE / 2)
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
        list,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            val isLast = message == messages.last()
            Bubble(
                text = message.error?.let { stringResource(BrainError.valueOf(it).message()) } ?: message.text,
                fromUser = message.fromUser,
                isError = message.error != null,
                onPhone = message.onPhone,
                onRetry = retry.takeIf { isLast && !busy && !message.localOnly && !message.fromUser },
            )
            card(message.id)
            // The question can still be answered, just not by the AI.
            if (search != null && isLast && !busy && message.error != null && message.error != BrainError.OFFLINE.name) OutlinedButton(search) { Text(stringResource(R.string.chat_search_instead)) }
        }
        if (answer != null) item(key = "answer") { Bubble(answer, fromUser = false, showButtons = false) }
    }
}

@Composable
private fun Bubble(
    text: String,
    fromUser: Boolean,
    isError: Boolean = false,
    showButtons: Boolean = true,
    onPhone: Boolean? = null,
    onRetry: (() -> Unit)? = null,
) = Column(Modifier.fillMaxWidth(), horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start) {
    val context = LocalContext.current
    Surface(
        Modifier.widthIn(max = 520.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.run { if (fromUser) primaryContainer else surfaceContainerHigh },
    ) {
        SelectionContainer {
            Text(
                text,
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.run { if (isError) error else onSurface },
                // Each message follows its own language, whatever the language of the screen.
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            )
        }
    }
    if (!fromUser && showButtons) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            onPhone?.let { Hint(stringResource(if (it) R.string.chat_by_phone else R.string.chat_by_cloud)) }
            IconButton({ copy(context, text) }) {
                Icon(painterResource(R.drawable.ic_copy), stringResource(R.string.chat_copy), Modifier.size(20.dp))
            }
            if (onRetry != null) {
                IconButton(onRetry) {
                    Icon(painterResource(R.drawable.ic_retry), stringResource(R.string.chat_retry), Modifier.size(20.dp))
                }
            }
        }
    }
}

private fun copy(context: Context, text: String) =
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))

@Composable
private fun Notices(state: ChatState, clear: () -> Unit) {
    val text = when {
        state.listening -> state.heard.ifBlank { stringResource(R.string.chat_listening) }
        state.speechError != null -> stringResource(state.speechError.message())
        state.modelChange != null ->
            stringResource(R.string.chat_model_changed, state.modelChange.from, state.modelChange.to)
        else -> return
    }
    Text(
        text,
        Modifier.fillMaxWidth()
            .clickable(enabled = !state.listening, onClick = clear)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.run { if (state.listening) onSurface else error },
        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
        textAlign = TextAlign.Center,
    )
}

@Composable
internal fun QuestionCard(question: Question, answer: (Int?) -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Assertive },
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val language = screenLanguage()
        Text(question.text.inLanguage(language), style = MaterialTheme.typography.titleMedium)
        if (question.options.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { BigButton(R.string.yes) { answer(0) } }
                Box(Modifier.weight(1f)) { BigButton(R.string.no) { answer(null) } }
            }
        } else {
            question.options.forEachIndexed { i, option ->
                OutlinedButton({ answer(i) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("${i + 1}. ${option.inLanguage(language)}") }
            }
            TextButton({ answer(null) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun InputRow(busy: Boolean, send: (String) -> Unit, stop: () -> Unit, listen: () -> Unit, camera: (() -> Unit)?) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (camera != null) IconButton(camera, Modifier.size(56.dp)) { Icon(painterResource(R.drawable.ic_camera), stringResource(R.string.look_title)) }
        OutlinedTextField(
            text,
            { text = it },
            Modifier.weight(1f).heightIn(min = 56.dp),
            placeholder = { Hint(stringResource(R.string.chat_input)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            maxLines = 5,
            shape = RoundedCornerShape(28.dp),
        )
        val (icon, label, action) = when {
            text.isNotBlank() -> Triple(R.drawable.ic_send, R.string.chat_send) { send(text); text = "" }
            busy -> Triple(R.drawable.ic_stop, R.string.chat_stop, stop)
            else -> Triple(R.drawable.ic_mic, R.string.chat_speak, listen)
        }
        FilledIconButton(action, Modifier.size(56.dp)) { Icon(painterResource(icon), stringResource(label)) }
    }
}

/** Says exactly what is missing to hear without internet, and offers only that. */
@Composable
internal fun MissingHearing(state: ChatState, fetch: (Language) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    state.missingHearing.forEach { language ->
        androidx.compose.material3.Button({ fetch(language) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.hearing_get, language.label(), megabytes(hearingModel(language).size)), textAlign = TextAlign.Center)
        }
    }
    state.comingHearing.forEach { Text(stringResource(R.string.hearing_coming, it.label()), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center) }
}

@Composable
internal fun Language.label() = stringResource(if (this == Language.HEBREW) R.string.hear_hebrew else R.string.hear_english)

@StringRes
fun SpeechError.message() = when (this) {
    SpeechError.NO_PERMISSION -> R.string.speech_err_permission
    SpeechError.NOT_AVAILABLE -> R.string.speech_err_unavailable
    SpeechError.NOTHING_HEARD -> R.string.speech_err_nothing
    SpeechError.OFFLINE -> R.string.speech_err_offline
    SpeechError.LANGUAGE_MISSING -> R.string.speech_err_language
    SpeechError.BUSY -> R.string.speech_err_busy
    SpeechError.FAILED -> R.string.speech_err_failed
    SpeechError.SAY_AGAIN -> R.string.speech_err_again
}

/** Why "Listening" stays among the notifications, and the one way that Android gives to remove it. */
@Composable
internal fun NotificationAdvice(close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        app.ultron.assistant.ui.components.Panel {
            app.ultron.assistant.ui.components.SectionTitle(R.string.wake_advice_title)
            Text(stringResource(R.string.wake_advice))
            BigButton(R.string.wake_control_open) { context.openSettings(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            BigButton(R.string.wake_assistant_open) { if (!context.launch(app.ultron.assistant.core.wake.assistantSettings())) context.openSettings(android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            androidx.compose.material3.TextButton(close) { Text(stringResource(R.string.wake_advice_close)) }
        }
    }
}
