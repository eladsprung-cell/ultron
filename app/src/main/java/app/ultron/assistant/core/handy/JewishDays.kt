package app.ultron.assistant.core.handy

import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.looks.Festive
import app.ultron.assistant.core.looks.Holiday
import app.ultron.assistant.core.names.NameMatcher
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import kotlin.math.abs

/** A place on the map with the custom of when candles are lit there. */
data class SkyPlace(val name: LocalizedText, val latitude: Double, val longitude: Double, val zone: ZoneId)

/** One Shabbat, one holiday, or several that touch each other. */
data class RestTime(val name: LocalizedText, val candles: LocalDateTime, val end: LocalDateTime)
data class Fast(val name: LocalizedText, val start: LocalDateTime, val end: LocalDateTime)

/** Shabbat, holidays and fasts by the calendar of Israel, worked out on the phone. Sources and customs: docs/JEWISH_CALENDAR.md. */
object JewishDays {
    private const val NIGHT = 8.5
    private const val FAST_END = 7.083
    private const val DAWN = 16.1

    private val ISRAEL: ZoneId = ZoneId.of("Asia/Jerusalem")
    val JERUSALEM = SkyPlace(LocalizedText("ירושלים", "Jerusalem"), 31.778, 35.235, ISRAEL)
    private fun city(hebrew: String, english: String, latitude: Double, longitude: Double) = SkyPlace(LocalizedText(hebrew, english), latitude, longitude, ISRAEL)
    /** Known without internet. */
    private val CITIES = listOf(
        JERUSALEM, city("תל אביב", "Tel Aviv", 32.08, 34.78), city("חיפה", "Haifa", 32.81, 34.99), city("באר שבע", "Beersheba", 31.25, 34.79), city("אילת", "Eilat", 29.56, 34.95),
        city("אשדוד", "Ashdod", 31.80, 34.65), city("אשקלון", "Ashkelon", 31.67, 34.57), city("נתניה", "Netanya", 32.33, 34.86), city("ראשון לציון", "Rishon LeZion", 31.97, 34.79),
        city("פתח תקווה", "Petah Tikva", 32.09, 34.89), city("חולון", "Holon", 32.02, 34.77), city("בני ברק", "Bnei Brak", 32.08, 34.83), city("רמת גן", "Ramat Gan", 32.07, 34.82),
        city("רחובות", "Rehovot", 31.89, 34.81), city("הרצליה", "Herzliya", 32.17, 34.84), city("כפר סבא", "Kfar Saba", 32.18, 34.91), city("רעננה", "Raanana", 32.18, 34.87), city("מודיעין", "Modiin", 31.90, 35.01),
        city("בית שמש", "Beit Shemesh", 31.75, 34.99), city("טבריה", "Tiberias", 32.79, 35.53), city("צפת", "Safed", 32.97, 35.50), city("נהריה", "Nahariya", 33.01, 35.10), city("עפולה", "Afula", 32.61, 35.29),
        city("קריית שמונה", "Kiryat Shmona", 33.21, 35.57), city("דימונה", "Dimona", 31.07, 35.03), city("זכרון יעקב", "Zikhron Yaakov", 32.57, 34.95),
    )
    fun city(name: String): SkyPlace? = NameMatcher.find(name, CITIES) { listOf(it.name.hebrew, it.name.english) }.firstOrNull()
    private fun near(a: SkyPlace, latitude: Double, longitude: Double) = abs(a.latitude - latitude) < 0.07 && abs(a.longitude - longitude) < 0.07

    /** The usual custom: 40 minutes before sunset in Jerusalem, 30 in Haifa and Zikhron Yaakov, and 18 elsewhere. */
    fun candleMinutes(place: SkyPlace): Long = when {
        near(JERUSALEM, place.latitude, place.longitude) -> 40
        near(CITIES[2], place.latitude, place.longitude) || near(CITIES.last(), place.latitude, place.longitude) -> 30
        else -> 18
    }

    private class Hebrew(val month: Int, val day: Int, val week: DayOfWeek)
    private fun calendar(day: LocalDate) = HebrewCalendar(TimeZone.GMT_ZONE).apply { time = Date(day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()) }
    private fun hebrew(day: LocalDate) = calendar(day).let { Hebrew(it.get(HebrewCalendar.MONTH), it.get(HebrewCalendar.DAY_OF_MONTH), day.dayOfWeek) }
    private fun t(hebrew: String, english: String) = LocalizedText(hebrew, english)

