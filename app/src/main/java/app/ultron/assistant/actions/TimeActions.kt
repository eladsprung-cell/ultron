package app.ultron.assistant.actions

import app.ultron.assistant.core.schedule.skips
import android.content.Context
import app.ultron.assistant.core.command.saidTime
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.Choice
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.schedule.RingService
import app.ultron.assistant.core.schedule.Ringing
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.schedule.Stopwatch
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import javax.inject.Inject

private val EXACT = setOf(AppPermission.EXACT_ALARMS)
private val days = text("days", "ימים קבועים", "Days it repeats, such as SUNDAY,MONDAY. Leave out for one time", required = false)

private fun Arguments.days(): Set<DayOfWeek> =
    textOrNull("days").orEmpty().uppercase().split(',').mapNotNull { name -> DayOfWeek.entries.find { it.name == name.trim() } }.toSet()

private fun Arguments.time(name: String = "time"): LocalDateTime? = textOrNull(name)?.let {
    try {
        LocalDateTime.parse(it)
    } catch (_: DateTimeParseException) {
        null
    }
}

class TimerActions @Inject constructor(private val scheduler: Scheduler, private val now: Now) : ActionGroup {
    private val name = text("name", "שם הטיימר", "The timer's name, if it has one", required = false)
    private val None = LocalizedText("אין טיימר פועל.", "No timer is running.")

    private fun Scheduled.said(): LocalizedText {
        val length = Say.duration(seconds)
        return if (label.isBlank()) length else LocalizedText("$label, ${length.hebrew}", "$label, ${length.english}")
    }

    /** Finds which timer is meant. With one timer there is no need for a name. */
    private suspend fun choose(arguments: Arguments): Preparation {
        val timers = scheduler.timers()
        val wanted = arguments.textOrNull("name")
        val found = if (wanted == null) timers else NameMatcher.find(wanted, timers) { listOf(it.label) }
        fun values(timer: Scheduled) = arguments + ("id" to timer.id)
        return when {
            timers.isEmpty() -> Preparation.Rejected(None)
            found.isEmpty() -> rejected("אין טיימר בשם $wanted.", "There is no timer called $wanted.")
            found.size == 1 -> Preparation.Ready(values(found[0]))
            else -> Preparation.Choose(LocalizedText("איזה טיימר?", "Which timer?"), found.map { Choice(it.said(), values(it)) })
        }
    }

    private suspend fun Arguments.timer() = scheduler.find((values.getValue("id") as Number).toLong())

