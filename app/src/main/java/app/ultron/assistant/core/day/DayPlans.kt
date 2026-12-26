package app.ultron.assistant.core.day

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.wholeDay
import app.ultron.assistant.core.command.parseDuration
import app.ultron.assistant.core.command.readTime
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.routine.RoutineDao
import app.ultron.assistant.core.routine.TriggerKind
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.speech.Say
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/** FIXED comes from the calendar, NOTED is a reminder or a routine that already exists, and only FREE ones can move. */
enum class Bound { FIXED, NOTED, FREE }
data class DayItem(val name: String, val start: LocalDateTime, val minutes: Long, val bound: Bound, val travels: Boolean = false) { val end: LocalDateTime get() = start.plusMinutes(minutes) }

/** Something the user wants to do. [at] is set when they said an hour. */
data class Wish(val name: String, val minutes: Long, val at: LocalDateTime? = null)

data class DayPlan(val day: LocalDate, val items: List<DayItem>, val left: List<Wish> = emptyList(), val noCalendar: Boolean = false) {
    val free get() = items.filter { it.bound == Bound.FREE }
    fun words(): LocalizedText {
        fun line(it: DayItem, hebrew: Boolean): String {
            val time = if (it.minutes > 0) "${Say.time(it.start)}-${Say.time(it.end)}" else Say.time(it.start)
            return "• $time ${it.name}" + if (it.travels) (if (hebrew) " (השארתי זמן לדרך)" else " (with time to get there)") else ""
        }
        val out = left.joinToString(", ") { it.name }
        val hebrew = buildList { addAll(items.map { line(it, true) }); if (out.isNotEmpty()) add("לא נשאר מקום ל: $out."); if (noCalendar) add("אין לי הרשאה ליומן, אז הוא לא כאן.") }
        val english = buildList { addAll(items.map { line(it, false) }); if (out.isNotEmpty()) add("There was no room for: $out."); if (noCalendar) add("I have no permission for the calendar, so it is not here.") }
        return LocalizedText(hebrew.joinToString("\n"), english.joinToString("\n"))
    }
}

/** Puts a day in order, on the phone and without the AI. Nothing is saved until the user says yes. */
@Singleton
class DayPlans @Inject constructor(private val box: CalendarBox, private val lists: Lists, private val scheduler: Scheduler, private val routines: RoutineDao, private val device: DeviceState) {
    /** The last plan that was shown, so that one item can be moved before the yes. */
    @Volatile var draft: DayPlan? = null