    /** A holiday on which no work is done, one day in Israel and two for Rosh Hashanah. Shabbat itself is not one. */
    fun yomTov(day: LocalDate): LocalizedText? = hebrew(day).run {
        when (month) {
            HebrewCalendar.TISHRI -> when (this.day) { 1, 2 -> t("ראש השנה", "Rosh Hashanah"); 10 -> t("יום כיפור", "Yom Kippur"); 15 -> t("סוכות", "Sukkot"); 22 -> t("שמחת תורה", "Simchat Torah"); else -> null }
            HebrewCalendar.NISAN -> when (this.day) { 15 -> t("פסח", "Passover"); 21 -> t("שביעי של פסח", "the last day of Passover"); else -> null }
            HebrewCalendar.SIVAN -> if (this.day == 6) t("שבועות", "Shavuot") else null
            else -> null
        }
    }

    fun isRoshChodesh(day: LocalDate) = hebrew(day).let { it.day == 30 || it.day == 1 && it.month != HebrewCalendar.TISHRI }
    fun nextRoshChodesh(from: LocalDate): LocalDate = days(from).first(::isRoshChodesh)
    /** The month that a Rosh Chodesh opens. The 30th already belongs to the next one. */
    fun monthOf(roshChodesh: LocalDate): LocalizedText = Dates.hebrewMonth(if (hebrew(roshChodesh).day == 30) roshChodesh.plusDays(1) else roshChodesh)

    /** Everything special about a day, the most important first. */
    fun names(day: LocalDate): List<LocalizedText> = buildList {
        yomTov(day)?.let(::add)
        fastOn(day)?.takeIf { it !in this }?.let(::add)
        with(hebrew(day)) {
            when (month) {
                HebrewCalendar.TISHRI -> when (this.day) { in 16..20 -> add(t("חול המועד סוכות", "Sukkot, the days in between")); 21 -> add(t("הושענא רבה", "Hoshana Rabbah")) }
                HebrewCalendar.NISAN -> if (this.day in 16..20) add(t("חול המועד פסח", "Passover, the days in between"))
                HebrewCalendar.SHEVAT -> if (this.day == 15) add(t("ט\"ו בשבט", "Tu BiShvat"))
                HebrewCalendar.ADAR -> when (this.day) { 14 -> add(t("פורים", "Purim")); 15 -> add(t("שושן פורים", "Shushan Purim")) }
                HebrewCalendar.IYAR -> when (this.day) { 18 -> add(t("ל\"ג בעומר", "Lag BaOmer")); 28 -> add(t("יום ירושלים", "Jerusalem Day")) }
                HebrewCalendar.AV -> if (this.day == 15) add(t("ט\"ו באב", "Tu B'Av"))
            }
        }
        if (isHanukkah(day)) add(t("חנוכה", "Hanukkah"))
        national(day)?.let(::add)
        if (isRoshChodesh(day)) add(monthOf(day).let { t("ראש חודש ${it.hebrew}", "Rosh Chodesh ${it.english}") })
        if (day.dayOfWeek == DayOfWeek.SATURDAY) add(t("שבת", "Shabbat"))
    }

    /** The holidays for which the core has a look. Hanukkah also says which candle it is. */
    fun festive(day: LocalDate): Festive? {
        (0L..7L).firstOrNull { back -> hebrew(day.minusDays(back)).let { it.month == HebrewCalendar.KISLEV && it.day == 25 } }?.let { return Festive(Holiday.HANUKKAH, it.toInt() + 1) }
        if (national(day)?.english == "Independence Day") return Festive(Holiday.INDEPENDENCE)
        return with(hebrew(day)) {
            when (month) {
                HebrewCalendar.TISHRI -> Holiday.NEW_YEAR.takeIf { this.day <= 2 }
                HebrewCalendar.ADAR -> Holiday.PURIM.takeIf { this.day == 14 }
                HebrewCalendar.NISAN -> Holiday.PASSOVER.takeIf { this.day in 15..21 }
                else -> null
            }?.let { Festive(it) }
        }
    }

    private fun isHanukkah(day: LocalDate) = (0L..7L).any { back -> hebrew(day.minusDays(back)).let { it.month == HebrewCalendar.KISLEV && it.day == 25 } }

    /** Israel moves these days away from Shabbat. */
    internal fun national(day: LocalDate): LocalizedText? {
        fun moved(month: Int, number: Int, shift: (DayOfWeek) -> Long) = (-2L..2L).any { off -> day.minusDays(off).let { real -> hebrew(real).let { it.month == month && it.day == number } && shift(real.dayOfWeek) == off } }
        val independence: (DayOfWeek) -> Long = { when (it) { DayOfWeek.FRIDAY -> -1; DayOfWeek.SATURDAY -> -2; DayOfWeek.MONDAY -> 1; else -> 0 } }
        return when {
            moved(HebrewCalendar.NISAN, 27) { when (it) { DayOfWeek.FRIDAY -> -1; DayOfWeek.SUNDAY -> 1; else -> 0 } } -> t("יום השואה", "Holocaust Remembrance Day")
            moved(HebrewCalendar.IYAR, 5, independence) -> t("יום העצמאות", "Independence Day")
            moved(HebrewCalendar.IYAR, 4) { independence(it.plus(1)) } -> t("יום הזיכרון", "Memorial Day")
            else -> null
        }
    }