    override val actions: List<UltronAction> = listOf(
        action("timer_start", "הפעלת טיימר", "Starts a timer. Several can run together", number("seconds", "שניות", "Length in seconds. Leave out if the user did not say it", required = false), name, permissions = EXACT) {
            // The next sentence, "ten minutes", is the answer: see FollowUps.
            val seconds = it.numberOrNull("seconds")?.toLong() ?: return@action done("לכמה זמן?", "For how long?")
            if (seconds !in 1..86_400L * 7) return@action failed("טיימר יכול להיות עד שבוע.", "A timer can be up to a week long.")
            val said = scheduler.startTimer(seconds, it.textOrNull("name").orEmpty()).said()
            done("טיימר: ${said.hebrew}.", "Timer: ${said.english}.")
        },
        action("timer_cancel", "ביטול טיימר", "Stops a timer", name, prepare = ::choose) {
            scheduler.delete((it.values.getValue("id") as Number).toLong())
            done("ביטלתי את הטיימר.", "The timer is cancelled.")
        },
        action("timer_cancel_all", "ביטול כל הטיימרים", "Stops all the timers") {
            scheduler.timers().forEach { timer -> scheduler.delete(timer.id) }
            done("אין יותר טיימרים.", "All timers are cancelled.")
        },
        action("timer_pause", "השהיית טיימר", "Pauses a timer", name, prepare = ::choose) {
            it.timer()?.let { timer -> scheduler.pause(timer) } ?: return@action ActionResult.Failed(None)
            done("הטיימר מושהה.", "The timer is paused.")
        },
        action("timer_resume", "המשך טיימר", "Continues a paused timer", name, prepare = ::choose) {
            it.timer()?.let { timer -> if (timer.pausedMillis != null) scheduler.resume(timer) } ?: return@action ActionResult.Failed(None)
            done("הטיימר ממשיך.", "The timer continues.")
        },
        action("timer_add", "הוספת זמן לטיימר", "Adds time to a timer, or takes from it", number("seconds", "שניות", "Seconds to add"), flag("less", "להוריד", "true to take away", required = false), name, prepare = ::choose) {
            val more = it.number("seconds").toLong()
            val timer = it.timer() ?: return@action ActionResult.Failed(None)
            if (it.flag("less")) {
                if (timer.remaining(now.millis()) <= more * 1_000) return@action failed("בטיימר נשאר פחות מזה.", "The timer has less than that left.")
                scheduler.addTime(timer, -more)
                return@action Say.duration(more).let { said -> done("הורדתי ${said.hebrew}.", "Took off ${said.english}.") }
            }
            scheduler.addTime(timer, more)
            Say.duration(more).let { said -> done("הוספתי ${said.hebrew}.", "Added ${said.english}.") }
        },
        action("timer_change", "שינוי הזמן של טיימר", "Changes how much time is left on a running timer", number("seconds", "שניות", "How much time should be left, in seconds"), name, prepare = ::choose) {
            val wanted = it.number("seconds").toLong()
            if (wanted !in 1..86_400L * 7) return@action failed("טיימר יכול להיות עד שבוע.", "A timer can be up to a week long.")
            val timer = it.timer() ?: return@action ActionResult.Failed(None)
            scheduler.addTime(timer, wanted - (timer.remaining(now.millis()) + 999) / 1_000)
            Say.duration(wanted).let { said -> done("שיניתי. נשארו ${said.hebrew}.", "Changed. ${said.english} left.") }
        },
        action("timer_restart", "טיימר מחדש", "Starts a running timer again from its full length", name, prepare = ::choose) {
            val timer = it.timer() ?: return@action ActionResult.Failed(None)
            scheduler.delete(timer.id)
            val said = scheduler.startTimer(timer.seconds, timer.label).said()
            done("התחלתי מחדש: ${said.hebrew}.", "Started again: ${said.english}.")
        },
        action("timer_status", "כמה זמן נשאר", "Tells how much time is left on the timers", name) {
            val all = scheduler.timers()
            // "How long until dinner" is no question about timers when none is set.
            if (all.isEmpty()) return@action if (it.textOrNull("name") != null) ActionResult.NotUnderstood(None) else ActionResult.Done(None)
            // Under another name than the timer has, all of them are told.
            val timers = it.textOrNull("name")?.let { said -> all.filter { timer -> timer.label.contains(said, ignoreCase = true) || timer.label.isNotBlank() && said.contains(timer.label, ignoreCase = true) } }?.ifEmpty { null } ?: all
            val left = timers.map { timer -> timer.label to Say.duration((timer.remaining(now.millis()) + 999) / 1_000) }
            done(
                "נשארו " + left.joinToString(". ") { (label, time) -> (if (label.isBlank()) "" else "$label: ") + time.hebrew } + ".",
                left.joinToString(". ") { (label, time) -> (if (label.isBlank()) "" else "$label: ") + time.english + " left" } + ".",
            )
        },
    )
}

class AlarmActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val scheduler: Scheduler,
    private val ringing: Ringing,
) : ActionGroup {
    private val time = text("time", "תאריך ושעה", "Local date and time, such as 2026-12-31T07:00")
    private val name = text("name", "שם", "A name, if the user gave one", required = false)

    private suspend fun alarms() = scheduler.allNow().filter { it.kind == Kind.ALARM && it.enabled }

    private fun Scheduled.said(): LocalizedText {
        val moment = Say.moment(time, scheduler.localNow().toLocalDate())
        val repeat = repeatDays
        val at = if (repeat.isEmpty()) moment else Say.days(repeat).let { LocalizedText("${it.hebrew} ב-${Say.time(time)}", "${it.english} at ${Say.time(time)}") }
        val full = if (skips(scheduler.localNow())) LocalizedText("${at.hebrew}, והפעם הבאה היא ${moment.hebrew}", "${at.english}, and the next time is ${moment.english}") else at
        return if (label.isBlank()) full else LocalizedText("$label, ${full.hebrew}", "$label, ${full.english}")
    }

    private suspend fun skip(alarms: List<Scheduled>): ActionResult {
        if (alarms.isEmpty()) return failed("אין שעון מעורר כזה.", "There is no such alarm.")
        val today = scheduler.localNow().toLocalDate()
        val told = alarms.map { alarm ->
            val left = Say.moment(alarm.time, today)
            val next = if (alarm.repeatDays.isEmpty()) null else scheduler.skip(alarm)
            if (next == null) scheduler.enable(alarm, false)
            val again = next?.let { Say.moment(it.time, today) }
            LocalizedText("השעון לא יצלצל ${left.hebrew}." + again?.let { " הוא יצלצל שוב ${it.hebrew}." }.orEmpty(), "The alarm will not ring ${left.english}." + again?.let { " It rings again ${it.english}." }.orEmpty())
        }
        return done(told.joinToString(" ") { it.hebrew }, told.joinToString(" ") { it.english })
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "alarm_set", "שעון מעורר", "Sets an alarm that rings until stopped", text("time", "תאריך ושעה", "Local date and time, such as 2026-12-31T07:00. Leave out if the user did not say it", required = false), days, name, permissions = EXACT,
            prepare = { arguments ->
                // "Turn on the alarm" can be one that is saved and off.
                val off = if (arguments.textOrNull("time") != null) emptyList() else scheduler.allNow().filter { it.kind == Kind.ALARM && !it.enabled }.take(4)
                if (off.isEmpty()) Preparation.Ready(arguments.values)
                else Preparation.Choose(LocalizedText("איזה שעון מעורר?", "Which alarm?"), off.map { Choice(Say.time(it.time) + if (it.label.isBlank()) "" else " · ${it.label}", mapOf("id" to it.id)) } + Choice(LocalizedText("שעה אחרת", "Another time"), arguments.values))
            },
        ) {
            it.numberOrNull("id")?.let { id ->
                val saved = scheduler.find(id.toLong()) ?: return@action failed("אין שעון מעורר כזה.", "There is no such alarm.")
                scheduler.enable(saved, true)
                return@action (scheduler.find(id.toLong()) ?: saved).said().let { said -> done("השעון המעורר יצלצל ${said.hebrew}.", "The alarm will ring ${said.english}.") }
            }
            // The next sentence, "at seven", is the answer: see FollowUps.
            if (it.textOrNull("time") == null) return@action done("לאיזו שעה?", "For what time?")
            val time = it.time() ?: return@action failed("לא הבנתי את השעה.", "I did not understand the time.")
            val alarm = scheduler.plan(Kind.ALARM, time, it.days(), it.textOrNull("name").orEmpty())
                ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            alarm.said().let { said -> done("השעון המעורר יצלצל ${said.hebrew}.", "The alarm will ring ${said.english}.") }
        },
        action(
            "alarm_cancel", "כיבוי שעון מעורר", "Switches an alarm off. It stays in the list",
            text("time", "השעה", "The alarm's time, or its day such as 2026-12-31, if the user said one", required = false),
            prepare = { arguments ->
                // The phrases on the phone say "tomorrow", and Gemini gives the date.
                val day = arguments.textOrNull("time")?.let { if (it == "tomorrow") scheduler.localNow().toLocalDate().plusDays(1) else runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                val wanted = arguments.time()
                val all = alarms().filter { day == null || it.time.toLocalDate() == day || it.time.toLocalDate() < day && day.dayOfWeek in it.repeatDays }
                // "The seven o'clock alarm" can be 7 in the morning or in the evening.
                val found = if (wanted == null) all else all.filter { it.time.minute == wanted.minute && it.time.hour % 12 == wanted.hour % 12 }
                when (found.size) {
                    0 -> rejected("אין שעון מעורר כזה.", "There is no such alarm.")
                    // "Cancel tomorrow's alarm" must not quietly end the alarm of every other day.
                    1 -> if (day != null && found[0].repeatDays.isNotEmpty()) Preparation.Choose(
                        LocalizedText("השעון הזה מצלצל שוב ושוב. לדלג רק על היום הזה, או לכבות אותו לגמרי?", "This alarm repeats. Skip only that day, or switch it off completely?"),
                        listOf(
                            Choice(LocalizedText("רק היום הזה", "Only that day"), mapOf("id" to found[0].id, "skip" to true)),
                            Choice(LocalizedText("לכבות לגמרי", "Off completely"), mapOf("id" to found[0].id)),
                        ),
                    ) else Preparation.Ready(mapOf("id" to found[0].id))
                    else -> Preparation.Choose(LocalizedText("איזה שעון מעורר?", "Which alarm?"), found.map { Choice(Say.time(it.time) + if (it.label.isBlank()) "" else " · ${it.label}", mapOf("id" to it.id)) })
                }
            },
        ) {
            val alarm = scheduler.find((it.values.getValue("id") as Number).toLong())
            if (it.values["skip"] == true && alarm != null) return@action skip(listOf(alarm))
            alarm?.let { one -> scheduler.enable(one, false) }
            done("כיביתי את השעון המעורר.", "The alarm is off.")
        },
        action(
            "alarm_skip", "דילוג על שעון מעורר", "Leaves out one coming day of an alarm. A repeating alarm rings again on its other days",
            text("time", "איזה יום", "The day, such as 2026-12-31, and the alarm's time if the user said one. The next alarm when left out", required = false),
            prepare = { arguments ->
                val said = arguments.textOrNull("time"); val hour = arguments.time()
                val day = said?.let { runCatching { java.time.LocalDate.parse(it.take(10)) }.getOrNull() } ?: alarms().minOfOrNull { it.time.toLocalDate() }
                val hours = { alarm: Scheduled -> hour == null || alarm.time.minute == hour.minute && alarm.time.hour % 12 == hour.hour % 12 }
                val all = alarms().filter { it.time.toLocalDate() == day && hours(it) }.sortedBy { it.time }
                // Without a day, only the first one.
                val found = if (said == null) all.take(1) else all
                val later = alarms().any { hours(it) && day != null && day.dayOfWeek in it.repeatDays && it.time.toLocalDate() < day }
                when {
                    found.isNotEmpty() -> Preparation.Ready(mapOf("ids" to found.joinToString(",") { "${it.id}" }))
                    later -> rejected("אני יכול לדלג רק על הפעם הבאה שהשעון מצלצל, והיא לפני היום הזה.", "I can skip only the next time the alarm rings, and that is before this day.")
                    else -> rejected("אין שעון מעורר ביום הזה.", "There is no alarm on that day.")
                }
            },
        ) { chosen -> skip(chosen.text("ids").split(',').mapNotNull { scheduler.find(it.toLong()) }) },
        action(
            "alarm_change", "שינוי שעת השעון המעורר", "Moves an alarm to another time", text("to", "לאיזו שעה", "The new time, such as 2026-12-31T07:00"),
            text("time", "השעה הנוכחית", "The alarm's time now, if the user said one", required = false),
            prepare = { arguments ->
                val wanted = arguments.time()
                val all = alarms()
                val found = if (wanted == null) all else all.filter { it.time.minute == wanted.minute && it.time.hour % 12 == wanted.hour % 12 }
                fun values(alarm: Scheduled) = mapOf("id" to alarm.id, "to" to arguments.text("to"))
                when (found.size) {
                    0 -> rejected("אין שעון מעורר כזה.", "There is no such alarm.")
                    1 -> Preparation.Ready(values(found[0]))
                    else -> Preparation.Choose(LocalizedText("איזה שעון מעורר?", "Which alarm?"), found.map { Choice(Say.time(it.time) + if (it.label.isBlank()) "" else " · ${it.label}", values(it)) })
                }
            },
        ) {
            val said = it.text("to")
            val alarm = scheduler.find((it.values.getValue("id") as Number).toLong())
            val to = runCatching { LocalDateTime.parse(said) }.getOrNull() ?: runCatching { java.time.LocalTime.parse(said.removePrefix("~")) }.getOrNull()?.let { hour ->
                // An hour alone: the day stays, and so does the morning or evening when it was not said.
                val before = (alarm?.time ?: scheduler.localNow()).toLocalTime().toSecondOfDay()
                fun far(one: java.time.LocalTime) = Math.abs(one.toSecondOfDay() - before).let { gap -> minOf(gap, 86_400 - gap) }
                val right = if (said.startsWith("~")) listOf(hour, hour.plusHours(12)).minByOrNull(::far)!! else hour
                generateSequence((alarm?.time ?: scheduler.localNow()).toLocalDate().atTime(right)) { day -> day.plusDays(1) }.first { day -> day > scheduler.localNow() }
            } ?: return@action failed("לא הבנתי את השעה.", "I did not understand the time.")
            val moved = alarm?.let { one -> scheduler.move(one, to) } ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            moved.said().let { said -> done("השעון המעורר יצלצל ${said.hebrew}.", "The alarm will ring ${said.english}.") }
        },
        action("alarm_cancel_all", "כיבוי כל השעונים המעוררים", "Switches all alarms off. They stay in the list") {
            alarms().forEach { alarm -> scheduler.enable(alarm, false) }
            done("כל השעונים המעוררים כבויים.", "All alarms are off.")
        },
        action("alarm_list", "אילו שעונים מעוררים יש", "Tells which alarms are on") {
            val all = alarms().map { alarm -> alarm.said() }
            if (all.isEmpty()) done("אין שעון מעורר פעיל.", "No alarm is on.")
            else done(all.joinToString(". ") { it.hebrew } + ".", all.joinToString(". ") { it.english } + ".")
        },
        action("alarm_snooze", "נודניק", "Postpones the alarm that is ringing", number("seconds", "שניות", "How long, 600 if not said", required = false)) {
            if (ringing.state.value.items.isEmpty()) return@action failed("שום דבר לא מצלצל עכשיו.", "Nothing is ringing now.")
            val minutes = ((it.numberOrNull("seconds") ?: (RingService.SNOOZE_MINUTES * 60.0)) / 60).toLong().coerceIn(1, 120)
            RingService.snooze(context, minutes)
            Say.duration(minutes * 60).let { said -> done("אצלצל שוב בעוד ${said.hebrew}.", "I will ring again in ${said.english}.") }
        },
        action("ring_stop", "עצירת הצלצול", "Stops an alarm, a timer or the find-my-phone sound that is ringing now") {
            if (!ringing.state.value.active) return@action failed("שום דבר לא מצלצל עכשיו.", "Nothing is ringing now.")
            RingService.stop(context)
            done("עצרתי.", "Stopped.")
        },
    )
}

