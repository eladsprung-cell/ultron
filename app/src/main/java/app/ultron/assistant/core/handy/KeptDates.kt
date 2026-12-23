package app.ultron.assistant.core.handy

import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** A date that comes back every year. [month] is 1-12, or the month of the Hebrew calendar as Android counts it. [told] is the last day it was spoken about. */
data class KeptDate(val name: String, val hebrew: Boolean, val month: Int, val day: Int, val remind: Boolean, val count: Boolean, val told: LocalDate? = null) {
    /** The next time, today included. A date that a year does not have moves to the day after. */
    fun next(today: LocalDate): LocalDate = if (!hebrew) generateSequence(today.year) { it + 1 }.map { year -> LocalDate.of(year, month, 1).plusDays(day - 1L) }.first { it >= today } else {
        val year = HebrewCalendar(TimeZone.GMT_ZONE).apply { time = Date(noon(today)) }.get(HebrewCalendar.YEAR)
        (year..year + 2).map { inYear(it) }.first { it >= today }
    }
    private fun inYear(year: Int): LocalDate {
        val leap = (7 * year + 1) % 19 < 7
        // In a leap year a plain Adar is the second one. In a plain year there is only one.
        val here = if (!leap && month == HebrewCalendar.ADAR_1) HebrewCalendar.ADAR else month
        val start = HebrewCalendar(TimeZone.GMT_ZONE).apply { clear(); set(year, here, 1, 12, 0, 0) }
        return Instant.ofEpochMilli(start.timeInMillis).atZone(ZoneOffset.UTC).toLocalDate().plusDays(day - 1L)
    }
    private fun noon(day: LocalDate) = day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
}

/** The dates that this person told Ultron. In the settings, so that they are in the backup. */
@Singleton
class KeptDates @Inject constructor(private val settings: SettingsStore, private val now: Now) {
    fun moment(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())
    suspend fun allNow() = read(settings.current().keptDates)
    suspend fun save(one: KeptDate) = settings.update { it.copy(keptDates = write(read(it.keptDates).filterNot { old -> old.name.equals(one.name, true) } + one)) }
    suspend fun remove(name: String) = settings.update { it.copy(keptDates = write(read(it.keptDates).filterNot { old -> old.name == name })) }
    suspend fun find(said: String): KeptDate? = allNow().let { all -> all.find { same(it.name, said) } ?: all.filter { one -> plain(one.name).containsAll(plain(said)) && plain(said).isNotEmpty() }.singleOrNull() }

    /** What to say now: a few days before, and on the day. Each of them once. */
    suspend fun due(time: LocalDateTime): List<Pair<KeptDate, LocalDate>> {
        if (time.toLocalTime() < AT) return emptyList()
        val today = time.toLocalDate()
        val all = allNow().filter { it.remind && it.told != today }.map { it to it.next(today) }.filter { (one, next) -> next == today || today >= next.minusDays(BEFORE) && (one.told == null || one.told < next.minusDays(BEFORE)) }
        all.forEach { (one, _) -> save(one.copy(told = today)) }
        return all
    }
    suspend fun next(time: LocalDateTime): LocalDateTime? {
        val from = if (time.toLocalTime() < AT) time.toLocalDate() else time.toLocalDate().plusDays(1)
        return allNow().filter { it.remind }.flatMap { val at = it.next(from); listOf(at, at.minusDays(BEFORE)) }.filter { it >= from }.minOrNull()?.atTime(AT)
    }

