package app.ultron.assistant.core.messages

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class AlertLine(val sender: String, val text: String, val time: Long)

/** One notification that is on the phone now. */
data class Alert(
    val key: String,
    val app: String,
    val appName: String,
    /** The person or the group. For other apps, the title. */
    val title: String,
    val lines: List<AlertLine>,
    val isGroup: Boolean = false,
    val canReply: Boolean = false,
    /** From a chat app, and not a promotion or a system message. */
    val isMessage: Boolean = false,
    val time: Long = lines.maxOfOrNull { it.time } ?: 0,
)

/** The notifications of other apps. Behind an interface so tests can bring their own. */
interface Alerts {
    val now: StateFlow<List<Alert>>
    fun reply(key: String, text: String): Boolean
    fun dismiss(key: String)
}

@Singleton
class AndroidAlerts @Inject constructor(@param:ApplicationContext private val context: Context) : Alerts {
    private val mutable = MutableStateFlow<List<Alert>>(emptyList())
    override val now: StateFlow<List<Alert>> = mutable
    internal var service: NotificationListenerService? = null
    private var replies = emptyMap<String, Notification.Action>()

    internal fun refresh(all: Array<StatusBarNotification>) {
        val useful = all.filter { !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 && it.packageName != context.packageName }
        replies = useful.mapNotNull { item -> item.notification.replyAction()?.let { item.key to it } }.toMap()
        mutable.value = useful.mapNotNull { item -> runCatching { read(item) }.getOrNull() } // Some apps put things into a notification that cannot be opened here.
            .sortedByDescending { it.time }
    }

    private fun Notification.replyAction() = actions?.firstOrNull { action -> action.remoteInputs?.any { it.allowFreeFormInput } == true }

    private fun read(item: StatusBarNotification): Alert? {
        val extras = item.notification.extras
        fun text(key: String) = extras.getCharSequence(key)?.toString()?.trim().orEmpty()
        val title = text(Notification.EXTRA_CONVERSATION_TITLE).ifEmpty { text(Notification.EXTRA_TITLE) }
        // Chat apps list several messages in one notification.
        @Suppress("DEPRECATION")
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
        val lines = messages.filter { !it.text.isNullOrBlank() && it.senderPerson != null }
            .map { AlertLine(it.senderPerson?.name?.toString() ?: title, it.text.toString(), it.timestamp) }
            .ifEmpty {
                val body = text(Notification.EXTRA_BIG_TEXT).ifEmpty { text(Notification.EXTRA_TEXT) }
                if (body.isEmpty()) emptyList() else listOf(AlertLine(title, body, item.postTime))
            }
        if (title.isEmpty() && lines.isEmpty()) return null
        val name = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(item.packageName, 0)).toString() } }.getOrDefault(item.packageName)
        val chat = messages.isNotEmpty() || item.notification.category == Notification.CATEGORY_MESSAGE
        return Alert(
            item.key, item.packageName, name, title, lines, extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION),
            item.key in replies, chat,
        )
    }

    override fun reply(key: String, text: String): Boolean {
        val action = replies[key] ?: return false
        val inputs = action.remoteInputs
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } })
        RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return try {
            action.actionIntent.send(context, 0, intent)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    override fun dismiss(key: String) { service?.cancelNotification(key) }
}

/** Android runs this only after the user allows notification access. */
@AndroidEntryPoint
class UltronNotificationService : NotificationListenerService() {
    @Inject lateinit var alerts: AndroidAlerts
    @Inject lateinit var incoming: IncomingMessages
    @Inject lateinit var calls: app.ultron.assistant.core.calls.AndroidCallPhone
    @Inject lateinit var caller: app.ultron.assistant.core.calls.Caller
    @Inject lateinit var rules: app.ultron.assistant.core.routine.IfThens
    @Inject lateinit var driving: app.ultron.assistant.core.drive.Driving
    @Inject @MainScope lateinit var scope: CoroutineScope

    override fun onListenerConnected() {
        alerts.service = this
        driving.begin()
        refresh()
    }

    override fun onListenerDisconnected() { alerts.service = null }
    override fun onNotificationPosted(item: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(item: StatusBarNotification?) = refresh()

    private fun refresh() {
        // The system may disconnect the service while this runs.
        val all = try { activeNotifications } catch (_: RuntimeException) { null } ?: return
        alerts.refresh(all)
        val ring = calls.find(all)
        caller.seen(ring)
        rules.ring(ring)
        rules.messages(alerts.now.value)
        scope.launch { incoming.save(alerts.now.value) }
    }
}

fun notificationService(context: Context) = ComponentName(context, UltronNotificationService::class.java)
