package app.ultron.assistant.actions

import android.content.Context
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
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calls.CallButton
import app.ultron.assistant.core.calls.CallHistory
import app.ultron.assistant.core.calls.CallKind
import app.ultron.assistant.core.calls.CallPhone
import app.ultron.assistant.core.calls.PastCall
import app.ultron.assistant.core.calls.Pressed
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.day.DayPlan
import app.ultron.assistant.core.day.DayPlans
import app.ultron.assistant.core.messages.ChatMessageDao
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.names.SaidNames
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.phone.Contacts
import app.ultron.assistant.core.phone.find
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.toMillis
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first

private fun off(hebrew: String, english: String) = rejected("$hebrew הגדרות > תוספות חכמות.", "$english Settings > Smart extras.")

/** A plan for the day. One yes sets its reminders. */
class DayActions @Inject constructor(private val plans: DayPlans, private val scheduler: Scheduler, private val settings: SettingsStore, private val clashes: app.ultron.assistant.core.calendar.Clashes? = null) : ActionGroup {
    private val item = text("item", "מה", "A word from the item of the plan")
    private fun day(words: String?): LocalDate? { val now = scheduler.localNow(); return if (words == null) (if (now.hour >= 20) now.toLocalDate().plusDays(1) else now.toLocalDate()) else saidTime(words, now)?.time?.toLocalDate() }

    private fun ask(plan: DayPlan, values: Map<String, Any>): Preparation {
        if (plan.items.isEmpty()) return rejected("אין מה לתכנן: היומן והמשימות ריקים. אפשר להגיד מה צריך לעשות.", "There is nothing to plan: the calendar and the tasks are empty. Tell me what you need to do.")
        val name = when (plan.day) { scheduler.localNow().toLocalDate() -> LocalizedText("התוכנית להיום", "The plan for today"); scheduler.localNow().toLocalDate().plusDays(1) -> LocalizedText("התוכנית למחר", "The plan for tomorrow"); else -> Say.date(plan.day).let { LocalizedText("התוכנית ל-${it.hebrew}", "The plan for ${it.english}") } }
        val list = plan.words()
        return Preparation.Ready(values + ("plan" to plan.hashCode().toDouble()), LocalizedText("${name.hebrew}:\n${list.hebrew}\nלהגדיר תזכורות לכל זה?", "${name.english}:\n${list.english}\nShall I set reminders for all of it?"))
    }
    private val none = rejected("אין תוכנית פתוחה, או שאין בה דבר כזה שאפשר להזיז. אומרים \"תתכנן לי את היום\".", "There is no open plan, or nothing like that in it that can be moved. Say \"plan my day\".")

    /** The plan that the user saw, and no other one. */
    private suspend fun remind(chosen: Arguments): ActionResult {
        val plan = plans.draft?.takeIf { it.hashCode().toDouble() == chosen.values["plan"] } ?: return failed("התוכנית השתנה בינתיים. צריך לבקש שוב.", "The plan has changed since. Ask again.")
        return when (val count = plans.remind(plan)) {
            0 -> done("אין מה להזכיר: הכול כבר עבר, או שיש לו תזכורת.", "Nothing to remind: all of it is over, or has a reminder.")
            1 -> done("הגדרתי תזכורת אחת.", "I set one reminder.")
            else -> done("הגדרתי $count תזכורות.", "I set $count reminders.")
        }
    }

