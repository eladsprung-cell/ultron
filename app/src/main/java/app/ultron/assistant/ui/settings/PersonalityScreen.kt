package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.Page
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
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.persona.Personality
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PersonalityViewModel @Inject constructor(private val store: SettingsStore, private val speaker: Speaker, profile: CurrentProfile) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    val guest = profile.id.value == GUEST
    fun change(change: (UltronSettings) -> UltronSettings) { viewModelScope.launch { store.update(change) } }

    /** Also says a line, so the difference is heard at once. */
    fun choose(personality: Personality, line: String) {
        viewModelScope.launch { store.update { it.copy(personality = personality, ownPersona = null) }; speaker.stop(); speaker.calm = false; speaker.say(line) }
    }
}

@Composable
fun PersonalityScreen(onBack: () -> Unit, open: (String) -> Unit = {}, viewModel: PersonalityViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Page(R.string.personality, onBack) {
        UltronCore(CoreState.IDLE, Modifier.align(Alignment.CenterHorizontally), size = 170.dp)
        Panel {
            Characters(viewModel)
            Hint(stringResource(R.string.personality_note))
            app.ultron.assistant.ui.components.BigButton(R.string.persona_title) { open("persona") }
        }
        Panel {
            if (viewModel.guest) Text(stringResource(R.string.strong_language_guest))
            else SwitchRow(R.string.strong_language, R.string.strong_language_note, settings.strongLanguage) { on -> viewModel.change { it.copy(strongLanguage = on) } }
        }
        Panel { SwitchRow(R.string.living_core, R.string.living_core_note, settings.livingCore) { on -> viewModel.change { it.copy(livingCore = on) } } }
    }
}

/** The three characters. A tap also lets the user hear one. */
@Composable
internal fun Characters(viewModel: PersonalityViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hebrew = AppLanguage.isHebrew()
    Column(Modifier.selectableGroup()) {
        Personality.entries.forEach { who ->
            val (note, line) = when (who) {
                Personality.SERIOUS -> R.string.personality_serious_note to R.string.personality_serious_line
                Personality.SARCASTIC -> R.string.personality_sarcastic_note to R.string.personality_sarcastic_line
                Personality.VILLAIN -> R.string.personality_villain_note to R.string.personality_villain_line
            }
            val said = stringResource(line)
            ChoiceRow(if (hebrew) who.title.hebrew else who.title.english, settings.ownPersona == null && settings.personality == who, stringResource(note)) { viewModel.choose(who, said) }
        }
    }
}
