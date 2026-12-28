package app.ultron.assistant.core.sense

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** What the phone's own sensors feel right now. Each is on for about a second, only when the user asks. */
interface PhoneSenses {
    enum class Sense { ROTATION, GRAVITY, LIGHT, PRESSURE }

    /** False when this phone has no such sensor. */
    fun has(sense: Sense): Boolean
    /** Null when nothing came in time. */
    suspend fun feel(sense: Sense): FloatArray?
}

class AndroidPhoneSenses @Inject constructor(@ApplicationContext private val context: Context) : PhoneSenses {
    private val sensors get() = context.getSystemService(SensorManager::class.java)
    private fun sensor(sense: PhoneSenses.Sense): Sensor? = sensors?.getDefaultSensor(
        when (sense) {
            PhoneSenses.Sense.ROTATION -> Sensor.TYPE_ROTATION_VECTOR
            PhoneSenses.Sense.GRAVITY -> Sensor.TYPE_GRAVITY
            PhoneSenses.Sense.LIGHT -> Sensor.TYPE_LIGHT
            PhoneSenses.Sense.PRESSURE -> Sensor.TYPE_PRESSURE
        },
    )

    override fun has(sense: PhoneSenses.Sense) = sensor(sense) != null

    override suspend fun feel(sense: PhoneSenses.Sense): FloatArray? {
        val sensor = sensor(sense) ?: return null
        // The first values can be old or not settled yet, so the last of some is taken. The light tells a new value only when it changes.
        var last: FloatArray? = null
        val settled = CompletableDeferred<Unit>()
        val listener = object : SensorEventListener {
            private var count = 0
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) { last = event.values.copyOf(); if (++count >= ENOUGH) settled.complete(Unit) }
        }
        try {
            if (!sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)) return null
            withTimeoutOrNull(MOST_MILLIS) { settled.await() }
        } finally { sensors.unregisterListener(listener) }
        return last
    }

    private companion object { const val MOST_MILLIS = 1_200L; const val ENOUGH = 12 }
}