    override val actions: List<UltronAction> = listOf(
        action("day_plan", "תכנון היום", "Builds a timed plan for a day from the calendar, tasks, reminders and what the user says, and offers to set the reminders", text("wishes", "מה צריך לעשות", "Everything the user said they need to do, in their own words, with how long", required = false), text("day", "איזה יום", "today or tomorrow", required = false), unlock = true, confirm = true, prepare = prepare@{ arguments ->
            if (!settings.current().dayPlans) return@prepare off("תכנון היום כבוי.", "Planning the day is off.")
            val day = day(arguments.textOrNull("day")) ?: return@prepare rejected("לא הבנתי איזה יום.", "I did not understand which day.")
            if (day < scheduler.localNow().toLocalDate()) return@prepare rejected("היום הזה כבר עבר.", "That day is over.")
            ask(plans.plan(arguments.textOrNull("wishes")?.let { DayPlans.wishes(it, scheduler.localNow(), day) }.orEmpty(), day), arguments.values)
        }) { remind(it) },
        action("day_plan_move", "הזזה בתוכנית היום", "Moves one item of the day plan that is being shown", item, text("time", "לאיזו שעה", "Such as: the evening, 17:00"), unlock = true, confirm = true, prepare = prepare@{ arguments ->
            val old = plans.draft ?: return@prepare none
            val words = arguments.text("time").lowercase()
            val at = PARTS.entries.find { (names, _) -> names.any { it in words } && words.none(Char::isDigit) }?.let { old.day.atTime(it.value, 0) } ?: saidTime(arguments.text("time"), scheduler.localNow())?.let { old.day.atTime(it.time.toLocalTime()) } ?: return@prepare rejected("לא הבנתי לאיזו שעה.", "I did not understand the time.")
            plans.move(arguments.text("item"), at)?.let { ask(it, arguments.values) } ?: none
        }) { remind(it) },
        action("day_plan_drop", "הורדה מתוכנית היום", "Takes one item out of the day plan that is being shown", item, unlock = true, confirm = true, prepare = { arguments -> plans.drop(arguments.text("item"))?.let { ask(it, arguments.values) } ?: none }) { remind(it) },
        action("day_plan_calendar", "תוכנית היום ליומן", "Adds the new items of the day plan to the calendar", permissions = setOf(AppPermission.CALENDAR), unlock = true, confirm = true, prepare = { arguments ->
            val free = plans.draft?.free.orEmpty()
            val busy = free.flatMap { one -> clashes?.at(one.start, one.minutes.toLong()).orEmpty() }.distinctBy { it.id }
            val warn = if (busy.isEmpty()) LocalizedText("", "") else app.ultron.assistant.core.calendar.Clashes.said(busy).let { LocalizedText("${it.hebrew} ", "${it.english} ") }
            if (free.isEmpty()) none else Preparation.Ready(arguments.values + ("plan" to plans.draft.hashCode().toDouble()), LocalizedText(warn.hebrew + "להוסיף ליומן: ${free.joinToString(", ") { "${it.name} ב-${Say.time(it.start)}" }}?", warn.english + "Add to the calendar: ${free.joinToString(", ") { "${it.name} at ${Say.time(it.start)}" }}?"))
        }) { chosen ->
            val plan = plans.draft?.takeIf { it.hashCode().toDouble() == chosen.values["plan"] } ?: return@action failed("התוכנית השתנתה בינתיים.", "The plan has changed since.")
            val count = plans.toCalendar(plan)
            if (count == 0) failed("היומן לא קיבל את זה.", "The calendar did not accept it.") else done("הוספתי ליומן: $count.", "Added to the calendar: $count.")
        },
    )
    private companion object { val PARTS = mapOf(listOf("evening", "ערב") to 18, listOf("afternoon", "אחר הצהריים", "אחרי הצהריים", "אחהצ") to 15, listOf("noon", "צהריים", "צהרים") to 12, listOf("morning", "בוקר") to 8, listOf("night", "לילה") to 21) }
}