    private fun fastOn(day: LocalDate): LocalizedText? {
        /** The fast itself, or the day it moves to when it falls on Shabbat. */
        fun on(month: Int, number: Int, shift: Long) = hebrew(day).let { it.month == month && it.day == number && it.week != DayOfWeek.SATURDAY } ||
            shift != 0L && day.minusDays(shift).let { real -> real.dayOfWeek == DayOfWeek.SATURDAY && hebrew(real).let { it.month == month && it.day == number } }
        return when {
            hebrew(day).let { it.month == HebrewCalendar.TISHRI && it.day == 10 } -> t("יום כיפור", "Yom Kippur")
            on(HebrewCalendar.TISHRI, 3, 1) -> t("צום גדליה", "the Fast of Gedaliah")
            on(HebrewCalendar.TEVET, 10, 0) -> t("עשרה בטבת", "the Tenth of Tevet")
            on(HebrewCalendar.ADAR, 13, -2) -> t("תענית אסתר", "the Fast of Esther")
            on(HebrewCalendar.TAMUZ, 17, 1) -> t("י\"ז בתמוז", "the Seventeenth of Tammuz")
            on(HebrewCalendar.AV, 9, 1) -> t("תשעה באב", "Tisha B'Av")
            else -> null
        }
    }

    private fun days(from: LocalDate) = (0L..420L).asSequence().map(from::plusDays)
    private fun rests(day: LocalDate) = day.dayOfWeek == DayOfWeek.SATURDAY || yomTov(day) != null

    /** The Shabbat or holiday that is now, or the next one. With [shabbat] only one that has a Shabbat in it. Null where the sun does not set. */
    fun rest(now: LocalDateTime, place: SkyPlace, shabbat: Boolean = false): RestTime? {
        var day = now.toLocalDate().minusDays(1)
        while (day < now.toLocalDate().plusDays(200)) {
            if (!rests(day) || rests(day.minusDays(1)) && day != now.toLocalDate().minusDays(1)) { day = day.plusDays(1); continue }
            var first = day; while (rests(first.minusDays(1))) first = first.minusDays(1)
            var last = day; while (rests(last.plusDays(1))) last = last.plusDays(1)
            val block = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()
            val candles = (Dates.sun(first.minusDays(1), place.latitude, place.longitude, place.zone) ?: return null).second.atDate(first.minusDays(1)).minusMinutes(candleMinutes(place))
            val end = below(last, place, NIGHT) ?: return null
            if (end > now && (!shabbat || block.any { it.dayOfWeek == DayOfWeek.SATURDAY })) {
                val names = (block.mapNotNull(::yomTov) + if (block.any { it.dayOfWeek == DayOfWeek.SATURDAY }) listOf(t("שבת", "Shabbat")) else emptyList()).distinct()
                return RestTime(t(names.joinToString(" ו") { it.hebrew }, names.joinToString(" and ") { it.english }), candles, end)
            }
            day = last.plusDays(1)
        }
        return null
    }

    /** The fast that is now, or the next one. */
    fun fast(now: LocalDateTime, place: SkyPlace): Fast? {
        for (day in days(now.toLocalDate())) {
            val name = fastOn(day) ?: continue
            val long = name.english == "Yom Kippur" || name.english == "Tisha B'Av"
            val sunset = (Dates.sun(day.minusDays(1), place.latitude, place.longitude, place.zone) ?: return null).second.atDate(day.minusDays(1))
            val start = if (name.english == "Yom Kippur") sunset.minusMinutes(candleMinutes(place)) else if (long) sunset else Dates.sun(day, place.latitude, place.longitude, place.zone, DAWN)?.first?.atDate(day) ?: return null
            val end = below(day, place, if (name.english == "Yom Kippur") NIGHT else FAST_END) ?: return null
            if (end > now) return Fast(name, start, end)
        }
        return null
    }

    private fun below(day: LocalDate, place: SkyPlace, degrees: Double): LocalDateTime? = Dates.sun(day, place.latitude, place.longitude, place.zone, degrees)?.second?.let { time -> if (time.hour < 4) time.atDate(day.plusDays(1)) else time.atDate(day) }
}
