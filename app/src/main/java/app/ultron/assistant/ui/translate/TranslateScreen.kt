package app.ultron.assistant.ui.translate

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.ListenOptions
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.speech.SpeechError
import app.ultron.assistant.core.speech.SpeechEvent
import app.ultron.assistant.core.speech.SpeechToText
import app.ultron.assistant.core.translate.Translated
import app.ultron.assistant.core.translate.Translator
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Turn(val from: Language, val said: String, val translated: String)
data class TalkState(val turns: List<Turn> = emptyList(), val listening: Language? = null, val hearing: String = "", val working: Boolean = false, @param:StringRes val problem: Int? = null)

/** The words stay in memory while the screen is open, and are never saved. */
@HiltViewModel
class TranslateViewModel @Inject constructor(private val ears: SpeechToText, private val translator: Translator, private val speaker: Speaker, private val settings: SettingsStore) : ViewModel() {
    val state = MutableStateFlow(TalkState())
    private var job: Job? = null

    /** A second tap on the same button stops listening. */
    fun talk(language: Language) {
        val stop = state.value.listening == language
        job?.cancel()
        speaker.stop()
        state.update { it.copy(listening = if (stop) null else language, hearing = "", working = false, problem = null) }
        if (stop) return
        job = viewModelScope.launch {
            var said = ""
            var error: SpeechError? = null
            val spoken = if (language == Language.HEBREW) SpeechLanguage.HEBREW else SpeechLanguage.ENGLISH
            ears.listen(ListenOptions(spoken, language, settings.current().silenceSeconds)).collect { event ->
                when (event) {
                    is SpeechEvent.Partial -> state.update { it.copy(hearing = event.text) }
                    is SpeechEvent.Final -> said = event.text
                    is SpeechEvent.Failed -> error = event.error
                    else -> Unit
                }
            }
            state.update { it.copy(listening = null, hearing = "", working = said.isNotBlank()) }
            if (said.isBlank()) return@launch state.update { it.copy(problem = if (error == null || error == SpeechError.NOTHING_HEARD) R.string.translate_nothing else R.string.translate_failed) }
            val other = if (language == Language.HEBREW) Language.ENGLISH else Language.HEBREW
            when (val result = translator.translate(said, language, other)) {
                is Translated.Text -> {
                    state.update { it.copy(turns = it.turns + Turn(language, said, result.text), working = false) }
                    speaker.say(result.text)
                }
                Translated.NoModel -> state.update { it.copy(working = false, problem = R.string.translate_no_model) }
                Translated.Failed -> state.update { it.copy(working = false, problem = R.string.translate_failed) }
            }
        }
    }

    override fun onCleared() = speaker.stop()
}

@Composable
fun TranslateScreen(onBack: () -> Unit, viewModel: TranslateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Page(R.string.translate_title, onBack) {
        Hint(stringResource(R.string.translate_intro))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TalkButton(R.string.translate_hebrew, state.listening == Language.HEBREW, Modifier.weight(1f)) { viewModel.talk(Language.HEBREW) }
            TalkButton(R.string.translate_english, state.listening == Language.ENGLISH, Modifier.weight(1f)) { viewModel.talk(Language.ENGLISH) }
        }
        val note = state.problem?.let { stringResource(it) } ?: if (state.working) stringResource(R.string.translate_working) else state.hearing
        if (note.isNotEmpty()) Panel { Text(note) }
        state.turns.asReversed().forEach { turn ->
            Panel {
                Text(turn.said, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                Text(turn.translated, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content))
            }
        }
    }
}

@Composable
private fun TalkButton(@StringRes label: Int, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 120.dp), shape = MaterialTheme.shapes.large,
    colors = if (on) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
) { Text(stringResource(if (on) R.string.chat_listening else label), style = MaterialTheme.typography.titleLarge) }
