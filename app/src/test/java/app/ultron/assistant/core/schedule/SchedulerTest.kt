package app.ultron.assistant.core.schedule

import app.ultron.assistant.FakeAlarmClock
import app.ultron.assistant.FakeNotifier
import app.ultron.assistant.FakeScheduleDao
import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulerTest {
    private val dao = FakeScheduleDao()
    private val clock = FakeAlarmClock()
    private val notifier = FakeNotifier()
    // A Tuesday.
    private var now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun scheduler() = Scheduler(dao, clock, notifier) { now.toMillis() }
    private val scheduler = scheduler()
    private val morning = LocalDateTime.of(2026, 12, 23, 7, 0)

    @Test fun `several timers run together, each with its own time`() = runTest {
        val pasta = scheduler.startTimer(600, "pasta")
        val eggs = scheduler.startTimer(420, "eggs")
        assertEquals(mapOf(pasta.id to now.plusMinutes(10).toMillis(), eggs.id to now.plusMinutes(7).toMillis()), clock.armed)
    }

    @Test fun `a paused timer keeps what is left`() = runTest {
        val timer = scheduler.startTimer(600)
        now = now.plusMinutes(4)
        scheduler.pause(timer)
        assertTrue(clock.armed.isEmpty())
        now = now.plusHours(1)
        val paused = scheduler.timers().single()
        assertEquals(6 * 60_000L, paused.remaining(now.toMillis()))
        scheduler.addTime(paused, 60)
        assertTrue(clock.armed.isEmpty())
        scheduler.resume(scheduler.timers().single())
        assertEquals(now.plusMinutes(7).toMillis(), clock.armed.values.single())
    }

    @Test fun `everything is set again after a restart`() = runTest {
        scheduler.startTimer(3_600)
        scheduler.plan(Kind.ALARM, morning)
        val before = clock.armed.toMap()
        clock.armed.clear() // Android forgets them all.
        now = now.plusMinutes(5)
        scheduler().restoreAll()
        assertEquals(before, clock.armed)
        assertTrue(notifier.missed.isEmpty())
    }

    @Test fun `what passed while the phone was off is reported once, and repeating alarms go on`() = runTest {
        scheduler.startTimer(60, "eggs")
        scheduler.plan(Kind.ALARM, morning, setOf(DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY))
        clock.armed.clear()
        now = morning.plusHours(1)
        scheduler.restoreAll()
        scheduler.restoreAll()
        assertEquals(2, notifier.missed.size)
        assertEquals(listOf(morning.plusDays(1).toMillis()), clock.armed.values.toList())
    }

    @Test fun `a reminder every hour comes back during the day and is quiet at night`() = runTest {
        val water = scheduler.planEvery(3_600, "water")
        assertEquals(now.plusHours(1).toMillis(), clock.armed[water.id])
        now = now.plusHours(1)
        scheduler.fired(scheduler.allNow().single())
        assertEquals(now.plusHours(1).toMillis(), clock.armed[water.id])
        now = LocalDateTime.of(2026, 12, 22, 21, 30)
        scheduler.fired(scheduler.allNow().single())
        assertEquals(LocalDateTime.of(2026, 12, 23, 8, 0).toMillis(), clock.armed[water.id])
        // The phone was off all day: one note about it, and the reminders go on.
        now = LocalDateTime.of(2026, 12, 23, 15, 0)
        scheduler().restoreAll()
        assertEquals(1, notifier.missed.size)
        assertEquals(now.plusHours(1).toMillis(), clock.armed[water.id])
        scheduler.delete(water.id)
        assertTrue(clock.armed.isEmpty())
    }

    @Test fun `a reminder every two days keeps its hour, also after days without the phone`() = runTest {
        val first = LocalDateTime.of(2027, 3, 25, 9, 0) // The clocks change on March 26, 2027.
        now = first.minusHours(3)
        val plants = scheduler.planDays(2, first, "plants")
        now = first.plusMinutes(1)
        scheduler.fired(scheduler.allNow().single())
        assertEquals(first.plusDays(2).toMillis(), clock.armed[plants.id])
        now = first.plusDays(7)
        scheduler().restoreAll()
        assertEquals(first.plusDays(8).toMillis(), clock.armed[plants.id])
        val rent = scheduler.planMonths(1, first.withDayOfMonth(28).plusMonths(1), "rent")
        now = LocalDateTime.of(2027, 7, 1, 8, 0)
        scheduler().restoreAll()
        assertEquals(LocalDateTime.of(2027, 7, 28, 9, 0).toMillis(), clock.armed[rent.id])
    }

    @Test fun `a one-time alarm switches off after ringing, and can be switched on for the next day`() = runTest {
        val alarm = scheduler.plan(Kind.ALARM, morning)!!
        now = morning
        scheduler.fired(alarm)
        assertFalse(scheduler.allNow().single().enabled)
        scheduler.enable(scheduler.allNow().single(), true)
        assertEquals(morning.plusDays(1).toMillis(), clock.armed.values.single())
    }

    @Test fun `snoozing a repeating alarm does not move its usual time`() = runTest {
        val alarm = scheduler.plan(Kind.ALARM, morning, DayOfWeek.entries.toSet())!!
        now = morning
        scheduler.fired(alarm)
        scheduler.snooze(scheduler.find(alarm.id)!!, 10)
        assertEquals(morning.plusMinutes(10).toMillis(), clock.armed.values.single())
        now = morning.plusMinutes(10)
        scheduler.fired(scheduler.find(alarm.id)!!)
        assertEquals(morning.plusDays(1).toMillis(), clock.armed.values.single())
    }

    @Test fun `a time that passed is refused`() = runTest {
        assertNull(scheduler.plan(Kind.REMINDER, now.minusMinutes(1)))
        assertTrue(dao.saved.value.isEmpty())
    }

    @Test fun `the next time follows the chosen days`() {
        val seven = LocalDateTime.of(2026, 12, 1, 7, 0)
        assertEquals(LocalDateTime.of(2026, 12, 27, 7, 0), nextTime(seven, setOf(DayOfWeek.SUNDAY), now))
        // Seven has passed today, so it is next week.
        assertEquals(LocalDateTime.of(2026, 12, 29, 7, 0), nextTime(seven, setOf(DayOfWeek.TUESDAY), now))
        assertEquals(LocalDateTime.of(2026, 12, 22, 11, 0), nextTime(seven.withHour(11), setOf(DayOfWeek.TUESDAY), now))
    }
}
