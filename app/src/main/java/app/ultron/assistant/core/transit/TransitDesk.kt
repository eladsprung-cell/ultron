package app.ultron.assistant.core.transit

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.command.parseNumber
import app.ultron.assistant.core.command.words
import app.ultron.assistant.core.info.Place
import app.ultron.assistant.core.info.PlaceFinder
import app.ultron.assistant.core.names.NameMatcher
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.routine.PlaceBook
import app.ultron.assistant.core.schedule.Now
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Turns an address or the name of a place into a point. */
fun interface AddressFinder { suspend fun find(text: String): Place? }

/** Android's own address search, which Google Play services answers. */
class AndroidAddressFinder @Inject constructor(@param:ApplicationContext private val context: Context) : AddressFinder {
    @SuppressLint("NewApi")
    override suspend fun find(text: String): Place? = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION")
        runCatching { Geocoder(context, Locale.forLanguageTag("he-IL")).getFromLocationName(text, 1, 29.4, 34.2, 33.4, 35.9)?.firstOrNull() }.getOrNull()
            ?.let { Place(it.getAddressLine(0) ?: text, it.latitude, it.longitude) }
    }
}

/** A line at one stop that the user calls "my bus". Kept in the settings, so it is also in the backup. */
data class MyBus(val line: String, val stop: Int, val towards: String) {
    override fun toString() = "$line|$stop|$towards"
    companion object { fun of(text: String) = text.split('|', limit = 3).takeIf { it.size == 3 }?.let { p -> p[1].toIntOrNull()?.let { MyBus(p[0], it, p[2]) } } }
}

/** One answer about one departure. [live] is null when only the timetable is known. */
data class Coming(val departure: Departure, val live: LiveEstimate?, val walk: Int, val then: LocalDateTime? = null) {
    val time: LocalDateTime get() = live?.time?.atZone(ISRAEL)?.toLocalDateTime() ?: departure.time
}

