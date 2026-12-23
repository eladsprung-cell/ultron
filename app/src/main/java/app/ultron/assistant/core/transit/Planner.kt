package app.ultron.assistant.core.transit

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** One ride on one day, seen from the stop where the user gets on. */
data class Departure(val pattern: Pattern, val ride: Int, val day: LocalDate, val at: Int, val stop: Stop, val time: LocalDateTime) {
    fun timeAt(place: Int): LocalDateTime = day.atStartOfDay().plusMinutes((pattern.starts[ride] + pattern.minutes[place]).toLong())
    val rideStart: LocalDateTime get() = day.atStartOfDay().plusMinutes(pattern.starts[ride].toLong())
}

sealed interface Leg {
    data class Walk(val minutes: Int, val meters: Int) : Leg
    data class Ride(val from: Departure, val off: Int, val stop: Stop) : Leg { val arrival: LocalDateTime get() = from.timeAt(off) }
}

data class Trip(val leave: LocalDateTime, val arrive: LocalDateTime, val legs: List<Leg>) {
    val rides get() = legs.filterIsInstance<Leg.Ride>()
    val minutes get() = ChronoUnit.MINUTES.between(leave, arrive).toInt()
}

/** Next departures and whole trips, from the planned timetable. Walks are measured in a straight line, and a third is added. */
class Planner(private val table: Timetable) {
    private fun walk(meters: Double) = ceil(meters * 1.3 / 75).toInt()

    /** Every departure from [stop] after [from] and before [until], in order. */
    fun departures(stop: Stop, from: LocalDateTime, until: LocalDateTime, wanted: (Pattern, Int) -> Boolean = { _, _ -> true }): List<Departure> {
        val found = mutableListOf<Departure>()
        // A ride after midnight can still belong to the day before.
        var day = from.toLocalDate().minusDays(1)
        while (!day.isAfter(until.toLocalDate())) {
            val index = table.day(day)
            if (index >= 0) {
                val low = ChronoUnit.MINUTES.between(day.atStartOfDay(), from)
                val high = ChronoUnit.MINUTES.between(day.atStartOfDay(), until)
                table.visits(stop.index) { pattern, at ->
                    if (pattern.canGetOn(at) && wanted(pattern, at)) pattern.starts.forEachIndexed { ride, start ->
                        val minute = start + pattern.minutes[at]
                        if (minute in low..high && pattern.runs(ride, index)) found += Departure(pattern, ride, day, at, stop, day.atStartOfDay().plusMinutes(minute.toLong()))
                    }
                }
            }
            day = day.plusDays(1)
        }
        return found.sortedBy { it.time }
    }

    /** The first departures, however far away the day is. After the last bus on Friday this finds the one on Saturday night. */
    fun next(stops: List<Stop>, from: LocalDateTime, most: Int, wanted: (Pattern, Int) -> Boolean = { _, _ -> true }): List<Departure> {
        val end = table.until.plusDays(1).atStartOfDay()
        var start = from
        var hours = 2L
        while (start < end) {
            val until = minOf(start.plusHours(hours), end)
            val found = stops.flatMap { departures(it, start, until, wanted) }.sortedBy { it.time }
            if (found.isNotEmpty()) return found.take(most)
            start = until.plusMinutes(1)
            hours = 24
        }
        return emptyList()
    }

    private class Labels(size: Int) {
        val arrive = IntArray(size) { NEVER }
        val pattern = IntArray(size) { -1 }
        val ride = IntArray(size); val day = IntArray(size); val on = IntArray(size); val off = IntArray(size)
        /** The stop from which the user walked here, or -1. */
        val walkedFrom = IntArray(size) { -1 }
    }

