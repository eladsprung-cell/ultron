package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatRepository
import app.ultron.assistant.core.chat.PastTalks
import app.ultron.assistant.core.chat.Topics
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.control.StayAwake
import app.ultron.assistant.core.dictation.FixWriting
import app.ultron.assistant.core.dictation.Rewrite
import app.ultron.assistant.core.dictation.Rewritten
import app.ultron.assistant.core.handy.QuietUntil
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.Lazy
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

private fun off(hebrew: String, english: String) = ActionResult.Failed(LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras."))

/** Silence until a meeting ends, a screen that stays on, and going back to an earlier topic. */
class MomentActions @Inject constructor(
    private val settings: SettingsStore, private val quiet: QuietUntil, private val awake: StayAwake, private val calendar: CalendarBox, private val device: DeviceState,
    private val engine: Lazy<ChatEngine>, private val chats: ChatRepository, private val past: PastTalks, private val fix: FixWriting,
) : ActionGroup {
    private val QuietOff = off("שקט עד סוף הפגישה", "Silence until the meeting ends")

    override val actions: List<UltronAction> = listOf(
        action(
            "silence_until", "שקט עד שעה או עד סוף הפגישה", "Silences the phone until the meeting in the calendar ends, until a time, or for some time. Then it goes back to how it was. Alarms still ring",
            flag("meeting", "עד סוף הפגישה", "Until the meeting that is going on now ends", required = false), number("seconds", "לכמה שניות", "For how many seconds", required = false),
            text("time", "עד איזו שעה", "Until what time", required = false), unlock = true,
            prepare = prepare@{ said ->
                if (!settings.current().silenceMeeting) return@prepare Preparation.Rejected(QuietOff.reason)
                val now = LocalDateTime.now()
                fun until(time: LocalDateTime) = mapOf<String, Any>("at" to time.toMillis().toDouble())
                said.numberOrNull("seconds")?.let { if (it >= 60) return@prepare Preparation.Ready(until(now.plusSeconds(it.toLong()))) }
                said.textOrNull("time")?.let { text -> saidTime(text, now)?.takeIf { !it.onlyDay && it.time > now }?.let { return@prepare Preparation.Ready(until(it.time)) } }
                if (said.values["meeting"] != true) return@prepare Preparation.NotUnderstood(LocalizedText("עד מתי להשתיק?", "Until when should I keep it silent?"))
                if (!device.isGranted(AppPermission.CALENDAR)) return@prepare Preparation.Rejected(LocalizedText("בשביל לדעת מתי הפגישה נגמרת צריך את הרשאת היומן: הגדרות > הרשאות. אפשר גם לומר עד איזו שעה.", "To know when the meeting ends I need the calendar permission: Settings > Permissions. You can also say until what time."))
                val going = calendar.between(now, now.plusMinutes(1)).filter { !it.allDay && it.end > now }
                when (going.size) {
                    0 -> Preparation.Rejected(LocalizedText("אין עכשיו פגישה ביומן. אפשר לומר עד איזו שעה.", "There is no meeting in the calendar now. You can say until what time."))
                    1 -> Preparation.Ready(until(going[0].end))
                    else -> Preparation.Choose(LocalizedText("יש עכשיו כמה פגישות. עד הסוף של איזו?", "There are several meetings now. Until the end of which one?"), going.take(6).map { Choice("${it.title} · ${Say.time(it.end)}", until(it.end)) })
                }
            },
        ) {
            val vibrate = settings.current().silenceVibrate
            if (!vibrate && !device.isGranted(AppPermission.DO_NOT_DISTURB)) return@action ActionResult.PermissionsMissing(setOf(AppPermission.DO_NOT_DISTURB))
            val at = it.number("at").toLong()
            quiet.start(at, vibrate)
            val end = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
            val said = if (end.toLocalDate() == LocalDate.now()) LocalizedText(Say.time(end), Say.time(end)) else Say.moment(end, LocalDate.now())
            if (vibrate) done("הטלפון על רטט עד ${said.hebrew}. שעונים מעוררים יצלצלו.", "The phone only vibrates until ${said.english}. Alarms still ring.")
            else done("הטלפון שקט עד ${said.hebrew}. שעונים מעוררים יצלצלו.", "The phone is silent until ${said.english}. Alarms still ring.")
        },
        action(
            "text_fix", "תיקון הטקסט הפתוח", "Rewrites the text in the open text field: fix, short, nice, funny, english or hebrew. Shows the old and the new text and replaces it only after a yes. Never sends",
            text("how", "איך", "One of: fix, short, nice, funny, english, hebrew"), permissions = setOf(AppPermission.ACCESSIBILITY), unlock = true, confirm = true,
            prepare = prepare@{ said ->
                if (!settings.current().fixWriting) return@prepare Preparation.NotUnderstood(off("תיקון הכתיבה", "Fix my writing").reason)
                val how = Rewrite.entries.find { one -> one.name.equals(said.text("how"), ignoreCase = true) } ?: return@prepare Preparation.NotUnderstood(LocalizedText("לתקן, לקצר, לנסח יפה יותר, מצחיק יותר או לתרגם?", "Fix it, shorten it, make it nicer or funnier, or translate it?"))
                when (val made = fix.make(how)) {
                    is Rewritten.No -> if (how == Rewrite.SHORT) Preparation.NotUnderstood(made.why) else Preparation.Rejected(made.why) // "Make it shorter" can be about the answers.
                    is Rewritten.Text -> Preparation.Ready(mapOf("how" to how.name, "old" to made.old, "new" to made.new), LocalizedText("עכשיו: \"${made.old}\"\nחדש: \"${made.new}\"\nלהחליף?", "Now: \"${made.old}\"\nNew: \"${made.new}\"\nReplace it?"))
                }
            },
        ) { if (fix.put(it.text("old"), it.text("new"))) done("החלפתי. עוד לא נשלח דבר.", "Replaced. Nothing is sent yet.") else failed("הטקסט השתנה בינתיים או שהאפליקציה לא נותנת, אז לא החלפתי.", "The text changed in the meantime or the app does not allow it, so I did not replace it.") },
        action("silence_end", "סיום השקט", "Ends the silence before its time", unlock = true) { if (quiet.stop()) done("השקט נגמר. הטלפון חזר למצב הקודם.", "The silence is over. The phone is as it was before.") else ActionResult.NotUnderstood(LocalizedText("לא היה שקט זמני.", "There was no timed silence.")) },
        action("stay_awake_on", "להשאיר את המסך דולק", "Keeps the screen on while the user reads", number("minutes", "לכמה דקות", "For how many minutes", required = false), number("seconds", "לכמה שניות", "Used by the phone for \"for 10 minutes\"", required = false), unlock = true) {
            val set = settings.current()
            if (!set.stayAwake) return@action ActionResult.NotUnderstood(off("מסך דולק בזמן קריאה", "Keep the screen on").reason)
            val minutes = (it.numberOrNull("minutes")?.toInt() ?: it.numberOrNull("seconds")?.let { seconds -> (seconds / 60).toInt() } ?: set.awakeMinutes).coerceIn(1, 180)
            if (!awake.start(minutes)) return@action failed("בשביל זה צריך את הרשאת הנגישות או הצגה מעל אפליקציות: הגדרות > הרשאות.", "This needs the accessibility permission or showing above other apps: Settings > Permissions.")
            val time = Say.duration(minutes * 60L)
            done("המסך יישאר דולק עד ${time.hebrew}, או עד שעוברים לאפליקציה אחרת.", "The screen stays on for up to ${time.english}, or until you open another app.")
        },
        action("stay_awake_off", "לא להשאיר את המסך דולק", "Lets the screen go off by itself again") { if (awake.stop()) done("המסך יכבה כרגיל.", "The screen goes off as usual.") else done("המסך כבר מתנהג כרגיל.", "The screen already behaves as usual.") },
        action("talk_back", "חזרה לנושא קודם", "Goes back to something that was talked about earlier in this chat", text("topic", "לאיזה נושא", "The topic. Leave out for the one before", required = false), unlock = true) {
            if (!settings.current().topicBack) return@action off("חזרה לנושא קודם", "Back to an earlier topic")
            val open = engine.get().state.value.conversationId
            // The last message is this request itself.
            val all = open?.let { id -> chats.messagesNow(id) }.orEmpty().dropLastWhile { message -> message.fromUser }
            val wanted = it.textOrNull("topic")
            val topic = Topics.back(Topics.of(all), wanted)
            if (topic != null) {
                engine.get().returnTo(topic)
                val answer = topic.answered.replace(Regex("\\s+"), " ").let { text -> if (text.length <= 220) text else text.take(220).substringBeforeLast(' ') + "…" }
                return@action ActionResult.Done(LocalizedText("חזרנו ל\"${topic.asked.take(90)}\". אמרתי: $answer", "Back to \"${topic.asked.take(90)}\". I said: $answer"), isPrivate = topic.local, shared = !topic.local)
            }
            if (wanted == null) return@action failed("אין בשיחה הזו נושא קודם.", "There is no earlier topic in this chat.")
            val talk = past.find(wanted, null, open).firstOrNull() ?: return@action failed("לא מצאתי שדיברנו על $wanted.", "I did not find that we talked about $wanted.")
            ActionResult.Done(PastTalks.summary(talk), shared = true)
        },
    )
}
