package app.ultron.assistant.core.dictation

import android.view.accessibility.AccessibilityNodeInfo
import app.ultron.assistant.core.phone.ScreenControl
import javax.inject.Inject

sealed interface SendCheck {
    data object NoField : SendCheck
    data object Empty : SendCheck
    data object Secret : SendCheck
    data object Payment : SendCheck
    /** No button that is clearly for sending. Nothing is pressed. */
    data object NoButton : SendCheck
    /** [chat] is true for a message in an open chat, where the user's own word is enough. */
    data class Ready(val app: String, val chat: Boolean) : SendCheck
}

/** Presses the send button of the app on the screen. */
interface Sender {
    fun check(): SendCheck
    fun press(): Boolean
}

private val MONEY = Regex("""bank|wallet|paypal|\.pay(?:\.|$)|payment|bit\.|paybox|leumi|hapoalim|mizrahi|discount|isracard|revolut|venmo|cashapp|finance|crypto|coinbase|binance""", RegexOption.IGNORE_CASE)

/** Ultron never controls apps for banking or payments. */
fun isMoneyApp(app: String) = MONEY.containsMatchIn(app)

class AndroidSender @Inject constructor(private val screen: ScreenControl) : Sender {
    private fun nodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        fun visit(node: AccessibilityNodeInfo) {
            if (size > 3_000) return
            if (node.isVisibleToUser) add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
    }

    private fun find(): Pair<SendCheck, AccessibilityNodeInfo?> {
        val root = screen.root ?: return SendCheck.NoField to null
        val app = root.packageName?.toString().orEmpty()
        if (isMoneyApp(app)) return SendCheck.Payment to null
        val all = nodes(root)
        if (all.any { it.isSecretField() }) return SendCheck.Secret to null
        // After dictating, the field is still selected. After typing with the keyboard closed it may not be.
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: all.filter { it.isEditable }.singleOrNull() ?: return SendCheck.NoField to null
        if (field.isShowingHintText || field.text.isNullOrBlank()) return SendCheck.Empty to null
        val spots = all.associateBy { it.spot() }
        val place = field.spot()
        val button = SendButton.find(place, spots.keys.toList()) ?: return SendCheck.NoButton to null
        return SendCheck.Ready(app, SendButton.isOpenChat(app, place, button)) to spots.getValue(button)
    }

    override fun check() = find().first
    override fun press() = find().second?.let(screen::press) == true
}
