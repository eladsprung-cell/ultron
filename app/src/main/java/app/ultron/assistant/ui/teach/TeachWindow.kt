package app.ultron.assistant.ui.teach

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.actions.openUltron
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.dictation.isSecretField
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.teach.Seen
import app.ultron.assistant.core.teach.Teacher
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The sign that Ultron is watching, and the events that Android reports meanwhile. */
@Singleton
class TeachWindow @Inject constructor(private val teacher: Teacher, private val navigator: Navigator, @param:MainScope private val scope: CoroutineScope) {
    private var job: Job? = null
    private var sign: Overlay? = null
    private var homes = emptySet<String>()
    // In order, and never on the thread that draws the screen.
    private val events = Channel<Seen>(Channel.UNLIMITED)

    fun attach(service: UltronAccessibilityService) {
        homes = service.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.filter { it != "com.android.settings" }.toSet()
        job = scope.launch {
            launch(Dispatchers.Default) { for (seen in events) teacher.see(seen, service.packageName, homes) }
            teacher.state.map { it.recording to it.finished }.distinctUntilChanged().collect { (recording, finished) ->
                watch(service, recording)
                sign?.close()
                sign = if (!recording) null else Overlay(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Gravity.TOP or Gravity.CENTER_HORIZONTAL) {
                    RecordingSign(teacher.state.collectAsStateWithLifecycle().value.steps.size, teacher::finish, teacher::cancel)
                }.also { it.move(24) }
                if (finished) { navigator.open("taught"); service.openUltron() }
            }
        }
    }

    fun detach() { job?.cancel(); teacher.cancel(); sign?.close(); sign = null }

    private fun watch(service: AccessibilityService, on: Boolean) {
        val info = service.serviceInfo ?: return
        val wanted = if (on) info.eventTypes or ACTIONS else info.eventTypes and ACTIONS.inv()
        if (wanted != info.eventTypes) service.serviceInfo = info.apply { eventTypes = wanted }
    }

    /** Called for every event. Does nothing unless the user is teaching. */
    fun see(event: AccessibilityEvent) {
        if (!teacher.state.value.recording) return
        val app = event.packageName?.toString() ?: return
        val node = if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) event.source else null
        val secret = event.isPassword || node?.isSecretField() == true
        val id = node?.viewIdResourceName?.substringAfter('/').orEmpty()
        val seen = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val box = Rect().also { node?.getBoundsInScreen(it) }
                val label = (event.contentDescription ?: node?.contentDescription ?: node?.text ?: event.text.joinToString(", ")).toString().trim().replace(Regex("\\s+"), " ").take(160)
                if (secret) Seen.Tapped(app, "", "", 0, 0, true) else if (node?.isEditable == true) null else Seen.Tapped(app, label, id, box.left, box.top)
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> if (secret) Seen.Wrote(app, "", "", "", true) else Seen.Wrote(app, node?.hintText?.toString().orEmpty(), id, (node?.text ?: event.text.joinToString("")).toString().take(1_000))
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (event.scrollDeltaY != 0) Seen.Scrolled(app, event.scrollDeltaY > 0) else null
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> Seen.Moved(app)
            else -> null
        }
        if (seen != null) events.trySend(seen)
    }

    private companion object { const val ACTIONS = AccessibilityEvent.TYPE_VIEW_CLICKED or AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED }
}

@Composable
internal fun RecordingSign(steps: Int, finish: () -> Unit, cancel: () -> Unit) = Surface(
    Modifier.padding(8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shadowElevation = 6.dp,
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.taught_sign, steps), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(finish, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taught_done)) }
            OutlinedButton(cancel, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
        }
    }
}
