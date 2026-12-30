package app.ultron.assistant.core.schedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Wakes the phone at an exact time. */
interface AlarmClock {
    fun set(item: Scheduled)
    fun cancel(id: Long)
}

/** Shows what is planned, and what was missed while the phone was off. */
interface ScheduleNotifier {
    fun showTimer(timer: Scheduled)
    fun hide(id: Long)
    fun missed(item: Scheduled)
}

fun interface Now { fun millis(): Long }

@Singleton
class Scheduler @Inject constructor(
    private val dao: ScheduleDao,
    private val clock: AlarmClock,
    private val notifier: ScheduleNotifier,
    private val now: Now,
) {
    private val lock = Mutex()
    val items: Flow<List<Scheduled>> = dao.all()

    suspend fun allNow() = dao.allNow()
    suspend fun find(id: Long) = dao.find(id)
    suspend fun timers() = dao.allNow().filter { it.kind == Kind.TIMER }

    fun localNow(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())

    suspend fun startTimer(seconds: Long, label: String = ""): Scheduled =
        save(Scheduled(kind = Kind.TIMER, label = label, at = now.millis() + seconds * 1_000, seconds = seconds))

    /** Null when the time has already passed. */
    suspend fun plan(kind: Kind, time: LocalDateTime, days: Set<DayOfWeek> = emptySet(), label: String = ""): Scheduled? {
        val next = nextTime(time, days, localNow()) ?: return null
        return save(Scheduled(kind = kind, label = label, local = next.toString(), at = next.toMillis(), days = days.sorted().joinToString(",") { it.name }))
    }

    /** A reminder without an answer comes back. [times] counts how often it did. */
    suspend fun follow(label: String, times: Int, minutes: Long): Scheduled {
        val time = localNow().plusMinutes(minutes)
        return save(Scheduled(kind = Kind.REMINDER, label = label, local = time.toString(), at = time.toMillis(), followed = times))
    }
    suspend fun stopFollowing(label: String) = dao.allNow().filter { it.followed > 0 && it.label == label }.forEach { delete(it.id) }
    /** A reminder that comes back every [seconds] during the day, until it is deleted. */
    suspend fun planEvery(seconds: Long, label: String): Scheduled {
        val next = nextInDay(localNow(), seconds)
        return save(Scheduled(kind = Kind.REMINDER, label = label, local = next.toString(), at = next.toMillis(), seconds = seconds))
    }

    /** A reminder every [days] days at the same hour, also in the summer, when the clocks change. */
    suspend fun planDays(days: Int, first: LocalDateTime, label: String): Scheduled =
        save(Scheduled(kind = Kind.REMINDER, label = label, local = first.toString(), at = first.toMillis(), seconds = days * DAY))

    /** A reminder every [months] months, on the day of the month of [first]: up to the 28th, which every month has. */
    suspend fun planMonths(months: Int, first: LocalDateTime, label: String): Scheduled =
        save(Scheduled(kind = Kind.REMINDER, label = label, local = first.toString(), at = first.toMillis(), seconds = -months.toLong()))

    suspend fun pause(timer: Scheduled) = change(timer.copy(pausedMillis = timer.remaining(now.millis())))
    suspend fun resume(timer: Scheduled) = change(timer.copy(at = now.millis() + timer.remaining(now.millis()), pausedMillis = null))
    suspend fun addTime(timer: Scheduled, seconds: Long) = change(
        timer.copy(
            at = timer.at + seconds * 1_000,
            pausedMillis = timer.pausedMillis?.plus(seconds * 1_000),
            seconds = timer.seconds + seconds,
        ),
    )

    /** Switches an alarm on or off. A one-time alarm that passed moves to its next occurrence. */
    suspend fun enable(item: Scheduled, on: Boolean) {
        if (!on) return change(item.copy(enabled = false, snoozed = false))
        val next = nextTime(item.time, item.repeatDays, localNow())
            ?: localNow().toLocalDate().atTime(item.time.toLocalTime()).let { if (it > localNow()) it else it.plusDays(1) }
        change(item.copy(enabled = true, snoozed = false, local = next.toString(), at = next.toMillis()))
    }

    /** Moves an alarm or a reminder. Null when the time has already passed. */
    suspend fun move(item: Scheduled, time: LocalDateTime): Scheduled? {
        // A day that is skipped stays skipped when the hour changes.
        val from = if (item.skips(localNow())) item.time.toLocalDate().atStartOfDay().minusNanos(1) else localNow()
        val next = nextTime(time, item.repeatDays, from) ?: return null
        return item.copy(local = next.toString(), at = next.toMillis(), enabled = true, snoozed = false).also { change(it) }
    }

    /** Leaves out the next time of a repeating alarm. The days after it stay. Switching it off and on brings the day back. */
    suspend fun skip(item: Scheduled): Scheduled? {
        val next = nextTime(item.time, item.repeatDays, item.time)?.takeIf { it > item.time } ?: return null
        return item.copy(local = next.toString(), at = if (item.snoozed) item.at else next.toMillis()).also { change(it) }
    }

    suspend fun snooze(item: Scheduled, minutes: Long) =
        change(item.copy(at = now.millis() + minutes * 60_000, enabled = true, snoozed = true))

    suspend fun delete(id: Long) = lock.withLock {
        clock.cancel(id)
        notifier.hide(id)
        dao.delete(id)
    }

    /**
     * Called when an item rings. Repeating items are planned again at once, so they do not depend on
     * the user stopping this one.
     */
    suspend fun fired(item: Scheduled) {
        val next = after(item)
        when {
            next != null -> change(item.copy(local = next.toString(), at = next.toMillis(), snoozed = false))
            item.kind == Kind.ALARM -> change(item.copy(enabled = false, snoozed = false))
            else -> delete(item.id)
        }
    }

    /** The next time of something that comes back. Null when it was the only time. */
    private fun after(item: Scheduled): LocalDateTime? =
        if (item.kind == Kind.TIMER) null else if (item.kind == Kind.REMINDER && item.seconds < 0) nextMonths(item.time, -item.seconds, localNow()) else if (item.kind == Kind.REMINDER && item.seconds >= DAY) nextDays(item.time, item.seconds / DAY, localNow()) else if (item.kind == Kind.REMINDER && item.seconds > 0) nextInDay(localNow(), item.seconds) else item.repeatDays.takeIf { it.isNotEmpty() }?.let { nextTime(item.time, it, maxOf(localNow(), item.time.minusNanos(1))) }

    /**
     * An alarm or a reminder from a backup. It is only ever added: what is on the phone stays as it is. False when it is
     * here already, or when its only time has passed.
     */
    suspend fun adopt(item: Scheduled): Boolean {
        if (item.kind == Kind.TIMER) return false
        fun same(other: Scheduled) = other.kind == item.kind && other.label == item.label && other.days == item.days && other.seconds == item.seconds &&
            // "Every hour" is the same reminder whatever its next hour is.
            (if (item.seconds in 1 until DAY) true else if (item.days.isNotBlank() || item.seconds != 0L) other.time.toLocalTime() == item.time.toLocalTime() else other.local == item.local)
        if (dao.allNow().any { it.kind != Kind.TIMER && same(it) }) return false
        val time = if (item.time > localNow() || !item.enabled) item.time else after(item) ?: return false
        save(item.copy(id = 0, local = time.toString(), at = time.toMillis(), snoozed = false, pausedMillis = null, followed = 0))
        return true
    }

    /**
     * Android forgets every alarm when the phone restarts, and a new time zone moves them. Sets them
     * all again, and reports those that should have rung while the phone was off.
     */
    suspend fun restoreAll() {
        dao.allNow().filter { it.enabled && it.pausedMillis == null }.forEach { item ->
            val planned = if (item.kind == Kind.TIMER || item.snoozed) item else item.copy(at = item.time.toMillis())
            if (planned.at > now.millis()) {
                change(planned)
            } else {
                notifier.missed(planned)
                fired(planned)
            }
        }
    }

    private suspend fun save(item: Scheduled): Scheduled = lock.withLock {
        item.copy(id = dao.add(item)).also(::arm)
    }

    private suspend fun change(item: Scheduled) = lock.withLock {
        dao.update(item)
        arm(item)
    }

    private fun arm(item: Scheduled) {
        if (item.enabled && item.pausedMillis == null) clock.set(item) else clock.cancel(item.id)
        if (item.kind == Kind.TIMER) notifier.showTimer(item)
    }
}
