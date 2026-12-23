package app.ultron.assistant.core.friends

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.schedule.openApp
import app.ultron.assistant.di.MainScope
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AndroidFriendHardware @Inject constructor(@param:ApplicationContext private val context: Context, private val engine: Lazy<ChatEngine>) : FriendHardware {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun mayTalk() = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL && audio.mode == AudioManager.MODE_NORMAL && engine.get().state.value.let { !it.listening && !it.thinking }

    override fun keepWatch(connected: Boolean, look: Boolean) {
        val pending = PendingIntent.getBroadcast(context, 0, Intent(context, FriendReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (look) alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY, pending) else alarms.cancel(pending)
        val service = Intent(context, FriendService::class.java)
        FriendService.wanted = connected
        // A service that was asked for but has not started yet must first show its notification. It then ends by itself.
        if (!connected) { if (FriendService.running) context.stopService(service) }
        // Android may refuse this from the background. Then the look every 15 minutes still works.
        else try { ContextCompat.startForegroundService(context, service) } catch (e: IllegalStateException) { ErrorLog.note("friend service", e) }
    }

    private companion object { const val EVERY = 15 * 60_000L }
}

/** Every 15 minutes, or later when the phone sleeps deeply. */
@AndroidEntryPoint
class FriendReceiver : BroadcastReceiver() {
    @Inject lateinit var link: FriendLink
    @Inject lateinit var hardware: FriendHardware
    @Inject lateinit var settings: app.ultron.assistant.core.settings.SettingsStore
    @Inject @MainScope lateinit var scope: CoroutineScope
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch {
            try {
                hardware.keepWatch(connected = settings.current().friendsFast, look = true)
                withTimeoutOrNull(8_000) { link.look() }
            } finally { result.finish() }
        }
    }
}

/** Does nothing itself. While it runs, Android leaves Ultron open, and with it the connection of [FriendLink]. */
@AndroidEntryPoint
class FriendService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val words = inAppLanguage()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("friends", words.getString(R.string.friends_title), NotificationManager.IMPORTANCE_MIN))
        val notification = NotificationCompat.Builder(words, "friends").setSmallIcon(R.drawable.ic_lists).setContentTitle(words.getString(R.string.friends_waiting)).setOngoing(true).setContentIntent(openApp(this)).build()
        try {
            ServiceCompat.startForeground(this, 22, notification, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (e: IllegalStateException) { ErrorLog.note("friend service", e); stopSelf(); return START_NOT_STICKY }
        running = true
        // Without an intent, Android itself started it again.
        if (intent != null && !wanted) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() { running = false; super.onDestroy() }

    companion object { @Volatile internal var wanted = false; @Volatile internal var running = false }
}
