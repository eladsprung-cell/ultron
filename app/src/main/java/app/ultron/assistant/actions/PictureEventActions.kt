package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.look.FoundEvent
import app.ultron.assistant.core.look.PictureEvents
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.schedule.Scheduler
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.speech.Say
import java.time.LocalDateTime
import javax.inject.Inject

/** "Add this to the calendar", on a ticket, a schedule or an invitation. */
class PictureEventActions @Inject constructor(private val events: PictureEvents, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    private fun line(one: FoundEvent): LocalizedText {
        val at = Say.moment(one.start!!, LocalDateTime.now().toLocalDate())
        val day = if (one.from == null) LocalizedText(at.hebrew.substringBefore(" ב-") + ", כל היום", at.english.substringBefore(" at ") + ", all day") else at
        val place = if (one.place.isBlank()) "" else ", ${one.place}"
        return LocalizedText("${one.title}, ${day.hebrew}$place", "${one.title}, ${day.english}$place")
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "events_add", "אירועים ממסך או מתמונה", "Finds events on the screen, in an open picture or in the last screenshot, shows them, and adds them to the calendar after the user's yes",
            text("from", "screen או screenshot", "screen (what is shown now) or screenshot (the last one)", required = false), permissions = setOf(AppPermission.CALENDAR), unlock = true, confirm = true,
            prepare = prepare@{ said ->
                if (!settings.current().pictureEvents) return@prepare rejected("קודם מפעילים את \"מתמונה ליומן\" בהגדרות > תוספות חכמות.", "First turn on \"Picture to calendar\" in Settings > Smart extras.")
                val problem = if (said.textOrNull("from") == "screenshot") events.fromScreenshot() else events.fromScreen()
                if (problem != null) return@prepare rejected(problem.hebrew, problem.english)
                navigator.open("events")
                val all = events.found.value
                val ready = all.filter { it.ready }
                if (ready.isEmpty()) return@prepare rejected("מצאתי תאריך, אבל לא את שם האירוע. אפשר להשלים במסך של אולטרון.", "I found a date but not the name of the event. You can fill it in on Ultron's screen.")
                val lines = ready.map(::line)
                Preparation.Ready(
                    mapOf("round" to events.round.toDouble()),
                    if (lines.size == 1) LocalizedText("להוסיף ליומן: ${lines[0].hebrew}?", "Add to the calendar: ${lines[0].english}?")
                    else LocalizedText("מצאתי ${lines.size} אירועים:\n" + lines.joinToString("\n") { "• ${it.hebrew}" } + "\nלהוסיף את כולם ליומן?", "I found ${lines.size} events:\n" + lines.joinToString("\n") { "• ${it.english}" } + "\nAdd them all to the calendar?"),
                )
            },
        ) {
            // The screen may have been changed or used meanwhile. Then the yes was for something else.
            if (it.number("round").toLong() != events.round) return@action failed("הרשימה השתנתה. אפשר להוסיף מהמסך.", "The list has changed. You can add them on the screen.")
            val count = events.add()
            if (count == 0) failed("היומן לא קיבל את האירועים.", "The calendar did not accept the events.") else if (count == 1) done("הוספתי אירוע אחד ליומן.", "Added one event to the calendar.") else done("הוספתי $count אירועים ליומן.", "Added $count events to the calendar.")
        },
    )
}
