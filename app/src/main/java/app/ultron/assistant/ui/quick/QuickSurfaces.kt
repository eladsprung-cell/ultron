package app.ultron.assistant.ui.quick

import android.appwidget.AppWidgetProviderInfo
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.ui.core.CoreState
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.core.app.NotificationCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.core.teach.TaughtTasks
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.wake.WakeActivity
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Everything outside the app that has Ultron's buttons: the widgets and the notification for the lock screen. */
@Singleton
class QuickSurfaces @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val registry: ActionRegistry,
    private val engine: ChatEngine,
    private val texts: SpokenTexts,
    @param:MainScope private val scope: CoroutineScope,
    private val taught: TaughtTasks,
    private val abilities: app.ultron.assistant.core.general.Abilities,
    private val phrases: app.ultron.assistant.core.command.Phrases,
    private val speaker: Speaker,
    private val schedule: app.ultron.assistant.core.schedule.Scheduler,
    private val now: app.ultron.assistant.core.schedule.Now,
) {
    private val widgets = AppWidgetManager.getInstance(context)
    private val power = context.getSystemService(android.os.PowerManager::class.java)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var answer = ""

    fun keepFresh() {
        taught.begin()
        abilities.begin()
        phrases.begin()
        scope.launch {
            // Only when the word under the core changes, never for every animation step.
            combine(engine.state, speaker.speaking) { state, speaking -> coreOf(state, speaking) }.distinctUntilChanged().collect { core = it; drawCore() }
        }
        scope.launch { schedule.items.collect { all -> next = all.filter { it.kind == Kind.REMINDER && it.enabled && it.at > now.millis() }.minByOrNull { it.at }; drawCore() } }
        scope.launch {
            // Android gives a widget only still pictures, so its rings move in small steps. The time below them runs by itself.
            app.ultron.assistant.ui.core.TimerRings.shown.collectLatest { all ->
                rings = all; drawCore()
                while (all.any { it.paused == null && it.left(now.millis()) > 0 }) { delay((all.filter { it.paused == null }.minOf { it.length } / 40).coerceIn(5_000, 60_000)); if (power.isInteractive) drawCore() }
            }
        }
        // The reminder leaves the widget as soon as the phone is locked.
        runCatching { ContextCompat.registerReceiver(context, object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = drawCore() }, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON) }, ContextCompat.RECEIVER_NOT_EXPORTED) }
        scope.launch { taught.all.collect { if (it != null) draw() } }
        scope.launch {
            combine(settings.settings, engine.state.map { it.reply to it.replyIsPrivate }.distinctUntilChanged()) { now, (reply, private) -> now to if (private) null else reply }
                .distinctUntilChanged().collect { (now, reply) ->
                    if (reply != null) answer = reply
                    draw(now)
                }
        }
    }

    suspend fun draw() = draw(settings.current())

    private fun draw(now: UltronSettings) {
        coreLook = app.ultron.assistant.core.looks.CoreTheme.read(now.coreLook)
        countdowns = if (now.countdownsOn) now.countdowns else ""
        // Some phones, such as those with a work policy, have no widgets at all.
        if (widgets != null) {
            show(MicWidget::class.java) { mic(R.layout.widget_mic) }
            show(ButtonsWidget::class.java) { buttons(now) }
            drawCore()
            show(ChatWidget::class.java) { chat(if (now.widgetAnswer) answer else "") }
        }
        if (now.lockButtons) manager.notify(NOTIFICATION, notification(now)) else manager.cancel(NOTIFICATION)
    }

    private fun show(kind: Class<out AppWidgetProvider>, build: () -> RemoteViews) {
        val name = ComponentName(context, kind)
        if (widgets.getAppWidgetIds(name).isNotEmpty()) widgets.updateAppWidget(name, build())
    }

    private fun start(how: String) = PendingIntent.getActivity(context, how.hashCode(), WakeActivity.intent(context, how), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** The button says only its place. What it does is read from the settings, so nobody can put another action into it. */
    private fun press(button: String) = PendingIntent.getBroadcast(context, button.hashCode(), Intent(context, QuickReceiver::class.java).setAction(button), PendingIntent.FLAG_IMMUTABLE)

    private fun mic(layout: Int) = RemoteViews(context.packageName, layout).apply {
        setOnClickPendingIntent(R.id.mic, start(WakeActivity.LISTEN))
        setContentDescription(R.id.mic, context.inAppLanguage().getString(R.string.tile_talk))
    }

    private var core = CoreState.IDLE
    private var next: Scheduled? = null
    private var countdowns = ""
    private var rings = emptyList<app.ultron.assistant.ui.core.RingTimer>()
    private var coreLook: app.ultron.assistant.core.looks.CoreTheme? = null
    /** Worked out at every drawing, because the days pass without anyone touching the phone. */
    private val waiting get() = app.ultron.assistant.core.handy.Countdowns.run { coming(read(countdowns), java.time.LocalDateTime.now()) }.firstOrNull()

    private fun coreOf(state: ChatState, speaking: Boolean) = when {
        state.listening -> CoreState.LISTENING
        speaking -> CoreState.SPEAKING
        state.thinking || state.answer != null -> CoreState.THINKING
        state.failed || state.speechError != null -> CoreState.ERROR
        else -> CoreState.IDLE
    }

    private fun drawCore() {
        if (widgets == null) return
        val locked = context.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        for (id in widgets.getAppWidgetIds(ComponentName(context, CoreWidget::class.java))) {
            // A lock screen that says it is one never gets the reminder, also while the phone is open.
            val onLock = widgets.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, -1) == AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
            widgets.updateAppWidget(id, core(core, next.takeIf { !locked && !onLock }, waiting.takeIf { !locked && !onLock }, rings))
        }
    }

    /** The living core: its state, and the next reminder when that may be seen. */
    internal fun core(state: CoreState, next: Scheduled?, waiting: app.ultron.assistant.core.handy.Countdown? = null, timers: List<app.ultron.assistant.ui.core.RingTimer> = emptyList()) = mic(R.layout.widget_core).apply {
        val words = context.inAppLanguage()
        mapOf(R.id.ring_idle to setOf(CoreState.IDLE, CoreState.ERROR), R.id.ring_listening to setOf(CoreState.LISTENING), R.id.ring_thinking to setOf(CoreState.THINKING), R.id.ring_speaking to setOf(CoreState.SPEAKING))
            .forEach { (ring, states) -> setViewVisibility(ring, if (state in states) View.VISIBLE else View.GONE) }
        // A form is one still picture for each state, because a widget cannot draw by itself.
        app.ultron.assistant.ui.core.formPicture(coreLook, state)?.let { picture ->
            listOf(R.id.ring_idle, R.id.ring_listening, R.id.ring_thinking, R.id.ring_speaking).forEach { setViewVisibility(it, View.GONE) }
            setImageViewBitmap(R.id.form, picture); setViewVisibility(R.id.form, View.VISIBLE)
            setInt(R.id.mic, "setBackgroundResource", 0); setImageViewResource(R.id.mic, 0)
        }
        setViewVisibility(R.id.timers, if (timers.isEmpty()) View.GONE else View.VISIBLE)
        if (timers.isNotEmpty()) setImageViewBitmap(R.id.timers, app.ultron.assistant.ui.core.ringsPicture(timers, now.millis()))
        val first = timers.firstOrNull { it.paused == null && it.left(now.millis()) > 0 }
        setViewVisibility(R.id.clock, if (first == null) View.GONE else View.VISIBLE)
        // Without the start, a clock that is hidden would go on counting.
        setChronometer(R.id.clock, android.os.SystemClock.elapsedRealtime() + (first?.left(now.millis()) ?: 0), null, first != null)
        setTextViewText(R.id.state, words.getString(state.label))
        setTextColor(R.id.state, if (state == CoreState.ERROR) 0xFFFFB454.toInt() else 0xFFE8E8EA.toInt())
        setContentDescription(R.id.mic, words.getString(state.label) + ". " + words.getString(R.string.tile_talk))
        setViewVisibility(R.id.next, if (next == null && waiting == null) View.GONE else View.VISIBLE)
        val left = waiting?.let { "${it.name} · " + app.ultron.assistant.core.handy.Countdowns.left(it.at, java.time.LocalDateTime.now()).inLanguage(texts.screenLanguage) }
        if (next == null && left != null) setTextViewText(R.id.next, left)
        if (next != null) {
            val at = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(next.at), java.time.ZoneId.systemDefault())
            setTextViewText(R.id.next, Say.moment(at, java.time.LocalDate.now()).inLanguage(texts.screenLanguage) + " · " + next.label + left?.let { "\n$it" }.orEmpty())
        }
    }

    internal fun buttons(now: UltronSettings) = mic(R.layout.widget_buttons).apply {
        listOf(R.id.action1, R.id.action2, R.id.action3, R.id.action4).forEachIndexed { i, view ->
            val chosen = now.quickActions.getOrNull(i)
            val action = chosen?.let(registry::find)
            val task = chosen?.takeIf { it.startsWith(TAUGHT) }?.removePrefix(TAUGHT)?.takeIf { name -> taught.all.value.orEmpty().any { it.name == name && it.approved } }
            setViewVisibility(view, if (action == null && task == null) View.GONE else View.VISIBLE)
            if (task != null) { setTextViewText(view, task); setOnClickPendingIntent(view, press("$BUTTON$i")) }
            if (action != null) {
                setTextViewText(view, action.description.inLanguage(texts.screenLanguage).let { if (it.length > 32) action.id.replace('_', ' ') else it })
                // Android lets a widget open a screen only directly.
                setOnClickPendingIntent(view, if (action.id == "look_open" && now.askPictures && !registry.kids) look() else press("$BUTTON$i"))
            }
        }
    }

    internal fun chat(answer: String) = mic(R.layout.widget_chat).apply {
        val words = context.inAppLanguage()
        setTextViewText(R.id.answer, answer.ifBlank { words.getString(R.string.widget_empty) })
        setTextViewText(R.id.type, words.getString(R.string.widget_type))
        setOnClickPendingIntent(R.id.type, start(WakeActivity.TYPE))
        setOnClickPendingIntent(R.id.answer, start(WakeActivity.TYPE))
    }

    private fun look() = PendingIntent.getActivity(
        context, 31, Intent(context, app.ultron.assistant.UltronActivity::class.java).putExtra(app.ultron.assistant.UltronActivity.EXTRA_OPEN, "look").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun notification(now: UltronSettings) = context.inAppLanguage().let { words ->
        manager.createNotificationChannel(NotificationChannel("quick", words.getString(R.string.channel_quick), NotificationManager.IMPORTANCE_LOW))
        NotificationCompat.Builder(words, "quick").setSmallIcon(R.drawable.ic_mic).setContentTitle(words.getString(R.string.quick_title))
            .setOngoing(true).setSilent(true).setShowWhen(false).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(start(WakeActivity.LISTEN))
            .addAction(R.drawable.ic_mic, words.getString(R.string.tile_talk), start(WakeActivity.LISTEN))
            .addAction(R.drawable.ic_check, words.getString(R.string.lock_flashlight), press(LIGHT))
            .addAction(R.drawable.ic_timer, words.getString(R.string.lock_timer, now.quickTimerMinutes), press(TIMER))
            .build()
    }

    /** Runs what the user chose for this button. Goes through the registry like everything else. */
    suspend fun pressed(button: String): ActionResult? {
        val now = settings.current()
        return when {
            button == LIGHT -> registry.run("flashlight_toggle", byUser = true)
            button == TIMER -> registry.run("timer_start", mapOf("seconds" to now.quickTimerMinutes * 60), byUser = true)
            button.startsWith(BUTTON) -> now.quickActions.getOrNull(button.removePrefix(BUTTON).toIntOrNull() ?: -1)?.let { if (it.startsWith(TAUGHT)) registry.run("taught_run", mapOf("name" to it.removePrefix(TAUGHT)), byUser = true) else registry.run(it, byUser = true) }
            else -> null
        }
    }

    companion object {
        private const val NOTIFICATION = 21
        const val LIGHT = "quick_light"
        const val TIMER = "quick_timer"
        const val BUTTON = "quick_button_"
        /** Before the name of a task that the user taught. */
        const val TAUGHT = "taught:"

        /** Actions that fit a button: they need no words and ask no question. */
        fun fitting(registry: ActionRegistry) = registry.definitions.filter { action -> !action.needsConfirmation && action.parameters.none { it.required } && action.id !in setOf("ring_stop", "send_text") }
    }
}

