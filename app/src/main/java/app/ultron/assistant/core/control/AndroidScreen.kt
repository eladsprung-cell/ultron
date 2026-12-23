package app.ultron.assistant.core.control

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.dictation.isSecretField
import app.ultron.assistant.core.messages.everything
import app.ultron.assistant.core.phone.ScreenControl
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@Singleton
class AndroidScreen @Inject constructor(@param:ApplicationContext private val context: Context, private val control: ScreenControl) : Screen {
    override val ready get() = control.ready
    private var nodes = emptyMap<Int, AccessibilityNodeInfo>()

    override fun read(): ScreenView? = scan()?.also { (_, found) -> nodes = found }?.first
    override fun glance(): ScreenView? = scan()?.first
    override fun whole(): ScreenView? = scan(MOST_TEXT)?.first

    private fun scan(most: Int = MOST_LETTERS): Pair<ScreenView, Map<Int, AccessibilityNodeInfo>>? {
        val root = control.root ?: return null
        val app = root.packageName?.toString().orEmpty()
        val all = root.everything()
        val found = mutableListOf<Pair<ScreenItem, AccessibilityNodeInfo>>()
        val inside = HashSet<AccessibilityNodeInfo>()
        all.forEach { node ->
            if (node in inside) return@forEach
            val field = node.isEditable
            val own = (node.contentDescription ?: node.text ?: node.hintText)?.toString()?.trim().orEmpty()
            // A row that can be tapped speaks for the texts inside it.
            val label = own.ifEmpty { if (node.isClickable) node.texts(inside) else "" }.replace(Regex("\\s+"), " ").take(most)
            if (label.isEmpty() && !field && !node.isClickable) return@forEach
            val box = Rect().also(node::getBoundsInScreen)
            if (box.isEmpty) return@forEach
            found += ScreenItem(
                found.size + 1, label, node.viewIdResourceName?.substringAfter('/').orEmpty(), node.isClickable || node.isCheckable, field,
                state(node), box.left, box.top, box.right, box.bottom,
            ) to node
        }
        val name = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
        val rtl = android.content.res.Resources.getSystem().configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        return ScreenView(app, name, found.map { it.first }, all.any { it.isSecretField() }, rtl = rtl) to found.associate { it.first.number to it.second }
    }

    /** On or off. A row of settings has its switch inside it. */
    @Suppress("DEPRECATION")
    private fun state(node: AccessibilityNodeInfo): Boolean? {
        if (node.isCheckable) return node.isChecked
        if (!node.isClickable) return null
        val inside = mutableListOf<AccessibilityNodeInfo>()
        fun visit(one: AccessibilityNodeInfo) { for (i in 0 until one.childCount) { val child = one.getChild(i) ?: continue; if (child.isClickable) continue; if (child.isCheckable) inside += child; visit(child) } }
        visit(node)
        return inside.singleOrNull()?.isChecked
    }

    /** The texts below a row, up to the next thing that can be tapped by itself. */
    private fun AccessibilityNodeInfo.texts(used: MutableSet<AccessibilityNodeInfo>): String {
        val parts = mutableListOf<String>()
        fun visit(node: AccessibilityNodeInfo) {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (child.isClickable || child.isEditable || !child.isVisibleToUser) continue
                (child.contentDescription ?: child.text)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it; used += child }
                visit(child)
            }
        }
        visit(this)
        return parts.distinct().joinToString(", ")
    }

    /** The screen may have moved since it was read. Then nothing is touched. */
    private fun still(item: ScreenItem): AccessibilityNodeInfo? = nodes[item.number]?.takeIf { node ->
        if (!node.refresh() || !node.isVisibleToUser) return@takeIf false
        val box = Rect().also(node::getBoundsInScreen)
        val now = (node.contentDescription ?: node.text ?: node.hintText)?.toString()?.trim()?.replace(Regex("\\s+"), " ")?.take(MOST_LETTERS)
        box.left == item.left && box.top == item.top && (now.isNullOrEmpty() || now == item.label)
    }

    override fun tap(item: ScreenItem): Boolean {
        var node = still(item) ?: return false
        repeat(4) {
            if (node.isClickable || node.isCheckable) return node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = node.parent ?: return false
        }
        return false
    }

    override fun type(item: ScreenItem, text: String): Boolean {
        val node = still(item)?.takeIf { it.isEditable && !it.isSecretField() } ?: return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })
    }

    override fun enter(item: ScreenItem): Boolean {
        val node = nodes[item.number]?.takeIf { it.refresh() && it.isEditable && !it.isSecretField() } ?: return false
        return node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    override suspend fun picture(): ByteArray? {
        val service = control.service ?: return null
        val executor = Executors.newSingleThreadExecutor()
        return try {
            suspendCancellableCoroutine { waiting ->
                service.takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val bytes = result.hardwareBuffer.use { buffer ->
                            Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)?.let { full ->
                                val small = Bitmap.createScaledBitmap(full, 720, full.height * 720 / full.width, true)
                                ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
                            }
                        }
                        if (waiting.isActive) waiting.resume(bytes)
                    }
                    override fun onFailure(code: Int) { if (waiting.isActive) waiting.resume(null) }
                })
            }
        } finally {
            executor.shutdown()
        }
    }

    private companion object { const val MOST_LETTERS = 160; const val MOST_TEXT = 4_000 }
}