    suspend fun plan(wishes: List<Wish>, day: LocalDate): DayPlan {
        val (from, to) = day.wholeDay()
        val may = device.isGranted(AppPermission.CALENDAR)
        val fixed = (if (may) box.between(from, to) else emptyList()).filter { !it.allDay && it.start >= from }.map { DayItem(it.title, it.start, ChronoUnit.MINUTES.between(it.start, it.end).coerceAtLeast(0), Bound.FIXED, it.place.isNotBlank()) }
        val reminders = scheduler.allNow().filter { it.kind == Kind.REMINDER && it.enabled }.map { it to LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.at), java.time.ZoneId.systemDefault()) }.filter { it.second.toLocalDate() == day }.map { (one, at) -> DayItem(one.label, at, 0, Bound.NOTED) }
        val timed = routines.allNow().filter { it.enabled && it.on.kind == TriggerKind.TIME && day.dayOfWeek in it.on.days }.mapNotNull { one -> one.on.time?.let { DayItem(one.name, day.atTime(it), 0, Bound.NOTED) } }
        val known = (fixed + reminders).map { it.name.lowercase() }
        val tasks = lists.itemsOf(Lists.TASKS).filter { !it.done && it.text.lowercase() !in known && wishes.none { wish -> wish.name.equals(it.text, true) } }.take(TASKS).map { Wish(it.text, 30) }
        return arrange(day, scheduler.localNow(), fixed + reminders + timed, wishes + tasks, !may).also { draft = it }
    }

    /** Null when no free item has this name, or when the time is taken or over. */
    fun move(name: String, at: LocalDateTime): DayPlan? {
        val old = draft ?: return null
        val item = NameMatcher.find(name, old.free) { listOf(it.name) }.firstOrNull() ?: return null
        val rest = old.items - item
        val time = room(at, item.minutes, rest, old.day.plusDays(1).atStartOfDay()) ?: return null
        if (time < scheduler.localNow()) return null
        return old.copy(items = (rest + item.copy(start = time)).sortedBy { it.start }).also { draft = it }
    }

    fun drop(name: String): DayPlan? {
        val old = draft ?: return null
        val item = NameMatcher.find(name, old.free) { listOf(it.name) }.firstOrNull() ?: return null
        return old.copy(items = old.items - item).also { draft = it }
    }

    /** How many reminders were set. Things that already have one, or are over, get none. */
    suspend fun remind(plan: DayPlan): Int {
        val now = scheduler.localNow()
        return plan.items.filter { it.bound != Bound.NOTED }.count { item ->
            val before = when { item.bound == Bound.FREE -> 0L; item.travels -> TRAVEL; else -> 10L }
            val at = item.start.minusMinutes(before)
            at > now && scheduler.plan(Kind.REMINDER, at, label = item.name) != null
        }
    }

    suspend fun toCalendar(plan: DayPlan) = plan.free.count { box.add(it.name, it.start, it.minutes.toInt(), false) }

    companion object {
        const val TRAVEL = 30L
        private const val BREAK = 15L
        private const val TASKS = 3
        private val FIRST: LocalTime = LocalTime.of(8, 0)
        private val LAST: LocalTime = LocalTime.of(22, 0)

        /** The first start from [from] at which [minutes] fit, with a break around and time for the way to places. */
        internal fun room(from: LocalDateTime, minutes: Long, busy: List<DayItem>, until: LocalDateTime): LocalDateTime? {
            var start = from
            for (one in busy.filter { it.minutes > 0 }.sortedBy { it.start }) {
                val gap = if (one.travels) TRAVEL else BREAK
                if (start.plusMinutes(minutes + gap) <= one.start) return start
                if (one.end.plusMinutes(gap) > start) start = one.end.plusMinutes(gap)
            }
            return start.takeIf { it.plusMinutes(minutes) <= until }
        }

        internal fun arrange(day: LocalDate, now: LocalDateTime, fixed: List<DayItem>, wishes: List<Wish>, noCalendar: Boolean = false): DayPlan {
            val soon = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes((15 - now.minute % 15).toLong())
            val from = maxOf(day.atTime(FIRST), soon)
            val placed = fixed.toMutableList(); val left = mutableListOf<Wish>()
            // Hours that the user said come first, and only then the rest is put between them.
            for (wish in wishes.sortedBy { it.at == null }) {
                // An hour that was said may be early in the morning or late at night.
                val at = room(maxOf(wish.at ?: from, soon), wish.minutes, placed, if (wish.at == null) day.atTime(LAST) else day.plusDays(1).atStartOfDay())
                if (at == null) left += wish else placed += DayItem(wish.name, at, wish.minutes, Bound.FREE)
            }
            return DayPlan(day, placed.filter { it.end >= now || it.start >= now }.sortedBy { it.start }, left, noCalendar)
        }

        private val START = Regex("""^(?:and |then |also )?(?:i |we )?(?:need|have|want|must|should)(?: to)? |^(?:to|and|then|also) |^(?:ו?(?:גם|אז) )?ו?(?:אני )?(?:צריך|צריכה|חייב|חייבת|רוצה)(?: גם)? (?:ל(?=\p{L}))?|^(?:לי )?ללכת ל""", RegexOption.IGNORE_CASE)
        private val JOINT = Regex("""\s*[,;\n]\s*|\s+(?:and then|then|and|ואז)\s+|\s+ו(?=(?:גם|אני|ללכת|ללמוד|לקנות|לעשות|לנקות|לבשל|לסדר|לקרוא|להתאמן|לנוח|לכתוב|לבדוק|לאסוף|לשלם|להכין|לעבוד|לראות|לתקן|לרוץ|לכבס)(?!\p{L}))""", RegexOption.IGNORE_CASE)

        /** "Go to the post office and study 2 hours" is two wishes, the second for 2 hours. */
        fun wishes(text: String, now: LocalDateTime, day: LocalDate): List<Wish> = text.split(JOINT).mapNotNull { part ->
            var rest = part.trim().trimEnd('.', '!').replaceFirst(START, "").trim()
            if (rest.isEmpty()) return@mapNotNull null
            var minutes: Long? = null; var at: LocalDateTime? = null
            // The end of the part may say how long and when, in any order.
            repeat(2) {
                val all = rest.split(' ').filter(String::isNotEmpty)
                for (size in minOf(5, all.size - 1) downTo 1) {
                    val tail = all.takeLast(size); val said = words(tail.joinToString(" "))
                    val head = all.dropLast(size)
                    if (minutes == null) parseDuration(said.dropWhile { it in FOR })?.let { minutes = (it / 60).coerceIn(5, 600); rest = head.dropLastWhile { word -> word in FOR }.joinToString(" "); return@repeat }
                    if (at == null) readTime(said, now)?.takeIf { !it.onlyDay }?.let { at = day.atTime(it.time.toLocalTime()); rest = head.joinToString(" "); return@repeat }
                }
            }
            rest.trim().takeIf { it.any(Char::isLetterOrDigit) }?.let { Wish(it.take(80), minutes ?: 45, at) }
        }.take(12)
        private val FOR = setOf("for", "about", "around", "במשך", "בערך", "כ")
    }
}
