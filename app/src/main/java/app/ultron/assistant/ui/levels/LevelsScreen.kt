package app.ultron.assistant.ui.levels

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.handy.Levels
import app.ultron.assistant.core.handy.Score
import app.ultron.assistant.core.handy.Unlock
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.theme.Look
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LevelsViewModel @Inject constructor(levels: Levels, private val settings: SettingsStore) : ViewModel() {
    val score = levels.score.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Score())
    val on = settings.settings.map { it.levels }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val look = settings.settings.map { it.coreLook }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** The same look again goes back to Ultron's own. */
    fun use(unlock: Unlock) = viewModelScope.launch { val wanted = unlock.look?.write(); settings.update { it.copy(coreLook = wanted.takeIf { _ -> it.coreLook != wanted }) } }
}

@Composable
fun LevelsScreen(onBack: () -> Unit, viewModel: LevelsViewModel = hiltViewModel()) {
    val score by viewModel.score.collectAsStateWithLifecycle()
    val on by viewModel.on.collectAsStateWithLifecycle()
    val used by viewModel.look.collectAsStateWithLifecycle()
    val language = screenLanguage()
    Page(R.string.levels_title, onBack) {
        if (!on) Hint(stringResource(R.string.levels_off))
        Panel {
            Text(stringResource(R.string.levels_now, score.level), style = MaterialTheme.typography.headlineSmall)
            Hint(stringResource(R.string.levels_points, score.points, score.row))
            score.missing?.let { missing ->
                val from = Levels.STEPS[score.level - 1]
                LinearProgressIndicator({ (score.points - from).toFloat() / (score.points + missing - from) }, Modifier.fillMaxWidth())
                Text(stringResource(R.string.levels_next, missing, Levels.UNLOCKS.firstOrNull { it.level > score.level }?.title?.inLanguage(language).orEmpty()))
            }
        }
        Hint(stringResource(R.string.levels_rules))
        Levels.UNLOCKS.forEach { one ->
            val open = score.level >= one.level
            Panel {
                Text(one.title.inLanguage(language), style = MaterialTheme.typography.titleMedium)
                if (one.look != null) UltronTheme(Look(theme = one.look)) { UltronCore(CoreState.IDLE, Modifier.align(Alignment.CenterHorizontally), size = 96.dp, moving = false) }
                if (!open) Hint(stringResource(R.string.levels_at, one.level))
                else if (one.look != null) BigButton(if (used == one.look.write()) R.string.levels_stop else R.string.levels_use) { viewModel.use(one) }
                else Hint(stringResource(R.string.levels_open))
            }
        }
    }
}
