package app.ultron.assistant.core.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.components.Overlay
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps the screen on while the user reads. It ends by a word, a tap on its small eye, another app, the screen going off, or the time. */
@Singleton
class StayAwake @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl, private val device: DeviceState, @param:MainScope private val scope: CoroutineScope) {
    private var window: Overlay? = null
    private var job: Job? = null
    private val off = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { close() } }
    val on get() = window != null

    /** False when Ultron may not show anything above other apps. A command can come from any thread, and windows belong to the main one. */
    suspend fun start(minutes: Int): Boolean = withContext(Dispatchers.Main.immediate) {
        close()
        if (device.isLocked()) return@withContext false
        val service = control.service
        val (host, type) = when {
            service != null -> service to WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Settings.canDrawOverlays(context) -> context to WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> return@withContext false
        }
        window = Overlay(host, type, Gravity.TOP or Gravity.START) { Eye { close() } }
        context.registerReceiver(off, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        job = scope.launch { withTimeoutOrNull(minutes * 60_000L) { otherApp() }; close() }
        true
    }

    suspend fun stop(): Boolean = withContext(Dispatchers.Main.immediate) { close() }

    private fun close(): Boolean {
        val was = window ?: return false
        window = null
        was.close(); job?.cancel(); job = null
        runCatching { context.unregisterReceiver(off) }
        return true
    }

    /** Returns when another app is open. Without the accessibility service Ultron cannot see that, and only the time ends it. */
    private suspend fun otherApp() {
        val began = System.currentTimeMillis()
        var first: String? = null
        while (true) {
            delay(1_000)
            val app = control.root?.packageName?.toString() ?: continue
            // The shade, the keyboard and the window of the voice command are no other app.
            if (app == SHADE || "inputmethod" in app || "honeyboard" in app) continue
            // The command itself may have been said to Ultron's window above the app that the user reads in.
            if (first == null || first == context.packageName && app != first && System.currentTimeMillis() - began < 15_000) { first = app; continue }
            if (app != first && app != context.packageName) return
        }
    }

    private companion object { const val SHADE = "com.android.systemui" }
}

@androidx.compose.runtime.Composable
private fun Eye(onTap: () -> Unit) {
    val label = stringResource(R.string.awake_icon)
    // 48 dp to touch, and a small drawing in it.
    Canvas(Modifier.padding(top = 32.dp).size(48.dp).clickable(onClick = onTap).semantics { contentDescription = label }) {
        val wide = Size(size.width * 0.5f, size.width * 0.3f)
        val corner = androidx.compose.ui.geometry.Offset(center.x - wide.width / 2, center.y - wide.height / 2)
        drawCircle(Color.Black.copy(alpha = 0.55f), size.width * 0.36f)
        drawOval(Color(0xFFC9CDD2), corner, wide, style = Stroke(1.6.dp.toPx()))
        drawCircle(Color(0xFFE5322D), size.width * 0.09f)
    }
}
