package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.core.wake.WakeReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class WakeActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val wake: Wake,
    private val settings: SettingsStore,
) : ActionGroup {
    override val actions: List<UltronAction> = listOf(
        action("wake_on", "הפעלת מילת ההפעלה", "Starts listening for the wake word", permissions = setOf(AppPermission.MICROPHONE)) {
            settings.update { it.copy(wakeOn = true) }
            WakeReceiver.schedule(context)
            if (wake.start()) done("אני מקשיב למילת ההפעלה.", "I am listening for the wake word.")
            else failed("אנדרואיד לא מאפשר להתחיל להקשיב ברקע. צריך לפתוח את אולטרון.", "Android does not allow me to start listening in the background. Open Ultron first.")
        },
        action("wake_off", "כיבוי מילת ההפעלה", "Stops listening for the wake word. After this only the app can wake Ultron", unlock = true) {
            settings.update { it.copy(wakeOn = false) }
            WakeReceiver.cancel(context)
            wake.stop()
            done("הפסקתי להקשיב למילת ההפעלה. אפשר להפעיל שוב בהגדרות.", "I stopped listening for the wake word. You can turn it on again in Settings.")
        },
    )
}
