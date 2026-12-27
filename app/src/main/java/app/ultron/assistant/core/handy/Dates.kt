package app.ultron.assistant.core.handy

import android.icu.text.SimpleDateFormat
import android.icu.text.TimeZoneNames
import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.names.NameMatcher
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Dates, the sun and the moon, worked out on the phone. */
object Dates {
    /** Sunrise and sunset by the method of the US weather service (NOAA). Null where the sun does not rise or set. */
    fun sun(day: LocalDate, latitude: Double, longitude: Double, zone: ZoneId): Pair<LocalTime, LocalTime>? {
        fun at(rising: Boolean): LocalTime? {
            var minutes = 720.0
            repeat(3) { // Each round uses the sun's place at the moment that the last round found.
                val century = (day.toEpochDay() + 2440587.5 + minutes / 1440 - 2451545) / 36525
                val mean = Math.toRadians((280.46646 + century * (36000.76983 + century * 0.0003032)) % 360)
                val anomaly = Math.toRadians(357.52911 + century * (35999.05029 - 0.0001537 * century))
                val round = 0.016708634 - century * (0.000042037 + 0.0000001267 * century)
                val centre = sin(anomaly) * (1.914602 - century * 0.004817) + sin(2 * anomaly) * 0.019993 + sin(3 * anomaly) * 0.000289
                val shown = Math.toRadians(Math.toDegrees(mean) + centre - 0.00569 - 0.00478 * sin(Math.toRadians(125.04 - 1934.136 * century)))
                val tilt = Math.toRadians(23.439291 - century * 0.0130042 + 0.00256 * cos(Math.toRadians(125.04 - 1934.136 * century)))
                val height = kotlin.math.asin(sin(tilt) * sin(shown))
                val y = tan(tilt / 2).let { it * it }
                val equation = 4 * Math.toDegrees(y * sin(2 * mean) - 2 * round * sin(anomaly) + 4 * round * y * sin(anomaly) * cos(2 * mean) - 0.5 * y * y * sin(4 * mean) - 1.25 * round * round * sin(2 * anomaly))
                val lat = Math.toRadians(latitude)
                val angle = cos(Math.toRadians(90.833)) / (cos(lat) * cos(height)) - tan(lat) * tan(height)
                if (angle !in -1.0..1.0) return null
                val half = Math.toDegrees(acos(angle))
                minutes = 720 - 4 * (longitude + if (rising) half else -half) - equation
            }
            return day.atStartOfDay().toInstant(ZoneOffset.UTC).plusSeconds((minutes * 60).toLong()).atZone(zone).toLocalTime().plusSeconds(30).withSecond(0).withNano(0)
        }
        return (at(true) ?: return null) to (at(false) ?: return null)
    }

    private const val MONTH = 29.530588853

    /** 0 is a new moon and 0.5 a full moon. Right to within about half a day. */
    fun moon(moment: Instant): Double = ((moment.epochSecond - 947182440L) / 86_400.0 / MONTH).let { it - floor(it) }

    fun moonName(phase: Double): LocalizedText = when ((phase * 8 + 0.5).toInt() % 8) {
        0 -> LocalizedText("מולד הירח, כמעט לא רואים אותו", "a new moon, almost invisible")
        1 -> LocalizedText("סהר דק שהולך וגדל", "a thin, growing crescent")
        2 -> LocalizedText("חצי ירח שהולך וגדל", "a growing half moon")
        3 -> LocalizedText("ירח כמעט מלא, הולך וגדל", "almost full, and growing")
        4 -> LocalizedText("ירח מלא", "a full moon")
        5 -> LocalizedText("ירח כמעט מלא, הולך וקטן", "just past full, and shrinking")
        6 -> LocalizedText("חצי ירח שהולך וקטן", "a shrinking half moon")
        else -> LocalizedText("סהר דק שהולך וקטן", "a thin, shrinking crescent")
    }

    fun daysToFullMoon(phase: Double): Int = (((0.5 - phase + 1) % 1) * MONTH).let { Math.round(it).toInt() }

    // ---- the Hebrew calendar

    private fun noon(day: LocalDate) = Date(day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli())
    private fun calendar(day: LocalDate) = HebrewCalendar(TimeZone.GMT_ZONE).apply { time = noon(day) }

    fun hebrew(day: LocalDate): LocalizedText {
        fun write(pattern: String, locale: String) = SimpleDateFormat(pattern, ULocale(locale)).apply { timeZone = TimeZone.GMT_ZONE }.format(noon(day))
        return LocalizedText(write("d בMMMM y", "he@calendar=hebrew;numbers=hebr"), write("d MMMM y", "en@calendar=hebrew"))
    }

