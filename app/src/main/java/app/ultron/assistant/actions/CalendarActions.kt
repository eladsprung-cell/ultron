package app.ultron.assistant.actions

import app.ultron.assistant.core.action.flag
import java.time.LocalDate
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.calendar.wholeDay
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.info.InfoTexts
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.speech.Say
import java.time.LocalDateTime
import javax.inject.Inject

/** The phone's calendar. Changing and deleting always ask first, and name the exact event. */
class CalendarActions @Inject constructor(private val box: CalendarBox, private val scheduler: Scheduler, private val texts: InfoTexts, private val clashes: app.ultron.assistant.core.calendar.Clashes? = null) : ActionGroup {
    private val needed = setOf(AppPermission.CALENDAR)
    private val id = number("id", "מזהה", "Filled in by Ultron", required = false)
    private val refused = failed("היומן לא קיבל את השינוי.", "The calendar did not accept the change.")
    private fun time(words: String): LocalDateTime? = saidTime(words, scheduler.localNow())?.time
    private fun moment(time: LocalDateTime) = Say.moment(time, scheduler.localNow().toLocalDate())

    /** Finds one coming event by a word of its name. */
    private suspend fun find(arguments: Arguments, question: (CalendarEvent) -> LocalizedText): Preparation {
        val now = scheduler.localNow()
        val wanted = arguments.numberOrNull("id")?.toLong()
        val name = arguments.text("event")
        val coming = box.between(now, now.plusDays(90))
        val matching = coming.filter { if (wanted != null) it.id == wanted else it.title.contains(name, ignoreCase = true) }
            .ifEmpty { if (wanted == null) byTime(name, coming, now) else emptyList() }
            // "My meeting with Dan" and "הפגישה עם דני" are called after the person.
            .ifEmpty { WITH.replace(name, "").takeIf { wanted == null && it != name && it.isNotBlank() }?.let { bare -> coming.filter { it.title.contains(bare, ignoreCase = true) }.ifEmpty { byTime(bare, coming, now) } }.orEmpty() }.distinctBy { it.id }
        // A pick from the list runs at once, so only events that may be changed are offered.
        val found = if (matching.size > 1) matching.filter { !it.repeats && it.canChange }.ifEmpty { listOf(matching.first()) } else matching
        val event = found.singleOrNull() ?: return if (found.isEmpty()) rejected("לא מצאתי ביומן אירוע כזה ב-90 הימים הקרובים.", "I found no such event in the next 90 days.")
        else Preparation.Choose(LocalizedText("איזה אירוע?", "Which event?"), found.take(5).map { one ->
            val at = moment(one.start)
            Choice(LocalizedText("${one.title}, ${at.hebrew}", "${one.title}, ${at.english}"), arguments.values + ("id" to one.id.toDouble()))
        })
        if (event.repeats) return rejected("זה אירוע שחוזר על עצמו. משנים אותו באפליקציית היומן, כדי לא לשנות את כולם בטעות.", "This event repeats. Change it in the calendar app, so that not all of them change by mistake.")
        if (!event.canChange) return rejected("היומן הזה לקריאה בלבד.", "This calendar is read-only.")
        return Preparation.Ready(arguments.values + ("id" to event.id.toDouble()), question(event))
    }

    /** Something else is there at that time: add it anyway, take the next free time, or cancel. Choosing is the yes. */
    private suspend fun clash(plain: Preparation.Ready, at: LocalDateTime, minutes: Long, title: String, except: Long?): Preparation {
        val found = clashes?.at(at, minutes, except).orEmpty().ifEmpty { return plain }
        val said = app.ultron.assistant.core.calendar.Clashes.said(found); val free = clashes?.free(at, minutes, except)
        fun option(time: LocalDateTime, hebrew: String, english: String) = moment(time).let { Choice(LocalizedText("$hebrew, ${it.hebrew}", "$english, ${it.english}"), plain.arguments + ("time" to time.withNano(0).toString())) }
        return Preparation.Choose(
            LocalizedText("${said.hebrew} מה לעשות עם \"$title\"?", "${said.english} What should I do with \"$title\"?"),
            listOfNotNull(option(at, "בכל זאת", "Anyway"), free?.let { option(it, "בזמן הפנוי הבא", "At the next free time") }),
        )
    }