    /** The earliest arrivals for no change, one change and so on. Minutes are counted from the start of the first day. */
    private fun search(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, start: LocalDateTime, onlyTrains: Boolean): List<Trip> {
        val zero = start.toLocalDate().atStartOfDay()
        val now = ChronoUnit.MINUTES.between(zero, start).toInt()
        val reach = if (onlyTrains) 300.0 else 900.0
        val goals = table.near(toLat, toLon, reach).associate { (stop, far) -> stop.index to walk(far) }
        val best = IntArray(table.stops.size) { NEVER }
        val walkIn = IntArray(table.stops.size)
        var marked = HashSet<Int>()
        val first = Labels(table.stops.size)
        table.near(fromLat, fromLon, reach).forEach { (stop, far) -> walkIn[stop.index] = walk(far); first.arrive[stop.index] = now + walk(far); best[stop.index] = now + walk(far); marked += stop.index }
        val rounds = mutableListOf(first)
        val trips = mutableListOf<Trip>()
        var bestArrival = NEVER
        repeat(if (onlyTrains) 3 else 4) {
            val before = rounds.last()
            val labels = Labels(table.stops.size)
            // For each pattern, the first place where the user can get on.
            val lines = HashMap<Int, Int>()
            marked.forEach { stop -> val all = table.at(stop); for (i in all.indices step 2) lines.merge(all[i], all[i + 1], ::minOf) }
            val next = HashSet<Int>()
            for ((index, from) in lines) {
                val pattern = table.patterns[index]
                if (onlyTrains && !pattern.isTrain) continue
                var ride = -1; var shift = 0; var on = 0
                for (at in from until pattern.stops.size) {
                    val stop = pattern.stops[at]
                    if (ride >= 0 && pattern.canGetOff(at)) {
                        val time = shift + pattern.starts[ride] + pattern.minutes[at]
                        if (time < best[stop] && time < bestArrival) {
                            best[stop] = time; labels.arrive[stop] = time; labels.pattern[stop] = index; labels.ride[stop] = ride; labels.day[stop] = shift / 1440; labels.on[stop] = on; labels.off[stop] = at; labels.walkedFrom[stop] = -1
                            next += stop
                        }
                    }
                    // Getting on needs a minute. An earlier ride than the one the user sits in is better.
                    val ready = before.arrive[stop]
                    if (ready != NEVER && pattern.canGetOn(at)) {
                        val limit = if (ride >= 0) shift + pattern.starts[ride] else NEVER
                        for (add in intArrayOf(-1440, 0, 1440)) {
                            val day = table.day(start.toLocalDate().plusDays((add / 1440).toLong()))
                            if (day < 0) continue
                            var i = pattern.starts.binarySearch(ready + (if (rounds.size > 1) 1 else 0) - add - pattern.minutes[at]).let { if (it < 0) -it - 1 else it }
                            while (i > 0 && i < pattern.starts.size && pattern.starts[i - 1] == pattern.starts[i]) i--
                            while (i < pattern.starts.size && !pattern.runs(i, day)) i++
                            if (i < pattern.starts.size && add + pattern.starts[i] < limit && (ride < 0 || add + pattern.starts[i] < shift + pattern.starts[ride])) { ride = i; shift = add; on = at }
                        }
                    }
                }
            }
            // Short walks between stops.
            for (stop in next.toList()) {
                val place = table.stops[stop]
                table.near(place.lat, place.lon, if (onlyTrains) 1.0 else 350.0).forEach { (other, far) ->
                    val time = labels.arrive[stop] + walk(far)
                    if (other.index != stop && labels.walkedFrom[stop] < 0 && time < best[other.index] && time < bestArrival) {
                        best[other.index] = time; labels.arrive[other.index] = time; labels.walkedFrom[other.index] = stop; next += other.index
                    }
                }
            }
            rounds += labels
            goals.filter { labels.arrive[it.key] != NEVER && labels.walkedFrom[it.key] < 0 }.minByOrNull { labels.arrive[it.key] + it.value }?.let { (stop, walk) ->
                val time = labels.arrive[stop] + walk
                if (time < bestArrival) { bestArrival = time; trips += build(rounds, stop, walk, walkIn, zero) }
            }
            if (next.isEmpty()) return trips
            marked = next
        }
        return trips
    }

    private fun build(rounds: List<Labels>, goal: Int, walkOut: Int, walkIn: IntArray, zero: LocalDateTime): Trip {
        val legs = ArrayDeque<Leg>()
        if (walkOut > 0) legs.addFirst(Leg.Walk(walkOut, walkOut * 75))
        var stop = goal
        for (round in rounds.lastIndex downTo 1) {
            val labels = rounds[round]
            if (labels.walkedFrom[stop] >= 0) {
                val from = labels.walkedFrom[stop]
                val minutes = labels.arrive[stop] - labels.arrive[from]
                if (minutes > 0) legs.addFirst(Leg.Walk(minutes, minutes * 75))
                stop = from
            }
            val pattern = table.patterns[labels.pattern[stop]]
            val day = zero.toLocalDate().plusDays(labels.day[stop].toLong())
            val on = labels.on[stop]
            val board = table.stops[pattern.stops[on]]
            val time = day.atStartOfDay().plusMinutes((pattern.starts[labels.ride[stop]] + pattern.minutes[on]).toLong())
            legs.addFirst(Leg.Ride(Departure(pattern, labels.ride[stop], day, on, board, time), labels.off[stop], table.stops[stop]))
            stop = board.index
        }
        val walk = walkIn[stop]
        if (walk > 0) legs.addFirst(Leg.Walk(walk, walk * 75))
        val rides = legs.filterIsInstance<Leg.Ride>()
        return Trip(rides.first().from.time.minusMinutes(walk.toLong()), rides.last().arrival.plusMinutes(walkOut.toLong()), legs.toList())
    }

    /** Up to three ways that are really different, the earliest arrival first. */
    fun trips(from: Pair<Double, Double>, to: Pair<Double, Double>, start: LocalDateTime, onlyTrains: Boolean = false): List<Trip> {
        val found = mutableListOf<Trip>()
        var at = start
        repeat(3) {
            val more = search(from.first, from.second, to.first, to.second, at, onlyTrains).ifEmpty { return@repeat }
            found += more
            at = more.minOf { it.leave }.plusMinutes(1)
        }
        // Later, slower and with as many changes: nobody wants it.
        return found.distinctBy { trip -> trip.rides.map { it.from.pattern.line to it.from.time } }
            .filter { one -> found.none { it !== one && it.leave >= one.leave && it.arrive <= one.arrive && it.rides.size <= one.rides.size && (it.leave > one.leave || it.arrive < one.arrive || it.rides.size < one.rides.size) } }
            .sortedWith(compareBy({ it.arrive }, { it.rides.size })).take(3)
    }

    /** The latest ways that still arrive by [by]. */
    fun tripsBy(from: Pair<Double, Double>, to: Pair<Double, Double>, by: LocalDateTime, now: LocalDateTime, onlyTrains: Boolean = false): List<Trip> {
        val found = mutableListOf<Trip>()
        var start = by.minusMinutes(10)
        while (start > by.minusHours(5) && found.size < 6) {
            found += search(from.first, from.second, to.first, to.second, maxOf(start, now), onlyTrains).filter { it.arrive <= by }
            if (start <= now) break
            start = start.minusMinutes(if (found.isEmpty()) 15 else 10)
        }
        return found.distinctBy { trip -> trip.rides.map { it.from.pattern.line to it.from.time } }.sortedWith(compareByDescending<Trip> { it.leave }.thenBy { it.rides.size }).take(3)
    }

    private companion object { const val NEVER = Int.MAX_VALUE / 2 }
}
