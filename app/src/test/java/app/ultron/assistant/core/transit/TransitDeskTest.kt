package app.ultron.assistant.core.transit

import app.ultron.assistant.FakeAlertBox
import app.ultron.assistant.FakeDevice
import app.ultron.assistant.FakePreferences
import app.ultron.assistant.FakeTransitHardware
import app.ultron.assistant.actions.TransitActions
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionRegistry
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.info.Web
import app.ultron.assistant.core.phone.AppFinder
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.testContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Writes the format of tools/timetable/build.py. */
internal object SmallCountry {
    class Station(val code: Int, val name: String, val english: String, val city: String, val lat: Double, val lon: Double)
    class Line(val route: Int, val kind: Int, val line: String, val head: String, val stops: List<Int>, val minutes: List<Int>, val starts: List<Int>, val mask: Long = 0b1110011)

    private val stops = listOf(
        Station(101, "הדקל/הזית", "Dekel/Zayit", "חולון", 32.000, 34.800), Station(102, "הדקל/הזית", "Dekel/Zayit", "חולון", 32.0002, 34.8004),
        Station(103, "העירייה", "City Hall", "חולון", 32.030, 34.800), Station(104, "העירייה", "City Hall", "חיפה", 32.800, 35.000),
        Station(201, "השלום", "Hashalom", "תל אביב", 32.032, 34.800), Station(202, "חיפה מרכז", "Haifa Center", "חיפה", 32.801, 35.000),
    )
    private val lines = listOf(
        Line(5, 3, "5", "עירייה", listOf(0, 2, 4), listOf(0, 12, 14), listOf(490, 520, 560)), Line(6, 3, "5", "דקל", listOf(2, 1), listOf(0, 12), listOf(480, 500)),
        Line(9, 3, "9", "דקל", listOf(3, 0), listOf(0, 90), listOf(700)), Line(20, 2, "", "77", listOf(4, 5), listOf(0, 60), listOf(530, 590)),
    )

