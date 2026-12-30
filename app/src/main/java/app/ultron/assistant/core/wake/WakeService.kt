package app.ultron.assistant.core.wake

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.core.Speed
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.wake.WakeWindow
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

data class WakeStatus(val running: Boolean = false, val listening: Boolean = false, val paused: PauseReason? = null, val wokeToday: Int = 0)

/** Shared between the service, the screens and the events that start it. */
@Singleton
class Wake @Inject constructor(@param:ApplicationContext private val context: Context, private val loop: dagger.Lazy<WakeLoop>) {
    private val file = context.getSharedPreferences("wake", Context.MODE_PRIVATE)
    val status = MutableStateFlow(WakeStatus(wokeToday = wokeToday()))
    val scores = MutableStateFlow<Map<WakePhrase, Float>>(emptyMap())
    /** Paused with the button in the notification, until it is pressed again. */
    val pausedByUser = MutableStateFlow(false)
    /** Paused by voice for some time. Kept on the disk, so that it also holds when Android restarts Ultron. */
    var pausedUntil: Long = file.getLong("paused_until", 0)
        private set

    fun pauseUntil(time: Long) {
        pausedUntil = time
        file.edit { putLong("paused_until", time) }
    }

    val userPaused get() = pausedByUser.value || System.currentTimeMillis() < pausedUntil

    fun togglePause() {
        val paused = userPaused
        pauseUntil(0)
        pausedByUser.value = !paused
    }

    /** True while a screen of the app uses the microphone for its own test. */
    val testing = MutableStateFlow(false)

    private fun wokeToday() = if (file.getString("day", "") == LocalDate.now().toString()) file.getInt("woke", 0) else 0

    /** Only a number is kept. No sound and no text. */
    fun countWake() {
        val count = wokeToday() + 1
        file.edit { putString("day", LocalDate.now().toString()).putInt("woke", count) }
        status.value = status.value.copy(wokeToday = count)
    }

    fun mayListen() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts the service. Android refuses when Ultron is in the background, except while the system
     * keeps one of its services connected: the digital assistant, or screen control.
     */
    fun start(): Boolean {
        if (!mayListen()) return false
        if (quiet) {
            val before = withNotification
            withNotification = false
            loop.get().start()
            if (before) context.stopService(Intent(context, WakeService::class.java))
            return true
        }
        return status.value.running || startService()
    }

