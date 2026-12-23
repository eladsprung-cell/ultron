package app.ultron.assistant.core.transit

import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun at(text: String) = LocalDateTime.parse(text)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class TransitTest {
    /** The real file of the whole country, when it was put there. It is too big for the project. */
    @Test fun `the real timetable`() {
        val file = File(System.getenv("ULTRON_TIMETABLE") ?: "none")
        assumeTrue(file.exists())
        val begin = System.nanoTime()
        val table = file.inputStream().use(Timetable::read)
        fun ms(from: Long) = (System.nanoTime() - from) / 1_000_000
        println("read ${ms(begin)} ms, ${table.stops.size} stops, ${table.patterns.size} patterns, from ${table.from} until ${table.until}, ${table.stations.size} stations")
        val planner = Planner(table)
        val hagana = table.stations.first { it.name == "תל אביב ההגנה" }
        println(table.stations.joinToString { "${it.name}=${it.english}" })
        val haifa = table.stations.first { "חיפה" in it.name }
        println("${hagana.name} ${hagana.english} -> ${haifa.name} ${haifa.english}")
        val morning = at("2026-12-23T08:00")
        planner.next(listOf(hagana), morning, 5) { p, i -> p.stops.drop(i + 1).contains(haifa.index) }.forEach { println("train ${it.time} towards ${it.pattern.towards(table)} arrives ${it.timeAt(it.pattern.stops.indexOf(haifa.index))}") }
        println("saturday: " + planner.next(listOf(hagana), at("2026-12-25T18:00"), 1).firstOrNull()?.time)
        fun show(name: String, trips: List<Trip>) { println(name); trips.forEach { t -> println("  ${t.leave} - ${t.arrive}: " + t.legs.joinToString { l -> when (l) { is Leg.Walk -> "walk ${l.minutes}"; is Leg.Ride -> "${if (l.from.pattern.isTrain) "train" else "bus " + l.from.pattern.line} ${l.from.time.toLocalTime()} ${l.from.stop.name} > ${l.stop.name} ${l.arrival.toLocalTime()}" } }) } }
        repeat(2) { val t = System.nanoTime(); planner.trips(32.0853 to 34.7818, 31.7767 to 35.2345, morning); println("plan ${ms(t)} ms") }
        show("tel aviv to jerusalem", planner.trips(32.0853 to 34.7818, 31.7767 to 35.2345, morning))
        var t = System.nanoTime()
        show("haifa technion to tel aviv by 12", planner.tripsBy(32.7767 to 35.0231, 32.0853 to 34.7818, at("2026-12-23T12:00"), at("2026-12-23T07:00"))); println("by ${ms(t)} ms")
        show("beer sheva to ramat gan", planner.trips(31.2430 to 34.7980, 32.0823 to 34.8140, morning))
        for (one in planner.trips(32.0853 to 34.7818, 31.7767 to 35.2345, morning)) one.legs.filterIsInstance<Leg.Ride>().zipWithNext().forEach { (a, b) -> assertTrue(b.from.time > a.arrival) }
    }

    private fun stop(i: Int, name: String, lat: Double, lon: Double) = Stop(i, 1000 + i, name, "", "עיר", lat, lon)
    private val stops = listOf(stop(0, "א", 32.00, 34.80), stop(1, "ב", 32.02, 34.80), stop(2, "ג", 32.04, 34.80), stop(3, "ד", 32.0405, 34.8005), stop(4, "ה", 32.0405, 34.85))
    private fun pattern(line: String, ids: IntArray, minutes: IntArray, starts: IntArray, masks: LongArray, kind: Int = 3) = Pattern(line.toInt(), 3, kind, line, "", ids, minutes, ByteArray(ids.size), starts, masks)
    /** From Wednesday. Line 5 does not run on Friday and Saturday, except after 19:00 on Saturday. */
    private val table = Timetable(
        java.time.LocalDate.parse("2026-12-23"), 7, mapOf(3 to "אגד"), stops,
        listOf(
            pattern("5", intArrayOf(0, 1, 2), intArrayOf(0, 6, 12), intArrayOf(480, 510, 1140, 1450), longArrayOf(0b1110011, 0b1110011, 0b0001000, 0b0000001)),
            pattern("9", intArrayOf(3, 4), intArrayOf(0, 10), intArrayOf(500, 530), longArrayOf(127, 127)),
        ),
    )
    private val planner = Planner(table)

    @Test fun `next departures, over midnight and over the weekend`() {
        assertEquals(at("2026-12-23T08:06"), planner.next(listOf(stops[1]), at("2026-12-23T07:50"), 1).single().time)
        // 24:10 belongs to Wednesday and leaves on Thursday.
        assertEquals(at("2026-12-24T00:10"), planner.next(listOf(stops[0]), at("2026-12-23T23:00"), 1).single().time)
        assertEquals(at("2026-12-26T19:00"), planner.next(listOf(stops[0]), at("2026-12-25T07:00"), 1).single().time)
        assertTrue("Nobody gets on at the last stop", planner.next(listOf(stops[2]), at("2026-12-23T07:00"), 1).isEmpty())
    }

    @Test fun `a trip with a change and a walk`() {
        val trip = planner.trips(32.0 to 34.80, 32.0405 to 34.85, at("2026-12-23T07:50")).first()
        assertEquals(listOf("5", "9"), trip.rides.map { it.from.pattern.line })
        assertEquals(at("2026-12-23T08:30"), trip.arrive)
        assertEquals(at("2026-12-23T08:00"), trip.leave)
        val by = planner.tripsBy(32.0 to 34.80, 32.0405 to 34.85, at("2026-12-23T09:05"), at("2026-12-23T07:00"))
        assertEquals("The latest one comes first", at("2026-12-23T08:30"), by.first().leave)
        assertTrue(planner.trips(32.0 to 34.80, 32.0405 to 34.85, at("2026-12-25T07:50")).isEmpty())
    }

    @Test fun `a live time comes only from this ride, and only when it is fresh`() {
        val ride = planner.next(listOf(stops[2]), at("2026-12-23T07:50"), 1) { _, _ -> true }
        assertTrue(ride.isEmpty())
        val departure = planner.next(listOf(stops[1]), at("2026-12-23T07:50"), 1).single()
        val zone = ZoneId.of("Asia/Jerusalem")
        val start = at("2026-12-23T08:00").atZone(zone).toInstant()
        // Half the way to the second stop after 5 minutes: it needs 3 more, so it is 2 minutes late.
        val seen = LivePosition(start.plusSeconds(300), 32.01, 34.80, start)
        val live = LiveMath.estimate(table, departure, listOf(seen), start.plusSeconds(360))!!
        assertEquals(2, live.lateMinutes)
        assertEquals(start.plusSeconds(480), live.time)
        assertNull("Old", LiveMath.estimate(table, departure, listOf(seen), start.plusSeconds(1_200)))
        assertNull("Another ride", LiveMath.estimate(table, departure, listOf(seen.copy(rideStart = start.plusSeconds(1_800))), start.plusSeconds(360)))
        assertNull("Passed", LiveMath.estimate(table, departure, listOf(seen.copy(lat = 32.035)), start.plusSeconds(360)))
        assertNull("Somewhere else", LiveMath.estimate(table, departure, listOf(seen.copy(lon = 34.95)), start.plusSeconds(360)))
        assertEquals(1, StrideBuses.read("""[{"recorded_at_time":"2026-12-22T23:25:41+00:00","lon":34.8,"lat":32.0,"siri_ride__scheduled_start_time":"2026-12-22T21:55:00+00:00"},{"lat":null}]""").size)
    }

    @Test fun `get off here`() {
        val watch = RideWatch(32.0, 34.8, train = false, planned = 1_000_000)
        watch.start(0)
        assertNull(watch.fix(32.05, 34.8, 20f, 10f, 1_000))
        assertEquals(RideWatch.Warning.SOON, watch.fix(32.008, 34.8, 20f, 10f, 2_000))
        assertNull("Only once", watch.fix(32.007, 34.8, 20f, 10f, 3_000))
        assertEquals(RideWatch.Warning.NOW, watch.fix(32.001, 34.8, 20f, 5f, 4_000))
        assertFalse("Time to hear it", watch.finished(60_000))
        assertTrue("Then the location is off", watch.finished(200_000))

        val tunnel = RideWatch(32.0, 34.8, train = true, planned = 1_000_000)
        tunnel.start(0)
        assertNull(tunnel.clock(60_000))
        assertEquals(RideWatch.Warning.WEAK, tunnel.clock(80_000))
        assertNull(tunnel.clock(90_000))
        assertEquals(RideWatch.Warning.SOON_BY_TIMETABLE, tunnel.fix(32.3, 34.8, 2_000f, 0f, 860_000))
        assertEquals(RideWatch.Warning.NOW_BY_TIMETABLE, tunnel.clock(980_000))
        val missed = RideWatch(32.0, 34.8, train = false, planned = null)
        missed.start(0)
        assertNotNull(missed.fix(32.007, 34.8, 20f, 10f, 1_000))
        assertEquals(RideWatch.Warning.PASSED, missed.fix(31.985, 34.8, 20f, 10f, 60_000))
    }
}
