package app.ultron.assistant.core.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.di.MainScope
import app.ultron.assistant.ui.control.TaskWindow
import app.ultron.assistant.ui.dictation.DictationWindow
import app.ultron.assistant.ui.messages.NoteWindow
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Edit { COPY, CUT, PASTE, SELECT_ALL }
enum class EditResult { DONE, NO_FIELD, PASSWORD, REFUSED }

/** The connection between Ultron's actions and the accessibility service, which Android starts by itself. */
@Singleton
class ScreenControl @Inject constructor() {
    @Volatile internal var service: UltronAccessibilityService? = null

    val ready get() = service != null

    /** The app in front. Ultron's own small windows do not count, even right after they are touched. */
    val root: AccessibilityNodeInfo?
        get() = service?.let { service ->
            service.windows.find { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }?.root ?: service.rootInActiveWindow
        }
    /** Something was written or scrolled in the app in front. Android reports it only while the screen helper is on. */
    val content = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Something moved: another window, the keyboard, or another text field. */
    val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Android lets only the app in front read the clipboard. A window of one pixel becomes the front
     * for a moment. The text field stays selected and gets the front back.
     */
    suspend fun clipboard(): ClipData? = withContext(Dispatchers.Main) {
        val service = service ?: return@withContext null
        val windows = service.getSystemService(WindowManager::class.java)
        val view = View(service)
        val layout = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, PixelFormat.TRANSLUCENT)
        try {
            windows.addView(view, layout)
            withTimeoutOrNull(600) { while (!view.hasWindowFocus()) delay(20) }
            service.getSystemService(ClipboardManager::class.java).primaryClip
        } catch (_: RuntimeException) { // Android may refuse the window or the clipboard.
            null
        } finally {
            runCatching { windows.removeViewImmediate(view) }
            withContext(NonCancellable) { delay(100) }
        }
    }

    /** Waits until the finger movement is over. Returns false when the user touched the screen or Android refused. */
    suspend fun gesture(service: UltronAccessibilityService, gesture: GestureDescription): Boolean = suspendCancellableCoroutine { waiting ->
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(done: GestureDescription?) { if (waiting.isActive) waiting.resume(true) }
            override fun onCancelled(done: GestureDescription?) { if (waiting.isActive) waiting.resume(false) }
        }
        if (!service.dispatchGesture(gesture, callback, null) && waiting.isActive) waiting.resume(false)
    }

    /** Presses the middle of a button that was found on the screen. */
    fun press(node: AccessibilityNodeInfo): Boolean = node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    fun global(action: Int): Boolean = service?.performGlobalAction(action) == true

    fun scroll(direction: String): Boolean {
        val root = this.root ?: return false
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
        val field = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return EditResult.NO_FIELD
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

    @Inject lateinit var wake: Wake
    @Inject lateinit var dictation: DictationWindow
    @Inject lateinit var floating: app.ultron.assistant.ui.core.FloatingCore
    @Inject lateinit var glow: app.ultron.assistant.ui.core.EdgeGlow
    @Inject lateinit var apps: dagger.Lazy<app.ultron.assistant.core.mind.AppWatch>
    @Inject lateinit var trail: dagger.Lazy<AppTrail>
    @Inject lateinit var notes: NoteWindow
    @Inject lateinit var tasks: TaskWindow
    @Inject lateinit var saved: app.ultron.assistant.ui.saved.SavedWindow
    @Inject lateinit var teach: app.ultron.assistant.ui.teach.TeachWindow
    @Inject lateinit var taught: app.ultron.assistant.core.teach.TaughtTasks
    @Inject lateinit var helper: app.ultron.assistant.ui.helper.HelperWindow
    @Inject lateinit var settings: SettingsStore
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onServiceConnected() {
        control.service = this
        dictation.attach(this)
        floating.attach(this)
        glow.attach(this)
        notes.attach(this)
        tasks.attach(this)
        saved.attach(this)
        helper.attach(this)
        teach.attach(this)
        taught.begin()
        scope.launch { apps.get().watch(control.changes) }
        scope.launch { trail.get().watch(control.changes) { control.root?.packageName?.toString() } }
        // This connection lets the wake word listen without a notification, and come back after a restart without a tap.
        wake.controlReady()
        scope.launch { if (settings.current().wakeOn) wake.start() }
    }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        dictation.detach()
        floating.detach()
        glow.detach()
        notes.detach()
        tasks.detach()
        saved.detach()
        helper.detach()
        teach.detach()
        control.service = null
        wake.controlGone()
        return false
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        control.content.tryEmit(Unit)
        if (event != null) teach.see(event)
        if (event?.eventType !in INSIDE) control.changes.tryEmit(Unit)
    }
    override fun onInterrupt() = Unit

    /** Reported only while the helper is on or the user is teaching. */
    private companion object { val INSIDE = setOf(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED) }
}