    private fun startService(): Boolean {
        return try {
            ContextCompat.startForegroundService(context, Intent(context, WakeService::class.java))
            true
        } catch (_: IllegalStateException) { // ForegroundServiceStartNotAllowedException is one of these.
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun stop() {
        loop.get().stop()
        context.stopService(Intent(context, WakeService::class.java))
    }

    /** Android's own service for the assistant is running. It is there to listen for a wake word, so no notification is needed. */
    @Volatile private var assistant = false
    /**
     * The accessibility service is connected. Android passes its own right to the microphone on to it (BIND_INCLUDE_CAPABILITIES),
     * so listening needs no notification either, and the phone keeps its own assistant.
     */
    @Volatile private var control = false
    /** [WakeService] is the one that listens. */
    val shown = MutableStateFlow(false)
    internal var withNotification by shown::value
    /** The user swiped the notification away. It does not come back while the same service goes on. */
    @Volatile internal var dismissed = false
    /** The advice in the chat about removing the notification was closed. */
    val adviceClosed = MutableStateFlow(file.getBoolean("advice_closed", false))
    fun closeAdvice() { adviceClosed.value = true; file.edit { putBoolean("advice_closed", true) } }
    /** This phone gives only silence in that way. Kept for each of the two ways, and asked again after every update of the phone. */
    private fun blockedAs(way: String) = file.getString(way, null) == Build.FINGERPRINT
    private var blockedHere
        get() = blockedAs(way)
        set(value) = way.let { file.edit { if (value) putString(it, Build.FINGERPRINT) else remove(it) } }
    private val way get() = if (assistant) "quiet_blocked" else "quiet_blocked_control"
    /** The switch to the notification is only a try, until something is heard there. */
    private var trying = false
    /** Nothing is heard in either way, for example because the microphone is switched off for all apps. */
    private var deaf = false

    /** Listening needs no notification now. */
    internal val quiet get() = (assistant || control) && !blockedHere
    /** One of the two ways is set up. */
    val alwaysOn get() = assistant || control
    /** For diagnostics. */
    val how get() = when { !status.value.running -> "not running"; withNotification -> "with the notification"; assistant -> "as the assistant"; control -> "through accessibility"; else -> "without a service" }
    /** Both are gone after several crashes in a row: Android then stops starting the services of an app again. */
    val connected get() = "assistant ${if (assistant) "yes" else "no"}, accessibility ${if (control) "yes" else "no"}${if (blockedHere) ", and only silence was heard without the notification" else ""}"
    val hasNotification get() = withNotification

    fun assistantReady() { assistant = true }

    /** The user chose another assistant. */
    fun assistantGone() {
        assistant = false
        goOn()
    }

    fun controlReady() { control = true }

    /** The user switched the accessibility service off. */
    fun controlGone() {
        control = false
        goOn()
    }

    /** One of the two ways without a notification ended. The other one may still be there. */
    private fun goOn() {
        if (status.value.running && !withNotification && !quiet) { loop.get().stop(); if (!startService()) askToStart(R.string.wake_stopped_by_android) }
    }

    internal fun heard() { trying = false; deaf = false }

    internal fun blocked() {
        when {
            withNotification && trying -> { // It was not the missing notification.
                trying = false
                deaf = true
                blockedHere = false
                start()
            }
            !withNotification && !deaf && status.value.running -> {
                app.ultron.assistant.core.ErrorLog.note("wake: only silence without the notification")
                blockedHere = true
                trying = true
                loop.get().stop()
                if (!startService()) { blockedHere = false; trying = false; deaf = true; start() }
            }
        }
    }

    /** After a restart, or when Android closed the service: one tap brings it back. */
    fun askToStart(@StringRes reason: Int) {
        val words = context.inAppLanguage()
        val start = PendingIntent.getForegroundService(context, 0, Intent(context, WakeService::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(words, askChannel(context, words))
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(words.getString(R.string.wake_tap))
            .setContentText(words.getString(reason))
            .setContentIntent(start)
            .setAutoCancel(true)
        // As the phone's assistant, Ultron comes back without this tap. That is worth saying here.
        if (!isDefaultAssistant(context)) {
            notification.addAction(0, words.getString(R.string.wake_always), alwaysOn(context))
        }
        context.getSystemService(NotificationManager::class.java).notify(ASK_ID, notification.build())
    }

    companion object {
        const val ASK_ID = 11
        fun channel(context: Context, words: Context): String {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.channel_wake), NotificationManager.IMPORTANCE_LOW))
            return CHANNEL
        }

        const val CHANNEL = "wake"

        /** Its own channel, so it still comes when the user hid the permanent notification. */
        private fun askChannel(context: Context, words: Context): String {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel("wake_ask", words.getString(R.string.wake_tap), NotificationManager.IMPORTANCE_LOW))
            return "wake_ask"
        }

        /** Only the user can hide the permanent notification, in Android's settings. The listening goes on without it. */
        fun isNotificationHidden(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return !manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        }
    }
}