/** Questions about calls and messages that already were. The answers stay on the phone. */
class PastActions @Inject constructor(private val calls: CallHistory, private val messages: ChatMessageDao, private val calendar: CalendarBox, private val scheduler: Scheduler, private val settings: SettingsStore, private val device: DeviceState) : ActionGroup {
    private val log = setOf(AppPermission.CALL_LOG)
    private val who = text("contact", "מי", "The name of the person")
    private suspend fun ready(arguments: Arguments): Preparation = if (settings.current().phoneHistory) Preparation.Ready(arguments.values) else off("שאלות על היסטוריית הטלפון כבויות.", "Questions about the phone's history are off.")
    private fun moment(millis: Long) = Say.moment(LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()), scheduler.localNow().toLocalDate()).let { if (LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).toLocalDate() == scheduler.localNow().toLocalDate().minusDays(1)) LocalizedText("אתמול ב-${it.hebrew.substringAfterLast("ב-")}", "yesterday at ${it.english.substringAfterLast("at ")}") else it }
    private fun private(hebrew: String, english: String) = ActionResult.Done(LocalizedText(hebrew, english), isPrivate = true)
    private fun of(name: String, all: List<PastCall>): List<PastCall> { val names = all.mapNotNull { it.name }.distinct(); val fit = NameMatcher.find(name, names) { listOf(it) }.toSet(); return all.filter { it.name in fit } }
    private fun PastCall.shown() = name ?: number.ifBlank { "?" }
    private val unknown = failed("לא מצאתי שיחה כזו ברשימת השיחות של הטלפון.", "I found no such call in the phone's list.")
    private fun LocalDateTime.millis() = toMillis()

    override val actions: List<UltronAction> = listOf(
        action("history_last_call", "השיחה האחרונה עם מישהו", "When the last call with a person was", who, text("direction", "מי התקשר", "One of: out when the user called, in when the person called, any", required = false), permissions = log, unlock = true, prepare = ::ready) { chosen ->
            val found = of(chosen.text("contact"), calls.since(0)); val way = chosen.textOrNull("direction")
            val call = found.firstOrNull { when (way) { "out" -> it.kind == CallKind.OUT; "in" -> it.kind != CallKind.OUT; else -> true } } ?: return@action unknown
            val at = moment(call.at); val name = call.shown()
            val long = if (call.seconds > 0) Say.duration(if (call.seconds >= 60) call.seconds / 60 * 60 else call.seconds) else null
            when (call.kind) {
                CallKind.OUT -> private("התקשרת אל $name ${at.hebrew}" + (long?.let { ", ודיברתם ${it.hebrew}." } ?: ". לא הייתה תשובה."), "You called $name ${at.english}" + (long?.let { ", and talked for ${it.english}." } ?: ". There was no answer."))
                CallKind.IN -> private("השיחה מ-$name הייתה ${at.hebrew}" + long?.let { ", במשך ${it.hebrew}." }.orEmpty().ifEmpty { "." }, "$name called ${at.english}" + long?.let { ", for ${it.english}." }.orEmpty().ifEmpty { "." })
                CallKind.MISSED -> private("הייתה שיחה מ-$name ${at.hebrew}, בלי מענה.", "$name called ${at.english}, and it was not answered.")
            }
        },
        action("history_count", "כמה פעמים התקשרו", "How many times a person called, on one day", who, text("day", "איזה יום", "today when left out", required = false), permissions = log, unlock = true, prepare = ::ready) { chosen ->
            val now = scheduler.localNow(); val day = chosen.textOrNull("day")?.let { TalkActions.dayOf(it, now.toLocalDate()) ?: return@action failed("לא הבנתי את היום.", "I did not understand the day.") } ?: now.toLocalDate()
            val from = day.atStartOfDay().millis(); val to = day.plusDays(1).atStartOfDay().millis()
            val all = of(chosen.text("contact"), calls.since(from)).filter { it.at < to }; val came = all.count { it.kind != CallKind.OUT }; val missed = all.count { it.kind == CallKind.MISSED }; val made = all.size - came
            val name = all.firstOrNull()?.shown() ?: chosen.text("contact")
            private("שיחות מ-$name: $came, מתוכן בלי מענה: $missed. שיחות אל $name: $made.", "Calls from $name: $came, not answered: $missed. Calls to $name: $made.")
        },
        action("history_callers", "מי התקשר", "Who called today, or while an event of the calendar was going on", text("event", "בזמן מה", "A word from the name of the event, or meeting for the last one. Leave out for the whole day", required = false), permissions = log, unlock = true, prepare = ::ready) { chosen ->
            val now = scheduler.localNow(); var from = now.toLocalDate().atStartOfDay(); var to = now; var title: String? = null
            chosen.textOrNull("event")?.let { word ->
                if (!device.isGranted(AppPermission.CALENDAR)) return@action failed("כדי לדעת מתי זה היה צריך הרשאה ליומן: הגדרות > הרשאות.", "To know when that was I need the calendar permission: Settings > Permissions.")
                val past = calendar.between(now.minusDays(2), now).filter { !it.allDay && it.start < now }.sortedByDescending { it.start }
                val event = past.firstOrNull { it.title.contains(word, true) } ?: past.firstOrNull().takeIf { ANY.containsMatchIn(word) } ?: return@action failed("לא מצאתי ביומן אירוע כזה בזמן האחרון.", "I found no such event in the calendar lately.")
                from = event.start; to = minOf(event.end, now); title = event.title
            }
            val found = calls.since(from.millis()).filter { it.at <= to.millis() && it.kind != CallKind.OUT }
            val during = title?.let { LocalizedText("בזמן \"$it\"", "during \"$it\"") } ?: LocalizedText("היום", "today")
            if (found.isEmpty()) return@action private("אף אחד לא התקשר ${during.hebrew}.", "Nobody called ${during.english}.")
            val lines = found.groupBy { it.shown() }.entries.take(10)
            private("השיחות ${during.hebrew}:\n" + lines.joinToString("\n") { (name, all) -> "• $name, ${moment(all.first().at).hebrew}" + if (all.size > 1) " (${all.size} פעמים)" else "" }, "Calls ${during.english}:\n" + lines.joinToString("\n") { (name, all) -> "• $name, ${moment(all.first().at).english}" + if (all.size > 1) " (${all.size} times)" else "" })
        },
        action("history_message", "ההודעה האחרונה ממישהו", "When a person last wrote, from the notifications that Ultron saw", who, unlock = true, prepare = ::ready) { chosen ->
            val chats = messages.chats().first(); val fit = NameMatcher.find(chosen.text("contact"), chats) { listOf(it.person) }
            val last = fit.mapNotNull { chat -> messages.chat(chat.app, chat.person).first().lastOrNull { it.incoming } }.maxByOrNull { it.time } ?: return@action failed("לא ראיתי הודעה כזו. אני יודע רק על הודעות שהגיעו כהתראות.", "I saw no such message. I know only about messages that arrived as notifications.")
            moment(last.time).let { private("${last.person}, ${it.hebrew}. אני יודע רק על הודעות שהגיעו כהתראות.", "${last.person}, ${it.english}. I know only about messages that arrived as notifications.") }
        },
    )
    private companion object { val ANY = Regex("meeting|event|פגישה|ישיבה|אירוע", RegexOption.IGNORE_CASE) }
}

