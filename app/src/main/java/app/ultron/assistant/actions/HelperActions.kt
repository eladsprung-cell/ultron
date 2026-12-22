package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.Navigator
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
import app.ultron.assistant.core.helper.HelperMemory
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.helper.HelperSign
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Voice control of the screen helper. Turning it on happens only in its screen, next to the explanation. */
class HelperActions @Inject constructor(@param:ApplicationContext private val context: Context, private val memory: HelperMemory, private val settings: SettingsStore, private val navigator: Navigator) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("helper_open", "עוזר המסך", "Opens the settings of the screen helper, where the user can turn it on", unlock = true) {
            navigator.open("settings/helper")
            context.openUltron()
            done("הנה עוזר המסך. כאן מפעילים אותו.", "Here is the screen helper. You turn it on here.")
        },
        action("helper_off", "כיבוי עוזר המסך", "Turns the screen helper off") {
            settings.update { it.copy(helperOn = false) }
            done("עוזר המסך כבוי.", "The screen helper is off.")
        },
        action("helper_pause", "הפסקה לעוזר המסך", "Pauses the screen helper for some minutes. 0 minutes means until tomorrow", number("minutes", "דקות", "Up to 1440. 0 means until tomorrow")) {
            if (!settings.current().helperOn) return@action failed("עוזר המסך כבוי.", "The screen helper is off.")
            val minutes = it.number("minutes")
            if (minutes !in 0.0..1440.0) return@action failed("אפשר להפסיק עד 24 שעות.", "I can pause it for up to 24 hours.")
            memory.pause(if (minutes == 0.0) HelperSign.tomorrow() else System.currentTimeMillis() + (minutes * 60_000).toLong())
            if (minutes == 0.0) done("עוזר המסך בהפסקה עד מחר בבוקר.", "The screen helper is paused until tomorrow morning.") else done("עוזר המסך בהפסקה.", "The screen helper is paused.")
        },
        action("helper_resume", "המשך של עוזר המסך", "Ends the pause of the screen helper") {
            if (!settings.current().helperOn) return@action failed("עוזר המסך כבוי.", "The screen helper is off.")
            memory.pause(0)
            done("עוזר המסך פועל שוב.", "The screen helper is working again.")
        },
    )
}