@AndroidEntryPoint
class QuickReceiver : BroadcastReceiver() {
    @Inject lateinit var quick: QuickSurfaces
    @Inject lateinit var texts: SpokenTexts
    @Inject lateinit var speaker: Speaker
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch {
            try {
                val button = intent.action.orEmpty()
                val done = quick.pressed(button) ?: return@launch quick.draw()
                val text = texts.result(done, texts.screenLanguage)
                // The light and the timer show by themselves that they worked.
                val quiet = done is ActionResult.Done && (button == QuickSurfaces.LIGHT || button == QuickSurfaces.TIMER)
                if (!quiet) speaker.say(text)
                Toast.makeText(context, text.take(200), Toast.LENGTH_LONG).show()
            } finally {
                result.finish()
            }
        }
    }
}

/** Android calls this when a widget is added or the phone restarts. */
@AndroidEntryPoint
abstract class UltronWidget : AppWidgetProvider() {
    @Inject lateinit var quick: QuickSurfaces
    @Inject @MainScope lateinit var scope: CoroutineScope
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { scope.launch { quick.draw() } }
}

@AndroidEntryPoint class CoreWidget : UltronWidget() {
    // The launcher tells here where the widget stands: on the home screen or on the lock screen.
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) { super.onAppWidgetOptionsChanged(context, manager, id, options); scope.launch { quick.draw() } }
}
@AndroidEntryPoint class MicWidget : UltronWidget()
@AndroidEntryPoint class ButtonsWidget : UltronWidget()
@AndroidEntryPoint class ChatWidget : UltronWidget()

/** Starts listening from the quick settings panel, which also opens on the lock screen. */
class TalkTile : TileService() {
    override fun onClick() {
        val open = WakeActivity.intent(this, WakeActivity.LISTEN)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 5, open, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(open)
        }
    }
}
