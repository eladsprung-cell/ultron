package app.ultron.assistant.actions

import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.Arguments
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.action.Preparation
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.flag
import app.ultron.assistant.core.action.rejected
import app.ultron.assistant.core.action.text
import app.ultron.assistant.core.control.AppTasks
import app.ultron.assistant.core.control.PhoneSwitch
import app.ultron.assistant.core.control.Safety
import app.ultron.assistant.core.control.Screen
import app.ultron.assistant.core.settings.SettingsStore
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The phone's settings by voice. What Android keeps for itself is pressed on its own page, like a finger would. */
class SettingActions @Inject constructor(@param:ApplicationContext private val context: Context, private val tasks: Lazy<AppTasks>, private val screen: Screen, private val settings: SettingsStore) : ActionGroup {
    private fun open(pages: List<String>) = pages.any { context.launch(Intent(it)) }
    private suspend fun byItself() = settings.current().settingsByVoice && screen.ready

    private suspend fun prepare(arguments: Arguments): Preparation {
        val kind = PhoneSwitch.of(arguments.text("kind")) ?: return rejected("אני לא מכיר את המתג הזה.", "I do not know that switch.")
        val on = arguments.flag("on")
        // When only the page opens, the user's own finger decides.
        val asks = kind.asks(on) && byItself()
        val warning = if (kind == PhoneSwitch.HOTSPOT) LocalizedText("", "") else LocalizedText(" זה יכול לנתק אותך מהאינטרנט או משיחות.", " It can cut you off from the internet or from calls.")
        return Preparation.Ready(
            arguments.values, LocalizedText("${if (on) "להפעיל" else "לכבות"} את ${kind.hebrew}?${warning.hebrew}", "Turn ${kind.english} ${if (on) "on" else "off"}?${warning.english}"), harmless = !asks,
        )
    }

    override val actions: List<UltronAction> = listOf(
        action(
            "phone_switch", "מתג בהגדרות הטלפון", "Turns one of the phone's own switches on or off",
            text("kind", "איזה מתג", "One of: ${PhoneSwitch.entries.joinToString { it.key }}"), flag("on", "להפעיל", "true for on"), unlock = true, confirm = true, prepare = ::prepare,
        ) { chosen ->
            val kind = PhoneSwitch.of(chosen.text("kind")) ?: return@action failed("אני לא מכיר את המתג הזה.", "I do not know that switch.")
            if (!open(kind.pages)) return@action failed("לא הצלחתי לפתוח את ההגדרות.", "I could not open the settings.")
            if (byItself()) { tasks.get().runSwitch(kind, chosen.flag("on")); done("רגע.", "One moment.") }
            else done("פתחתי את המקום הנכון, נשאר רק לגעת במתג. כדי שאעשה את זה לבד: הגדרות > תוספות חכמות.", "I opened the right place, just tap the switch. To let me do it: Settings > Smart extras.")
        },
        action(
            "setting_find", "חיפוש בהגדרות הטלפון", "Finds a page of the phone's settings by its name and opens it. It changes nothing",
            text("query", "מה לחפש", "The name of the setting, such as Modes and routines"), unlock = true,
            prepare = { arguments -> if (Safety.isSecurity(arguments.text("query"))) rejected("בהגדרות אבטחה, סיסמאות, הרשאות וחשבונות אני לא נוגע.", "I do not touch security, passwords, permissions or accounts.") else Preparation.Ready(arguments.values) },
        ) { chosen ->
            if (!open(listOf(Settings.ACTION_SETTINGS))) return@action failed("לא הצלחתי לפתוח את ההגדרות.", "I could not open the settings.")
            if (byItself()) { tasks.get().runSettingSearch(chosen.text("query")); done("מחפש בהגדרות.", "Looking in the settings.") }
            else done("ההגדרות פתוחות. אפשר לחפש שם \"${chosen.text("query")}\".", "Settings are open. You can search there for \"${chosen.text("query")}\".")
        },
    )
}
