package app.ultron.assistant.core.handy

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.speech.Speaker
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Keeps the phone silent until a moment, and then puts it back as it was. Alarms ring all the time. */
@Singleton
class QuietUntil @Inject constructor(
    @param:ApplicationContext private val context: Context, private val speaker: Speaker, private val device: DeviceState, private val box: AlertBox, private val texts: SpokenTexts,
) {
    private val file = context.getSharedPreferences("quiet_until", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    val until: Long get() = file.getLong("at", 0)

    fun start(at: Long, vibrate: Boolean) {
        // Said twice: the way it was before the first time is what comes back.
        if (until != 0L) put(back = true)
        val now = file.edit().putLong("at", at).putBoolean("vibrate", vibrate)
        if (vibrate) {
            now.putInt("before", audio.ringerMode)
            // A phone that is silent stays silent.
            if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        } else {
            now.putInt("before", notifications.currentInterruptionFilter)
            // The user's own rules for Do Not Disturb may hold alarms back. Then only alarms are let through.
            val ring = notifications.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
            val filter = if (ring) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALARMS
            if (notifications.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) notifications.setInterruptionFilter(filter)
        }
        now.apply()
        plan(at)
    }

    /** False when it was not on. */
    fun stop(): Boolean {
        if (until == 0L) return false
        alarms.cancel(pending()); put(back = true); file.edit().clear().apply()
        return true
    }

    private fun put(back: Boolean) {
        if (!back) return
        val before = file.getInt("before", -1)
        if (file.getBoolean("vibrate", false)) {
            // Changed by hand in the meantime: that is what the user wants now.
            if (audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE && before >= 0) audio.ringerMode = before
        } else if (before == NotificationManager.INTERRUPTION_FILTER_ALL && notifications.isNotificationPolicyAccessGranted) notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
    }

    private fun plan(at: Long) {
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending()) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending())
    }
    private fun pending() = PendingIntent.getBroadcast(context, 0, Intent(context, QuietUntilReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** At the alarm, and after a restart, which forgets alarms. */
    internal fun look() {
        val at = until
        if (at == 0L) return
        if (at > System.currentTimeMillis() + 1_000) return plan(at)
        stop()
        if (!device.isLocked() && !box.inCall()) speaker.say(LocalizedText("השקט נגמר. הטלפון חזר למצב הקודם.", "The quiet time is over. The phone is as it was before.").inLanguage(texts.screenLanguage))
    }
}

@AndroidEntryPoint
class QuietUntilReceiver : BroadcastReceiver() {
    @Inject lateinit var quiet: QuietUntil
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch { try { quiet.look() } catch (e: RuntimeException) { ErrorLog.note("quiet until ${e.javaClass.simpleName}") } finally { result.finish() } }
    }
}
