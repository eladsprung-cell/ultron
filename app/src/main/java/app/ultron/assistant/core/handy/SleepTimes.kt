package app.ultron.assistant.core.handy

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** When the phone was put down for the night, and when it was used again. Only these two times are kept. */
data class Night(val day: LocalDate, val from: LocalDateTime, val to: LocalDateTime)

/** Notices when the phone rests at night, from Android's own list of unlocks and screen times. No microphone, and nothing changes without a yes. */
@Singleton
class SleepTimes @Inject constructor(@param:ApplicationContext private val context: Context, private val settings: SettingsStore, private val device: DeviceState, private val gate: Gate, private val now: Now) {
    /** Hours that should be offered as quiet hours, or null. */
    suspend fun look(): Pair<Int, Int>? {
        val set = settings.current()
        if (!set.sleepLearn || gate.kids || !device.isGranted(AppPermission.USAGE)) return null
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
        // Until the afternoon somebody may still be asleep.
        if (time.hour < END) return null
        val today = time.toLocalDate()
        val kept = read(set.sleepNights).filter { it.day > today.minusDays(14) }
        // Android keeps its list for a few days, so days that were missed can still be added.
        val new = (0L..5L).map(today::minusDays).filter { day -> kept.none { it.day == day } }.mapNotNull { day -> night(events(day), day) }
        val all = (kept + new).sortedBy { it.day }
        if (new.isNotEmpty()) settings.update { it.copy(sleepNights = write(all)) }
        val usual = usual(all) ?: return null
        val (asked, on) = set.sleepAsked.split('@').let { it[0] to it.getOrNull(1)?.toLongOrNull() }
        val said = asked.split('-').mapNotNull(String::toIntOrNull)
        // Asked once. Again only when the nights really moved, and not more than once in two weeks.
        if (said.size == 2 && (hours(said[0], usual.first) < 2 && hours(said[1], usual.second) < 2 || on != null && today.toEpochDay() - on < 14)) return null
        if (set.quietFrom != set.quietTo && hours(set.quietFrom, usual.first) < 1 && hours(set.quietTo, usual.second) < 1) return null
        return usual
    }

    suspend fun asked(hours: Pair<Int, Int>) = settings.update { it.copy(sleepAsked = "${hours.first}-${hours.second}@${LocalDate.now().toEpochDay()}") }

    private suspend fun events(day: LocalDate): List<Pair<LocalDateTime, Boolean>> = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        fun LocalDateTime.millis() = atZone(zone).toInstant().toEpochMilli()
        val found = mutableListOf<Pair<LocalDateTime, Boolean>>()
        try {
            val all = context.getSystemService(UsageStatsManager::class.java).queryEvents(day.minusDays(1).atTime(BEGIN, 0).millis(), day.atTime(END, 0).millis()) ?: return@withContext found
            val one = UsageEvents.Event()
            while (all.getNextEvent(one)) {
                val used = when (one.eventType) { UsageEvents.Event.KEYGUARD_HIDDEN -> true; UsageEvents.Event.SCREEN_NON_INTERACTIVE -> false; else -> continue }
                found += LocalDateTime.ofInstant(Instant.ofEpochMilli(one.timeStamp), zone) to used
            }
        } catch (_: RuntimeException) { /* The permission was just taken away. */ }
        found
    }

    companion object {
        private const val BEGIN = 19; private const val END = 15
        /** A look at the clock in the middle of the night is not the morning. */
        private const val GLANCE = 3L

        fun hours(a: Int, b: Int) = abs(a - b).let { minOf(it, 24 - it) }

        /** The longest rest of the night that ends on [day]. True means that the phone was unlocked, false that its screen went off. */
        internal fun night(events: List<Pair<LocalDateTime, Boolean>>, day: LocalDate): Night? {
            val uses = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            var start: LocalDateTime? = null
            for ((time, used) in events.sortedBy { it.first }) if (used) { if (start == null) start = time } else { start?.let { uses += it to time }; start = null }
            start?.let { uses += it to it.plusMinutes(GLANCE) }
            val real = uses.filter { ChronoUnit.MINUTES.between(it.first, it.second) >= GLANCE }
            return real.zipWithNext { a, b -> Night(day, a.second, b.first) }
                .filter { it.from < day.atTime(7, 0) && ChronoUnit.MINUTES.between(it.from, it.to) in 180..840 }
                .maxByOrNull { ChronoUnit.MINUTES.between(it.from, it.to) }
        }

        /** The middle of the last week, when most of its nights are alike. */
        internal fun usual(nights: List<Night>): Pair<Int, Int>? {
            val last = nights.takeLast(7); if (last.size < 6) return null
            fun middle(of: (Night) -> LocalDateTime): Int? {
                val minutes = last.map { ChronoUnit.MINUTES.between(it.day.minusDays(1).atTime(12, 0), of(it)) }.sorted()
                val mid = minutes[minutes.size / 2]
                return if (minutes.count { abs(it - mid) <= 120 } * 10 >= minutes.size * 7) (((mid + 30) / 60 + 12) % 24).toInt() else null
            }
            val from = middle(Night::from) ?: return null; val to = middle(Night::to) ?: return null
            return if (from == to) null else from to to
        }

        fun read(text: String) = text.split(';').mapNotNull { row -> runCatching { row.split('|').let { Night(LocalDate.parse(it[0]), LocalDateTime.parse(it[1]), LocalDateTime.parse(it[2])) } }.getOrNull() }
        fun write(nights: List<Night>) = nights.joinToString(";") { "${it.day}|${it.from.truncatedTo(ChronoUnit.MINUTES)}|${it.to.truncatedTo(ChronoUnit.MINUTES)}" }
    }
}