    private class Holiday(val month: Int, val day: Int, val name: LocalizedText, vararg val words: String)

    private val HOLIDAYS = listOf(
        Holiday(HebrewCalendar.TISHRI, 1, LocalizedText("ראש השנה", "Rosh Hashanah"), "rosh hashana", "jewish new year"),
        Holiday(HebrewCalendar.TISHRI, 10, LocalizedText("יום כיפור", "Yom Kippur"), "יום הכיפורים", "כיפור"),
        Holiday(HebrewCalendar.TISHRI, 15, LocalizedText("סוכות", "Sukkot"), "חג הסוכות"),
        Holiday(HebrewCalendar.TISHRI, 22, LocalizedText("שמחת תורה", "Simchat Torah")),
        Holiday(HebrewCalendar.KISLEV, 25, LocalizedText("חנוכה", "Hanukkah"), "chanukah", "hanukah", "hannukah"),
        Holiday(HebrewCalendar.SHEVAT, 15, LocalizedText("ט\"ו בשבט", "Tu BiShvat"), "טו בשבט", "tu bishvat"),
        Holiday(HebrewCalendar.ADAR, 14, LocalizedText("פורים", "Purim")),
        Holiday(HebrewCalendar.NISAN, 15, LocalizedText("פסח", "Passover"), "pesach", "ליל הסדר"),
        Holiday(HebrewCalendar.IYAR, 18, LocalizedText("ל\"ג בעומר", "Lag BaOmer"), "לג בעומר"),
        Holiday(HebrewCalendar.SIVAN, 6, LocalizedText("שבועות", "Shavuot"), "חג השבועות"),
    )

    /** The holiday on which buses and trains rest, when [day] is one or its eve. */
    fun restDay(day: LocalDate): LocalizedText? = listOf(day, day.plusDays(1)).firstNotNullOfOrNull { one ->
        calendar(one).let { it.get(HebrewCalendar.MONTH) to it.get(HebrewCalendar.DAY_OF_MONTH) }.let { (month, number) ->
            when (month) {
                HebrewCalendar.TISHRI -> when (number) { 1, 2 -> "ראש השנה" to "Rosh Hashanah"; 10 -> "יום כיפור" to "Yom Kippur"; 15 -> "סוכות" to "Sukkot"; 22 -> "שמחת תורה" to "Simchat Torah"; else -> null }
                HebrewCalendar.NISAN -> when (number) { 15 -> "פסח" to "Passover"; 21 -> "שביעי של פסח" to "the last day of Passover"; else -> null }
                HebrewCalendar.SIVAN -> if (number == 6) "שבועות" to "Shavuot" else null
                else -> null
            }
        }?.let { LocalizedText(it.first, it.second) }
    }

    private val JANUARY = Regex("""(?:the )?new year(?:'?s)?(?: day)?|(?:ה?שנה |ראש השנה )?האזרחית(?: החדשה)?|השנה החדשה הלועזית""", RegexOption.IGNORE_CASE)
    /** Their dates move so that they do not touch Shabbat, so they are asked day by day. */
    private val NATIONAL = listOf("""עצמאות|independence day""", """השואה|holocaust""", """הזיכרון|memorial day""").map { Regex(it, RegexOption.IGNORE_CASE) }

    /** Israel moves these days away from Shabbat. */
    internal fun national(day: LocalDate): LocalizedText? {
        fun moved(month: Int, number: Int, shift: (DayOfWeek) -> Long) = (-2L..2L).any { off ->
            day.minusDays(off).let { real -> calendar(real).let { it.get(HebrewCalendar.MONTH) == month && it.get(HebrewCalendar.DAY_OF_MONTH) == number } && shift(real.dayOfWeek) == off }
        }
        val independence: (DayOfWeek) -> Long = { when (it) { DayOfWeek.FRIDAY -> -1; DayOfWeek.SATURDAY -> -2; DayOfWeek.MONDAY -> 1; else -> 0 } }
        return when {
            moved(HebrewCalendar.NISAN, 27) { when (it) { DayOfWeek.FRIDAY -> -1; DayOfWeek.SUNDAY -> 1; else -> 0 } } -> LocalizedText("יום השואה", "Holocaust Remembrance Day")
            moved(HebrewCalendar.IYAR, 5, independence) -> LocalizedText("יום העצמאות", "Independence Day")
            moved(HebrewCalendar.IYAR, 4) { independence(it.plus(1)) } -> LocalizedText("יום הזיכרון", "Memorial Day")
            else -> null
        }
    }

