package app.ultron.assistant.core.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.core.content.edit
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class SeenEarbuds(val name: String, val at: Long, val place: Place?)

interface Earbuds {
    /** The name of the Bluetooth earbuds or speaker that is connected now. */
    fun connected(): String?
    /** Plays a loud sound in them for some seconds. False when they are gone. */
    suspend fun ring(): Boolean
    fun lastSeen(): SeenEarbuds?
}

/** Remembers when, and if allowed where, earbuds were last connected. Only the last one, only on the phone. */
@Singleton
class EarbudsMemory @Inject constructor(@ApplicationContext context: Context, private val places: PlaceFinder, private val permissions: PermissionManager) {
    private val file = context.getSharedPreferences("earbuds", Context.MODE_PRIVATE)

    suspend fun seen(name: String) {
        val place = if (permissions.isGranted(AppPermission.LOCATION_ALWAYS)) withTimeoutOrNull(6_000) { places.here() } else null
        file.edit { clear(); putString("name", name); putLong("at", System.currentTimeMillis()); if (place != null) { putString("lat", "${place.latitude}"); putString("lon", "${place.longitude}") } }
    }

    fun last(): SeenEarbuds? = file.getString("name", null)?.let { name ->
        SeenEarbuds(name, file.getLong("at", 0), file.getString("lat", null)?.let { Place(name, it.toDouble(), file.getString("lon", "0")!!.toDouble()) })
    }
}

class AndroidEarbuds @Inject constructor(@ApplicationContext context: Context, private val memory: EarbudsMemory) : Earbuds {
    private val audio = context.getSystemService(AudioManager::class.java)
    private fun device() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in KINDS }

    override fun connected() = device()?.productName?.toString()
    override fun lastSeen() = memory.last()

    override suspend fun ring(): Boolean = withContext(Dispatchers.IO) {
        val target = device() ?: return@withContext false
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val samples = ShortArray(RATE) { i -> (sin(2 * PI * (if (i % (RATE / 4) < RATE / 8) 2_600 else 3_400) * i / RATE) * 30_000).toInt().toShort() }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(samples.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        try {
            track.setPreferredDevice(target)
            track.write(samples, 0, samples.size)
            track.setLoopPoints(0, samples.size, -1)
            track.setVolume(0.1f)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
            track.play()
            // Grows slowly, in case an ear is still there.
            repeat(SECONDS * 2) { step -> track.setVolume(((step + 1) / 10f).coerceAtMost(1f)); delay(500); if (device() == null) return@withContext false }
            true
        } finally {
            track.release()
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
        }
    }

    private companion object {
        const val RATE = 22_050
        const val SECONDS = 15
        val KINDS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)
    }
}
