package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Checkbox
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.core.settings.LockedReading
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.quick.QuickSurfaces
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class LockViewModel @Inject constructor(registry: ActionRegistry, tasks: TaughtTasks) : ViewModel() {
    val choices = QuickSurfaces.fitting(registry)
    val taught = tasks.also { it.begin() }.all
}

@Composable
internal fun ReadingChoice(now: LockedReading, choose: (LockedReading) -> Unit) = Panel {
    SectionTitle(R.string.lock_reading)
    Hint(stringResource(R.string.lock_reading_note))
    ChoiceRow(stringResource(R.string.lock_reading_off), now == LockedReading.OFF) { choose(LockedReading.OFF) }
    ChoiceRow(stringResource(R.string.lock_reading_names), now == LockedReading.NAMES) { choose(LockedReading.NAMES) }
    ChoiceRow(stringResource(R.string.lock_reading_full), now == LockedReading.FULL) { choose(LockedReading.FULL) }
}

@Composable
fun LockScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), lock: LockViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val language = screenLanguage()
    Page(R.string.settings_lock, onBack) {
        Panel {
            SectionTitle(R.string.lock_how)
            Text(stringResource(R.string.lock_how_text))
        }
        ReadingChoice(settings.lockedReading) { choice -> viewModel.change { it.copy(lockedReading = choice) } }
        Panel { SwitchRow(R.string.lock_personal, R.string.lock_personal_note, settings.lockedPersonal) { on -> viewModel.change { it.copy(lockedPersonal = on) } } }
        Panel { SwitchRow(R.string.lock_calls, R.string.lock_calls_note, settings.lockedCalls) { on -> viewModel.change { it.copy(lockedCalls = on) } } }
        Panel {
            SwitchRow(R.string.lock_buttons, R.string.lock_buttons_note, settings.lockButtons) { on -> viewModel.change { it.copy(lockButtons = on) } }
            val timer = stringResource(R.string.lock_timer, settings.quickTimerMinutes)
            Text(timer)
            Slider(settings.quickTimerMinutes.toFloat(), { value -> viewModel.change { it.copy(quickTimerMinutes = value.roundToInt()) } }, Modifier.semantics { contentDescription = timer }, valueRange = 1f..60f)
        }
        Panel {
            SectionTitle(R.string.lock_widgets)
            Text(stringResource(R.string.lock_widgets_text))
            SwitchRow(R.string.lock_widget_answer, R.string.lock_widget_answer_note, settings.widgetAnswer) { on -> viewModel.change { it.copy(widgetAnswer = on) } }
        }
        Panel {
            SectionTitle(R.string.lock_quick)
            val tasks by lock.taught.collectAsStateWithLifecycle()
            // The names of taught tasks, only those that need no more words.
            val mine = tasks.orEmpty().filter { it.approved && it.parts.isEmpty() }.map { QuickSurfaces.TAUGHT + it.name to it.name }
            (mine + lock.choices.map { it.id to it.description.inLanguage(language) }).forEach { (id, name) ->
                val on = id in settings.quickActions
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        on, { add -> viewModel.change { it.copy(quickActions = if (add) it.quickActions + id else it.quickActions - id) } },
                        Modifier.semantics { contentDescription = name }, enabled = on || settings.quickActions.size < 4,
                    )
                    Text(name)
                }
            }
        }
    }
}