    companion object {
        const val BEFORE = 3L
        const val MOST = 60
        private val AT = LocalTime.of(9, 0)
        private val SMALL = setOf("the", "our", "my", "is", "of", "date", "שלי", "שלנו", "של", "ה", "את")
        private fun plain(text: String) = text.lowercase().replace(Regex("['’]s?(?=\\s|$)"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in SMALL }.map { if (it.length > 3 && it.endsWith("s")) it.dropLast(1) else it }.toSet()
        private fun same(a: String, b: String) = a.equals(b.trim(), true) || plain(a) == plain(b) && plain(a).isNotEmpty()

        fun read(lines: String): List<KeptDate> = lines.lines().mapNotNull { line ->
            val part = line.split('\t').takeIf { it.size == 7 } ?: return@mapNotNull null
            runCatching {
                KeptDate(part[6].take(60), part[0] == "hebrew", part[1].toInt(), part[2].toInt().also { require(it in 1..31) }, part[3] == "1", part[4] == "1", part[5].ifEmpty { null }?.let(LocalDate::parse))
                    .also { require(it.month in if (it.hebrew) 0..12 else 1..12) }
            }.getOrNull()
        }
        fun write(all: List<KeptDate>) = all.takeLast(MOST).joinToString("\n") { "${if (it.hebrew) "hebrew" else "regular"}\t${it.month}\t${it.day}\t${if (it.remind) 1 else 0}\t${if (it.count) 1 else 0}\t${it.told ?: ""}\t${it.name.replace(Regex("\\s+"), " ").trim().take(60)}" }

        private val MONTHS = listOf(
            HebrewCalendar.TISHRI to "תשרי|tishrei|tishri", HebrewCalendar.HESHVAN to "חשוון|חשון|מרחשוון|מרחשון|cheshvan|heshvan", HebrewCalendar.KISLEV to "כסלו|kislev", HebrewCalendar.TEVET to "טבת|tevet|teves",
            HebrewCalendar.SHEVAT to "שבט|shvat|shevat", HebrewCalendar.ADAR_1 to "אדר א|אדר ראשון|adar 1|adar i|first adar", HebrewCalendar.ADAR to "אדר ב|אדר שני|אדר|adar 2|adar ii|second adar|adar", HebrewCalendar.NISAN to "ניסן|nisan|nissan",
            HebrewCalendar.IYAR to "אייר|איר|iyar|iyyar", HebrewCalendar.SIVAN to "סיוון|סיון|sivan", HebrewCalendar.TAMUZ to "תמוז|tammuz|tamuz", HebrewCalendar.AV to "מנחם אב|אב|av", HebrewCalendar.ELUL to "אלול|elul",
        )
        private val LETTERS = "אבגדהוזחטיכל".toList().zip(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30)).toMap()

        /** "ט״ו בשבט", "3 באדר", "14 Nisan". Null when it is not a day of the Hebrew calendar. */
        fun hebrewDay(said: String): Pair<Int, Int>? {
            val text = said.lowercase().replace(Regex("[\"'׳״’`]"), "").replace(Regex("[,.]"), " ").trim()
            for ((month, names) in MONTHS) {
                val name = Regex("(?:^|\\s)(?:ב|ל)?(?:$names)(?=\\s|$)").find(text) ?: continue
                val rest = (text.removeRange(name.range)).split(Regex("\\s+")).map { it.removeSuffix("th").removeSuffix("st").removeSuffix("nd").removeSuffix("rd") }.filter { it.isNotEmpty() && it !in setOf("of", "the", "on", "in", "בחודש", "חודש") }
                val word = rest.singleOrNull() ?: continue
                val day = word.toIntOrNull() ?: number(word) ?: number(word.removePrefix("ב")) ?: word.removePrefix("ב").toIntOrNull() ?: continue
                if (day in 1..30) return month to day
            }
            return null
        }
        private fun number(word: String): Int? = if (word.length !in 1..2 || word.any { it !in LETTERS }) null else word.sumOf { LETTERS.getValue(it) }.takeIf { it in 1..30 && (word.length == 1 || LETTERS.getValue(word[0]) > LETTERS.getValue(word[1])) }

        fun shown(one: KeptDate, today: LocalDate): LocalizedText = one.next(today).let { next ->
            val regular = LocalizedText("${next.dayOfMonth}.${next.monthValue}", "${next.month.name.lowercase().replaceFirstChar(Char::titlecase)} ${next.dayOfMonth}")
            if (!one.hebrew) regular else Dates.hebrew(next).let { LocalizedText("${it.hebrew} (${regular.hebrew})", "${it.english} (${regular.english})") }
        }
    }
}