    /** The next first day of a holiday, counting today. */
    fun holiday(name: String, today: LocalDate): Pair<LocalizedText, LocalDate>? {
        // In Hebrew "ראש השנה" is the Jewish one, and in English "New Year" is January 1.
        if (JANUARY.matches(name.trim())) return LocalizedText("השנה האזרחית החדשה", "New Year") to LocalDate.of(if (today.dayOfYear == 1) today.year else today.year + 1, 1, 1)
        NATIONAL.find { it.containsMatchIn(name) }?.let { asked ->
            return (0L..400L).asSequence().map(today::plusDays).mapNotNull { day -> national(day)?.takeIf { asked.containsMatchIn(it.hebrew) }?.let { it to day } }.first()
        }
        val found = NameMatcher.find(name, HOLIDAYS) { listOf(it.name.hebrew, it.name.english) + it.words }.firstOrNull() ?: return null
        return found.name to next(found, today)
    }

    fun nextHoliday(today: LocalDate): Pair<LocalizedText, LocalDate> = HOLIDAYS.map { it.name to next(it, today) }.minBy { it.second }

    private fun next(holiday: Holiday, today: LocalDate): LocalDate = (0L..400L).asSequence().map(today::plusDays).first { day ->
        calendar(day).let { it.get(HebrewCalendar.MONTH) == holiday.month && it.get(HebrewCalendar.DAY_OF_MONTH) == holiday.day }
    }

    // ---- time in other places

    /** Cities and countries that are not in the names of the time zones. */
    private val MORE = mapOf(
        "Asia/Jerusalem" to "tel aviv,haifa,eilat,israel,תל אביב,חיפה,אילת,ישראל", "America/New_York" to "boston,miami,washington,orlando,atlanta,בוסטון,מיאמי,וושינגטון,אורלנדו",
        "America/Los_Angeles" to "san francisco,las vegas,seattle,california,סן פרנסיסקו,לאס וגאס,סיאטל,קליפורניה,לוס אנגלס", "America/Chicago" to "houston,dallas,texas,יוסטון,דאלאס,טקסס",
        "Europe/London" to "england,uk,britain,manchester,אנגליה,בריטניה,מנצסטר", "Europe/Madrid" to "barcelona,spain,ברצלונה,ספרד", "Europe/Rome" to "milan,venice,italy,מילאנו,ונציה,איטליה",
        "Europe/Berlin" to "munich,frankfurt,germany,מינכן,פרנקפורט,גרמניה", "Europe/Paris" to "france,nice,צרפת,ניס", "Europe/Athens" to "greece,יוון", "Europe/Amsterdam" to "holland,netherlands,הולנד",
        "Asia/Kolkata" to "india,mumbai,delhi,new delhi,הודו,מומבאי,דלהי,ניו דלהי", "Asia/Shanghai" to "china,beijing,סין,בייגינג", "Asia/Tokyo" to "japan,יפן", "Asia/Bangkok" to "thailand,phuket,תאילנד,פוקט",
        "Asia/Makassar" to "bali,באלי", "Asia/Dubai" to "abu dhabi,emirates,אבו דאבי,האמירויות", "Europe/Istanbul" to "turkey,antalya,טורקיה,אנטליה", "Asia/Seoul" to "korea,south korea,קוריאה",
        "Europe/Moscow" to "russia,רוסיה", "Europe/Kyiv" to "ukraine,kiev,אוקראינה,קייב", "Asia/Nicosia" to "cyprus,קפריסין", "America/Toronto" to "canada,montreal,קנדה,מונטריאול",
    ).flatMap { (zone, names) -> names.split(',').map { it to zone } }.toMap()

    private val zones by lazy {
        val names = TimeZoneNames.getInstance(ULocale("he"))
        ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") && !it.startsWith("US/") }.sorted()
            .map { id -> id to listOfNotNull(id.substringAfterLast('/').replace('_', ' ').lowercase(), names.getExemplarLocationName(id)) }
    }

    fun zone(city: String): ZoneId? {
        val wanted = city.trim().lowercase().replace(Regex("['’׳\"]"), "")
        (MORE[wanted] ?: zones.firstOrNull { (_, names) -> names.any { it.replace(Regex("['’׳\"]"), "") == wanted } }?.first)?.let { return ZoneId.of(it) }
        return NameMatcher.find(wanted, zones) { it.second }.singleOrNull()?.let { ZoneId.of(it.first) }
    }
}
