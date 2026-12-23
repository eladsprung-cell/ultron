package app.ultron.assistant.core.transit

import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException

/** Where one bus or train was, by its own GPS. */
data class LivePosition(val seen: Instant, val lat: Double, val lon: Double, val rideStart: Instant)

/** When it will probably come, worked out from where it was. Not an official forecast. */
data class LiveEstimate(val time: Instant, val seen: Instant, val lateMinutes: Int)

fun interface LiveBuses {
    /** Null when there is no answer. That is not the same as "no bus". */
    suspend fun positions(route: Int): List<LivePosition>?
}

/**
 * Hasadna's Open Bus Stride: free, no key, made by volunteers from the live data of the Ministry of Transport.
 * Asked once for each question, for one line only. Only the number of the line is sent.
 */
class StrideBuses @Inject constructor() : LiveBuses {
    private val client by lazy { OkHttpClient.Builder().callTimeout(Duration.ofSeconds(6)).build() }

    override suspend fun positions(route: Int): List<LivePosition>? = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val url = "https://open-bus-stride-api.hasadna.org.il/siri_vehicle_locations/list".toHttpUrl().newBuilder()
            .addQueryParameter("siri_routes__line_ref", "$route").addQueryParameter("recorded_at_time_from", now.minusSeconds(MOST_AGE).toString())
            .addQueryParameter("recorded_at_time_to", now.plusSeconds(60).toString()).addQueryParameter("order_by", "recorded_at_time desc").addQueryParameter("limit", "60").build()
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) read(it.body.string()) else null }
        } catch (_: IOException) { null } catch (_: JSONException) { null }
    }

    companion object {
        const val MOST_AGE = 6 * 60L
        internal fun read(json: String): List<LivePosition> = JSONArray(json).let { all -> List(all.length()) { all.getJSONObject(it) } }.mapNotNull {
            runCatching {
                LivePosition(OffsetDateTime.parse(it.getString("recorded_at_time")).toInstant(), it.getDouble("lat"), it.getDouble("lon"), OffsetDateTime.parse(it.getString("siri_ride__scheduled_start_time")).toInstant())
            }.getOrNull()
        }
    }
}

object LiveMath {
    private val ISRAEL = ZoneId.of("Asia/Jerusalem")

    /** Null when this ride has no fresh position, already passed the stop, or is too far from its way to be sure. */
    fun estimate(table: Timetable, departure: Departure, positions: List<LivePosition>, now: Instant): LiveEstimate? {
        val start = departure.rideStart.atZone(ISRAEL).toInstant()
        val seen = positions.filter { it.rideStart == start && Duration.between(it.seen, now).seconds in -60..StrideBuses.MOST_AGE }.maxByOrNull { it.seen } ?: return null
        val minutes = progress(table, departure.pattern, seen, Duration.between(start, seen.seen).toSeconds() / 60.0) ?: return null
        val left = departure.pattern.minutes[departure.at] - minutes
        if (left < 0) return null
        val time = seen.seen.plusSeconds((left * 60).toLong())
        val planned = departure.time.atZone(ISRAEL).toInstant()
        return LiveEstimate(maxOf(time, now), seen.seen, Duration.between(planned, time).toMinutes().toInt())
    }

    /** How many planned minutes of the way are behind it. A way that crosses itself has several answers: the one nearest to the clock wins. */
    private fun progress(table: Timetable, pattern: Pattern, seen: LivePosition, elapsed: Double): Double? {
        var best: Double? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until pattern.stops.lastIndex) {
            val a = table.stops[pattern.stops[i]]
            val b = table.stops[pattern.stops[i + 1]]
            val whole = meters(a.lat, a.lon, b.lat, b.lon)
            val toA = meters(a.lat, a.lon, seen.lat, seen.lon)
            val toB = meters(b.lat, b.lon, seen.lat, seen.lon)
            // How much longer the way becomes through this point. On the straight line it is nothing.
            val away = (toA + toB - whole) / 2
            if (away > maxOf(400.0, whole * 0.35)) continue
            val part = if (toA + toB < 1) 0.0 else toA / (toA + toB)
            val minute = pattern.minutes[i] + part * (pattern.minutes[i + 1] - pattern.minutes[i])
            val score = away + kotlin.math.abs(minute - elapsed) * 40
            if (score < bestScore) { bestScore = score; best = minute }
        }
        return best
    }
}
