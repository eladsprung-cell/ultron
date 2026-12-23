package app.ultron.assistant.actions

import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calendar.CalendarBox
import app.ultron.assistant.core.mind.Happenings
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import javax.inject.Inject

/** Asking later how an event in the calendar went. */
class MindActions @Inject constructor(private val happenings: Happenings, private val calendar: CalendarBox, private val scheduler: Scheduler, private val settings: SettingsStore) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("event_follow", "לשאול איך היה", "Asks the user once, after an event of their calendar, how it went", text("event", "שם האירוע", "The name of the event in the calendar"), permissions = setOf(AppPermission.CALENDAR), unlock = true) { arguments ->
            if (!settings.current().askHow) return@action failed("קודם מפעילים את \"לשאול איך היה\" בהגדרות > תוספות חכמות.", "First turn on \"Ask how things went\" in Settings > Smart extras.")
            val now = scheduler.localNow()
            val name = arguments.text("event").trim()
            val all = calendar.between(now.minusHours(12), now.plusDays(60)).filter { it.end > now }.sortedBy { it.start }
            val found = all.find { it.title.contains(name, ignoreCase = true) } ?: all.find { it.title.contains(name.removePrefix("ה"), ignoreCase = true) }
                ?: return@action failed("לא מצאתי ביומן אירוע כזה בחודשיים הקרובים.", "I found no such event in the calendar for the next two months.")
            happenings.follow(found.title, if (found.allDay) found.start.withHour(19).withMinute(0) else found.end)
            done("אשאל אותך אחרי \"${found.title}\".", "I will ask you after \"${found.title}\".")
        },
    )
}
