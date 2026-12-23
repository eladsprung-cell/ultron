package app.ultron.assistant.core.phone

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import app.ultron.assistant.core.schedule.Now
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DataPeriod { TODAY, YESTERDAY, WEEK, MONTH, LAST_MONTH }
data class AppData(val name: String, val pack: String?, val bytes: Long) {
    val hebrew get() = when (name) { HOTSPOT -> "נקודה חמה"; DELETED -> "אפליקציות שנמחקו"; else -> name }
    internal companion object { const val HOTSPOT = "Hotspot"; const val DELETED = "Deleted apps" }
}
/** What the phone counted. A mobile company counts by its own days and rounding. */
data class DataSum(val total: Long, val apps: List<AppData>)

/** How much data was used, from Android's own counters. Needs the "usage access" permission, and nothing is kept. */
@Singleton
class DataUse @Inject constructor(@param:ApplicationContext private val context: Context, private val now: Now) {
    suspend fun sum(period: DataPeriod, wifi: Boolean): DataSum? = withContext(Dispatchers.IO) {
        val stats = context.getSystemService(NetworkStatsManager::class.java) ?: return@withContext null
        @Suppress("DEPRECATION") val kind = if (wifi) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE
        val (from, to) = range(period, LocalDateTime.ofInstant(Instant.ofEpochMilli(now.millis()), ZoneId.systemDefault())).let { (a, b) -> a.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() to b.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        try {
            val whole = stats.querySummaryForDevice(kind, null, from, to)?.let { it.rxBytes + it.txBytes } ?: return@withContext null
            val each = HashMap<Int, Long>()
            stats.querySummary(kind, null, from, to)?.use { rows ->
                val one = NetworkStats.Bucket()
                while (rows.hasNextBucket()) { rows.getNextBucket(one); each.merge(one.uid, one.rxBytes + one.txBytes, Long::plus) }
            }
            DataSum(whole, each.filter { it.value > 0 }.map { (uid, bytes) -> named(uid, bytes) }.groupBy { it.name }.map { (_, same) -> same[0].copy(bytes = same.sumOf { it.bytes }) }.sortedByDescending { it.bytes })
        } catch (_: SecurityException) { null } catch (_: android.os.RemoteException) { null } catch (_: IllegalStateException) { null }
    }

    private fun named(uid: Int, bytes: Long): AppData {
        val manager = context.packageManager
        val pack = manager.getPackagesForUid(uid)?.firstOrNull()
        val name = when {
            uid == NetworkStats.Bucket.UID_TETHERING -> AppData.HOTSPOT
            uid == NetworkStats.Bucket.UID_REMOVED -> AppData.DELETED
            uid < 10_000 -> "Android"
            else -> pack?.let { runCatching { manager.getApplicationLabel(manager.getApplicationInfo(it, 0)).toString() }.getOrDefault(it) } ?: "Android"
        }
        return AppData(name, pack, bytes)
    }

    companion object {
        internal fun range(period: DataPeriod, now: LocalDateTime): Pair<LocalDateTime, LocalDateTime> {
            val today: LocalDate = now.toLocalDate(); val month = today.withDayOfMonth(1)
            return when (period) {
                DataPeriod.TODAY -> today.atStartOfDay() to now
                DataPeriod.YESTERDAY -> today.minusDays(1).atStartOfDay() to today.atStartOfDay()
                DataPeriod.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).atStartOfDay() to now
                DataPeriod.MONTH -> month.atStartOfDay() to now
                DataPeriod.LAST_MONTH -> month.minusMonths(1).atStartOfDay() to month.atStartOfDay()
            }
        }
        /** Counted in thousands, like the phone's settings. */
        fun size(bytes: Long): String = when {
            bytes >= 1_000_000_000 -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1e9)
            bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
            else -> "${bytes / 1_000} KB"
        }
    }
}
