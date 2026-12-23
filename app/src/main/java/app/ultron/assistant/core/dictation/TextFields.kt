package app.ultron.assistant.core.dictation

import android.accessibilityservice.InputMethod
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import app.ultron.assistant.core.phone.ScreenControl
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/** What stands around the cursor in the open text field. */
data class FieldState(val app: String, val before: String, val after: String)

sealed interface FieldResult {
    data class Open(val state: FieldState) : FieldResult
    data object None : FieldResult
    /** A password field, or a screen that has one. */
    data object Secret : FieldResult
}

/** The text field the user is in. Behind an interface so that dictation can be tested without a screen. */
interface TextFields {
    suspend fun read(): FieldResult
    /** Removes [delete] characters before the cursor and writes [insert]. Returns false when the app refuses. */
    suspend fun change(delete: Int, insert: String): Boolean
    /** Puts [new] in place of the whole text, only when it is still [old]. */
    suspend fun replace(old: String, new: String): Boolean = false
    /** False for apps where only pasting works. There, text appears after each pause and not while speaking. */
    val live: Boolean
    /** Forgets which way of writing worked. */
    fun restart()
}

private fun isSecret(type: Int): Boolean {
    val variation = type and InputType.TYPE_MASK_VARIATION
    return when (type and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

internal fun AccessibilityNodeInfo.any(test: (AccessibilityNodeInfo) -> Boolean): Boolean =
    test(this) || (0 until childCount).any { getChild(it)?.any(test) == true }

private val CODE_FIELD = Regex("""(?:^|[^a-z])(?:otp|passcode|password|passwd|pin|pincode|cvv|cvc|one.?time|verification.?code|2fa|mfa)(?:[^a-z]|$)""", RegexOption.IGNORE_CASE)

/** True for passwords, and for fields that name themselves as a place for a code. */
internal fun AccessibilityNodeInfo.isSecretField(): Boolean =
    isPassword || isSecret(inputType) ||
        isEditable && listOf(viewIdResourceName?.substringAfter('/')?.replace('_', ' '), hintText, contentDescription).any { it != null && CODE_FIELD.containsMatchIn(it) } ||
        isEditable && listOf(hintText, contentDescription).any { it != null && ("סיסמ" in it || "קוד אימות" in it || "קוד חד" in it) }

class AndroidTextFields @Inject constructor(private val screen: ScreenControl) : TextFields {
    private enum class Way { KEYBOARD, SET_TEXT, PASTE }

    private var way: Way? = null
    override val live get() = way != Way.PASTE
    override fun restart() { way = null }

    private fun node(): AccessibilityNodeInfo? = screen.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    /** Android 13 lets an accessibility service write next to the keyboard. It keeps styles and works in web pages. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun keyboard(app: CharSequence?): InputMethod.AccessibilityInputConnection? {
        val input = screen.service?.inputMethod ?: return null
        return input.currentInputConnection?.takeIf { input.currentInputStarted && input.currentInputEditorInfo?.packageName == app?.toString() }
    }

    private fun editorInfo(): EditorInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) screen.service?.inputMethod?.takeIf { it.currentInputStarted }?.currentInputEditorInfo else null

    override suspend fun read(): FieldResult {
        val node = node() ?: return FieldResult.None
        if (node.isSecretField() || editorInfo()?.let { isSecret(it.inputType) } == true || onLoginScreen(node.windowId)) return FieldResult.Secret
        val app = node.packageName?.toString().orEmpty()
        if (way != Way.SET_TEXT && way != Way.PASTE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val around = keyboard(app)?.getSurroundingText(AROUND, AROUND, 0)
            if (around != null) {
                val text = around.text.toString()
                // A marked part is not deleted: the text goes after it.
                val end = max(around.selectionStart, around.selectionEnd).coerceIn(0, text.length)
                if (around.selectionStart != around.selectionEnd && around.offset >= 0) keyboard(app)?.setSelection(around.offset + end, around.offset + end)
                return FieldResult.Open(FieldState(app, text.take(end), text.drop(end)))
            }
        }
        val text = node.content()
        val cursor = node.cursor(text)
        return FieldResult.Open(FieldState(app, text.take(cursor), text.drop(cursor)))
    }

    private var checkedWindow = -1
    private var checkedAt = 0L
    private var login = false

    /** Looking through a whole screen is slow, so the answer is kept for two seconds. */
    private fun onLoginScreen(window: Int): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (window != checkedWindow || now - checkedAt > 2_000) {
            login = screen.root?.any { it.isPassword } == true
            checkedWindow = window
            checkedAt = now
        }
        return login
    }

    private fun AccessibilityNodeInfo.content() = if (isShowingHintText) "" else text?.toString().orEmpty()
    private fun AccessibilityNodeInfo.cursor(text: String) = textSelectionEnd.let { if (it < 0) text.length else min(max(it, textSelectionStart), text.length) }

    override suspend fun change(delete: Int, insert: String): Boolean {
        if (delete == 0 && insert.isEmpty()) return true
        val node = node() ?: return false
        if (node.isSecretField()) return false
        val ways = way?.let(::listOf) ?: Way.entries
        return ways.any { candidate ->
            val worked = when (candidate) {
                Way.KEYBOARD -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && typeWithKeyboard(node, delete, insert)
                Way.SET_TEXT -> setText(node, delete, insert)
                Way.PASTE -> paste(node, delete, insert)
            }
            if (worked) way = candidate
            worked
        }
    }

    override suspend fun replace(old: String, new: String): Boolean {
        val open = (read() as? FieldResult.Open)?.state ?: return false
        if (open.before + open.after != old) return false
        val node = node() ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) keyboard(node.packageName)?.let { keyboard ->
            keyboard.deleteSurroundingText(open.before.length, open.after.length)
            keyboard.commitText(new, 1, null)
            delay(150)
            if ((read() as? FieldResult.Open)?.state?.let { it.before + it.after }?.trimEnd() == new.trimEnd()) return true
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, new) })) return false
        delay(150)
        node.refresh()
        return node.content().trimEnd() == new.trimEnd()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun typeWithKeyboard(node: AccessibilityNodeInfo, delete: Int, insert: String): Boolean {
        val keyboard = keyboard(node.packageName) ?: return false
        if (delete > 0) keyboard.deleteSurroundingText(delete, 0)
        if (insert.isNotEmpty()) keyboard.commitText(insert, 1, null)
        if (way == Way.KEYBOARD) return true
        // The first time, look whether it really arrived.
        return insert.isEmpty() || keyboard.getSurroundingText(insert.length, 0, 0)?.text?.endsWith(insert.last()) == true
    }

    private suspend fun setText(node: AccessibilityNodeInfo, delete: Int, insert: String): Boolean {
        val text = node.content()
        val cursor = node.cursor(text)
        val start = max(0, cursor - delete)
        val new = text.substring(0, start) + insert + text.substring(cursor)
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, new) })) return false
        node.select(start + insert.length, start + insert.length)
        if (way == Way.SET_TEXT) return true
        delay(120)
        node.refresh()
        return node.content().trimEnd() == new.trimEnd()
    }

    private fun AccessibilityNodeInfo.select(from: Int, to: Int) = performAction(
        AccessibilityNodeInfo.ACTION_SET_SELECTION,
        Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, to)
        },
    )

    /** The last way. The clipboard gets back what it held before. */
    private suspend fun paste(node: AccessibilityNodeInfo, delete: Int, insert: String): Boolean {
        val service = screen.service ?: return false
        val clipboard = service.getSystemService(ClipboardManager::class.java)
        val earlier = screen.clipboard()
        if (delete > 0) {
            val cursor = node.cursor(node.content())
            if (!node.select(max(0, cursor - delete), cursor)) return false
        }
        val clip = ClipData.newPlainText("", insert).apply {
            // Android then hides the text in its own preview.
            description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        clipboard.setPrimaryClip(clip)
        // With nothing to write, pasting over the marked part would not remove it. Cutting does.
        val done = node.performAction(if (insert.isEmpty()) AccessibilityNodeInfo.ACTION_CUT else AccessibilityNodeInfo.ACTION_PASTE)
        delay(300) // The app reads the clipboard a moment later.
        if (earlier != null) clipboard.setPrimaryClip(earlier) else clipboard.clearPrimaryClip()
        return done
    }

    private companion object { const val AROUND = 2_000 }
}

