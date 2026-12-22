package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CorePreviewScreen(onBack: () -> Unit) {
    var state by rememberSaveable { mutableStateOf(CoreState.IDLE) }
    Page(R.string.settings_core, onBack) {
        Hint(stringResource(R.string.core_preview_note))
        UltronCore(state, Modifier.align(Alignment.CenterHorizontally), size = 260.dp)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            CoreState.entries.forEach {
                FilterChip(
                    selected = it == state,
                    onClick = { state = it },
                    label = { Text(stringResource(it.label)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}
