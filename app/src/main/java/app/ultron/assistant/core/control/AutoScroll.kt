package app.ultron.assistant.core.control

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.media.AudioManager
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.helper.OfferRules
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Scrolls slowly like a finger, so that a recipe can be read without hands. The user's own finger ends it, because Android then cancels the movement. */
@Singleton
class AutoScroll @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl, private val settings: SettingsStore, @param:MainScope private val scope: CoroutineScope) {
    private var job: Job? = null
    @Volatile private var speed = START
    val running get() = job?.isActive == true

    private suspend fun allowed(): Boolean {
        val view = AndroidScreen(context, control).glance() ?: return false
        return !OfferRules.isPrivate(view, "", settings.current().helperSkipped) && context.getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
    }

    /** False when there is nothing to scroll here, or this screen is private. */
    suspend fun start(): Boolean {
        stop()
        if (!allowed() || !more()) return false
        speed = START
        job = scope.launch {
            var before = control.root?.packageName
            while (more() && allowed() && control.root?.packageName == before) {
                val dpi = context.resources.displayMetrics
                if (!swipe(up = true, dpi.density * speed * STEP_MILLIS / 1_000f)) break
                delay(60)
            }
            before = null
        }
        return true
    }
    fun stop() { job?.cancel(); job = null }
    fun faster() { speed = (speed * 1.6f).coerceAtMost(260f) }
    fun slower() { speed = (speed / 1.6f).coerceAtLeast(12f) }
    /** A little up, and then on as before. */
    suspend fun back() { val was = speed; stop(); swipe(up = false, context.resources.displayMetrics.heightPixels * 0.3f, 500); delay(1_500); if (start()) speed = was }

    private fun more(): Boolean {
        fun any(node: AccessibilityNodeInfo, depth: Int): Boolean = node.isVisibleToUser && AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD in node.actionList || depth < 40 && (0 until node.childCount).any { i -> node.getChild(i)?.let { any(it, depth + 1) } == true }
        return control.root?.let { any(it, 0) } == true
    }

    private suspend fun swipe(up: Boolean, distance: Float, millis: Long = STEP_MILLIS): Boolean {
        val service = control.service ?: return false
        val screen = context.resources.displayMetrics
        val x = screen.widthPixels * 0.5f; val from = screen.heightPixels * if (up) 0.7f else 0.35f
        // A finger must move a little before an app sees it as scrolling.
        val far = maxOf(distance, 24 * screen.density)
        val path = Path().apply { moveTo(x, from); lineTo(x, if (up) from - far else from + far) }
        return control.gesture(service, GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, millis)).build())
    }

    private companion object { const val START = 40f; const val STEP_MILLIS = 1_800L }
}
