package app.ultron.assistant.ui.core

import android.animation.ValueAnimator
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation

/** How far the phone leans away from how it is usually held now, from -1 to 1. */
@Stable
internal class Tilt {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    private var restX = Float.NaN; private var restY = 0f

    /** [side] and [forward] are angles in radians. The resting place follows slowly, so any way of holding becomes the middle. */
    fun moved(side: Float, forward: Float) {
        if (restX.isNaN()) { restX = side; restY = forward }
        restX += turn(side - restX) * 0.01f; restY += turn(forward - restY) * 0.01f
        x += ((turn(side - restX) / MOST).coerceIn(-1f, 1f) - x) * 0.2f
        y += ((turn(forward - restY) / MOST).coerceIn(-1f, 1f) - y) * 0.2f
    }
    /** The short way around a circle. */
    private fun turn(angle: Float): Float { val whole = (2 * Math.PI).toFloat(); return angle - whole * kotlin.math.round(angle / whole) }
    private companion object { const val MOST = 0.6f }
}

/** The sensor runs only while the core is on the screen, and never when animations are removed in Android. */
@Composable
internal fun rememberTilt(on: Boolean): Tilt {
    val tilt = remember { Tilt() }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(on, owner) {
        tilt.x = 0f; tilt.y = 0f
        if (!on) return@LaunchedEffect
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!ValueAnimator.areAnimatorsEnabled()) return@repeatOnLifecycle
            val matrix = FloatArray(9); val angles = FloatArray(3)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    SensorManager.getOrientation(matrix, angles)
                    tilt.moved(angles[2], angles[1])
                }
                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            }
            sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            try { awaitCancellation() } finally { sensors.unregisterListener(listener) }
        }
    }
    return tilt
}
