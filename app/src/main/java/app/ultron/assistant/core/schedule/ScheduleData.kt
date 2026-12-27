package app.ultron.assistant.core.schedule

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Update
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

enum class Kind { TIMER, ALARM, REMINDER }

/** A timer, an alarm or a reminder. */
@Entity
data class Scheduled(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: Kind,
    val label: String = "",
    /** When it rings, in the phone's own time: "2026-12-23T07:00". It moves along with time zones. Empty for timers. */
    val local: String = "",
    /** When it rings next, in milliseconds. */
    val at: Long,
    /** Names of days, for alarms and reminders that repeat. */
    val days: String = "",
    /** The full length of a timer. For a reminder: how often it comes back, or 0. Below 0 it counts months: -1 is every month. */
    val seconds: Long = 0,
    /** What is left of a paused timer. */
    val pausedMillis: Long? = null,
    val enabled: Boolean = true,
    val snoozed: Boolean = false,
    /** How many times this reminder already came back without an answer. */
    @androidx.room3.ColumnInfo(defaultValue = "0") val followed: Int = 0,
) {
    val repeatDays: Set<DayOfWeek>
        get() = days.split(',').filter { it.isNotBlank() }.map(DayOfWeek::valueOf).toSet()

    val time: LocalDateTime get() = LocalDateTime.parse(local)

    fun remaining(now: Long) = pausedMillis ?: (at - now).coerceAtLeast(0)
}

/** Reminders that come every hour or so are quiet at night. */
val REMINDER_HOURS = 8..21

fun nextInDay(after: LocalDateTime, seconds: Long): LocalDateTime {
    val next = after.plusSeconds(seconds).withNano(0)
    return when {
        next.hour < REMINDER_HOURS.first -> next.toLocalDate().atTime(REMINDER_HOURS.first, 0)
        next.hour > REMINDER_HOURS.last -> next.toLocalDate().plusDays(1).atTime(REMINDER_HOURS.first, 0)
        else -> next
    }
}

/** Seconds of a day. A reminder with that much or more comes every few days, and less than that comes during the day. */
const val DAY = 86_400L

fun nextMonths(last: LocalDateTime, months: Long, now: LocalDateTime): LocalDateTime = generateSequence(1L) { it + 1 }.map { last.plusMonths(it * months) }.first { it > now }

fun nextDays(last: LocalDateTime, days: Long, now: LocalDateTime): LocalDateTime = generateSequence(last.plusDays(days)) { it.plusDays(days) }.first { it > now }

/** The next time a repeating or single alarm should ring after [now], or null when it has passed. */
fun nextTime(time: LocalDateTime, days: Set<DayOfWeek>, now: LocalDateTime): LocalDateTime? {
    if (days.isEmpty()) return time.takeIf { it > now }
    val first = now.toLocalDate().atTime(time.toLocalTime())
    return (0L..7L).map { first.plusDays(it) }.first { it > now && it.dayOfWeek in days }
}

/** True when the user asked to leave out the next time of a repeating alarm. Then [Scheduled.local] is a later one. */
fun Scheduled.skips(now: LocalDateTime): Boolean = repeatDays.isNotEmpty() && nextTime(time, repeatDays, now)?.let { it < time } == true

fun LocalDateTime.toMillis(zone: ZoneId = ZoneId.systemDefault()) = atZone(zone).toInstant().toEpochMilli()

@Dao
interface ScheduleDao {
    @Insert suspend fun add(item: Scheduled): Long
    @Update suspend fun update(item: Scheduled)

    @Query("SELECT * FROM Scheduled ORDER BY at")
    fun all(): Flow<List<Scheduled>>

    @Query("SELECT * FROM Scheduled ORDER BY at")
    suspend fun allNow(): List<Scheduled>

    @Query("SELECT * FROM Scheduled WHERE id = :id")
    suspend fun find(id: Long): Scheduled?

    @Query("DELETE FROM Scheduled WHERE id = :id")
    suspend fun delete(id: Long)
}

/**
 * Kept apart from the main database, in storage that Android opens before the first unlock after a
 * restart. Otherwise an alarm could not ring until someone enters the PIN.
 */
@Database(entities = [Scheduled::class], version = 2, autoMigrations = [androidx.room3.AutoMigration(1, 2)])
abstract class ScheduleDatabase : RoomDatabase() {
    abstract fun items(): ScheduleDao
}
