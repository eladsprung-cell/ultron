package app.ultron.assistant.core.control

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.phone.ScreenControl
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

enum class Closed { DONE, NOT_FOUND, REFUSED }

/** Android does not let an app close others. So Ultron opens the recent apps and does what a finger would. */
interface AppCloser {
    suspend fun all(): Closed
    suspend fun one(names: List<String>): Closed
}

@Singleton
class AndroidAppCloser @Inject constructor(private val control: ScreenControl) : AppCloser {
    override suspend fun all(): Closed = inRecents { nodes ->
        val button = nodes.firstOrNull { it.isEnabled && CLOSE_ALL.matches(it.label().trim()) }
        // The words may stand on a part of the button that cannot be pressed itself.
        if (button == null) Closed.NOT_FOUND else if (generateSequence(button) { it.parent }.take(4).firstOrNull { it.isClickable }?.let(control::press) == true) Closed.DONE else Closed.REFUSED
    }

    override suspend fun one(names: List<String>): Closed = inRecents { nodes ->
        val card = nodes.firstOrNull { node -> names.any { name -> node.label().trim().substringBefore(',').equals(name, true) } } ?: return@inRecents Closed.NOT_FOUND
        val able = generateSequence(card) { it.parent }.take(5).firstOrNull { AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS in it.actionList }
        if (able?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id) == true) Closed.DONE else Closed.REFUSED
    }

    private suspend fun inRecents(act: (List<AccessibilityNodeInfo>) -> Closed): Closed {
        val before = control.root?.packageName
        if (!control.global(AccessibilityService.GLOBAL_ACTION_RECENTS)) return Closed.REFUSED
        var result = Closed.NOT_FOUND
        // The list slides in, so it is looked at a few times.
        for (i in 0 until 6) {
            delay(400)
            // The app in front may still be there, and it may have a "close all" of its own.
            val root = control.root?.takeIf { it.packageName != before || i > 3 && it.packageName in LAUNCHERS } ?: continue
            result = act(root.everything())
            if (result != Closed.NOT_FOUND) break
        }
        delay(300)
        // Back to where the user was, or to the home screen when that is gone.
        control.global(if (result == Closed.DONE) AccessibilityService.GLOBAL_ACTION_HOME else AccessibilityService.GLOBAL_ACTION_BACK)
        return result
    }

    private fun AccessibilityNodeInfo.label() = (contentDescription ?: text)?.toString().orEmpty()
    private fun AccessibilityNodeInfo.everything(): List<AccessibilityNodeInfo> = buildList { fun visit(node: AccessibilityNodeInfo) { if (size > 500) return; add(node); for (i in 0 until node.childCount) node.getChild(i)?.let(::visit) }; visit(this@everything) }

    private companion object {
        val CLOSE_ALL = Regex("""(?:close|clear) all(?: apps)?|סגור (?:את )?ה?כו?ל|סגירת ה?כו?ל|לסגור הכו?ל|ניקוי הכו?ל|נקה הכו?ל""", RegexOption.IGNORE_CASE)
        val LAUNCHERS = setOf("com.sec.android.app.launcher", "com.google.android.apps.nexuslauncher", "com.android.systemui", "com.android.launcher3")
    }
}
