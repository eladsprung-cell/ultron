package app.ultron.assistant.core.handy

import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import app.ultron.assistant.core.action.LocalizedText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters
import java.util.Date

/**
 * The weekly Torah portion by the order of Israel, worked out on the phone. The portions between two fixed weeks are read one
 * each Shabbat, and known pairs are read together when there are too few weeks: "Tzav" is before Passover in a plain year,
 * "Devarim" is on or before the 9th of Av, and "Ha'azinu" before Sukkot. The test compares 22 years with the Hebcal library.
 */
object Portions {
    private val NAMES = """
        בראשית|Bereshit,נח|Noach,לך לך|Lech-Lecha,וירא|Vayera,חיי שרה|Chayei Sara,תולדות|Toldot,ויצא|Vayetzei,וישלח|Vayishlach,וישב|Vayeshev,מקץ|Miketz,ויגש|Vayigash,ויחי|Vayechi,
        שמות|Shemot,וארא|Vaera,בא|Bo,בשלח|Beshalach,יתרו|Yitro,משפטים|Mishpatim,תרומה|Terumah,תצווה|Tetzaveh,כי תשא|Ki Tisa,ויקהל|Vayakhel,פקודי|Pekudei,
        ויקרא|Vayikra,צו|Tzav,שמיני|Shmini,תזריע|Tazria,מצורע|Metzora,אחרי מות|Achrei Mot,קדושים|Kedoshim,אמור|Emor,בהר|Behar,בחוקותי|Bechukotai,
        במדבר|Bamidbar,נשא|Nasso,בהעלותך|Beha'alotcha,שלח לך|Sh'lach,קורח|Korach,חוקת|Chukat,בלק|Balak,פנחס|Pinchas,מטות|Matot,מסעי|Masei,
        דברים|Devarim,ואתחנן|Vaetchanan,עקב|Eikev,ראה|Re'eh,שופטים|Shoftim,כי תצא|Ki Teitzei,כי תבוא|Ki Tavo,ניצבים|Nitzavim,וילך|Vayeilech,האזינו|Ha'azinu
    """.trimIndent().replace("\n", "").split(',').map { it.trim().split('|').let { (hebrew, english) -> LocalizedText(hebrew, english) } }

    // The first of each pair, in the order in which the pairs are joined.
    private const val VAYAKHEL = 21; private const val TZAV = 24; private const val TAZRIA = 26; private const val ACHREI = 28; private const val BEHAR = 31
    private const val MATOT = 41; private const val DEVARIM = 43; private const val NITZAVIM = 50; private const val LAST = 52

    private fun calendar(day: LocalDate) = HebrewCalendar(TimeZone.GMT_ZONE).apply { time = Date(day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()) }
    private fun day(year: Int, month: Int, number: Int): LocalDate = HebrewCalendar(TimeZone.GMT_ZONE).run { clear(); set(year, month, number, 12, 0); java.time.Instant.ofEpochMilli(timeInMillis).atZone(ZoneOffset.UTC).toLocalDate() }

    /** A holiday that has its own reading. */
    private fun holiday(day: LocalDate): Boolean = calendar(day).let {
        val number = it.get(HebrewCalendar.DAY_OF_MONTH)
        when (it.get(HebrewCalendar.MONTH)) { HebrewCalendar.TISHRI -> number in setOf(1, 2, 10) || number in 15..22; HebrewCalendar.NISAN -> number in 15..21; HebrewCalendar.SIVAN -> number == 6; else -> false }
    }

    private fun read(weeks: List<LocalDate>, portions: IntRange, vararg pairs: Int): Map<LocalDate, List<Int>> {
        val joined = pairs.take((portions.count() - weeks.size).coerceAtLeast(0))
        return weeks.zip(portions.filter { it - 1 !in joined }.map { if (it in joined) listOf(it, it + 1) else listOf(it) }).toMap()
    }

    private fun year(year: Int): Map<LocalDate, List<Int>> {
        val first = day(year, HebrewCalendar.TISHRI, 23).with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        val passover = day(year, HebrewCalendar.NISAN, 15); val av = day(year, HebrewCalendar.AV, 9); val end = day(year + 1, HebrewCalendar.TISHRI, 15)
        val all = generateSequence(first) { it.plusWeeks(1) }.takeWhile { it < end }.filterNot(::holiday).toList()
        val summer = all.filter { it > av }
        val start = if ((year * 7 + 1) % 19 < 7) read(all.filter { it <= av }, 0..DEVARIM, MATOT)
        else read(all.filter { it < passover }, 0..TZAV, VAYAKHEL) + read(all.filter { it > passover && it <= av }, TZAV + 1..DEVARIM, TAZRIA, ACHREI, MATOT, BEHAR)
        return start + read(summer, DEVARIM + 1..LAST, NITZAVIM)
    }

    /** The portion of the Shabbat that is on or after [day], or null when a holiday has its own reading. */
    fun of(day: LocalDate): LocalizedText? {
        val shabbat = day.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)); val now = calendar(shabbat).get(HebrewCalendar.YEAR)
        val found = (year(now)[shabbat] ?: year(now - 1)[shabbat]) ?: return null
        return LocalizedText(found.joinToString("-") { NAMES[it].hebrew }, found.joinToString("-") { NAMES[it].english })
    }
}
