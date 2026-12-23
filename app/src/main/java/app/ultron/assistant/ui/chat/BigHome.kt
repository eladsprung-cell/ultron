package app.ultron.assistant.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R

/** The first screen in big text mode: only the main things, each with one large button. What the hidden tabs had stands at the end. */
@Composable
internal fun ColumnScope.BigHome(send: (String) -> Unit, open: (String) -> Unit, core: @Composable () -> Unit) = Column(
    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
) {
    core()
    listOf(R.string.big_missed_do to R.string.big_missed, R.string.big_light_do to R.string.big_light, R.string.big_weather_do to R.string.big_weather, R.string.big_time_do to R.string.big_time).forEach { (command, label) ->
        val words = stringResource(command)
        Button({ send(words) }, Modifier.fillMaxWidth().heightIn(min = 80.dp)) { Text(stringResource(label), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center) }
    }
    listOf("smart_hub/main" to R.string.tab_smart_hub, "mind" to R.string.tab_mind).forEach { (route, label) ->
        OutlinedButton({ open(route) }, Modifier.fillMaxWidth().heightIn(min = 72.dp)) { Text(stringResource(label), style = MaterialTheme.typography.titleLarge) }
    }
}
