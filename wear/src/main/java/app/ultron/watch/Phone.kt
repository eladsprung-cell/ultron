package app.ultron.watch

import android.app.KeyguardManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.core.net.toUri
import app.ultron.watchlink.FromWatch
import app.ultron.watchlink.ToWatch
import app.ultron.watchlink.WatchLine
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Google's Data Layer. It only connects apps with the same name and the same signature. */
class DataLine(private val context: Context) : PhoneLine {
    @Volatile private var phone: String? = null

    override suspend fun ask(path: String, words: FromWatch): ToWatch? = try {
        val nodes = Wearable.getCapabilityClient(context).getCapability(WatchLine.PHONE, CapabilityClient.FILTER_REACHABLE).await().nodes
        val node = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        phone = node?.id
        node?.let { ToWatch.read(Wearable.getMessageClient(context).sendRequest(it.id, path, words.bytes()).await()) }
    } catch (_: ApiException) {
        null
    }

    override val news: Flow<ToWatch> = callbackFlow {
        val listener = MessageClient.OnMessageReceivedListener { message -> if (message.sourceNodeId == phone) ToWatch.read(message.data)?.let(::trySend) }
        val client = Wearable.getMessageClient(context)
        client.addListener(listener, "wear://*${WatchLine.STATE}".toUri(), MessageClient.FILTER_LITERAL)
        awaitClose { client.removeListener(listener) }
    }
}

/** Follows whether the watch is on the wrist, only while the app is open. */
class Wrist(context: Context) : Proof, SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val lock = context.getSystemService(KeyguardManager::class.java)
    private val worn = MutableStateFlow<Boolean?>(null)

    fun follow() { sensors.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }

    fun rest() {
        sensors.unregisterListener(this)
        worn.value = null
    }

    /** Android promises the first answer of the sensor within 5 seconds. No answer means no proof. */
    override suspend fun sure(): Boolean {
        if (!lock.isDeviceSecure || lock.isDeviceLocked || sensors.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT) == null) return false
        return withTimeoutOrNull(5_000) { worn.filterNotNull().first() } == true && !lock.isDeviceLocked
    }

    override fun onSensorChanged(event: SensorEvent) { worn.value = event.values[0] == 1f }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