/** Everything about buses and trains that does not touch Android. */
@Singleton
class TransitDesk @Inject constructor(
    private val store: TimetableStore, private val finder: PlaceFinder, private val places: PlaceBook, private val addresses: AddressFinder, private val live: LiveBuses,
    private val now: Now, private val device: DeviceState, private val settings: SettingsStore,
) {
    /** The last trip that was planned, for "tell me when to leave" and "wake me at the stop". */
    var lastTrip: Trip? = null
        private set

    suspend fun table() = store.table()
    fun time(): LocalDateTime = now.israel()

    suspend fun here(): Place {
        if (!device.isGranted(AppPermission.LOCATION)) throw TransitProblem(LocalizedText("צריך את הרשאת המיקום.", "This needs the location permission."), needsPlace = true)
        return finder.precise() ?: throw TransitProblem(LocalizedText("לא הצלחתי למצוא את המיקום. כדאי לבדוק שהמיקום דלוק.", "I could not find the location. Check that location is on."))
    }

    // Names

    fun lineOf(said: String): String {
        val clean = said.trim().lowercase().replace(Regex("""^(קו|אוטובוס|line|bus|number|מספר)\s+"""), "").replace(Regex("""^(number|מספר)\s+"""), "")
        return if (clean.any(Char::isDigit)) clean.replace(" ", "") else parseNumber(words(clean))?.toInt()?.toString() ?: clean
    }

    private fun pieces(text: String) = text.lowercase().replace(Regex("""["'׳״’]"""), "").split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() && it !in NOISE }
    private fun fits(wanted: List<String>, name: String): Boolean { val own = pieces(name); return wanted.isNotEmpty() && wanted.all { one -> own.any { it == one || one.length > 2 && it.startsWith(one) } } }

    /** All the stations that the words can mean. "Tel Aviv" is four stations, and a train from any of them is good. */
    fun stations(table: Timetable, text: String): List<Stop> {
        val wanted = pieces(text)
        return table.stations.filter { fits(wanted, it.name) || fits(wanted, it.english) }.ifEmpty { NameMatcher.find(wanted.joinToString(" "), table.stations) { listOf(it.name, it.english) } }
    }

    /** Stops by number or by name. Stops with one name in one city stay together: they are the two sides of the road. */
    suspend fun stops(table: Timetable, text: String): List<List<Stop>> {
        val number = pieces(text).singleOrNull()?.toIntOrNull()
        if (number != null) table.stops.filter { it.code == number }.let { if (it.isNotEmpty()) return listOf(it) }
        val wanted = pieces(text)
        val near = if (device.isGranted(AppPermission.LOCATION)) finder.here() else null
        fun far(stop: Stop) = near?.let { meters(it.latitude, it.longitude, stop.lat, stop.lon) } ?: 0.0
        var found = table.stops.filter { fits(wanted, "${it.name} ${it.city}") || fits(wanted, it.english) }
        if (found.isEmpty() && near != null) found = NameMatcher.find(wanted.joinToString(" "), table.near(near.latitude, near.longitude, 8_000.0).map { it.first }) { listOf(it.name, it.english) }
        val exact = found.filter { pieces(it.name).size == wanted.size || pieces(it.english).size == wanted.size }
        return exact.ifEmpty { found }.groupBy { it.name to it.city }.values.sortedBy { all -> all.minOf(::far) }
    }

    fun stopsByCode(table: Timetable, codes: Set<Int>) = table.stops.filter { it.code in codes }

    suspend fun place(text: String): Place {
        places.find(text)?.let { return it }
        if (device.isOnline()) addresses.find(text)?.let { return it.copy(name = it.name.ifBlank { text }) }
        val table = table()
        (stations(table, text).takeIf { pieces(text).isNotEmpty() }?.firstOrNull() ?: stops(table, text).firstOrNull()?.first())?.let { return Place(it.name, it.lat, it.lon) }
        throw TransitProblem(LocalizedText("לא מצאתי את המקום \"$text\".", "I could not find the place \"$text\"."))
    }

    // Departures

    private fun minutes(meters: Double) = ceil(meters * 1.3 / 75).toInt()

    /** The next rides of each line and direction. [stops] is empty for "near me". */
    suspend fun coming(stops: List<Stop> = emptyList(), line: String? = null, towards: String? = null, from: Place? = null, spare: Int = 0, most: Int = 4): List<Coming> {
        val table = table()
        val planner = Planner(table)
        val start = time()
        val origin = from ?: if (stops.isEmpty()) here() else null
        val walks: Map<Int, Double> = when {
            stops.isNotEmpty() -> stops.associate { it.index to (origin?.let { o -> meters(o.latitude, o.longitude, it.lat, it.lon) } ?: 0.0) }
            else -> table.near(origin!!.latitude, origin.longitude, if (line == null) 500.0 else 1_500.0).associate { it.first.index to it.second }
        }
        if (walks.isEmpty()) throw TransitProblem(LocalizedText("לא מצאתי תחנה קרובה.", "I found no stop nearby."))
        val fits = { pattern: Pattern, _: Int -> (!pattern.isTrain || line == null) && (line == null || pattern.line.replace(" ", "").equals(line, true)) && (towards == null || pattern.towards(table) == towards) }
        val near = walks.keys.map { table.stops[it] }
        val all = planner.next(near, start, 3_000, fits)
        // One bus passes several stops nearby. The nearest that the user can still reach counts.
        fun reachable(departure: Departure, time: LocalDateTime) = ChronoUnit.MINUTES.between(start, time) >= minutes(walks.getValue(departure.stop.index)) + spare - (if (spare == 0) 1 else 0)
        fun List<Departure>.nearest() = groupBy { Triple(it.pattern, it.ride, it.day) }.values.map { same -> same.minBy { walks.getValue(it.stop.index) } }.sortedBy { it.time }
        fun name(one: Departure) = one.pattern.line to direction(table, one.pattern).hebrew
        val rides = all.filter { reachable(it, it.time) }.nearest()
        val planned = rides.groupBy(::name).values.map { it.first() to it.getOrNull(1)?.time }.sortedBy { it.first.time }.take(most)
        // A bus that should have come already may still be on its way. Only its live position can tell.
        val late = near.flatMap { planner.departures(it, start.minusMinutes(MOST_LATE), start.plusMinutes(30), fits) }.filter { !reachable(it, it.time) }.nearest().filter { one -> planned.isEmpty() || planned.any { name(it.first) == name(one) } }
        val seen = positions(planned.map { it.first } + late)
        val coming = late.filter { one -> estimate(table, one, seen)?.let { reachable(one, it.time.atZone(ISRAEL).toLocalDateTime()) } == true }.groupBy(::name).mapValues { it.value.first() }
        val first = planned.map { (one, then) -> coming[name(one)]?.let { it to one.time } ?: (one to then) }
        return first.map { (departure, then) -> Coming(departure, estimate(table, departure, seen), minutes(walks.getValue(departure.stop.index)), then) }.sortedBy { it.time }
    }

    private suspend fun positions(departures: List<Departure>): Map<Int, List<LivePosition>> {
        if (!device.isOnline() || !settings.current().transitLive) return emptyMap()
        val soon = departures.filter { ChronoUnit.MINUTES.between(time(), it.time) in -30..75 }.map { it.pattern.route }.distinct().take(4)
        return coroutineScope { soon.map { route -> async { route to live.positions(route).orEmpty() } }.awaitAll().toMap() }
    }
    private fun estimate(table: Timetable, departure: Departure, seen: Map<Int, List<LivePosition>>) = seen[departure.pattern.route]?.let { LiveMath.estimate(table, departure, it, Instant.ofEpochMilli(now.millis())) }
    suspend fun liveOf(departure: Departure): LiveEstimate? = estimate(table(), departure, positions(listOf(departure)))

    /** Trains from any of [from] to any of [to], without a change. */
    suspend fun trains(from: List<Stop>, to: List<Stop>, most: Int = 3): List<Pair<Coming, Pair<Stop, LocalDateTime>>> {
        val table = table()
        val goals = to.map { it.index }.toSet()
        fun goal(pattern: Pattern, at: Int) = (at + 1..pattern.stops.lastIndex).firstOrNull { pattern.stops[it] in goals && pattern.canGetOff(it) }
        val rides = Planner(table).next(from, time(), 200) { pattern, at -> pattern.isTrain && goal(pattern, at) != null }.distinctBy { Triple(it.pattern, it.ride, it.day) }.take(most)
        val seen = positions(rides)
        return rides.map { ride -> val off = goal(ride.pattern, ride.at)!!; Coming(ride, estimate(table, ride, seen), 0) to (table.stops[ride.pattern.stops[off]] to ride.timeAt(off)) }
    }

    suspend fun trips(from: Pair<Double, Double>, to: Place, by: LocalDateTime?, onlyTrains: Boolean = false): List<Trip> {
        val planner = Planner(table())
        val goal = to.latitude to to.longitude
        return withContext(Dispatchers.Default) { if (by == null) planner.trips(from, goal, time(), onlyTrains) else planner.tripsBy(from, goal, by, time(), onlyTrains) }.also { lastTrip = it.firstOrNull() ?: lastTrip }
    }

    /** The ride in which the user probably sits now, for the timetable backup of "wake me at the stop". Null when it is not clear. */
    suspend fun rideNow(near: Place, stop: Stop, line: String?): Departure? {
        val table = table()
        val start = time()
        lastTrip?.rides?.lastOrNull { it.stop.name == stop.name && it.arrival > start && it.from.time < start.plusMinutes(20) }?.let { return it.from }
        if (line == null && stop !in table.stations) return null
        val close = table.near(near.latitude, near.longitude, if (line == null) 3_000.0 else 700.0).map { it.first }
        return close.flatMap { board -> Planner(table).departures(board, start.minusMinutes(12), start.plusMinutes(12)) { pattern, at -> (line?.equals(pattern.line, true) ?: pattern.isTrain) && (at + 1..pattern.stops.lastIndex).any { pattern.stops[it] == stop.index } } }
            .minByOrNull { kotlin.math.abs(ChronoUnit.MINUTES.between(start, it.time)) }
    }

    // Words

    fun direction(table: Timetable, pattern: Pattern): LocalizedText {
        val last = table.stops[pattern.stops.last()]
        return if (pattern.isTrain) last.both() else pattern.towards(table).let { LocalizedText(it, "\u2068$it\u2069") }
    }

    fun title(table: Timetable, pattern: Pattern): LocalizedText = direction(table, pattern).let {
        when {
            pattern.isTrain -> LocalizedText("רכבת לכיוון ${it.hebrew}", "Train towards ${it.english}")
            pattern.kind == 0 -> LocalizedText("הרכבת הקלה ${pattern.line} לכיוון ${it.hebrew}", "Light rail ${pattern.line} towards ${it.english}")
            else -> LocalizedText("קו ${pattern.line} לכיוון ${it.hebrew}", "Line ${pattern.line} towards ${it.english}")
        }
    }

    /** Never without saying where the time comes from. */
    fun moment(time: LocalDateTime, live: LiveEstimate?): LocalizedText {
        val start = time()
        val left = ChronoUnit.MINUTES.between(start.truncatedTo(ChronoUnit.MINUTES), time)
        val at = Say.moment(time, start.toLocalDate())
        val clock = "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
        val soon = when {
            left < 1 -> LocalizedText("עכשיו", "now")
            left < 60 -> Say.duration(left * 60).let { LocalizedText("בעוד ${it.hebrew} ($clock)", "in ${it.english} ($clock)") }
            else -> at
        }
        if (live == null) return LocalizedText("${soon.hebrew}, לפי לוח הזמנים", "${soon.english}, from the timetable")
        val age = Duration.between(live.seen, Instant.ofEpochMilli(now.millis())).toMinutes().coerceAtLeast(0)
        val seen = if (age < 1) LocalizedText("נראה עכשיו", "seen just now") else Say.duration(age * 60).let { LocalizedText("נראה לפני ${it.hebrew}", "seen ${it.english} ago") }
        return LocalizedText("${soon.hebrew}, חי בהערכה, ${seen.hebrew}", "${soon.english}, live estimate, ${seen.english}")
    }

    fun words(table: Timetable, coming: List<Coming>): LocalizedText {
        val note = late(coming.first().departure.time)
        fun line(one: Coming, hebrew: Boolean): String {
            val stop = one.departure.stop.both(); val name = title(table, one.departure.pattern); val time = moment(one.time, one.live)
            val then = one.then?.takeIf { it.toLocalDate() == one.time.toLocalDate() }?.let { "%02d:%02d".format(Locale.ROOT, it.hour, it.minute) }
            return if (hebrew) "${name.hebrew}: ${time.hebrew}. תחנה: ${stop.hebrew}" + (if (one.walk > 1) ", ${one.walk} דקות הליכה" else "") + (then?.let { ". אחריו ב-$it" } ?: "") + "."
            else "${name.english}: ${time.english}. Stop: ${stop.english}" + (if (one.walk > 1) ", ${one.walk} minutes on foot" else "") + (then?.let { ". Then at $it" } ?: "") + "."
        }
        return LocalizedText(note.hebrew + coming.joinToString("\n") { line(it, true) }, note.english + coming.joinToString("\n") { line(it, false) })
    }

    /** Said first when the next one is far away. */
    fun late(first: LocalDateTime): LocalizedText {
        val start = time()
        if (first < start.plusHours(3)) return LocalizedText("", "")
        val weekend = start.dayOfWeek.value in 5..6
        app.ultron.assistant.core.handy.Dates.restDay(start.toLocalDate())?.let { return LocalizedText("אין נסיעה בשעות הקרובות, בגלל ${it.hebrew}. הבאה:\n", "Nothing runs in the next hours, because of ${it.english}. The next one:\n") }
        return LocalizedText("אין נסיעה בשעות הקרובות." + (if (weekend) " בשישי ובשבת רוב הקווים לא נוסעים." else "") + " הבאה:\n", "Nothing runs in the next hours." + (if (weekend) " Most lines do not run on Friday evening and Saturday." else "") + " The next one:\n")
    }

    private fun clock(time: LocalDateTime) = "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
    fun words(table: Timetable, trips: List<Trip>, goal: String): LocalizedText {
        val start = time()
        fun leg(leg: Leg, hebrew: Boolean): String = when (leg) {
            is Leg.Walk -> Say.duration(leg.minutes * 60L).let { if (hebrew) "הליכה של ${it.hebrew}" else "walk ${it.english}" }
            is Leg.Ride -> leg.from.pattern.let { p ->
                if (hebrew) "${if (p.isTrain) "רכבת" else "קו ${p.line}"} ב-${clock(leg.from.time)} מ${leg.from.stop.both().hebrew} עד ${leg.stop.both().hebrew} (${clock(leg.arrival)})"
                else "${if (p.isTrain) "train" else "line ${p.line}"} at ${clock(leg.from.time)} from ${leg.from.stop.both().english} to ${leg.stop.both().english} (${clock(leg.arrival)})"
            }
        }
        fun one(trip: Trip, i: Int, hebrew: Boolean): String {
            val changes = trip.rides.size - 1; val long = Say.duration(trip.minutes * 60L); val leave = Say.moment(trip.leave, start.toLocalDate())
            val head = if (hebrew) "${i + 1}. יציאה ${leave.hebrew}, הגעה ב-${clock(trip.arrive)}. ${long.hebrew}, " + when (changes) { 0 -> "בלי החלפה"; 1 -> "החלפה אחת"; else -> "$changes החלפות" }
            else "${i + 1}. Leave ${leave.english}, arrive at ${clock(trip.arrive)}. ${long.english}, " + when (changes) { 0 -> "no change"; 1 -> "one change"; else -> "$changes changes" }
            return "$head.\n   " + trip.legs.joinToString(if (hebrew) ", ואז " else ", then ") { leg(it, hebrew) }
        }
        return LocalizedText(
            "אל $goal, לפי לוח הזמנים ולא בזמן אמת:\n" + trips.mapIndexed { i, t -> one(t, i, true) }.joinToString("\n") + "\nההליכה מחושבת בקו ישר. אפשר לבדוק גם במפות.",
            "To $goal, from the timetable and not live:\n" + trips.mapIndexed { i, t -> one(t, i, false) }.joinToString("\n") + "\nWalks are measured in a straight line. You can also check in Maps.",
        )
    }

    private companion object { const val MOST_LATE = 30L; val NOISE = setOf("תחנת", "תחנה", "התחנה", "בתחנת", "רכבת", "הרכבת", "station", "stop", "train", "the", "bus") }
}

/** Signs in Israel are in Hebrew, so names stay in Hebrew also in English sentences. The marks keep the times next to them in order. */
fun Stop.both() = LocalizedText(name, "\u2068$name\u2069")