/** The buttons of a call that is going on. An app that is not the phone app may only press them. */
class InCallActions @Inject constructor(@param:ApplicationContext private val context: Context, private val phone: CallPhone, private val settings: SettingsStore, private val contacts: Contacts, private val names: SaidNames) : ActionGroup {
    private val on = flag("on", "להפעיל", "true to turn it on")
    private val touch = setOf(AppPermission.ACCESSIBILITY)
    private suspend fun ready(arguments: Arguments): Preparation = when {
        !settings.current().callControls -> off("השליטה בשיחה כבויה.", "Controlling a call is off.")
        !phone.active() -> rejected("אין עכשיו שיחה.", "There is no call now.")
        else -> Preparation.Ready(arguments.values)
    }
    private suspend fun press(button: CallButton, on: Boolean, yes: LocalizedText) = when (phone.press(button, on)) {
        Pressed.DONE -> ActionResult.Done(yes)
        Pressed.ALREADY -> done("זה כבר ככה.", "It already is.")
        Pressed.UNSURE -> failed("אני לא רואה בוודאות שזה פועל, אז לא לחצתי. הכפתור על המסך.", "I cannot see for sure that it is on, so I did not press. The button is on the screen.")
        Pressed.NOT_FOUND -> failed("לא מצאתי את הכפתור במסך השיחה, אז לא לחצתי על כלום.", "I did not find that button on the call screen, so I pressed nothing.")
    }