    private val WITH = Regex("""^(?:with|about|of|at|on|של|עם|על)\s+|['’]s$""", RegexOption.IGNORE_CASE)

    private val COMMON = setOf("the", "with", "and", "for", "meeting", "appointment", "event", "פגישה", "אירוע", "ישיבה", "תור", "של", "עם")

    /** "My next meeting", "my 3 pm meeting" and "tomorrow's meeting": no title, but a time. */
    private fun byTime(said: String, coming: List<CalendarEvent>, now: LocalDateTime): List<CalendarEvent> {
        val events = coming.filter { !it.allDay && it.start > now }.sortedBy { it.start }
        if (said == "next") return events.take(1)
        val at = saidTime(said, now) ?: return emptyList()
        if (at.onlyDay) return events.filter { it.start.toLocalDate() == at.time.toLocalDate() }
        // "At 3" is three in the afternoon or at night, whichever is in the calendar within a day.
        return events.filter { it.start == at.time || it.start < now.plusDays(1) && it.start.minute == at.time.minute && it.start.hour % 12 == at.time.hour % 12 }
    }

    /** When an event is: its start, its end if a length was said, and only days for whole days. */
    private fun span(at: LocalDateTime, wholeDay: Boolean, arguments: Arguments): LocalizedText {
        val on = moment(at); val long = arguments.numberOrNull("minutes")?.toLong()
        if (!wholeDay) return long?.let { Say.time(at.plusMinutes(it)) }?.let { end -> LocalizedText("${on.hebrew} עד $end", "${on.english} until $end") } ?: on
        fun day(time: LocalDateTime) = moment(time).let { LocalizedText(it.hebrew.substringBefore(" ב-"), it.english.substringBefore(" at ")) }
        val first = day(at); val days = (long ?: 0) / 1440
        if (days < 2) return LocalizedText("${first.hebrew}, כל היום", "${first.english}, all day")
        return day(at.plusDays(days - 1)).let { last -> LocalizedText("${first.hebrew} עד ${last.hebrew}", "${first.english} until ${last.english}") }
    }

    private suspend fun chosen(arguments: Arguments): CalendarEvent? {
        val now = scheduler.localNow()
        return box.between(now, now.plusDays(90)).find { it.id == arguments.number("id").toLong() && !it.repeats && it.canChange }
    }

    private val gone = failed("האירוע כבר לא ביומן.", "The event is no longer in the calendar.")
    private val event = text("event", "שם האירוע", "A word from the name of the event")

