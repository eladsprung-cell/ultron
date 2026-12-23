package app.ultron.assistant.core.transit

import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

const val TRAIN = 2

class Stop(val index: Int, val code: Int, val name: String, val english: String, val city: String, val lat: Double, val lon: Double)

/** All rides of one line that stop at the same places after the same minutes. */
class Pattern(
    val route: Int, val agency: Int, val kind: Int, val line: String, private val head: String, val stops: IntArray, val minutes: IntArray, private val flags: ByteArray,
    /** When each ride leaves its first stop, in minutes of the day it belongs to. Can be more than 24 hours. Sorted. */
    val starts: IntArray, private val masks: LongArray,
) {
    fun runs(ride: Int, day: Int) = day in 0..63 && masks[ride] shr day and 1L == 1L
    fun canGetOn(at: Int) = at < stops.lastIndex && flags[at].toInt() and 1 == 0
    fun canGetOff(at: Int) = at > 0 && flags[at].toInt() and 2 == 0
    fun towards(table: Timetable) = head.ifBlank { table.stops[stops.last()].let { it.city.ifBlank { it.name } } }
    val isTrain get() = kind == TRAIN
}

fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
    hypot((lat2 - lat1) * 111_320, (lon2 - lon1) * 111_320 * cos(Math.toRadians((lat1 + lat2) / 2)))

/** The planned timetable of the whole country. Made by tools/timetable/build.py. Nothing in it is live. */
class Timetable(val from: LocalDate, val days: Int, val agencies: Map<Int, String>, val stops: List<Stop>, val patterns: List<Pattern>) {
    /** For each stop: the patterns that stop there and at which place, one after the other. */
    private val visits: Array<IntArray> by lazy {
        val counts = IntArray(stops.size)
        patterns.forEach { p -> p.stops.forEach { counts[it] += 2 } }
        val all = Array(stops.size) { IntArray(counts[it]) }
        counts.fill(0)
        patterns.forEachIndexed { i, p -> p.stops.forEachIndexed { at, stop -> all[stop][counts[stop]++] = i; all[stop][counts[stop]++] = at } }
        all
    }
    val until: LocalDate get() = from.plusDays(days - 1L)

    fun day(date: LocalDate): Int = (date.toEpochDay() - from.toEpochDay()).let { if (it in 0 until days.toLong()) it.toInt() else -1 }
    fun name(stop: Int) = stops[stop].name
    inline fun visits(stop: Int, each: (Pattern, Int) -> Unit) { val all = at(stop); for (i in all.indices step 2) each(patterns[all[i]], all[i + 1]) }
    fun at(stop: Int): IntArray = visits[stop]

    private fun row(degrees: Double) = floor(degrees / CELL).toInt()
    private val cells: Map<Int, List<Stop>> by lazy { stops.groupBy { row(it.lat) * 100_000 + row(it.lon) } }

    /** The stops up to [within] meters away in a straight line, nearest first. */
    fun near(lat: Double, lon: Double, within: Double): List<Pair<Stop, Double>> {
        val steps = (within / 111_320 / CELL / cos(Math.toRadians(lat))).toInt() + 1
        val found = mutableListOf<Pair<Stop, Double>>()
        for (y in -steps..steps) for (x in -steps..steps) cells[(row(lat) + y) * 100_000 + row(lon) + x]?.forEach { stop ->
            meters(lat, lon, stop.lat, stop.lon).let { if (it <= within) found += stop to it }
        }
        return found.sortedBy { it.second }
    }

    /** The stations of the railway. */
    val stations: List<Stop> by lazy { patterns.filter { it.isTrain }.flatMap { it.stops.asList() }.distinct().map { stops[it] } }

    companion object {
        const val VERSION = 1
        private const val CELL = 0.005

        /** Throws IOException when the file is damaged or was made for another version of the app. */
        fun read(file: InputStream): Timetable = try {
            GZIPInputStream(file, 65_536).use { Reader(it.readBytes()).table() }
        } catch (e: RuntimeException) { throw IOException("Damaged timetable", e) }
    }

    private class Reader(private val bytes: ByteArray) {
        private var at = 0
        private fun long(): Long { var n = 0L; var shift = 0; while (true) { val b = bytes[at++].toInt(); n = n or ((b and 127).toLong() shl shift); if (b >= 0) return n; shift += 7 } }
        private fun int() = long().toInt()
        private fun signed(): Int = int().let { if (it and 1 == 0) it shr 1 else -(it + 1 shr 1) }
        // The same words come back thousands of times.
        private val words = HashMap<String, String>()
        private fun text(): String { val size = int(); return String(bytes, at, size, Charsets.UTF_8).also { at += size }.let { words.getOrPut(it) { it } } }

        fun table(): Timetable {
            require(bytes[0] == 'U'.code.toByte() && bytes[1] == 'T'.code.toByte() && bytes[2] == 'T'.code.toByte())
            at = 3
            require(int() == VERSION)
            val from = LocalDate.ofEpochDay(long())
            val days = int()
            val agencies = (0 until int()).associate { int() to text() }
            var lat = 0
            var lon = 0
            val stops = List(int()) { i -> val code = int(); val name = text(); val english = text(); val city = text(); lat += signed(); lon += signed(); Stop(i, code, name, english, city, lat / 1e5, lon / 1e5) }
            val masks = LongArray(int()) { long() }
            val patterns = List(int()) {
                val route = int(); val agency = int(); val kind = int(); val line = text(); val head = text()
                val size = int()
                val ids = IntArray(size); val minutes = IntArray(size); val flags = ByteArray(size)
                var stop = 0
                var minute = 0
                for (i in 0 until size) { stop += signed(); val packed = int(); minute += packed shr 2; ids[i] = stop; minutes[i] = minute; flags[i] = (packed and 3).toByte() }
                val rides = int()
                val starts = IntArray(rides); val when_ = LongArray(rides)
                var start = 0
                for (i in 0 until rides) { start += int(); starts[i] = start; when_[i] = masks[int()] }
                Pattern(route, agency, kind, line, head, ids, minutes, flags, starts, when_)
            }
            return Timetable(from, days, agencies, stops, patterns)
        }
    }
}
