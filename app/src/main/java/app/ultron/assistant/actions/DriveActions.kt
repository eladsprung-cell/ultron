package app.ultron.assistant.actions

import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.ActionResult
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.calls.CallPhone
import app.ultron.assistant.core.calls.CallerMode
import app.ultron.assistant.core.drive.Driving
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import dagger.Lazy
import javax.inject.Inject

/** Driving mode, and what Ultron does when a call rings. */
class DriveActions @Inject constructor(private val driving: Lazy<Driving>, private val phone: CallPhone, private val settings: SettingsStore, private val navigator: Navigator, private val caller: Lazy<app.ultron.assistant.core.calls.Caller>) : ActionGroup {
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
        action(
            "call_decline_text", "דחיית שיחה עם הודעה", "Declines the call that is ringing now, and then asks before it sends the caller a text message",
            text("message", "מה להגיד", "What to tell the caller. Leave out for the saved text", required = false), flag("unknown", "גם למספר לא מוכר", "true when the user said to write also to an unknown number", required = false), unlock = true,
        ) { said ->
            if (!settings.current().declineText) return@action failed("קודם מפעילים את \"דחייה עם הודעה\" בהגדרות > תוספות חכמות.", "First turn on \"Decline with a message\" in Settings > Smart extras.")
            val ring = caller.get().ring
            if (!phone.ringing() || ring == null) return@action failed("אין שיחה נכנסת.", "No call is coming in.")
            val who = app.ultron.assistant.core.calls.Caller.name(ring.who, numbers = false)
            val known = who.english != "Unknown number"
            val number = ring.who.filter { it.isDigit() || it == '+' }
            if (!known && (number.length < 7 || said.values["unknown"] != true)) return@action failed("המספר לא מוכר, אז לא אשלח לו הודעה ולא דחיתי. אפשר לומר \"תדחה\", או \"תדחה ותשלח גם למספר\".", "The number is unknown, so I will not text it, and I did not decline. You can say \"decline\", or \"decline and text the number anyway\".")
            when (phone.decline()) {
                false -> return@action failed("הטלפון לא נתן לדחות.", "The phone did not let me decline.")
                null -> return@action ActionResult.PermissionsMissing(setOf(AppPermission.CALLS))
                true -> Unit
            }
            val own = settings.current().declineWords
            val words = said.textOrNull("message")?.let(app.ultron.assistant.core.calls.Declining::words) ?: own.ifBlank { app.ultron.assistant.core.calls.Declining.Ready.hebrew.takeIf { app.ultron.assistant.core.language.AppLanguage.isHebrew() } ?: app.ultron.assistant.core.calls.Declining.Ready.english }
            app.ultron.assistant.core.calls.Declining.leave(if (known) who.english else number, words)
            done("דחיתי.", "Declined.")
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
