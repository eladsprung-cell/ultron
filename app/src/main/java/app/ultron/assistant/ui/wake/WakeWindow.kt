package app.ultron.assistant.ui.wake

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.AudioFeed
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Shows Ultron above whatever is on the screen, starts listening, and goes away when it is done. */
@Singleton
class WakeWindow @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: ChatEngine,
    private val settings: SettingsStore,
    @param:MainScope private val scope: CoroutineScope,
) {
    private var overlay: Overlay? = null
    private val sounds by lazy {
        SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build()
    }
    private val beep by lazy { sounds.load(context, R.raw.wake, 1) }

    /** Loads the sound early, so the first beep is not late. */
    fun prepare() { beep }

    /** [open] starts an activity in the way the caller is allowed to. */
    fun wake(feed: AudioFeed?, open: (Intent) -> Unit = ::openByNotification) {
        scope.launch {
            val now = settings.current()
            if (now.wakeSound) sounds.play(beep, 0.6f, 0.6f, 1, 0, 1f)
            if (now.wakeVibration) context.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        }
        show(open)
        engine.listen(feed)
    }

    /** Runs a sentence as if the user had just said it, and shows the answer or the question. */
    fun ask(sentence: String) {
        show(::openByNotification)
        engine.send(sentence, spoken = true)
    }

    private fun show(open: (Intent) -> Unit) {
        val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val dark = !context.getSystemService(PowerManager::class.java).isInteractive
        if (!locked && !dark && Settings.canDrawOverlays(context)) {
            if (overlay == null) {
                overlay = Overlay(context, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, Gravity.CENTER) { WakeCard(engine, onClose = ::close) }
            }
        } else {
            // A window of an ordinary app cannot appear above the lock screen. This activity can.
            open(Intent(context, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        }
    }

    private fun openByNotification(intent: Intent) {
        // With permission to appear above other apps, Android also lets Ultron open its own screen.
        if (Settings.canDrawOverlays(context)) runCatching { context.startActivity(intent) }
        val words = context.inAppLanguage()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            android.app.NotificationChannel("wake_now", words.getString(R.string.channel_wake_now), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        )
        val pending = PendingIntent.getActivity(context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(words, "wake_now").setSmallIcon(R.drawable.ic_mic).setContentTitle(words.getString(R.string.core_listening))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_CALL).setFullScreenIntent(pending, true)
                .setContentIntent(pending).setAutoCancel(true).setTimeoutAfter(15_000).build(),
        )
    }

    fun close() {
        overlay?.close()
        overlay = null
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
    }

    private companion object { const val NOTIFICATION = 12 }
}
