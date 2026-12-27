package app.ultron.assistant.core.schedule

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.ultron.assistant.ui.quick.Popups
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** setAlarmClock is the one kind of alarm that Android never delays, also in battery saving mode. */
class AndroidAlarmClock @Inject constructor(@param:ApplicationContext private val context: Context) : AlarmClock {
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun set(item: Scheduled) {
        if (!manager.canScheduleExactAlarms()) {
            // Without the exact alarm permission it may ring a little late, but it must not stay silent or ring at an old time.
            manager.cancel(pending(item.id))
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, pending(item.id))
            return
        }
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(item.at, openApp(context)), pending(item.id))
    }

    override fun cancel(id: Long) = manager.cancel(pending(id))

    private fun pending(id: Long) = PendingIntent.getBroadcast(
        context, id.toInt(), Intent(context, RingReceiver::class.java).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

const val EXTRA_ID = "id"
private const val RINGING = "ringing_quiet"

internal fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0, Intent(context, UltronActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
)

/** A context that speaks the language chosen inside the app. Services do not get it by themselves. */
fun Context.inAppLanguage(): Context {
    val locale = AppCompatDelegate.getApplicationLocales()[0] ?: return this
    return createConfigurationContext(android.content.res.Configuration(resources.configuration).apply { setLocale(locale) })
}

/** Before the first unlock after a restart, only the kind is shown and not the private text. */
internal fun Scheduled.title(context: Context): String {
    val unlocked = context.getSystemService(UserManager::class.java).isUserUnlocked
    val kindName = context.getString(
        when (kind) {
            Kind.TIMER -> R.string.ring_timer
            Kind.ALARM -> R.string.ring_alarm
            Kind.REMINDER -> R.string.ring_reminder
        },
    )
    return if (label.isNotBlank() && unlocked) label else kindName
}

class AndroidScheduleNotifier @Inject constructor(@ApplicationContext context: Context) : ScheduleNotifier {
    private val app = context
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun channel(id: String, @StringRes name: Int, importance: Int) = id.also {
        manager.createNotificationChannel(NotificationChannel(id, app.inAppLanguage().getString(name), importance))
    }

    override fun showTimer(timer: Scheduled) {
        val context = app.inAppLanguage()
        val builder = NotificationCompat.Builder(context, channel("timers", R.string.channel_timers, NotificationManager.IMPORTANCE_LOW))
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(timer.title(context))
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
        val paused = timer.pausedMillis
        if (paused == null) {
            builder.setUsesChronometer(true).setChronometerCountDown(true).setWhen(timer.at).setShowWhen(true)
                .setTimeoutAfter((timer.at - System.currentTimeMillis()).coerceAtLeast(1))
        } else {
            builder.setContentText(context.getString(R.string.timer_paused, clockText(paused)))
        }
        manager.notify(tag(timer.id), 0, Popups.dress(builder, app).build())
    }

    override fun hide(id: Long) = manager.cancel(tag(id), 0)

    override fun missed(item: Scheduled) {
        val context = app.inAppLanguage()
        val time = DateFormat.getTimeFormat(context).format(Date(item.at))
        manager.notify(
            tag(item.id) + "missed", 0,
            Popups.dress(builder(context), app, item.title(context), context.getString(R.string.ring_missed, time)).setContentTitle(item.title(context)).setContentText(context.getString(R.string.ring_missed, time)).build(),
        )
    }

    /** A reminder is a notification with a sound. Unlike an alarm, it does not keep ringing. */
    fun remind(item: Scheduled, follow: Boolean = false) {
        val context = app.inAppLanguage()
        manager.notify(
            tag(item.id) + "reminder", 0,
            Popups.dress(builder(context), app, item.title(context), context.getString(R.string.ring_reminder)).setContentTitle(item.title(context)).setContentText(context.getString(R.string.ring_reminder))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .apply { if (follow) addAction(0, context.getString(R.string.follow_done), action(item, RingReceiver.DONE)) }
                .addAction(0, context.getString(R.string.ring_snooze), action(item, RingReceiver.SNOOZE))
                .apply { if (follow) addAction(0, context.getString(R.string.follow_evening), action(item, RingReceiver.EVENING)) }
                .build(),
        )
    }

    fun hideReminder(id: Long) = manager.cancel(tag(id) + "reminder", 0)

    private fun builder(context: Context) =
        NotificationCompat.Builder(context, channel("reminders", R.string.channel_reminders, NotificationManager.IMPORTANCE_HIGH))
            .setSmallIcon(R.drawable.ic_lists)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)

    private fun action(item: Scheduled, name: String) = PendingIntent.getBroadcast(
        app, item.id.toInt(),
        Intent(app, RingReceiver::class.java).setAction(name).putExtra(EXTRA_ID, item.id)
            .putExtra(EXTRA_LABEL, item.label),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The notification that belongs to a ringing alarm or timer. */
    fun ringing(context: Context, item: Scheduled?, findPhone: Boolean, fullScreen: PendingIntent, stop: PendingIntent, more: PendingIntent?): Notification {
        // A channel's sound can only be set when it is created, and the old "ringing" channel was created with the default sound,
        // which played a notification ding over the alarm. So a new channel without sound replaces it.
        manager.createNotificationChannel(NotificationChannel(RINGING, app.inAppLanguage().getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        manager.deleteNotificationChannel("ringing")
        val builder = NotificationCompat.Builder(context, RINGING)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(if (findPhone) context.getString(R.string.ring_find) else item?.title(context))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, context.getString(R.string.ring_stop), stop)
        if (more != null) {
            builder.addAction(0, context.getString(if (item?.kind == Kind.TIMER) R.string.ring_minute else R.string.ring_snooze), more)
        }
        // "Silent" also hides the pop-up, so the channel itself has no sound instead.
        return Popups.dress(builder, app).setSilent(false).setOnlyAlertOnce(true).build()
    }

    private fun tag(id: Long) = "schedule-$id"

    companion object {
        const val EXTRA_LABEL = "label"
    }
}

/** 1:05:09 or 4:30. */
fun clockText(millis: Long): String {
    val seconds = (millis + 999) / 1_000
    val rest = "%02d:%02d".format(java.util.Locale.ROOT, seconds / 60 % 60, seconds % 60)
    return if (seconds >= 3_600) "${seconds / 3_600}:$rest" else rest.removePrefix("0")
}

/** Android calls this at the exact time, also when Ultron is closed. */
@AndroidEntryPoint
class RingReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: Scheduler
    @Inject lateinit var notifier: AndroidScheduleNotifier
    @Inject lateinit var settings: dagger.Lazy<app.ultron.assistant.core.settings.SettingsStore>
    @Inject lateinit var proactive: dagger.Lazy<app.ultron.assistant.core.routine.Proactive>
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0)
        val result = goAsync()
        scope.launch {
            try {
                if (intent.action == DONE || intent.action == EVENING) {
                    val label = intent.getStringExtra(AndroidScheduleNotifier.EXTRA_LABEL).orEmpty()
                    notifier.hideReminder(id)
                    scheduler.stopFollowing(label)
                    if (intent.action == EVENING) {
                        val now = scheduler.localNow()
                        scheduler.plan(Kind.REMINDER, now.toLocalDate().atTime(19, 0).let { if (it > now) it else it.plusDays(1) }, label = label)
                    }
                    return@launch
                }
                if (intent.action == SNOOZE) {
                    notifier.hideReminder(id)
                    scheduler.stopFollowing(intent.getStringExtra(AndroidScheduleNotifier.EXTRA_LABEL).orEmpty())
                    val later = scheduler.localNow().plusMinutes(10)
                    scheduler.plan(Kind.REMINDER, later, label = intent.getStringExtra(AndroidScheduleNotifier.EXTRA_LABEL).orEmpty())
                    return@launch
                }
                val item = scheduler.find(id)?.takeIf { it.enabled && it.pausedMillis == null } ?: return@launch
                if (item.kind == Kind.REMINDER) {
                    // The settings can be read only after the first unlock. Before it, a reminder simply comes once.
                    val open = context.getSystemService(UserManager::class.java).isUserUnlocked
                    val now = if (open) settings.get().current() else null
                    val follow = item.seconds == 0L && now?.followReminders == true && item.label.isNotBlank()
                    if (item.followed > 0 && follow && !proactive.get().goodMoment()) scheduler.follow(item.label, item.followed, WAIT_MINUTES)
                    else {
                        notifier.remind(item, follow)
                        if (follow && item.followed < MOST_FOLLOWED) scheduler.follow(item.label, item.followed + 1, now.followMinutes.toLong())
                    }
                }
                else ContextCompat.startForegroundService(context, RingService.intent(context, item))
                scheduler.fired(item)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val SNOOZE = "app.ultron.assistant.SNOOZE_REMINDER"
        const val DONE = "app.ultron.assistant.DONE_REMINDER"
        const val EVENING = "app.ultron.assistant.EVENING_REMINDER"
        private const val MOST_FOLLOWED = 2
        /** At night, on Shabbat, in a call or while driving it waits, and that does not count. */
        private const val WAIT_MINUTES = 60L
    }
}

/** Sets everything again after a restart, an app update, or a change of time or time zone. */
@AndroidEntryPoint
class RestoreReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: Scheduler
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in EXPECTED) return
        val result = goAsync()
        scope.launch {
            try {
                scheduler.restoreAll()
            } finally {
                result.finish()
            }
        }
    }

    private companion object {
        val EXPECTED = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
