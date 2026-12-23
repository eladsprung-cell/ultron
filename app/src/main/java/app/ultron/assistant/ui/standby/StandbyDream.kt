package app.ultron.assistant.ui.standby

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.service.dreams.DreamService
import android.view.OrientationEventListener
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.info.Weather
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.core.CoreState
import app.ultron.assistant.ui.core.UltronCore
import app.ultron.assistant.ui.core.isNight
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.theme.UltronTheme
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the display shows next to the clock. Nothing private while the phone is locked. */
data class StandbyFacts(val weather: String? = null, val reminder: String? = null)

class StandbyDesk @Inject constructor(private val infos: InfoTexts, private val weather: Weather, private val scheduler: Scheduler, private val device: DeviceState, private val now: Now) {
    private var sky: String? = null
    private var skyAt = 0L

    suspend fun look(language: Language): StandbyFacts {
        if (now.millis() - skyAt > 30 * 60_000) {
            skyAt = now.millis()
            sky = try {
                infos.place(null, language)?.let { weather.forecast(it) }?.takeIf { !it.old }?.value?.let { "${it.degrees}° · ${Weather.describe(it.code).inLanguage(language)}" }
            } catch (stopped: CancellationException) { throw stopped } catch (_: Exception) { null }
        }
        val next = scheduler.items.first().filter { it.kind == Kind.REMINDER && it.enabled && it.at > now.millis() }.minByOrNull { it.at }
        val at = next?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.at), java.time.ZoneId.systemDefault()) }
        val today = at?.toLocalDate() == java.time.LocalDate.now()
        return StandbyFacts(sky, if (next == null || at == null || device.isLocked()) null else "${at.format(DateTimeFormatter.ofPattern(if (today) "HH:mm" else "d.M HH:mm", Locale.ROOT))} · ${next.label}")
    }

    fun locked() = device.isLocked()
}

/**
 * The display while charging. It is Android's own screen saver, so the phone decides when it starts, only one of them runs at a time, and it never fights with
 * Samsung's always-on display. Everything moves a little every minute, so that nothing burns into the screen.
 */
@AndroidEntryPoint
class StandbyDream : DreamService(), SavedStateRegistryOwner {
    @Inject lateinit var engine: ChatEngine
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var desk: StandbyDesk
    @Inject @MainScope lateinit var scope: CoroutineScope
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry
    private var job: Job? = null
    /** Null while the phone lies flat, because then no side is up. */
    private var sideways: Boolean? = null
    private var tilt: OrientationEventListener? = null

    override fun onCreate() { super.onCreate(); saved.performRestore(null); registry.currentState = Lifecycle.State.CREATED }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
        setContentView(ComposeView(inAppLanguage()).apply {
            setContent { UltronTheme { Standby(engine, desk, onNight = { isScreenBright = !it }, onLeave = ::finish) } }
        })
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        tilt = object : OrientationEventListener(this) {
            override fun onOrientationChanged(angle: Int) { sideways = if (angle == ORIENTATION_UNKNOWN) null else angle in 50..130 || angle in 230..310 }
        }.also { it.enable() }
        job = scope.launch {
            // The sensor needs a moment. Turned upright, the display goes away and the screen may go dark.
            while (true) {
                delay(2_000)
                val now = settings.current()
                if (!now.standby || now.standbySide && !(sideways ?: (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE))) return@launch finish()
            }
        }
    }

    override fun onDreamingStopped() { job?.cancel(); tilt?.disable(); tilt = null; super.onDreamingStopped() }

    override fun onDetachedFromWindow() { registry.currentState = Lifecycle.State.CREATED; super.onDetachedFromWindow() }
    override fun onDestroy() { job?.cancel(); registry.currentState = Lifecycle.State.DESTROYED; super.onDestroy() }

    companion object {
        /** It is in the phone's list of screen savers only while the user wants it. */
        fun allow(context: Context, on: Boolean) = context.packageManager.setComponentEnabledSetting(
            ComponentName(context, StandbyDream::class.java), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
        )
    }
}

