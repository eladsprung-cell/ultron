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
    /** A call, an alarm, a reminder or something that is happening right now. */
    val urgent: Boolean = false,
    val time: Long = lines.maxOfOrNull { it.time } ?: 0,
)

/** The notifications of other apps. Behind an interface so tests can bring their own. */
interface Alerts {
    val now: StateFlow<List<Alert>>
    fun reply(key: String, text: String): Boolean
    fun dismiss(key: String)
    /** Android hides it and brings it back by itself after [millis]. */
    fun hold(key: String, millis: Long) = Unit
    fun held(): List<Alert> = emptyList()
    /** With the notification's own button. False when it has none. */
    fun markRead(key: String): Boolean = false
    /** What a tap on it would do. */
    fun open(key: String): Boolean = false
}

@Singleton
class AndroidAlerts @Inject constructor(@param:ApplicationContext private val context: Context) : Alerts {
    private val mutable = MutableStateFlow<List<Alert>>(emptyList())
    override val now: StateFlow<List<Alert>> = mutable
    internal var service: NotificationListenerService? = null
    private var replies = emptyMap<String, Notification.Action>()

    /** Without the permission for notifications nobody knows, so it is asked about. */
    fun busy(app: String): Boolean {
        val all = try { service?.activeNotifications } catch (_: SecurityException) { null } ?: return true
        return all.any { it.packageName == app && (it.isOngoing || it.notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0) }
    }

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
            urgent = !item.isClearable || item.notification.category in URGENT,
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
    // Android may cut the connection at any moment. Then nothing is held and nothing is lost.
    override fun hold(key: String, millis: Long) { runCatching { service?.snoozeNotification(key, millis) } }
    private fun snoozed() = runCatching { service?.snoozedNotifications }.getOrNull().orEmpty().filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 && it.packageName != context.packageName }
    override fun held() = snoozed().mapNotNull { runCatching { read(it) }.getOrNull() }.sortedByDescending { it.time }
    private fun raw(key: String) = runCatching { service?.getActiveNotifications(arrayOf(key)) }.getOrNull()?.firstOrNull() ?: snoozed().find { it.key == key }

    private fun send(intent: PendingIntent): Boolean = try {
        val options = android.app.ActivityOptions.makeBasic()
        if (android.os.Build.VERSION.SDK_INT >= 34) options.setPendingIntentBackgroundActivityStartMode(if (android.os.Build.VERSION.SDK_INT >= 36) android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS else @Suppress("DEPRECATION") android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        intent.send(context, 0, null, null, null, null, options.toBundle()); true
    } catch (_: PendingIntent.CanceledException) { false }

    override fun markRead(key: String): Boolean {
        val button = raw(key)?.notification?.actions?.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ || READ.containsMatchIn(it.title?.toString().orEmpty()) && it.remoteInputs.isNullOrEmpty() } ?: return false
        return send(button.actionIntent ?: return false)
    }

    override fun open(key: String): Boolean {
        val item = raw(key) ?: return false
        if (!send(item.notification.contentIntent ?: return false)) return false
        if (item.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) dismiss(key)
        return true
    }

    private companion object {
        val READ = Regex("""^mark (?:all )?as read$|^סמן כנקרא|^סימון כנקרא|^סמן שנקרא""", RegexOption.IGNORE_CASE)
        val URGENT = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_REMINDER, Notification.CATEGORY_EVENT, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_MISSED_CALL, Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_SYSTEM, Notification.CATEGORY_ERROR, Notification.CATEGORY_SERVICE, Notification.CATEGORY_LOCATION_SHARING)
    }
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
    @Inject lateinit var quiet: SmartQuiet
    @Inject lateinit var ideas: Replies
    @Inject lateinit var mutes: ChatMutes
    @Inject lateinit var foreign: ForeignMessages
    @Inject lateinit var proactive: app.ultron.assistant.core.routine.Proactive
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
        val now = alerts.now.value
        scope.launch {
            incoming.save(now)
            val loud = mutes.rest(now)
            ideas.seen(loud)
            scope.launch { foreign.seen(loud) }
            // The summary has its time, so the alarm that looks at everything must know it.
            if (quiet.seen(loud)) proactive.look()
        }
    }
}

fun notificationService(context: Context) = ComponentName(context, UltronNotificationService::class.java)