/** The part of a screen that matters for finding the send button. */
data class Spot(val id: String, val label: String, val clickable: Boolean, val enabled: Boolean, val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun AccessibilityNodeInfo.spot(): Spot {
    val box = Rect().also(::getBoundsInScreen)
    return Spot(viewIdResourceName?.substringAfter('/').orEmpty(), (contentDescription ?: text)?.toString().orEmpty(), isClickable, isEnabled, box.left, box.top, box.right, box.bottom)
}

/** Recognizes a send button without guessing. When two buttons fit equally well, none is chosen. */
object SendButton {
    private val LABELS = setOf("send", "send message", "send sms", "send mms", "send encrypted message", "שלח", "שליחה", "שלח הודעה", "שליחת הודעה", "שליחת sms", "לשלוח")
    private val IDS = Regex("""(?:^|_)send(?:_|$)|^send_?(?:button|btn|message|sms|mms)|(?:button|btn)_?send""", RegexOption.IGNORE_CASE)
    private val NOT = Regex("""voice|record|money|payment|pay|gift|location|sticker|gif|camera|attach|later|schedul|קול|הקלט|כסף|תשלום|מיקום|מתוזמן""", RegexOption.IGNORE_CASE)

    fun find(field: Spot, all: List<Spot>): Spot? {
        val fits = all.filter { spot ->
            spot.enabled && spot.clickable && spot.right > spot.left && !NOT.containsMatchIn(spot.id) && !NOT.containsMatchIn(spot.label) &&
                (spot.label.trim().lowercase().trimEnd('.') in LABELS || IDS.containsMatchIn(spot.id))
        }.distinct()
        if (fits.size <= 1) return fits.firstOrNull()
        // In a chat, the button stands in the same row as the text.
        return fits.filter { it.top < field.bottom && it.bottom > field.top }.singleOrNull()
    }

    /** Apps where a field in one row with the send button is a chat. */
    private val CHATS = mapOf(
        "com.whatsapp" to Regex("^entry$"), "com.whatsapp.w4b" to Regex("^entry$"),
        "org.telegram.messenger" to null, "org.telegram.messenger.web" to null, "org.thunderdog.challegram" to null, "org.thoughtcrime.securesms" to null,
        "com.samsung.android.messaging" to null, "com.google.android.apps.messaging" to null, "com.facebook.orca" to null,
        // Instagram also has comments and stories. Only the field of a private chat has this name.
        "com.instagram.android" to Regex("thread_composer"),
    )

    /** Only here may "Ultron send" send without a question. */
    fun isOpenChat(app: String, field: Spot, button: Spot): Boolean {
        if (app !in CHATS) return false
        val id = CHATS[app]
        val sameRow = button.top < field.bottom && button.bottom > field.top
        return sameRow && (id == null || id.containsMatchIn(field.id))
    }
}
