package app.ultron.assistant.core.phone

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Singleton

enum class Edit { COPY, CUT, PASTE, SELECT_ALL }
enum class EditResult { DONE, NO_FIELD, PASSWORD, REFUSED }

/** The connection between Ultron's actions and the accessibility service, which Android starts by itself. */
@Singleton
class ScreenControl @Inject constructor() {
    @Volatile internal var service: UltronAccessibilityService? = null

    val ready get() = service != null

    fun global(action: Int): Boolean = service?.performGlobalAction(action) == true

    fun scroll(direction: String): Boolean {
        val root = service?.rootInActiveWindow ?: return false
        val list = root.scrollable() ?: return false
        fun once(forward: Boolean) = list.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
        )
        val sideways = when (direction) {
            "left" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT
            "right" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT
            else -> null
        }
        if (sideways != null) return (root.scrollable(sideways) ?: list).performAction(sideways.id)
        if (direction == "up" || direction == "down") return once(direction == "down")
        // To the very end. Lists that load more never end, so there is a limit.
        var moved = false
        repeat(40) { if (once(direction == "bottom")) moved = true else return moved }
        return moved
    }

    fun edit(edit: Edit): EditResult {
        val field = service?.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return EditResult.NO_FIELD
        if (field.isPassword) return EditResult.PASSWORD
        val done = when (edit) {
            Edit.COPY -> field.performAction(AccessibilityNodeInfo.ACTION_COPY)
            Edit.CUT -> field.performAction(AccessibilityNodeInfo.ACTION_CUT)
            Edit.PASTE -> field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            Edit.SELECT_ALL -> field.performAction(
                AccessibilityNodeInfo.ACTION_SET_SELECTION,
                android.os.Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, field.text?.length ?: 0)
                },
            )
        }
        return if (done) EditResult.DONE else EditResult.REFUSED
    }

    /** The largest part of the screen that can scroll. */
    private fun AccessibilityNodeInfo.scrollable(action: AccessibilityNodeInfo.AccessibilityAction? = null): AccessibilityNodeInfo? {
        val found = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isScrollable && node.isVisibleToUser && (action == null || action in node.actionList)) found += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(this)
        return found.maxByOrNull { android.graphics.Rect().also(it::getBoundsInScreen).run { width() * height() } }
    }
}

/** Android runs this only after the user switches it on in the accessibility settings. */
@AndroidEntryPoint
class UltronAccessibilityService : AccessibilityService() {
    @Inject lateinit var control: ScreenControl

    override fun onServiceConnected() { control.service = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        control.service = null
        return false
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
