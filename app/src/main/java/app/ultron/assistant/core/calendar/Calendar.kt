package app.ultron.assistant.core.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import app.ultron.assistant.core.schedule.toMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [repeats] events are not changed by Ultron, because one word could change years of meetings. */
data class CalendarEvent(val id: Long, val title: String, val start: LocalDateTime, val end: LocalDateTime, val allDay: Boolean, val place: String = "", val repeats: Boolean = false, val canChange: Boolean = true)

interface CalendarBox {
    suspend fun between(from: LocalDateTime, to: LocalDateTime): List<CalendarEvent>
    suspend fun add(title: String, start: LocalDateTime, minutes: Int, allDay: Boolean): Boolean
    suspend fun add(title: String, start: LocalDateTime, minutes: Int, allDay: Boolean, place: String): Boolean = add(title, start, minutes, allDay)
    suspend fun move(event: CalendarEvent, start: LocalDateTime): Boolean
    suspend fun rename(event: CalendarEvent, title: String): Boolean
    suspend fun delete(event: CalendarEvent): Boolean
}

/** The phone's own calendars, through Android's calendar storage. The caller checks the permission. */
class AndroidCalendarBox @Inject constructor(@param:ApplicationContext private val context: Context) : CalendarBox {
    private val resolver get() = context.contentResolver

    override suspend fun between(from: LocalDateTime, to: LocalDateTime): List<CalendarEvent> = withContext(Dispatchers.IO) {
        val address = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from.toMillis()); ContentUris.appendId(it, to.toMillis()) }.build()
        val columns = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION, Instances.RRULE, Instances.CALENDAR_ACCESS_LEVEL)
        resolver.query(address, columns, "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")?.use { row ->
            buildList {
                while (row.moveToNext()) {
                    val allDay = row.getInt(4) == 1
                    // Android keeps whole days in UTC.
                    val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
                    fun time(column: Int) = LocalDateTime.ofInstant(Instant.ofEpochMilli(row.getLong(column)), zone)
                    val event = CalendarEvent(
                        row.getLong(0), row.getString(1).orEmpty(), time(2), time(3), allDay, row.getString(5).orEmpty(),
                        !row.getString(6).isNullOrEmpty(), row.getInt(7) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                    )
                    if (event.start < to && event.end > from) add(event)
                }
            }
        }.orEmpty().distinctBy { it.id to it.start }
    }

    override suspend fun add(title: String, start: LocalDateTime, minutes: Int, allDay: Boolean) = add(title, start, minutes, allDay, "")
    override suspend fun add(title: String, start: LocalDateTime, minutes: Int, allDay: Boolean, place: String): Boolean = withContext(Dispatchers.IO) {
        val calendar = resolver.query(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID), "${Calendars.VISIBLE} = 1 AND ${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}", null,
            "${Calendars.IS_PRIMARY} DESC, ${Calendars._ID} ASC",
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return@withContext false
        val values = times(start, minutes.toLong(), allDay).apply {
            put(Events.CALENDAR_ID, calendar)
            put(Events.TITLE, title)
            if (place.isNotBlank()) put(Events.EVENT_LOCATION, place)
        }
        resolver.insert(Events.CONTENT_URI, values) != null
    }

    override suspend fun move(event: CalendarEvent, start: LocalDateTime) =
        change(event, times(start, java.time.Duration.between(event.start, event.end).toMinutes(), event.allDay))

    override suspend fun rename(event: CalendarEvent, title: String) = change(event, ContentValues().apply { put(Events.TITLE, title) })

    override suspend fun delete(event: CalendarEvent) = withContext(Dispatchers.IO) { resolver.delete(address(event), null, null) > 0 }

    private suspend fun change(event: CalendarEvent, values: ContentValues) = withContext(Dispatchers.IO) { resolver.update(address(event), values, null, null) > 0 }
    private fun address(event: CalendarEvent) = ContentUris.withAppendedId(Events.CONTENT_URI, event.id)

    private fun times(start: LocalDateTime, minutes: Long, allDay: Boolean) = ContentValues().apply {
        val zone = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()
        val from = if (allDay) start.toLocalDate().atStartOfDay() else start
        put(Events.DTSTART, from.atZone(zone).toInstant().toEpochMilli())
        put(Events.DTEND, (if (allDay) from.plusDays((minutes / 1440).coerceAtLeast(1)) else from.plusMinutes(minutes)).atZone(zone).toInstant().toEpochMilli())
        put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else ZoneId.systemDefault().id)
        put(Events.ALL_DAY, if (allDay) 1 else 0)
    }
}

fun LocalDate.wholeDay() = atStartOfDay() to plusDays(1).atStartOfDay()