    fun file(from: String = "2026-12-23"): ByteArray {
        val out = ByteArrayOutputStream()
        fun long(n: Long) { var v = n; while (v > 127) { out.write((v and 127 or 128).toInt()); v = v ushr 7 }; out.write(v.toInt()) }
        fun int(n: Int) = long(n.toLong())
        fun signed(n: Int) = int(if (n < 0) -n * 2 - 1 else n * 2)
        fun text(t: String) { val b = t.toByteArray(); int(b.size); out.write(b) }
        out.write("UTT".toByteArray()); int(1); long(LocalDate.parse(from).toEpochDay()); int(7); int(1); int(3); text("אגד"); int(stops.size)
        var lat = 0; var lon = 0
        stops.forEach { val y = Math.round(it.lat * 1e5).toInt(); val x = Math.round(it.lon * 1e5).toInt(); int(it.code); text(it.name); text(it.english); text(it.city); signed(y - lat); signed(x - lon); lat = y; lon = x }
        val masks = lines.map { it.mask }.distinct(); int(masks.size); masks.forEach(::long)
        int(lines.size)
        lines.forEach { line ->
            int(line.route); int(3); int(line.kind); text(line.line); text(line.head); int(line.stops.size)
            var stop = 0; var minute = 0
            line.stops.zip(line.minutes).forEach { (s, m) -> signed(s - stop); int((m - minute) * 4); stop = s; minute = m }
            int(line.starts.size); var start = 0
            line.starts.forEach { int(it - start); int(masks.indexOf(line.mask)); start = it }
        }
        return ByteArrayOutputStream().also { all -> GZIPOutputStream(all).use { it.write(out.toByteArray()) } }.toByteArray()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class TransitDeskTest {
    private var time = at("2026-12-23T08:00")
    private val now = Now { time.atZone(ISRAEL).toInstant().toEpochMilli() }
    private var file: ByteArray? = SmallCountry.file()
    private var downloads = 0
    private val web = Web { downloads++; assertEquals(TimetableStore.ADDRESS, it); file ?: throw IOException("Nothing") }
    private val device = FakeDevice()
    private val settings = SettingsStore(FakePreferences())
    private var here: Place? = Place("", 32.0, 34.8003)
    private var seen: List<LivePosition>? = null
    private val asked = mutableListOf<Int>()
    private val store = TimetableStore(testContext(), web, device, now)
    private val places = PlaceBook(testContext())
    private val desk = TransitDesk(store, PlaceFinder { here }, places, { null }, { asked += it; seen }, now, device, settings)
    private val hardware = FakeTransitHardware()
    private val box = FakeAlertBox()
    private val alerts = LeaveAlerts(testContext(), desk, hardware, box, settings, now)
    private val ride = RideAlarm(hardware)
    private val registry = ActionRegistry(TransitActions(testContext(), desk, alerts, ride, hardware, settings, Navigator(), AppFinder(testContext()), { _, _ -> false }).actions.toSet(), device)
    private val engine = CommandEngine()

    private fun ask(id: String, vararg arguments: Pair<String, Any>) = runBlocking { registry.run(id, mapOf(*arguments), byUser = true) }
    private fun String.bare() = filterNot { it in '\u2066'..'\u2069' }
    private fun said(result: ActionResult): String = when (result) { is ActionResult.Done -> result.message!!.english.bare(); is ActionResult.Failed -> result.reason.english; is ActionResult.NotUnderstood -> result.reason.english; else -> "$result" }

    @Test fun `near me, both directions, and never live without a position`() {
        val near = ask("bus_next") as ActionResult.Done
        assertTrue("The place of the user stays on the phone", near.isPrivate)
        val text = said(near)
        assertTrue(text, "Line 5 towards עירייה: in 10 minutes (08:10), from the timetable. Stop: הדקל/הזית. Then at 08:40." in text)
        assertFalse(text, "live" in text)
        // The bus that ends here is not a bus to get on.
        assertEquals(1, text.lines().size)
        assertEquals("Only the number of the route", listOf(5), asked)
        ask("bus_next"); assertEquals("Downloaded once", 1, downloads)
    }

    @Test fun `a live time says that it is an estimate`() = runBlocking {
        val start = at("2026-12-23T08:10").atZone(ISRAEL).toInstant()
        time = at("2026-12-23T08:15"); here = Place("", 32.03, 34.8)
        // Line 6 starts at the city hall at 08:20. Its position belongs to another ride, so it does not count.
        seen = listOf(LivePosition(start.plusSeconds(240), 32.01, 34.8, start))
        assertTrue("from the timetable" in said(ask("bus_next", "line" to "5")))
        val table = desk.table()
        val departure = Planner(table).departures(table.stops[0], at("2026-12-23T08:05"), at("2026-12-23T08:12")).single()
        seen = listOf(LivePosition(start.plusSeconds(60), 32.0, 34.8, start))
        time = at("2026-12-23T08:12")
        val live = desk.liveOf(departure)!!
        assertTrue(desk.moment(time, live).english, "live estimate, seen 1 minute ago" in desk.moment(time, live).english)
        settings.update { it.copy(transitLive = false) }
        assertNull(desk.liveOf(departure))
    }

    @Test fun `a late bus that is still on its way is the next one, and only when it was seen`() {
        val start = at("2026-12-23T08:10").atZone(ISRAEL).toInstant()
        // It had to come at 08:22.
        time = at("2026-12-23T08:24"); here = Place("", 32.03, 34.8)
        val without = said(ask("bus_next", "line" to "5"))
        assertTrue(without, "(08:52), from the timetable" in without && "live" !in without)
        seen = listOf(LivePosition(start.plusSeconds(840), 32.015, 34.8, start))
        val with = said(ask("bus_next", "line" to "5"))
        assertTrue(with, "(08:30), live estimate" in with && "Then at 08:52" in with)
        seen = listOf(LivePosition(start.plusSeconds(840), 32.0315, 34.8, start))
        assertFalse("It has passed", "live" in said(ask("bus_next", "line" to "5")))
    }

    @Test fun `stops with one name in two cities are a question`() {
        val choice = ask("bus_next", "stop" to "City Hall") as ActionResult.ChoiceRequired
        assertEquals(listOf("העירייה, חולון", "העירייה, חיפה"), choice.pending.options.map { it.label.english.bare() })
        val text = said(runBlocking { registry.choose(choice.pending, choice.pending.options[1]) })
        assertTrue(text, "Line 9" in text)
        assertTrue(said(ask("bus_next", "stop" to "101")).startsWith("Line 5"))
        assertTrue(ask("bus_next", "stop" to "Nowhere at all") is ActionResult.NotUnderstood)
    }

    @Test fun `trains, also on a weekend`() {
        val text = said(ask("train_next", "from" to "השלום", "to" to "Haifa"))
        assertTrue(text, text.startsWith("From השלום to חיפה מרכז: in 50 minutes (08:50), from the timetable. Planned arrival at 09:50."))
        time = at("2026-12-25T16:00")
        val weekend = said(ask("train_next", "from" to "השלום", "to" to "חיפה מרכז"))
        assertTrue(weekend, "Most lines do not run on Friday evening and Saturday" in weekend && "on Sunday at 8:50" in weekend.replace("08:50", "8:50"))
    }

    @Test fun `my bus is saved with its direction`() {
        here = Place("", 32.03, 34.8)
        assertTrue(said(ask("my_bus")), "save line 5 as my bus" in said(ask("my_bus")))
        val sides = ask("my_bus_save", "line" to "five") as ActionResult.ChoiceRequired
        assertEquals(listOf("Towards דקל, from העירייה", "Towards עירייה, from העירייה"), sides.pending.options.map { it.label.english.bare() })
        assertTrue(runBlocking { registry.choose(sides.pending, sides.pending.options[0]) } is ActionResult.Done)
        assertEquals("5|103|דקל", runBlocking { settings.current().myBus })
        assertTrue(said(ask("my_bus")), "Line 5 towards דקל: now, from the timetable. Stop: העירייה. Then at 08:20." in said(ask("my_bus")))
    }

    @Test fun `leave now, moved by a live time, and cancelled`() = runBlocking {
        val set = said(ask("leave_alert", "line" to "5"))
        assertTrue(set, "leave today at 8:06" in set)
        assertEquals("A minute on foot and three to spare", at("2026-12-23T08:06"), alerts.alert.value!!.leave)
        assertEquals(true, hardware.check!!.second)
        time = at("2026-12-23T08:06")
        alerts.check()
        assertTrue(box.shown.toString(), box.shown.single().let { it.first.bare().startsWith("Leave now! Line 5 towards עירייה at 08:10 (from the timetable)") && it.second })
        assertNull(alerts.alert.value); assertNull(hardware.check)

        time = at("2026-12-23T08:00"); ask("leave_alert", "line" to "5"); box.shown.clear()
        // The bus of 08:10 is planned at the city hall at 08:22, but at 08:13 it is still at its first stop.
        val table = desk.table(); val departure = Planner(table).departures(table.stops[2], at("2026-12-23T08:20"), at("2026-12-23T08:24")).single { it.pattern.route == 5 }
        alerts.set(departure, 1)
        assertEquals(at("2026-12-23T08:18"), alerts.alert.value!!.told)
        val start = at("2026-12-23T08:10").atZone(ISRAEL).toInstant()
        time = at("2026-12-23T08:13"); seen = listOf(LivePosition(start.plusSeconds(180), 32.0, 34.8, start))
        alerts.check()
        assertEquals("Changed: leave at 08:21. Line 5 towards עירייה comes at 08:25 (live estimate)" to false, box.shown.single().let { it.first.bare() to it.second })
        assertEquals(at("2026-12-23T08:21").atZone(ISRAEL).toInstant().toEpochMilli() to true, hardware.check)
        // The live position is gone: the plan counts again, and it is already time.
        time = at("2026-12-23T08:20"); seen = null
        alerts.check()
        assertTrue(box.shown.last().first, box.shown.last().first.bare().startsWith("Leave now! Line 5 towards עירייה at 08:22 (from the timetable)"))
        alerts.set(departure, 1)
        assertTrue(ask("leave_alert_cancel") is ActionResult.Done)
        assertNull(hardware.check)
        assertTrue(ask("leave_alert_cancel") is ActionResult.Failed)
        // Saved, so that it survives a restart of the phone.
        val again = alerts.set(departure, 1)
        assertEquals(again, LeaveAlerts(testContext(), desk, hardware, box, settings, now).alert.value)
    }

    @Test fun `wake me at the stop, with and without the timetable`() {
        here = Place("", 32.0325, 34.8); time = at("2026-12-23T08:52")
        val train = said(ask("ride_alarm", "stop" to "Haifa Center"))
        assertTrue(train, "I will use the timetable: today at 9:50" in train && "do not rely only on me" in train)
        assertTrue(hardware.riding && ride.state.value!!.train)
        ask("ride_alarm_cancel"); assertFalse(hardware.riding); assertNull(ride.state.value)
        here = Place("", 32.1, 34.9)
        assertTrue("no timetable for this ride" in said(ask("ride_alarm", "stop" to "101")))
        hardware.on = false
        assertTrue("Location is off" in said(ask("ride_alarm", "stop" to "101")))
    }

    @Test fun `trips, home, and nothing found`() {
        places.save(Place("home", 32.030, 34.8003))
        val trip = said(ask("trip_plan", "to" to "home", "time" to "2026-12-23T09:00"))
        assertTrue(trip, "from the timetable and not live" in trip && "line 5 at 08:40" in trip)
        assertTrue(said(ask("trip_plan", "to" to "zzzz qqqq")).contains("could not find the place"))
        assertTrue(ask("taxi_open") is ActionResult.Failed)
    }

    @Test fun `no permission, no internet, an old file and switched off`() {
        device.granted = false
        assertTrue(ask("bus_next") is ActionResult.PermissionsMissing)
        assertTrue("A stop with a name needs no location", said(ask("bus_next", "stop" to "101")).startsWith("Line 5"))
        device.granted = true; device.online = false; time = at("2027-02-01T08:00")
        assertTrue(said(ask("bus_next")), "needs internet" in said(ask("bus_next")))
        device.online = true; file = "broken".toByteArray()
        assertTrue(said(ask("bus_next")), "no up to date timetable" in said(ask("bus_next")))
        runBlocking { settings.update { it.copy(transit = false) } }
        assertTrue(said(ask("bus_next")), "Smart extras" in said(ask("bus_next")))
    }

    @Test fun `the file of tomorrow does not replace the one of today`() = runBlocking {
        desk.table(); time = at("2026-12-24T05:00"); file = SmallCountry.file("2026-12-25")
        assertEquals(LocalDate.parse("2026-12-23"), desk.table().from)
        assertEquals(2, downloads)
        time = at("2026-12-25T00:30")
        assertEquals(LocalDate.parse("2026-12-25"), store.table().from)
    }

    @Test fun `what people say`() {
        fun one(text: String) = engine.parse(text, time).single().let { it.id to it.arguments }
        assertEquals("bus_next" to mapOf<String, Any>(), one("מתי האוטובוס הבא"))
        assertEquals("480", one("מתי מגיע קו 480").second["line"].toString())
        assertEquals("trip_plan" to mapOf<String, Any>("to" to "the beach", "time" to "2026-12-23T09:00"), one("how do I get to the beach by 9"))
        assertEquals(mapOf<String, Any>("from" to "חיפה", "to" to "תל אביב"), one("מתי הרכבת הבאה מחיפה לתל אביב").second)
        assertEquals("ride_alarm", one("תעיר אותי בתחנה").first)
        assertEquals("ride_alarm" to mapOf<String, Any>("stop" to "השלום"), one("תעיר אותי בתחנת השלום"))
        assertEquals("ride_alarm", one("get off here").first)
        assertEquals("my", one("תגיד לי מתי לצאת לאוטובוס שלי").second["line"])
        assertEquals("alarm_set", one("wake me up at 7:30").first)
        assertEquals("reminder_set", one("תזכיר לי בעוד שעה לעצור את תשלום החניה").first)
        assertEquals("parking_find", one("where is my car").first)
    }
}