    override val actions: List<UltronAction> = listOf(
        action("call_speaker", "רמקול בשיחה", "Turns the speaker of the call that is going on on or off", on, permissions = touch, prepare = ::ready) { press(CallButton.SPEAKER, it.flag("on"), if (it.flag("on")) LocalizedText("הרמקול פועל.", "The speaker is on.") else LocalizedText("הרמקול כבוי.", "The speaker is off.")) },
        action("call_mute", "השתקה בשיחה", "Mutes the user in the call that is going on, or unmutes", on, permissions = touch, prepare = ::ready) { press(CallButton.MUTE, it.flag("on"), if (it.flag("on")) LocalizedText("השתקתי אותך.", "You are muted.") else LocalizedText("שומעים אותך.", "They can hear you.")) },
        action("call_hold", "שיחה בהמתנה", "Puts the call on hold, or goes on with it", on, permissions = touch, prepare = ::ready) { press(CallButton.HOLD, it.flag("on"), if (it.flag("on")) LocalizedText("השיחה בהמתנה.", "The call is on hold.") else LocalizedText("ממשיכים.", "Going on.")) },
        action("call_add", "צירוף לשיחה", "Calls another person during a call. The first call waits, and the user joins them with the phone's own button", text("contact", "את מי", "The name of the person"), permissions = setOf(AppPermission.PHONE, AppPermission.CONTACTS), unlock = true, confirm = true, prepare = prepare@{ arguments ->
            (ready(arguments) as? Preparation.Rejected)?.let { return@prepare it }
            val found = contacts.find(arguments.text("contact"))
            fun values(name: String, number: String) = mapOf<String, Any>("contact" to name, "number" to number)
            fun question(name: String) = LocalizedText("להתקשר גם אל $name? השיחה עכשיו תחכה.", "Call $name too? The call now will wait.")
            when (found.size) {
                0 -> rejected("לא מצאתי את זה באנשי הקשר.", "I did not find that in the contacts.")
                1 -> Preparation.Ready(values(found[0].name, found[0].number), question(found[0].name))
                else -> Preparation.Choose(LocalizedText("את מי לצרף?", "Who should be added?"), found.take(6).map { Choice("${it.name} · ${it.type} · ${it.number}", values(it.name, it.number)) })
            }
        }) { chosen ->
            if (!phone.active()) return@action failed("השיחה כבר נגמרה.", "The call is already over.")
            if (!context.launch(android.content.Intent(android.content.Intent.ACTION_CALL, android.net.Uri.fromParts("tel", chosen.text("number"), null)))) failed("הטלפון לא נתן להתקשר.", "The phone did not let me call.")
            else done("מתקשר אל ${chosen.text("contact")}. אחרי שעונים, לוחצים במסך השיחה על מיזוג.", "Calling ${chosen.text("contact")}. After they answer, press Merge on the call screen.")
        },
        action("name_say", "איך אומרים שם", "Teaches Ultron how to say a person's name. Said back before it is saved", text("name", "השם", "The name of the person"), text("said", "ככה", "The name, spelled the way it sounds"), confirm = true, prepare = prepare@{ arguments ->
            if (!settings.current().sayNames) return@prepare off("ללמד אותי שמות זה כבוי.", "Teaching me names is off.")
            // The question itself plays it, because the name in it is already written the new way.
            Preparation.Ready(arguments.values, LocalizedText("ככה: ${arguments.text("said")}. לשמור?", "Like this: ${arguments.text("said")}. Save it?"))
        }) { chosen ->
            val said = chosen.text("name")
            val known = runCatching { contacts.find(said) }.getOrDefault(emptyList()).map { it.name }.distinct().singleOrNull()
            names.save(known ?: said, chosen.text("said"), listOfNotNull(said, known?.substringBefore(' ')))
            done("שמרתי. ככה אגיד את השם מעכשיו.", "Saved. That is how I will say the name from now on.")
        },
    )
}
