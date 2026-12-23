package app.ultron.assistant.core.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

/** Two apps on one screen. Android decides, so the result is always looked at and never assumed. */
@Singleton
class SideBySide @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl) {
    private fun windows() = control.service?.windows.orEmpty()
    private fun divider() = windows().find { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
    private fun shown() = windows().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root?.packageName?.toString() }.toSet()
    val on get() = divider() != null

    private suspend fun wait(millis: Long, ready: () -> Boolean): Boolean { var left = millis; while (!ready() && left > 0) { delay(100); left -= 100 }; return ready() }

    suspend fun open(first: AppEntry, second: AppEntry): Boolean {
        fun both() = shown().containsAll(listOf(first.packageName, second.packageName)) && on
        if (both()) return true
        if (on) close()
        if (!context.launch(Intent(first.intent)) || !wait(6_000) { first.packageName in shown() }) return false
        fun beside() = context.launch(Intent(second.intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_TASK))
        if (beside() && wait(3_000, ::both)) return true
        // Some phones first want the screen to be split. The second app then takes the free half.
        if (first.packageName !in shown()) { context.launch(Intent(first.intent)); wait(3_000) { first.packageName in shown() } }
        if (!control.global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)) return false
        delay(1_200)
        return beside() && wait(4_000, ::both)
    }

    suspend fun close(): Boolean = control.global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) && wait(2_500) { !on }

    /** Tapping the line between the two apps twice swaps them. */
    suspend fun swap(): Boolean {
        val service = control.service ?: return false
        val line = Rect().also { (divider() ?: return false).getBoundsInScreen(it) }
        fun places() = windows().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.associate { it.root?.packageName?.toString() to Rect().also(it::getBoundsInScreen).let { r -> r.left to r.top } }
        val before = places()
        fun tap(at: Long) = GestureDescription.StrokeDescription(Path().apply { moveTo(line.exactCenterX(), line.exactCenterY()) }, at, 40)
        if (!control.gesture(service, GestureDescription.Builder().addStroke(tap(0)).addStroke(tap(150)).build())) return false
        return wait(2_500) { on && places().let { it != before && it.keys == before.keys } }
    }
}
