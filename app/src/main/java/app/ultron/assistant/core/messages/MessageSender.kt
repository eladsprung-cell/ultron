package app.ultron.assistant.core.messages

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import app.ultron.assistant.core.dictation.SendButton
import app.ultron.assistant.core.dictation.spot
import app.ultron.assistant.core.phone.ScreenControl
import app.ultron.assistant.core.phone.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

enum class SendResult { SENT, NOT_INSTALLED, NO_NUMBER, NO_SCREEN_CONTROL, CHAT_NOT_OPEN, FAILED }

/** Sends one message that the user already agreed to. */
interface MessageSender {
    suspend fun send(app: ChatApp, to: Recipient, text: String): SendResult
    /** Which chat apps are on this phone. */
    fun installed(app: ChatApp): Boolean
}

internal fun AccessibilityNodeInfo.everything(): List<AccessibilityNodeInfo> = buildList {
    fun visit(node: AccessibilityNodeInfo) {
        if (size > 3_000) return
        if (node.isVisibleToUser) add(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
    }
    visit(this@everything)
}

class AndroidMessageSender @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val screen: ScreenControl,
    private val alerts: Alerts,
) : MessageSender {
    override fun installed(app: ChatApp) = app == ChatApp.SMS || packageOf(app) != null
    private fun packageOf(app: ChatApp) = app.packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** The number with its country code, which chat links need. */
    fun international(number: String): String? {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val country = phone.simCountryIso.ifEmpty { phone.networkCountryIso }.ifEmpty { "IL" }.uppercase()
        return PhoneNumberUtils.formatNumberToE164(number, country)?.removePrefix("+")
    }

    override suspend fun send(app: ChatApp, to: Recipient, text: String): SendResult {
        if (app == ChatApp.SMS) return sms(to.number ?: return SendResult.NO_NUMBER, text)
        // An answer to a notification goes out without opening the chat app.
        alerts.now.value.find { it.app in app.packages && it.canReply && !it.isGroup && IncomingMessages.cleanTitle(it.title) == to.name }
            ?.let { if (alerts.reply(it.key, text)) return SendResult.SENT }
        val name = packageOf(app) ?: return SendResult.NOT_INSTALLED
        val number = to.number?.let(::international) ?: return SendResult.NO_NUMBER
        if (!screen.ready) return SendResult.NO_SCREEN_CONTROL
        if (!context.launch(chatLink(app, number, text).setPackage(name))) return SendResult.CHAT_NOT_OPEN
        return pressSend(name, text)
    }

    /** Presses only when the right app shows exactly this text beside one clear send button. */
    private suspend fun pressSend(app: String, text: String): SendResult {
        val wanted = text.trim()
        val pressed = withTimeoutOrNull(12_000) {
            while (true) {
                delay(300)
                val root = screen.root?.takeIf { it.packageName == app } ?: continue
                val all = root.everything()
                val field = all.singleOrNull { it.isEditable && it.text?.toString()?.trim() == wanted } ?: continue
                val spots = all.associateBy { it.spot() }
                val button = SendButton.find(field.spot(), spots.keys.toList()) ?: continue
                return@withTimeoutOrNull screen.press(spots.getValue(button))
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (pressed != true) return SendResult.CHAT_NOT_OPEN
        // The text leaves the field when it was really sent.
        val gone = withTimeoutOrNull(4_000) {
            while (screen.root?.everything()?.any { it.isEditable && it.text?.toString()?.trim() == wanted } != false) delay(200)
            true
        }
        return if (gone == true) SendResult.SENT else SendResult.FAILED
    }

    @SuppressLint("MissingPermission") // The action asks for the permission.
    private suspend fun sms(number: String, text: String): SendResult {
        val manager = context.getSystemService(SmsManager::class.java)
        val parts = manager.divideMessage(text)
        val action = "app.ultron.assistant.SMS_SENT.${System.nanoTime()}"
        // Answers only after the network accepted every part.
        return withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { waiting ->
                var left = parts.size
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        if (resultCode != Activity.RESULT_OK) left = -1 else left--
                        if (left <= 0 && waiting.isActive) {
                            context.unregisterReceiver(this)
                            waiting.resume(if (left == 0) SendResult.SENT else SendResult.FAILED)
                        }
                    }
                }
                ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
                waiting.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
                val sent = parts.indices.map { PendingIntent.getBroadcast(context, it, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT) }
                try {
                    manager.sendMultipartTextMessage(number, null, parts, ArrayList(sent), null)
                } catch (_: RuntimeException) { // A number that is not one, or a phone without SMS.
                    runCatching { context.unregisterReceiver(receiver) }
                    waiting.resume(SendResult.FAILED)
                }
            }
        } ?: SendResult.FAILED
    }
}

/** Official links that open one chat with the text already written. */
internal fun chatLink(app: ChatApp, number: String, text: String?): Intent {
    val base = if (app == ChatApp.WHATSAPP) "https://wa.me/$number" else "https://t.me/+$number"
    val uri = Uri.parse(base).buildUpon().apply { if (text != null) appendQueryParameter("text", text) }.build()
    return Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