class ReminderActions @Inject constructor(private val scheduler: Scheduler) : ActionGroup {
    private suspend fun reminders() = scheduler.allNow().filter { it.kind == Kind.REMINDER }

    override val actions: List<UltronAction> = listOf(
        action(
            "reminder_set", "תזכורת", "Shows a reminder at a set time", text("text", "מה להזכיר", "What to remind, in the user's words. Always give it", required = false),
            text("time", "מתי", "Local date and time, such as 2026-12-31T07:00. Leave out if the user did not say", required = false), days,
            permissions = setOf(AppPermission.EXACT_ALARMS, AppPermission.NOTIFICATIONS),
        ) {
            val text = it.textOrNull("text")?.trim().orEmpty()
            if (text.isEmpty()) return@action failed("מה להזכיר ומתי? אפשר לומר למשל: תזכיר לי מחר בעשר להתקשר לרופא.", "What should I remind you of, and when? You can say: remind me tomorrow at ten to call the doctor.")
            if (it.textOrNull("time") == null) {
                return@action failed(
                    "מתי להזכיר? אפשר לומר למשל: תזכיר לי מחר בעשר $text.",
                    "When should I remind you? You can say: remind me tomorrow at ten to $text.",
                )
            }
            val time = it.time() ?: return@action failed("לא הבנתי את השעה.", "I did not understand the time.")
            val planned = scheduler.plan(Kind.REMINDER, time, it.days(), text) ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            val moment = Say.moment(planned.time, scheduler.localNow().toLocalDate())
            val every = it.days().takeIf { days -> days.isNotEmpty() }?.let(Say::days)
            if (every != null) done("אזכיר ${every.hebrew} ב-${Say.time(planned.time)}: $text", "I will remind you ${every.english} at ${Say.time(planned.time)}: $text")
            else done("אזכיר ${moment.hebrew}: $text", "I will remind you ${moment.english}: $text")
        },
        action(
            "reminder_every", "תזכורת כל כמה זמן", "Shows a reminder again and again during the day, such as every hour. For fixed days use reminder_set",
            text("text", "מה להזכיר", "What to remind, in the user's words"), number("seconds", "כל כמה שניות", "How often, in seconds. From 600 to 43200"),
            permissions = setOf(AppPermission.EXACT_ALARMS, AppPermission.NOTIFICATIONS),
        ) {
            val text = it.text("text").trim()
            val seconds = it.number("seconds").toLong()
            if (seconds > 43_200) return@action ActionResult.NotUnderstood(LocalizedText("אפשר להזכיר כל 10 דקות עד כל 12 שעות, או בימים קבועים.", "I can remind you every 10 minutes to every 12 hours, or on fixed days."))
            if (seconds < 600) return@action failed("הכי הרבה כל 10 דקות.", "Every 10 minutes at most.")
            val planned = scheduler.planEvery(seconds, text)
            val every = Say.every(seconds); val first = Say.moment(planned.time, scheduler.localNow().toLocalDate())
            done("אזכיר ${every.hebrew} בין 8:00 ל-22:00: $text. הפעם הראשונה ${first.hebrew}. כדי לעצור: תפסיק להזכיר לי $text.", "I will remind you ${every.english} between 8:00 and 22:00: $text. The first time is ${first.english}. To stop: stop reminding me to $text.")
        },
        action(
            "reminder_days", "תזכורת כל כמה ימים", "Shows a reminder every few days or weeks. Use days or weeks. For fixed weekdays use reminder_set",
            text("text", "מה להזכיר", "What to remind, in the user's words"), number("days", "כל כמה ימים", "Every how many days", required = false), number("weeks", "כל כמה שבועות", "Every how many weeks", required = false),
            text("time", "מתי בפעם הראשונה", "Local date and time of the first one. Leave out if the user did not say", required = false),
            permissions = setOf(AppPermission.EXACT_ALARMS, AppPermission.NOTIFICATIONS),
        ) {
            val text = it.text("text").trim()
            val days = ((it.numberOrNull("days") ?: 0.0) + (it.numberOrNull("weeks") ?: 0.0) * 7).toInt()
            if (days !in 1..366) return@action failed("אפשר להזכיר כל יום עד כל שנה.", "I can remind you every day to every year.")
            val now = scheduler.localNow()
            val said = it.textOrNull("time")?.let { time -> app.ultron.assistant.core.command.saidTime(time, now) ?: return@action failed("לא הבנתי את השעה.", "I did not understand the time.") }
            // Without an hour it is nine in the morning, the next one that comes.
            val first = (said?.time ?: now.toLocalDate().atTime(9, 0)).let { time -> if (time > now) time else time.plusDays(1) }
            if (first <= now) return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            val planned = scheduler.planDays(days, first, text)
            val every = Say.every(planned.seconds); val moment = Say.moment(planned.time, now.toLocalDate())
            done("אזכיר ${every.hebrew}: $text. הפעם הראשונה ${moment.hebrew}. כדי לעצור: תפסיק להזכיר לי $text.", "I will remind you ${every.english}: $text. The first time is ${moment.english}. To stop: stop reminding me to $text.")
        },
        action(
            "reminder_months", "תזכורת כל חודש או שנה", "Shows a reminder on the same day of every month, or every few months. 12 months is a year",
            text("text", "מה להזכיר", "What to remind, in the user's words"), number("months", "כל כמה חודשים", "Every how many months"), number("day", "היום בחודש", "Day of the month, 1 to 28", required = false),
            text("time", "מתי בפעם הראשונה", "Local date and time of the first one. Leave out if the user did not say", required = false),
            permissions = setOf(AppPermission.EXACT_ALARMS, AppPermission.NOTIFICATIONS),
        ) {
            val text = it.text("text").trim(); val months = it.number("months").toInt(); val now = scheduler.localNow()
            if (months !in 1..120) return@action failed("אפשר להזכיר כל חודש עד כל עשר שנים.", "I can remind you every month to every ten years.")
            val said = it.textOrNull("time")?.let { time -> app.ultron.assistant.core.command.saidTime(time, now) ?: return@action failed("לא הבנתי את התאריך.", "I did not understand the date.") }
            val day = it.numberOrNull("day")?.toInt() ?: said?.time?.dayOfMonth ?: 1
            if (day !in 1..28) return@action failed("היום הזה לא קיים בכל חודש. אפשר לבחור יום בין 1 ל-28.", "Not every month has that day. Please choose a day from 1 to 28.")
            val first = (said?.time ?: now.toLocalDate().atTime(9, 0)).withDayOfMonth(day).let { time -> if (time > now) time else time.plusMonths(if (said != null && months % 12 == 0) 12 else 1) }
            if (first <= now) return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            val planned = scheduler.planMonths(months, first, text)
            val every = Say.every(planned.seconds); val moment = Say.moment(planned.time, now.toLocalDate())
            done("אזכיר ${every.hebrew}: $text. הפעם הראשונה ${moment.hebrew}. כדי לעצור: תפסיק להזכיר לי $text.", "I will remind you ${every.english}: $text. The first time is ${moment.english}. To stop: stop reminding me to $text.")
        },
        action("alarm_left", "כמה זמן עד השעון המעורר", "Tells how long it is until the next alarm, which is how long the user can sleep") {
            val rightNow = scheduler.localNow().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val next = scheduler.allNow().filter { alarm -> alarm.kind == Kind.ALARM && alarm.enabled && alarm.at > rightNow }.minByOrNull { alarm -> alarm.at } ?: return@action done("אין שעון מעורר פעיל.", "No alarm is set.")
            val minutes = (next.at - rightNow + 59_999) / 60_000
            val left = if (minutes < 60 * 24) Say.duration(minutes * 60) else Say.moment(next.time, scheduler.localNow().toLocalDate())
            if (minutes < 60 * 24) done("השעון המעורר יצלצל בעוד ${left.hebrew}, ב-${Say.time(next.time)}.", "Your alarm rings in ${left.english}, at ${Say.time(next.time)}.") else done("השעון המעורר יצלצל ${left.hebrew}.", "Your alarm rings ${left.english}.")
        },
        action("reminder_list", "אילו תזכורות יש", "Tells the user their reminders. The content is shown only on the phone", text("day", "איזה יום", "Only the reminders of this day, such as 2026-12-31", required = false), unlock = true) {
            val today = scheduler.localNow().toLocalDate(); val day = it.textOrNull("day")?.take(10)
            val all = reminders().filter { reminder -> day == null || reminder.time.toLocalDate().toString() == day }.map { reminder -> reminder.label to Say.moment(reminder.time, today).let { at -> if (reminder.seconds == 0L) at else Say.every(reminder.seconds).let { every -> LocalizedText("${every.hebrew}, הבאה ${at.hebrew}", "${every.english}, next ${at.english}") } } }
            if (all.isEmpty()) done(if (day == null) "אין תזכורות." else "אין תזכורות ליום הזה.", if (day == null) "There are no reminders." else "There are no reminders for that day.")
            else ActionResult.Done(
                LocalizedText(all.joinToString("\n") { (text, at) -> "$text, ${at.hebrew}." }, all.joinToString("\n") { (text, at) -> "$text, ${at.english}." }),
                isPrivate = true,
            )
        },
        action(
            "reminder_change", "הזזת תזכורת", "Moves a reminder to another time", text("to", "לאיזו שעה", "The new time, such as 2026-12-31T07:00"),
            text("name", "איזו תזכורת", "Words from the reminder. Leave out when there is only one", required = false), unlock = true,
            prepare = { arguments ->
                val wanted = arguments.textOrNull("name")
                val all = reminders().filter { it.seconds == 0L }
                val found = if (wanted == null) all else NameMatcher.find(wanted, all) { listOf(it.label) }
                fun values(one: Scheduled) = mapOf("id" to one.id, "to" to arguments.text("to"))
                when (found.size) {
                    0 -> rejected("לא מצאתי תזכורת כזו.", "I could not find such a reminder.")
                    1 -> Preparation.Ready(values(found[0]))
                    else -> Preparation.Choose(LocalizedText("איזו תזכורת?", "Which reminder?"), found.map { Choice("${it.label} · ${Say.time(it.time)}", values(it)) })
                }
            },
        ) {
            val to = saidTime(it.text("to"), scheduler.localNow()) ?: return@action failed("לא הבנתי את השעה.", "I did not understand the time.")
            // "To tomorrow" keeps the hour.
            val moved = scheduler.find((it.values.getValue("id") as Number).toLong())?.let { one -> scheduler.move(one, if (to.onlyDay) to.time.toLocalDate().atTime(one.time.toLocalTime()) else to.time) } ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            Say.moment(moved.time, scheduler.localNow().toLocalDate()).let { at -> done("אזכיר ${at.hebrew}: ${moved.label}", "I will remind you ${at.english}: ${moved.label}") }
        },
        action(
            "time_shift", "דחייה או הקדמה", "Moves an alarm or a reminder by some time, later or earlier", text("kind", "סוג", "alarm or reminder"), number("seconds", "בכמה שניות", "How much later, in seconds"),
            flag("earlier", "להקדים", "True to move it earlier", required = false), unlock = true,
            prepare = { arguments ->
                val alarm = arguments.text("kind") == "alarm"
                val all = scheduler.allNow().filter { it.kind == (if (alarm) Kind.ALARM else Kind.REMINDER) && it.enabled && it.seconds == 0L }.sortedBy { it.time }
                fun values(one: Scheduled) = arguments.values + ("id" to one.id)
                when (all.size) {
                    0 -> if (alarm) rejected("אין שעון מעורר כזה.", "There is no such alarm.") else rejected("לא מצאתי תזכורת כזו.", "I could not find such a reminder.")
                    1 -> Preparation.Ready(values(all[0]))
                    else -> Preparation.Choose(if (alarm) LocalizedText("איזה שעון מעורר?", "Which alarm?") else LocalizedText("איזו תזכורת?", "Which reminder?"), all.take(6).map { Choice(Say.time(it.time) + if (it.label.isBlank()) "" else " · ${it.label}", values(it)) })
                }
            },
        ) {
            val one = scheduler.find((it.values.getValue("id") as Number).toLong()) ?: return@action failed("זה כבר לא קיים.", "It is no longer there.")
            val by = it.number("seconds").toLong().let { seconds -> if (it.values["earlier"] == true) -seconds else seconds }
            val to = one.time.plusSeconds(by)
            // One that repeats has fixed days, so it stays within its day.
            if (one.days.isNotBlank() && to.toLocalDate() != one.time.toLocalDate()) return@action failed("זה חוזר בימים קבועים, ולכן אי אפשר להעביר אותו ליום אחר.", "It repeats on fixed days, so it cannot move to another day.")
            val moved = scheduler.move(one, to) ?: return@action failed("השעה הזו כבר עברה.", "That time has already passed.")
            Say.moment(moved.time, scheduler.localNow().toLocalDate()).let { at -> if (moved.kind == Kind.ALARM) done("השעון המעורר יצלצל ${at.hebrew}.", "The alarm will ring ${at.english}.") else done("אזכיר ${at.hebrew}: ${moved.label}", "I will remind you ${at.english}: ${moved.label}") }
        },
        action(
            "reminder_cancel", "מחיקת תזכורת", "Deletes a reminder", text("name", "איזו תזכורת", "Words from the reminder. Leave out for the newest one", required = false),
            unlock = true, confirm = true,
            prepare = { arguments ->
                val all = reminders()
                val wanted = arguments.textOrNull("name")
                val found = if (wanted == null) all.maxByOrNull { it.id } else NameMatcher.find(wanted, all) { listOf(it.label) }.firstOrNull()
                if (found == null) rejected("לא מצאתי תזכורת כזו.", "I could not find such a reminder.")
                else Preparation.Ready(mapOf("id" to found.id), LocalizedText("למחוק את התזכורת \"${found.label}\"?", "Delete the reminder \"${found.label}\"?"))
            },
        ) {
            scheduler.delete((it.values.getValue("id") as Number).toLong())
            done("מחקתי.", "Deleted.")
        },
        action(
            "reminder_cancel_all", "מחיקת כל התזכורות", "Deletes all the reminders", unlock = true, confirm = true,
            prepare = { arguments -> Preparation.Ready(arguments.values, LocalizedText("למחוק את כל התזכורות?", "Delete all the reminders?")) },
        ) {
            reminders().forEach { reminder -> scheduler.delete(reminder.id) }
            done("מחקתי את כל התזכורות.", "All reminders are deleted.")
        },
    )
}

