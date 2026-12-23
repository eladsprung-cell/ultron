package app.ultron.assistant.core.calendar

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import java.time.LocalDateTime
import java.util.Locale
import javax.inject.Inject

/** Looks for something else at the same time. It only reads. */
class Clashes @Inject constructor(private val calendar: CalendarBox, private val settings: SettingsStore, private val device: DeviceState) {
    /** Whole days are no clash: a birthday does not take the time. */
    suspend fun at(start: LocalDateTime, minutes: Long, except: Long? = null): List<CalendarEvent> {
        if (!settings.current().clashWarn || !device.isGranted(AppPermission.CALENDAR)) return emptyList()
        val end = start.plusMinutes(minutes.coerceAtLeast(1))
        return calendar.between(start, end).filter { !it.allDay && it.id != except && it.start < end && it.end > start }.sortedBy { it.start }
    }

    /** The first free time after it on the same day, at a round quarter. */
    suspend fun free(start: LocalDateTime, minutes: Long, except: Long? = null): LocalDateTime? {
        val busy = calendar.between(start, start.toLocalDate().plusDays(1).atStartOfDay()).filter { !it.allDay && it.id != except }.sortedBy { it.start }
        var at = start
        for (event in busy) if (event.start < at.plusMinutes(minutes) && event.end > at) at = quarter(event.end)
        return at.takeIf { it > start && it.plusMinutes(minutes) <= start.toLocalDate().atTime(23, 0) }
    }

    companion object {
        private fun quarter(time: LocalDateTime): LocalDateTime = time.withSecond(0).withNano(0).let { if (it.minute % 15 == 0) it else it.plusMinutes(15L - it.minute % 15) }
        fun clock(time: LocalDateTime) = "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
        fun said(events: List<CalendarEvent>): LocalizedText = events.take(3).joinToString(", ") { "\"${it.title}\" ${clock(it.start)}-${clock(it.end)}" }.let { LocalizedText("זה מתנגש עם $it.", "This clashes with $it.") }
    }
}