    override val actions = listOf(
        action("calendar_read", "מה ביומן", "Reads the events of a day", text("day", "יום", "For example today, tomorrow, Sunday, weekend, or week for the coming 7 days", required = false), permissions = needed, unlock = true) { arguments ->
            val now = scheduler.localNow()
            val asked = arguments.textOrNull("day")?.trim()?.lowercase()
            if (asked in NEXT_WEEK) {
                // The week starts on Sunday.
                val sunday = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SUNDAY)).atStartOfDay()
                val coming = box.between(sunday, sunday.plusDays(7)).sortedBy { it.start }
                if (coming.isEmpty()) return@action done("אין אירועים בשבוע הבא.", "There are no events next week.")
                val days = coming.groupBy { maxOf(it.start.toLocalDate(), sunday.toLocalDate()) }.toSortedMap().map { (date, events) ->
                    val name = moment(date.atTime(12, 0)).let { LocalizedText(it.hebrew.substringBefore(" ב-"), it.english.substringBefore(" at ")) }
                    LocalizedText("${name.hebrew}:\n" + events.joinToString("\n") { "• ${texts.event(it).hebrew}" }, "${name.english}:\n" + events.joinToString("\n") { "• ${texts.event(it).english}" })
                }
                return@action ActionResult.Done(LocalizedText(days.joinToString("\n") { it.hebrew }, days.joinToString("\n") { it.english }), isPrivate = true)
            }
            if (asked in WEEK || asked == "weekend") {
                val today = now.toLocalDate(); val weekend = asked == "weekend"
                // Friday and Saturday. On Saturday, what is left of it.
                val friday = if (today.dayOfWeek == java.time.DayOfWeek.SATURDAY) today.minusDays(1) else today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.FRIDAY))
                val coming = (if (weekend) box.between(maxOf(now, friday.atStartOfDay()), friday.plusDays(2).atStartOfDay()) else box.between(now, today.plusDays(7).atStartOfDay())).sortedBy { it.start }
                if (coming.isEmpty()) return@action if (weekend) done("אין אירועים בסוף השבוע.", "There are no events on the weekend.") else done("אין אירועים ב-7 הימים הקרובים.", "There are no events in the next 7 days.")
                val days = coming.groupBy { maxOf(it.start.toLocalDate(), now.toLocalDate()) }.toSortedMap().map { (date, events) ->
                    val name = moment(date.atTime(12, 0)).let { LocalizedText(it.hebrew.substringBefore(" ב-"), it.english.substringBefore(" at ")) }
                    LocalizedText("${name.hebrew}:\n" + events.joinToString("\n") { "• ${texts.event(it).hebrew}" }, "${name.english}:\n" + events.joinToString("\n") { "• ${texts.event(it).english}" })
                }
                return@action ActionResult.Done(LocalizedText(days.joinToString("\n") { it.hebrew }, days.joinToString("\n") { it.english }), isPrivate = true)
            }
            val day = arguments.textOrNull("day")?.let { time(it) ?: return@action failed("לא הבנתי את היום.", "I did not understand the day.") }?.toLocalDate() ?: now.toLocalDate()
            val (from, to) = day.wholeDay()
            val events = box.between(if (day == now.toLocalDate()) now else from, to)
            val name = moment(from.withHour(12)).let { LocalizedText(it.hebrew.substringBefore(" ב-"), it.english.substringBefore(" at ")) }
            if (events.isEmpty()) return@action ActionResult.Done(LocalizedText("${name.hebrew}: אין אירועים.", "${name.english}: no events."), isPrivate = true)
            ActionResult.Done(LocalizedText("${name.hebrew}:\n" + events.joinToString("\n") { "• ${texts.event(it).hebrew}" }, "${name.english}:\n" + events.joinToString("\n") { "• ${texts.event(it).english}" }), isPrivate = true)
        },
        action("calendar_next", "האירוע הבא", "The next event in the calendar", permissions = needed, unlock = true) {
            val now = scheduler.localNow()
            val next = box.between(now, now.plusDays(60)).filter { !it.allDay && it.start > now }.minByOrNull { it.start } ?: return@action done("אין אירועים ב-60 הימים הקרובים.", "There are no events in the next 60 days.")
            moment(next.start).let { ActionResult.Done(LocalizedText("${next.title}, ${it.hebrew}.", "${next.title}, ${it.english}."), isPrivate = true) }
        },
        action(
            "event_alert", "תזכורת או שעון לפני אירוע", "Sets a reminder or an alarm some time before an event of the calendar",
            number("seconds", "כמה שניות לפני", "How many seconds before the event starts"), text("event", "שם האירוע", "A word from its name or its time, such as tomorrow. Leave out for the next event", required = false),
            text("kind", "סוג", "reminder or alarm", required = false), text("note", "מה להזכיר", "What to remind of, when it is not the event itself", required = false), text("start", "שעת ההתחלה", "Filled in by Ultron", required = false),
            permissions = needed + AppPermission.EXACT_ALARMS, unlock = true,
            prepare = prepare@{ arguments ->
                val now = scheduler.localNow()
                val name = arguments.textOrNull("event") ?: "next"
                val coming = box.between(now, now.plusDays(90)).filter { !it.allDay && it.start > now }.sortedBy { it.start }
                val bare = WITH.replace(name, "")
                // The nearest one: "the gym" is this week's, not all of them.
                val found = coming.filter { it.title.contains(name, ignoreCase = true) }.ifEmpty { byTime(name, coming, now) }
                    .ifEmpty { if (bare.isBlank() || bare == name) emptyList() else coming.filter { it.title.contains(bare, ignoreCase = true) }.ifEmpty { byTime(bare, coming, now) } }
                    // "התור לרופא" is written "רופא שיניים" in the calendar.
                    .ifEmpty { val words = bare.lowercase().split(' ').flatMap { listOf(it, it.trimStart('ל', 'ב', 'ה')) }.filter { it.length > 2 && it !in COMMON }; coming.filter { event -> event.title.lowercase().split(' ').any { it in words } } }.firstOrNull()
                    ?: return@prepare if (name == "next") rejected("אין אירועים קרובים ביומן.", "There are no coming events in the calendar.")
                    else rejected("לא מצאתי \"$name\" ביומן ב-90 הימים הקרובים. אפשר לומר באיזו שעה להזכיר.", "I found no \"$name\" in the calendar in the next 90 days. You can say at what time to remind you.")
                Preparation.Ready(arguments.values + mapOf("event" to found.title, "start" to found.start.toString()))
            },
        ) { arguments ->
            val start = LocalDateTime.parse(arguments.text("start"))
            val title = arguments.text("event"); val alarm = arguments.textOrNull("kind") == "alarm"
            val planned = scheduler.plan(if (alarm) Kind.ALARM else Kind.REMINDER, start.minusSeconds(arguments.number("seconds").toLong()), label = arguments.textOrNull("note") ?: title)
            val at = moment(start)
            if (planned == null) return@action failed("האירוע מתחיל ${at.hebrew}, אז השעה הזו כבר עברה.", "The event starts ${at.english}, so that time has already passed.")
            val ring = moment(planned.time)
            val said = if (alarm) LocalizedText("השעון המעורר יצלצל ${ring.hebrew}. \"$title\" מתחיל ${at.hebrew}.", "The alarm will ring ${ring.english}. \"$title\" starts ${at.english}.")
            else LocalizedText("אזכיר ${ring.hebrew}. \"$title\" מתחיל ${at.hebrew}.", "I will remind you ${ring.english}. \"$title\" starts ${at.english}.")
            ActionResult.Done(said, isPrivate = true)
        },
        action("calendar_find", "מתי האירוע", "Finds when an event is", event, permissions = needed, unlock = true) { arguments ->
            val now = scheduler.localNow()
            val found = box.between(now, now.plusDays(365)).filter { it.title.contains(arguments.text("event"), ignoreCase = true) }.sortedBy { it.start }.take(3)
            if (found.isEmpty()) return@action ActionResult.NotUnderstood(LocalizedText("לא מצאתי ביומן אירוע כזה בשנה הקרובה.", "I found no such event in the coming year."))
            ActionResult.Done(LocalizedText(found.joinToString("\n") { "${it.title}: ${moment(it.start).hebrew}." }, found.joinToString("\n") { "${it.title}: ${moment(it.start).english}." }), isPrivate = true)
        },
        action("calendar_free", "האם אני פנוי", "Whether the user is free at a time, or what is on a whole day", text("time", "מתי", "For example tomorrow at 17:00"), flag("gaps", "רק הזמנים הפנויים", "True to hear the free hours of the day", required = false), permissions = needed, unlock = true) { arguments ->
            val said = saidTime(arguments.text("time"), scheduler.localNow()) ?: return@action failed("לא הבנתי מתי.", "I did not understand when.")
            val (from, to) = if (said.onlyDay) said.time.toLocalDate().wholeDay() else said.time to said.time.plusHours(1)
            val busy = box.between(from, to).filter { !it.allDay && it.start < to && it.end > from }.sortedBy { it.start }
            if (busy.isEmpty()) return@action done("כן, אין שום דבר ביומן.", "Yes, the calendar is empty then.")
            if (arguments.textOrNull("gaps") == "true") {
                val free = gaps(busy.map { it.start to it.end }, maxOf(from, scheduler.localNow().withSecond(0).withNano(0)), said.time.toLocalDate())
                if (free.isEmpty()) return@action done("אין זמן פנוי של חצי שעה בין 8:00 ל-22:00.", "There is no free half hour between 8:00 and 22:00.")
                val hours = free.joinToString(", ") { (start, end) -> "${start.toLocalTime()}-${end.toLocalTime()}" }
                return@action ActionResult.Done(LocalizedText("זמנים פנויים לפי היומן: $hours.", "Free by the calendar: $hours."), isPrivate = true)
            }
            ActionResult.Done(LocalizedText("יש ביומן:\n" + busy.joinToString("\n") { "• ${texts.event(it).hebrew}" }, "In the calendar:\n" + busy.joinToString("\n") { "• ${texts.event(it).english}" }), isPrivate = true)
        },
        action(
            "calendar_add", "הוספה ליומן", "Adds an event to the calendar", text("title", "שם", "The name of the event"), text("time", "מתי", "For example tomorrow at 17:00. Without an hour it lasts the whole day"),
            number("minutes", "משך בדקות", "How long. 60 when left out", required = false), permissions = needed, unlock = true, confirm = true,
            prepare = { arguments ->
                val found = saidTime(arguments.text("time"), scheduler.localNow())
                if (found == null) rejected("לא הבנתי מתי.", "I did not understand when.") else {
                    val at = found.time
                    val said = span(at, found.onlyDay, arguments)
                    // The exact time is kept, so a yes a moment later means the same minute.
                    val plain = Preparation.Ready(arguments.values + ("time" to (if (found.onlyDay) at.toLocalDate() else at.withNano(0)).toString()), LocalizedText("להוסיף ליומן \"${arguments.text("title")}\", ${said.hebrew}?", "Add \"${arguments.text("title")}\" to the calendar, ${said.english}?"), clear = arguments.values["stated"] != true)
                    if (found.onlyDay) plain else clash(plain, at.withNano(0), arguments.numberOrNull("minutes")?.toLong() ?: 60, arguments.text("title"), null)
                }
            },
        ) { arguments ->
            val (at, whole) = saidTime(arguments.text("time"), scheduler.localNow()) ?: return@action failed("לא הבנתי מתי.", "I did not understand when.")
            val said = span(at, whole, arguments)
            if (box.add(arguments.text("title"), at, arguments.numberOrNull("minutes")?.toInt() ?: if (whole) 1440 else 60, whole)) ActionResult.Done(LocalizedText("הוספתי ליומן: ${arguments.text("title")}, ${said.hebrew}.", "Added to the calendar: ${arguments.text("title")}, ${said.english}."), at = at)
            else failed("לא מצאתי יומן שאפשר לכתוב בו. צריך חשבון עם יומן בטלפון.", "I found no calendar I can write to. The phone needs an account with a calendar.")
        },
        action(
            "calendar_move", "הזזת אירוע", "Moves an event to another time", event, text("time", "לאיזו שעה", "The new day and time"), id, permissions = needed, unlock = true, confirm = true,
            prepare = prepare@{ arguments ->
                // An hour alone keeps the day of the event.
                val hour = HOUR.matchEntire(arguments.text("time").trim())?.let { runCatching { java.time.LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.getOrNull() }
                val events = if (hour == null) null else find(arguments) { LocalizedText("", "") }
                if (hour != null && events is Preparation.Choose) return@prepare Preparation.Choose(events.question, events.options.mapNotNull { option ->
                    val on = chosen(Arguments(option.arguments)) ?: return@mapNotNull null
                    Choice(LocalizedText("${option.label.hebrew}, ל-${Say.time(on.start.toLocalDate().atTime(hour))}", "${option.label.english}, to ${Say.time(on.start.toLocalDate().atTime(hour))}"), option.arguments + ("time" to on.start.toLocalDate().atTime(hour).toString()))
                })
                val own = (events as? Preparation.Ready)?.let { ready -> chosen(Arguments(ready.arguments)) }?.takeIf { !it.allDay }
                val at = own?.start?.toLocalDate()?.atTime(hour) ?: time(arguments.text("time"))?.withNano(0)
                // The exact time is kept, so a yes a moment later moves it to the time in the question.
                if (at == null) rejected("לא הבנתי לאיזו שעה.", "I did not understand the new time.") else {
                    val plain = find(Arguments(arguments.values + ("time" to at.toString()))) { LocalizedText("להזיז את \"${it.title}\" מ${moment(it.start).hebrew} ל${moment(at).hebrew}?", "Move \"${it.title}\" from ${moment(it.start).english} to ${moment(at).english}?") }
                    val one = if (plain is Preparation.Ready) chosen(Arguments(plain.arguments)) else null
                    if (one == null || one.allDay) plain else clash(plain as Preparation.Ready, at, java.time.Duration.between(one.start, one.end).toMinutes(), one.title, one.id)
                }
            },
        ) { arguments -> val it = chosen(arguments) ?: return@action gone; val at = time(arguments.text("time"))!!; if (box.move(it, at)) moment(at).let { said -> ActionResult.Done(LocalizedText("הזזתי: ${it.title}, ${said.hebrew}.", "Moved: ${it.title}, ${said.english}."), at = at) } else refused },
        action(
            "calendar_rename", "שינוי שם של אירוע", "Changes the name of an event", event, text("title", "שם חדש", "The new name"), id, permissions = needed, unlock = true, confirm = true,
            prepare = { arguments -> find(arguments) { LocalizedText("לשנות את השם של \"${it.title}\" ל\"${arguments.text("title")}\"?", "Rename \"${it.title}\" to \"${arguments.text("title")}\"?") } },
        ) { arguments -> val it = chosen(arguments) ?: return@action gone; if (box.rename(it, arguments.text("title"))) done("שיניתי.", "Renamed.") else refused },
        action(
            "calendar_delete", "מחיקת אירוע", "Deletes an event from the calendar", event, id, permissions = needed, unlock = true, confirm = true,
            prepare = { arguments -> find(arguments) { LocalizedText("למחוק את \"${it.title}\", ${moment(it.start).hebrew}?", "Delete \"${it.title}\", ${moment(it.start).english}?") } },
        ) { arguments -> val it = chosen(arguments) ?: return@action gone; if (box.delete(it)) done("מחקתי.", "Deleted.") else refused },
    )

    private companion object { val NEXT_WEEK = setOf("next week", "שבוע הבא", "השבוע הבא", "בשבוע הבא"); val HOUR = Regex("""^(\d{1,2}):(\d{2})$""") }
}

/** The free times of at least half an hour between 8:00 and 22:00, from [from] on. */
internal fun gaps(busy: List<Pair<LocalDateTime, LocalDateTime>>, from: LocalDateTime, day: LocalDate): List<Pair<LocalDateTime, LocalDateTime>> {
    val last = day.atTime(22, 0)
    var free = maxOf(day.atTime(8, 0), from)
    return buildList {
        for ((start, end) in busy.sortedBy { it.first }) {
            if (minOf(start, last) >= free.plusMinutes(30)) add(free to minOf(start, last))
            free = maxOf(free, end)
        }
        if (last >= free.plusMinutes(30)) add(free to last)
    }
}
