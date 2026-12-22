package app.ultron.assistant.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.chat.message
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle

@Composable
fun BrainScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val hasKey by viewModel.hasKey.collectAsStateWithLifecycle()
    val key by viewModel.key.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Page(R.string.settings_brain, onBack) {
        KeyPanel(viewModel)
        if (hasKey) {
            Panel {
                SectionTitle(R.string.model_title)
                Hint(stringResource(R.string.model_note))
                settings.model?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                val models = key.models
                if (models == null) {
                    BigButton(R.string.model_show, enabled = !key.testing, onClick = viewModel::loadModels)
                } else {
                    Column(Modifier.selectableGroup()) {
                        models.forEach { model ->
                            ChoiceRow(model.name, settings.model == model.id, model.id) {
                                viewModel.change { it.copy(model = model.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where the user pastes the optional key. */
@Composable
internal fun KeyPanel(viewModel: AssistantViewModel) {
    val hasKey by viewModel.hasKey.collectAsStateWithLifecycle()
    val key by viewModel.key.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Not saveable on purpose: Android would write the key to disk without encryption.
    var typed by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    Panel {
        SectionTitle(R.string.key_field)
        if (hasKey) {
            Text(stringResource(R.string.key_saved))
            BigButton(R.string.key_test, enabled = !key.testing, onClick = viewModel::testKey)
            OutlinedButton({ confirmDelete = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_delete)) }
        } else {
            Text(stringResource(R.string.key_how))
            OutlinedButton(
                { context.launch(Intent(Intent.ACTION_VIEW, "https://aistudio.google.com/apikey".toUri())) },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.key_open_studio)) }
            OutlinedTextField(
                typed,
                { typed = it },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.key_field)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            BigButton(R.string.key_save, enabled = typed.isNotBlank() && !key.testing) {
                viewModel.saveKey(typed)
                typed = ""
            }
        }
        when {
            key.testing -> Text(stringResource(R.string.key_testing))
            key.works -> Text(stringResource(R.string.key_works), color = MaterialTheme.colorScheme.primary)
            key.error != null -> Text(stringResource(key.error!!.message()), color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.key_delete),
            stringResource(R.string.settings_brain_off),
            R.string.delete,
            onDismiss = { confirmDelete = false },
            onConfirm = viewModel::deleteKey,
        )
    }
}
