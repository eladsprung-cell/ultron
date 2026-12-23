package app.ultron.assistant.ui.core

import android.content.BroadcastReceiver
import android.content.Context
import app.ultron.assistant.ui.theme.lookParts
import android.content.Intent
import android.content.IntentFilter
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.helper.Surroundings
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.UltronAccessibilityService
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import app.ultron.assistant.ui.wake.WakeActivity
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Decides when the small core may float. Private screens, passwords, banks, videos and games never have it. */
class FloatRules @Inject constructor(@param:ApplicationContext private val context: Context, private val screen: Screen, private val settings: SettingsStore, private val around: Surroundings, private val device: DeviceState, private val profiles: Profiles) {
    /** The user threw it away. It comes back after the next unlock. */
    @Volatile var hidden = false

    suspend fun mayShow(): Boolean {
        val now = settings.current()
        if (!now.floatingCore || hidden || profiles.kids || !around.awake || device.isLocked()) return false
        // Without knowing what is on the screen, nothing is shown over it.
        val view = screen.whole() ?: return false
        return !OfferRules.isPrivate(view, context.packageName, now.helperSkipped) && !around.busy(view.app)
    }
}

/** The small glowing core over other apps. A tap talks, a drag moves, and a drag to the bottom hides it. */
@Singleton
class FloatingCore @Inject constructor(
    private val rules: FloatRules, private val control: ScreenControl, private val settings: SettingsStore, private val engine: Lazy<ChatEngine>,
    @param:ApplicationContext private val context: Context, @param:MainScope private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var window: Overlay? = null
    private val place = context.getSharedPreferences("floating_core", Context.MODE_PRIVATE)
    private var unlocks: BroadcastReceiver? = null

    fun attach(service: UltronAccessibilityService) {
        detach()
        job = scope.launch {
            settings.settings.map { it.floatingCore }.distinctUntilChanged().collectLatest { on ->
                listen(on)
                if (!on) return@collectLatest hide()
                look(service)
                control.changes.collectLatest {
                    // At once, because the new screen may ask for a password. And once more when it finished loading.
                    look(service); delay(900); look(service)
                }
            }
        }
    }

    fun detach() { job?.cancel(); job = null; hide(); listen(false) }

    private suspend fun look(service: UltronAccessibilityService) {
        if (withContext(Dispatchers.Default) { rules.mayShow() }) show(service) else hide()
    }

    private fun hide() { window?.close(); window = null }

    private fun listen(on: Boolean) {
        unlocks?.let(context::unregisterReceiver); unlocks = null
        if (!on) return
        unlocks = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) hide() else { rules.hidden = false; control.changes.tryEmit(Unit) }
            }
        }.also { context.registerReceiver(it, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }, Context.RECEIVER_NOT_EXPORTED) }
    }

    private fun show(service: UltronAccessibilityService) {
        if (window != null) return
        val screen = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val size = (SIZE * service.resources.displayMetrics.density).toInt()
        fun x(x: Int) = x.coerceIn(0, (screen.width() - size).coerceAtLeast(0))
        fun y(y: Int) = y.coerceIn(0, (screen.height() - size).coerceAtLeast(0))
        var left = x((place.getFloat("x", 0.86f) * screen.width()).toInt())
        var top = y((place.getFloat("y", 0.55f) * screen.height()).toInt())
        window = Overlay(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, Gravity.TOP or Gravity.LEFT, keepAwake = false) {
            val state by engine.get().state.collectAsStateWithLifecycle()
            val speaking by engine.get().speaking.collectAsStateWithLifecycle()
            val now = when { state.listening -> CoreState.LISTENING; state.thinking || state.working -> CoreState.THINKING; speaking -> CoreState.SPEAKING; else -> CoreState.IDLE }
            val label = stringResource(R.string.float_tap)
            Box(
                Modifier.size(SIZE.dp).semantics { onClick(label) { talk(); true } }
                    .then(app.ultron.assistant.ui.theme.LocalLook.current.play.let { play ->
                        Modifier.pointerInput(play) {
                            fun touched(touch: CoreTouch) { scope.launch { context.lookParts()?.play()?.touched(touch) } }
                            detectTapGestures(onDoubleTap = if (play) { { app.ultron.assistant.core.handy.Party.start(); touched(CoreTouch.TWICE) } } else null, onLongPress = if (play) { { app.ultron.assistant.core.handy.Party.start(); touched(CoreTouch.LONG) } } else null) { talk() }
                        }
                    })
                    .pointerInput(Unit) {
                        detectDragGestures(onDragEnd = {
                            if (top > screen.height() - size * 2) { rules.hidden = true; hide() } else place.edit { putFloat("x", left.toFloat() / screen.width()); putFloat("y", top.toFloat() / screen.height()) }
                        }) { change, moved ->
                            change.consume()
                            left = x(left + moved.x.toInt()); top = y(top + moved.y.toInt())
                            window?.moveTo(left, top)
                        }
                    },
                Alignment.Center,
            ) {
                // It stands still while nothing happens, so a resting core costs almost nothing.
                UltronCore(now, size = (SIZE - 4).dp, moving = now != CoreState.IDLE)
            }
        }.also { it.moveTo(left, top) }
    }

    private fun talk() { if (engine.get().state.value.run { listening || thinking } || engine.get().speaking.value) engine.get().stop() else context.startActivity(WakeActivity.intent(context, WakeActivity.LISTEN)) }

    private companion object { const val SIZE = 56 }
}