/** The listening itself. [WakeService] runs it with a notification, or Android's own assistant service without one: see [Wake.start]. */
@Singleton
class WakeLoop @Inject constructor(
    @param:ApplicationContext private val context: Context, private val wake: Wake, private val listener: WakeListener, private val settings: SettingsStore,
    private val engine: ChatEngine, private val window: WakeWindow, @param:MainScope private val scope: CoroutineScope,
    private val control: app.ultron.assistant.core.phone.ScreenControl, private val caller: app.ultron.assistant.core.calls.Caller,
) {
    private var work: Job? = null
    private var checking: Job? = null
    /** Set while the recognizer gets its sound from this service. */
    @Volatile private var feed: AudioFeed? = null
    @Volatile private var busyOutside = false
    @Volatile private var settingsNow: UltronSettings? = null
    @Volatile private var silenced = false
    private var failures = 0

    val active get() = work?.isActive == true

    fun stop() {
        checking?.cancel()
        work?.cancel()
        work = null
        silenced = false
        wake.status.value = wake.status.value.copy(running = false, listening = false, paused = null)
        wake.pausedByUser.value = false
    }

    /**
     * Android gives silence to an app that may not hear in the background. When no other app is recording either, it is this phone
     * that does not let its assistant listen quietly, and then the service with the notification takes over.
     */
    private fun checkBlocked() {
        checking?.cancel()
        checking = scope.launch {
            delay(BLOCKED_MILLIS)
            val audio = context.getSystemService(AudioManager::class.java)
            if (silenced && audio.mode == AudioManager.MODE_NORMAL && audio.activeRecordingConfigurations.size <= 1) microphoneBlocked()
        }
    }

    // Not from inside the job that is being stopped.
    private fun microphoneBlocked() { scope.launch { wake.blocked() } }

    fun start() {
        if (active) return
        context.getSystemService(NotificationManager::class.java).cancel(Wake.ASK_ID)
        wake.status.value = wake.status.value.copy(running = true)
        work = scope.launch {
            launch { settings.settings.collect { settingsNow = it } }
            // Ultron talks, or listens in another way. It must not wake itself up.
            launch {
                combine(engine.state, engine.speaking, wake.testing) { state, speaking, testing ->
                    testing || speaking || state.listening && feed?.open != true
                }.distinctUntilChanged().collect { busyOutside = it }
            }
            settings.current().let { settingsNow = it }
            while (true) {
                val reason = pauseReason()
                wake.status.value = wake.status.value.copy(paused = reason, listening = reason == null)
                if (reason != null) {
                    delay(if (reason == PauseReason.BUSY) 300 else 2_000)
                    continue
                }
                val now = settingsNow ?: settings.current()
                // A model or microphone error must not end the loop for good while the notification still says "listening".
                val opened = try {
                    listener.listen(now.wakePhrases, now.wakeSensitivity, events, now.ownWake) {
                        feed?.open == true || pauseReason() == null && sameModels(now, settingsNow)
                    }
                } catch (cancelled: kotlin.coroutines.cancellation.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    app.ultron.assistant.core.ErrorLog.note("wake", e)
                    false
                }
                if (opened) failures = 0 else {
                    if (++failures == 3) microphoneBlocked()
                    wake.status.value = wake.status.value.copy(paused = PauseReason.MICROPHONE, listening = false)
                    delay(5_000)
                }
            }
        }
    }

    private fun sameModels(before: UltronSettings, after: UltronSettings?) =
        after == null || before.wakePhrases == after.wakePhrases && before.wakeSensitivity == after.wakeSensitivity && before.ownWake == after.ownWake

    private var batteryCheckedAt = 0L
    private var charging = false
    private var battery = 100

    /** Asked many times a second, so it only looks at things that are quick to read. */
    private fun pauseReason(): PauseReason? {
        val now = settingsNow
        val mode = context.getSystemService(AudioManager::class.java).mode
        if (System.currentTimeMillis() - batteryCheckedAt > 30_000) {
            batteryCheckedAt = System.currentTimeMillis()
            val manager = context.getSystemService(BatteryManager::class.java)
            charging = manager.isCharging
            battery = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            Speed.battery(battery, charging)
        }
        return when {
            wake.userPaused -> PauseReason.USER
            mode == AudioManager.MODE_RINGTONE || (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) && !(now?.callWake == true && control.ready) -> PauseReason.CALL
            now == null -> PauseReason.BUSY
            now.wakeOnlyCharging && !charging -> PauseReason.CHARGING
            battery < now.wakeMinBattery && !charging -> PauseReason.BATTERY
            inQuietHours(LocalTime.now(), now.quietFrom, now.quietTo) -> PauseReason.QUIET_HOURS
            busyOutside || caller.listening -> PauseReason.BUSY
            else -> null
        }
    }

    private val events = object : WakeEvents {
        override fun onScores(scores: Map<WakePhrase, Float>) { wake.scores.value = scores }

        override fun onWake(phrase: WakePhrase, feed: AudioFeed) {
            this@WakeLoop.feed = feed
            wake.countWake()
            Speed.wakeHeard()
            scope.launch { window.wake(feed) }
        }

        override fun onSilenced(silenced: Boolean) {
            wake.status.value = wake.status.value.copy(paused = if (silenced) PauseReason.MICROPHONE else null, listening = !silenced)
            this@WakeLoop.silenced = silenced
            if (silenced) checkBlocked() else { checking?.cancel(); wake.heard() }
        }
    }

    private companion object { const val BLOCKED_MILLIS = 15_000L }
}

