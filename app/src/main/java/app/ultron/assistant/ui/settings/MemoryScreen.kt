package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.data.Memory
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel

@Composable
fun MemoryScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Memory?>(null) }
    var forgetting by remember { mutableStateOf<Memory?>(null) }

    Page(R.string.settings_memory, onBack) {
        Hint(stringResource(R.string.memory_intro))
        BigButton(R.string.memory_add) { adding = true }
        if (memories.isEmpty()) Hint(stringResource(R.string.memory_empty))
        memories.forEach { memory ->
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        memory.text,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    )
                    IconButton({ editing = memory }) {
                        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.memory_edit))
                    }
                    IconButton({ forgetting = memory }) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        MemoryDialog(editing, onDismiss = { adding = false; editing = null }, save = viewModel::saveMemory)
    }
    forgetting?.let { memory ->
        ConfirmDialog(
            stringResource(R.string.memory_delete_title), memory.text, R.string.delete,
            onDismiss = { forgetting = null },
        ) { viewModel.forget(memory) }
    }
}

@Composable
private fun MemoryDialog(memory: Memory?, onDismiss: () -> Unit, save: (Memory?, String, (Boolean) -> Unit) -> Unit) {
    var text by remember { mutableStateOf(memory?.text.orEmpty()) }
    var refused by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (memory == null) R.string.memory_add else R.string.memory_edit)) },
        text = {
            OutlinedTextField(
                text,
                { text = it; refused = false },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.memory_field)) },
                isError = refused,
                supportingText = if (refused) ({ Text(stringResource(R.string.memory_secret)) }) else null,
            )
        },
        confirmButton = {
            TextButton({ save(memory, text) { saved -> if (saved) onDismiss() else refused = true } }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
