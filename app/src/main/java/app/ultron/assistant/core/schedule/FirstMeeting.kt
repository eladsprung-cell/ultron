package app.ultron.assistant.core.schedule

import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.calendar.CalendarEvent
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** "Every workday, an hour before my first meeting." */
data class MeetingRule(val minutes: Int, val days: Set<DayOfWeek>)

/** An alarm before the first meeting of a day. The alarm itself is an ordinary one, so it rings also when Ultron is closed. */
@Singleton
class FirstMeeting @Inject constructor(private val calendar: CalendarBox, private val scheduler: Scheduler, private val settings: SettingsStore, private val device: DeviceState) {
    suspend fun first(day: LocalDate): CalendarEvent? =
        calendar.between(day.atStartOfDay(), day.plusDays(1).atStartOfDay()).filter { !it.allDay && it.start.toLocalDate() == day }.minByOrNull { it.start }

    fun label(event: CalendarEvent) = event.title.ifBlank { "·" }.take(60)

    suspend fun keep(rule: MeetingRule?) = settings.update { it.copy(meetingRule = rule?.let { one -> "${one.minutes};${one.days.joinToString(",") { day -> day.name }}" }.orEmpty()) }
    suspend fun rule(): MeetingRule? = read(settings.current().meetingRule)

    /** In the evening, for tomorrow. Says something only when the alarm is new, moved or gone. */
    suspend fun check(): LocalizedText? {
        val set = settings.current(); val rule = read(set.meetingRule) ?: return null
        val now = scheduler.localNow()
        if (!set.meetingAlarm || now.hour < EVENING || !device.isGranted(AppPermission.CALENDAR)) return null
        val day = now.toLocalDate().plusDays(1)
        if (day.dayOfWeek !in rule.days) return null
        val made = set.meetingMade.split('|').takeIf { it.size == 3 && it[0] == "$day" }
        val event = first(day); val wanted = event?.start?.minusMinutes(rule.minutes.toLong())?.takeIf { it > now }
        if (made != null && made[2] == wanted?.toString().orEmpty()) return null
        // Only the alarm that this rule made is ever taken away.
        val old = made?.get(1)?.toLongOrNull()?.let { scheduler.find(it) }
        if (made != null && made[2].isNotEmpty() && old == null) return null // The user deleted it, so it stays away.
        old?.let { scheduler.delete(it.id) }
        val alarm = if (wanted == null || event == null) null else scheduler.plan(Kind.ALARM, wanted, label = label(event))
        settings.update { it.copy(meetingMade = "$day|${alarm?.id ?: ""}|${wanted?.toString().orEmpty()}") }
        return when {
            alarm != null && old != null -> LocalizedText("השעון של מחר זז ל-${clock(wanted!!)}, לפני: ${label(event!!)}.", "Tomorrow's alarm moved to ${clock(wanted)}, before: ${label(event)}.")
            alarm != null -> LocalizedText("מחר אעיר ב-${clock(wanted!!)}, לפני: ${label(event!!)} ב-${clock(event.start)}.", "I will wake you tomorrow at ${clock(wanted)}, before: ${label(event)} at ${clock(event.start)}.")
            else -> LocalizedText("אין פגישות מחר, אז לא כיוונתי שעון.", "There are no meetings tomorrow, so I set no alarm.")
        }
    }

    companion object {
        const val EVENING = 20
        val WORKDAYS = setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)
        fun clock(time: LocalDateTime) = "%02d:%02d".format(java.util.Locale.ROOT, time.hour, time.minute)
        fun read(text: String): MeetingRule? = text.split(';').takeIf { it.size == 2 }?.let { (minutes, days) ->
            MeetingRule(minutes.toIntOrNull() ?: return null, days.split(',').mapNotNull { name -> DayOfWeek.entries.find { it.name == name } }.toSet().ifEmpty { return null })
        }
    }
}
