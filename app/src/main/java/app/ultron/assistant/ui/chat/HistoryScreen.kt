package app.ultron.assistant.ui.chat

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.data.Conversation
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page

@Composable
fun HistoryScreen(onBack: () -> Unit, viewModel: ChatViewModel = hiltViewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val conversations by viewModel.history.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<Conversation?>(null) }

    Page(R.string.chat_history, onBack) {
        OutlinedTextField(
            query,
            { viewModel.query.value = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.chat_history_search)) },
            singleLine = true,
        )
        if (conversations.isEmpty()) Hint(stringResource(R.string.chat_history_empty))
        conversations.forEach { conversation ->
            Row(
                Modifier.fillMaxWidth().clickable { viewModel.open(conversation.id); onBack() }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        conversation.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Hint(DateUtils.getRelativeDateTimeString(LocalContext.current, conversation.updatedAt, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString())
                }
                IconButton({ toDelete = conversation }) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                }
            }
        }
    }
    toDelete?.let { conversation ->
        ConfirmDialog(
            stringResource(R.string.chat_delete_title),
            conversation.title + "\n\n" + stringResource(R.string.chat_delete_body),
            R.string.delete,
            onDismiss = { toDelete = null },
        ) { viewModel.delete(conversation.id) }
    }
}
