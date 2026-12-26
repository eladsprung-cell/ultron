package app.ultron.assistant.core.music

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.chat.SpokenTexts
import app.ultron.assistant.core.control.AppCloser
import app.ultron.assistant.core.control.Closed
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [app] is a package, or empty for everything that plays. */
data class Sleep(val at: Long, val app: String, val name: String)

/** One timer that stops what is playing, or closes an app. The sound fades out over the last half minute. */
@Singleton
class SleepTimer @Inject constructor(
    @param:ApplicationContext private val context: Context, private val players: Players, private val closer: AppCloser, private val finder: AppFinder,
    private val box: AlertBox, private val settings: SettingsStore, private val device: DeviceState, private val texts: SpokenTexts,
) {
    private val file = context.getSharedPreferences("sleep_timer", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    @Volatile private var fading = false

    /** [late] is how long ago it may have ended. Android can wake Ultron some minutes late, and the music has to stop then too. */
    fun now(late: Long = 60_000): Sleep? {
        val at = file.getLong("at", 0)
        // Android forgets alarms in a restart, and the music stopped then anyway.
        val restarted = SystemClock.elapsedRealtime() < file.getLong("up", 0)
        if (at == 0L || restarted || at < System.currentTimeMillis() - late) return null
        return Sleep(at, file.getString("app", "").orEmpty(), file.getString("name", "").orEmpty())
    }

    fun set(sleep: Sleep) {
        file.edit().putLong("at", sleep.at).putString("app", sleep.app).putString("name", sleep.name).putLong("up", SystemClock.elapsedRealtime()).apply()
        val from = maxOf(sleep.at - FADE, System.currentTimeMillis())
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, from, pending())
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, from, pending())
    }

    /** False when there was none. During the fade the sound comes back. */
    fun cancel(): Boolean {
        val was = now() != null
        alarms.cancel(pending()); file.edit().clear().apply(); fading = false
        return was
    }

    private fun pending() = PendingIntent.getBroadcast(context, 0, Intent(context, SleepReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    internal suspend fun ring() {
        val sleep = now(LATE) ?: return
        // Another timer may be set while this one fades.
        fun mine() = fading && now(LATE)?.at == sleep.at
        fading = true
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val floor = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        val fades = audio.isMusicActive && !audio.isVolumeFixed
        var last = before
        try {
            while (mine()) {
                val left = sleep.at - System.currentTimeMillis()
                if (left <= 0) break
                if (fades) {
                    // Somebody who turns the volume by hand wants another volume, so it is left alone from then on.
                    if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != last) break
                    val wanted = (floor + (before - floor) * left.coerceAtMost(FADE).toFloat() / FADE).toInt().coerceIn(floor, before)
                    if (wanted != last) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0); last = wanted }
                }
                delay(250)
            }
            delay((sleep.at - System.currentTimeMillis()).coerceIn(0, FADE))
            if (!mine()) return
            finish(sleep)
            delay(400) // The player needs a moment to stop before the volume comes back.
        } finally {
            withContext(NonCancellable) { if (fades && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == last) audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0) }
            fading = false
        }
        if (now(LATE)?.at == sleep.at) file.edit().clear().apply()
    }

    private suspend fun finish(sleep: Sleep) {
        // A call is never touched.
        if (box.inCall()) return tell("הטיימר נגמר בזמן שיחה, אז לא נגעתי בכלום.", "The sleep timer ended during a call, so I touched nothing.")
        if (sleep.app.isEmpty()) return silence()
        if (box.busy(sleep.app)) return tell("לא סגרתי את ${sleep.name}: היא באמצע משהו, כמו הורדה.", "I did not close ${sleep.name}: it is in the middle of something, such as a download.")
        silence()
        // The list of open apps cannot be reached on a locked phone. There the app is only silent.
        if (device.isLocked()) return
        val names = finder.find(sleep.name).firstOrNull { it.packageName == sleep.app }?.let { it.names + it.name } ?: listOf(sleep.name)
        if (!settings.current().closeApps || closer.one(names.distinct()) != Closed.DONE) tell("השתקתי את ${sleep.name}, אבל לא הצלחתי לסגור אותה.", "I silenced ${sleep.name}, but could not close it.")
    }

    /** The pause key reaches one player. Taking the sound for a moment stops the others that follow Android's rules. */
    private fun silence() {
        players.press(MusicKey.PAUSE)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).build()
        audio.requestAudioFocus(request); audio.abandonAudioFocusRequest(request)
    }

    private fun tell(hebrew: String, english: String) = box.show("sleep", LocalizedText(hebrew, english).inLanguage(texts.screenLanguage), sound = false)

    companion object { const val FADE = 30_000L; private const val LATE = 30 * 60_000L }
}

@AndroidEntryPoint
class SleepReceiver : BroadcastReceiver() {
    @Inject lateinit var timer: SleepTimer
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        // Android gives a background broadcast a minute. The fade takes half of it.
        val result = goAsync()
        scope.launch { try { timer.ring() } catch (e: RuntimeException) { ErrorLog.note("sleep timer ${e.javaClass.simpleName}") } finally { result.finish() } }
    }
}
