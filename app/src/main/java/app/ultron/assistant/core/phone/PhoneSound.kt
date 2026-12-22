package app.ultron.assistant.core.phone

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class PhoneSound @Inject constructor(@ApplicationContext context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun stream(name: String?) = when (name) {
        "ring" -> AudioManager.STREAM_RING
        "alarm" -> AudioManager.STREAM_ALARM
        "call" -> AudioManager.STREAM_VOICE_CALL
        "notification" -> AudioManager.STREAM_NOTIFICATION
        else -> AudioManager.STREAM_MUSIC
    }

    fun percent(name: String? = null): Int {
        val stream = stream(name)
        val least = audio.getStreamMinVolume(stream)
        val most = audio.getStreamMaxVolume(stream)
        return if (most == least) 0 else ((audio.getStreamVolume(stream) - least) * 100f / (most - least)).roundToInt()
    }

    /** The phone has only a few steps, so the result can be a little different. Returns what was set. */
    fun setPercent(name: String?, percent: Int): Int {
        val stream = stream(name)
        val least = audio.getStreamMinVolume(stream)
        val most = audio.getStreamMaxVolume(stream)
        audio.setStreamVolume(stream, least + ((most - least) * percent.coerceIn(0, 100) / 100f).roundToInt(), AudioManager.FLAG_SHOW_UI)
        return percent(name)
    }

    fun mute(on: Boolean) = audio.adjustStreamVolume(
        AudioManager.STREAM_MUSIC, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI,
    )

    fun setRinger(mode: String) {
        audio.ringerMode = when (mode) {
            "silent" -> AudioManager.RINGER_MODE_SILENT
            "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
    }

    fun doNotDisturb(on: Boolean) = notifications.setInterruptionFilter(
        if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
    )
}
