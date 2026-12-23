package app.ultron.assistant.ui.messages

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMessage
import app.ultron.assistant.core.messages.ChatSummary
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage

private fun ChatApp.label(language: Language) = if (language == Language.HEBREW) hebrew else english

@Composable
fun MessagesScreen(openPermissions: () -> Unit, viewModel: MessagesViewModel = hiltViewModel()) {
    val open by viewModel.open.collectAsStateWithLifecycle()
    // New SMS messages, and permissions that were just given.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(viewModel) { viewModel.takeFilled() }
    val chat = open
    if (chat == null) ChatList(viewModel, openPermissions) else {
        BackHandler { viewModel.show(null) }
        Chat(chat, viewModel)
    }
}

@Composable
private fun time(millis: Long): String {
    val context = LocalContext.current
    val sameDay = android.text.format.DateUtils.isToday(millis)
    return if (sameDay) android.text.format.DateFormat.getTimeFormat(context).format(millis)
    else android.text.format.DateUtils.formatDateTime(context, millis, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_NUMERIC_DATE)
}

@Composable
private fun ChatList(viewModel: MessagesViewModel, openPermissions: () -> Unit) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val people by viewModel.people.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val missing = viewModel.missing()
    Page(R.string.tab_messages) {
        OutlinedTextField(
            query, { viewModel.query.value = it }, Modifier.fillMaxWidth(), placeholder = { Hint(stringResource(R.string.messages_search)) },
            singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), shape = RoundedCornerShape(28.dp),
        )
        people.forEach { person ->
            Panel(Modifier.clickable(role = Role.Button) { viewModel.show(OpenChat(ChatApp.entries.first(viewModel::installed), person.name, person.number)) }) {
                Text(person.name, style = MaterialTheme.typography.titleMedium)
                Hint("${person.type} · \u2066${person.number}\u2069")
            }
        }
        if (query.isBlank()) {
            if (missing.isNotEmpty()) Panel {
                Text(stringResource(R.string.messages_missing))
                missing.forEach { Hint("• " + stringResource(it.title)) }
                BigButton(R.string.open_permissions, onClick = openPermissions)
            }
            if (chats.isEmpty()) Hint(stringResource(R.string.messages_empty))
            chats.take(100).forEach { ChatRow(it) { viewModel.show(OpenChat(it.app, it.person, null)) } }
        } else if (people.isEmpty()) Hint(stringResource(R.string.messages_nobody))
    }
}

@Composable
private fun ChatRow(chat: ChatSummary, onClick: () -> Unit) = Panel(Modifier.clickable(role = Role.Button, onClick = onClick)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(chat.person, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(chat.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Hint("${chat.app.label(screenLanguage())} · ${time(chat.time)}")
        }
        if (chat.unread > 0) {
            val label = stringResource(R.string.messages_unread, chat.unread)
            Badge(Modifier.semantics { contentDescription = label }) { Text("${chat.unread}", Modifier.padding(4.dp)) }
        }
    }
}

@Composable
private fun Chat(chat: OpenChat, viewModel: MessagesViewModel) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val language = screenLanguage()
    var deleting by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.scrollToItem(messages.size) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ viewModel.show(null) }) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
            Text(chat.person, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (chat.app != ChatApp.SMS && messages.isNotEmpty()) IconButton({ deleting = true }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.messages_delete)) }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChatApp.entries.filter { viewModel.installed(it) || it == chat.app }.forEach { app ->
                FilterChip(app == chat.app, { viewModel.show(chat.copy(app = app)) }, { Text(app.label(language)) })
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Box(Modifier.padding(vertical = 8.dp)) {
                    Hint(if (chat.app == ChatApp.SMS) stringResource(R.string.messages_sms_note) else stringResource(R.string.messages_limited, chat.app.label(language)))
                }
            }
            items(messages, { it.id }) { Bubble(it, chat.person) }
        }
        notice?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
        WriteRow(chat, viewModel)
    }
    if (deleting) ConfirmDialog(stringResource(R.string.messages_delete), stringResource(R.string.messages_delete_note), R.string.delete, { deleting = false }) { deleting = false; viewModel.deleteChat() }
    choice?.let { asked ->
        AlertDialog(
            onDismissRequest = { viewModel.choose(null) },
            title = { Text(asked.pending.question.inLanguage(language)) },
            text = { Column { asked.pending.options.forEachIndexed { i, option -> TextButton({ viewModel.choose(i) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(option.label.inLanguage(language)) } } } },
            confirmButton = { TextButton({ viewModel.choose(null) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Bubble(message: ChatMessage, person: String) = Box(Modifier.fillMaxWidth(), contentAlignment = if (message.incoming) Alignment.CenterStart else Alignment.CenterEnd) {
    Surface(
        Modifier.widthIn(max = 300.dp), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.run { if (message.incoming) surfaceContainer else primaryContainer },
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            if (message.incoming && message.sender != person && message.sender.isNotEmpty()) {
                Text(message.sender, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            Text(message.text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
            Text(time(message.time), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WriteRow(chat: OpenChat, viewModel: MessagesViewModel) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val ideas by viewModel.ideas.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val listening by viewModel.listening.collectAsStateWithLifecycle()
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (draft.isEmpty() && ideas.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ideas.forEach { idea -> SuggestionChip({ viewModel.draft.value = idea }, { Text(idea) }, Modifier.heightIn(min = 48.dp)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                draft, { viewModel.draft.value = it }, Modifier.weight(1f).heightIn(min = 56.dp),
                placeholder = { Hint(stringResource(if (listening) R.string.core_listening else R.string.messages_write)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), maxLines = 5, shape = RoundedCornerShape(28.dp),
            )
            val color = MaterialTheme.colorScheme
            val record = stringResource(R.string.messages_record)
            Surface(
                Modifier.size(56.dp).clip(CircleShape).combinedClickable(
                    onLongClickLabel = record, onLongClick = if (chat.app == ChatApp.SMS) null else viewModel::record, role = Role.Button, onClick = viewModel::dictate,
                ),
                color = if (listening) color.primary else color.surfaceContainer,
            ) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(if (listening) R.drawable.ic_stop else R.drawable.ic_mic), stringResource(R.string.dictation)) } }
            FilledIconButton(viewModel::send, Modifier.size(56.dp), enabled = draft.isNotBlank() && !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(24.dp)) else Icon(painterResource(R.drawable.ic_send), stringResource(R.string.chat_send))
            }
        }
        Hint(stringResource(if (chat.app == ChatApp.SMS) R.string.messages_sms_no_audio else R.string.messages_record_hint))
    }
}
