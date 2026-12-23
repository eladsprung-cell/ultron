package app.ultron.assistant.actions

import android.content.ClipDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.PastTalks
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.IncomingMessages
import app.ultron.assistant.core.messages.MessageFilter
import app.ultron.assistant.core.messages.Replies
import app.ultron.assistant.core.messages.SmartQuiet
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.saved.ScreenReader
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject

/** Notifications by voice, answers to choose from, the clipboard, and earlier talks. */
class TalkActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val alerts: Alerts, private val quiet: SmartQuiet, private val replies: Replies, private val talks: PastTalks, private val engine: Lazy<ChatEngine>,
    private val screen: Screen, private val settings: SettingsStore, private val device: DeviceState, private val scheduler: Scheduler, private val navigator: Navigator,
) : ActionGroup {
    private val access = setOf(AppPermission.NOTIFICATION_ACCESS)
    private val from = text("from", "ממי או מאיזו אפליקציה", "A person or an app. Leave out for the newest", required = false)

    private fun find(who: String?, all: List<Alert>) = if (who == null) all else NameMatcher.find(who, all) { listOf(IncomingMessages.cleanTitle(it.title), it.appName) }
    private fun LocalDate.said() = LocalizedText("ב-$dayOfMonth.$monthValue", "on ${dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, $dayOfMonth.$monthValue")

    override val actions: List<UltronAction> = listOf(
        action("notification_read", "סימון כנקרא", "Marks messages as read with the notification's own button, when the app has one", from, permissions = access, unlock = true) { chosen ->
            val who = chosen.textOrNull("from"); val all = alerts.now.value.filter { it.isMessage }
            val found = find(who, all).let { if (who == null) it.take(1) else it }
            if (found.isEmpty()) return@action failed("אין הודעה כזו בהתראות.", "There is no such message in the notifications.")
            val names = found.map { IncomingMessages.cleanTitle(it.title) }.distinct().joinToString(", ")
            val marked = found.filter { alerts.markRead(it.key) }
            if (marked.isEmpty()) failed("ל-${found[0].appName} אין כפתור כזה בהתראה.", "${found[0].appName} has no such button in its notification.") else done("סימנתי כנקרא: $names.", "Marked as read: $names.")
        },
        action("notification_open", "פתיחת התראה", "Opens the newest notification, or the newest of one person or app", from, permissions = access, unlock = true) { chosen ->
            val alert = find(chosen.textOrNull("from"), alerts.now.value).firstOrNull() ?: return@action failed("אין התראה כזו.", "There is no such notification.")
            if (alerts.open(alert.key)) done("פותח את ${alert.appName}.", "Opening ${alert.appName}.") else failed("אי אפשר לפתוח את ההתראה הזו.", "This notification cannot be opened.")
        },
        action("notifications_held", "מה חיכה", "Shows the notifications that Ultron is holding until the next summary", permissions = access, unlock = true) {
            if (!settings.current().smartQuiet) return@action failed("השקט החכם כבוי. הגדרות > תוספות חכמות.", "Smart quiet is off. Settings > Smart extras.")
            val held = alerts.held()
            if (held.isEmpty()) return@action done("שום דבר לא מחכה.", "Nothing is waiting.")
            navigator.open("held"); ActionResult.Done(SmartQuiet.counts(held), isPrivate = true)
        },
        action("reply_ideas", "הצעות לתשובה", "Offers up to three short answers to the newest message. The user picks one, and only then it is sent", text("contact", "למי", "Whose message. Leave out for the newest", required = false), permissions = access, unlock = true, confirm = true, prepare = ::ideas) { chosen ->
            if (alerts.reply(chosen.text("key"), chosen.text("message"))) done("עניתי.", "Answered.") else failed("ההתראה כבר לא שם, אז לא שלחתי דבר.", "The notification is gone, so nothing was sent.")
        },
        action("clipboard_take", "העתקה מהמסך", "Copies an address, a phone number, a link or a text that is on the screen", text("what", "מה להעתיק", "address, phone, link, or words of the text"), permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true) { chosen ->
            val view = screen.whole() ?: return@action failed("אני לא רואה את המסך הזה.", "I cannot see this screen.")
            Safety.screen(view, context.packageName)?.let { return@action failed(it.hebrew, it.english) }
            val what = chosen.text("what").lowercase()
            val texts = view.items.filterNot { it.field }.map { it.label.trim() }.filter(String::isNotEmpty)
            fun first(pick: (String) -> String?) = texts.firstNotNullOfOrNull(pick)
            val text = when (what) {
                "address" -> first(ScreenReader::address); "phone" -> first(ScreenReader::phone); "link" -> first(ScreenReader::link)
                else -> texts.firstOrNull { it.equals(what, true) } ?: texts.filter { what in it.lowercase() }.minByOrNull { it.length }
            } ?: return@action failed("לא מצאתי את זה על המסך.", "I did not find that on the screen.")
            if (secret(text)) return@action failed("זה נראה כמו סיסמה או קוד, ואת זה אני לא מעתיק.", "That looks like a password or a code, and I do not copy those.")
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text).apply { description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) } })
            ActionResult.Done(LocalizedText("העתקתי: ${text.take(120)}", "Copied: ${text.take(120)}"), isPrivate = true)
        },
        action("talk_topics", "על מה דיברנו", "Lists what the user and Ultron talked about on a day", text("day", "איזה יום", "Such as: yesterday, Sunday. Leave out for the last days", required = false), unlock = true, prepare = ::past) { chosen ->
            val day = chosen.textOrNull("day")?.let { dayOf(it, scheduler.localNow().toLocalDate()) }
            val found = talks.find(null, day, engine.get().state.value.conversationId).take(5)
            if (found.isEmpty()) return@action gone(day)
            val list = found.joinToString("\n") { "• ${PastTalks.topic(it)}" }
            ActionResult.Done(LocalizedText("דיברנו על:\n$list", "We talked about:\n$list"), isPrivate = true)
        },
        action(
            "talk_continue", "המשך שיחה קודמת", "Finds an earlier chat on this phone, sums it up in one sentence and goes on from there", text("topic", "על מה", "The topic", required = false), text("day", "מאיזה יום", "Such as: yesterday, Sunday", required = false), unlock = true, prepare = ::past,
        ) { chosen ->
            val day = chosen.textOrNull("day")?.let { dayOf(it, scheduler.localNow().toLocalDate()) }
            val talk = talks.find(chosen.textOrNull("topic"), day, engine.get().state.value.conversationId).firstOrNull() ?: return@action gone(day)
            ActionResult.Done(PastTalks.summary(talk), shared = true)
        },
    )

    private fun gone(day: LocalDate?) = day?.said().let { on -> failed("לא מצאתי שיחה כזו${on?.let { " ${it.hebrew}" }.orEmpty()}. אולי היא נמחקה.", "I found no such talk${on?.let { " ${it.english}" }.orEmpty()}. It may have been deleted.") }

    private suspend fun past(arguments: Arguments): Preparation = when {
        !settings.current().pastTalks -> rejected("המשך שיחות קודמות כבוי. הגדרות > תוספות חכמות.", "Going on with earlier talks is off. Settings > Smart extras.")
        arguments.textOrNull("day")?.let { dayOf(it, scheduler.localNow().toLocalDate()) == null } == true -> Preparation.NotUnderstood(LocalizedText("לא הבנתי איזה יום.", "I did not understand which day."))
        else -> Preparation.Ready(arguments.values)
    }

    private suspend fun ideas(arguments: Arguments): Preparation {
        if (!settings.current().replyIdeas) return rejected("הצעות לתשובה כבויות. הגדרות > תוספות חכמות.", "Reply ideas are off. Settings > Smart extras.")
        val alert = find(arguments.textOrNull("contact"), alerts.now.value.filter { it.isMessage && it.canReply && it.lines.isNotEmpty() }).firstOrNull() ?: return rejected("אין הודעה שאפשר לענות עליה.", "There is no message to answer.")
        val name = IncomingMessages.cleanTitle(alert.title)
        if (!replies.allowed(alert.app, name)) return rejected("הצעות לתשובה כבויות עבור $name ב-${alert.appName}.", "Reply ideas are off for $name in ${alert.appName}.")
        val ideas = replies.ideas(alert.app, alert.lines.last().text, ask = true).ifEmpty { return rejected("להודעה הזו אני לא מציע תשובה.", "I do not suggest an answer to this message.") }
        return Preparation.Choose(LocalizedText("מה לענות ל-$name ב-${alert.appName}? הבחירה נשלחת מיד.", "What should I answer $name in ${alert.appName}? Your choice is sent at once."), ideas.map { Choice(it, mapOf("key" to alert.key, "message" to it)) })
    }

    companion object {
        internal fun secret(text: String) = Secrets.hide(text) != text || MemoryRepository.looksSecret(text) || MessageFilter.hasCode(text)
        private val DAYS = mapOf("sunday" to 7, "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5, "saturday" to 6, "ראשון" to 7, "שני" to 1, "שלישי" to 2, "רביעי" to 3, "חמישי" to 4, "שישי" to 5, "שבת" to 6)

        /** A day that is over, or today. "Sunday" is the last Sunday. */
        internal fun dayOf(text: String, today: LocalDate): LocalDate? {
            val said = text.lowercase().removePrefix("on ").removePrefix("last ").removePrefix("ביום ").removePrefix("יום ").removePrefix("ב").trim()
            return when (said) {
                "today", "היום", "earlier today" -> today; "yesterday", "אתמול", "last night", "night" -> today.minusDays(1); "the day before yesterday", "שלשום" -> today.minusDays(2)
                else -> DAYS[said]?.let { today.with(TemporalAdjusters.previous(DayOfWeek.of(it))) }
            }
        }
    }
}
