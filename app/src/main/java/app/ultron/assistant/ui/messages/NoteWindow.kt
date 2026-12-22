package app.ultron.assistant.ui.messages

import android.view.Gravity
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.messages.NoteAnswer
import app.ultron.assistant.core.messages.NoteProblem
import app.ultron.assistant.core.messages.NoteState
import app.ultron.assistant.core.messages.NoteStep
import app.ultron.assistant.core.messages.VoiceNotes
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.wake.WakeWindow
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The panel at the top of the screen while a voice message is made. The recorder is at the bottom. */
@Singleton
class NoteWindow @Inject constructor(private val notes: VoiceNotes, private val wakeWindow: WakeWindow, @param:MainScope private val scope: CoroutineScope) {
    private var panel: Overlay? = null
    private var job: Job? = null

    fun attach(service: UltronAccessibilityService) {
        job = scope.launch {
            // A second try starts while the panel of the first one is still open, and the answer window has to go then too.
            notes.state.map { it.step }.distinctUntilChanged().collect { step ->
                if (step == NoteStep.OPENING || step == NoteStep.DONE && panel == null) {
                    wakeWindow.close()
                    panel = panel ?: Overlay(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Gravity.CENTER) {
                        val state by notes.state.collectAsStateWithLifecycle()
                        NotePanel(state, notes::answer, notes::close)
                    }
                } else if (step == NoteStep.IDLE) closePanel()
            }
        }
    }

    private fun closePanel() {
        panel?.close()
        panel = null
    }

    fun detach() {
        job?.cancel()
        notes.close()
        closePanel()
    }
}

@Composable
internal fun NotePanel(state: NoteState, answer: (NoteAnswer) -> Unit, close: () -> Unit) = Surface(
    Modifier.padding(12.dp).width(320.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(state.title(), state.person), Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            style = MaterialTheme.typography.titleMedium,
            color = if (state.problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (state.step != NoteStep.DONE) state.words?.let { Hint(stringResource(R.string.note_words, it)) }
        when (state.step) {
            NoteStep.RECORDING -> if (state.words == null || state.speakYourself) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ answer(NoteAnswer.FINISH) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.note_finish)) }
                OutlinedButton({ answer(NoteAnswer.CANCEL) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.cancel)) }
            }
            NoteStep.DECIDE -> {
                Button({ answer(NoteAnswer.SEND) }, Modifier.width(320.dp).heightIn(min = 52.dp)) { Text(stringResource(R.string.chat_send)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ answer(NoteAnswer.AGAIN) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.note_again)) }
                    OutlinedButton({ answer(NoteAnswer.CANCEL) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.cancel)) }
                }
                Hint(stringResource(if (state.words != null && !state.speakYourself) R.string.note_say_words else R.string.note_say))
            }
            NoteStep.DONE -> {
                if (state.problem == null) LaunchedEffect(Unit) { delay(2_500); close() }
                OutlinedButton(close, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.close)) }
            }
            else -> OutlinedButton(close, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@StringRes
private fun NoteState.title(): Int = when (step) {
    NoteStep.IDLE, NoteStep.OPENING -> R.string.note_opening
    NoteStep.RECORDING -> if (words == null || speakYourself) R.string.note_recording else R.string.note_speaking
    NoteStep.PLAYING, NoteStep.DECIDE -> R.string.note_decide
    NoteStep.DONE -> when (problem) {
        null -> if (sent == true) R.string.note_sent else R.string.note_cancelled
        NoteProblem.NO_SCREEN_CONTROL -> R.string.note_err_control
        NoteProblem.NO_NUMBER -> R.string.note_err_number
        NoteProblem.NOT_INSTALLED -> R.string.note_err_open
        NoteProblem.WRONG_CHAT -> R.string.note_err_chat
        NoteProblem.NO_BUTTON, NoteProblem.NOT_RECORDING -> R.string.note_err_changed
        NoteProblem.CALL -> R.string.note_err_call
        NoteProblem.LEFT_APP -> R.string.note_err_left
        NoteProblem.NOT_DELETED -> R.string.note_err_delete
        NoteProblem.TOO_LONG -> R.string.note_err_long
    }
}
