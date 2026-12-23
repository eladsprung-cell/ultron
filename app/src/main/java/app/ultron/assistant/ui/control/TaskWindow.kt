package app.ultron.assistant.ui.control

import kotlinx.coroutines.flow.collectLatest
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.control.RequestCounter
import app.ultron.assistant.core.control.ScreenNumbers
import app.ultron.assistant.core.control.ScreenView
import app.ultron.assistant.core.control.TaskState
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.wake.WakeWindow
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The bar with STOP that is on the screen during every task, and the numbers for "tap 7". */
@Singleton
class TaskWindow @Inject constructor(
    private val tasks: AppTasks,
    private val numbers: ScreenNumbers,
    private val counter: RequestCounter,
    private val wakeWindow: WakeWindow,
    private val abilities: app.ultron.assistant.core.general.Abilities,
    private val settings: app.ultron.assistant.core.settings.SettingsStore,
    private val finder: app.ultron.assistant.core.control.PageFinder,
    private val mirror: app.ultron.assistant.core.control.ScreenMirror,
    @param:MainScope private val scope: CoroutineScope,
) {
    private var bar: Overlay? = null
    private var labels: Overlay? = null
    private var marks: Overlay? = null
    private var sign: Overlay? = null
    private var job: Job? = null

    fun attach(service: UltronAccessibilityService) {
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        job = scope.launch {
            launch {
                tasks.state.map { it.running || it.result != null }.distinctUntilChanged().collect { wanted ->
                    bar?.close()
                    bar = if (!wanted) null else {
                        wakeWindow.close()
                        Overlay(service, type, Gravity.TOP or Gravity.CENTER_HORIZONTAL, onOutsideTouch = tasks::touched) {
                            val state by tasks.state.collectAsStateWithLifecycle()
                            val requests by counter.today.collectAsStateWithLifecycle()
                            // Once for each task, and only when it is not saved yet.
                            val offer by androidx.compose.runtime.produceState<Pair<String, String>?>(null, state.offer) { value = state.offer?.takeIf { settings.current().general && abilities.mayOffer(it.second) } }
                            TaskBar(state, requests, tasks::stop, tasks::resume, tasks::answer, tasks::close, offer?.first) {
                                offer?.let { (name, goal) -> scope.launch { abilities.save(name, listOf(app.ultron.assistant.core.general.PlannedStep("app_task", mapOf("task" to goal)))) } }
                                tasks.close()
                            }
                        }.also { it.move(48) }
                    }
                }
            }
            launch {
                finder.marks.collectLatest { now ->
                    marks?.close()
                    marks = now?.let { Overlay(service, type, Gravity.TOP or Gravity.LEFT, wholeScreen = true, onOutsideTouch = finder::hide) { MarkedWords(it) } }
                    if (now != null) { delay(45_000); finder.hide() }
                }
            }
            launch {
                // Android shows its own small icon. This one cannot be missed.
                combine(mirror.on, settings.settings.map { it.mirrorOn }) { on, wanted -> on && wanted }.distinctUntilChanged().collect { on ->
                    sign?.close()
                    sign = if (on) Overlay(service, type, Gravity.TOP or Gravity.CENTER_HORIZONTAL, keepAwake = false) { MirrorSign() } else null
                }
            }
            launch {
                // collectLatest: new numbers within 30 seconds must replace the old ones, not wait and then be hidden.
                numbers.shown.collectLatest { view ->
                    labels?.close()
                    labels = view?.let { Overlay(service, type, Gravity.TOP or Gravity.LEFT, wholeScreen = true, onOutsideTouch = numbers::hide) { NumberLabels(it) } }
                    // Numbers of an old screen would only confuse.
                    if (view != null) { delay(30_000); numbers.hide() }
                }
            }
        }
    }

    fun detach() {
        job?.cancel()
        tasks.stop()
        numbers.hide()
        finder.hide()
        marks?.close(); marks = null
        sign?.close(); sign = null
        bar?.close()
        labels?.close()
        bar = null
        labels = null
    }
}

/** A frame around every match, and a stronger one around the match of now. The colors differ in light and not only in shade. */
@Composable
internal fun MarkedWords(marks: app.ultron.assistant.core.control.PageMarks) {
    val label = stringResource(R.string.page_marks, marks.places.size)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics { contentDescription = label }) {
        val edge = 3.dp.toPx()
        marks.places.forEachIndexed { i, boxes ->
            val now = i == marks.at
            boxes.forEach { box ->
                val from = androidx.compose.ui.geometry.Offset(box.left - edge, box.top - edge); val size = androidx.compose.ui.geometry.Size(box.width() + 2 * edge, box.height() + 2 * edge)
                val round = androidx.compose.ui.geometry.CornerRadius(edge * 1.5f)
                drawRoundRect(androidx.compose.ui.graphics.Color(if (now) 0x66FF3B30 else 0x40FFC83D), from, size, round)
                drawRoundRect(androidx.compose.ui.graphics.Color(if (now) 0xFFE5322D else 0xFFB98500), from, size, round, androidx.compose.ui.graphics.drawscope.Stroke(if (now) edge else edge / 2))
            }
        }
    }
}

@Composable
internal fun MirrorSign() = Text(
    stringResource(R.string.mirror_sign), Modifier.padding(top = 4.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
    color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge,
)

@Composable
internal fun NumberLabels(view: ScreenView) = Box(Modifier.fillMaxSize()) {
    view.items.filter { it.clickable || it.field }.forEach { item ->
        // Places on the screen are counted from the left, in Hebrew too.
        Text(
            "${item.number}",
            Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(item.left, item.top) }
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
internal fun TaskBar(state: TaskState, requests: Int, stop: () -> Unit, resume: () -> Unit, answer: (Boolean) -> Unit, close: () -> Unit, offer: String? = null, save: () -> Unit = {}) = Surface(
    Modifier.padding(8.dp).width(344.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp,
) {
    val language = screenLanguage()
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val text = when {
            state.question != null -> state.question.inLanguage(language)
            state.paused -> stringResource(R.string.task_paused)
            state.running -> state.doing?.inLanguage(language).orEmpty()
            else -> state.result?.inLanguage(language).orEmpty()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
                if (state.running) Hint(stringResource(R.string.task_count, state.steps, requests))
            }
            if (state.running) Button(
                stop, Modifier.heightIn(min = 52.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text(stringResource(R.string.task_stop)) }
        }
        if (state.running && state.plan.isNotEmpty()) Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
            state.plan.forEachIndexed { i, step ->
                Text(
                    "${if (i < state.at) "✓" else "${i + 1}."} $step", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (i == state.at) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == state.at) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            state.question != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ answer(true) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.yes)) }
                OutlinedButton({ answer(false) }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.no)) }
            }
            state.paused -> OutlinedButton(resume, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.task_resume)) }
            !state.running -> {
                LaunchedEffect(state.result, offer) { delay(if (state.worked && offer == null) 4_000 else 12_000); close() }
                offer?.let {
                    Text(stringResource(R.string.abilities_offer, it))
                    Button(save, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.save)) }
                }
                OutlinedButton(close, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.close)) }
            }
        }
    }
}
