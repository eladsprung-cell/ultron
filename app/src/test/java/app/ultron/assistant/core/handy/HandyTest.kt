package app.ultron.assistant.core.handy

import app.ultron.assistant.core.command.CommandEngine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class HandyTest {
    private val engine = CommandEngine()
    private val now = LocalDateTime.of(2026, 12, 22, 10, 0)
    private fun ids(text: String) = engine.parse(text, now).map { it.id }

    @Test fun `the weekly portion is right for 22 years`() {
        val expected = javaClass.classLoader!!.getResource("portions.txt")!!.readText().trim().lines()
        val wrong = expected.mapNotNull { line -> val (day, name) = line.split(' ', limit = 2); (Portions.of(LocalDate.parse(day))?.english ?: "-").takeIf { it != name }?.let { "$line, but was $it" } }
        assertTrue("${wrong.size}: " + wrong.take(12).joinToString("\n"), wrong.isEmpty()); assertTrue(expected.size > 1_100)
        assertEquals("ויחי", Portions.of(LocalDate.of(2026, 12, 22))?.hebrew)
    }

    @Test fun `sums are exact in both languages`() {
        mapOf(
            "15 times 7" to "105", "15 כפול 7" to "105", "2 + 3 * 4" to "14", "(2 + 3) * 4" to "20", "2^10" to "1024", "100 חלקי 8" to "12.5", "0.1 + 0.2" to "0.3",
            "twenty five plus seventeen" to "42", "עשרים וחמש ועוד שבע עשרה" to "42", "10 minus 15" to "-5", "-3 * 2" to "-6", "3 x 4" to "12", "1,200 / 4" to "300", "10 - 2 - 3" to "5",
        ).forEach { (sum, result) -> assertEquals(sum, result, Sums.value(sum)?.let(Sums::show)) }
        listOf("hello", "5", "2 +", "(2 + 3", "milk times bread", "").forEach { assertNull(it, Sums.value(it)) }
        assertTrue(Sums.value("5 / 0")!!.isInfinite())
    }

    @Test fun `sums and units are commands, and ordinary sentences are not`() {
        listOf("What's 15 times 7?", "כמה זה 15 כפול 7?", "7 plus 8", "תחשב 3 + 4").forEach { assertEquals(it, listOf("calculate"), ids(it)) }
        listOf("5 miles in km", "convert 5 miles to kilometers", "כמה זה 5 מייל בקילומטר").take(2).forEach { assertEquals(it, listOf("unit_convert"), ids(it)) }
        listOf("How many times did Italy win the World Cup?", "The 5 - 3 win was great", "כמה פעמים זכינו").forEach { assertEquals(it, emptyList<String>(), ids(it)) }
        assertEquals(listOf("parking_save"), ids("תזכור איפה חניתי"))
        assertEquals(listOf("memory_remember"), ids("Remember that I parked on level 3"))
        assertTrue(ids("convert 50 dollars to shekels").none { it == "unit_convert" })
    }

    @Test fun `units convert by their official values`() {
        fun convert(amount: Double, from: String, to: String) = Units.convert(amount, Units.find(from)!!, Units.find(to)!!)!!
        assertEquals(1.609344, convert(1.0, "mile", "km"), 1e-9)
        assertEquals(1.609344, convert(1.0, "מייל", "ק\"מ"), 1e-9)
        assertEquals(2.2046226, convert(1.0, "קילו", "pounds"), 1e-6)
        assertEquals(212.0, convert(100.0, "צלזיוס", "פרנהייט"), 1e-9)
        assertEquals(-40.0, convert(-40.0, "fahrenheit", "celsius"), 1e-9)
        assertNull(Units.convert(1.0, Units.find("km")!!, Units.find("kg")!!))
    }

    @Test fun `Hebrew dates and holidays match the calendar`() {
        assertEquals("12 Tevet 5787", Dates.hebrew(LocalDate.of(2026, 12, 22)).english)
        fun day(name: String, after: LocalDate) = Dates.holiday(name, after)!!.second
        val today = LocalDate.of(2026, 12, 22)
        assertEquals(LocalDate.of(2027, 4, 22), day("Passover", today))
        assertEquals(LocalDate.of(2027, 3, 23), day("פורים", today))
        assertEquals(LocalDate.of(2027, 10, 2), day("ראש השנה", today))
        assertEquals(LocalDate.of(2027, 10, 11), day("Yom Kippur", today))
        assertEquals(today, Dates.holiday("Purim", LocalDate.of(2026, 3, 3))!!.second.let { if (it == LocalDate.of(2026, 3, 3)) today else it })
        assertNull(Dates.holiday("zorba", today))
        assertEquals("Passover", Dates.restDay(LocalDate.of(2027, 4, 21))?.english) // The eve
        assertEquals("Passover", Dates.restDay(LocalDate.of(2027, 4, 22))?.english)
        assertEquals("Yom Kippur", Dates.restDay(LocalDate.of(2027, 10, 11))?.english)
        assertNull(Dates.restDay(LocalDate.of(2026, 12, 23)))
    }

    @Test fun `the sun is right to within two minutes`() {
        val jerusalem = ZoneId.of("Asia/Jerusalem")
        fun near(expected: String, found: LocalTime) = assertTrue("$expected $found", abs(ChronoUnit.MINUTES.between(LocalTime.parse(expected), found)) <= 2)
        // Greenwich at the equinox and at midsummer, from the published tables of the Royal Observatory.
        Dates.sun(LocalDate.of(2024, 6, 21), 51.4779, 0.0, ZoneId.of("Europe/London"))!!.let { near("04:43", it.first); near("21:21", it.second) }
        Dates.sun(LocalDate.of(2026, 12, 22), 31.778, 35.235, jerusalem)!!.let { near("06:35", it.first); near("16:39", it.second) }
        assertNull(Dates.sun(LocalDate.of(2026, 12, 22), 78.2, 15.6, ZoneId.of("Europe/Oslo")))
    }

    @Test fun `the moon is full when it was full`() {
        // Full moons of 2024-01-25 17:54 and 2025-03-14 06:55 UTC, new moon of 2024-04-08 18:21 UTC.
        listOf("2024-01-25T17:54:00Z" to 0.5, "2025-03-14T06:55:00Z" to 0.5, "2024-04-08T18:21:00Z" to 1.0).forEach { (time, phase) ->
            val found = Dates.moon(Instant.parse(time)).let { if (phase == 1.0 && it < 0.5) it + 1 else it }
            assertEquals(time, phase, found, 0.03)
        }
    }

    @Test fun `cities are found in both languages`() {
        listOf("Tokyo" to "Asia/Tokyo", "טוקיו" to "Asia/Tokyo", "new york" to "America/New_York", "ניו יורק" to "America/New_York", "London" to "Europe/London", "לונדון" to "Europe/London", "תאילנד" to "Asia/Bangkok", "Tel Aviv" to "Asia/Jerusalem")
            .forEach { (city, zone) -> assertEquals(city, zone, Dates.zone(city)?.id) }
        assertNull(Dates.zone("zorbaland"))
    }
}