private fun ChatState.core(speaking: Boolean) = when {
    listening -> CoreState.LISTENING
    speaking -> CoreState.SPEAKING
    thinking || working -> CoreState.THINKING
    failed || speechError != null -> CoreState.ERROR
    else -> CoreState.IDLE
}

@Composable
internal fun Standby(engine: ChatEngine, desk: StandbyDesk, onNight: (Boolean) -> Unit, onLeave: () -> Unit) {
    val state by engine.state.collectAsStateWithLifecycle()
    val speaking by engine.speaking.collectAsStateWithLifecycle()
    val language = screenLanguage()
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(60_000L - value.second * 1_000L) } }
    val facts by produceState(StandbyFacts(), now.minute, language) { value = desk.look(language) }
    val night = isNight(now.hour)
    LaunchedEffect(night) { onNight(night) }
    val core = state.core(speaking)
    // An answer from before is not shown, and a new one goes away by itself.
    val before = remember { state.reply }
    var answer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.reply, state.replyIsPrivate) {
        answer = state.reply?.takeIf { it != before && !(state.replyIsPrivate && desk.locked()) }
        if (answer != null) { delay(30_000); answer = null }
    }
    val leave = stringResource(R.string.standby_leave)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(leave) { detectTapGestures { onLeave() } }.alpha(if (night && core == CoreState.IDLE) 0.4f else 1f), Alignment.Center,
    ) {
        val wide = maxWidth > maxHeight
        val move = Modifier.offset(DRIFT[now.minute % DRIFT.size].first.dp, DRIFT[now.minute % DRIFT.size].second.dp)
        val size = minOf(maxWidth, maxHeight) * if (wide) 0.72f else 0.6f
        val talk = stringResource(R.string.tile_talk)
        val circle = @Composable { UltronCore(core, Modifier.clip(CircleShape).clickable(onClickLabel = talk, role = Role.Button) { if (core == CoreState.IDLE || core == CoreState.ERROR) engine.listen() else engine.stop() }, size, moving = !night || core != CoreState.IDLE) }
        val words = @Composable { Words(engine, state, now, facts, answer) }
        if (wide) Row(move.padding(24.dp), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) { circle(); words() } else Column(move.padding(24.dp), Arrangement.spacedBy(32.dp), Alignment.CenterHorizontally) { circle(); words() }
    }
}

@Composable
private fun Words(engine: ChatEngine, state: ChatState, now: LocalDateTime, facts: StandbyFacts, answer: String?) = Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(8.dp)) {
    val locale = if (screenLanguage() == Language.HEBREW) Locale.forLanguageTag("he") else Locale.ENGLISH
    Text(now.format(DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)) "H:mm" else "h:mm", locale)), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.displayLarge)
    Text(now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
    val said = state.question?.text?.inLanguage(screenLanguage()) ?: if (state.listening) state.heard.ifEmpty { stringResource(R.string.core_listening) } else answer
    app.ultron.assistant.ui.core.Subtitles(engine.spoken, state.replyIsPrivate)
    if (said != null) {
        Text(said, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleLarge, maxLines = 6, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
        if (state.question != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.question.options.isEmpty()) Button({ engine.answerQuestion(0) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.yes)) }
            OutlinedButton({ engine.answerQuestion(null) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.no)) }
        }
        return@Column
    }
    facts.weather?.let {
        Text(it, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleLarge)
        Text(Weather.SOURCE, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
    facts.reminder?.let { Text(it, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** A small walk, one step a minute, so that no light stays in one place. */
private val DRIFT = listOf(0 to 0, 10 to -6, 18 to 4, 8 to 12, -6 to 16, -18 to 8, -22 to -4, -12 to -14, 2 to -18, 16 to -14, 24 to -2, -8 to 2)
