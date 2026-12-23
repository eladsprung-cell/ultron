package app.ultron.assistant.core.transit

import android.content.Context
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.core.ErrorLog
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.info.Web
import app.ultron.assistant.core.schedule.Now
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.lang.ref.SoftReference
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

val ISRAEL: ZoneId = ZoneId.of("Asia/Jerusalem")
fun Now.israel(): LocalDateTime = Instant.ofEpochMilli(millis()).atZone(ISRAEL).toLocalDateTime()

/** Something that cannot be answered, in words for the user. */
class TransitProblem(val text: LocalizedText, val needsPlace: Boolean = false) : Exception(text.english)

/** Which days the timetable on the phone covers. */
data class TimetableInfo(val from: LocalDate, val until: LocalDate, val bytes: Long)

/**
 * The timetable of the whole country, made small once a day by GitHub from the files of the Ministry of Transport.
 * Nothing is downloaded until the user asks about a bus, a train or a trip for the first time.
 */
@Singleton
class TimetableStore @Inject constructor(@ApplicationContext context: Context, private val web: Web, private val device: DeviceState, private val now: Now) {
    private val folder = File(context.noBackupFilesDir, "transit")
    private val newest = File(folder, "newest.gz")
    /** The ministry's file sometimes starts tomorrow. Until then the one before it is used. */
    private val before = File(folder, "before.gz")
    private val lock = Mutex()
    private var loaded = SoftReference<Timetable>(null)
    /** Read again on a new day, because then the newest file may have started. */
    private var loadedOn: LocalDate? = null
    private var failedAt = 0L
    val info = MutableStateFlow<TimetableInfo?>(null)

    private fun read(file: File): Timetable? = if (!file.exists()) null else try { file.inputStream().use(Timetable::read) } catch (e: IOException) { ErrorLog.note("timetable", e); file.delete(); null }
    private fun Timetable.covers(day: LocalDate) = !day.isBefore(from) && !day.isAfter(until)

    suspend fun table(refresh: Boolean = false): Timetable = lock.withLock {
        withContext(Dispatchers.IO) {
            val today = now.israel().toLocalDate()
            val age = now.millis() - newest.lastModified()
            val old = !newest.exists() || age !in 0..FRESH
            if (refresh || old && now.millis() - failedAt > RETRY) download(today)
            val table = loaded.get()?.takeIf { it.covers(today) && loadedOn == today } ?: read(newest)?.takeIf { it.covers(today) } ?: read(before)?.takeIf { it.covers(today) }
            if (table == null) throw TransitProblem(
                if (!device.isOnline()) LocalizedText("בפעם הראשונה צריך אינטרנט, כדי להוריד את לוח הזמנים (בערך 1 מגה).", "The first time needs internet, to download the timetable (about 1 MB).")
                else LocalizedText("אין לי עכשיו לוח זמנים מעודכן. אפשר לומר: איך מגיעים לתל אביב בתחבורה ציבורית, ואני אפתח מפה.", "I have no up to date timetable now. You can say: how do I get to Tel Aviv by public transport, and I will open a map."),
            )
            loaded = SoftReference(table)
            loadedOn = today
            info.value = TimetableInfo(table.from, table.until, newest.length())
            table
        }
    }

    private suspend fun download(today: LocalDate) {
        if (!device.isOnline()) return
        try {
            val bytes = web.get(ADDRESS)
            val table = bytes.inputStream().use(Timetable::read)
            folder.mkdirs()
            if (!table.covers(today) && read(newest)?.covers(today) == true) newest.renameTo(before)
            // Written beside it first, so that a full phone does not leave half a file.
            val part = File(folder, "part").apply { writeBytes(bytes) }
            if (!part.renameTo(newest)) throw IOException("Could not save")
            newest.setLastModified(now.millis())
            loaded = SoftReference(null)
            failedAt = 0
        } catch (e: IOException) { failedAt = now.millis(); ErrorLog.note("timetable", e) }
    }

    companion object {
        const val ADDRESS = "https://github.com/${BuildConfig.RELEASES_REPO}/releases/download/timetable/timetable.gz"
        private const val FRESH = 20 * 60 * 60_000L
        private const val RETRY = 10 * 60_000L
    }
}
