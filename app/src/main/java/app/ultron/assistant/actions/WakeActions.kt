package app.ultron.assistant.actions

import android.content.Context
import app.ultron.assistant.core.action.ActionGroup
import app.ultron.assistant.core.action.UltronAction
import app.ultron.assistant.core.action.action
import app.ultron.assistant.core.action.done
import app.ultron.assistant.core.action.failed
import app.ultron.assistant.core.action.number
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
        action("wake_pause", "הפסקה בהקשבה", "Stops listening for the wake word for some minutes, for example during a meeting", number("minutes", "דקות", "How many minutes, up to 1440"), unlock = true) {
            val minutes = it.number("minutes")
            if (minutes !in 1.0..1440.0) return@action failed("אפשר להפסיק לדקה עד 24 שעות.", "I can pause for one minute up to 24 hours.")
            if (!wake.status.value.running) return@action failed("מילת ההפעלה כבויה כבר עכשיו.", "The wake word is already off.")
            val until = System.currentTimeMillis() + (minutes * 60_000).toLong()
            wake.pauseUntil(until)
            val time = java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { at -> "%02d:%02d".format(java.util.Locale.ROOT, at.hour, at.minute) }
            done("לא אקשיב למילת ההפעלה עד $time. אפשר להמשיך קודם מההתראה.", "I will not listen for the wake word until $time. You can resume earlier from the notification.")
        },
    )
}
