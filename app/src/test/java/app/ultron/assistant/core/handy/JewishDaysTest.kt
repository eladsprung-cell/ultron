package app.ultron.assistant.core.handy

import com.kosherjava.zmanim.ComprehensiveZmanimCalendar
import com.kosherjava.zmanim.hebrewcalendar.JewishCalendar
import com.kosherjava.zmanim.util.GeoLocation
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Our own calendar against KosherJava, an independent library that is only in the tests. */
@RunWith(RobolectricTestRunner::class)
class JewishDaysTest {
    private fun other(day: LocalDate) = JewishCalendar(day).apply { inIsrael = true; isUseModernHolidays = true }

    @Test fun `every day of 40 years has the same holidays and fasts`() {
        val known = mapOf(
            JewishCalendar.PESACH to "Passover", JewishCalendar.SHAVUOS to "Shavuot", JewishCalendar.ROSH_HASHANA to "Rosh Hashanah", JewishCalendar.YOM_KIPPUR to "Yom Kippur", JewishCalendar.SUCCOS to "Sukkot",
            JewishCalendar.SHEMINI_ATZERES to "Simchat Torah", JewishCalendar.SEVENTEEN_OF_TAMMUZ to "the Seventeenth of Tammuz", JewishCalendar.TISHA_BEAV to "Tisha B'Av", JewishCalendar.FAST_OF_GEDALYAH to "the Fast of Gedaliah",
            JewishCalendar.TENTH_OF_TEVES to "the Tenth of Tevet", JewishCalendar.FAST_OF_ESTHER to "the Fast of Esther", JewishCalendar.CHANUKAH to "Hanukkah", JewishCalendar.TU_BESHVAT to "Tu BiShvat",
            JewishCalendar.PURIM to "Purim", JewishCalendar.SHUSHAN_PURIM to "Shushan Purim", JewishCalendar.LAG_BAOMER to "Lag BaOmer", JewishCalendar.TU_BEAV to "Tu B'Av", JewishCalendar.HOSHANA_RABBA to "Hoshana Rabbah",
            JewishCalendar.CHOL_HAMOED_SUCCOS to "Sukkot, the days in between", JewishCalendar.CHOL_HAMOED_PESACH to "Passover, the days in between", JewishCalendar.YOM_HASHOAH to "Holocaust Remembrance Day",
            JewishCalendar.YOM_HAZIKARON to "Memorial Day", JewishCalendar.YOM_HAATZMAUT to "Independence Day", JewishCalendar.YOM_YERUSHALAYIM to "Jerusalem Day",
        )
        val wrong = mutableListOf<String>()
        generateSequence(LocalDate.of(2020, 1, 1)) { it.plusDays(1) }.takeWhile { it.year < 2060 }.forEach { day ->
            val library = other(day)
            val names = JewishDays.names(day).map { it.english }
            val expected = known[library.yomTovIndex]
            val ours = names.filter { it in known.values || it == "the last day of Passover" }.map { if (it == "the last day of Passover") "Passover" else it }
            if (ours != listOfNotNull(expected)) wrong += "$day: ours $ours, library $expected"
            if (JewishDays.isRoshChodesh(day) != library.isRoshChodesh) wrong += "$day: Rosh Chodesh"
            if ((JewishDays.yomTov(day) != null || day.dayOfWeek == java.time.DayOfWeek.SATURDAY) != library.isAssurBemelacha) wrong += "$day: rest"
        }
        assertEquals(wrong.take(15).joinToString("\n"), 0, wrong.size)
    }

    @Test fun `Shabbat and fast times are within a minute of the library`() {
        var checked = 0
        for ((city, minutes) in listOf("ירושלים" to 40L, "חיפה" to 30L, "Eilat" to 18L, "תל אביב" to 18L)) {
            val place = JewishDays.city(city)!!
            val sky = ComprehensiveZmanimCalendar(GeoLocation(city, place.latitude, place.longitude, place.zone))
            fun near(ours: LocalDateTime, theirs: java.time.Instant, what: String) = assertTrue("$city $what: $ours, ${theirs.atZone(place.zone)}", Duration.between(ours, theirs.atZone(place.zone).toLocalDateTime()).abs() <= Duration.ofSeconds(75))
            var now = LocalDateTime.of(2026, 12, 22, 12, 0)
            repeat(70) {
                val rest = JewishDays.rest(now, place)!!
                sky.setLocalDate(rest.candles.toLocalDate()); near(rest.candles, sky.seaLevelSunset.minusSeconds(minutes * 60), "candles ${rest.name.english}")
                sky.setLocalDate(rest.end.toLocalDate()); near(rest.end, sky.getSunsetOffsetByDegrees(98.5), "end")
                generateSequence(rest.candles.toLocalDate().plusDays(1)) { it.plusDays(1) }.takeWhile { it <= rest.end.toLocalDate() }.forEach { assertTrue("$it", other(it).isAssurBemelacha) }
                assertFalse(other(rest.end.toLocalDate().plusDays(1)).isAssurBemelacha)
                now = rest.end.plusMinutes(1); checked++
            }
            JewishDays.fast(LocalDateTime.of(2027, 7, 1, 0, 0), place)!!.let { fast ->
                assertEquals("the Seventeenth of Tammuz", fast.name.english)
                sky.setLocalDate(fast.end.toLocalDate()); near(fast.start, sky.getSunriseOffsetByDegrees(106.1), "dawn"); near(fast.end, sky.getSunsetOffsetByDegrees(97.083), "end of the fast")
            }
        }
        assertEquals(280, checked)
    }

    @Test fun `now inside Shabbat is this Shabbat, and touching days are one`() {
        val home = JewishDays.JERUSALEM
        val inside = JewishDays.rest(LocalDateTime.of(2026, 12, 26, 11, 0), home)!!
        assertEquals(LocalDate.of(2026, 12, 25), inside.candles.toLocalDate()); assertEquals(LocalDate.of(2026, 12, 26), inside.end.toLocalDate())
        // Rosh Hashanah 5788 is on a Saturday and a Sunday.
        val long = JewishDays.rest(LocalDateTime.of(2027, 10, 1, 9, 0), home)!!
        assertEquals("Rosh Hashanah and Shabbat", long.name.english); assertEquals(LocalDate.of(2027, 10, 3), long.end.toLocalDate())
    }
}
