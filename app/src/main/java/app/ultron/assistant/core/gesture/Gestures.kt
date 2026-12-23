package app.ultron.assistant.core.gesture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.RingService
import app.ultron.assistant.core.schedule.Ringing
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.wake.WakeActivity
import app.ultron.assistant.ui.wake.WakeWindow
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** A double shake starts listening. Turning the phone on its face stops the talking, or lets an alarm come back later. It never touches a call. */
@Singleton
class Gestures @Inject constructor(
    @param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val engine: ChatEngine, private val ringing: Ringing, private val gate: Gate,
    private val box: AlertBox, private val window: WakeWindow, @param:MainScope private val scope: CoroutineScope,
) {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val screen = MutableStateFlow(context.getSystemService(PowerManager::class.java).isInteractive)

    fun begin() {
        runCatching {
            ContextCompat.registerReceiver(context, object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { screen.value = intent.action == Intent.ACTION_SCREEN_ON } },
                IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        scope.launch {
            combine(settings.settings.map { it.shakeTalk to it.gesturesDark }.distinctUntilChanged(), screen) { (on, dark), lit -> on && (lit || dark) }.distinctUntilChanged().collectLatest { on -> if (on) shakes() }
        }
        scope.launch {
            // Only while there is something to stop, so it costs nothing the rest of the day.
            combine(settings.settings.map { it.flipQuiet }.distinctUntilChanged(), engine.speaking, ringing.state) { on, speaking, rings -> on && (speaking || rings.items.any { it.kind == Kind.ALARM }) }
                .distinctUntilChanged().collectLatest { on -> if (on) flips() }
        }
    }

    private suspend fun shakes() {
        val rule = ShakeRule()
        var covered = false
        val near = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        // In a pocket or a bag the sensor above the screen is covered.
        val pocket = listener { covered = near != null && it.values[0] < minOf(near.maximumRange, 5f) }
        if (near != null) sensors.registerListener(pocket, near, SensorManager.SENSOR_DELAY_NORMAL)
        try { feel { if (rule.add(it.timestamp / 1e9, it.values[0], it.values[1], it.values[2]) && !covered) talk() } } finally { sensors.unregisterListener(pocket) }
    }

    private suspend fun flips() { val rule = FlipRule(); feel { if (rule.add(it.timestamp / 1e9, it.values[0], it.values[1], it.values[2])) quiet() } }

    private suspend fun feel(act: (SensorEvent) -> Unit) {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = listener(act)
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        try { awaitCancellation() } finally { sensors.unregisterListener(listener) }
    }

    private fun listener(act: (SensorEvent) -> Unit) = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = act(event)
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private fun talk() {
        if (gate.kids || engine.state.value.run { listening || thinking } || ringing.state.value.active || box.inCall()) return
        // From its own screen Ultron may always use the microphone.
        val opened = Settings.canDrawOverlays(context) && runCatching { context.startActivity(WakeActivity.intent(context, WakeActivity.LISTEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) window.wake(null)
    }

    private fun quiet() {
        if (gate.kids) return
        if (ringing.state.value.items.any { it.kind == Kind.ALARM }) RingService.snooze(context, RingService.SNOOZE_MINUTES) else if (engine.speaking.value) engine.stop()
    }
}
