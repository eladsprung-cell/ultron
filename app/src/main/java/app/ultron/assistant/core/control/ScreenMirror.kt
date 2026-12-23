package app.ultron.assistant.core.control

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Android and Samsung let only their own page start or end mirroring, so this opens that page and watches whether a second screen appears. */
@Singleton
class ScreenMirror @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl) {
    enum class Opened { SMART_VIEW, CAST, QUICK, NOTHING }
    private val displays = context.getSystemService(DisplayManager::class.java)

    /** A screen outside the phone. Android calls one that others may show things on a presentation display. */
    fun showing() = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).any { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }

    val on: Flow<Boolean> = callbackFlow {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) { trySend(showing()) }
            override fun onDisplayRemoved(id: Int) { trySend(showing()) }
            override fun onDisplayChanged(id: Int) { trySend(showing()) }
        }
        displays.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        trySend(showing())
        awaitClose { displays.unregisterDisplayListener(listener) }
    }.distinctUntilChanged()

    fun open(): Opened {
        context.packageManager.getLaunchIntentForPackage(SMART_VIEW)?.let { if (context.launch(it)) return Opened.SMART_VIEW }
        if (context.launch(Intent(Settings.ACTION_CAST_SETTINGS))) return Opened.CAST
        return if (control.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)) Opened.QUICK else Opened.NOTHING
    }

    private companion object { const val SMART_VIEW = "com.samsung.android.smartmirroring" }
}