/** Keeps the microphone on when Ultron is not the phone's assistant. Android demands a permanent notification for it, with Pause and Stop. */
@AndroidEntryPoint
class WakeService : Service() {
    @Inject lateinit var wake: Wake
    @Inject lateinit var loop: WakeLoop
    @Inject lateinit var settings: SettingsStore
    @Inject @MainScope lateinit var scope: CoroutineScope
    private var notes: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> {
                scope.launch { settings.update { it.copy(wakeOn = false) } }
                stopSelf()
                return START_NOT_STICKY
            }
            PAUSE -> wake.togglePause()
            DISMISSED -> { wake.dismissed = true; return START_STICKY }
        }
        if ((!loop.active || notes == null) && !start()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun start(): Boolean {
        try {
            ServiceCompat.startForeground(this, ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) { // Android restarted the service in the background, where the microphone is not allowed.
            Log.i("Ultron", "wake service not allowed: ${e.javaClass.simpleName}")
            wake.askToStart(R.string.wake_stopped_by_android)
            // Android closes the whole app when a service that promised a notification never shows it.
            runCatching { ServiceCompat.startForeground(this, ID, notification(), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0) }
            return false
        }
        if (wake.quiet) { // The assistant or the accessibility service became ready in the meantime, and listens by itself.
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            wake.start()
            stopSelf()
            return true
        }
        notes = scope.launch { wake.status.distinctUntilChangedBy { it.paused }.drop(1).collect { showNotification() } }
        wake.dismissed = false
        wake.withNotification = true
        loop.start()
        return true
    }

    /** Every pause used to bring back a notification that the user had swiped away. */
    private fun showNotification() { if (!wake.dismissed) getSystemService(NotificationManager::class.java).notify(ID, notification()) }

    private fun notification(): Notification {
        val words = inAppLanguage()
        val paused = wake.status.value.paused?.takeIf { it != PauseReason.BUSY }
        val assistant = isDefaultAssistant(this)
        fun button(action: String) = PendingIntent.getService(this, action.hashCode(), Intent(this, WakeService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(words, Wake.channel(this, words))
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(words.getString(if (paused == null) R.string.wake_listening else paused.label))
            .setContentText(words.getString(if (assistant) R.string.wake_private else R.string.wake_note_why))
            .setContentIntent(if (assistant) openApp(this) else alwaysOn(this))
            .setDeleteIntent(button(DISMISSED))
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET) // Never on the lock screen.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, words.getString(if (paused == PauseReason.USER) R.string.timer_resume else R.string.timer_pause), button(PAUSE))
            .addAction(0, words.getString(R.string.ring_stop), button(STOP))
            .apply { if (!assistant) addAction(0, words.getString(R.string.wake_note_remove), alwaysOn(this@WakeService)) }
            .build()
    }

    override fun onDestroy() {
        notes?.cancel()
        // When the assistant took over, the listening goes on there.
        if (wake.withNotification) loop.stop()
        wake.withNotification = false
        super.onDestroy()
    }

    private companion object {
        const val ID = 10
        const val STOP = "stop"
        const val PAUSE = "pause"
        const val DISMISSED = "dismissed"
    }
}

/** Opens the page where Ultron becomes the phone's assistant, which is the only way to listen without a notification. */
private fun alwaysOn(context: Context) = PendingIntent.getActivity(context, 12, Intent(context, UltronActivity::class.java).putExtra(UltronActivity.EXTRA_ALWAYS_ON, true), PendingIntent.FLAG_IMMUTABLE)

val PauseReason.label: Int
    @StringRes get() = when (this) {
        PauseReason.USER -> R.string.wake_paused_user
        PauseReason.CALL -> R.string.wake_paused_call
        PauseReason.BUSY -> R.string.wake_paused_busy
        PauseReason.CHARGING -> R.string.wake_paused_charging
        PauseReason.QUIET_HOURS -> R.string.wake_paused_quiet
        PauseReason.BATTERY -> R.string.wake_paused_battery
        PauseReason.MICROPHONE -> R.string.wake_paused_microphone
    }
