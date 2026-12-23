package app.ultron.assistant.ui.core

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.theme.LocalLook
import app.ultron.assistant.ui.theme.palette
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class Charge(val part: Float, val fast: Boolean)

/** The core fills up like a battery when the charger is connected. */
@Singleton
class ChargeShow @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val gate: Gate, @param:MainScope private val scope: CoroutineScope) {
    /** Android tells only running apps that a charger was connected, so this works while Ultron is running. */
    fun begin() {
        runCatching {
            ContextCompat.registerReceiver(context, object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { scope.launch { plugged() } } }, IntentFilter(Intent.ACTION_POWER_CONNECTED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { ErrorLog.note("charge", it) }
    }

    private suspend fun plugged() {
        if (!settings.current().chargeShow || gate.kids || !context.getSystemService(PowerManager::class.java).isInteractive) return
        // The current rises only after a moment.
        delay(700)
        val battery = context.getSystemService(BatteryManager::class.java)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 1..100 } ?: return
        // Microamperes, but some phones give thousandths. Above two amperes is counted as fast.
        val flow = kotlin.math.abs(battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)).let { if (it in 1..20_000) it * 1_000 else it }
        val charge = Charge(level / 100f, flow in 2_000_000..20_000_000)
        val seen = now.subscriptionCount.value > 0
        val window = if (seen || !Settings.canDrawOverlays(context) || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) null
            else runCatching { Overlay(context, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, Gravity.CENTER, keepAwake = false) { UltronCore(CoreState.IDLE, size = 200.dp) } }.getOrNull()
        try {
            now.value = charge
            delay(if (charge.fast) FAST + 500L else SLOW + 500L)
        } finally { now.value = null; window?.close() }
    }

    internal companion object { val now = MutableStateFlow<Charge?>(null); const val FAST = 1_500; const val SLOW = 2_500 }
}

/** Above the core, and only for these few seconds. */
@Composable
internal fun ChargeFill(modifier: Modifier) {
    var charge by remember { mutableStateOf<Charge?>(null) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { ChargeShow.now.collect { charge = it } } }
    val shown = charge ?: return
    val full = remember(shown) { Animatable(0f) }
    LaunchedEffect(shown) { full.animateTo(shown.part, tween(if (shown.fast) ChargeShow.FAST else ChargeShow.SLOW, easing = FastOutSlowInEasing)) }
    val palette = LocalLook.current.palette
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val radius = size.minDimension / 2 * 0.72f
        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, radius)) }
        drawCircle(Color.Black.copy(alpha = 0.6f), radius)
        clipPath(circle) {
            val top = center.y + radius - 2 * radius * full.value
            val wave = Path().apply {
                moveTo(center.x - radius, center.y + radius)
                for (i in 0..24) lineTo(center.x - radius + 2 * radius * i / 24f, top + radius * 0.05f * sin(i / 24.0 * 4 * PI + full.value * if (shown.fast) 40 else 16).toFloat())
                lineTo(center.x + radius, center.y + radius); close()
            }
            drawPath(wave, palette.bright.copy(alpha = 0.75f))
        }
        val words = measurer.measure("${(full.value * 100).toInt()}%", TextStyle(Color.White, (radius * 0.42f).toSp(), FontWeight.Bold))
        drawText(words, topLeft = Offset(center.x - words.size.width / 2f, center.y - words.size.height / 2f))
    }
}
