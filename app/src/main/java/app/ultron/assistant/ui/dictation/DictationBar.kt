package app.ultron.assistant.ui.dictation

import android.graphics.Rect
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.dictation.Dictation
import app.ultron.assistant.core.dictation.DictationProblem
import app.ultron.assistant.core.dictation.DictationState
import app.ultron.assistant.core.dictation.Edit
import app.ultron.assistant.core.dictation.isSecretField
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.chat.message
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.wake.WakeWindow
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Shows the bar and the floating button just above the keyboard, while the screen service runs. */
@Singleton
class DictationWindow @Inject constructor(
    private val dictation: Dictation,
    private val screen: ScreenControl,
    private val settings: SettingsStore,
    private val wakeWindow: WakeWindow,
    @param:MainScope private val scope: CoroutineScope,
) {
    private var bar: Overlay? = null
    private var button: Overlay? = null
    private var job: Job? = null
    private var buttonWanted = false

    fun attach(service: UltronAccessibilityService) {
        // Goes through the action registry, which asks first unless this is a message in an open chat.
        dictation.onSend = {
            dictation.close()
            wakeWindow.ask(if (AppLanguage.current() == AppLanguage.HEBREW) "אולטרון תשלח" else "Ultron send")
        }
        job = scope.launch {
            launch { settings.settings.map { it.dictationButton }.collect { buttonWanted = it; place(service) } }
            launch { dictation.state.distinctUntilChangedBy { it.open }.collect { place(service) } }
            screen.changes.collectLatest {
                delay(150) // Many events arrive together while the keyboard moves.
                place(service)
            }
        }
    }

    fun detach() {
        job?.cancel()
        dictation.close()
        bar?.close()
        button?.close()
        bar = null
        button = null
    }

    private fun place(service: UltronAccessibilityService) {
        val height = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.height()
        val keyboard = service.windows.find { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { window -> Rect().also(window::getBoundsInScreen) }
            ?.takeIf { it.height() > height / 10 }
        val above = if (keyboard == null) height / 8 else height - keyboard.top
        val open = dictation.state.value.open
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

        if (open && bar == null) bar = Overlay(service, type, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) { DictationBar(dictation) }
        if (!open) { bar?.close(); bar = null }
        bar?.move(above + 8)

        val field = if (buttonWanted && !open && keyboard != null) screen.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) else null
        val wanted = field?.isEditable == true && !field.isSecretField()
        if (wanted && button == null) button = Overlay(service, type, Gravity.BOTTOM or Gravity.END) { FloatingButton(dictation::start) }
        if (!wanted) { button?.close(); button = null }
        button?.move(above + 8)
    }
}

@Composable
private fun FloatingButton(onClick: () -> Unit) = Surface(
    onClick, Modifier.padding(8.dp).size(52.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.dictation_start)) } }

@Composable
private fun DictationBar(dictation: Dictation) {
    val state by dictation.state.collectAsStateWithLifecycle()
    DictationBarContent(state, { if (state.listening) dictation.pause() else dictation.listen() }, dictation::edit)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DictationBarContent(state: DictationState, toggle: () -> Unit, edit: (Edit) -> Unit) = Surface(
    Modifier.padding(horizontal = 8.dp), shape = RoundedCornerShape(28.dp),
    color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val message = state.problem?.let { problem ->
            state.speechError?.let { stringResource(it.message()) } ?: stringResource(problem.label)
        }
        val line = message ?: state.partial.ifBlank { stringResource(if (state.listening) R.string.dictation_listening else R.string.dictation_paused) }
        Text(
            line, Modifier.padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val mic = if (state.listening) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
            BarButton(if (state.listening) R.drawable.ic_pause else R.drawable.ic_mic, if (state.listening) R.string.timer_pause else R.string.dictation_continue, mic, onClick = toggle)
            BarButton(R.drawable.ic_undo, R.string.dictation_undo) { edit(Edit.Undo) }
            BarButton(R.drawable.ic_backspace, R.string.dictation_delete, longLabel = R.string.dictation_delete_all, onLong = { edit(Edit.DeleteAll) }) { edit(Edit.DeleteWord) }
            BarButton(R.drawable.ic_send, R.string.chat_send) { edit(Edit.Send) }
            BarButton(R.drawable.ic_check, R.string.dictation_done) { edit(Edit.Done) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BarButton(icon: Int, @StringRes label: Int, color: Color = Color.Transparent, @StringRes longLabel: Int? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) = Surface(
    Modifier.size(52.dp).clip(CircleShape).combinedClickable(role = Role.Button, onLongClickLabel = longLabel?.let { stringResource(it) }, onLongClick = onLong, onClick = onClick),
    shape = CircleShape, color = color, contentColor = MaterialTheme.colorScheme.onSurface,
) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), stringResource(label)) } }

private val DictationProblem.label: Int
    @StringRes get() = when (this) {
        DictationProblem.NO_FIELD -> R.string.dictation_no_field
        DictationProblem.PASSWORD -> R.string.dictation_password
        DictationProblem.REFUSED -> R.string.dictation_refused
        DictationProblem.NO_MICROPHONE -> R.string.perm_microphone_reason
        DictationProblem.NO_ACCESSIBILITY -> R.string.perm_accessibility_reason
        DictationProblem.SPEECH -> R.string.dictation_speech
    }
