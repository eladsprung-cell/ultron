package app.ultron.assistant.core.mind

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.brain.Secrets
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.memory.MemoryRepository
import app.ultron.assistant.core.profile.CurrentProfile
import app.ultron.assistant.core.profile.GUEST
import app.ultron.assistant.core.profile.OWNER
import app.ultron.assistant.core.routine.AlertBox
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.routine.Proactive
import app.ultron.assistant.core.routine.Routines
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.schedule.Now
import dagger.Lazy
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HabitState { SEEN, OFFERED, ACCEPTED, NEVER }

/** Something the user does again and again. [command] is what they said, or "open Spotify" for an app they opened by hand. On the phone only. */
@Entity
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(defaultValue = "1") val profile: Int = OWNER, val command: String,
    /** The last times, and the saved place of each. */
    val times: String = "", val places: String = "", val state: String = HabitState.SEEN.name,
) {
    val at get() = times.split(',').mapNotNull { it.toLongOrNull() }
    val where get() = places.split('\n')
}

@Dao
interface HabitDao {
    @Insert suspend fun add(habit: Habit): Long
    @Update suspend fun update(habit: Habit)
    @Query("SELECT * FROM Habit WHERE profile = :profile ORDER BY id DESC") fun all(profile: Int): Flow<List<Habit>>
    @Query("SELECT * FROM Habit WHERE profile = :profile") suspend fun allNow(profile: Int): List<Habit>
    @Query("DELETE FROM Habit WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Habit WHERE profile = :profile") suspend fun deleteProfile(profile: Int)
}

/** When or where a habit usually happens. */
data class Pattern(val time: LocalTime? = null, val place: String? = null) {
    fun words() = if (place != null) LocalizedText("ב-$place", "at $place") else LocalizedText("בערך ב-$time", "around $time")
}

/** Notices what the user repeats, and offers once to make it easier. It never does a habit by itself. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class Habits @Inject constructor(
    private val dao: HabitDao, private val profile: CurrentProfile, private val settings: SettingsStore, private val commands: CommandEngine, private val routines: Lazy<Routines>,
    private val places: PlaceBook, private val box: AlertBox, private val proactive: Lazy<Proactive>, private val now: Now, private val gate: app.ultron.assistant.core.action.Gate,
) {
    private val lock = Mutex()
    /** Only what really repeats is shown. Everything else is forgotten after three weeks. */
    val noticed: Flow<List<Pair<Habit, Pattern>>> = profile.id.flatMapLatest(dao::all).map { all -> all.filter { it.state != HabitState.NEVER.name }.mapNotNull { one -> pattern(one)?.let { one to it } } }

    /** An app the user opened with their own hands. The caller leaves out private, banking and login screens. */
    suspend fun opened(app: String, language: Language) = did(if (language == Language.HEBREW) "תפתח את $app" else "open $app")

    /** A command that worked. */
    suspend fun did(command: String) {
        if (!settings.current().habits || gate.kids || profile.id.value == GUEST) return
        val text = command.trim()
        if (text.length !in 3..120 || MemoryRepository.looksSecret(text) || Secrets.hide(text) != text) return
        // Only what a routine may do, so that the offer can be kept.
        val what = commands.think { key(text) } ?: return
        if (routines.get().wrongLine(listOf(text)) != null) return
        lock.withLock {
            val time = now.millis()
            val old = time - KEPT_MILLIS
            val all = dao.allNow(profile.id.value)
            all.filter { it.state == HabitState.SEEN.name && (it.at.maxOrNull() ?: 0) < old }.forEach { dao.delete(it.id) }
            val place = box.lastPlace()?.let { (latitude, longitude) -> places.places.value.find { android.location.Location("").run { this.latitude = latitude; this.longitude = longitude; distanceTo(android.location.Location("").apply { this.latitude = it.latitude; this.longitude = it.longitude }) } < NEAR_METERS }?.name }.orEmpty()
            val before = all.find { commands.think { key(it.command) } == what }
            if (before?.state == HabitState.NEVER.name) return
            // Twice in a few minutes is one time.
            if (before != null && time - (before.at.maxOrNull() ?: 0) < 10 * 60_000) return
            val kept = before?.let { it.at.zip(it.where).filter { (at, _) -> at > old } }.orEmpty().takeLast(MOST - 1) + (time to place)
            val habit = (before ?: Habit(profile = profile.id.value, command = text)).copy(times = kept.joinToString(",") { it.first.toString() }, places = kept.joinToString("\n") { it.second })
            val id = if (before == null) dao.add(habit) else habit.id.also { dao.update(habit) }
            val found = pattern(habit) ?: return
            if (habit.state != HabitState.SEEN.name || !proactive.get().goodMoment()) return
            dao.update(habit.copy(id = id, state = HabitState.OFFERED.name))
            val moment = found.words()
            proactive.get().offer("habit-$id", LocalizedText("שמתי לב: \"${habit.command}\" ${moment.hebrew}, שוב ושוב. לעשות מזה שגרה?", "I noticed \"${habit.command}\" ${moment.english}, again and again. Should I make it easier?"), "mind")
        }
    }

    private fun key(text: String) = commands.parse(text).takeIf { it.size == 1 }?.first()?.let { it.id + it.arguments.toSortedMap().toString().lowercase() }

    suspend fun accept(habit: Habit) = dao.update(habit.copy(state = HabitState.ACCEPTED.name))
    /** Kept as one line without times, so that it is never offered again. */
    suspend fun never(habit: Habit) = dao.update(habit.copy(state = HabitState.NEVER.name, times = "", places = ""))
    suspend fun delete(habit: Habit) = dao.delete(habit.id)
    suspend fun deleteAll() = dao.deleteProfile(profile.id.value)

    companion object {
        const val ENOUGH = 3
        private const val MOST = 12
        private const val WINDOW_MINUTES = 45
        private const val NEAR_METERS = 200f
        private const val KEPT_MILLIS = 21 * 24 * 60 * 60_000L

        /** On at least three different days, at about the same time or at the same saved place. */
        fun pattern(habit: Habit, zone: ZoneId = ZoneId.systemDefault()): Pattern? {
            val all = habit.at.map { Instant.ofEpochMilli(it).atZone(zone) }
            if (all.size < ENOUGH) return null
            fun minutes(time: LocalTime) = time.toSecondOfDay() / 60
            fun apart(a: Int, b: Int) = abs(a - b).let { minOf(it, 1440 - it) }
            val last = minutes(all.last().toLocalTime())
            val near = all.filter { apart(minutes(it.toLocalTime()), last) <= WINDOW_MINUTES }
            if (near.distinctBy { it.toLocalDate() }.size >= ENOUGH) {
                // The middle, counted around the last time, so that 23:50 and 00:10 do not become noon.
                val middle = near.map { (minutes(it.toLocalTime()) - last + 720 + 1440) % 1440 - 720 }.sorted().let { it[it.size / 2] }
                val round = ((last + middle + 1440) % 1440).let { (it + 2) / 5 * 5 % 1440 }
                return Pattern(LocalTime.of(round / 60, round % 60))
            }
            val place = habit.where.lastOrNull().orEmpty()
            if (place.isNotEmpty() && all.zip(habit.where).filter { it.second == place }.distinctBy { it.first.toLocalDate() }.size >= ENOUGH) return Pattern(place = place)
            return null
        }
    }
}
