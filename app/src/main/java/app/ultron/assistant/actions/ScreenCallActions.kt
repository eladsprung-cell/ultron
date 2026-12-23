package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.*
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.ChatMutes
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.PhoneNumbers
import app.ultron.assistant.core.schedule.FirstMeeting
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.MeetingRule
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first

private fun off(hebrew: String, english: String) = LocalizedText("קודם מפעילים את \"$hebrew\" בהגדרות > תוספות חכמות.", "First turn on \"$english\" in Settings > Smart extras.")

/** A call to a number on the screen, muting one chat, and an alarm before the first meeting. */
class ScreenCallActions @Inject constructor(
    @param:ApplicationContext private val context: Context, private val numbers: PhoneNumbers, private val mutes: ChatMutes, private val meetings: FirstMeeting,
    private val scheduler: Scheduler, private val settings: SettingsStore, private val device: DeviceState,
) : ActionGroup {
    private fun said(time: LocalDateTime) = Say.moment(time, scheduler.localNow().toLocalDate())
    private fun ends(until: Long) = said(LocalDateTime.ofInstant(Instant.ofEpochMilli(until), ZoneId.systemDefault()))

    private suspend fun label(number: String) = (if (device.isGranted(AppPermission.CONTACTS)) numbers.name(number) else null)?.let { "$it, $number" } ?: number

    private suspend fun chat(given: Arguments, all: List<Pair<ChatApp, String>>, ask: (ChatApp, String) -> LocalizedText?): Preparation {
        fun values(one: Pair<ChatApp, String>) = given.values + mapOf("app" to one.first.name, "chat" to one.second)
        return when (all.size) {
            0 -> Preparation.NotUnderstood(LocalizedText("לא מצאתי צ'אט בשם ${given.text("chat")}. אני מכיר רק צ'אטים שהגיעה מהם הודעה.", "I found no chat called ${given.text("chat")}. I only know chats that sent a message."))
            1 -> Preparation.Ready(values(all[0]), ask(all[0].first, all[0].second))
            else -> Preparation.Choose(LocalizedText("איזה צ'אט?", "Which chat?"), all.take(6).map { Choice("${it.second} · ${it.first.english}", values(it)) })
        }
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "screen_call", "שיחה למספר שעל המסך", "Calls a phone number that is on the screen now, after a yes", permissions = setOf(AppPermission.PHONE, AppPermission.ACCESSIBILITY), unlock = true, confirm = true,
            prepare = prepare@{
                if (!settings.current().screenCall) return@prepare Preparation.Rejected(off("שיחה למספר שעל המסך", "Call a number on the screen"))
                val all = numbers.onScreen() ?: return@prepare rejected("אני לא קורא את המסך הזה. הוא פרטי, או שאין לי גישה אליו.", "I do not read this screen. It is private, or I have no access to it.")
                suspend fun values(number: String) = mapOf("number" to number, "contact" to label(number))
                suspend fun question(number: String) = label(number).let { LocalizedText("להתקשר אל $it?", "Call $it?") }
                when (all.size) {
                    0 -> rejected("לא מצאתי מספר טלפון על המסך.", "I found no phone number on the screen.")
                    1 -> Preparation.Ready(values(all[0]), question(all[0]))
                    else -> Preparation.Choose(LocalizedText("לאיזה מספר?", "Which number?"), all.map { Choice(label(it), values(it)) })
                }
            },
        ) { chosen -> dial(context, chosen.text("contact"), chosen.text("number")) },
        action(
            "chat_mute", "השתקת צ'אט", "Mutes the notifications of one chat or group for a while. It never leaves or deletes the chat", text("chat", "איזה צ'אט", "The person or the group"),
            number("seconds", "לכמה זמן", "For how many seconds. 8 hours when left out", required = false), text("app", "באיזו אפליקציה", "whatsapp or telegram", required = false), permissions = setOf(AppPermission.NOTIFICATION_ACCESS),
            prepare = prepare@{ given ->
                if (!settings.current().mutesOn) return@prepare Preparation.NotUnderstood(off("השתקת צ'אטים", "Mute chats by voice"))
                val app = given.textOrNull("app")?.let { said -> ChatApp.entries.find { it.name == said } ?: ChatApp.named(said) }
                chat(given, mutes.find(given.text("chat")).filter { app == null || it.first == app }) { _, _ -> null }
            },
        ) { chosen ->
            val until = System.currentTimeMillis() + ((chosen.numberOrNull("seconds") ?: 28_800.0).toLong().coerceIn(60, 30L * 86_400)) * 1_000
            mutes.mute(ChatApp.valueOf(chosen.text("app")), chosen.text("chat"), until)
            ends(until).let { done("${chosen.text("chat")} בשקט עד ${it.hebrew.removePrefix("ב-")}. מה שיגיע יחכה ויחזור אז.", "${chosen.text("chat")} is muted until ${it.english.removePrefix("at ")}. What arrives waits and comes back then.") }
        },
        action(
            "chat_unmute", "ביטול השתקה של צ'אט", "Ends the mute of a chat", text("chat", "איזה צ'אט", "The person or the group"), text("app", "באיזו אפליקציה", "whatsapp or telegram", required = false),
            prepare = prepare@{ given ->
                val now = mutes.all.first(); val fits = app.ultron.assistant.core.names.NameMatcher.find(given.text("chat"), now) { listOf(it.person) }.map { it.app to it.person }
                if (fits.isEmpty()) Preparation.NotUnderstood(LocalizedText("${given.text("chat")} לא מושתק אצלי.", "${given.text("chat")} is not muted by me.")) else chat(given, fits) { _, _ -> null }
            },
        ) { chosen ->
            val mute = mutes.all.first().find { it.app.name == chosen.text("app") && it.person == chosen.text("chat") } ?: return@action failed("כבר לא מושתק.", "It is not muted any more.")
            mutes.end(mute)
            ends(mute.until).let { done("הודעות חדשות מ-${mute.person} יגיעו כרגיל. מה שכבר חיכה יחזור ${it.hebrew}, והוא נמצא גם בצ'אט עצמו.", "New messages from ${mute.person} arrive as usual. What already waits comes back ${it.english}, and it is also in the chat itself.") }
        },
        action("chat_mutes", "מה מושתק", "Lists the chats that are muted") {
            val all = mutes.all.first()
            if (all.isEmpty()) done("שום צ'אט לא מושתק.", "No chat is muted.")
            else ActionResult.Done(LocalizedText(all.joinToString("\n") { "· ${it.person}, עד ${ends(it.until).hebrew}" }, all.joinToString("\n") { "· ${it.person}, until ${ends(it.until).english}" }), isPrivate = true)
        },
        action(
            "alarm_first_meeting", "שעון לפני הפגישה הראשונה", "Sets an alarm some time before the first meeting of tomorrow or today, once or every workday", number("seconds", "כמה זמן לפני", "Seconds before the meeting"),
            text("day", "יום", "today or tomorrow", required = false), text("repeat", "חזרה", "workdays or every_day", required = false), permissions = setOf(AppPermission.CALENDAR, AppPermission.EXACT_ALARMS), unlock = true, confirm = true,
            prepare = prepare@{ given ->
                if (!settings.current().meetingAlarm) return@prepare Preparation.Rejected(off("שעון לפני הפגישה הראשונה", "Alarm before my first meeting"))
                val seconds = given.number("seconds").toLong(); val before = Say.duration(seconds)
                if (seconds !in 60..43_200) return@prepare rejected("אפשר עד 12 שעות לפני.", "Up to 12 hours before is possible.")
                given.textOrNull("repeat")?.let { repeat ->
                    val each = if (repeat == "every_day") "כל יום" to "every day" else "בימים ראשון עד חמישי" to "Sunday to Thursday"
                    return@prepare Preparation.Ready(given.values, LocalizedText("${each.first}, לכוון שעון ${before.hebrew} לפני הפגישה הראשונה? אבדוק כל ערב, ואגיד מה כיוונתי.", "Set an alarm ${before.english} before the first meeting, ${each.second}? I check every evening and say what I set."))
                }
                val now = scheduler.localNow(); val day = now.toLocalDate().plusDays(if (given.textOrNull("day") == "today") 0 else 1)
                val event = meetings.first(day) ?: return@prepare if (day == now.toLocalDate()) rejected("אין פגישות היום, אז לא כיוונתי שעון.", "There are no meetings today, so I set no alarm.") else rejected("אין פגישות מחר, אז לא כיוונתי שעון.", "There are no meetings tomorrow, so I set no alarm.")
                val at = event.start.minusSeconds(seconds)
                if (at <= now) return@prepare rejected("השעה הזו כבר עברה.", "That time has already passed.")
                Preparation.Ready(
                    given.values + mapOf("at" to at.toString(), "title" to meetings.label(event)),
                    said(event.start).let { start -> said(at).let { LocalizedText("הפגישה הראשונה: ${event.title}, ${start.hebrew}. לכוון שעון ${it.hebrew}?", "The first meeting: ${event.title}, ${start.english}. Set an alarm ${it.english}?") } },
                )
            },
        ) { chosen ->
            chosen.textOrNull("repeat")?.let { repeat ->
                meetings.keep(MeetingRule((chosen.number("seconds") / 60).toInt(), if (repeat == "every_day") java.time.DayOfWeek.entries.toSet() else FirstMeeting.WORKDAYS))
                return@action meetings.check()?.let { ActionResult.Done(it) } ?: done("סוכם. אבדוק כל ערב ב-20:00.", "Agreed. I will check every evening at 20:00.")
            }
            scheduler.plan(Kind.ALARM, LocalDateTime.parse(chosen.text("at")), label = chosen.text("title")) ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            said(LocalDateTime.parse(chosen.text("at"))).let { done("השעון יצלצל ${it.hebrew}.", "The alarm will ring ${it.english}.") }
        },
        action("alarm_first_meeting_end", "ביטול השעון שלפני הפגישות", "Stops the alarm that is set every evening before the first meeting") {
            if (meetings.rule() == null) failed("אין כלל כזה.", "There is no such rule.") else { meetings.keep(null); done("ביטלתי את הכלל. שעון שכבר כיוונתי נשאר.", "The rule is off. An alarm I already set stays.") }
        },
    )
}
