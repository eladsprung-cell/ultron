package app.ultron.assistant.core.handy

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

/** One day the user waits for. [yearly] for a birthday, which starts again. */
data class Countdown(val name: String, val at: LocalDateTime, val yearly: Boolean = false)

/** The countdowns of the person who uses the phone now. Kept in the settings, so that they are in the backup. */
@Singleton
class Countdowns @Inject constructor(private val settings: SettingsStore, private val now: Now) {
    fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    val all = settings.settings.map { if (it.countdownsOn) coming(read(it.countdowns) + kept(it), moment()) else emptyList() }
    suspend fun allNow(): List<Countdown> = settings.current().let { coming(read(it.countdowns) + kept(it), moment()) }
    suspend fun find(name: String): Countdown? = allNow().let { all -> all.find { it.name.equals(name, true) } ?: NameMatcher.find(name, all) { listOf(it.name) }.firstOrNull() }
    suspend fun add(one: Countdown) = settings.update { it.copy(countdowns = write(read(it.countdowns).filterNot { old -> old.name.equals(one.name, true) } + one)) }
    /** Dates that come back every year and asked for a countdown. */
    private fun kept(set: app.ultron.assistant.core.settings.UltronSettings) = if (!set.datesOn) emptyList() else KeptDates.read(set.keptDates).filter { it.count }.map { Countdown(it.name, it.next(moment().toLocalDate()).atStartOfDay()) }
    suspend fun remove(name: String) = settings.update { it.copy(countdowns = write(read(it.countdowns).filterNot { old -> old.name == name }), keptDates = KeptDates.write(KeptDates.read(it.keptDates).map { old -> if (old.name == name) old.copy(count = false) else old })) }

    companion object {
        const val MOST = 30
        fun read(lines: String): List<Countdown> = lines.lines().mapNotNull { line ->
            val part = line.split('\t').takeIf { it.size == 3 } ?: return@mapNotNull null
            runCatching { Countdown(part[2], LocalDateTime.parse(part[0]), part[1] == "yearly") }.getOrNull()
        }
        fun write(all: List<Countdown>) = all.takeLast(MOST).joinToString("\n") { "${it.at}\t${if (it.yearly) "yearly" else "once"}\t${it.name.replace(Regex("\\s+"), " ").trim().take(60)}" }

        /** The next time of each, nearest first. A day that has passed is gone. */
        fun coming(all: List<Countdown>, now: LocalDateTime): List<Countdown> = all.mapNotNull { one ->
            when {
                one.at.toLocalDate() >= now.toLocalDate() -> one
                one.yearly -> one.copy(at = generateSequence(1L) { it + 1 }.map { one.at.plusYears(it) }.first { it.toLocalDate() >= now.toLocalDate() })
                else -> null
            }
        }.sortedBy { it.at }

        /** Days for a far date, hours and minutes in the last day. A date without a time starts at midnight. */
        fun left(at: LocalDateTime, now: LocalDateTime): LocalizedText {
            val minutes = Duration.between(now, at).toMinutes()
            val days = ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
            fun hours(count: Long) = when (count) { 1L -> LocalizedText("שעה", "1 hour"); 2L -> LocalizedText("שעתיים", "2 hours"); else -> LocalizedText("$count שעות", "$count hours") }
            fun minute(count: Long) = if (count == 1L) LocalizedText("דקה", "1 minute") else LocalizedText("$count דקות", "$count minutes")
            return when {
                minutes <= 0 -> LocalizedText("זה היום", "it is today")
                minutes < 60 -> minute(minutes).let { LocalizedText("עוד ${it.hebrew}", "${it.english} left") }
                minutes < 24 * 60 -> { val h = hours(minutes / 60); val m = minutes % 60; if (m == 0L) LocalizedText("עוד ${h.hebrew}", "${h.english} left") else minute(m).let { LocalizedText("עוד ${h.hebrew} ו${if (m == 1L) "" else "-"}${it.hebrew}", "${h.english} and ${it.english} left") } }
                days == 1L -> LocalizedText("מחר", "tomorrow")
                days == 2L -> LocalizedText("עוד יומיים", "2 days left")
                else -> LocalizedText("עוד $days ימים", "$days days left")
            }
        }
    }
}