class StopwatchActions @Inject constructor(private val stopwatch: Stopwatch) : ActionGroup {
    private fun shows() = Say.duration(stopwatch.elapsed() / 1_000).let { done("הסטופר מראה ${it.hebrew}.", "The stopwatch shows ${it.english}.") }

    override val actions: List<UltronAction> = listOf(
        action("stopwatch_start", "הפעלת סטופר", "Starts or continues the stopwatch") { stopwatch.start(); done("הסטופר רץ.", "The stopwatch is running.") },
        action("stopwatch_stop", "עצירת סטופר", "Pauses the stopwatch") { stopwatch.stop(); shows() },
        action("stopwatch_reset", "איפוס סטופר", "Sets the stopwatch back to zero") { stopwatch.reset(); done("הסטופר מאופס.", "The stopwatch is reset.") },
        action("stopwatch_lap", "הקפה בסטופר", "Marks a lap on the stopwatch") {
            if (stopwatch.state.value.startedAt == null) return@action failed("הסטופר לא רץ.", "The stopwatch is not running.")
            stopwatch.lap()
            done("הקפה ${stopwatch.state.value.laps.size}.", "Lap ${stopwatch.state.value.laps.size}.")
        },
        action("stopwatch_status", "כמה מראה הסטופר", "Tells the time on the stopwatch") { shows() },
    )
}
