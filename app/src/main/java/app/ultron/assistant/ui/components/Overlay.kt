package app.ultron.assistant.ui.components

import android.content.Context
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.ui.theme.UltronTheme

/** A small window above other apps. It never takes the keyboard away from the app below. */
class Overlay(
    context: Context, type: Int, gravity: Int,
    /** Covers everything and lets every touch through. */
    wholeScreen: Boolean = false,
    /** False for a window that may stay for hours. */
    keepAwake: Boolean = true,
    /** Called when the user touches the app below. */
    onOutsideTouch: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) : SavedStateRegistryOwner {
    // A Compose view outside any activity needs its own small lifecycle.
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry
    private val manager = context.getSystemService(WindowManager::class.java)
    private val layout = WindowManager.LayoutParams(
        if (wholeScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
        if (wholeScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or (if (keepAwake) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0),
        PixelFormat.TRANSLUCENT,
    ).apply {
        this.gravity = gravity
        if (onOutsideTouch != null) flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (wholeScreen) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }
    private val view = ComposeView(context.inAppLanguage()).apply {
        setViewTreeLifecycleOwner(this@Overlay)
        setViewTreeSavedStateRegistryOwner(this@Overlay)
        @Suppress("ClickableViewAccessibility") // Only listens. Nothing here is clicked.
        if (onOutsideTouch != null) setOnTouchListener { _, event -> if (event.action == MotionEvent.ACTION_OUTSIDE) onOutsideTouch(); false }
        setContent { UltronTheme(content = content) }
    }

    init {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
        manager.addView(view, layout)
    }

    /** Distance from the side that the window is attached to. */
    fun move(y: Int) {
        if (layout.y == y) return
        layout.y = y
        manager.updateViewLayout(view, layout)
    }

    fun moveTo(x: Int, y: Int) {
        if (layout.x == x && layout.y == y) return
        layout.x = x
        layout.y = y
        manager.updateViewLayout(view, layout)
    }

    fun close() {
        registry.currentState = Lifecycle.State.DESTROYED
        manager.removeViewImmediate(view)
    }
}
