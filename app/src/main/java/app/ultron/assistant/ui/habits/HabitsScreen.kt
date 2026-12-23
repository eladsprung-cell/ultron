package app.ultron.assistant.ui.habits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.handy.Practice
import app.ultron.assistant.core.handy.Practices
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HabitsViewModel @Inject constructor(private val practices: Practices) : ViewModel() {
    val all = practices.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun today() = practices.moment().toLocalDate()
    fun save(one: Practice) = viewModelScope.launch { practices.save(one) }
    fun mark(one: Practice) = viewModelScope.launch { practices.mark(one.name) }
    fun remove(one: Practice) = viewModelScope.launch { practices.remove(one.name) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(onBack: () -> Unit, viewModel: HabitsViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val language = screenLanguage(); val day = viewModel.today()
    var name by rememberSaveable { mutableStateOf("") }
    var times by rememberSaveable { mutableStateOf("1") }
    var weekly by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Practice?>(null) }
    Page(R.string.practice_title, onBack) {
        Panel {
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.practice_name)) }, singleLine = true)
            OutlinedTextField(times, { times = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.practice_times)) }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!weekly, { weekly = false }, { Text(stringResource(R.string.practice_day)) }, Modifier.heightIn(min = 48.dp))
                FilterChip(weekly, { weekly = true }, { Text(stringResource(R.string.practice_week)) }, Modifier.heightIn(min = 48.dp))
            }
            BigButton(R.string.practice_add, enabled = name.isNotBlank() && all.none { it.name.equals(name.trim(), true) }) { viewModel.save(Practice(name.trim(), (times.toIntOrNull() ?: 1).coerceIn(1, 50), weekly, LocalTime.of(20, 0))); name = "" }
        }
        if (all.isEmpty()) Hint(stringResource(R.string.practice_none))
        all.forEach { one ->
            Panel {
                Text(one.name, style = MaterialTheme.typography.titleMedium)
                Hint(listOfNotNull(Practices.progress(one, day), Practices.rowOf(one, day)).joinToString(" · ") { it.inLanguage(language) })
                BigButton(R.string.practice_did) { viewModel.mark(one) }
                var hour by remember(one.name, one.ask) { mutableFloatStateOf(one.ask?.hour?.toFloat() ?: 20f) }
                if (one.ask != null) { Hint(stringResource(R.string.practice_ask, "%02d:%02d".format(java.util.Locale.ROOT, hour.toInt(), if (hour.toInt() == one.ask.hour) one.ask.minute else 0))); androidx.compose.material3.Slider(hour, { hour = it }, valueRange = 0f..23f, steps = 22, onValueChangeFinished = { viewModel.save(one.copy(ask = LocalTime.of(hour.toInt(), 0))) }) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ viewModel.save(one.copy(ask = if (one.ask == null) LocalTime.of(20, 0) else null)) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (one.ask == null) R.string.practice_ask_on else R.string.practice_ask_off)) }
                    OutlinedButton({ deleting = one }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
    deleting?.let { one -> ConfirmDialog(one.name, stringResource(R.string.practice_delete), R.string.delete, { deleting = null }) { viewModel.remove(one) } }
}
