package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calls.CallPhone
import app.ultron.assistant.core.calls.CallerMode
import app.ultron.assistant.core.drive.Driving
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import dagger.Lazy
import javax.inject.Inject

/** Driving mode, and what Ultron does when a call rings. */
class DriveActions @Inject constructor(private val driving: Lazy<Driving>, private val phone: CallPhone, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("driving_on", "מצב נהיגה", "Turns driving mode on: a large screen, short answers, messages from chosen people read aloud, and nothing that touches the screen") {
            if (!settings.current().driving) return@action failed("מצב נהיגה כבוי. אפשר להפעיל אותו בהגדרות > תוספות חכמות.", "Driving mode is off. You can turn it on in Settings > Smart extras.")
            driving.get().start(car = false)
            navigator.open("driving")
            done("מצב נהיגה פועל. נסיעה טובה.", "Driving mode is on. Drive safely.")
        },
        action("driving_off", "סיום מצב נהיגה", "Turns driving mode off") {
            if (!driving.get().on.value) return@action done("מצב נהיגה כבר כבוי.", "Driving mode is already off.")
            driving.get().stop()
            done("מצב נהיגה כבוי.", "Driving mode is off.")
        },
        action("call_decline", "דחיית שיחה", "Declines the call that is ringing now", confirm = true, prepare = { Preparation.Ready(emptyMap(), clear = true) }) {
            if (!phone.ringing()) return@action failed("אין שיחה נכנסת.", "No call is coming in.")
            when (phone.decline()) {
                true -> done("דחיתי.", "Declined.")
                false -> failed("הטלפון לא נתן לדחות.", "The phone did not let me decline.")
                null -> ActionResult.PermissionsMissing(setOf(AppPermission.CALLS))
            }
        },
        action("caller_mode", "הכרזה על שיחות", "Whether Ultron says who is calling", text("mode", "מתי", "One of: always, headphones, off")) { arguments ->
            when (arguments.text("mode")) {
                "always" -> { settings.update { it.copy(callerMode = CallerMode.ALWAYS) }; done("אגיד מי מתקשר.", "I will say who is calling.") }
                "headphones" -> { settings.update { it.copy(callerMode = CallerMode.HEADPHONES) }; done("אגיד מי מתקשר רק עם אוזניות או במצב נהיגה.", "I will say who is calling only with headphones or in driving mode.") }
                "off" -> { settings.update { it.copy(callerMode = CallerMode.OFF) }; done("לא אגיד מי מתקשר. במצב נהיגה כן.", "I will not say who is calling, except in driving mode.") }
                else -> failed("אפשר: תמיד, רק עם אוזניות, או כבוי.", "It can be: always, only with headphones, or off.")
            }
        },
    )
}
